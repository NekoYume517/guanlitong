package com.sdmu.guanlitong.data.cx

/**
 * 刷课网络瞬断的退避节奏：401/403 立即终止，只有 [CX_CODE_NETWORK] 才重试。
 * 单门课累计最多重试 [BUDGET_MS]（10 分钟），预算耗尽就按失败结束该课；
 * 重试间隔指数增长并封顶 [MAX_DELAY_MS]，避免长时间高频打接口。
 */
object CxNetworkBackoff {

    const val BUDGET_MS = 10 * 60_000L
    const val BASE_MS = 5_000L
    const val MAX_DELAY_MS = 60_000L

    /** 第 [attempt] 次重试前等待多久（attempt 从 1 开始，1 表示首次失败后）。 */
    fun delayBefore(attempt: Int): Long {
        if (attempt <= 1) return 0L
        val shift = (attempt - 2).coerceIn(0, 8)
        return (BASE_MS shl shift).coerceAtMost(MAX_DELAY_MS)
    }

    fun canRetry(elapsedMs: Long): Boolean = elapsedMs < BUDGET_MS

    /** 本次实际等待：不超过剩余预算。 */
    fun nextDelayMs(attempt: Int, elapsedMs: Long): Long {
        if (!canRetry(elapsedMs)) return 0L
        val remaining = (BUDGET_MS - elapsedMs).coerceAtLeast(0L)
        return delayBefore(attempt).coerceAtMost(remaining)
    }
}
