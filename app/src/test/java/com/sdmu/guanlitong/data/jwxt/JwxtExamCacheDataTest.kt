package com.sdmu.guanlitong.data.jwxt

import com.sdmu.guanlitong.data.CacheShelf
import com.sdmu.guanlitong.data.CacheVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JwxtExamCacheDataTest {

    private class MemoryShelf : CacheShelf {
        val values = mutableMapOf<String, String>()

        override fun get(key: String): String? = values[key]

        override fun put(key: String, value: String) {
            values[key] = value
        }

        override fun clear() {
            values.clear()
        }
    }

    private fun exam(name: String) = ExamItem(
        name = name,
        timeText = "14:00-15:40",
        date = "2026-12-01",
        start = "14:00",
        end = "15:40",
        location = "A101",
        type = "考试",
        teacher = "王强",
        campus = "长清校区",
    )

    @Test
    fun `按来源和账号隔离`() {
        val data = JwxtExamCacheData(MemoryShelf(), CacheVersion())
        data.save("grab", "https://jwxt.bansonic.top", "张三", listOf(exam("数据库")))

        assertEquals("数据库", data.peek("grab", "https://jwxt.bansonic.top", "张三")?.exams?.single()?.name)
        assertNull(data.peek("official", "https://jwxt.sdmu.edu.cn/jwglxt", "张三"))
        assertNull(data.peek("grab", "https://jwxt.bansonic.top", "李四"))
    }

    @Test
    fun `空账号不读也不存`() {
        val data = JwxtExamCacheData(MemoryShelf(), CacheVersion())
        data.save("grab", "https://jwxt.bansonic.top", "", listOf(exam("数据库")))

        assertNull(data.peek("grab", "https://jwxt.bansonic.top", ""))
        assertEquals(0, data.version.value.value)
    }

    @Test
    fun `保存成功版本号递增`() {
        val data = JwxtExamCacheData(MemoryShelf(), CacheVersion())
        assertEquals(0, data.version.value.value)

        data.save("grab", "https://jwxt.bansonic.top", "张三", listOf(exam("数据库")))
        assertEquals(1, data.version.value.value)

        data.peek("grab", "https://jwxt.bansonic.top", "张三")
        assertEquals(1, data.version.value.value)
    }

    @Test
    fun `坏缓存按无缓存处理`() {
        val shelf = MemoryShelf()
        val data = JwxtExamCacheData(shelf, CacheVersion())
        data.save("grab", "https://jwxt.bansonic.top", "张三", listOf(exam("数据库")))

        shelf.values.keys.first().let { shelf.values[it] = "{不是 JSON" }
        val reopened = JwxtExamCacheData(shelf, CacheVersion())
        assertNull(reopened.peek("grab", "https://jwxt.bansonic.top", "张三"))
    }
}