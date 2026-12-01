package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 答卷草稿 JSON 编解码与草稿合并。 */
class CxSelfTestDraftTest {

    private fun page(): CxSelfTestAnswerPage = CxSelfTestAnswerPage(
        courseId = "c", classId = "k", cpi = "p", examId = "e",
        testPaperId = "e", testUserRelationId = "r",
        saveUrl = "", formInputs = emptyMap(),
        questions = listOf(
            CxSelfTestQuestion("101", 1, CxSelfTestQType.SINGLE, "单选题", "题1", listOf(CxSelfTestOption("A", "甲"))),
            CxSelfTestQuestion("102", 2, CxSelfTestQType.MULTI, "多选题", "题2", listOf(CxSelfTestOption("A", "甲"))),
        ),
        enc = "", remainTimeParam = "", lastUpdateTime = "", total = 2,
    )

    @Test
    fun draftJsonRoundTrip() {
        val draft = encodeDraft(mapOf("101" to "A", "102" to "AB"), currentPage = 1, updatedAtMs = 123)
        val decoded = decodeDraft(draft)
        assertEquals(mapOf("101" to "A", "102" to "AB"), decoded?.answers)
        assertEquals(1, decoded?.currentPage)
        assertEquals(123L, decoded?.updatedAtMs)
        assertNull(decodeDraft("not json"))
    }

    @Test
    fun localDraftWinsOverPageAnswers() {
        val existing = mapOf(0 to "B")
        val draft = CxSelfTestAnswerDraft(mapOf("101" to "A", "102" to "AB"), 0, 1)
        val merged = mergeDraftIntoAnswers(page(), existing, draft)
        // 本地草稿优先；页面空值不覆盖本地。
        assertEquals("A", merged[0])
        assertEquals("AB", merged[1])
    }

    @Test
    fun pageExistingAnswersBecomeInitialAnswers() {
        val base = page()
        val withServerAnswers = base.copy(
            questions = listOf(
                base.questions[0].copy(existingAnswer = "A"),
                base.questions[1].copy(type = CxSelfTestQType.FILL, fillCount = 1),
            ),
            formInputs = base.formInputs + mapOf("answerEditor1021" to "填空答案"),
        )
        val initial = initialAnswersFromPage(withServerAnswers)
        assertEquals("A", initial[0])
        assertEquals("填空答案", initial[1])
    }

    @Test
    fun draftValuesAreNotLoggedOrCarryTokens() {
        val json = encodeDraft(mapOf("101" to "A"), 0, 100)
        // 草稿只含答案/页码/时间，不应出现 enc/token 字段。
        assertEquals(false, json.contains("enc"))
        assertEquals(false, json.contains("token"))
    }
}