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
    fun englishSentenceIsNotMisread() {
        // 旧实现会把 The answer is 的每个字母都抓出来，单选多字母后判空。
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "The answer is B"))
        // 小写独立字母也接受（模型常回小写），但英文单词不会被误读。
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "the answer is b."))
    }

    @Test
    fun markedAnswersAreParsed() {
        assertEquals(listOf("3"), ZhsExamAi.normalize(single, "答案是：C"))
        assertEquals(listOf("3"), ZhsExamAi.normalize(single, "答案 C"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "选择：B"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "B（乙）"))
    }

    @Test
    fun multiChoiceSupportsDelimitedLetters() {
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "A、B、D"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "答案：ABD"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "答案：A、B、D"))
    }

    @Test
    fun codeFenceWithAnswerMarkerIsParsed() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "```\n答案：B\n```"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "`B`"))
    }

    @Test
    fun singleChoiceStillRejectsTwoDelimitedLetters() {
        assertTrue(ZhsExamAi.normalize(single, "A、B").isEmpty())
    }

    private val judge = ZhsExamQuestion(
        eid = "Q3==", typeId = ZhsExamQuestion.TYPE_JUDGE, title = "<p>判断题</p>",
        options = listOf(ZhsExamOption("1", "正确"), ZhsExamOption("2", "错误")),
    )

    @Test
    fun optionTextIsParsedWhenModelRepeatsIt() {
        // 模型没回字母，而是原样回选项文本。
        assertEquals(listOf("1"), ZhsExamAi.normalize(judge, "正确"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "错误"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "乙"))
        // 带引号、括号、空白、大小写差异也能认。
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "「错误」"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, " 乙 "))
    }

    @Test
    fun markedOptionTextIsParsed() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "答案是乙"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "选项：乙"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "我认为答案是乙"))
    }

    @Test
    fun letterAnswersWithOptionPrefixAreParsed() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "选项B"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "答案选B"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "正确答案：B。"))
    }

    @Test
    fun judgeAnswersMapToTrueAndFalseOptions() {
        assertEquals(listOf("1"), ZhsExamAi.normalize(judge, "对"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "错"))
        assertEquals(listOf("1"), ZhsExamAi.normalize(judge, "√"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "×"))
        assertEquals(listOf("1"), ZhsExamAi.normalize(judge, "正确。"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "不正确"))
    }

    @Test
    fun multiChoiceAcceptsTwoOptionTexts() {
        assertEquals(listOf("1", "2"), ZhsExamAi.normalize(multi, "甲、乙"))
        assertEquals(listOf("1", "2"), ZhsExamAi.normalize(multi, "甲和乙"))
        assertEquals(listOf("1", "3", "4"), ZhsExamAi.normalize(multi, "甲\n丙\n丁"))
    }

    @Test
    fun outOfRangeLetterStillReturnsEmptyEvenIfTextMatches() {
        // 字母越界时必须判空，不能掉到选项原文兜底。
        assertTrue(ZhsExamAi.normalize(single, "F").isEmpty())
        assertTrue(ZhsExamAi.normalize(judge, "E").isEmpty())
        assertTrue(ZhsExamAi.normalize(multi, "E").isEmpty())
    }

    @Test
    fun singleChoiceStillRejectsMultipleParsedLetters() {
        assertTrue(ZhsExamAi.normalize(single, "AB").isEmpty())
        assertTrue(ZhsExamAi.normalize(judge, "AB").isEmpty())
    }

    @Test
    fun failureMessageIsFlattenedAndTruncated() {
        assertEquals("HTTP 401", ZhsExamAi.failureMessage(" HTTP\n401 "))
        assertEquals(200, ZhsExamAi.failureMessage("x".repeat(500)).length)
        assertEquals("", ZhsExamAi.failureMessage(null))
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

    @Test
    fun systemPromptNeverAsksTheModelToLeaveItBlank() {
        // 曾因「不确定时输出空字符串」让模型真的回空，界面只能显示通用兜底。
        assertTrue(!ZhsExamAi.SYSTEM.contains("不确定时输出空字符串"))
        assertTrue(ZhsExamAi.SYSTEM.contains("绝对不要留空"))
        // 字母作答的约束必须保留。
        assertTrue(ZhsExamAi.SYSTEM.contains("按字母顺序连写"))
    }
}
