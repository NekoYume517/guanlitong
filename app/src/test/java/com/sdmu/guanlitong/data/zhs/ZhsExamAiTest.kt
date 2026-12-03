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

    private val numeric = ZhsExamQuestion(
        eid = "Q4==", typeId = ZhsExamQuestion.TYPE_SINGLE, title = "<p>数字选项</p>",
        options = listOf(
            ZhsExamOption("n2", "2"),
            ZhsExamOption("n5", "5"),
            ZhsExamOption("n3", "3"),
            ZhsExamOption("n4", "4"),
        ),
    )

    @Test
    fun numericOptionAnswersAreMatched() {
        // 选项原文就是纯数字时，模型各种常见回法都要命中文本为「5」的选项。
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "5"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "答案 5"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "答案：5"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "选5"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "第5条"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "第五条"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "第五"))
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "选项五"))
        assertEquals(listOf("n2"), ZhsExamAi.normalize(numeric, "第二"))
    }

    @Test
    fun numericSingleChoiceRejectsTwoNumbers() {
        // 单选一次只能落一个选项，出现两个数字视为不确定。
        assertTrue(ZhsExamAi.normalize(numeric, "5和3").isEmpty())
    }

    @Test
    fun numericMultiChoiceMatchesSeveralNumbers() {
        val multiNumeric = ZhsExamQuestion(
            eid = "Q5==", typeId = ZhsExamQuestion.TYPE_MULTI, title = "<p>数字多选</p>",
            options = listOf(
                ZhsExamOption("m2", "2"),
                ZhsExamOption("m5", "5"),
                ZhsExamOption("m3", "3"),
                ZhsExamOption("m4", "4"),
            ),
        )
        assertEquals(listOf("m2", "m4"), ZhsExamAi.normalize(multiNumeric, "2、4"))
        assertEquals(listOf("m2", "m4"), ZhsExamAi.normalize(multiNumeric, "2,4"))
    }

    @Test
    fun requestTimeoutAndMessageAreConsistent() {
        assertEquals(20_000L, ZhsExamAi.REQUEST_TIMEOUT_MS)
        assertEquals("模型响应超时", ZhsExamAi.TIMEOUT_MESSAGE)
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
        assertTrue(prompt.contains("之前选「A」（甲）被判错了"))
        assertTrue(prompt.contains("请换一个选项，只回一个字母"))
        assertTrue(prompt.contains("甲"))
        assertTrue(prompt.contains("只输出选项字母"))
    }

    @Test
    fun promptListsMultipleTriedCombinations() {
        // 多组已判错：逐行给出「字母（文字）」。
        val prompt = ZhsExamAi.prompt(single, listOf(listOf("甲"), listOf("乙", "丙")))
        assertTrue(prompt.contains("已判错的组合："))
        assertTrue(prompt.contains("- A（甲）"))
        assertTrue(prompt.contains("- B、C（乙、丙）"))
        assertTrue(prompt.contains("请给出一个与它们都不同的组合"))
        assertTrue(prompt.contains("只输出选项字母"))
    }

    @Test
    fun promptCombosShowLettersAndText() {
        // 已判错组合必须同时带字母和文字，不能只给文字让模型瞎找。
        val prompt = ZhsExamAi.prompt(multi, listOf(listOf("乙", "丙")))
        assertTrue(prompt.contains("已判错的组合："))
        assertTrue(prompt.contains("B、C"))
        assertTrue(prompt.contains("乙、丙"))
        assertTrue(prompt.contains("B、C（乙、丙）"))
        assertTrue(prompt.contains("多选题回全部正确字母并按字母顺序连写"))
    }

    @Test
    fun promptWarnsWhenAllOptionsWereTried() {
        val prompt = ZhsExamAi.prompt(multi, listOf(listOf("甲", "乙", "丙", "丁")))
        assertTrue(prompt.contains("全选也错，说明至少有一个选项是错的"))
    }

    @Test
    fun systemPromptNeverAsksTheModelToLeaveItBlank() {
        // 曾因「不确定时输出空字符串」让模型真的回空，界面只能显示通用兜底。
        assertTrue(!ZhsExamAi.SYSTEM.contains("不确定时输出空字符串"))
        assertTrue(ZhsExamAi.SYSTEM.contains("绝对不要留空"))
        // 字母作答的约束必须保留。
        assertTrue(ZhsExamAi.SYSTEM.contains("按字母顺序连写"))
        // 多选不要输出选项文字、不要解释。
        assertTrue(ZhsExamAi.SYSTEM.contains("不要输出选项文字"))
        assertTrue(ZhsExamAi.SYSTEM.contains("不要解释"))
    }

    private val singleText = ZhsExamQuestion(
        eid = "Q6==", typeId = ZhsExamQuestion.TYPE_SINGLE, title = "<p>单选原文</p>",
        options = listOf(ZhsExamOption("s1", "团队意识"), ZhsExamOption("s2", "沟通能力")),
    )
    private val multiText = ZhsExamQuestion(
        eid = "Q7==", typeId = ZhsExamQuestion.TYPE_MULTI, title = "<p>多选原文</p>",
        options = listOf(
            ZhsExamOption("t1", "团队意识"),
            ZhsExamOption("t2", "具备良好的职业精神"),
            ZhsExamOption("t3", "沟通能力"),
        ),
    )

    @Test
    fun plainAndConcatenatedLetters() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "B"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "ABD"))
        // 空格分隔的连写字母。
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "A B D"))
    }

    @Test
    fun delimitedLettersOfEveryKind() {
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "A、B、D"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "A,B,D"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "A/B/D"))
        assertEquals(listOf("1", "2"), ZhsExamAi.normalize(multi, "A和B"))
        assertEquals(listOf("1", "2"), ZhsExamAi.normalize(multi, "A及B"))
        assertEquals(listOf("1", "2"), ZhsExamAi.normalize(multi, "A与B"))
    }

    @Test
    fun lettersWithPrefixesAndSuffixes() {
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "答案是B"))
        assertEquals(listOf("1", "3"), ZhsExamAi.normalize(multi, "答案：A、C"))
        assertEquals(listOf("1", "2", "4"), ZhsExamAi.normalize(multi, "正确选项是ABD"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "选B"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "选项B"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "B选项"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(single, "我认为答案是B"))
    }

    @Test
    fun optionOriginalTextMultipleIsMatched() {
        // 多选：多个选项原文用顿号/和/与连接。
        assertEquals(listOf("t1", "t2"), ZhsExamAi.normalize(multiText, "团队意识、具备良好的职业精神"))
        assertEquals(listOf("t1", "t2"), ZhsExamAi.normalize(multiText, "团队意识和具备良好的职业精神"))
        assertEquals(listOf("t1", "t3"), ZhsExamAi.normalize(multiText, "团队意识与沟通能力"))
    }

    @Test
    fun mixedLetterAndTextPrefersLetter() {
        // 「A、团队意识」：字母优先，命中 A 对应的选项。
        assertEquals(listOf("s1"), ZhsExamAi.normalize(singleText, "A、团队意识"))
    }

    @Test
    fun judgeYesNoAndEnglishAreMapped() {
        assertEquals(listOf("1"), ZhsExamAi.normalize(judge, "是"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "否"))
        assertEquals(listOf("1"), ZhsExamAi.normalize(judge, "true"))
        assertEquals(listOf("2"), ZhsExamAi.normalize(judge, "false"))
    }

    @Test
    fun numericAnswerWithoutSpacesIsMatched() {
        // 「答案5」这种无空格写法也要命中文本为「5」的选项。
        assertEquals(listOf("n5"), ZhsExamAi.normalize(numeric, "答案5"))
    }
}
