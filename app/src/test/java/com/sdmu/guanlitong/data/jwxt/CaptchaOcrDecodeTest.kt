package com.sdmu.guanlitong.data.jwxt

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptchaOcrDecodeTest {

    // 0 是 CTC 空白类，其余下标对应下面这个迷你字符集。
    private val charset = listOf("", "A", "B", "C", "D", "E", "F", "G", "5", "9")

    @Test
    fun skipsRepeatedFramesAndBlanks() {
        val indices = longArrayOf(0, 0, 1, 1, 0, 2, 0, 0, 3, 0)
        assertEquals("ABC", CaptchaOcr.decodeIndices(indices, charset))
    }

    @Test
    fun keepsAlphanumericOnlyAndLimitsToSix() {
        val indices = longArrayOf(8, 0, 9, 0, 1, 0, 2, 0, 3, 0, 4, 0, 5)
        assertEquals("59ABCD", CaptchaOcr.decodeIndices(indices, charset))
    }

    @Test
    fun ignoresOutOfRangeIndices() {
        val indices = longArrayOf(1, 99, 2)
        assertEquals("AB", CaptchaOcr.decodeIndices(indices, charset))
    }
}