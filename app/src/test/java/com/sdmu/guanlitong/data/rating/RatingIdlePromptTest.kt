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
    fun picksCourseMiddleClosestToNow() {
        val table = timetable(listOf(course("早课", 1, 1, 2), course("十点的课", 1, 3, 4)))
        // 2026-12-07 是周一，10:30 离十点课更近。
        val now = LocalDateTime.of(2026, 12, 7, 10, 30)
        assertEquals("十点的课", RatingIdlePrompt.nearest(table, now)?.name)
    }

    @Test
    fun picksNearestCourseOfTodayEvenAfterItEnded() {
        val table = timetable(listOf(course("早课", 1, 1, 2), course("周二的课", 2, 3, 4)))
        // 周一晚上 20:00，当天只有上午一节课，仍然选中它，不再受时间窗口限制。
        val now = LocalDateTime.of(2026, 12, 7, 20, 0)
        assertEquals("早课", RatingIdlePrompt.nearest(table, now)?.name)
    }

    @Test
    fun ignoresDaysWithoutCourses() {
        val table = timetable(listOf(course("周二的课", 2, 3, 4)))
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
    fun picksUpcomingCourseBeforeItStarts() {
        val table = timetable(listOf(course("十点的课", 1, 3, 4)))
        val now = LocalDateTime.of(2026, 12, 7, 9, 30)
        assertEquals("十点的课", RatingIdlePrompt.nearest(table, now)?.name)
    }
}