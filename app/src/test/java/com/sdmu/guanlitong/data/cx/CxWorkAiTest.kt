package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 任务点 AI：题型校验与全局限速的纯逻辑。 */
class CxWorkAiTest {

    private fun question(
        type: CxWorkQType,
        options: List<CxWorkOption> = emptyList(),
        fillCount: Int = 1,
    ) = CxWorkQuestion(
        id = "100",
        index = 1,
        qtype = type,
        title = "题干",
        options = options,
        fillCount = fillCount,
    )

    private val abOptions = listOf(CxWorkOption("A", "甲"), CxWorkOption("B", "乙"), CxWorkOption("C", "丙"))

    @Test
    fun promptContainsTitleAndOptions() {
        val prompt = CxWorkAi.prompt(question(CxWorkQType.SINGLE, abOptions))
        assertTrue(prompt.contains("题干"))
        assertTrue(prompt.contains("A. 甲"))
        assertTrue(prompt.contains("单选题"))
    }

    @Test
    fun singleAnswerMustBeAnExistingOption() {
        assertEquals("B", CxWorkAi.normalize(question(CxWorkQType.SINGLE, abOptions), "答案是 B"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.SINGLE, abOptions), "Z"))
    }

    @Test
    fun multiAnswerRequiresTwoValidLetters() {
        assertEquals("AC", CxWorkAi.normalize(question(CxWorkQType.MULTI, abOptions), "C、A"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.MULTI, abOptions), "A"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.MULTI, abOptions), "AZ"))
    }

    @Test
    fun judgeAcceptsChineseAndEnglish() {
        assertEquals("true", CxWorkAi.normalize(question(CxWorkQType.JUDGE), "正确"))
        assertEquals("false", CxWorkAi.normalize(question(CxWorkQType.JUDGE), "false"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.JUDGE), "也许"))
    }

    @Test
    fun fillRequiresMatchingBlankCount() {
        assertEquals("北京|上海", CxWorkAi.normalize(question(CxWorkQType.FILL, fillCount = 2), "北京|上海"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.FILL, fillCount = 2), "北京"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.FILL), "含|分隔符"))
    }

    @Test
    fun unsupportedTypesAreSkipped() {
        assertNull(CxWorkAi.normalize(question(CxWorkQType.CONNECT), "A-B"))
        assertNull(CxWorkAi.normalize(question(CxWorkQType.SORT), "1234"))
    }

    @Test
    fun limiterWaitsForMinimumInterval() {
        assertEquals(0L, CxWorkAiLimiter.waitMs(lastAt = 0, now = 1_000))
        assertEquals(1_500L, CxWorkAiLimiter.waitMs(lastAt = 1_000, now = 2_500))
        assertEquals(0L, CxWorkAiLimiter.waitMs(lastAt = 1_000, now = 9_000))
        assertNotNull(CxWorkAiLimiter.waitMs(lastAt = 1_000, now = 1_000))
    }
}
