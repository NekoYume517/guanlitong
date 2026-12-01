package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 答题页解析失败的诊断特征与脱敏。 */
class CxSelfTestDiagnosticsTest {

    private val html = """
        <form id="submitTest" action="/x?enc=SECRET&userId=123">
          <input type="hidden" id="enc" name="enc" value="SECRET_ENC">
          <input type="hidden" id="userId" name="userId" value="405539101">
          <input type="hidden" id="courseId" name="courseId" value="244905125">
          <input type="hidden" id="saveUrl" name="saveUrl" value="/save">
        </form>
        <div class="questionLi" data="1"><span class="answerBg"></span><h3 class="mark_name">题</h3></div>
        <div class="questionLi" data="2"></div>
        <input type="hidden" name="answer1" value="">
        <a href="/exam-ans/exam/phone/start?cpi=486368853&answerId=171756647">x</a>
    """.trimIndent()

    @Test
    fun countsStructuralFeatures() {
        val features = CxSelfTestDiagnostics.features(html).toMap()
        assertEquals(2, features["questionLi"])
        assertEquals(1, features["answerBg"])
        assertEquals(1, features["submitTest"])
        assertEquals(1, features["mark_name"])
        assertEquals(1, features["saveUrl"])
    }

    @Test
    fun redactsSensitiveValuesButKeepsStructure() {
        val redacted = CxSelfTestDiagnostics.redact(html)
        assertFalse(redacted.contains("SECRET_ENC"))
        assertFalse(redacted.contains("405539101"))
        assertFalse(redacted.contains("171756647"))
        assertFalse(redacted.contains("enc=SECRET"))
        // 结构与非敏感值保留，便于对照 DOM。
        assertTrue(redacted.contains("id=\"enc\""))
        assertTrue(redacted.contains("id=\"courseId\""))
        assertTrue(redacted.contains("value=\"244905125\""))
        assertTrue(redacted.contains("questionLi"))
    }
}