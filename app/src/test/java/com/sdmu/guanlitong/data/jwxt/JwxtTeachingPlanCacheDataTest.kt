package com.sdmu.guanlitong.data.jwxt

import com.sdmu.guanlitong.data.CacheShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class FakeShelf : CacheShelf {
    val values = mutableMapOf<String, String>()
    override fun get(key: String): String? = values[key]
    override fun put(key: String, value: String) { values[key] = value }
    override fun clear() = values.clear()
}

/** 教学计划缓存：详情路由只带 planId，标题从缓存恢复；坏数据按未命中处理。 */
class JwxtTeachingPlanCacheDataTest {

    private fun plan(id: String) = TeachingPlanItem(
        id = id,
        major = "信息管理与信息系统（本科）",
        majorNo = "120102",
        grade = "2024",
        years = "4",
        courseCount = "62",
        category = "本科",
    )

    @Test
    fun `save then peek round trips display fields`() {
        val cache = JwxtTeachingPlanCacheData(FakeShelf())
        cache.save(listOf(plan("A1"), plan("A2")))
        val restored = cache.peek("A2")
        assertEquals("A2", restored?.id)
        assertEquals("信息管理与信息系统（本科）", restored?.major)
        assertEquals("2024", restored?.grade)
        assertEquals("62", restored?.courseCount)
    }

    @Test
    fun `peek returns null for unknown or blank id`() {
        val cache = JwxtTeachingPlanCacheData(FakeShelf())
        cache.save(listOf(plan("A1")))
        assertNull(cache.peek("missing"))
        assertNull(cache.peek(""))
        assertNull(cache.peek("  "))
    }

    @Test
    fun `corrupt json is treated as miss`() {
        val shelf = FakeShelf()
        val cache = JwxtTeachingPlanCacheData(shelf)
        shelf.put("plan_A1", "{not json")
        assertNull(cache.peek("A1"))
    }

    @Test
    fun `id mismatch is rejected`() {
        val shelf = FakeShelf()
        val cache = JwxtTeachingPlanCacheData(shelf)
        cache.save(listOf(plan("A1")))
        // 键被改到别的 id 上时不能串数据。
        shelf.put("plan_A2", shelf.get("plan_A1")!!)
        assertNull(cache.peek("A2"))
    }

    @Test
    fun `clear wipes entries`() {
        val shelf = FakeShelf()
        val cache = JwxtTeachingPlanCacheData(shelf)
        cache.save(listOf(plan("A1")))
        cache.clear()
        assertNull(cache.peek("A1"))
    }
}
