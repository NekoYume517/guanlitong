package com.sdmu.guanlitong.data.jwxt

import org.junit.Assert.assertEquals
import org.junit.Test

/** 周次解析：分号（含半角）必须切段，单双周只作用于紧邻的那一段。 */
class ZcdParserTest {

    @Test
    fun halfWidthSemicolonSplitsSegments() {
        // 半角分号没切段时，「单」会作用到前一段，2、4、6 周会被错误丢掉。
        assertEquals(
            listOf(1, 2, 3, 5, 7),
            ZcdParser.parse("1-3周;5-7周(单)"),
        )
    }

    @Test
    fun fullWidthSemicolonSplitsSegments() {
        assertEquals(listOf(1, 2, 3, 5, 7), ZcdParser.parse("1-3周；5-7周(单)"))
    }

    @Test
    fun commaSeparatedSegmentsKeepOddEvenMarks() {
        assertEquals(
            listOf(1, 2, 3, 5, 7) + (8..16).toList(),
            ZcdParser.parse("1-3周,5-7周(单),8-16周"),
        )
        assertEquals(listOf(2, 4, 6), ZcdParser.parse("1-6周(双)"))
    }

    @Test
    fun blankInputReturnsEmpty() {
        assertEquals(emptyList<Int>(), ZcdParser.parse("  "))
    }
}