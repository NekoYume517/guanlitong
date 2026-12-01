package com.sdmu.guanlitong.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 静默重登纯决策单测：冷却窗口与「是否需要重登」的前置条件。
 * 不触网、不依赖 Android。
 */
class AutoLoginPolicyTest {

    @Test
    fun cooldownBlocksRetriesUntilWindowEnds() {
        val failedAt = 1_000_000L
        val blockedUntil = failedAt + AutoLoginPolicy.COOLDOWN_MS

        assertFalse("刚失败立即重试应被冷却挡住", AutoLoginPolicy.shouldAttempt(failedAt + 1, blockedUntil))
        assertFalse("冷却结束前一刻仍挡住", AutoLoginPolicy.shouldAttempt(blockedUntil - 1, blockedUntil))
        assertTrue("冷却到点允许重试", AutoLoginPolicy.shouldAttempt(blockedUntil, blockedUntil))
        assertTrue("成功清零后立即允许（blockedUntil=0）", AutoLoginPolicy.shouldAttempt(failedAt, 0L))
    }

    @Test
    fun reloginNeedsAccountLoginAndSavedPassword() {
        assertFalse("已有会话不需要重登", AutoLoginPolicy.needsRelogin(true, true, "20240001", "pw"))
        assertFalse("账号未登录不重登", AutoLoginPolicy.needsRelogin(false, false, "20240001", "pw"))
        assertFalse("没有账号名不重登", AutoLoginPolicy.needsRelogin(false, true, "  ", "pw"))
        assertFalse("没有保存密码不重登（绝不用空密码打服务端）", AutoLoginPolicy.needsRelogin(false, true, "20240001", null))
        assertFalse("空密码不重登", AutoLoginPolicy.needsRelogin(false, true, "20240001", ""))
        assertTrue("账号已登录且密码齐全才重登", AutoLoginPolicy.needsRelogin(false, true, "20240001", "pw"))
    }
}
