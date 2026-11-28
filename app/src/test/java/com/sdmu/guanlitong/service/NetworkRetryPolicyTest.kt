package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 网络重试的次数与退避都有上限。 */
class NetworkRetryPolicyTest {

    @Test
    fun firstAttemptWaitsNothing() {
        assertEquals(0L, NetworkRetryPolicy.delayBefore(0))
        assertEquals(0L, NetworkRetryPolicy.delayBefore(1))
    }

    @Test
    fun backoffDoublesFromBase() {
        assertEquals(NetworkRetryPolicy.BASE_DELAY_MS, NetworkRetryPolicy.delayBefore(2))
        assertEquals(NetworkRetryPolicy.BASE_DELAY_MS * 2, NetworkRetryPolicy.delayBefore(3))
    }

    @Test
    fun backoffIsCapped() {
        assertEquals(NetworkRetryPolicy.MAX_DELAY_MS, NetworkRetryPolicy.delayBefore(10))
        assertEquals(NetworkRetryPolicy.MAX_DELAY_MS, NetworkRetryPolicy.delayBefore(99))
        assertTrue(NetworkRetryPolicy.MAX_DELAY_MS <= 5_000L)
    }

    @Test
    fun retriesAreBounded() {
        assertEquals(3, NetworkRetryPolicy.MAX_ATTEMPTS)
        assertTrue(NetworkRetryPolicy.canRetry(1))
        assertTrue(NetworkRetryPolicy.canRetry(2))
        assertFalse(NetworkRetryPolicy.canRetry(3))
        assertFalse(NetworkRetryPolicy.canRetry(4))
    }
}