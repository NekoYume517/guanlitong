package com.sdmu.guanlitong.service

/**
 * 多课程批次的错峰启动节奏：第 0 门立刻开，第 i 门延后 `i * BASE + 随机抖动`，
 * 避免 8 门课在同一瞬间同时打接口。纯逻辑，便于单测。
 */
object BatchStagger {

    /** 每门课之间递增的基准间隔。 */
    const val BASE_MS = 2_000L

    /** 抖动上限：在基准上再随机叠加 0..JITTER_MS，避免固定节奏被识别。 */
    const val JITTER_MS = 800L

    /** @param jitterMs 期望叠加的随机抖动，会被裁剪到 0..JITTER_MS。 */
    fun delayMs(index: Int, jitterMs: Long = 0L): Long {
        if (index <= 0) return 0L
        return index * BASE_MS + jitterMs.coerceIn(0L, JITTER_MS)
    }
}
