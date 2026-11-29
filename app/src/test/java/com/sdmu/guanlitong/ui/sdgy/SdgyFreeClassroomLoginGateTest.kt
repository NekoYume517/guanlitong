package com.sdmu.guanlitong.ui.sdgy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 未登录时空闲教室要和其它山管页面走同一个登录门，不摆单独的错误卡。 */
class SdgyFreeClassroomLoginGateTest {
    @Test fun loggedOutAlwaysShowsTheSharedLoginGate() {
        assertTrue(needsSdgyLogin(loggedIn = false, error = null))
        assertTrue(needsSdgyLogin(loggedIn = false, error = "网络没连上"))
    }

    @Test fun loginProblemsShowTheGateEvenIfTheAccountLooksLoggedIn() {
        assertTrue(needsSdgyLogin(loggedIn = true, error = "还没登录山管 App"))
        assertTrue(needsSdgyLogin(loggedIn = true, error = "山管 App 登录已过期"))
    }

    @Test fun ordinaryErrorsKeepTheListAndItsRetry() {
        assertFalse(needsSdgyLogin(loggedIn = true, error = null))
        assertFalse(needsSdgyLogin(loggedIn = true, error = "网络没连上"))
        assertFalse(needsSdgyLogin(loggedIn = true, error = "空闲教室没读出来"))
    }
}
