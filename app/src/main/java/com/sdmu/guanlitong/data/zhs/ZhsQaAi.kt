package com.sdmu.guanlitong.data.zhs

import com.sdmu.guanlitong.data.llm.LlmAssistant

/**
 * 知到问答的 AI 提示词与文本清洗（纯逻辑，可 JVM 单测）。
 *
 * 只负责「生成文本」：提问与回答都由用户确认后再自己提交，AI 不直接调用知到
 * 任何写接口，避免触发风控。system prompt 不包含用户身份、账号或任何凭据。
 */
object ZhsQaAi {

    /** 提问：面向课程知识点，不称呼老师、不使用人称与个人信息。 */
    const val QUESTION_SYSTEM =
        "请围绕知到（智慧树）课程的知识点提出一个学生可能会问的问题。" +
            "直接提问，不要称呼老师或任何人，不要出现「老师」「同学」等称谓，也不要出现引号与编号，" +
            "语言自然、具体、可回答，控制在 40–60 字；只输出问题本身。"

    /**
     * 回答：纯文本、100 字以内。软限制，不硬切；超长时仍按完整文本处理。
     */
    const val ANSWER_SYSTEM =
        "你是知到（智慧树）课程的助教老师。请针对学生的问题给出简洁、准确、直接的回答。" +
            "只输出纯文本回答正文，不要 Markdown、标题、编号套话，不要客套，不要提及自己是 AI；" +
            "回答控制在 100 个中文字以内，优先讲清关键概念与结论。"

    /** 生成问题用的用户提示词。 */
    fun questionPrompt(
        courseName: String,
        teacher: String? = null,
        school: String? = null,
    ): String = buildString {
        append("课程：").append(courseName.trim().ifBlank { "未命名课程" })
        teacher?.trim()?.takeIf { it.isNotEmpty() }?.let { append("；授课教师：").append(it) }
        school?.trim()?.takeIf { it.isNotEmpty() }?.let { append("；学校：").append(it) }
        append("。请为这门课提一个学生常见的、与课程内容相关的问题。")
    }

    /**
     * 生成回答用的用户提示词。
     *
     * 已有回答只作为「别人怎么答」的参考，避免原样照抄重复内容。
     */
    fun answerPrompt(
        courseName: String,
        question: String,
        existingAnswers: List<String> = emptyList(),
        maxContextAnswers: Int = 5,
    ): String = buildString {
        append("课程：").append(courseName.trim().ifBlank { "未命名课程" })
        append("\n学生的问题：").append(clean(question))
        val context = existingAnswers
            .asSequence()
            .map(::clean)
            .filter { it.isNotEmpty() }
            .take(maxContextAnswers)
            .toList()
        if (context.isNotEmpty()) {
            append("\n已有回答（仅供参考，不要照抄）：\n")
            context.forEachIndexed { index, text -> append(index + 1).append(". ").append(text).append('\n') }
        }
        append("请直接回答这个问题。")
    }

    /**
     * 流式分片是否可追加到编辑框。
     *
     * 部分服务端把 JSON `null` 当字符串下发（`optString` 会得到 "null"），
     * 逐片追加会出现大量 `null`；这里统一过滤空白与单独的 null 分片，
     * 防止旧版本或异常分片污染用户看到/提交的内容。
     */
    fun appendableDelta(text: String): String? {
        if (text.isBlank()) return null
        if (text.trim().equals("null", ignoreCase = true)) return null
        return text
    }

    private val ADDRESSING = Regex("""^[\s　]*(老师|同学|助教)[，,：:、\s]*""")
    private val TEACHER_WORD = Regex("""(老师|同学|助教)[，,：:、]?""")
    private val GREETING = Regex("""^[\s　]*(您好|你好|请问)[，,：:、\s]*""")

    /**
     * 清洗生成/示例问题里的称呼：去掉「老师，」「同学，」等开头称呼与正文中的称谓。
     *
     * 知到网页的问题通常直接问知识点；带称谓会显得像私信。回答不经过这里。
     */
    fun sanitizeQuestion(text: String): String {
        var value = text.trim()
        value = ADDRESSING.replace(value, "")
        value = TEACHER_WORD.replace(value, "")
        value = GREETING.replace(value, "")
        return value.trim().trimStart('，', ',', '：', ':', '、', ' ')
    }

    private val TERMINAL = setOf('？', '?', '。', '！', '!', '…', '.', '；', ';')
    private val DANGLING = listOf(
        "的", "与", "和", "在", "从", "以及", "是", "了", "对", "为", "或", "但", "而",
        // 连接/引导词收尾同样是半句，不能因为「长度≥2 且纯中文」被当成完整短答。
        "所以", "因为", "但是", "而且", "并且", "如果", "虽然", "由于", "随着", "因此",
    )

    /** 本身就是完整回答的极短答句，不能因为短、或结尾像悬空词就被判成半句。 */
    private val COMPLETE_SHORT_ANSWERS = setOf(
        "对", "是", "可以", "正确", "是的", "对的", "没错", "好的", "好", "行", "能",
    )

    /**
     * 生成结果是否疑似被截断，不应直接发布。
     *
     * 推理模型会把 reasoning 计入 completion tokens，maxTokens 小时正文容易半句就
     * finish；这里结合 stopReason 与文本形态兜底：
     * - 显式 length / max_tokens → 不完整；
     * - 空文本 → 不完整；
     * - 有终止标点 → 完整；
     * - 已知的完整短答（「对」「正确」「可以」等）→ 完整；
     * - 以悬空词收尾 → 不完整；
     * - 长度 ≥ 2 且全是中文/数字 → 视为完整短答；
     * - 其余过短文本 → 不完整。
     */
    fun looksIncomplete(text: String, stopReason: String? = null): Boolean {
        val stop = stopReason.orEmpty().lowercase()
        if (stop.contains("length") || stop.contains("max_tokens")) return true
        val value = text.trim()
        if (value.isEmpty()) return true
        if (value.last() in TERMINAL) return false
        if (value in COMPLETE_SHORT_ANSWERS) return false
        if (DANGLING.any { value.endsWith(it) }) return true
        if (value.length >= 2 && value.all { it.isCjkOrDigit() }) return false
        return value.length < 6
    }

    private fun Char.isCjkOrDigit(): Boolean =
        code in 0x4E00..0x9FFF || isDigit()

    private val BR = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[^>]+>")
    private val MD_HEADING = Regex("""(?m)^[ \t]{0,3}#{1,6}[ \t]*""")
    private val MD_BULLET = Regex("""(?m)^[ \t]*[-*+][ \t]+""")
    private val MD_BOLD = Regex("""\*\*""")
    private val MD_CODE = Regex("`+")
    private val INNER_SPACES = Regex("[ \\t]{2,}")
    private val BLANK_LINES = Regex("\n{3,}")

    /**
     * 清洗 AI 或接口返回的文本：去 HTML 标签、常见实体、Markdown 标记、多余空白。
     *
     * 知到页面没接 Markdown 渲染，这里把纯文本整理到可以直接放进编辑框/提交的形状：
     * 行首 `#` 标题、`-`/`*` 列表标记与 `**`、反引号只去掉标记本身，保留正文。
     */
    fun clean(raw: String): String {
        var text = raw
            .replace(BR, "\n")
            .replace(TAG, " ")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        text = MD_HEADING.replace(text, "")
        text = MD_BOLD.replace(text, "")
        text = MD_BULLET.replace(text, "")
        text = MD_CODE.replace(text, "")
        text = text.replace(' ', ' ')
        text = text.replace("\r\n", "\n").replace('\r', '\n')
        text = text.lines()
            .map { INNER_SPACES.replace(it.trim(), " ") }
            .filterNot { it.equals("null", ignoreCase = true) }
            .joinToString("\n")
        text = BLANK_LINES.replace(text, "\n\n")
        return text.trim()
    }

    /** 失败文案里最多保留的原始字符数，避免把整段服务端报错直接铺到界面上。 */
    const val FAILURE_MESSAGE_MAX = 200

    /**
     * 把 [LlmStreamEvent.Failed] 的原始 message 转成用户能看懂的原因。
     *
     * 原始 message 可能来自不同厂商或底层连接，直接展示既难懂也可能很长；
     * 这里按网络 / 超时 / HTTP 状态 / 未配置 / 其它分类，其它情况截断到
     * [FAILURE_MESSAGE_MAX] 字并保留原文，空消息给兜底文案。
     */
    fun failureMessage(raw: String?): String {
        val message = raw?.trim().orEmpty()
        if (message.isEmpty()) return "AI 请求失败"
        if (message == LlmAssistant.NO_CONFIG_MESSAGE || message.contains("模型配置")) {
            return LlmAssistant.NO_CONFIG_MESSAGE
        }
        if (message.contains("超时") || message.contains("timeout", ignoreCase = true) ||
            message.contains("timed out", ignoreCase = true)
        ) {
            return "AI 请求超时，请稍后重试"
        }
        val httpStatus = HTTP_STATUS.find(message)?.groupValues?.getOrNull(1)
        if (httpStatus != null) {
            return "AI 服务返回错误（HTTP $httpStatus），请稍后重试"
        }
        if (message.contains("无法连接") || message.contains("连接") || message.contains("网络")) {
            return "网络连接失败，请检查网络后重试"
        }
        if (message.contains("Key", ignoreCase = true) || message.contains("密钥") ||
            message.contains("未配置") || message.contains("鉴权") || message.contains("401")
        ) {
            return "AI 服务未配置或密钥无效，请检查大模型设置"
        }
        return truncate(message, FAILURE_MESSAGE_MAX)
    }

    private val HTTP_STATUS = Regex("""HTTP\s*(\d{3})""", RegexOption.IGNORE_CASE)

    /** 超过 [max] 字时截断并加省略号，保留可读的开头。 */
    fun truncate(text: String, max: Int = FAILURE_MESSAGE_MAX): String {
        if (max <= 0) return ""
        val value = text.trim()
        if (value.length <= max) return value
        return value.take(max - 1) + "…"
    }
}