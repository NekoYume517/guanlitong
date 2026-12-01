package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.cx.CxProgressCodec
import com.sdmu.guanlitong.data.cx.CxProgressRecord
import com.sdmu.guanlitong.data.zhs.ZhsProgressCodec
import com.sdmu.guanlitong.data.zhs.ZhsProgressCourse
import com.sdmu.guanlitong.data.zhs.ZhsProgressSnapshot
import com.sdmu.guanlitong.data.zhs.ZhsProgressStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressStoreCodecTest {

    private fun zhsSnapshot(courses: List<ZhsProgressCourse>) = ZhsProgressSnapshot(
        accountKey = "hashed-account",
        courses = courses,
        savedAt = 1_700_000_000_000L,
        mayHaveMore = true,
    )

    private fun zhsCourse(id: Long, name: String = "课程$id") = ZhsProgressCourse(
        courseId = id,
        recruitId = id + 100,
        name = name,
        shared = true,
        progress = 40,
    )

    @Test
    fun `知到进度编码只含允许字段且不含 secret 或 cookie`() {
        val raw = ZhsProgressCodec.encode(zhsSnapshot(listOf(zhsCourse(1))))

        assertTrue(raw.contains("courseId"))
        assertTrue(raw.contains("recruitId"))
        assertTrue(raw.contains("progress"))
        listOf("secret", "cookie", "recruitAndCourseId", "aes").forEach { forbidden ->
            assertFalse("不应包含 $forbidden", raw.contains(forbidden, ignoreCase = true))
        }
    }

    @Test
    fun `知到进度可往返且整体替换后消失的课程不再保留`() {
        val first = ZhsProgressCodec.decode(
            ZhsProgressCodec.encode(zhsSnapshot(listOf(zhsCourse(1), zhsCourse(2)))),
        )
        assertEquals(2, first?.courses?.size)

        val second = ZhsProgressCodec.decode(
            ZhsProgressCodec.encode(zhsSnapshot(listOf(zhsCourse(3)))),
        )
        assertEquals(listOf(3L), second?.courses?.map { it.courseId })
    }

    @Test
    fun `知到账号 key 不一致且不包含明文账号`() {
        val first = ZhsProgressStore.keyFor("13800000000")
        val second = ZhsProgressStore.keyFor("13900000000")

        assertNotEquals(first, second)
        assertFalse(first.contains("13800000000"))
        assertEquals(first, ZhsProgressStore.keyFor("13800000000"))
    }

    @Test
    fun `学习通进度编码只含允许字段`() {
        val raw = CxProgressCodec.encode(
            listOf(
                CxProgressRecord(
                    courseId = "c1",
                    clazzId = "clazz",
                    name = "课程",
                    passed = 12,
                    total = 30,
                    unpassedChapters = 2,
                    savedAt = 1_700_000_000_000L,
                ),
            ),
        )

        assertTrue(raw.contains("courseId"))
        assertTrue(raw.contains("passed"))
        assertTrue(raw.contains("total"))
        listOf("personId", "secret", "cookie", "token").forEach { forbidden ->
            assertFalse("不应包含 $forbidden", raw.contains(forbidden, ignoreCase = true))
        }
    }

    @Test
    fun `学习通进度可往返并丢弃无可靠 total 的记录`() {
        val records = CxProgressCodec.decode(
            CxProgressCodec.encode(
                listOf(
                    CxProgressRecord("c1", "clazz", "课程", 12, 30, 2, 1_700_000_000_000L),
                    CxProgressRecord("c2", "clazz", "无总数", 0, 0, 0, 1_700_000_000_000L),
                ),
            ),
        )

        assertEquals(1, records.size)
        assertEquals("c1", records.single().courseId)
        assertEquals(12, records.single().passed)
        assertEquals(30, records.single().total)
    }
}
