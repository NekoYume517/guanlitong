package com.sdmu.guanlitong.data.rating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RatingWindowTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun epoch(year: Int, month: Int, day: Int, hour: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toEpochSecond()

    @Test
    fun july29StillBelongsToSpringWindow() {
        val (start, end) = RatingWindow.bounds(epoch(2026, 7, 29, 12))
        assertEquals(epoch(2026, 1, 30), start)
        assertEquals(epoch(2026, 7, 30), end)
    }

    @Test
    fun july30StartsAutumnWindow() {
        val (start, end) = RatingWindow.bounds(epoch(2026, 7, 30, 0))
        assertEquals(epoch(2026, 7, 30), start)
        assertEquals(epoch(2027, 1, 30), end)
    }

    @Test
    fun january29BelongsToPreviousAutumnWindow() {
        val (start, end) = RatingWindow.bounds(epoch(2026, 1, 29, 23))
        assertEquals(epoch(2025, 7, 30), start)
        assertEquals(epoch(2026, 1, 30), end)
    }

    @Test
    fun january30StartsSpringWindow() {
        val (start, end) = RatingWindow.bounds(epoch(2026, 1, 30, 0))
        assertEquals(epoch(2026, 1, 30), start)
        assertEquals(epoch(2026, 7, 30), end)
    }

    @Test
    fun windowIsHalfOpen() {
        val now = epoch(2026, 12, 3, 10)
        val (start, end) = RatingWindow.bounds(now)
        assertTrue(RatingWindow.isOpen(start, now))
        assertFalse(RatingWindow.isOpen(start - 1, now))
        assertFalse(RatingWindow.isOpen(end, now))
    }

    @Test
    fun editableTextSaysEndedAfterDeadline() {
        val end = epoch(2027, 1, 30)
        assertTrue(RatingWindow.editableText(end, end - 1).contains("可修改") == false)
        assertTrue(RatingWindow.editableText(end, end - 1).contains("2027年1月30日"))
        assertEquals("本期评价窗口已结束", RatingWindow.editableText(end, end))
        assertEquals("本期评价窗口已结束", RatingWindow.editableText(0, end - 1))
    }
}