package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.RecentFeatureEvent
import com.sdmu.guanlitong.widget.CampusZone
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRoutineDebugTest {

    private fun at(month: Int, day: Int, hour: Int, minute: Int): LocalDateTime =
        LocalDateTime.of(2026, month, day, hour, minute)

    private fun opened(featureId: String, at: LocalDateTime) = RecentFeatureEvent(
        featureId = featureId,
        openedAt = at.atZone(CampusZone).toInstant().toEpochMilli(),
    )

    @Test
    fun `所有请求的功能都出现，无数据概率为 0`() {
        val ids = listOf("jwxt.grades", "sdgy.power", "cx.notices")

        val result = DailyRoutine.debugStats(
            events = emptyList(),
            now = at(12, 1, 15, 0),
            dayType = DailyRoutine.DayType.WORKDAY,
            featureIds = ids,
        )

        assertEquals(ids.toSet(), result.map { it.featureId }.toSet())
        assertTrue(result.all { it.probability == 0.0 })
        assertTrue(result.all { it.activeDays == 0 })
    }

    @Test
    fun `真实天数与概率正确`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)),
            opened("jwxt.grades", at(12, 1, 15, 20)),
            opened("cx.notices", at(11, 27, 15, 30)),
        )

        val result = DailyRoutine.debugStats(
            events = events,
            now = at(12, 1, 15, 40),
            dayType = DailyRoutine.DayType.WORKDAY,
            featureIds = listOf("jwxt.grades", "cx.notices"),
        )

        val grades = result.single { it.featureId == "jwxt.grades" }
        assertEquals(2, grades.featureDays)
        assertEquals(3, grades.activeDays)
        assertEquals(2.0 / 4.0, grades.probability, 0.001)
        assertFalse(grades.fromPrior)

        val notices = result.single { it.featureId == "cx.notices" }
        assertEquals(1, notices.featureDays)
        assertEquals(1.0 / 4.0, notices.probability, 0.001)
    }

    @Test
    fun `预设功能的来源与概率正确`() {
        val result = DailyRoutine.debugStats(
            events = emptyList(),
            now = at(12, 1, 12, 30),
            dayType = DailyRoutine.DayType.WORKDAY,
            featureIds = listOf("sdgy.pay", "pu.activities", "jwxt.grades"),
        )

        val pay = result.single { it.featureId == "sdgy.pay" }
        assertEquals(0, pay.featureDays)
        assertEquals(0.6, pay.probability, 0.001)
        assertTrue(pay.fromPrior)

        val grades = result.single { it.featureId == "jwxt.grades" }
        assertEquals(0.0, grades.probability, 0.001)
        assertFalse(grades.fromPrior)
    }

    @Test
    fun `工作日与周末不串`() {
        val ids = listOf("jwxt.grades")
        val weekendEvents = listOf(
            opened("jwxt.grades", at(11, 28, 15, 10)),
            opened("jwxt.grades", at(11, 29, 15, 20)),
        )
        val now = at(12, 1, 15, 40)

        val workday = DailyRoutine.debugStats(
            weekendEvents,
            now,
            DailyRoutine.DayType.WORKDAY,
            ids,
        ).single()
        val weekend = DailyRoutine.debugStats(
            weekendEvents,
            now,
            DailyRoutine.DayType.WEEKEND,
            ids,
        ).single()

        assertEquals(0, workday.featureDays)
        assertEquals(0.0, workday.probability, 0.001)
        assertEquals(2, weekend.featureDays)
        assertEquals(2.0 / 3.0, weekend.probability, 0.001)
    }

    @Test
    fun `0 概率仍可见并排在后面`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)),
            opened("jwxt.grades", at(12, 1, 15, 20)),
        )

        val result = DailyRoutine.debugStats(
            events,
            at(12, 1, 15, 30),
            DailyRoutine.DayType.WORKDAY,
            listOf("sdgy.power", "jwxt.grades", "cx.notices"),
        )

        assertEquals(3, result.size)
        assertEquals("jwxt.grades", result.first().featureId)
        assertTrue(result.drop(1).all { it.probability == 0.0 })
    }

    @Test
    fun `按概率降序排列`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 12, 10)),
            opened("jwxt.grades", at(12, 1, 12, 20)),
        )

        val result = DailyRoutine.debugStats(
            events,
            at(12, 1, 12, 30),
            DailyRoutine.DayType.WORKDAY,
            listOf("sdgy.pay", "jwxt.grades"),
        )

        assertEquals("jwxt.grades", result.first().featureId)
        assertTrue(result[0].probability > result[1].probability)
    }
}
