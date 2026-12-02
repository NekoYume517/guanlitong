package com.sdmu.guanlitong.data.llm

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext

sealed interface LlmAssistantResult {
    data class Success(val text: String, val usage: LlmUsage? = null) : LlmAssistantResult

    /** [needsSetup] 为 true 表示还没有可用配置，调用方应引导用户去设置页。 */
    data class Failure(val message: String, val needsSetup: Boolean = false) : LlmAssistantResult
}

/**
 * 唯一的业务调用面：调用方只提供消息，不关心厂商、配置、Key 从哪来。
 *
 * 选配置 → 解密 Key → 按配置的 API 格式交给 [LlmClient] 流式调用；
 * 失败一律以事件/结果返回，不抛异常、不打印 Key、不缓存 Key。
 */
object LlmAssistant {

    const val NO_CONFIG_MESSAGE = "还没有可用的模型配置，请先在 我的 → 大模型 API 添加"

    /** 当前可用的已保存配置（不含 Key）；没有可用项时为空列表。 */
    fun available(context: Context): List<LlmConfig> =
        usableConfigs(LlmConfigStore(context).load().map { it.toConfig() })

    /** 有模型、有地址、有已保存的 Key 才算可调用。 */
    fun hasConfiguredModel(context: Context): Boolean = available(context).isNotEmpty()

    fun stream(
        context: Context,
        messages: List<LlmMessage>,
        system: String? = null,
        configId: String? = null,
        temperature: Double? = null,
        maxTokens: Int? = null,
        source: String = LlmUsageStats.DEFAULT_SOURCE,
    ): Flow<LlmStreamEvent> {
        val appContext = context.applicationContext
        return flow {
            val resolved = withContext(Dispatchers.IO) {
                val store = LlmConfigStore(appContext)
                val configs = store.load().map { it.toConfig() }
                resolveConfig(configs, configId, store.selectedId()) { id -> store.apiKeyOf(id) }
            }
            if (resolved == null) {
                emit(LlmStreamEvent.Failed(NO_CONFIG_MESSAGE))
                return@flow
            }
            val config = resolved.config
            val officialAccount = config.credentialKind == LlmCredentialKind.DEEPSEEK_ACCOUNT
            // 同一路流最多记一次 usage：少数厂商会在终态帧和 usage 帧里重复带 usage。
            var usageRecorded = false
            emitAll(
                LlmClient.stream(
                    LlmRequest(
                        // 官方账号配置固定走 Chat Completions，避免沿用配置里可能残留的格式。
                        format = if (officialAccount) {
                            LlmApiFormat.CHAT_COMPLETIONS
                        } else {
                            config.apiFormat
                        },
                        baseUrl = config.baseUrl,
                        apiKey = if (officialAccount) "" else resolved.key,
                        model = config.model,
                        messages = messages,
                        system = system,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        authToken = resolved.key.takeIf { officialAccount },
                        headers = config.headers,
                        disableReasoning = config.disableReasoning,
                        providerId = config.providerId,
                    ),
                ).onEach { event ->
                    if (!usageRecorded &&
                        event is LlmStreamEvent.Completed &&
                        event.usage != null
                    ) {
                        usageRecorded = true
                        val usage = event.usage
                        // 落盘只存 token 数与模型/配置标识，不存 Key 或正文。
                        withContext(Dispatchers.IO) {
                            LlmUsageStore(appContext).record(
                                input = usage.inputTokens,
                                output = usage.outputTokens,
                                model = config.model,
                                configId = config.id,
                                source = source,
                            )
                        }
                    }
                },
            )
        }
    }

    fun streamPrompt(
        context: Context,
        prompt: String,
        system: String? = null,
        configId: String? = null,
        temperature: Double? = null,
        maxTokens: Int? = null,
        source: String = LlmUsageStats.DEFAULT_SOURCE,
    ): Flow<LlmStreamEvent> = stream(
        context = context,
        messages = listOf(LlmMessage(role = "user", text = prompt)),
        system = system,
        configId = configId,
        temperature = temperature,
        maxTokens = maxTokens,
        source = source,
    )

    /** 非流式便捷入口：消费整个流并聚合增量文本。 */
    suspend fun complete(
        context: Context,
        messages: List<LlmMessage>,
        system: String? = null,
        configId: String? = null,
        temperature: Double? = null,
        maxTokens: Int? = null,
        source: String = LlmUsageStats.DEFAULT_SOURCE,
    ): LlmAssistantResult {
        val events = stream(
            context = context,
            messages = messages,
            system = system,
            configId = configId,
            temperature = temperature,
            maxTokens = maxTokens,
            source = source,
        ).toList()
        return collectText(events)
    }

    // ── 纯逻辑（可 JVM 单测） ─────────────────────────────────

    fun usableConfigs(configs: List<LlmConfig>): List<LlmConfig> =
        configs.filter { it.hasApiKey && it.baseUrl.isNotBlank() && it.model.isNotBlank() }

    /**
     * 显式 configId 命中且可用优先；否则用选中项（selectedId）；
     * 选中项也不可用时按保存顺序取第一个可用配置。
     */
    fun pickConfig(
        configs: List<LlmConfig>,
        configId: String? = null,
        selectedId: String? = null,
    ): LlmConfig? = orderedCandidates(configs, configId, selectedId).firstOrNull()

    /** 聚合流事件：增量拼文本；Failed 直接映射为失败；空文本也算 Success。 */
    internal fun collectText(events: List<LlmStreamEvent>): LlmAssistantResult {
        val text = StringBuilder()
        var usage: LlmUsage? = null
        var failure: String? = null
        for (event in events) {
            when (event) {
                is LlmStreamEvent.TextDelta -> text.append(event.text)
                // 思考过程只给界面实时展示，不并入最终正文。
                is LlmStreamEvent.ReasoningDelta -> Unit
                is LlmStreamEvent.Completed -> if (event.usage != null) usage = event.usage
                is LlmStreamEvent.Failed -> if (failure == null) failure = event.message
            }
        }
        val message = failure
        return if (message != null) {
            LlmAssistantResult.Failure(
                message = message,
                needsSetup = message == NO_CONFIG_MESSAGE,
            )
        } else {
            LlmAssistantResult.Success(text.toString(), usage)
        }
    }

    private data class Resolved(val config: LlmConfig, val key: String)

    private fun orderedCandidates(
        configs: List<LlmConfig>,
        configId: String?,
        selectedId: String?,
    ): List<LlmConfig> {
        val usable = usableConfigs(configs)
        val preferred = configId?.let { id -> usable.firstOrNull { it.id == id } }
            ?: selectedId?.let { id -> usable.firstOrNull { it.id == id } }
            ?: return usable
        return buildList(usable.size) {
            add(preferred)
            usable.forEach { if (it.id != preferred.id) add(it) }
        }
    }

    /**
     * 按候选顺序解密 Key；某条配置解密失败视为不可用，继续尝试下一条。
     */
    private fun resolveConfig(
        configs: List<LlmConfig>,
        configId: String?,
        selectedId: String?,
        keyOf: (String) -> String?,
    ): Resolved? {
        for (config in orderedCandidates(configs, configId, selectedId)) {
            val key = runCatching { keyOf(config.id) }.getOrNull()
            if (!key.isNullOrBlank()) return Resolved(config, key)
        }
        return null
    }
}
