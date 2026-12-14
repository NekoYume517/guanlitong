package com.sdmu.guanlitong.data.jwxt

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrabSelectionTest {

    private fun course(kchId: String, kklxdm: String = "01"): SelectionCourse = SelectionCourse(
        kchId = kchId, code = "C$kchId", name = "课程$kchId", credit = "2",
        cxbj = "0", fxbj = "0", kklxdm = kklxdm, xkkzId = "x$kklxdm",
    )

    @Test
    fun `教学班解析保留两种ID与别名`() {
        val array = JSONArray(
            """
            [
              {"jxb_id":"J1","do_jxb_id":"D1","jxbmc":"01班","jxbzls":"2",
               "yxzrs":"30","jxbrl":"40","sksj":"周一 1-2节","jxdd":"A101",
               "jsxx":"1001/张三/讲师;","kssj":"2026-01-10","jxms":"线下",
               "kclbmc":"专业必修","kcxzmc":"必修","xqumc":"长清校区","can_select":"false"},
              {"jxb_id":"J2","do_jxb_id":"D2","jxbrl":"0","yxzrs":null,"sksj":null}
            ]
            """.trimIndent(),
        )
        val classes = parseTeachingClasses(array)
        assertEquals(2, classes.size)
        val first = classes[0]
        assertEquals("J1", first.jxbId)
        assertEquals("D1", first.doJxbId)
        assertEquals("01班", first.name)
        assertEquals("2", first.jxbzls)
        assertEquals("张三", first.teacher)
        assertEquals("长清校区", first.campus)
        assertEquals("2026-01-10", first.examTime)
        assertEquals("线下", first.teachingMode)
        // 显式 can_select=false 优先于人数推断。
        assertFalse(first.canSelect)
        // jxbrl=0 表示不限额；null 人数不导致解析失败。
        assertTrue(classes[1].canSelect)
        assertNull(classes[1].selected)
    }

    @Test
    fun `课程解析带类型与内嵌班级`() {
        val array = JSONArray(
            """
            [{"kch_id":"K1","kch":"B001","kcmc":"高等数学","xf":"4","kklxdm":"02",
              "cxbj":"0","fxbj":"0","sftj":"1","jxbs":[{"jxb_id":"J1","do_jxb_id":"D1","jxbrl":"20","yxzrs":"10"}]}]
            """.trimIndent(),
        )
        val courses = parseSelectionCourses(array)
        assertEquals(1, courses.size)
        assertEquals("02", courses[0].kklxdm)
        assertEquals(1, courses[0].classes.size)
        assertEquals("J1", courses[0].classes[0].jxbId)
    }

    @Test
    fun `同一课程号不同类型保留为两门`() {
        val merged = mergeSelectionCourses(
            listOf(course("K1", "01")),
            listOf(course("K1", "01"), course("K1", "02")),
        )
        assertEquals(2, merged.size)
        assertEquals(listOf("01", "02"), merged.map { it.kklxdm })
    }

    @Test
    fun `分页合并去重且保持原顺序`() {
        val merged = mergeSelectionCourses(
            listOf(course("K1"), course("K2")),
            listOf(course("K2"), course("K3")),
        )
        assertEquals(listOf("K1", "K2", "K3"), merged.map { it.kchId })
    }

    @Test
    fun `身份切换后旧响应失效`() {
        val gate = SelectionRequestGate()
        val first = gate.invalidate()
        assertTrue(gate.current(first))
        val second = gate.invalidate()
        assertFalse(gate.current(first))
        assertTrue(gate.current(second))
        gate.invalidate()
        assertFalse(gate.current(second))
    }

    @Test
    fun `操作锁在异常后释放且并发请求被拒绝`() = runBlocking {
        val lock = SelectionOperationLock()
        val failed = runCatching {
            lock.run { throw IllegalStateException("写操作失败") }
        }
        assertTrue(failed.isFailure)
        var entered = false
        val ok = lock.run { entered = true }
        assertTrue(ok)
        assertTrue(entered)

        val held = lock.run {
            delay(100)
        }
        assertTrue(held)
    }

    @Test
    fun `持锁期间重入被拒绝`() = runBlocking {
        val lock = SelectionOperationLock()
        var secondResult: Boolean? = null
        val first = launchPair(lock) { secondResult = lock.run { } }
        assertTrue(first)
        assertFalse(secondResult ?: true)
    }

    private suspend fun launchPair(
        lock: SelectionOperationLock,
        second: suspend () -> Unit,
    ): Boolean = lock.run {
        // 在持锁期间尝试第二次进入，应被拒绝而不是排队。
        second()
        delay(20)
    }
}
