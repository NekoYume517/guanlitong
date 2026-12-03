package com.sdmu.guanlitong.service

/**
 * 多课程批次的错峰启动节奏：第 0 门立刻开，第 i 门延后 `i * BASE + 随机抖动`。
 *
 * 基准刻意压短：8 门课最晚约 3 秒内全部进入「扫描章节」，用户能直观看到 8 门
 * 同时在跑，而不是长时间只看到 1 门。仍保留递增与随机抖动，避免 8 门在同一瞬间
 * 同时打接口；单门课内部的章节节奏不受影响，仍按各自引擎串行推进。
 *
 * 纯逻辑，便于单测。
 */
object BatchStagger {

    /** 每门课之间递增的基准间隔；抖动小于它，保证启动顺序与课程顺序一致。 */
    const val BASE_MS = 400L

    /** 抖动上限：在基准上再随机叠加 0..JITTER_MS，避免固定节奏被识别。 */
    const val JITTER_MS = 200L

    /** @param jitterMs 期望叠加的随机抖动，会被裁剪到 0..JITTER_MS。 */
    fun delayMs(index: Int, jitterMs: Long = 0L): Long {
        if (index <= 0) return 0L
        return index * BASE_MS + jitterMs.coerceIn(0L, JITTER_MS)
    }
}
