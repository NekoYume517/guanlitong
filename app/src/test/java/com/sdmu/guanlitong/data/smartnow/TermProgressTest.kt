package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.cx.CxProgressRecord
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.jwxt.WeekInfo
import com.sdmu.guanlitong.data.zhs.ZhsProgressCourse
import com.sdmu.guanlitong.data.zhs.ZhsProgressSnapshot
import com.sdmu.guanlitong.widget.CampusZone
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TermProgressTest {

    private val now = LocalDateTime.of(2026, 12, 1, 10, 0)
    private val nowMs = now.atZone(CampusZone).toInstant().toEpochMilli()

    private fun timetable(currentWeek: Int, totalWeeks: Int = 18) = Timetable(
        xnm = "2026",
        xqm = "1",
        weeks = (1..totalWeeks).map { WeekInfo(it.toString(), "") },
        currentWeek = currentWeek,
        courses = emptyList(),
        jcTimes = emptyMap(),
        headerDates = emptyMap(),
        studentName = "测试",
        studentId = "1",
    )

    private fun zhs(vararg progress: Int?, savedAt: Long = nowMs - 60 * 60_000L) =
        ZhsProgressSnapshot(
            accountKey = "key",
            courses = progress.mapIndexed { index, value ->
                ZhsProgressCourse(
                    courseId = (index + 1).toLong(),
                    recruitId = 100L + index,
                    name = "课程${index + 1}",
                    shared = true,
                    progress = value,
                )
            },
            savedAt = savedAt,
            mayHaveMore = false,
        )

    private fun cx(
        passed: Int,
        total: Int,
        savedAt: Long = nowMs - 60 * 60_000L,
        courseId: String = "c1",
    ) = CxProgressRecord(
        courseId = courseId,
        clazzId = "clazz",
        name = "学习通课程",
        passed = passed,
        total = total,
        unpassedChapters = 2,
        savedAt = savedAt,
    )

    @Test
    fun `十六周时知到 40 百分比报落后`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(40),
            cx = emptyList(),
        )

        assertNotNull(result)
        assertEquals(16, result!!.week)
        assertEquals(18, result.totalWeeks)
        assertEquals(2, result.remaining)
        assertEquals(1, result.zhs?.lagCount)
        assertEquals(40, result.zhs?.top?.single()?.percent)
    }

    @Test
    fun `第三周刚开学即便只有 10 百分比也不报`() {
        val result = TermProgress.evaluate(
            timetable = timetable(3),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(10),
            cx = emptyList(),
        )

        assertNull(result)
    }

    @Test
    fun `十六周 90 百分比不报`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(90),
            cx = emptyList(),
        )

        assertNull(result)
    }

    @Test
    fun `学习通的通过比例低于期望 25 个百分点才报`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = null,
            cx = listOf(cx(passed = 2, total = 20)),
        )

        assertNotNull(result)
        assertEquals(1, result!!.cx?.lagCount)
        assertEquals(10, result.cx?.top?.single()?.percent)
        assertEquals(2, result.cx?.top?.single()?.passed)
        assertEquals(20, result.cx?.top?.single()?.total)
    }

    @Test
    fun `学习通超过七天未同步只计未知不参与落后`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = null,
            cx = listOf(cx(passed = 0, total = 20, savedAt = nowMs - 8 * 24 * 60 * 60_000L)),
        )

        assertNull(result)
    }

    @Test
    fun `知到快照超过十天不报`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(40, savedAt = nowMs - 11 * 24 * 60 * 60_000L),
            cx = emptyList(),
        )

        assertNull(result)
    }

    @Test
    fun `没有课表或周次时不出结果`() {
        assertNull(
            TermProgress.evaluate(null, nowMs, now, zhs(10), emptyList()),
        )
        assertNull(
            TermProgress.evaluate(timetable(0), nowMs, now, zhs(10), emptyList()),
        )
        assertNull(
            TermProgress.evaluate(
                timetable(16, totalWeeks = 0),
                nowMs,
                now,
                zhs(10),
                emptyList(),
            ),
        )
    }

    @Test
    fun `学习通未知课程数按课程列表总数扣掉已同步`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = null,
            cx = listOf(cx(passed = 1, total = 30)),
            cxCourseCount = 5,
        )

        assertEquals(4, result?.cx?.unknownCount)
    }

    @Test
    fun `学期末标记按剩余周数计算`() {
        val mid = TermProgress.evaluate(
            timetable = timetable(10),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(0),
            cx = emptyList(),
        )
        val ending = TermProgress.evaluate(
            timetable = timetable(18),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(0),
            cx = emptyList(),
        )

        assertEquals(8, mid?.remaining)
        assertFalse(mid?.termEnding == true)
        assertEquals(0, ending?.remaining)
        assertTrue(ending?.termEnding == true)
    }

    @Test
    fun `知到空进度只计未知不产生落后`() {
        val result = TermProgress.evaluate(
            timetable = timetable(16),
            cachedAt = nowMs,
            now = now,
            zhs = zhs(null, null),
            cx = emptyList(),
        )

        assertNull(result)
    }
}
