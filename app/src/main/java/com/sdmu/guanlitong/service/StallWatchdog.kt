package com.sdmu.guanlitong.service

/**
 * 「任务疑似停摆」的判定，纯逻辑。
 *
 * 只看状态里的最近更新时间：运行中连续 [thresholdMs] 没有新进度就认为疑似卡住。
 * 同一段停摆只提醒一次；一旦有新的更新时间（说明恢复了）就重新布防，
 * 不会在卡住期间反复弹通知。
 */
class StallWatchdog(
    private val thresholdMs: Long = DEFAULT_THRESHOLD_MS,
) {

    private var lastSeenUpdatedAt = -1L
    private var alerted = false

    /** 返回 true 表示这一刻应当发一次提示。 */
    fun check(now: Long, updatedAt: Long, running: Boolean): Boolean {
        if (!running) {
            lastSeenUpdatedAt = -1L
            alerted = false
            return false
        }
        if (updatedAt != lastSeenUpdatedAt) {
            lastSeenUpdatedAt = updatedAt
            alerted = false
            return false
        }
        if (alerted) return false
        if (updatedAt <= 0L || now - updatedAt < thresholdMs) return false
        alerted = true
        return true
    }

    fun reset() {
        lastSeenUpdatedAt = -1L
        alerted = false
    }

    companion object {
        /** 章节刷课的心跳间隔是秒级、资料是 5 秒、知到是十几秒，10 分钟足够区分「慢」与「卡」。 */
        const val DEFAULT_THRESHOLD_MS = 10L * 60L * 1000L
    }
}

/**
 * 网络请求的有限重试策略，纯逻辑。
 *
 * 只用于「单次请求超时/连接失败」这类可重试错误；4xx、风控与登录失效不重试。
 * 退避间隔有上限，重试次数有上限，绝不无限重试。
 */
object NetworkRetryPolicy {

    const val MAX_ATTEMPTS = 3
    const val BASE_DELAY_MS = 500L
    const val MAX_DELAY_MS = 4_000L

    /** 第 [attempt] 次重试前要等多久（attempt 从 1 开始，1 表示首次请求）。 */
    fun delayBefore(attempt: Int): Long {
        if (attempt <= 1) return 0L
        val raw = BASE_DELAY_MS shl (attempt - 2).coerceIn(0, 8)
        return raw.coerceIn(0L, MAX_DELAY_MS)
    }

    fun canRetry(attempt: Int): Boolean = attempt < MAX_ATTEMPTS
}