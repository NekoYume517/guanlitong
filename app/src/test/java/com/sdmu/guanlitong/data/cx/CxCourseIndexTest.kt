package com.sdmu.guanlitong.data.cx

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 课程名片内存索引：按账号隔离，退出即清空，不落盘。 */
class CxCourseIndexTest {

    private fun session(uid: String) = CxSession(phone = "138$uid", cookies = mapOf("k" to "v"), uid = uid)

    private fun course(id: String, clazz: String) = CxCourse(
        courseId = id,
        clazzId = clazz,
        personId = "9001",
        name = "高等数学",
        teacher = "王老师",
        coverUrl = "https://cover/1.png",
        link = "https://mooc/course?courseId=$id",
    )

    @After
    fun tearDown() = CxCourseIndex.clear()

    @Test
    fun `same account round trips personId and name`() {
        val s = session("100")
        CxCourseIndex.save(s, listOf(course("1", "10")))
        val restored = CxCourseIndex.peek(s, "1", "10")
        assertEquals("9001", restored?.personId)
        assertEquals("高等数学", restored?.name)
    }

    @Test
    fun `another account cannot read entries`() {
        CxCourseIndex.save(session("100"), listOf(course("1", "10")))
        assertNull(CxCourseIndex.peek(session("200"), "1", "10"))
    }

    @Test
    fun `logged out session reads nothing`() {
        CxCourseIndex.save(session("100"), listOf(course("1", "10")))
        assertNull(CxCourseIndex.peek(null, "1", "10"))
    }

    @Test
    fun `clear wipes all accounts`() {
        CxCourseIndex.save(session("100"), listOf(course("1", "10")))
        CxCourseIndex.save(session("200"), listOf(course("2", "20")))
        CxCourseIndex.clear()
        assertEquals(0, CxCourseIndex.size)
        assertNull(CxCourseIndex.peek(session("100"), "1", "10"))
    }

    @Test
    fun `session without uid falls back to phone`() {
        val s = CxSession(phone = "13800000000", cookies = mapOf("k" to "v"), uid = "")
        CxCourseIndex.save(s, listOf(course("1", "10")))
        assertEquals("高等数学", CxCourseIndex.peek(s, "1", "10")?.name)
    }

    @Test
    fun `session without uid and phone is not cached`() {
        val s = CxSession(phone = "", cookies = emptyMap(), uid = "")
        CxCourseIndex.save(s, listOf(course("1", "10")))
        assertEquals(0, CxCourseIndex.size)
    }
}
