package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.JwxtPage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 深链/二级页去重：同目标同参数不重复入栈，参数变化产生独立 entry。
 * 覆盖「网页 A 上再开网页 B」「手势 A 再来手势 B」这类 2.10.2 singleTop 无法区分的场景。
 */
class DeepLinkDedupTest {

    @Test
    fun `same page same params dedupes`() {
        val route = Routes.jwxt(JwxtPage.Grades)
        assertFalse(NavPolicy.shouldPush(route, route))
    }

    @Test
    fun `same page different params pushes a new entry`() {
        val a = Routes.cxCourseDetail("1", "10")
        val b = Routes.cxCourseDetail("1", "11")
        assertTrue(NavPolicy.shouldPush(a, b))
        assertTrue(NavPolicy.shouldPush(b, a))
    }

    @Test
    fun `web pages with different handles are distinct entries`() {
        val webA = Routes.web("成绩", "app1", "2", "handle-A")
        val webB = Routes.web("成绩", "app1", "2", "handle-B")
        // 同一模板、不同句柄：必须能各开一页，返回时先回 A。
        assertTrue(NavPolicy.shouldPush(webA, webB))
        assertTrue(NavPolicy.shouldPush(webB, webA))
        assertFalse(NavPolicy.shouldPush(webA, webA))
    }

    @Test
    fun `gesture signs with different activities are distinct entries`() {
        val a = Routes.cxGesture("active-1", "c1", "cl1", "h1")
        val b = Routes.cxGesture("active-2", "c1", "cl1", "h2")
        assertTrue(NavPolicy.shouldPush(a, b))
        assertFalse(NavPolicy.shouldPush(a, a))
    }

    @Test
    fun `same gesture notification twice does not duplicate`() {
        // 同一个活动、同一个句柄：第二次点击同一通知不重复入栈。
        val a = Routes.cxGesture("active-1", "c1", "cl1", "h1")
        assertFalse(NavPolicy.shouldPush(a, a))
    }

    @Test
    fun `deep link to same current page does not push`() {
        assertFalse(NavPolicy.shouldPush("cx/Sign", Routes.cx(CxPage.Sign)))
    }
}
