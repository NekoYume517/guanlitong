package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI 答案解析：越界字母、多选、代码块包裹、空回答都要能正确处理。 */
class ZhsExamAiTest {

    private val single = ZhsExamQuestion(
        eid = "Q1==", typeId = ZhsExamQuestion.TYPE_SINGLE, title = "<p>单选题</p>",
        options = listOf(ZhsExamOption("1", "甲"), ZhsExamOption("2", "乙"), ZhsExamOption("3", "丙")),
    )

    private val multi = ZhsExamQuestion(
        eid = "Q2==", typeId = ZhsExamQuestion.TYPE_MULTI, title = "<p>多选题</p>",
        options = listOf(
            ZhsExamOption("1", "甲"),
            ZhsExamOption("2", "乙"),
            ZhsExamOption("3", "丙"),
            ZhsExamOption("4", "丁"),
        ),
    )

    @Test
    fun singleChoiceMapsLetterToOptionId() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "B"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, " b "))
        assertEquals(listOf("3"), ZhsExamAi.normalize(single, "答案是：C"))
    }

    @Test
    fun singleChoiceRejectsMultipleLetters() {
        assertTrue(ZhsExamAi.normalize(single, "AB").isEmpty())
    }

    @Test
    fun outOfRangeLetterIsRejected() {
        // 只有 3 个选项，F 越界。
        assertTrue(ZhsExamAi.normalize(single, "F").isEmpty())
        assertTrue(ZhsExamAi.normalize(multi, "E").isEmpty())
    }

    @Test
    fun multiChoiceMapsAllLetters() {
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "A,B,D"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "ABD"))
        // 重复字母去重。
        assertEquals(listOf("1", "2"), ZhsExamAi.normalize(multi, "AAB"))
    }

    @Test
    fun codeFenceIsStripped() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "```\nB\n```"))
    }

    @Test
    fun emptyOrGarbageReturnsEmpty() {
        assertTrue(ZhsExamAi.normalize(single, "").isEmpty())
        assertTrue(ZhsExamAi.normalize(single, "不知道").isEmpty())
    }

    @Test
    fun promptCarriesTriedCombinations() {
        val prompt = ZhsExamAi.prompt(single, listOf(listOf("甲")))
        assertTrue(prompt.contains("这个题选「甲」是错误的"))
        assertTrue(prompt.contains("是错误的"))
        assertTrue(prompt.contains("请选择除前面答案之外的选项"))
        assertTrue(prompt.contains("甲"))
        assertTrue(prompt.contains("只输出选项字母"))
    }

    @Test
    fun promptListsMultipleTriedCombinations() {
        val prompt = ZhsExamAi.prompt(single, listOf(listOf("甲"), listOf("乙", "丙")))
        assertTrue(prompt.contains("这个题以下几种选法都是错误的："))
        assertTrue(prompt.contains("- 「甲」"))
        assertTrue(prompt.contains("- 「乙」、「丙」"))
        assertTrue(prompt.contains("请选择除前面答案之外的选项"))
        assertTrue(prompt.contains("只输出选项字母"))
    }

    @Test
    fun promptWarnsWhenAllOptionsWereTried() {
        val prompt = ZhsExamAi.prompt(multi, listOf(listOf("甲", "乙", "丙", "丁")))
        assertTrue(prompt.contains("全选也被判错过"))
    }
}
