package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.RecentFeatureEvent
import com.sdmu.guanlitong.widget.CampusZone
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRoutineHourlyPlanTest {

    private val workday = DailyRoutine.DayType.WORKDAY
    private val weekend = DailyRoutine.DayType.WEEKEND

    private fun event(featureId: String, at: LocalDateTime) = RecentFeatureEvent(
        featureId = featureId,
        openedAt = at.atZone(CampusZone).toInstant().toEpochMilli(),
    )

    private fun plan(
        date: LocalDate,
        type: DailyRoutine.DayType,
        events: List<RecentFeatureEvent> = emptyList(),
        ids: Collection<String>,
        limit: Int = 2,
    ) = DailyRoutine.hourlyPlan(events, date, type, ids, limit)

    @Test
    fun `返回24个整点且每个整点最多两个功能`() {
        val ids = listOf("jwxt.timetable", "cx.courses", "sdgy.pay", "pu.activities")
        val result = plan(LocalDate.of(2026, 12, 1), workday, ids = ids)

        assertEquals(24, result.size)
        assertEquals((0..23).toList(), result.map { it.hour })
        assertTrue(result.all { it.featureIds.size <= 2 })
        assertTrue(result.all { it.featureIds.all { id -> id in ids } })
    }

    @Test
    fun `先验时段也算推荐且按概率排序`() {
        val ids = listOf("jwxt.timetable", "cx.courses", "sdgy.pay")
        val result = plan(LocalDate.of(2026, 12, 1), workday, ids = ids)

        assertEquals(listOf("jwxt.timetable", "cx.courses"), result[7].featureIds)
        assertEquals(listOf("jwxt.timetable", "cx.courses"), result[10].featureIds)
        assertTrue(result[6].featureIds.isEmpty())
        assertEquals(listOf("sdgy.pay"), result[12].featureIds)
    }

    @Test
    fun `周末没有早课先验但保留11点先验且与工作日隔离`() {
        val ids = listOf("jwxt.timetable", "sdgy.pay", "pu.activities")
        val workdayResult = plan(LocalDate.of(2026, 12, 1), workday, ids = ids)
        val weekendResult = plan(LocalDate.of(2026, 11, 28), weekend, ids = ids)

        assertTrue(workdayResult[7].featureIds.isNotEmpty())
        assertTrue(weekendResult[7].featureIds.isEmpty())
        assertEquals(listOf("sdgy.pay", "pu.activities"), weekendResult[11].featureIds)
    }

    @Test
    fun `少于两个真实日期且无先验的功能不出现在计划里`() {
        val date = LocalDate.of(2026, 11, 29) // 星期日
        val ids = listOf("sample")
        val oneDay = plan(
            date,
            weekend,
            events = listOf(event("sample", LocalDateTime.of(2026, 11, 29, 12, 0))),
            ids = ids,
        )
        val twoDays = plan(
            date,
            weekend,
            events = listOf(
                event("sample", LocalDateTime.of(2026, 11, 28, 12, 0)),
                event("sample", LocalDateTime.of(2026, 11, 29, 12, 0)),
            ),
            ids = ids,
        )

        assertTrue(oneDay.all { "sample" !in it.featureIds })
        assertEquals(listOf("sample"), twoDays[12].featureIds)
    }

    @Test
    fun `推荐段合并相邻整点并给出去重结果`() {
        val ids = listOf("jwxt.timetable", "cx.courses", "sdgy.pay")
        val result = plan(LocalDate.of(2026, 12, 1), workday, ids = ids)

        assertEquals(listOf(7..10), DailyRoutine.recommendedHourRanges(result, "jwxt.timetable"))
        assertEquals(listOf(11..13, 17..18), DailyRoutine.recommendedHourRanges(result, "sdgy.pay"))
        assertEquals(emptyList<IntRange>(), DailyRoutine.recommendedHourRanges(result, "not.exist"))
    }

    @Test
    fun `七天窗口外事件不计而前一日深夜事件计入零点`() {
        val date = LocalDate.of(2026, 11, 29) // 星期日
        val ids = listOf("sample")
        val stale = plan(
            date,
            weekend,
            events = listOf(
                event("sample", LocalDateTime.of(2026, 11, 21, 0, 0)),
                event("sample", LocalDateTime.of(2026, 11, 15, 0, 0)),
            ),
            ids = ids,
        )
        val lateNight = plan(
            date,
            weekend,
            events = listOf(
                event("sample", LocalDateTime.of(2026, 11, 28, 23, 30)),
                event("sample", LocalDateTime.of(2026, 11, 22, 23, 30)),
            ),
            ids = ids,
        )

        assertFalse(stale.any { "sample" in it.featureIds })
        assertTrue("sample" in lateNight[0].featureIds)
    }

    @Test
    fun `推荐项携带真实或预设来源且汇总取推荐时段最大值`() {
        val date = LocalDate.of(2026, 12, 1)
        val ids = listOf("cx.courses")

        val priorOnly = DailyRoutine.featurePlans(plan(date, workday, ids = ids)).single()
        assertFalse(priorOnly.fromHabit)
        assertEquals(0, priorOnly.featureDays)
        assertEquals(listOf(7..10, 19..22), priorOnly.ranges)

        val events = listOf(
            event("cx.courses", LocalDateTime.of(2026, 11, 30, 12, 0)),
            event("cx.courses", LocalDateTime.of(2026, 12, 1, 12, 0)),
        )
        val withHabit = DailyRoutine.featurePlans(plan(date, workday, events, ids)).single()
        assertTrue(withHabit.fromHabit)
        assertEquals(2, withHabit.featureDays)
        assertEquals(2, withHabit.activeDays)
        // 12、13 点吃得到两天前的事件；11 点时当天 12:00 仍属未来，不计入，故与 7..10 断开。
        assertEquals(listOf(7..10, 12..13, 19..22), withHabit.ranges)
    }

    @Test
    fun `限制为零时所有整点都没有推荐`() {
        val result = plan(
            LocalDate.of(2026, 12, 1),
            workday,
            ids = listOf("jwxt.timetable"),
            limit = 0,
        )

        assertEquals(24, result.size)
        assertTrue(result.all { it.featureIds.isEmpty() })
    }
}
