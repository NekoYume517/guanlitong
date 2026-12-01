package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.JwxtPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 导航策略：根 Tab、返回意图、重复入栈、深链合法性。 */
class NavPolicyTest {

    @Test
    fun `bottom bar only on roots`() {
        assertTrue(NavPolicy.isRoot("overview"))
        assertTrue(NavPolicy.isRoot("features"))
        assertTrue(NavPolicy.isRoot("me"))
        assertFalse(NavPolicy.isRoot("jwxt/Timetable"))
        assertFalse(NavPolicy.isRoot("account/jwxt"))
        assertFalse(NavPolicy.isRoot(null))
    }

    @Test
    fun `back is delegated to the official stack`() {
        // 不再有自定义 BackIntent：根 Tab 由 popUpTo(概览) 保证返回概览。
        assertTrue(NavPolicy.isRoot("features"))
        assertTrue(NavPolicy.isRoot("me"))
        assertFalse(NavPolicy.isRoot("onboarding"))
    }

    @Test
    fun `repeated entry to same route does not push`() {
        assertFalse(NavPolicy.shouldPush("jwxt/Grades", "jwxt/Grades"))
        assertTrue(NavPolicy.shouldPush("jwxt/Grades", "jwxt/Exams"))
        assertTrue(NavPolicy.shouldPush(null, "jwxt/Grades"))
    }

    @Test
    fun `deep link accepts known routes only`() {
        assertEquals("jwxt/Grades", NavPolicy.deepLink(Routes.jwxt(JwxtPage.Grades)))
        assertEquals("cx/Sign", NavPolicy.deepLink(Routes.cx(CxPage.Sign)))
        assertEquals("overview", NavPolicy.deepLink("overview"))
    }

    @Test
    fun `deep link rejects unknown or blank`() {
        assertNull(NavPolicy.deepLink(null))
        assertNull(NavPolicy.deepLink(""))
        assertNull(NavPolicy.deepLink("jwxt/NotAPage"))
        assertNull(NavPolicy.deepLink("evil/route"))
    }

    @Test
    fun `sportsyun login success returns only to explicitly requested data page`() {
        val target = Routes.sportsyun(com.sdmu.guanlitong.data.SportsyunPage.History)
        assertEquals(target, NavPolicy.loginReturnTarget("sportsyun", target, loginSucceeded = true))
        assertNull(NavPolicy.loginReturnTarget("sportsyun", target, loginSucceeded = false))
        assertNull(NavPolicy.loginReturnTarget("jwxt", target, loginSucceeded = true))
        assertNull(NavPolicy.loginReturnTarget("sportsyun", null, loginSucceeded = true))
        assertNull(
            NavPolicy.loginReturnTarget(
                "sportsyun",
                Routes.sportsyun(com.sdmu.guanlitong.data.SportsyunPage.Password),
                loginSucceeded = true,
            ),
        )
    }

    @Test
    fun `root reselect stays on same root`() {
        assertFalse(NavPolicy.shouldNavigateRoot("features", "features"))
        assertTrue(NavPolicy.shouldNavigateRoot("overview", "features"))
    }
}
