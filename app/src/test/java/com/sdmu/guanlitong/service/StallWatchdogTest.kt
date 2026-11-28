package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 停摆看门狗：只在运行且长时间无更新时提醒一次，恢复后重新布防。 */
class StallWatchdogTest {

    private val threshold = 10 * 60 * 1000L

    @Test
    fun doesNothingWhenNotRunning() {
        val watchdog = StallWatchdog(threshold)
        assertFalse(watchdog.check(now = threshold * 5, updatedAt = 1_000L, running = false))
    }

    @Test
    fun progressResetsAndDoesNotAlert() {
        val watchdog = StallWatchdog(threshold)
        assertFalse(watchdog.check(now = 1_000L, updatedAt = 1_000L, running = true))
        assertFalse(watchdog.check(now = 2_000L, updatedAt = 2_000L, running = true))
    }

    @Test
    fun alertsOnceAfterThreshold() {
        val watchdog = StallWatchdog(threshold)
        watchdog.check(now = 0L, updatedAt = 1_000L, running = true)
        assertFalse(watchdog.check(now = 1_000L + threshold - 1, updatedAt = 1_000L, running = true))
        assertTrue(watchdog.check(now = 1_000L + threshold, updatedAt = 1_000L, running = true))
        // 同一段停摆不再重复提醒。
        assertFalse(watchdog.check(now = 1_000L + threshold * 3, updatedAt = 1_000L, running = true))
    }

    @Test
    fun newProgressRearmsTheAlert() {
        val watchdog = StallWatchdog(threshold)
        watchdog.check(now = 0L, updatedAt = 1_000L, running = true)
        assertTrue(watchdog.check(now = 1_000L + threshold, updatedAt = 1_000L, running = true))

        assertFalse(watchdog.check(now = 2_000L + threshold, updatedAt = 2_000L + threshold, running = true))
        assertTrue(
            watchdog.check(
                now = 2_000L + threshold * 2,
                updatedAt = 2_000L + threshold,
                running = true,
            ),
        )
    }

    @Test
    fun stoppingAndRestartingResetsState() {
        val watchdog = StallWatchdog(threshold)
        watchdog.check(now = 0L, updatedAt = 1_000L, running = true)
        assertTrue(watchdog.check(now = 1_000L + threshold, updatedAt = 1_000L, running = true))

        assertFalse(watchdog.check(now = threshold * 2, updatedAt = 1_000L, running = false))
        assertFalse(watchdog.check(now = 1_000L + threshold, updatedAt = 1_000L, running = true))
        assertTrue(watchdog.check(now = 1_000L + threshold * 2, updatedAt = 1_000L, running = true))
    }

    @Test
    fun missingTimestampNeverAlerts() {
        val watchdog = StallWatchdog(threshold)
        assertFalse(watchdog.check(now = threshold * 2, updatedAt = 0L, running = true))
    }

    @Test
    fun defaultThresholdIsTenMinutes() {
        assertEquals(10 * 60 * 1000L, StallWatchdog.DEFAULT_THRESHOLD_MS)
    }
}