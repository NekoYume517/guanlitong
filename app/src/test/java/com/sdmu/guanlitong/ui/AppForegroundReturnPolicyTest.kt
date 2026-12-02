package com.sdmu.guanlitong.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 后台返回判定：只有超过延迟窗口仍无 Activity 才算后台；应用内切换不算；只消费一次。 */
class AppForegroundReturnPolicyTest {

    @Test
    fun backgroundThenReturnIsReported() {
        val policy = ForegroundReturnPolicy()
        policy.onDetach()
        assertTrue(policy.onBackgroundDelayElapsed())
        assertTrue(policy.onAttach())
    }

    @Test
    fun quickActivitySwitchIsNotBackground() {
        val policy = ForegroundReturnPolicy()
        policy.onDetach()
        // 应用内 A→B：延迟窗口内就 attach，不经过后台确认。
        assertFalse(policy.onAttach())
    }

    @Test
    fun returnIsConsumedOnlyOnce() {
        val policy = ForegroundReturnPolicy()
        policy.onDetach()
        policy.onBackgroundDelayElapsed()
        assertTrue(policy.onAttach())
        assertFalse(policy.onAttach())
    }

    @Test
    fun neverBackgroundNeverReturns() {
        val policy = ForegroundReturnPolicy()
        assertFalse(policy.onAttach())
        assertFalse(policy.onBackgroundDelayElapsed())
    }

    @Test
    fun detachAfterReturnNeedsAnotherBackgroundToReportAgain() {
        val policy = ForegroundReturnPolicy()
        policy.onDetach()
        policy.onBackgroundDelayElapsed()
        assertTrue(policy.onAttach())
        // 回到前台后再次应用内切换，不算后台。
        policy.onDetach()
        assertFalse(policy.onAttach())
    }
}
