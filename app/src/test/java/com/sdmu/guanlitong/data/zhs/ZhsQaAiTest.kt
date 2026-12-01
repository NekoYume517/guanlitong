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
}