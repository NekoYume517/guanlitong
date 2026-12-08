package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 暂存/交卷字段严格对齐老项目 exam.py。 */
class CxSelfTestFormsTest {

    private val page = CxSelfTestAnswerPage(
        courseId = "244905125",
        classId = "152351671",
        cpi = "486368853",
        examId = "11515064",
        testPaperId = "11515064",
        testUserRelationId = "171758106",
        saveUrl = "https://mooc1-2.chaoxing.com/exam-ans/exam/test/reVersionSubmitTestNew?x=1",
        formInputs = mapOf(
            "testPaperId" to "11515064",
            "examRelationId" to "11515064",
            "testUserRelationId" to "171758106",
            "userId" to "405539101",
            "type890384149" to "1",
            "typeName890384149" to "多选题",
            "answers890384149" to "",
        ),
        questions = listOf(
            CxSelfTestQuestion(
                id = "890384149",
                index = 1,
                type = CxSelfTestQType.MULTI,
                typeName = "多选题",
                title = "题",
                options = listOf(CxSelfTestOption("A", "甲"), CxSelfTestOption("B", "乙")),
            ),
        ),
        enc = "encX",
        remainTimeParam = "1713",
        lastUpdateTime = "1796130488110",
        total = 1,
    )

    @Test
    fun saveAnswerFormMatchesOldExamFields() {
        val form = CxSelfTestForms.saveAnswerForm(page, "890384149", "AB", questionIndex = 0, nowMs = 123)
        val required = listOf(
            "courseId", "paperId", "testPaperId", "examCreateUserId", "testUserRelationId",
            "classId", "type", "enc", "remainTime", "tempSave", "timeOver", "encRemainTime",
            "encLastUpdateTime", "userId", "cpi", "examRelationId", "enterPageTime",
            "exitdtime", "monitorforcesubmit", "type890384149", "typeName890384149",
            "answer890384149", "answers890384149", "questionId", "start", "feedbackEnc",
        )
        required.forEach { assertTrue("missing $it", form.containsKey(it)) }
        assertEquals("AB", form["answer890384149"])
        assertEquals("AB", form["answers890384149"])
        assertEquals("1", form["type890384149"])
        assertEquals("多选题", form["typeName890384149"])
        assertEquals("123", form["enterPageTime"])
        assertEquals("0", form["start"])
        assertEquals("true", form["tempSave"])
    }

    @Test
    fun saveUrlHasPosAndOldSignParams() {
        val url = CxSelfTestForms.saveAnswerUrl(page, "890384149")
        assertTrue(url.startsWith("https://mooc1.chaoxing.com/exam-ans/exam/test/preview-save?"))
        assertTrue(url.contains("tempSave=true"))
        assertTrue(url.contains("qid=890384149"))
        assertTrue(url.contains("_csign=0"))
        assertTrue(url.contains("testUserRelationId=171758106"))
        // pos 由 CxSelfTestPos 提供时应原样拼接，不能再多一个 pos=
        val withPos = CxSelfTestForms.saveAnswerUrl(
            page,
            "890384149",
            CxSelfTestPos.getPos("405539101", "890384149", kotlin.random.Random(3), 123),
        )
        assertEquals(1, Regex("""[?&]pos=""").findAll(withPos).count())
    }

    @Test
    fun submitFormCarriesNoAnswerFields() {
        // 对照旧项目 exam.py：交卷只提交通用字段，答案完全依赖逐题 preview-save 暂存。
        val form = CxSelfTestForms.submitForm(page, nowMs = 456)
        assertEquals("false", form["tempSave"])
        assertEquals("456", form["enterPageTime"])
        assertTrue(form.keys.none { it.startsWith("answer") || it.startsWith("answers") })
        assertTrue(form.keys.none { it.startsWith("answerEditor") })
        assertEquals(
            "https://mooc1.chaoxing.com/exam-ans/exam/test/reVersionSubmitTestNew",
            CxSelfTestForms.submitUrl(page).substringBefore('?'),
        )
    }

    @Test
    fun saveFormSplitsMultiBlankFillIntoEditors() {
        val fillPage = page.copy(
            formInputs = mapOf(
                "type890384150" to "3",
                "typeName890384150" to "填空题",
                "answerEditor8903841501" to "",
                "answerEditor8903841502" to "",
            ),
            questions = listOf(
                CxSelfTestQuestion(
                    id = "890384150", index = 1, type = CxSelfTestQType.FILL,
                    typeName = "填空题", title = "题", options = emptyList(), fillCount = 2,
                ),
            ),
        )
        val form = CxSelfTestForms.saveAnswerForm(fillPage, "890384150", "北京|上海", questionIndex = 0)
        assertEquals("北京", form["answerEditor8903841501"])
        assertEquals("上海", form["answerEditor8903841502"])
        assertEquals("北京|上海", form["answer890384150"])
    }
}