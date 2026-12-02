package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.JwxtPage
import com.sdmu.guanlitong.data.PuPage
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.SportsyunPage
import com.sdmu.guanlitong.data.ZhsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 路由表：路径形状、参数转义、非法输入回落。 */
class RoutesTest {

    @Test
    fun `root routes are stable`() {
        assertEquals(listOf("overview", "features", "me"), Routes.roots)
    }

    @Test
    fun `page routes use enum names`() {
        assertEquals("jwxt/Timetable", Routes.jwxt(JwxtPage.Timetable))
        assertEquals("sdgy/Power", Routes.sdgy(SdgyPage.Power))
        assertEquals("pu/Scan", Routes.pu(PuPage.Scan))
        assertEquals("cx/Sign", Routes.cx(CxPage.Sign))
        assertEquals("zhs/Courses", Routes.zhs(ZhsPage.Courses))
        assertEquals("sportsyun/History", Routes.sportsyun(SportsyunPage.History))
    }

    @Test
    fun `plan detail carries only planId`() {
        val route = Routes.jwxtPlanDetail("A/B 2024")
        assertTrue(route.startsWith("jwxt_plan_detail/"))
        assertEquals("A/B 2024", (Routes.decode(route) as Dest.JwxtPlanDetail).planId)
    }

    @Test
    fun `cx course routes carry only ids`() {
        val route = Routes.cxCourseDetail("12345", "678")
        assertTrue(route.contains("courseId=12345"))
        assertTrue(route.contains("clazzId=678"))
        assertTrue(!route.contains("cookie", ignoreCase = true))
    }

    @Test
    fun `zhs course route uses long path segments`() {
        assertEquals("zhs_course_detail/42/9001", Routes.zhsCourseDetail(42L, 9001L))
        assertEquals("zhs_course_chapters/42/9001", Routes.zhsCourseChapters(42L, 9001L))
        assertEquals("zhs_course_report/42/9001", Routes.zhsCourseReport(42L, 9001L))
        assertEquals("zhs_course_qa/42/9001", Routes.zhsCourseQa(42L, 9001L))
        // 回答详情是独立二级页：只带课程与问题稳定 ID，问题 id 做转义。
        assertEquals(
            "zhs_course_qa_answer/42/9001/q%2F1",
            Routes.zhsCourseQaAnswer(42L, 9001L, "q/1"),
        )
    }

    @Test
    fun `work and classroom detail carry handles only`() {
        assertEquals("cx_work/abc-123", Routes.cxWork("abc-123"))
        assertEquals("sdgy_classroom_detail/h1", Routes.sdgyClassroomDetail("h1"))
    }

    @Test
    fun `web route never embeds raw url`() {
        val secret = "https://host/path?token=abc123&cookie=JSESSIONID=xyz"
        val route = Routes.web("电费", "app1", "2", WebRequests.put(secret))
        assertTrue(!route.contains("abc123"))
        assertTrue(!route.contains("JSESSIONID"))
        assertTrue(!route.contains("https://"))
    }

    @Test
    fun `service web auto return is explicit and carries only a handle`() {
        assertEquals("service_web/jwxt?key=", Routes.serviceWeb("jwxt", handle = ""))
        val withReturn = Routes.serviceWeb("grab", handle = "abc", returnAfterLogin = true)
        assertEquals("service_web/grab?key=abc&returnAfterLogin=1", withReturn)
        assertEquals(Dest.ServiceWeb("grab"), Routes.decode(withReturn))
    }

    @Test
    fun `gesture route carries stable ids and handle`() {
        val route = Routes.cxGesture("8000", "c1", "cl1", GestureSignRequests.put("高数", "手势"))
        assertTrue(route.contains("activeId=8000"))
        assertTrue(route.contains("courseId=c1"))
        assertTrue(route.contains("classId=cl1"))
        assertTrue(!route.contains("高数"))
    }

    @Test
    fun `encode and decode round trip`() {
        val values = listOf("", "abc", "A/B", "中文 空格", "a?b=c&d", "100%", "x#y")
        values.forEach { value ->
            assertEquals(value, Routes.decodeComponent(Routes.encodeComponent(value)))
        }
    }

    @Test
    fun `encode escapes reserved characters`() {
        assertEquals("a%2Fb", Routes.encodeComponent("a/b"))
        assertEquals("a%3Fb", Routes.encodeComponent("a?b"))
        assertEquals("a%25b", Routes.encodeComponent("a%b"))
        assertEquals("a-b_c.d~e", Routes.encodeComponent("a-b_c.d~e"))
    }

    @Test
    fun `decode leaves invalid percent sequences as-is`() {
        assertEquals("a%zzb", Routes.decodeComponent("a%zzb"))
        assertEquals("abc%", Routes.decodeComponent("abc%"))
    }

    // ── decode 的受控枚举与非法参数 ────────────────────────────

    @Test
    fun `decode accepts all page enums`() {
        JwxtPage.entries.forEach {
            assertEquals(Dest.Jwxt(it), Routes.decode(Routes.jwxt(it)))
        }
        SdgyPage.entries.forEach { assertEquals(Dest.Sdgy(it), Routes.decode(Routes.sdgy(it))) }
        PuPage.entries.forEach { assertEquals(Dest.Pu(it), Routes.decode(Routes.pu(it))) }
        CxPage.entries.forEach { assertEquals(Dest.Cx(it), Routes.decode(Routes.cx(it))) }
        ZhsPage.entries.forEach { assertEquals(Dest.Zhs(it), Routes.decode(Routes.zhs(it))) }
        SportsyunPage.entries.forEach {
            assertEquals(Dest.Sportsyun(it), Routes.decode(Routes.sportsyun(it)))
        }
    }

    @Test
    fun `decode rejects unknown enum names`() {
        assertNull(Routes.decode("jwxt/NotAPage"))
        assertNull(Routes.decode("cx/NotAPage"))
        assertNull(Routes.decode("sportsyun/Run"))
    }

    @Test
    fun `decode rejects malformed shapes`() {
        assertNull(Routes.decode(""))
        assertNull(Routes.decode("/"))
        assertNull(Routes.decode("jwxt"))
        assertNull(Routes.decode("jwxt/Timetable/extra"))
        assertNull(Routes.decode("unknown/route"))
        assertNull(Routes.decode("account"))
        assertNull(Routes.decode("pu_activity/notANumber"))
    }

    @Test
    fun `account management and smart now debug are standalone full screen routes`() {
        assertEquals("account_management", Routes.accountManagement())
        assertEquals(Dest.Simple(Routes.ACCOUNT_MANAGEMENT), Routes.decode(Routes.accountManagement()))
        assertEquals("smart_now_debug", Routes.smartNowDebug())
        assertEquals(Dest.Simple(Routes.SMART_NOW_DEBUG), Routes.decode(Routes.smartNowDebug()))
    }

    @Test
    fun `decode reads account and pu activity`() {
        assertEquals(Dest.Account("jwxt"), Routes.decode("account/jwxt"))
        assertEquals(Dest.PuActivity(123L), Routes.decode("pu_activity/123"))
    }

    @Test
    fun `sportsyun account return route is explicit and encoded`() {
        val target = Routes.sportsyun(SportsyunPage.Prescription)
        val account = Routes.account("sportsyun", returnAfterLogin = target)
        assertEquals("account/sportsyun?returnAfterLogin=sportsyun%2FPrescription", account)
        assertEquals(Dest.Account("sportsyun"), Routes.decode(account))
        assertEquals("account/sportsyun", Routes.account("sportsyun"))
    }

    @Test
    fun `decode handles query strings on page routes`() {
        assertEquals(Dest.Cx(CxPage.Sign), Routes.decode("cx/Sign?from=widget"))
    }

    // ── 功能目录：路由 round-trip ──────────────────────────────

    @Test
    fun `feature routes resolve from catalog`() {
        // 所有原生功能都能从功能 id 拿到路由，且能反解回动作。
        FeatureCatalog.features.forEach { feature ->
            val route = Routes.feature(feature.id)
            when (feature.action) {
                is FeatureAction.SdgyApp, is FeatureAction.External -> assertNull(route)
                else -> assertEquals(Routes.routeOf(feature.action), route)
            }
        }
    }

    @Test
    fun `actionOf round trips native features`() {
        FeatureCatalog.features.forEach { feature ->
            val route = Routes.routeOf(feature.action) ?: return@forEach
            assertEquals(feature.action, Routes.actionOf(route))
        }
    }

    @Test
    fun `featureId ignores detail routes`() {
        assertNull(Routes.featureId("jwxt_plan_detail/abc"))
        assertNull(Routes.featureId("cx_work/handle"))
        assertNull(Routes.featureId("overview"))
        assertEquals("jwxt.grades", Routes.featureId("jwxt/Grades"))
        assertEquals("srun.login", Routes.featureId("srun"))
    }

    @Test
    fun `repeated entry uses identical route`() {
        // 幂等入栈依赖 route 字符串相等：同参数必须生成完全相同的路由。
        assertEquals(Routes.jwxt(JwxtPage.Grades), Routes.jwxt(JwxtPage.Grades))
        assertEquals(Routes.cxCourseHome("1", "2"), Routes.cxCourseHome("1", "2"))
        assertNotEquals(Routes.cxCourseHome("1", "2"), Routes.cxCourseHome("1", "3"))
    }
}
