package com.sdmu.guanlitong.data.llm

/** 凭据来源：普通 API Key，或 DeepSeek 官方账号授权 token。 */
enum class LlmCredentialKind(val id: String) {
    API_KEY("api_key"),
    DEEPSEEK_ACCOUNT("deepseek_account");

    companion object {
        /** 旧配置没有这一项时回退 API_KEY。 */
        fun fromId(id: String?): LlmCredentialKind =
            entries.firstOrNull { it.id == id } ?: API_KEY
    }
}

/**
 * 一个已保存配置在界面上的只读投影。
 *
 * 真正的 API Key 不会进入这个模型：列表和卡片只需要脱敏值，
 * 明文 Key 只在编辑表单里由用户重新输入，或由存储层解密后立即再次脱敏。
 */
data class LlmConfig(
    val id: String,
    val providerId: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val apiKeyMasked: String,
    /** 旧配置没有这一项时按自动探测处理。 */
    val apiFormat: LlmApiFormat = LlmApiFormat.AUTO,
    /** 上下文长度未知时保持 null，卡片不显示猜测值。 */
    val contextWindow: Int? = null,
    val supportsVision: Boolean = false,
    /** 关闭思考过程：不请求 reasoning/thinking，响应更快；旧配置回退 false。 */
    val disableReasoning: Boolean = false,
    val credentialKind: LlmCredentialKind = LlmCredentialKind.API_KEY,
    /** 官方账号的 userId；普通配置为 null。 */
    val accountId: String? = null,
    /** 自定义请求头；可能含密钥，存储层整体加密。 */
    val headers: Map<String, String> = emptyMap(),
) {
    val isCustom: Boolean get() = providerId == LlmProviders.CUSTOM_ID
    val hasApiKey: Boolean get() = apiKeyMasked.isNotBlank()
    val isDeepSeekAccount: Boolean
        get() = credentialKind == LlmCredentialKind.DEEPSEEK_ACCOUNT ||
            providerId == LlmProviders.DEEPSEEK_ACCOUNT_ID

    /** 卡片标题：优先使用已保存名称，空名称回退目录名/自定义占位。 */
    val displayName: String
        get() = name.trim().ifBlank { LlmProviders.displayName(providerId, name) }

    /** 圆形首字母标记。 */
    val initial: String
        get() = when (providerId) {
            LlmProviders.DEEPSEEK_ID, LlmProviders.DEEPSEEK_ACCOUNT_ID -> "D"
            else -> name.trim().take(1).ifBlank { "自" }.uppercase()
        }
}

/** 厂商预设：预设决定名称与默认地址，模型名仍允许用户改。 */
data class LlmProvider(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val defaultModel: String,
)

object LlmProviders {
    const val CUSTOM_ID = "custom"
    const val DEEPSEEK_ID = "deepseek"

    /** 由官方账号登录成功后程序写入，也可在添加页手动选择。 */
    const val DEEPSEEK_ACCOUNT_ID = "deepseek_account"

    /** OpenCode Go：OpenAI Chat Completions 兼容，需要稳定的 session 请求头。 */
    const val OPENCODE_GO_ID = "opencode_go"

    val deepSeek = LlmProvider(
        id = DEEPSEEK_ID,
        displayName = "DeepSeek",
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-flash",
    )

    val deepSeekAccount = LlmProvider(
        id = DEEPSEEK_ACCOUNT_ID,
        displayName = "官方账号",
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-flash",
    )

    val opencodeGo = LlmProvider(
        id = OPENCODE_GO_ID,
        displayName = "OpenCode Go",
        baseUrl = "https://opencode.ai/inference/go/openai/v1",
        defaultModel = "",
    )

    /** 「选择厂商」里列出的预设；自定义厂商单独作为一项。 */
    val presets: List<LlmProvider> = listOf(deepSeek, deepSeekAccount, opencodeGo)

    fun byId(id: String): LlmProvider? =
        presets.firstOrNull { it.id == id }
            ?: deepSeekAccount.takeIf { id == DEEPSEEK_ACCOUNT_ID }

    /** 卡片与表单标题用的展示名：未知预设回退到用户填写的名称。 */
    fun displayName(providerId: String, fallback: String): String =
        byId(providerId)?.displayName ?: fallback.ifBlank { "自定义厂商" }

    /** 新配置的默认 API 格式；OpenCode Go 与官方账号固定 Chat Completions。 */
    fun defaultApiFormat(providerId: String?): LlmApiFormat = when (providerId) {
        DEEPSEEK_ACCOUNT_ID, OPENCODE_GO_ID -> LlmApiFormat.CHAT_COMPLETIONS
        else -> LlmApiFormat.AUTO
    }
}

/** 官方账号配置的 upsert 决策；纯逻辑，便于 JVM 单测。 */
sealed interface DeepSeekAccountUpsertPlan {
    data object UpdateExisting : DeepSeekAccountUpsertPlan
    data object CreateNew : DeepSeekAccountUpsertPlan
    data object Full : DeepSeekAccountUpsertPlan
}

fun planDeepSeekAccountUpsert(
    existingAccountIds: List<String?>,
    accountId: String?,
    totalConfigs: Int,
    maxSlots: Int = LlmConfigPolicy.MAX_SLOTS,
): DeepSeekAccountUpsertPlan = when {
    existingAccountIds.any { it == accountId } -> DeepSeekAccountUpsertPlan.UpdateExisting
    totalConfigs < maxSlots -> DeepSeekAccountUpsertPlan.CreateNew
    else -> DeepSeekAccountUpsertPlan.Full
}

/** 指定账号对应的配置 id；没有则 null，删除时只影响这一条。 */
fun deepSeekAccountConfigId(configs: List<LlmConfig>, accountId: String?): String? =
    configs.firstOrNull { it.isDeepSeekAccount && it.accountId == accountId }?.id

/** 表单逐字段错误；null 表示该字段通过。 */
data class LlmFieldErrors(
    val name: String? = null,
    val baseUrl: String? = null,
    val model: String? = null,
    val apiKey: String? = null,
) {
    val hasError: Boolean get() = name != null || baseUrl != null || model != null || apiKey != null
}

/**
 * 纯逻辑策略：槽位上限、Key 脱敏与表单校验。
 *
 * 不依赖 Android，可直接 JVM 单测；加密落盘由 [LlmConfigStore] 负责，
 * 这里只保证写进存储之前的数据形状是对的。
 */
object LlmConfigPolicy {
    const val MAX_SLOTS = 5

    private const val NAME_LIMIT = 40
    private const val MODEL_LIMIT = 120
    private const val URL_LIMIT = 300
    private val HTTP_URL = Regex("""^https?://[^\s/]+(/\S*)?$""", RegexOption.IGNORE_CASE)

    fun canAdd(count: Int): Boolean = count in 0 until MAX_SLOTS

    /** 只保留末 4 位；不超过 4 位的密钥整串遮蔽，否则「脱敏」反而暴露全部。 */
    fun maskKey(raw: String): String {
        val key = raw.trim()
        if (key.isEmpty()) return ""
        if (key.length <= 4) return "••••"
        return "••••" + key.takeLast(4)
    }

    /** 去掉首尾空白与末尾斜杠，避免拼接口时出现 `//chat/completions`。 */
    fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    /**
     * @param custom 自定义厂商才校验名称与 Base URL；预设由目录提供。
     * @param requireApiKey 新增必填；编辑时留空表示沿用旧密钥。
     */
    fun validate(
        custom: Boolean,
        name: String,
        baseUrl: String,
        model: String,
        apiKey: String,
        requireApiKey: Boolean,
    ): LlmFieldErrors = LlmFieldErrors(
        name = validateName(name, requireNonBlank = custom),
        baseUrl = if (custom) validateBaseUrl(baseUrl) else null,
        model = validateModel(model),
        apiKey = if (requireApiKey) validateApiKey(apiKey) else null,
    )

    private fun validateName(name: String, requireNonBlank: Boolean): String? {
        val value = name.trim()
        return when {
            requireNonBlank && value.isEmpty() -> "请填写厂商名称"
            value.length > NAME_LIMIT -> "名称最多 $NAME_LIMIT 个字符"
            else -> null
        }
    }

    private fun validateBaseUrl(baseUrl: String): String? {
        val value = normalizeBaseUrl(baseUrl)
        return when {
            value.isEmpty() -> "请填写 Base URL"
            value.length > URL_LIMIT -> "地址最多 $URL_LIMIT 个字符"
            !HTTP_URL.matches(value) -> "地址需以 http:// 或 https:// 开头"
            else -> null
        }
    }

    private fun validateModel(model: String): String? {
        val value = model.trim()
        return when {
            value.isEmpty() -> "请填写模型名"
            value.length > MODEL_LIMIT -> "模型名最多 $MODEL_LIMIT 个字符"
            else -> null
        }
    }

    private fun validateApiKey(apiKey: String): String? =
        if (apiKey.trim().isEmpty()) "请填写 API Key" else null
}
