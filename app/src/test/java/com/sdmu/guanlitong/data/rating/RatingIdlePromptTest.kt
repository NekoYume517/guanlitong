package com.sdmu.guanlitong.data.rating

import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.JcTime
import com.sdmu.guanlitong.data.jwxt.Timetable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class RatingIdlePromptTest {

    private fun course(name: String, day: Int, start: Int, end: Int, weeks: Set<Int> = emptySet()) =
        Course(
            name = name,
            teacher = "张三",
            className = "",
            room = "",
            campus = "",
            dayOfWeek = day,
            startPeriod = start,
            endPeriod = end,
            weeks = weeks,
            weeksDesc = "",
            rawWeeks = "",
        )

    private fun timetable(courses: List<Course>) = Timetable(
        xnm = "2026",
        xqm = "3",
        weeks = emptyList(),
        currentWeek = 3,
        courses = courses,
        jcTimes = mapOf(
            1 to JcTime(1, "08:00", "08:45", ""),
            3 to JcTime(3, "10:00", "10:45", ""),
        ),
        headerDates = emptyMap(),
        studentName = "",
        studentId = "",
    )

    @Test
    fun picksNearestCourseWithinThirtyMinutes() {
        val table = timetable(listOf(course("早课", 1, 1, 2), course("十点的课", 1, 3, 4)))
        // 2026-12-07 是周一。
        val now = LocalDateTime.of(2026, 12, 7, 9, 45)
        assertEquals("十点的课", RatingIdlePrompt.nearest(table, now)?.name)
    }

    @Test
    fun ignoresOtherDaysAndFarCourses() {
        val table = timetable(listOf(course("早课", 1, 1, 2), course("周二的课", 2, 3, 4)))
        val now = LocalDateTime.of(2026, 12, 7, 12, 0)
        assertNull(RatingIdlePrompt.nearest(table, now))
    }

    @Test
    fun respectsCurrentWeekFilter() {
        val table = timetable(
            listOf(
                course("双周课", 1, 3, 4, weeks = setOf(2, 4)),
                course("本周课", 1, 3, 4, weeks = setOf(3)),
            )
        )
        val now = LocalDateTime.of(2026, 12, 7, 10, 5)
        assertEquals("本周课", RatingIdlePrompt.nearest(table, now)?.name)
    }

    @Test
    fun boundaryExactlyThirtyMinutesStillCounts() {
        val table = timetable(listOf(course("十点的课", 1, 3, 4)))
        val now = LocalDateTime.of(2026, 12, 7, 9, 30)
        assertEquals("十点的课", RatingIdlePrompt.nearest(table, now)?.name)
    }
}