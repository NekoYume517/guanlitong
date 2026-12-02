package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 网络瞬断退避：指数增长、封顶、10 分钟预算。 */
class CxNetworkBackoffTest {

    @Test
    fun delayStartsAtZeroThenGrowsExponentially() {
        assertEquals(0L, CxNetworkBackoff.delayBefore(1))
        assertEquals(5_000L, CxNetworkBackoff.delayBefore(2))
        assertEquals(10_000L, CxNetworkBackoff.delayBefore(3))
        assertEquals(40_000L, CxNetworkBackoff.delayBefore(5))
    }

    @Test
    fun delayIsCapped() {
        assertEquals(CxNetworkBackoff.MAX_DELAY_MS, CxNetworkBackoff.delayBefore(6))
        assertEquals(CxNetworkBackoff.MAX_DELAY_MS, CxNetworkBackoff.delayBefore(20))
    }

    @Test
    fun budgetAllowsRetryUntilTenMinutes() {
        assertTrue(CxNetworkBackoff.canRetry(0))
        assertTrue(CxNetworkBackoff.canRetry(CxNetworkBackoff.BUDGET_MS - 1))
        assertFalse(CxNetworkBackoff.canRetry(CxNetworkBackoff.BUDGET_MS))
        assertFalse(CxNetworkBackoff.canRetry(CxNetworkBackoff.BUDGET_MS + 1))
    }

    @Test
    fun nextDelayNeverExceedsRemainingBudget() {
        val remaining = 3_000L
        val elapsed = CxNetworkBackoff.BUDGET_MS - remaining
        assertEquals(3_000L, CxNetworkBackoff.nextDelayMs(10, elapsed))
        assertEquals(0L, CxNetworkBackoff.nextDelayMs(3, CxNetworkBackoff.BUDGET_MS))
    }
}
