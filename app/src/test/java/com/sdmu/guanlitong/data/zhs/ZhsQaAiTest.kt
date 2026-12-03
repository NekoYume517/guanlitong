package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI 提示词与文本清洗：课程/问题上下文、已有回答截断、HTML 去噪。 */
class ZhsQaAiTest {

    @Test
    fun questionPromptCarriesCourseContext() {
        val prompt = ZhsQaAi.questionPrompt("形势与政策", "王海军", "中国人民大学")

        assertTrue(prompt.contains("形势与政策"))
        assertTrue(prompt.contains("王海军"))
        assertTrue(prompt.contains("中国人民大学"))
        assertTrue(prompt.contains("问题"))
    }

    @Test
    fun questionPromptFallsBackWhenCourseNameBlank() {
        val prompt = ZhsQaAi.questionPrompt("   ")
        assertTrue(prompt.contains("未命名课程"))
        assertFalse(prompt.contains("；授课教师："))
    }

    @Test
    fun answerPromptIncludesQuestionAndLimitsContext() {
        val prompt = ZhsQaAi.answerPrompt(
            courseName = "大学生心理健康",
            question = "什么是自我效能感？",
            existingAnswers = (1..8).map { "回答$it" },
        )

        assertTrue(prompt.contains("大学生心理健康"))
        assertTrue(prompt.contains("什么是自我效能感"))
        assertTrue(prompt.contains("1. 回答1"))
        assertTrue(prompt.contains("5. 回答5"))
        assertFalse(prompt.contains("6. 回答6"))
    }

    @Test
    fun answerPromptSkipsEmptyExistingAnswers() {
        val prompt = ZhsQaAi.answerPrompt(
            courseName = "课程",
            question = "问题",
            existingAnswers = listOf("", "  "),
        )
        assertFalse(prompt.contains("已有回答"))
    }

    @Test
    fun cleanStripsHtmlTagsAndEntities() {
        val cleaned = ZhsQaAi.clean("<p>第一行&nbsp;内容</p><br/>第二行 &amp; 更多")

        assertEquals("第一行 内容\n第二行 & 更多", cleaned)
    }

    @Test
    fun cleanCollapsesBlankLinesAndTrims() {
        val cleaned = ZhsQaAi.clean("  段落一\n\n\n\n段落二  \r\n")
        assertEquals("段落一\n\n段落二", cleaned)
    }

    @Test
    fun appendableDeltaDropsNullAndBlankShards() {
        assertEquals(null, ZhsQaAi.appendableDelta("null"))
        assertEquals(null, ZhsQaAi.appendableDelta(" null "))
        assertEquals(null, ZhsQaAi.appendableDelta("NULL"))
        assertEquals(null, ZhsQaAi.appendableDelta(""))
        assertEquals(null, ZhsQaAi.appendableDelta("  \n "))
    }

    @Test
    fun appendableDeltaKeepsRealText() {
        assertEquals("知识点", ZhsQaAi.appendableDelta("知识点"))
        assertEquals("值可以是 null 或数字", ZhsQaAi.appendableDelta("值可以是 null 或数字"))
    }

    @Test
    fun cleanDropsStandaloneNullLines() {
        val cleaned = ZhsQaAi.clean("第一行\nnull\n第二行\nNULL\n")
        assertEquals("第一行\n第二行", cleaned)
    }

    @Test
    fun questionSystemForbidsTeacherAddressing() {
        assertTrue(ZhsQaAi.QUESTION_SYSTEM.contains("不要称呼老师"))
        assertTrue(ZhsQaAi.QUESTION_SYSTEM.contains("直接提问"))
    }

    @Test
    fun sanitizeQuestionStripsAddressing() {
        assertEquals("什么是自我效能感？", ZhsQaAi.sanitizeQuestion("老师，什么是自我效能感？"))
        assertEquals("这门课怎么复习？", ZhsQaAi.sanitizeQuestion("老师您好，这门课怎么复习？"))
        assertEquals("第三章的重点是什么？", ZhsQaAi.sanitizeQuestion("同学: 第三章的重点是什么？"))
        assertEquals("什么是自我效能感？", ZhsQaAi.sanitizeQuestion("什么是自我效能感？"))
    }

    @Test
    fun looksIncompleteDetectsTruncation() {
        assertTrue(ZhsQaAi.looksIncomplete("如何从形势与"))
        assertTrue(ZhsQaAi.looksIncomplete("课程内容和"))
        assertTrue(ZhsQaAi.looksIncomplete("什么是", stopReason = "length"))
        assertTrue(ZhsQaAi.looksIncomplete("这是完整的问题？", stopReason = "max_tokens"))
        assertFalse(ZhsQaAi.looksIncomplete("什么是自我效能感？", stopReason = "stop"))
        assertFalse(ZhsQaAi.looksIncomplete("第三章的重点是什么", stopReason = "stop"))
    }

    @Test
    fun looksIncompleteAcceptsCompleteShortAnswers() {
        assertFalse(ZhsQaAi.looksIncomplete("对"))
        assertFalse(ZhsQaAi.looksIncomplete("正确"))
        assertFalse(ZhsQaAi.looksIncomplete("可以"))
        assertFalse(ZhsQaAi.looksIncomplete("是"))
        assertFalse(ZhsQaAi.looksIncomplete("好"))
        // 带句号的短句也是完整的。
        assertFalse(ZhsQaAi.looksIncomplete("对。"))
        assertFalse(ZhsQaAi.looksIncomplete("是这样。"))
    }

    @Test
    fun looksIncompleteStillRejectsHalfSentences() {
        // 「因为」是半句开头，不能当成完整短答放过。
        assertTrue(ZhsQaAi.looksIncomplete("因为"))
        assertTrue(ZhsQaAi.looksIncomplete("所以"))
        // 显式 length 即便文本看着完整也判不完整。
        assertTrue(ZhsQaAi.looksIncomplete("对", stopReason = "length"))
        // 悬空词结尾仍按不完整处理。
        assertTrue(ZhsQaAi.looksIncomplete("这个概念的"))
        // 长句但没有终止标点、且不是纯中文/数字（带英文/符号）仍按不完整。
        assertTrue(ZhsQaAi.looksIncomplete("A"))
    }

    @Test
    fun sanitizeQuestionStripsAddressingAndGreetings() {
        assertEquals("什么是自我效能感？", ZhsQaAi.sanitizeQuestion("老师，请问什么是自我效能感？"))
        assertEquals("这门课怎么复习？", ZhsQaAi.sanitizeQuestion("您好，这门课怎么复习？"))
        assertEquals("第一章讲了什么？", ZhsQaAi.sanitizeQuestion("助教：第一章讲了什么？"))
    }

    @Test
    fun answerPromptWithExistingAnswersKeepsQuestion() {
        val prompt = ZhsQaAi.answerPrompt(
            courseName = "课程",
            question = "问题一",
            existingAnswers = listOf("别人答的 A", "别人答的 B"),
            maxContextAnswers = 2,
        )
        assertTrue(prompt.contains("问题一"))
        assertTrue(prompt.contains("1. 别人答的 A"))
        assertTrue(prompt.contains("2. 别人答的 B"))
    }

    @Test
    fun answerPromptTruncatesToMaxContextAnswers() {
        val prompt = ZhsQaAi.answerPrompt(
            courseName = "课程",
            question = "问题",
            existingAnswers = (1..6).map { "回答$it" },
            maxContextAnswers = 3,
        )
        assertTrue(prompt.contains("3. 回答3"))
        assertFalse(prompt.contains("4. 回答4"))
    }

    @Test
    fun cleanStripsMarkdownMarkersButKeepsText() {
        val cleaned = ZhsQaAi.clean(
            "# 标题\n- 第一点\n* 第二点\n**加粗正文**\n`代码`\n普通段落",
        )
        assertEquals("标题\n第一点\n第二点\n加粗正文\n代码\n普通段落", cleaned)
    }

    @Test
    fun failureMessageIsReadableAndBounded() {
        assertEquals("AI 请求失败", ZhsQaAi.failureMessage(null))
        assertEquals("AI 请求失败", ZhsQaAi.failureMessage("   "))
        assertEquals("AI 请求超时，请稍后重试", ZhsQaAi.failureMessage("read timed out"))
        assertEquals("AI 服务返回错误（HTTP 429），请稍后重试", ZhsQaAi.failureMessage("请求失败（HTTP 429）"))
        assertEquals("网络连接失败，请检查网络后重试", ZhsQaAi.failureMessage("无法连接模型服务"))
        assertEquals(
            "AI 服务未配置或密钥无效，请检查大模型设置",
            ZhsQaAi.failureMessage("invalid api key"),
        )
        // 未知长消息截断到上限，保留开头。
        val long = "服务端异常：" + "详情".repeat(300)
        val message = ZhsQaAi.failureMessage(long)
        assertTrue(message.length <= ZhsQaAi.FAILURE_MESSAGE_MAX)
        assertTrue(message.startsWith("服务端异常："))
        assertTrue(message.endsWith("…"))
    }

    @Test
    fun promptsLimitLengthAndAnswerFormat() {
        assertTrue(ZhsQaAi.QUESTION_SYSTEM.contains("40–60 字"))
        assertTrue(ZhsQaAi.ANSWER_SYSTEM.contains("100 个中文字"))
        assertTrue(ZhsQaAi.ANSWER_SYSTEM.contains("纯文本"))
        assertTrue(ZhsQaAi.ANSWER_SYSTEM.contains("不要 Markdown"))
    }

    @Test
    fun systemPromptsDoNotLeakIdentityOrSecrets() {
        listOf(ZhsQaAi.QUESTION_SYSTEM, ZhsQaAi.ANSWER_SYSTEM).forEach { system ->
            assertFalse(system.contains("api", ignoreCase = true))
            assertFalse(system.contains("key", ignoreCase = true))
            assertFalse(system.contains("账号"))
        }
    }

    @Test
    fun looksIncompleteKeepsOrdinaryChineseEndingComplete() {
        // 以普通汉字收尾的完整短句，不能被「悬空词」误判成半句。
        assertFalse(ZhsQaAi.looksIncomplete("这一章的重点是拥塞控制"))
        assertFalse(ZhsQaAi.looksIncomplete("正确"))
        assertFalse(ZhsQaAi.looksIncomplete("TCP 是面向连接的协议。"))
        // stopReason 为空时，以判断/连接词收尾仍按半句处理，不放宽。
        assertTrue(ZhsQaAi.looksIncomplete("这一章的重点是"))
        assertTrue(ZhsQaAi.looksIncomplete("所以"))
        // 显式 length 优先判不完整。
        assertTrue(ZhsQaAi.looksIncomplete("答案", stopReason = "length"))
    }

    @Test
    fun cleanStripsEachMarkdownMarker() {
        assertEquals("加粗", ZhsQaAi.clean("**加粗**"))
        assertEquals("标题", ZhsQaAi.clean("# 标题"))
        assertEquals("列表", ZhsQaAi.clean("- 列表"))
        assertEquals("代码", ZhsQaAi.clean("`代码`"))
    }

    @Test
    fun sanitizeQuestionDropsTeacherAddressing() {
        assertEquals("什么是三次握手？", ZhsQaAi.sanitizeQuestion("老师，什么是三次握手？"))
    }
}