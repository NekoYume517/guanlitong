package com.sdmu.guanlitong.data.cx

/**
 * 答题页解析失败时的诊断与脱敏（纯函数）。
 *
 * 真实手机端 DOM 可能与老考试不同；解析出 0 题时，把结构特征与**脱敏后的 HTML**
 * 给用户复制出来对照，避免盲改正则。
 */
object CxSelfTestDiagnostics {

    private const val MAX_COPY_CHARS = 200_000

    private val SENSITIVE_ATTRS = setOf(
        "enc", "token", "cookie", "userid", "answerid", "cpi",
        "testuserrelationid", "enc_task", "captchavalidate", "uid",
    )

    /** 页面里几个关键结构的出现次数，用于判断解析器该往哪调。 */
    fun features(html: String): List<Pair<String, Int>> = listOf(
        "questionLi" to count(html, """questionLi"""),
        "answerBg" to count(html, """answerBg"""),
        "submitTest" to count(html, """id="submitTest""""),
        "name=\"answer" to count(html, """name="answer"""),
        "mark_name" to count(html, """mark_name"""),
        "saveUrl" to count(html, """id="saveUrl""""),
        "phone/start" to count(html, """exam/phone/start"""),
    )

    fun redact(html: String): String {
        var result = html
        // 1) input 的敏感 value → REDACTED，保留 id/name/type 等结构。
        result = INPUT_TAG_RE.replace(result) { match ->
            val tag = match.value
            val id = attr(tag, "id")?.lowercase()
            val name = attr(tag, "name")?.lowercase()
            if ((id != null && id in SENSITIVE_ATTRS) || (name != null && name in SENSITIVE_ATTRS)) {
                tag.replace(VALUE_RE, """value="REDACTED"""")
            } else {
                tag
            }
        }
        // 2) URL / JS 里常见的敏感查询参数。
        result = QUERY_SECRET_RE.replace(result) { m -> "${m.groupValues[1]}=REDACTED" }
        return if (result.length <= MAX_COPY_CHARS) {
            result
        } else {
            result.take(MAX_COPY_CHARS) + "\n<!-- 已截断，共 ${result.length} 字符 -->"
        }
    }

    private fun count(html: String, pattern: String): Int =
        Regex(pattern).findAll(html).count()

    private fun attr(tag: String, name: String): String? =
        Regex("""[\s]$name="([^"]*)"""")
            .find(tag)?.groupValues?.get(1)

    private val INPUT_TAG_RE = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val VALUE_RE = Regex("""value="[^"]*"""")
    private val QUERY_SECRET_RE = Regex(
        """(enc_task|userId|answerId|cpi|enc|token|captchavalidate|uid)=([^&"'\s<>]+)""",
        RegexOption.IGNORE_CASE,
    )
}