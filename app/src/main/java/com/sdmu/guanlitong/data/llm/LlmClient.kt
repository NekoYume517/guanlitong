package com.sdmu.guanlitong.data.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 请求里的一张图片；base64 不含 data URL 前缀。 */
data class LlmImage(val mimeType: String, val base64: String)

/** 一条消息；role 用 user / assistant，system 由 [LlmRequest.system] 单独承载。 */
data class LlmMessage(
    val role: String,
    val text: String,
    val images: List<LlmImage> = emptyList(),
)

data class LlmRequest(
    val format: LlmApiFormat,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val messages: List<LlmMessage>,
    val system: String? = null,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
    /** 官方账号授权 token；非空时使用 `x-dsh-auth-token` 而非 Bearer。 */
    val authToken: String? = null,
    /** 自定义请求头；应用前会跳过保留头。 */
    val headers: Map<String, String> = emptyMap(),
    /** 不请求思考过程；具体字段按厂商能力添加。 */
    val disableReasoning: Boolean = false,
    /** 触发本次调用的配置厂商；用于决定 stream_options / thinking 等兼容字段。 */
    val providerId: String? = null,
)

data class LlmUsage(val inputTokens: Int? = null, val outputTokens: Int? = null)

sealed interface LlmStreamEvent {
    data class TextDelta(val text: String) : LlmStreamEvent

    /** 模型的思考过程增量；只供界面实时展示，不并入最终正文。 */
    data class ReasoningDelta(val text: String) : LlmStreamEvent

    data class Completed(val stopReason: String?, val usage: LlmUsage? = null) : LlmStreamEvent
    data class Failed(val message: String) : LlmStreamEvent
}

/** 三种格式的请求体构造；纯函数，便于 JVM 单测逐字段断言。 */
object LlmRequestBodies {

    private const val DEFAULT_ANTHROPIC_MAX_TOKENS = 1024

    /** AUTO 在真正调用时按 Chat Completions 处理（表单里的探测结果会在保存前回填）。 */
    fun effectiveFormat(format: LlmApiFormat): LlmApiFormat =
        if (format == LlmApiFormat.AUTO) LlmApiFormat.CHAT_COMPLETIONS else format

    data class LlmAuthHeader(val name: String, val value: String)

    /** 官方账号 token 优先于 API Key；普通配置仍按格式用 Bearer / x-api-key。 */
    fun authHeader(request: LlmRequest): LlmAuthHeader {
        val token = request.authToken?.trim()
        if (!token.isNullOrEmpty()) return LlmAuthHeader("x-dsh-auth-token", token)
        return if (effectiveFormat(request.format) == LlmApiFormat.ANTHROPIC) {
            LlmAuthHeader("x-api-key", request.apiKey)
        } else {
            LlmAuthHeader("Authorization", "Bearer ${request.apiKey}")
        }
    }

    fun endpointOf(request: LlmRequest): String {
        val base = request.baseUrl.trim().trimEnd('/')
        return when (effectiveFormat(request.format)) {
            LlmApiFormat.CHAT_COMPLETIONS -> "$base/chat/completions"
            LlmApiFormat.RESPONSES -> "$base/responses"
            LlmApiFormat.ANTHROPIC -> "$base/messages"
            LlmApiFormat.AUTO -> "$base/chat/completions"
        }
    }

    fun buildJson(request: LlmRequest): String = when (effectiveFormat(request.format)) {
        LlmApiFormat.CHAT_COMPLETIONS -> chatCompletions(request).toString()
        LlmApiFormat.RESPONSES -> responses(request).toString()
        LlmApiFormat.ANTHROPIC -> anthropic(request).toString()
        LlmApiFormat.AUTO -> chatCompletions(request).toString()
    }

    fun chatCompletions(request: LlmRequest): JSONObject {
        val body = JSONObject()
            .put("model", request.model)
            .put("stream", true)
        request.temperature?.let { body.put("temperature", it) }
        request.maxTokens?.let { body.put("max_tokens", it) }
        // 流式请求顺手要回 usage；未知/自定义厂商可能不认这个字段，不主动加。
        if (supportsStreamUsage(request.providerId)) {
            body.put("stream_options", JSONObject().put("include_usage", true))
        }
        if (request.disableReasoning) applyDisableReasoning(request, body)

        val messages = JSONArray()
        request.system?.trim()?.takeIf { it.isNotEmpty() }?.let {
            messages.put(JSONObject().put("role", "system").put("content", it))
        }
        request.messages.forEach { message ->
            val entry = JSONObject()
                .put("role", message.role.ifBlank { "user" })
            if (message.images.isEmpty()) {
                entry.put("content", message.text)
            } else {
                val content = JSONArray()
                if (message.text.isNotEmpty()) {
                    content.put(
                        JSONObject()
                            .put("type", "text")
                            .put("text", message.text),
                    )
                }
                message.images.forEach { image ->
                    content.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put(
                                "image_url",
                                JSONObject().put("url", dataUrl(image)),
                            ),
                    )
                }
                entry.put("content", content)
            }
            messages.put(entry)
        }
        body.put("messages", messages)
        return body
    }

    fun responses(request: LlmRequest): JSONObject {
        val body = JSONObject()
            .put("model", request.model)
            .put("stream", true)
        request.temperature?.let { body.put("temperature", it) }
        request.maxTokens?.let { body.put("max_output_tokens", it) }
        if (request.disableReasoning) {
            // Responses 没有“关闭思考”的开关，最低档 minimal 最接近。
            body.put("reasoning", JSONObject().put("effort", "minimal"))
        }
        request.system?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("instructions", it) }

        val input = JSONArray()
        request.messages.forEach { message ->
            val content = JSONArray()
            if (message.text.isNotEmpty()) {
                content.put(
                    JSONObject()
                        .put("type", "input_text")
                        .put("text", message.text),
                )
            }
            message.images.forEach { image ->
                content.put(
                    JSONObject()
                        .put("type", "input_image")
                        .put("image_url", dataUrl(image)),
                )
            }
            input.put(
                JSONObject()
                    .put("role", message.role.ifBlank { "user" })
                    .put("content", content),
            )
        }
        body.put("input", input)
        return body
    }

    fun anthropic(request: LlmRequest): JSONObject {
        val body = JSONObject()
            .put("model", request.model)
            .put("stream", true)
            .put("max_tokens", request.maxTokens ?: DEFAULT_ANTHROPIC_MAX_TOKENS)
        request.temperature?.let { body.put("temperature", it) }
        request.system?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("system", it) }

        val messages = JSONArray()
        request.messages.forEach { message ->
            val role = when (message.role.lowercase()) {
                "assistant" -> "assistant"
                else -> "user"
            }
            val content = JSONArray()
            if (message.text.isNotEmpty()) {
                content.put(JSONObject().put("type", "text").put("text", message.text))
            }
            message.images.forEach { image ->
                content.put(
                    JSONObject()
                        .put("type", "image")
                        .put(
                            "source",
                            JSONObject()
                                .put("type", "base64")
                                .put("media_type", image.mimeType)
                                .put("data", image.base64),
                        ),
                )
            }
            messages.put(JSONObject().put("role", role).put("content", content))
        }
        body.put("messages", messages)
        return body
    }

    /**
     * 只给确认支持 `stream_options` 的厂商加；自定义/未知厂商不加，
     * 避免少数兼容服务不认识该字段时整次请求 400（优先保证 DeepSeek 可用）。
     */
    internal fun supportsStreamUsage(providerId: String?): Boolean = when (providerId) {
        null,
        LlmProviders.DEEPSEEK_ID,
        LlmProviders.DEEPSEEK_ACCOUNT_ID,
        LlmProviders.OPENCODE_GO_ID,
        -> true
        else -> false
    }

    /**
     * 取消思考字段按厂商能力添加：
     * - DeepSeek（含自定义地址指向 DeepSeek）用官方 `thinking: disabled`；
     * - OpenCode Go 走 OpenAI 兼容的 `reasoning_effort: none`；
     * - 自定义/未知厂商不加，宁可不取消也不让请求因未知字段 400。
     */
    private fun applyDisableReasoning(request: LlmRequest, body: JSONObject) {
        val deepSeek = request.providerId == LlmProviders.DEEPSEEK_ID ||
            request.providerId == LlmProviders.DEEPSEEK_ACCOUNT_ID ||
            request.baseUrl.contains("deepseek", ignoreCase = true)
        when {
            deepSeek -> body.put("thinking", JSONObject().put("type", "disabled"))
            request.providerId == LlmProviders.OPENCODE_GO_ID ->
                body.put("reasoning_effort", "none")
            // 自定义/未知厂商：不添加，保持兼容。
        }
    }

    private fun dataUrl(image: LlmImage): String {
        val base64 = image.base64.filterNot { it.isWhitespace() }
        return "data:${image.mimeType};base64,$base64"
    }
}

/**
 * 三种格式的 SSE 纯解析。
 *
 * - Chat Completions：`choices[0].delta.content` 正文，`choices[0].delta.reasoning_content`
 *   （兼容 `delta.reasoning`）思考增量，`finish_reason` 收尾；
 * - Responses：`response.output_text.delta` 正文，`response.reasoning_summary_text.delta`
 *   （兼容 `response.reasoning_text.delta`）思考增量，`response.completed` 收尾；
 * - Anthropic：`content_block_delta` 的 `delta.type=text_delta`/`text` 正文，
 *   `delta.type=thinking_delta`/`thinking` 思考增量，`message_delta` 收尾。
 *
 * 同一帧里思考与正文同时出现时按「先思考、后正文」顺序返回两条事件；界面可据此先展示推理再追加正文。
 * 数据里认不出任何事件时返回空列表，由调用方继续读下一行，不抛异常。
 */
object LlmSse {

    /** 解析一行 SSE 数据，可能产出多条事件（思考 + 正文）；无有效事件时为空列表。 */
    fun parseEvents(
        format: LlmApiFormat,
        eventName: String?,
        data: String,
    ): List<LlmStreamEvent> {
        val payload = data.trim()
        if (payload.isEmpty()) return emptyList()
        if (payload == "[DONE]") return listOf(LlmStreamEvent.Completed(stopReason = "done"))
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return emptyList()
        return when (format) {
            LlmApiFormat.ANTHROPIC -> parseAnthropic(json, eventName)
            LlmApiFormat.RESPONSES -> parseResponses(json)
            LlmApiFormat.CHAT_COMPLETIONS, LlmApiFormat.AUTO -> parseChat(json)
        }
    }

    /** 兼容单事件调用方：取 [parseEvents] 的首条，没有则为 null。 */
    fun parseEvent(
        format: LlmApiFormat,
        eventName: String?,
        data: String,
    ): LlmStreamEvent? = parseEvents(format, eventName, data).firstOrNull()

    private fun parseChat(json: JSONObject): List<LlmStreamEvent> {
        val first = json.optJSONArray("choices")?.optJSONObject(0)
        val usage = usageOf(json.optJSONObject("usage"))
        return buildList(3) {
            if (first != null) {
                val delta = first.optJSONObject("delta")
                // 同一帧里先思考、后正文，各自独立判定，互不覆盖。
                val reasoning = textOf(delta, "reasoning_content") ?: textOf(delta, "reasoning")
                val content = textOf(delta, "content")
                reasoning?.let { add(LlmStreamEvent.ReasoningDelta(it)) }
                content?.let { add(LlmStreamEvent.TextDelta(it)) }
                val finish = first.optString("finish_reason")
                    .takeIf { it.isNotBlank() && it != "null" }
                if (finish != null) add(LlmStreamEvent.Completed(finish, usage))
            }
            // stream_options.include_usage 的最后一帧 choices 为空，只带 usage。
            if (isEmpty() && usage != null) add(LlmStreamEvent.Completed(null, usage))
        }
    }

    private fun parseResponses(json: JSONObject): List<LlmStreamEvent> {
        return when (json.optString("type")) {
            "response.output_text.delta" ->
                textOf(json, "delta")?.let { listOf(LlmStreamEvent.TextDelta(it)) } ?: emptyList()
            "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                textOf(json, "delta")?.let { listOf(LlmStreamEvent.ReasoningDelta(it)) } ?: emptyList()
            "response.completed" -> {
                val response = json.optJSONObject("response")
                listOf(
                    LlmStreamEvent.Completed(
                        stopReason = response?.optString("stop_reason")?.takeIf { it.isNotBlank() },
                        usage = usageOf(response?.optJSONObject("usage")),
                    ),
                )
            }
            "response.failed", "error" -> listOf(LlmStreamEvent.Failed(errorMessage(json)))
            else -> emptyList()
        }
    }

    private fun parseAnthropic(json: JSONObject, eventName: String?): List<LlmStreamEvent> {
        val type = json.optString("type").ifBlank { eventName.orEmpty() }
        return when (type) {
            "content_block_delta" -> {
                val delta = json.optJSONObject("delta") ?: return emptyList()
                when (delta.optString("type")) {
                    "text_delta" ->
                        textOf(delta, "text")?.let { listOf(LlmStreamEvent.TextDelta(it)) } ?: emptyList()
                    "thinking_delta" ->
                        textOf(delta, "thinking")?.let { listOf(LlmStreamEvent.ReasoningDelta(it)) } ?: emptyList()
                    else -> emptyList()
                }
            }
            "message_delta" -> {
                val stop = json.optJSONObject("delta")
                    ?.optString("stop_reason")
                    ?.takeIf { it.isNotBlank() }
                listOf(LlmStreamEvent.Completed(stop, usageOf(json.optJSONObject("usage"))))
            }
            "message_stop" -> listOf(LlmStreamEvent.Completed(stopReason = null))
            "error" -> listOf(LlmStreamEvent.Failed(errorMessage(json)))
            else -> emptyList()
        }
    }

    /** 只有 JSON String 且非空、不是字面量 "null" 才算有效增量文本。 */
    private fun textOf(container: JSONObject?, key: String): String? {
        val value = container?.opt(key) ?: return null
        val text = value as? String ?: return null
        return text.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun errorMessage(json: JSONObject): String {
        val error = json.optJSONObject("error")
        return error?.optString("message")?.takeIf { it.isNotBlank() }
            ?: json.optString("message").takeIf { it.isNotBlank() }
            ?: "模型返回错误"
    }

    private fun usageOf(usage: JSONObject?): LlmUsage? {
        usage ?: return null
        val input = when {
            usage.has("input_tokens") -> usage.optInt("input_tokens")
            usage.has("prompt_tokens") -> usage.optInt("prompt_tokens")
            else -> null
        }
        val output = when {
            usage.has("output_tokens") -> usage.optInt("output_tokens")
            usage.has("completion_tokens") -> usage.optInt("completion_tokens")
            else -> null
        }
        return if (input == null && output == null) null else LlmUsage(input, output)
    }
}

/**
 * 流式调用地基：HttpURLConnection + 逐行读 SSE，Flow 在 IO 上执行。
 *
 * 三种格式只在请求体、鉴权头与事件解析上不同；
 * 失败只给状态码或「无法连接」，不打印、不返回 Key。
 */
object LlmClient {

    private const val TIMEOUT_MS = 30_000
    private const val ANTHROPIC_VERSION = "2023-06-01"

    fun stream(request: LlmRequest): Flow<LlmStreamEvent> = flow {
        val format = LlmRequestBodies.effectiveFormat(request.format)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LlmRequestBodies.endpointOf(request)).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                useCaches = false
                setChunkedStreamingMode(0)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "text/event-stream")
                val auth = LlmRequestBodies.authHeader(request)
                setRequestProperty(auth.name, auth.value)
                if (format == LlmApiFormat.ANTHROPIC) {
                    setRequestProperty("anthropic-version", ANTHROPIC_VERSION)
                }
                // 标准头之后再应用自定义头，保留头由 sanitizeHeaders 丢弃。
                sanitizeHeaders(request.headers).forEach { (name, value) ->
                    setRequestProperty(name, value)
                }
            }
            val body = LlmRequestBodies.buildJson(request)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }
                emit(LlmStreamEvent.Failed("请求失败（HTTP $code）"))
                return@flow
            }

            // 该连接是否已经发过终态事件（Completed 或 Failed）；
            // 代理截断或服务端漏发 [DONE]/完成事件时，EOF 后要补一个终止信号。
            var terminal = false
            conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                var eventName: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.isEmpty() -> eventName = null
                        line.startsWith(":") -> Unit
                        line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") {
                                if (!terminal) {
                                    terminal = true
                                    emit(LlmStreamEvent.Completed(stopReason = "done"))
                                }
                                continue
                            }
                            for (event in LlmSse.parseEvents(format, eventName, data)) {
                                if (event is LlmStreamEvent.Completed) {
                                    if (terminal) {
                                        // 终态后再来的带 usage 收尾帧只补发用量，不重复收尾。
                                        if (event.usage != null) emit(event)
                                        continue
                                    }
                                    terminal = true
                                } else if (event is LlmStreamEvent.Failed) {
                                    terminal = true
                                }
                                emit(event)
                            }
                        }
                    }
                }
            }
            // 正常结束却没有任何终态事件：补一个 Completed(null)，保证消费方一定能收尾。
            if (!terminal) {
                emit(LlmStreamEvent.Completed(stopReason = null))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            emit(LlmStreamEvent.Failed("无法连接模型服务"))
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)
}
