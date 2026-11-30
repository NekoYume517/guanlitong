package com.sdmu.guanlitong.ui.navigation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 路由参数暂存：句柄唯一、只读可取、敏感值不进路由。 */
class PayloadVaultTest {

    @After
    fun tearDown() {
        WorkRequests.clear()
        WebRequests.clear()
        GestureSignRequests.clear()
    }

    @Test
    fun `handles are unique per put`() {
        val a = WorkRequests.put("https://x/intoexamorwork?token=1", "作业一")
        val b = WorkRequests.put("https://x/intoexamorwork?token=1", "作业一")
        assertNotEquals(a, b)
    }

    @Test
    fun `peek does not consume payload`() {
        val handle = WorkRequests.put("https://x/entry?session=abc", "作业")
        assertEquals("https://x/entry?session=abc", WorkRequests.peek(handle)?.entryUrl)
        // 重组/进程内恢复需要能重复读到。
        assertEquals("作业", WorkRequests.peek(handle)?.title)
    }

    @Test
    fun `unknown handle returns null`() {
        assertNull(WorkRequests.peek("missing"))
        assertNull(WebRequests.peek("missing"))
        assertNull(GestureSignRequests.peek("missing"))
    }

    @Test
    fun `remove drops payload`() {
        val handle = WebRequests.put("https://sdgy/app?token=secret")
        assertEquals("https://sdgy/app?token=secret", WebRequests.peek(handle))
        WebRequests.remove(handle)
        assertNull(WebRequests.peek(handle))
    }

    @Test
    fun `clear wipes all`() {
        val a = WorkRequests.put("u1", "t1")
        val b = WebRequests.put("u2")
        WorkRequests.clear()
        WebRequests.clear()
        assertNull(WorkRequests.peek(a))
        assertNull(WebRequests.peek(b))
    }

    @Test
    fun `generic vault keeps values isolated`() {
        val vault = PayloadVault<String>()
        val h1 = vault.put("one")
        val h2 = vault.put("two")
        assertEquals(2, vault.size)
        assertEquals("one", vault.peek(h1))
        assertEquals("two", vault.peek(h2))
        vault.remove(h1)
        assertNull(vault.peek(h1))
        assertEquals("two", vault.peek(h2))
        vault.clear()
        assertEquals(0, vault.size)
    }

    @Test
    fun `gesture payload keeps display names out of route`() {
        val handle = GestureSignRequests.put("高等数学", "第 3 次手势签到")
        val payload = GestureSignRequests.peek(handle)
        assertEquals("高等数学", payload?.courseName)
        assertEquals("第 3 次手势签到", payload?.activeName)
        val route = Routes.cxGesture("1", "2", "3", handle)
        assertTrue(route.all { it.code < 128 })
    }
}
