package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 已答自测详情解析与导出：只保留正确答案。 */
class CxSelfTestExportParserTest {

    private val lookHtml = """
        <input id="answerId" name="answerId" value="171759027"/>
        <h3 class="tepytitH3">一. 多选题</h3>
        <ul class="maskSheetUl">
          <li data="890387064">1 <i class="right_icon"></i></li>
          <li data="890387065">2 <i class="wrong_icon"></i></li>
        </ul>
        <h3 class="tepytitH3">二. 填空题</h3>
        <ul class="maskSheetUl">
          <li data="890387066">1</li>
        </ul>
    """.trimIndent()

    private val questionHtml = """
        <div class="answerScroll singleQuesId" data="890387064">
          <div class="answerCon">
            <i class="qtContent">我国的根本政治制度是( )。</i>
            <div class="optionCon qtDetail">A. 人民代表大会制度</div>
            <div class="optionCon qtDetail">B. 政治协商制度</div>
            <div class="myanswer"><p class="stuAnswerContent">B</p></div>
          </div>
          <div class="greenColor correctAnswer rightAnswerContent">A</div>
          <p class="knowPoints">0.8-1.0 (易)</p>
          <div class="qtAnalysis">人民代表大会制度是根本政治制度。</div>
        </div>
    """.trimIndent()

    @Test
    fun parsesAnswerCardAndQuestionTypes() {
        val look = CxSelfTestExportParser.parseLookPage(lookHtml)
        assertEquals("171759027", look.answerId)
        assertEquals(listOf("890387064", "890387065", "890387066"), look.cards.map { it.qid })
        assertEquals(listOf("多选题", "多选题", "填空题"), look.cards.map { it.typeLabel })
        assertEquals("right_icon", look.cards[0].icon)
        assertEquals("wrong_icon", look.cards[1].icon)
    }

    @Test
    fun parsesQuestionAndKeepsCorrectAnswerOnly() {
        val q = CxSelfTestExportParser.parseQuestion(questionHtml, 1, "多选题")!!
        assertEquals("多选题", q.type)
        assertTrue(q.title.contains("根本政治制度"))
        assertEquals(listOf("A. 人民代表大会制度", "B. 政治协商制度"), q.options)
        assertEquals("A", q.correctAnswer)
        assertEquals("人民代表大会制度是根本政治制度。", q.analysis)
        assertEquals("0.8-1.0 (易)", q.difficulty)
    }

    @Test
    fun markdownContainsCorrectAnswerAndNoMyAnswer() {
        val export = CxSelfTestExport(
            id = "e1", accountKey = "k", courseName = "课程", title = "自测",
            exportedAtMs = 1L,
            questions = listOf(
                CxSelfTestExportQuestion(
                    index = 1, type = "多选题", title = "题干", options = listOf("A. 甲"),
                    correctAnswer = "A",
                ),
            ),
        )
        val md = CxSelfTestExportParser.toMarkdown(export)
        assertTrue(md.contains("# 自测"))
        assertTrue(md.contains("**正确答案**：A"))
        assertTrue(md.contains("- A. 甲"))
        assertFalse(md.contains("我的答案"))
        assertFalse(md.contains("B. 乙"))
    }

    @Test
    fun jsonOmitsAccountAndLocalId() {
        val export = CxSelfTestExport(
            id = "e1", accountKey = "secret", courseName = "课程", title = "自测",
            exportedAtMs = 1L,
            questions = listOf(
                CxSelfTestExportQuestion(1, "单选题", "题干", listOf("A. 甲"), "A"),
            ),
        )
        val json = CxSelfTestExportParser.toJson(export)
        assertTrue(json.contains("\"correctAnswer\": \"A\""))
        assertFalse(json.contains("secret"))
        assertFalse(json.contains("\"id\""))
    }
}
