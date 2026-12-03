package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 错峰启动节奏：首门立即、逐门递增、8 门约 3 秒内全部启动、抖动裁剪到上限。 */
class BatchStaggerTest {

    @Test
    fun firstCourseStartsImmediately() {
        assertEquals(0L, BatchStagger.delayMs(0))
        assertEquals(0L, BatchStagger.delayMs(-3))
    }

    @Test
    fun delayGrowsByBasePerIndex() {
        assertEquals(400L, BatchStagger.delayMs(1, jitterMs = 0))
        assertEquals(1_200L, BatchStagger.delayMs(3, jitterMs = 0))
        assertEquals(2_800L, BatchStagger.delayMs(7, jitterMs = 0))
    }

    @Test
    fun eighthCourseStartsWithinAboutFourSeconds() {
        // 最坏情况：第 7 门叠加满抖动，也要在约 3 秒内启动，让 8 门看起来是并行。
        assertEquals(3_000L, BatchStagger.delayMs(7, jitterMs = BatchStagger.JITTER_MS))
        assertTrue(BatchStagger.delayMs(7, jitterMs = BatchStagger.JITTER_MS) <= 4_000L)
    }

    @Test
    fun jitterIsClampedToRange() {
        assertEquals(400L, BatchStagger.delayMs(1, jitterMs = -500))
        assertEquals(600L, BatchStagger.delayMs(1, jitterMs = 5_000))
    }

    @Test
    fun sequenceIsMonotonic() {
        val delays = (0..7).map { BatchStagger.delayMs(it, jitterMs = 0) }
        assertEquals(delays.sorted(), delays)
    }
}
