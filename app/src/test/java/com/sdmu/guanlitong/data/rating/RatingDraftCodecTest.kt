package com.sdmu.guanlitong.data.rating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingDraftCodecTest {

    @Test
    fun roundTripKeepsEveryField() {
        val draft = RatingDraft(
            courseKey = "jwxt:kch:C1",
            courseName = "高等数学",
            teacherName = "张三",
            semester = "2026-2027-1",
            overall = 5,
            strictness = 2,
            attendFreq = 1,
            attendMethods = setOf("学习通", "花名册"),
            workload = 3,
            grading = 4,
            gain = null,
            recommend = 5,
            comment = "讲得清楚",
            updatedAt = 123L,
        )
        assertEquals(draft, RatingDraftCodec.decode(RatingDraftCodec.encode(draft).toString()))
    }

    @Test
    fun optionalScoresStayNull() {
        val draft = RatingDraft(
            courseKey = "k",
            courseName = "课",
            teacherName = "师",
            semester = "s",
        )
        val decoded = RatingDraftCodec.decode(RatingDraftCodec.encode(draft).toString())
        assertNull(decoded?.overall)
        assertNull(decoded?.workload)
        assertEquals(emptySet<String>(), decoded?.attendMethods)
        assertFalse(decoded!!.complete)
    }

    @Test
    fun outOfRangeValuesAreDropped() {
        val raw = """{"courseKey":"k","overall":9,"strictness":0,"attendFreq":7,"comment":"x"}"""
        val decoded = RatingDraftCodec.decode(raw)
        assertNull(decoded?.overall)
        assertNull(decoded?.strictness)
        assertNull(decoded?.attendFreq)
        assertEquals("x", decoded?.comment)
    }

    @Test
    fun badDataReturnsNull() {
        assertNull(RatingDraftCodec.decode(null))
        assertNull(RatingDraftCodec.decode("not json"))
        assertNull(RatingDraftCodec.decode("""{"courseName":"没有键"}"""))
    }

    @Test
    fun completeRequiresThreeMandatoryScores() {
        val base = RatingDraft("k", "课", "师", "s")
        assertFalse(base.complete)
        assertTrue(base.copy(overall = 3, strictness = 3, attendFreq = 0).complete)
    }
}