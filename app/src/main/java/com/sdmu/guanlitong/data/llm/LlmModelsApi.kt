package com.sdmu.guanlitong.data.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 「获取模型」的结果：明确区分请求失败与成功但没有模型。 */
sealed interface LlmModelsResult {
    /**
     * @param resolvedFormat 实际生效的格式；AUTO 探测成功时由调用方回填到表单。
     */
    data class Success(
        val models: List<LlmModelInfo>,
        val resolvedFormat: LlmApiFormat,
    ) : LlmModelsResult

    /** 只包含状态码或「无法连接」，绝不拼接 Key。 */
    data class Failure(val message: String) : LlmModelsResult
}

/**
 * 厂商模型列表探测（纯 HttpURLConnection）。
 *
 * - OpenAI 兼容：GET `{base}/models` + Bearer，解析 `data[].id`、
 *   顶层 `name` 与 `input_modalities`（兼容旧实现 `architecture.input_modalities`）；
 * - Anthropic：GET `{base}/models` + `x-api-key` / `anthropic-version`，
 *   解析 `data[].id` 与 `display_name`；
 * - AUTO 探测不发 token，只做轻量存在性判断。
 */
object LlmModelsApi {

    private const val TIMEOUT_MS = 20_000
    private const val PROBE_TIMEOUT_MS = 8_000
    private const val ANTHROPIC_VERSION = "2023-06-01"

    suspend fun fetch(
        baseUrl: String,
        apiKey: String,
        format: LlmApiFormat,
        /** 官方账号 token；非空时所有请求改用 `x-dsh-auth-token`。 */
        authToken: String? = null,
        /** 自定义请求头；应用前跳过保留头。 */
        headers: Map<String, String> = emptyMap(),
    ): LlmModelsResult = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return@withContext LlmModelsResult.Failure("请填写 Base URL")
        try {
            when (format) {
                LlmApiFormat.AUTO -> autoDetect(base, apiKey, authToken, headers)
                LlmApiFormat.CHAT_COMPLETIONS ->
                    requestModels(
                        base, apiKey, LlmApiFormat.CHAT_COMPLETIONS,
                        LlmApiFormat.CHAT_COMPLETIONS, authToken, headers,
                    )
                // Responses 与 Chat Completions 共用 OpenAI /models 端点，只是表单里保留用户选择。
                LlmApiFormat.RESPONSES ->
                    requestModels(
                        base, apiKey, LlmApiFormat.CHAT_COMPLETIONS,
                        LlmApiFormat.RESPONSES, authToken, headers,
                    )
                LlmApiFormat.ANTHROPIC ->
                    requestModels(
                        base, apiKey, LlmApiFormat.ANTHROPIC,
                        LlmApiFormat.ANTHROPIC, authToken, headers,
                    )
            }
        } catch (t: Throwable) {
            LlmModelsResult.Failure("无法连接")
        }
    }

    /**
     * 自动探测顺序：
     * 1. baseUrl 里带 anthropic 先按 Anthropic 试；
     * 2. Bearer 请求 /models 成功即 Chat Completions（多数 OpenAI 兼容服务）；
     * 3. Anthropic 头请求 /models 成功即 Anthropic；
     * 4. 都不行时 GET 探测 /chat/completions 与 /responses 是否存在
     *    （401/405/400 视为存在，404 视为不存在）。
     *
     * 两者都存在时优先 Chat Completions：它是几乎所有兼容服务的事实标准，
     * Responses 只有较新的 OpenAI 侧实现，兼容面更窄。
     */
    private fun autoDetect(
        base: String,
        apiKey: String,
        authToken: String?,
        headers: Map<String, String>,
    ): LlmModelsResult {
        if (base.contains("anthropic", ignoreCase = true)) {
            val anthropic = requestModels(
                base, apiKey, LlmApiFormat.ANTHROPIC, LlmApiFormat.ANTHROPIC, authToken, headers,
            )
            if (anthropic is LlmModelsResult.Success) return anthropic
        }
        val bearer = requestModels(
            base, apiKey, LlmApiFormat.CHAT_COMPLETIONS, LlmApiFormat.CHAT_COMPLETIONS,
            authToken, headers,
        )
        if (bearer is LlmModelsResult.Success) return bearer

        val anthropic = requestModels(
            base, apiKey, LlmApiFormat.ANTHROPIC, LlmApiFormat.ANTHROPIC, authToken, headers,
        )
        if (anthropic is LlmModelsResult.Success) return anthropic

        val chatExists = endpointExists(base, "/chat/completions", authToken, headers)
        val responsesExists = endpointExists(base, "/responses", authToken, headers)
        return if (chatExists || responsesExists) {
            // 端点存在但拿不到模型列表，说明 Key 或地址不完整；仍给出可继续的失败原因。
            LlmModelsResult.Failure(
                message = if (bearer is LlmModelsResult.Failure) bearer.message else "请求失败（模型列表不可用）",
            )
        } else {
            val failure = (bearer as? LlmModelsResult.Failure)
                ?: (anthropic as? LlmModelsResult.Failure)
            failure ?: LlmModelsResult.Failure("无法连接")
        }
    }

    private fun requestModels(
        base: String,
        apiKey: String,
        authStyle: LlmApiFormat,
        resolvedFormat: LlmApiFormat,
        authToken: String?,
        headers: Map<String, String>,
    ): LlmModelsResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$base/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                val token = authToken?.trim()
                if (!token.isNullOrEmpty()) {
                    setRequestProperty("x-dsh-auth-token", token)
                } else if (authStyle == LlmApiFormat.ANTHROPIC) {
                    setRequestProperty("x-api-key", apiKey)
                    setRequestProperty("anthropic-version", ANTHROPIC_VERSION)
                } else {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
                sanitizeHeaders(headers).forEach { (name, value) ->
                    setRequestProperty(name, value)
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                // 只读掉错误体以复用连接，不把响应正文（可能含提示）带回界面。
                runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }
                return LlmModelsResult.Failure("请求失败（HTTP $code）")
            }
            val text = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: return LlmModelsResult.Failure("请求失败（返回内容无法解析）")
            LlmModelsResult.Success(
                parseModelsPayload(json, providerHint(base)),
                resolvedFormat,
            )
        } catch (t: Throwable) {
            LlmModelsResult.Failure("无法连接")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * 纯解析 `/models` 响应；不联网，便于 JVM 单测。
     *
     * - 显示名：顶层 `name` → `display_name` → id；
     * - 图片能力：顶层 `input_modalities` 优先，兼容旧实现的
     *   `architecture.input_modalities`；不读取任何 context 字段（固定 128K）。
     */
    fun parseModelsPayload(json: JSONObject, providerId: String): List<LlmModelInfo> {
        val data = json.optJSONArray("data") ?: return emptyList()
        val models = ArrayList<LlmModelInfo>(data.length())
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (id.isEmpty()) continue
            val displayName = obj.optString("name").trim()
                .ifBlank { obj.optString("display_name").trim() }
                .ifBlank { id }
            val modalities = modalitiesOf(obj.optJSONArray("input_modalities"))
                ?: modalitiesOf(
                    obj.optJSONObject("architecture")?.optJSONArray("input_modalities"),
                )
            val info = LlmModelCatalog.infer(id, providerId, modalities)
            models.add(info.copy(displayName = displayName))
        }
        return models
    }

    private fun modalitiesOf(array: JSONArray?): List<String>? {
        array ?: return null
        return (0 until array.length()).map { array.optString(it) }
    }

    private fun providerHint(base: String): String = when {
        base.contains("deepseek", ignoreCase = true) -> LlmProviders.DEEPSEEK_ID
        else -> ""
    }

    /** 只判断端点是否存在，不带任何鉴权头、不发 token。 */
    private fun endpointExists(
        base: String,
        path: String,
        authToken: String?,
        headers: Map<String, String>,
    ): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$base$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = PROBE_TIMEOUT_MS
                readTimeout = PROBE_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                authToken?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    setRequestProperty("x-dsh-auth-token", it)
                }
                sanitizeHeaders(headers).forEach { (name, value) ->
                    setRequestProperty(name, value)
                }
            }
            // POST-only 端点通常会回 405/401/400，只有 404 才代表不存在。
            conn.responseCode != 404
        } catch (t: Throwable) {
            false
        } finally {
            conn?.disconnect()
        }
    }
}
