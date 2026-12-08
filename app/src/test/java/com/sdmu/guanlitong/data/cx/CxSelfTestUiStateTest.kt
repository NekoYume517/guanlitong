package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Test

/** 答题卡状态、切页后的答案合并、提交字段与流式累加。 */
class CxSelfTestUiStateTest {

    @Test
    fun answerSheetMarksCurrentAnsweredAndUnanswered() {
        val statuses = answerSheetStatuses(
            total = 5,
            currentIndex = 2,
            answeredIndexes = setOf(0, 4),
        )
        assertEquals(
            listOf(
                CxAnswerCellStatus.ANSWERED,
                CxAnswerCellStatus.UNANSWERED,
                CxAnswerCellStatus.CURRENT,
                CxAnswerCellStatus.UNANSWERED,
                CxAnswerCellStatus.ANSWERED,
            ),
            statuses,
        )
    }

    @Test
    fun manualAnswerWinsOverAiOnMerge() {
        val merged = mergeAnswers(
            manual = mapOf(0 to "AB", 1 to ""),
            ai = mapOf(0 to "A", 1 to "C", 2 to "D"),
        )
        assertEquals("AB", merged[0])
        assertEquals("C", merged[1])
        assertEquals("D", merged[2])
    }

    @Test
    fun buildsSubmitFieldsForAnswerAndBlank() {
        val questions = listOf(
            CxSelfTestQuestion(
                id = "101",
                index = 1,
                type = CxSelfTestQType.SINGLE,
                typeName = "单选题",
                title = "题1",
                options = listOf(CxSelfTestOption("A", "甲"), CxSelfTestOption("B", "乙")),
            ),
            CxSelfTestQuestion(
                id = "102",
                index = 2,
                type = CxSelfTestQType.MULTI,
                typeName = "多选题",
                title = "题2",
                options = listOf(
                    CxSelfTestOption("A", "甲", value = "11"),
                    CxSelfTestOption("B", "乙", value = "12"),
                ),
            ),
        )
        val page = CxSelfTestAnswerPage(
            courseId = "c", classId = "k", cpi = "p", examId = "e",
            testPaperId = "e", testUserRelationId = "r",
            saveUrl = "", formInputs = mapOf("answers101" to "", "answers102" to ""),
            questions = questions, enc = "x", remainTimeParam = "r", lastUpdateTime = "t",
            total = 2,
        )
        val fields = buildSubmitAnswerFields(page, mapOf(0 to "B", 1 to "AB"))
        assertEquals("B", fields["answers101"])
        // 多选字母映射回选项原始 value，再拼接。
        assertEquals("1112", fields["answers102"])
    }

    @Test
    fun answerSnapshotRoundTrip() {
        val answers = mapOf(0 to "A", 2 to "AB", 3 to "填空")
        val encoded = encodeAnswersSnapshot(answers)
        assertEquals(answers, decodeAnswersSnapshot(encoded))
        assertEquals(emptyMap<Int, String>(), decodeAnswersSnapshot(""))
        assertEquals(emptyMap<Int, String>(), decodeAnswersSnapshot("not json"))
    }

    private val blankPage = CxSelfTestAnswerPage(
        courseId = "c", classId = "k", cpi = "p", examId = "e",
        testPaperId = "e", testUserRelationId = "r",
        saveUrl = "", formInputs = emptyMap(), questions = emptyList(),
        enc = "oldEnc", remainTimeParam = "100", lastUpdateTime = "1", total = 0,
    )

    @Test
    fun applySaveResultWritesBackEncAndTimers() {
        val updated = blankPage.applySaveResult(
            CxSelfTestSubmitResult(
                ok = true, enc = "newEnc", remainTimeParam = "99", lastUpdateTime = "12345",
            ),
        )
        assertEquals("newEnc", updated.enc)
        assertEquals("99", updated.remainTimeParam)
        assertEquals("12345", updated.lastUpdateTime)
    }

    @Test
    fun failedSaveDoesNotChangePage() {
        val updated = blankPage.applySaveResult(
            CxSelfTestSubmitResult(ok = false, enc = "bad", remainTimeParam = "1", lastUpdateTime = "2"),
        )
        assertEquals("oldEnc", updated.enc)
        assertEquals("100", updated.remainTimeParam)
        assertEquals("1", updated.lastUpdateTime)
    }

    @Test
    fun saveAnswerValueUsesOptionRawValue() {
        val question = CxSelfTestQuestion(
            id = "102", index = 2, type = CxSelfTestQType.MULTI, typeName = "多选题",
            title = "题", options = listOf(CxSelfTestOption("A", "甲", "11"), CxSelfTestOption("B", "乙", "12")),
        )
        assertEquals("1112", saveAnswerValue(question, "AB"))
    }

    @Test
    fun streamStateAccumulatesReasoningAndContent() {
        var state = CxSelfTestStreamState()
        state = appendReasoning(state, "先分析")
        state = appendReasoning(state, "再判断")
        state = appendContent(state, "AB")
        assertEquals("先分析再判断", state.reasoning)
        assertEquals("AB", state.content)
    }
}