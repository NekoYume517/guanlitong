package com.sdmu.guanlitong.data.zhs

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 知到课程名片内存索引：按账号隔离，secret 不落盘，退出即清空。 */
class ZhsCourseCacheTest {

    private fun course(id: Long, recruit: Long) = ZhsCourse(
        courseId = id,
        recruitId = recruit,
        name = "大学英语",
        teacher = "李老师",
        school = "山东管理学院",
        progress = 42,
        shared = true,
        smart = false,
        secret = "signed-course-secret",
    )

    @After
    fun tearDown() = ZhsCourseCache.clear()

    @Test
    fun `same account restores secret and progress`() {
        ZhsCourseCache.save("13800000000", listOf(course(1L, 100L)))
        val restored = ZhsCourseCache.peek("13800000000", 1L, 100L)
        assertEquals("signed-course-secret", restored?.secret)
        assertEquals(42, restored?.progress)
    }

    @Test
    fun `another account cannot read entries`() {
        ZhsCourseCache.save("13800000000", listOf(course(1L, 100L)))
        assertNull(ZhsCourseCache.peek("13900000000", 1L, 100L))
    }

    @Test
    fun `blank account is neither cached nor readable`() {
        ZhsCourseCache.save("", listOf(course(1L, 100L)))
        ZhsCourseCache.save(null, listOf(course(2L, 200L)))
        assertEquals(0, ZhsCourseCache.size)
        assertNull(ZhsCourseCache.peek(null, 1L, 100L))
    }

    @Test
    fun `clear wipes all accounts`() {
        ZhsCourseCache.save("a", listOf(course(1L, 100L)))
        ZhsCourseCache.save("b", listOf(course(2L, 200L)))
        ZhsCourseCache.clear()
        assertEquals(0, ZhsCourseCache.size)
    }
}
