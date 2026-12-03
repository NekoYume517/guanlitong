package com.sdmu.guanlitong.data.rating

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingResponseParseTest {

    @Test
    fun summaryWithEnoughSamples() {
        val json = JSONObject(
            """
            {
              "course_key":"jwxt:kch:C1","course_name":"高等数学","teacher_name":"张三",
              "n":4,"sample_sufficient":true,"score":82.5,"recommend_score":4.2,
              "overall":4.5,"strictness":2.0,"workload":3.0,"grading":4.0,"attend_freq":1.2,
              "attend_methods":{"学习通":2}
            }
            """.trimIndent()
        )
        val summary = RatingSummary.fromJson(json)
        assertEquals(4, summary.n)
        assertTrue(summary.sampleSufficient)
        assertEquals(82.5, summary.score!!, 0.001)
        assertEquals(4.2, summary.recommendScore!!, 0.001)
        assertEquals("高等数学", summary.courseName)
    }

    @Test
    fun smallSampleHasNullScores() {
        val summary = RatingSummary.fromJson(
            JSONObject(
                """{"course_key":"k","course_name":"课","n":2,"sample_sufficient":false,
                   "score":null,"recommend_score":null,"overall":4.0}"""
            )
        )
        assertEquals(2, summary.n)
        assertFalse(summary.sampleSufficient)
        assertNull(summary.score)
        assertNull(summary.recommendScore)
    }

    @Test
    fun historyParsesWindowAndItems() {
        val history = RatingHistory.fromJson(
            JSONObject(
                """
                {
                  "window_start":1790000000,"window_end":1816000000,"editable_until":1816000000,
                  "items":[{
                    "id":"r1","course_key":"jwxt:kch:C1","course_name":"高等数学",
                    "teacher_name":"张三","overall":4,"score":65.4,"strictness":2,"attend_freq":1,
                    "attend_methods":["学习通"],"workload":3,"grading":4,"gain":null,
                    "recommend":5,"comment":"不错","semester":"2026-2027-1",
                    "status":"visible","created_at":1795000000,"updated_at":1795000000,
                    "can_edit":true,"can_delete":true,"editable_until":1816000000
                  }]
                }
                """.trimIndent()
            )
        )
        assertEquals(1816000000L, history.windowEnd)
        assertEquals(1, history.items.size)
        val item = history.items.first()
        assertEquals("高等数学", item.courseName)
        assertEquals("张三", item.teacherName)
        assertTrue(item.canEdit)
        assertTrue(item.canDelete)
        assertNull(item.gain)
        assertEquals(65.4, item.score!!, 0.001)
        assertEquals(1795000000L, item.createdAt)
    }

    @Test
    fun ratingUpsertResponseCarriesCreatedFlag() {
        val rating = RemoteRating.fromJson(
            JSONObject(
                """{"id":"r2","course_key":"sdgy:id:8","overall":3,"strictness":3,
                   "attend_freq":0,"attend_methods":[],"comment":"","semester":"s",
                   "created_at":1,"updated_at":2,"created":true}"""
            )
        )
        assertEquals(true, rating?.created)
        assertEquals("sdgy:id:8", rating?.courseKey)
    }

    @Test
    fun brokenItemIsSkipped() {
        val history = RatingHistory.fromJson(
            JSONObject("""{"window_start":1,"window_end":2,"items":[{"id":""},{"id":"x","course_key":"k","overall":3,"strictness":3,"attend_freq":1}]}""")
        )
        assertEquals(1, history.items.size)
    }
}