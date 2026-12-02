package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 刷题记忆的序列化与作用域：账号隔离、坏数据回退、对题/错题都能还原。 */
class ZhsExamStoreTest {

    @Test
    fun scopeKeyIsolatesAccountsAndPapers() {
        val a = ZhsExamMemoryCodec.scopeKey("13800000000", 100L, "stu1")
        val b = ZhsExamMemoryCodec.scopeKey("13900000000", 100L, "stu1")
        val c = ZhsExamMemoryCodec.scopeKey("13800000000", 101L, "stu1")
        val d = ZhsExamMemoryCodec.scopeKey("13800000000", 100L, "stu2")
        assertNotEquals(a, b)
        assertNotEquals(a, c)
        assertNotEquals(a, d)
        assertEquals(a, ZhsExamMemoryCodec.scopeKey("13800000000", 100L, "stu1"))
    }

    @Test
    fun blankAccountFallsBackToAnonymous() {
        assertEquals("anonymous|1|x", ZhsExamMemoryCodec.scopeKey("", 1L, "x"))
    }

    @Test
    fun encodeDecodeRoundTripsBothSides() {
        val memory = ZhsExamMemory()
            .rememberCorrect("题干一", listOf("甲", "乙"))
            .rememberWrong("题干一", listOf("丙"))
            .rememberWrong("题干二", listOf("丁"))
        val restored = ZhsExamMemoryCodec.decode(ZhsExamMemoryCodec.encode(memory))

        assertEquals(listOf("甲", "乙"), restored.correctOf("题干一"))
        assertEquals(listOf(listOf("丙")), restored.triedOf("题干一"))
        assertEquals(listOf(listOf("丁")), restored.triedOf("题干二"))
    }

    @Test
    fun brokenPayloadFallsBackToEmpty() {
        assertTrue(ZhsExamMemoryCodec.decode("not-json").correct.isEmpty())
        assertTrue(ZhsExamMemoryCodec.decode("{}").tried.isEmpty())
    }

    @Test
    fun repeatedWrongCombinationIsNotDuplicated() {
        val memory = ZhsExamMemory()
            .rememberWrong("题干", listOf("甲"))
            .rememberWrong("题干", listOf("甲"))
        assertEquals(1, memory.triedOf("题干").size)
    }
}
