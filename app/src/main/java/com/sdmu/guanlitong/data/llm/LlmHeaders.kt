package com.sdmu.guanlitong.data.llm

import java.util.UUID

/** OpenCode Go 需要的 session 头；id 只随配置保存，不打印。 */
fun openCodeHeaders(sessionId: String): Map<String, String> =
    linkedMapOf("x-opencode-session" to "ses_$sessionId")

fun newOpenCodeSessionId(): String =
    UUID.randomUUID().toString().replace("-", "").take(24)

/** 不允许被自定义请求头覆盖的标准头（大小写不敏感）。 */
val LLM_RESERVED_HEADERS: Set<String> = setOf(
    "authorization",
    "x-dsh-auth-token",
    "x-api-key",
    "host",
    "content-length",
    "transfer-encoding",
    "connection",
    "content-type",
)

data class LlmHeaderParseResult(
    val headers: Map<String, String> = emptyMap(),
    val error: String? = null,
)

private val HEADER_NAME = Regex("""^[!#$%&'*+.^_`|~0-9A-Za-z-]+$""")

/**
 * 解析「每行一个 Header-Name: value」的多行文本。
 * 空行与 `#` 注释跳过；错误只报告行号与规则，不回显 value。
 */
fun parseHeaders(text: String): LlmHeaderParseResult {
    val headers = LinkedHashMap<String, String>()
    text.lines().forEachIndexed { index, raw ->
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
        val colon = line.indexOf(':')
        if (colon <= 0) {
            return LlmHeaderParseResult(
                error = "第 ${index + 1} 行格式应为 Header-Name: value",
            )
        }
        val name = line.substring(0, colon).trim()
        val value = line.substring(colon + 1).trim()
        if (!HEADER_NAME.matches(name)) {
            return LlmHeaderParseResult(error = "第 ${index + 1} 行请求头名称不合法")
        }
        if (value.contains('\n') || value.contains('\r')) {
            return LlmHeaderParseResult(error = "第 ${index + 1} 行请求头值不能包含换行")
        }
        headers[name] = value
    }
    return LlmHeaderParseResult(headers)
}

/** 应用前清洗：丢掉保留头、非法名称与含换行的值。 */
fun sanitizeHeaders(headers: Map<String, String>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    headers.forEach { (rawName, value) ->
        val name = rawName.trim()
        if (!HEADER_NAME.matches(name)) return@forEach
        if (name.lowercase() in LLM_RESERVED_HEADERS) return@forEach
        if (value.contains('\n') || value.contains('\r')) return@forEach
        out[name] = value.trim()
    }
    return out
}

/** 编辑器回填：按名称排序，每行一条；不包含任何日志输出。 */
fun headersToText(headers: Map<String, String>): String =
    headers.entries
        .sortedBy { it.key.lowercase() }
        .joinToString("\n") { (name, value) -> "$name: $value" }
