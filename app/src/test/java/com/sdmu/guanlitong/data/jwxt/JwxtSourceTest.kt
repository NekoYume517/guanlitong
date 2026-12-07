package com.sdmu.guanlitong.data.jwxt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 锁住「教务来源 → 账号服务 id」的映射。
 *
 * 登录成功后账号按 service.id 存储：官方账号存在 "jwxt"，教务助手存在 "grab"。
 * 缓存刷新读登录态时必须用同一个 id 去 AccountStore 查；一旦回退成用
 * [JwxtSource.key]（官方是 "official"）去查，官方登录后功能页就会一直显示未登录。
 */
class JwxtSourceTest {

    @Test
    fun `官方来源账号服务 id 是 jwxt 而不是 official`() {
        assertEquals("jwxt", JwxtSource.Official.serviceId)
        // key 只用于持久化「当前选哪一路数据」，不能拿来当账号 id。
        assertNotEquals(JwxtSource.Official.key, JwxtSource.Official.serviceId)
    }

    @Test
    fun `教务助手来源账号服务 id 是 grab`() {
        assertEquals("grab", JwxtSource.Grab.serviceId)
        assertEquals(JwxtSource.Grab.key, JwxtSource.Grab.serviceId)
    }

    @Test
    fun `两个来源的账号服务 id 互不相同且非空`() {
        val ids = JwxtSource.entries.map { it.serviceId }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { assertNotEquals("", it) }
    }

    @Test
    fun `fromKey 只按持久化 key 还原来源`() {
        assertEquals(JwxtSource.Official, JwxtSource.fromKey("official"))
        assertEquals(JwxtSource.Grab, JwxtSource.fromKey("grab"))
        // "jwxt" 是账号服务 id，不是来源 key，未知 key 回退官方。
        assertEquals(JwxtSource.Official, JwxtSource.fromKey("jwxt"))
        assertEquals(JwxtSource.Official, JwxtSource.fromKey(null))
    }
}
