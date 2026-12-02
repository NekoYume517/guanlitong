package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** 错峰启动节奏：首门立即、逐门递增、抖动裁剪到上限。 */
class BatchStaggerTest {

    @Test
    fun firstCourseStartsImmediately() {
        assertEquals(0L, BatchStagger.delayMs(0))
        assertEquals(0L, BatchStagger.delayMs(-3))
    }

    @Test
    fun delayGrowsByBasePerIndex() {
        assertEquals(2_000L, BatchStagger.delayMs(1, jitterMs = 0))
        assertEquals(6_000L, BatchStagger.delayMs(3, jitterMs = 0))
        assertEquals(14_000L, BatchStagger.delayMs(7, jitterMs = 0))
    }

    @Test
    fun jitterIsClampedToRange() {
        assertEquals(2_000L, BatchStagger.delayMs(1, jitterMs = -500))
        assertEquals(2_800L, BatchStagger.delayMs(1, jitterMs = 5_000))
    }

    @Test
    fun sequenceIsMonotonic() {
        val delays = (0..7).map { BatchStagger.delayMs(it, jitterMs = 0) }
        assertEquals(delays.sorted(), delays)
    }
}
