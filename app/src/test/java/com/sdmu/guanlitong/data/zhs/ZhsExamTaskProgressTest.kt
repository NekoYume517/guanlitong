package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Test

/** 刷分进度：整卷得分进度、无上限时的轮次估算、日志裁剪、状态文案。 */
class ZhsExamTaskProgressTest {

    @Test
    fun fractionUsesHalfRoundWithinBoundsWithoutScore() {
        assertEquals(0.5f / 6f, ZhsExamTaskProgress.fraction(1, 6, null, null), 0.0001f)
        assertEquals(5.5f / 6f, ZhsExamTaskProgress.fraction(6, 6, null, null), 0.0001f)
        assertEquals(0f, ZhsExamTaskProgress.fraction(0, 6, null, null), 0.0001f)
        assertEquals(0f, ZhsExamTaskProgress.fraction(3, 0, null, null), 0.0001f)
    }

    @Test
    fun fractionClampsOutOfRangeRounds() {
        assertEquals(0f, ZhsExamTaskProgress.fraction(-3, 6, null, null), 0.0001f)
        assertEquals(5.5f / 6f, ZhsExamTaskProgress.fraction(99, 6, null, null), 0.0001f)
    }

    @Test
    fun fractionPrefersScoreOverTotal() {
        assertEquals(19f / 21f, ZhsExamTaskProgress.fraction(2, 0, 19, 21), 0.0001f)
        assertEquals(1f, ZhsExamTaskProgress.fraction(2, 0, 30, 21), 0.0001f)
        assertEquals(0f, ZhsExamTaskProgress.fraction(2, 0, null, 21), 0.0001f)
        assertEquals(0f, ZhsExamTaskProgress.fraction(2, 0, 19, 0), 0.0001f)
    }

    @Test
    fun appendLogKeepsOnlyLatestFiftyLines() {
        var logs = emptyList<String>()
        repeat(60) { index -> logs = ZhsExamTaskProgress.appendLog(logs, "line $index") }

        assertEquals(ZhsExamTaskProgress.MAX_LOGS, logs.size)
        assertEquals("line 10", logs.first())
        assertEquals("line 59", logs.last())
    }

    @Test
    fun appendLogIgnoresBlankLines() {
        val logs = ZhsExamTaskProgress.appendLog(listOf("a"), "   ")
        assertEquals(listOf("a"), logs)
    }

    @Test
    fun statusTextMapsRoundAndScore() {
        assertEquals("准备中", ZhsExamTaskProgress.statusText(0, 6, null, null))
        assertEquals("第 2/6 轮", ZhsExamTaskProgress.statusText(2, 6, null, null))
        assertEquals("第 2/6 轮 · 80 分", ZhsExamTaskProgress.statusText(2, 6, 80, null))
        assertEquals("第 2/6 轮 · 19/21 分", ZhsExamTaskProgress.statusText(2, 6, 19, 21))
    }

    @Test
    fun statusTextWithoutRoundLimit() {
        assertEquals("准备中", ZhsExamTaskProgress.statusText(0, 0, 80, null))
        assertEquals("第 2 轮", ZhsExamTaskProgress.statusText(2, 0, null, null))
        assertEquals("第 2 轮 · 80 分", ZhsExamTaskProgress.statusText(2, 0, 80, null))
        assertEquals("第 2 轮 · 19/21 分", ZhsExamTaskProgress.statusText(2, 0, 19, 21))
    }
}
