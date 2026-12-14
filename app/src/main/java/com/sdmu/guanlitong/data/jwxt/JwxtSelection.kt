package com.sdmu.guanlitong.data.jwxt

import kotlinx.coroutines.sync.Mutex

/** 类型代码与选课控制 ID 共同确定查询范围。 */
data class SelectionTab(
    val kklxdm: String,
    val xkkzId: String,
    val name: String,
    val njdm: String = "",
    val zyh: String = "",
    val gradeId: String = "",
    val majorId: String = "",
    val order: String = "",
    val controlOrder: String = "",
)

data class SelectionLine(
    val tag: String,
    val url: String,
    val latency: String,
    val current: Boolean,
    val prewarmed: Boolean,
)

data class SelectionLines(
    val enabled: Boolean = false,
    val currentLine: String = "",
    val currentUrl: String = "",
    val lines: List<SelectionLine> = emptyList(),
    val myLine: String = "",
)

/** 页面的身份或查询发生变化后，旧响应只能被丢弃。 */
internal class SelectionRequestGate {
    private var generation = 0L
    fun invalidate(): Long = ++generation
    fun current(ticket: Long): Boolean = ticket == generation
}

/** 所有选课写操作共用一个锁，失败和取消也释放锁。 */
internal class SelectionOperationLock {
    private val mutex = Mutex()
    suspend fun run(block: suspend () -> Unit): Boolean {
        if (!mutex.tryLock()) return false
        try {
            block()
        } finally {
            mutex.unlock()
        }
        return true
    }
}

internal fun mergeSelectionCourses(
    previous: List<SelectionCourse>,
    incoming: List<SelectionCourse>,
): List<SelectionCourse> = (previous + incoming).distinctBy { it.identity }
