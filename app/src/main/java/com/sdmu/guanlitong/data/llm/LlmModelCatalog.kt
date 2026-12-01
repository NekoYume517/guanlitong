package com.sdmu.guanlitong.data.llm

/** 一个模型在表单与卡片上需要的元信息；上下文统一按 128K 展示。 */
data class LlmModelInfo(
    val id: String,
    val displayName: String = id,
    val contextWindow: Int? = LlmModelCatalog.DEFAULT_CONTEXT_WINDOW,
    val supportsVision: Boolean = false,
)

/**
 * 已知模型能力与合并规则（纯 JVM）：
 *
 * 上下文固定为 [DEFAULT_CONTEXT_WINDOW]（128K），不读取厂商返回的 context 字段；
 * 图片能力优先用厂商返回的 `input_modalities`，其次保守的已知表，最后视为不支持。
 */
object LlmModelCatalog {

    const val DEFAULT_CONTEXT_WINDOW = 128_000

    /** 已知能力只覆盖常见系列，宁可未知也不要瞎猜。 */
    private fun knownVision(modelId: String, providerId: String): Boolean? {
        val id = modelId.lowercase()
        return when {
            id.contains("claude") -> true
            id.startsWith("gpt-4o") || id.startsWith("gpt-4.1") -> true
            // 实测 deepseek-flash 的 chat completion 可接收 image_url。
            id == "deepseek-flash" -> true
            id.startsWith("deepseek") ||
                providerId.equals(LlmProviders.DEEPSEEK_ID, ignoreCase = true) -> false
            else -> null
        }
    }

    fun infer(modelId: String, providerId: String): LlmModelInfo =
        infer(modelId, providerId, apiInputModalities = null)

    /**
     * @param apiInputModalities 厂商接口返回的输入模态；null 表示未返回，
     *   空列表表示明确没有。顶层与 architecture 的取值由调用方完成归一。
     */
    fun infer(
        modelId: String,
        providerId: String,
        apiInputModalities: List<String>?,
    ): LlmModelInfo {
        val id = modelId.trim()
        if (id.isEmpty()) {
            return LlmModelInfo(id = "", displayName = "")
        }
        val vision = if (apiInputModalities != null) {
            apiInputModalities.any { it.equals("image", ignoreCase = true) }
        } else {
            knownVision(id, providerId) ?: false
        }
        return LlmModelInfo(
            id = id,
            displayName = id,
            contextWindow = DEFAULT_CONTEXT_WINDOW,
            supportsVision = vision,
        )
    }

    /** 卡片与表单共用的紧凑上下文文案；未知返回 null，由调用方写「未知」。 */
    fun contextShort(contextWindow: Int?): String? {
        val value = contextWindow?.takeIf { it > 0 } ?: return null
        return when {
            value % 1_000_000 == 0 -> "${value / 1_000_000}M"
            value % 1_000 == 0 -> "${value / 1_000}K"
            else -> value.toString()
        }
    }
}
