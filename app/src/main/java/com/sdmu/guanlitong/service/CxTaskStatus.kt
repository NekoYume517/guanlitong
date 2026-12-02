package com.sdmu.guanlitong.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 前台任务（刷课 / 签到）的实时状态，服务写、UI 读。 */
data class CxTaskState(
    val running: Boolean = false,
    val courseName: String = "",
    val phase: String = "",
    val currentIndex: Int = 0,
    val total: Int = 0,
    val currentTask: String = "",
    val position: Int = 0,
    val duration: Int = 0,
    val message: String = "",
    val fatalError: String? = null,
    /** 非空表示「部分失败」：有章节没取到，结果不代表课程真实状态。 */
    val incomplete: String? = null,
    /** 最近一次状态变化的时间，日志里用来判断任务是否还在推进。 */
    val updatedAt: Long = 0,
    /** 多课程并发时的逐课状态；单课程任务为空，UI 回落到上面的旧字段。 */
    val courses: List<CxCourseRunState> = emptyList(),
) {
    val taskPercent: Int
        get() = if (duration <= 0) 0 else (position * 100 / duration).coerceIn(0, 100)

    /**
     * 整体进度。多课程时按各课任务点加权（已完成的课按满额计入），
     * 单课程沿用老的「当前第几节 / 总节数」口径。
     */
    val overallPercent: Int
        get() = if (courses.isNotEmpty()) {
            val totalSum = courses.sumOf { it.total }
            if (totalSum <= 0) {
                0
            } else {
                val doneSum = courses.sumOf {
                    if (it.finished) it.total else (it.currentIndex - 1).coerceAtLeast(0)
                }
                (doneSum * 100 / totalSum).coerceIn(0, 100)
            }
        } else if (total <= 0) {
            0
        } else {
            (currentIndex - 1).coerceAtLeast(0) * 100 / total
        }
}

/** 单门课程的实时刷课状态（8 槽并发时每槽一份）。 */
data class CxCourseRunState(
    val courseId: String,
    val clazzId: String = "",
    val name: String = "",
    /** 固定槽位：0..7。 */
    val slot: Int = 0,
    val phase: String = "",
    val currentIndex: Int = 0,
    val total: Int = 0,
    val position: Int = 0,
    val duration: Int = 0,
    val currentTask: String = "",
    val running: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
    val incomplete: String? = null,
    val message: String = "",
    val updatedAt: Long = 0,
) {
    val percent: Int
        get() = if (total <= 0) 0 else ((currentIndex - 1).coerceAtLeast(0) * 100 / total).coerceIn(0, 100)

    val taskPercent: Int
        get() = if (duration <= 0) 0 else (position * 100 / duration).coerceIn(0, 100)
}

object CxTaskStatus {

    /** 学习通课程并发刷课的固定槽位数；UI 始终展示 8 个槽。 */
    const val MAX_SLOTS = 8

    private val _state = MutableStateFlow(CxTaskState())
    val state: StateFlow<CxTaskState> = _state.asStateFlow()

    private var startedAt = 0L

    @Synchronized
    internal fun update(transform: (CxTaskState) -> CxTaskState) {
        _state.value = transform(_state.value).copy(updatedAt = System.currentTimeMillis())
        syncRegistry()
    }

    @Synchronized
    internal fun reset() {
        _state.value = CxTaskState()
        BrushTaskRegistry.unregister(REGISTRY_ID)
    }

    @Synchronized
    internal fun start(courseName: String, phase: String) {
        startedAt = System.currentTimeMillis()
        _state.value = CxTaskState(
            running = true,
            courseName = courseName,
            phase = phase,
            updatedAt = startedAt,
        )
        syncRegistry()
    }

    /**
     * 开一批多课程任务：最多 [MAX_SLOTS] 门，每门一个固定槽位。
     * 单门时等价旧的 [start]，但走同一套逐课状态。
     */
    @Synchronized
    internal fun startBatch(courses: List<com.sdmu.guanlitong.data.cx.CxCourse>) {
        startedAt = System.currentTimeMillis()
        val picked = courses.take(MAX_SLOTS)
        val now = startedAt
        val items = picked.mapIndexed { index, course ->
            CxCourseRunState(
                courseId = course.courseId,
                clazzId = course.clazzId,
                name = course.name,
                slot = index,
                phase = "准备中",
                running = true,
                updatedAt = now,
            )
        }
        _state.value = CxTaskState(
            running = true,
            courseName = picked.firstOrNull()?.name.orEmpty(),
            phase = "准备中",
            updatedAt = now,
            courses = items,
        )
        syncRegistry()
    }

    /** 更新某一门课的运行状态，并把焦点课程同步到旧的聚合字段上。 */
    @Synchronized
    internal fun updateCourse(courseId: String, transform: (CxCourseRunState) -> CxCourseRunState) {
        val current = _state.value
        if (current.courses.none { it.courseId == courseId }) return
        val now = System.currentTimeMillis()
        val updated = current.courses.map { item ->
            if (item.courseId == courseId) transform(item).copy(updatedAt = now) else item
        }
        _state.value = current.copy(courses = updated).mirrorFocusFromCourses(now)
        syncRegistry()
    }

    /** 单门课结束（正常 / 取消 / 出错），其余课继续。 */
    @Synchronized
    internal fun finishCourse(
        courseId: String,
        message: String,
        error: String? = null,
        incomplete: String? = null,
    ) {
        val current = _state.value
        val index = current.courses.indexOfFirst { it.courseId == courseId }
        if (index < 0) return
        val now = System.currentTimeMillis()
        val updated = current.courses.toMutableList()
        updated[index] = updated[index].copy(
            running = false,
            finished = true,
            message = message,
            error = error,
            incomplete = incomplete,
            updatedAt = now,
        )
        _state.value = current.copy(courses = updated.toList()).mirrorFocusFromCourses(now)
        syncRegistry()
    }

    /** 整批结束：所有槽位收尾、状态停跑、注册表移除。 */
    @Synchronized
    internal fun finishAll(message: String) {
        val now = System.currentTimeMillis()
        val current = _state.value
        val updated = current.courses.map { it.copy(running = false, finished = true, updatedAt = now) }
        _state.value = current.copy(
            running = false,
            courses = updated,
            message = message,
            updatedAt = now,
        )
        BrushTaskRegistry.unregister(REGISTRY_ID)
    }

    /** 旧单课程收尾；保持旧调用方语义。 */
    @Synchronized
    internal fun finish(
        message: String,
        fatalError: String? = null,
        incomplete: String? = null,
    ) {
        _state.value = _state.value.copy(
            running = false,
            phase = "",
            currentTask = "",
            message = message,
            fatalError = fatalError,
            incomplete = incomplete,
            updatedAt = System.currentTimeMillis(),
        )
        BrushTaskRegistry.unregister(REGISTRY_ID)
    }

    /** 焦点课程：正在跑的第一门 → 尚未完成的第一门 → 第一门。 */
    private fun CxTaskState.mirrorFocusFromCourses(now: Long): CxTaskState {
        if (courses.isEmpty()) return copy(updatedAt = now)
        val focus = courses.firstOrNull { it.running }
            ?: courses.firstOrNull { !it.finished }
            ?: courses.first()
        return copy(
            running = courses.any { it.running },
            courseName = if (courses.size == 1) courses[0].name else courseName.ifBlank {
                courses.first().name
            },
            phase = focus.phase,
            currentIndex = focus.currentIndex,
            total = focus.total,
            currentTask = focus.currentTask,
            position = focus.position,
            duration = focus.duration,
            message = focus.message.ifBlank { message },
            fatalError = focus.error,
            incomplete = focus.incomplete,
            updatedAt = now,
        )
    }

    /** 学习通章节刷课同步到共享任务表，浮球与知到任务一起展示；结束即移除。 */
    private fun syncRegistry() {
        val state = _state.value
        if (!state.running) {
            BrushTaskRegistry.unregister(REGISTRY_ID)
            return
        }
        val multi = state.courses.size > 1
        val runningCount = state.courses.count { it.running }
        val title = if (multi) {
            "学习通 · $runningCount/${MAX_SLOTS} 门在刷"
        } else {
            state.courseName
        }
        val subtitle = if (multi) {
            state.currentTask.ifEmpty { state.phase }
        } else {
            state.currentTask.ifEmpty { state.phase }
        }
        BrushTaskRegistry.register(
            BrushTaskSnapshot(
                id = REGISTRY_ID,
                source = BrushTaskSource.CX_STUDY,
                title = title,
                subtitle = subtitle,
                progress = if (state.courses.isNotEmpty()) {
                    state.overallPercent / 100f
                } else if (state.total > 0) {
                    state.overallPercent / 100f
                } else {
                    state.taskPercent / 100f
                },
                statusText = if (multi) {
                    "$runningCount/${state.courses.size} 门"
                } else if (state.total > 0) {
                    "${state.currentIndex}/${state.total}"
                } else {
                    state.currentTask
                },
                running = true,
                startedAt = startedAt,
                route = BrushTaskRoutes.CX_STUDY,
            ),
        )
    }

    private const val REGISTRY_ID = "cx.study"
}
