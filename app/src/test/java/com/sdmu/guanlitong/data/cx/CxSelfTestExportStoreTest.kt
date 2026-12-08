package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 已导出自测的本地编解码：跨账号隔离、坏数据不崩。 */
class CxSelfTestExportStoreTest {

    private fun export(id: String, account: String, title: String = "自测") = CxSelfTestExport(
        id = id,
        accountKey = account,
        courseName = "课程",
        title = title,
        exportedAtMs = 100L,
        questions = listOf(
            CxSelfTestExportQuestion(1, "单选题", "题干", listOf("A. 甲"), "A", analysis = "解析"),
        ),
    )

    @Test
    fun roundTripKeepsQuestions() {
        val list = listOf(export("e1", "acc1"), export("e2", "acc2"))
        val decoded = decodeExports(encodeExports(list))
        assertEquals(list, decoded)
    }

    @Test
    fun badDataIsDropped() {
        assertTrue(decodeExports(null).isEmpty())
        assertTrue(decodeExports("not json").isEmpty())
        assertTrue(decodeExports("[]").isEmpty())
    }

    @Test
    fun accountFilteringIsExplicit() {
        val all = decodeExports(encodeExports(listOf(export("e1", "acc1"), export("e2", "acc2"))))
        assertEquals(listOf("e1"), all.filter { it.accountKey == "acc1" }.map { it.id })
    }
}
