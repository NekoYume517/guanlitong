package com.sdmu.guanlitong.widget

import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.JcTime
import com.sdmu.guanlitong.data.jwxt.Timetable
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class NextTimelineTest {

    private val today = LocalDate.of(2026, 11, 30)

    private fun course(start: Int = 1, end: Int = 2, room: String = "B203") = Course(
        name = "高等数学",
        teacher = "王强",
        className = "计算机 2401",
        room = room,
        campus = "长清校区",
        dayOfWeek = 1,
        startPeriod = start,
        endPeriod = end,
        weeks = setOf(1, 2),
        weeksDesc = "1-2周",
        rawWeeks = "1,2",
    )

    private fun timetable(vararg slots: Pair<Int, Pair<String, String>>) = Timetable(
        xnm = "2026",
        xqm = "1",
        weeks = emptyList(),
        currentWeek = 1,
        courses = emptyList(),
        jcTimes = slots.associate { (period, range) ->
            period to JcTime(period, range.first, range.second, "")
        },
        headerDates = emptyMap(),
        studentName = "测试",
        studentId = "1",
    )

    private fun item(
        minutesUntil: Long?,
        ongoing: Boolean = false,
        date: LocalDate = today,
        start: LocalTime? = LocalTime.of(8, 30),
        end: LocalTime? = LocalTime.of(10, 5),
        course: Course = course(),
    ) = UpcomingClass(
        course = course,
        date = date,
        start = start,
        end = end,
        isOngoing = ongoing,
        minutesUntil = minutesUntil,
    )

    @Test
    fun `本地重绘时按新时刻重新计算分钟倒计时`() {
        val start = today.atTime(8, 30)
        assertEquals(30L, minutesUntil(start, today.atTime(8, 0)))
        assertEquals(29L, minutesUntil(start, today.atTime(8, 1)))
    }

    @Test
    fun `分钟倒计时跨午夜连续计算`() {
        val start = today.plusDays(1).atTime(0, 5)
        assertEquals(10L, minutesUntil(start, today.atTime(23, 55)))
        assertEquals(9L, minutesUntil(start, today.atTime(23, 56)))
    }

    @Test
    fun `59 分钟显示为 X分钟后`() {
        assertEquals("59分钟后", countdownLabel(item(59)))
    }

    @Test
    fun `2 小时 3 分显示为 2小时3分钟后`() {
        assertEquals("2小时3分钟后", countdownLabel(item(123)))
    }

    @Test
    fun `整点小时不带分钟尾巴`() {
        assertEquals("2小时后", countdownLabel(item(120)))
        assertEquals("1小时后", countdownLabel(item(60)))
    }

    @Test
    fun `进行中优先于倒计时`() {
        assertEquals("正在上课", countdownLabel(item(5, ongoing = true)))
    }

    @Test
    fun `已经到点或未知时间`() {
        assertEquals("马上开始", countdownLabel(item(0)))
        assertEquals("待上课", countdownLabel(item(null)))
    }

    @Test
    fun `开始时间同一天只给钟点跨天带前缀`() {
        assertEquals("08:30", startLabel(item(30), today))
        assertEquals("明天 08:30", startLabel(item(30, date = today.plusDays(1)), today))
        assertEquals("12/3 08:30", startLabel(item(30, date = today.plusDays(3)), today))
    }

    @Test
    fun `缺钟点时退回到节次`() {
        assertEquals("7–8节", startLabel(item(30, start = null, end = null, course = course(7, 8)), today))
    }

    @Test
    fun `跨节课程结束时间取结束节次`() {
        val table = timetable(
            7 to ("16:00" to "16:45"),
            8 to ("16:50" to "17:40"),
        )

        assertEquals("16:00–17:40", courseClockLabel(table, course(start = 7, end = 8)))
    }

    @Test
    fun `单节课程起止相同`() {
        val table = timetable(7 to ("16:00" to "16:45"))

        assertEquals("16:00–16:45", courseClockLabel(table, course(start = 7, end = 7)))
    }

    @Test
    fun `缺结束节次时间时退回开始时间`() {
        val table = timetable(7 to ("16:00" to "16:45"))

        assertEquals("16:00", courseClockLabel(table, course(start = 7, end = 8)))
    }

    @Test
    fun `起止时间都缺时退回节次文本`() {
        assertEquals("7–8 节", courseClockLabel(timetable(), course(start = 7, end = 8)))
    }
}