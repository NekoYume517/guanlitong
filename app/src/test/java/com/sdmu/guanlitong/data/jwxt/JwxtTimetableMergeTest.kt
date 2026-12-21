package com.sdmu.guanlitong.data.jwxt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class JwxtTimetableMergeTest {

    private fun course(
        name: String = "三维建模课程设计",
        teacher: String = "沙宏晟",
        room: String = "明远楼C310",
        day: Int = 1,
        start: Int,
        end: Int = start,
        weeks: Set<Int> = setOf(18),
    ) = Course(
        name = name,
        teacher = teacher,
        className = "",
        room = room,
        campus = "",
        dayOfWeek = day,
        startPeriod = start,
        endPeriod = end,
        weeks = weeks,
        weeksDesc = "",
        rawWeeks = "",
        code = "",
    )

    @Test
    fun `adjacent single-period entries of the same course merge into one block`() {
        val raw = (1..8).map { course(start = it) }
        val merged = mergeAdjacentCourses(raw)
        assertEquals(1, merged.size)
        assertEquals(1, merged[0].startPeriod)
        assertEquals(8, merged[0].endPeriod)
    }

    @Test
    fun `different courses on the same day are not merged`() {
        val raw = listOf(
            course(name = "课程A", start = 1, end = 2),
            course(name = "课程B", start = 3, end = 4),
        )
        val merged = mergeAdjacentCourses(raw)
        assertEquals(2, merged.size)
        assertEquals(1..2, merged[0].startPeriod..merged[0].endPeriod)
        assertEquals(3..4, merged[1].startPeriod..merged[1].endPeriod)
    }

    @Test
    fun `non-adjacent entries are not merged`() {
        val raw = listOf(
            course(start = 1, end = 2),
            course(start = 5, end = 6),
        )
        val merged = mergeAdjacentCourses(raw)
        assertEquals(2, merged.size)
    }

    @Test
    fun `different room entries are not merged`() {
        val raw = listOf(
            course(room = "明远楼C310", start = 1),
            course(room = "明远楼C311", start = 2),
        )
        assertEquals(2, mergeAdjacentCourses(raw).size)
    }

    @Test
    fun `duplicate entries of the same period collapse`() {
        val raw = listOf(course(start = 1, end = 2), course(start = 1, end = 2))
        val merged = mergeAdjacentCourses(raw)
        assertEquals(1, merged.size)
        assertEquals(1, merged[0].startPeriod)
        assertEquals(2, merged[0].endPeriod)
    }

    private fun timetable(currentWeek: Int, weeks: List<WeekInfo>) = Timetable(
        xnm = "2026",
        xqm = "1",
        weeks = weeks,
        currentWeek = currentWeek,
        courses = emptyList(),
        jcTimes = emptyMap(),
        headerDates = emptyMap(),
        studentName = "",
        studentId = "",
    )

    @Test
    fun `weekOf uses week start dates instead of stale currentWeek`() {
        val t = timetable(
            currentWeek = 17,
            weeks = (1..18).map { week ->
                val start = LocalDate.of(2026, 8, 24).plusWeeks((week - 1).toLong())
                WeekInfo(week.toString(), start.toString())
            },
        )
        assertEquals(17, t.weekOf(LocalDate.of(2026, 12, 20)))
        assertEquals(18, t.weekOf(LocalDate.of(2026, 12, 21)))
    }

    @Test
    fun `weekOf falls back to currentWeek when weeks are missing`() {
        val t = timetable(currentWeek = 9, weeks = emptyList())
        assertEquals(9, t.weekOf(LocalDate.of(2026, 12, 21)))
    }
    @Test
    fun `different course code or campus entries are not merged`() {
        val raw = listOf(
            course(name = "课程A", start = 1, end = 2).copy(code = "C1"),
            course(name = "课程A", start = 3, end = 4).copy(code = "C2"),
            course(name = "课程A", start = 5, end = 6).copy(campus = "长清校区"),
        )
        val merged = mergeAdjacentCourses(raw)
        assertEquals(3, merged.size)
    }

    @Test
    fun `weekOfOrNull returns null before and after the week table`() {
        val t = timetable(
            currentWeek = 17,
            weeks = (1..18).map { week ->
                val start = LocalDate.of(2026, 8, 24).plusWeeks((week - 1).toLong())
                WeekInfo(week.toString(), start.toString())
            },
        )
        assertEquals(17, t.weekOfOrNull(LocalDate.of(2026, 12, 20)))
        assertEquals(18, t.weekOfOrNull(LocalDate.of(2026, 12, 21)))
        // 开学前
        assertNull(t.weekOfOrNull(LocalDate.of(2026, 8, 1)))
        // 学期结束后
        assertNull(t.weekOfOrNull(LocalDate.of(2027, 2, 1)))
        // weekOf 兼容语义仍退回缓存周
        assertEquals(17, t.weekOf(LocalDate.of(2027, 2, 1)))
    }

    @Test
    fun `weekOfOrNull falls back when all week dates are malformed`() {
        val t = timetable(
            currentWeek = 9,
            weeks = listOf(WeekInfo("1", "bad-date"), WeekInfo("2", "")),
        )
        assertEquals(9, t.weekOfOrNull(LocalDate.of(2026, 12, 21)))
    }

    @Test
    fun `weekOfOrNull ignores malformed week rows and still matches valid ones`() {
        val t = timetable(
            currentWeek = 1,
            weeks = listOf(
                WeekInfo("1", "bad-date"),
                WeekInfo("2", "2026-12-21"),
            ),
        )
        assertEquals(2, t.weekOfOrNull(LocalDate.of(2026, 12, 21)))
        assertNull(t.weekOfOrNull(LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun `defaultWeekFor picks first week before term and last week after term`() {
        val t = timetable(
            currentWeek = 3,
            weeks = (1..18).map { week ->
                val start = LocalDate.of(2026, 8, 24).plusWeeks((week - 1).toLong())
                WeekInfo(week.toString(), start.toString())
            },
        )
        assertEquals(1, t.defaultWeekFor(LocalDate.of(2026, 8, 1)))
        assertEquals(18, t.defaultWeekFor(LocalDate.of(2027, 2, 1)))
        assertEquals(17, t.defaultWeekFor(LocalDate.of(2026, 12, 20)))
    }
}
