package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.RecentFeatureEvent
import com.sdmu.guanlitong.widget.CampusZone
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRoutineTest {

    private fun at(month: Int, day: Int, hour: Int, minute: Int): LocalDateTime =
        LocalDateTime.of(2026, month, day, hour, minute)

    private fun opened(featureId: String, at: LocalDateTime) = RecentFeatureEvent(
        featureId = featureId,
        openedAt = at.atZone(CampusZone).toInstant().toEpochMilli(),
    )

    // ── 真实使用（无先验时段，便于验证概率本身） ────────────

    @Test
    fun `连续两天相近时段成为候选`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)),
            opened("jwxt.grades", at(12, 1, 15, 20)),
        )

        val candidate = DailyRoutine.candidates(events, at(12, 1, 15, 30)).single()

        assertEquals("jwxt.grades", candidate.featureId)
        assertEquals(2, candidate.featureDays)
        assertEquals(2, candidate.activeDays)
        assertEquals(2.0 / 3.0, candidate.probability, 0.001)
    }

    @Test
    fun `单日一次不成为候选`() {
        val events = listOf(opened("jwxt.grades", at(12, 1, 15, 20)))

        assertTrue(DailyRoutine.candidates(events, at(12, 1, 15, 30)).isEmpty())
    }

    @Test
    fun `不同时段不成为候选`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 10, 10)),
            opened("jwxt.grades", at(12, 1, 10, 20)),
        )

        assertTrue(DailyRoutine.candidates(events, at(12, 1, 15, 0)).isEmpty())
    }

    @Test
    fun `活跃天数作为概率分母`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)),
            opened("jwxt.grades", at(12, 1, 15, 20)),
            opened("cx.notices", at(11, 27, 15, 30)),
        )

        val candidate = DailyRoutine.candidates(events, at(12, 1, 15, 40))
            .single { it.featureId == "jwxt.grades" }

        assertEquals(3, candidate.activeDays)
        assertEquals(2.0 / 4.0, candidate.probability, 0.001)
    }

    @Test
    fun `未来事件不计`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 0)),
            opened("jwxt.grades", at(12, 1, 15, 30)),
        )

        assertTrue(DailyRoutine.candidates(events, at(12, 1, 15, 0)).isEmpty())
    }

    @Test
    fun `超过七天的打开不参与`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 19, 15, 10)),
            opened("jwxt.grades", at(11, 20, 15, 20)),
        )

        assertTrue(DailyRoutine.candidates(events, at(12, 1, 15, 30)).isEmpty())
    }

    @Test
    fun `不同星期几同一时段仍计入 24 小时循环`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)), // 周一
            opened("jwxt.grades", at(12, 1, 15, 20)), // 周二
        )

        assertEquals(2, DailyRoutine.candidates(events, at(12, 1, 15, 30)).single().featureDays)
    }

    @Test
    fun `跨午夜按环形分钟匹配`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 26, 23, 50)),
            opened("jwxt.grades", at(11, 30, 23, 55)),
        )

        val candidate = DailyRoutine.candidates(events, at(12, 1, 0, 10)).single()

        assertEquals(2, candidate.featureDays)
    }

    @Test
    fun `同概率按最近打开和功能 id 稳定排序`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)),
            opened("jwxt.grades", at(12, 1, 15, 20)),
            opened("sdgy.power", at(11, 30, 15, 15)),
            opened("sdgy.power", at(12, 1, 15, 40)),
        )

        val result = DailyRoutine.candidates(events, at(12, 1, 15, 45))

        assertEquals(listOf("sdgy.power", "jwxt.grades"), result.map { it.featureId })
        assertTrue(result.all { it.probability == 2.0 / 3.0 })
    }

    // ── 弱先验与覆盖 ────────────────────────────────────────

    @Test
    fun `无历史时中午出现预设`() {
        val result = DailyRoutine.candidates(emptyList(), at(12, 1, 12, 30))

        assertEquals(listOf("sdgy.pay", "pu.activities"), result.map { it.featureId })
        assertTrue(result.all { it.featureDays == 0 })
        assertEquals(0.6, result.first().probability, 0.001)
    }

    @Test
    fun `无历史时早课出现预设`() {
        val result = DailyRoutine.candidates(emptyList(), at(12, 1, 9, 0))

        assertEquals(listOf("jwxt.timetable", "cx.courses"), result.map { it.featureId })
        assertTrue(result.all { it.featureDays == 0 })
    }

    @Test
    fun `周末早上不借工作日预设`() {
        assertTrue(DailyRoutine.candidates(emptyList(), at(12, 5, 9, 0)).isEmpty())
    }

    @Test
    fun `一条真实记录不覆盖预设`() {
        val events = listOf(opened("sdgy.pay", at(12, 1, 12, 10)))

        val result = DailyRoutine.candidates(events, at(12, 1, 12, 30))

        val pay = result.single { it.featureId == "sdgy.pay" }
        assertEquals(1, pay.featureDays)
        assertEquals(0.8, pay.probability, 0.001)
        // 真实记录只有一天，未达到两个不同日期；另一条预设仍在，不能只留下一条。
        assertTrue(result.any { it.featureId == "pu.activities" && it.featureDays == 0 })
    }

    @Test
    fun `两天真实打开覆盖同期预设`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 12, 10)),
            opened("jwxt.grades", at(12, 1, 12, 20)),
        )

        val result = DailyRoutine.candidates(events, at(12, 1, 12, 30))

        assertEquals("jwxt.grades", result.first().featureId)
        assertEquals(2, result.first().featureDays)
        val pay = result.single { it.featureId == "sdgy.pay" }
        assertEquals(0, pay.featureDays)
        assertTrue(result.first().probability > pay.probability)
    }

    // ── 工作日/周末隔离 ─────────────────────────────────────

    @Test
    fun `工作日历史不在周末推荐`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 30, 15, 10)),
            opened("jwxt.grades", at(12, 1, 15, 20)),
        )

        assertTrue(DailyRoutine.candidates(events, at(12, 5, 15, 30)).isEmpty())
    }

    @Test
    fun `周末历史不在工作日推荐`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 28, 15, 10)),
            opened("jwxt.grades", at(11, 29, 15, 20)),
        )

        assertTrue(DailyRoutine.candidates(events, at(12, 1, 15, 30)).isEmpty())
    }

    @Test
    fun `同类日子两天相近时段可以推荐`() {
        val events = listOf(
            opened("jwxt.grades", at(11, 29, 15, 10)),
            opened("jwxt.grades", at(12, 5, 15, 20)),
        )

        val candidate = DailyRoutine.candidates(events, at(12, 5, 15, 30)).single()

        assertEquals(2, candidate.featureDays)
        assertEquals(2.0 / 3.0, candidate.probability, 0.001)
    }
}
