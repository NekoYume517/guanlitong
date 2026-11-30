package com.sdmu.guanlitong.data.zhs

import android.content.Context
import android.util.Log
import com.sdmu.guanlitong.data.CompletionRules
import com.sdmu.guanlitong.data.RecentCompletionSource
import com.sdmu.guanlitong.data.RecentCompletionSummary
import com.sdmu.guanlitong.data.RecentFeatureStore
import com.sdmu.guanlitong.service.BrushTaskRegistry
import com.sdmu.guanlitong.service.BrushTaskRoutes
import com.sdmu.guanlitong.service.BrushTaskSnapshot
import com.sdmu.guanlitong.service.BrushTaskSource
import com.sdmu.guanlitong.service.ResumeDecision
import com.sdmu.guanlitong.service.SnapshotKind
import com.sdmu.guanlitong.service.TaskSnapshot
import com.sdmu.guanlitong.service.TaskSnapshotPolicy
import com.sdmu.guanlitong.service.TaskSnapshotStore
import com.sdmu.guanlitong.service.ZhsTaskService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * 知到刷课任务的进程内单例：持有状态机、倍速控制器与后台协程。
 *
 * 对应旧项目的「`tbs_states` 字典 + 后台线程」：
 * - 界面订阅 [state] 拿实时进度，不再轮询；
 * - [startBatch] / [startItem] 起任务并拉起 [ZhsTaskService]（常驻通知）；
 * - [stop] 只发停止信号，当前这节刷完才停（旧项目 `/api/brush-time-stop` 语义）；
 * - [chooseSpeed] 运行中立即改档，下一次上报即生效（旧项目 `/api/brush-speed`）。
 *
 * 同一时刻只跑一个刷课任务；任务结束后状态保留，供结果页回看。
 */
object ZhsTaskController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val machine = ZhsTaskStateMachine()
    private val speed = ZhsSpeedController()

    @Volatile
    private var stopRequested = false
    private var job: Job? = null
    private var repository: ZhsRepository? = null

    val state: StateFlow<ZhsTaskState> = machine.state

    /** 运行中的任务直接读它改倍速；界面上的档位选中状态也从这里取。 */
    val speedController: ZhsSpeedController get() = speed

    val speedChoice: ZhsSpeedChoice get() = speed.choice

    private var snapshots: TaskSnapshotStore? = null
    private var lastCourse: ZhsCourse? = null

    /** 注册到共享任务表：浮球据此显示知到任务；结束时移除，终态通知不受影响。 */
    init {
        scope.launch {
            machine.state.collect { st ->
                when {
                    st.mode == ZhsTaskMode.NONE -> Unit
                    st.running -> {
                        BrushTaskRegistry.register(snapshot(st))
                        persistSnapshot(st)
                    }
                    else -> {
                        BrushTaskRegistry.unregister(TASK_ID)
                        persistTerminal(st)
                    }
                }
            }
        }
    }

    /** 断点：只存课程 id、目标/已新增与当前项；不存账号、Cookie 或会话。 */
    private fun persistSnapshot(st: ZhsTaskState, force: Boolean = false) {
        val store = snapshots ?: return
        val course = lastCourse ?: return
        val snapshot = TaskSnapshot(
                kind = SnapshotKind.ZHS_STUDY.value,
                savedAt = System.currentTimeMillis(),
                courseId = course.courseId.toString(),
                courseName = st.courseName,
                itemName = st.currentName,
                itemType = st.mode.name,
                speed = st.speed.rate,
                targetSec = st.target,
                gainedSec = st.gained,
                currentIndex = st.lessonsDone,
                total = st.totalLessons,
                currentName = st.currentName,
                message = st.summary.orEmpty(),
            )
        if (force) store.write(snapshot) else store.saveThrottled(snapshot)
    }

    /** 终态清理；还没开始过（NONE 且无错误）不算终态，不能误删别的新断点。 */
    private fun persistTerminal(st: ZhsTaskState) {
        if (!st.hasResult) return
        snapshots?.clear(SnapshotKind.ZHS_STUDY.value)
    }

    private fun snapshot(st: ZhsTaskState): BrushTaskSnapshot = BrushTaskSnapshot(
        id = TASK_ID,
        source = BrushTaskSource.ZHS_STUDY,
        title = st.courseName,
        subtitle = if (st.mode == ZhsTaskMode.ITEM) "单节刷课" else "定时刷课",
        progress = if (st.target > 0) st.percent / 100f else st.currentProgress / 100f,
        statusText = if (st.target > 0) {
            "新增 ${formatSpan(st.gained)} / ${formatSpan(st.target)} · ${st.current}"
        } else {
            "本节 ${st.currentProgress}%"
        },
        running = st.running,
        startedAt = st.startedAt,
        route = BrushTaskRoutes.ZHS_STUDY,
    )

    fun startBatch(
        context: Context,
        course: ZhsCourse,
        chapters: List<ZhsChapter>,
        minutes: Int,
        choice: ZhsSpeedChoice = speed.choice,
    ) {
        if (state.value.running) return
        lastCourse = course
        // 先同步写状态、再起协程与服务：服务 observe 的首帧就能看到 running=true，
        // 不会把「还没开始」误判成「已结束」而摘掉通知、停掉服务。
        machine.beginBatch(course.courseId, course.name, minutes * 60, choice)
        start(context, choice) { repo ->
            val outcome = repo.brush(
                course = course,
                chapters = chapters,
                speed = speed,
                targetSec = minutes * 60,
                onProgress = machine::onProgress,
                onLog = machine::onLog,
                shouldStop = { stopRequested },
            )
            finishAndRecord(outcome, context)
        }
    }

    fun startItem(
        context: Context,
        course: ZhsCourse,
        item: ZhsFlatItem,
        choice: ZhsSpeedChoice = speed.choice,
    ) {
        if (state.value.running) return
        lastCourse = course
        machine.beginItem(course.courseId, course.name, item, choice)
        start(context, choice) { repo ->
            val outcome = repo.brushItem(
                course = course,
                item = item,
                speed = speed,
                onProgress = machine::onProgress,
                onLog = machine::onLog,
            )
            finishAndRecord(outcome, context)
        }
    }

    /**
     * 统一的终态出口：先写状态机，再按真实结果决定是否记一次完成。
     * 滑块验证、用户停止、目标与新增都为 0 的「假完成」都不记；metric 只放新增秒数。
     */
    private fun finishAndRecord(outcome: ZhsStudyOutcome, context: Context) {
        machine.finish(outcome)
        if (CompletionRules.zhsStudyCompleted(
                captcha = outcome.captcha,
                cancelled = outcome.cancelled,
                targetSec = outcome.targetSec,
                addedSec = outcome.addedSec,
            )
        ) {
            RecentFeatureStore.get(context).recordCompletion(
                RecentCompletionSummary.ZHS_STUDY_DONE,
                metric = outcome.addedSec,
                source = RecentCompletionSource.AUTO,
            )
        }
    }

    /** 发停止信号；正在跑的任务在当前这节结束后收尾。 */
    fun stop() {
        if (!state.value.running) return
        stopRequested = true
        machine.stop()
    }

    /** 运行中改倍速：下一次上报前生效。 */
    fun chooseSpeed(choice: ZhsSpeedChoice) {
        speed.choice = choice
        machine.chooseSpeed(choice)
    }

    /**
     * 进程重启后恢复未完成的批量刷课：先重查课程与章节（远端进度），
     * 再按「目标 - 已新增」续刷，避免重复计时。失败写终态并回调原因。
     */
    fun resume(context: Context, onDrop: (String) -> Unit) {
        if (state.value.running || job?.isActive == true) return
        val appContext = context.applicationContext
        val store = snapshots ?: TaskSnapshotStore(appContext).also { snapshots = it }
        val snapshot = store.read(SnapshotKind.ZHS_STUDY.value)
        if (snapshot == null) {
            onDrop(TaskSnapshotPolicy.reasonOf(ResumeDecision.NONE))
            return
        }
        if (snapshot.itemType == ZhsTaskMode.ITEM.name) {
            store.clear(SnapshotKind.ZHS_STUDY.value)
            onDrop("单节任务不自动恢复")
            return
        }
        val target = if (snapshot.targetSec > 0) snapshot.remainingTargetSec else 0
        if (snapshot.targetSec > 0 && target <= 0) {
            store.clear(SnapshotKind.ZHS_STUDY.value)
            onDrop("目标任务已经完成")
            return
        }
        job = scope.launch {
            try {
                val repo = repository ?: ZhsRepository(appContext).also { repository = it }
                val courses = repo.courses()
                val course = (courses.shared + courses.flipped)
                    .firstOrNull { it.courseId.toString() == snapshot.courseId }
                    ?: throw ZhsException("课程已不在列表里", ZhsErrorKind.PARSE)
                // 重查远端章节与观看进度：引擎按每节 studyTime 跳过已看完的条目。
                val detail = repo.courseDetail(course)
                if (detail.chapters.isEmpty()) {
                    throw ZhsException("没有可恢复的章节", ZhsErrorKind.PARSE)
                }
                val choice = if (snapshot.speed <= 1.0) {
                    ZhsSpeedChoice.DEFAULT
                } else {
                    ZhsSpeedChoice.custom(snapshot.speed)
                }
                withContext(Dispatchers.Main.immediate) {
                    lastCourse = course
                    stopRequested = false
                    speed.choice = choice
                    machine.beginBatch(course.courseId, course.name, target, choice)
                }
                val outcome = repo.brush(
                    course = course,
                    chapters = detail.chapters,
                    speed = speed,
                    targetSec = target,
                    onProgress = machine::onProgress,
                    onLog = machine::onLog,
                    shouldStop = { stopRequested },
                )
                finishAndRecord(outcome, appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "resume failed kind=${(e as? ZhsException)?.kind}")
                machine.fail(
                    e.zhsMessage(),
                    expired = (e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED,
                )
                onDrop(e.zhsMessage())
            }
        }
    }

    private fun start(
        context: Context,
        choice: ZhsSpeedChoice,
        block: suspend (ZhsRepository) -> Unit,
    ) {
        stopRequested = false
        speed.choice = choice
        val appContext = context.applicationContext
        snapshots = snapshots ?: TaskSnapshotStore(appContext)
        // 状态在调用方已同步写入，这里立刻落一份参数断点，避免刚启动就被杀后无法恢复。
        persistSnapshot(state.value, force = true)
        val generationAtStart = ZhsAuthCenter.generation.value
        job = scope.launch {
            try {
                val repo = repository ?: ZhsRepository(appContext).also { repository = it }
                block(repo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val expired = (e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED
                // 只记异常种类，不打消息原文，避免把会话/账号相关文本带进日志。
                Log.w(TAG, "task failed kind=${(e as? ZhsException)?.kind}")
                machine.fail(e.zhsMessage(), expired = expired)
                // 刷课不自动续跑：人机验证通过后只重登，由用户重新开始任务。
                // 失败晚于一次成功重登时不再重复弹窗。
                if (expired && ZhsAuthCenter.generation.value == generationAtStart) {
                    ZhsAuthCenter.requestRelogin()
                }
            }
        }
        // 后台启动前台服务可能被系统拒绝（12+ 的后台启动限制、厂商策略）。
        // 拒绝时任务仍在进程内跑，只是没有常驻通知，不能让它冒泡到界面层崩掉。
        try {
            ZhsTaskService.start(appContext)
        } catch (e: Throwable) {
            Log.w(TAG, "foreground service start rejected", e)
        }
    }

    private const val TAG = "ZhsTaskController"
    private const val TASK_ID = "zhs.study"
}