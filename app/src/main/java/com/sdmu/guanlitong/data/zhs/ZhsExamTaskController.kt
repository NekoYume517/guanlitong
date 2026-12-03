package com.sdmu.guanlitong.data.zhs

import android.content.Context
import android.util.Log
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.service.BrushTaskRegistry
import com.sdmu.guanlitong.service.BrushTaskRoutes
import com.sdmu.guanlitong.service.BrushTaskSnapshot
import com.sdmu.guanlitong.service.BrushTaskSource
import com.sdmu.guanlitong.ui.zhs.ZhsExamRequests
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 知到单元测试刷分的进程内状态。界面、浮球、系统悬浮窗和前台通知都只订阅它。
 *
 * 同一时刻只跑一个刷分任务；结束时状态保留（终态），供进度页回看，
 * 再次 [start] 前由调用方或 [start] 自身覆盖。不做进程被杀恢复。
 */
data class ZhsExamTaskState(
    val title: String,
    val chapter: String,
    /** 当前卷子的学生答卷 id；列表页据此判断「是不是这张卷在跑」。 */
    val itemId: String = "",
    val round: Int,
    val maxRounds: Int,
    val score: Int?,
    /** 卷面总分；进度页显示「19 / 21 分」。 */
    val totalScore: Int?,
    /** 本轮已处理题数与总题数；驱动「本轮 x/n 题」小进度条。 */
    val answered: Int = 0,
    val questionTotal: Int = 0,
    /** 当前问模型的题、提示词与模型输出；随机作答时保持空串。 */
    val aiQuestion: String = "",
    val aiPrompt: String = "",
    val aiOutput: String = "",
    /** 当前题的选项文本（按原顺序），供进度页 AI 卡片展示。 */
    val aiOptions: List<String> = emptyList(),
    /** 模型这一次的最终选择（选项文本）；空表示还没出结果或已转随机。 */
    val aiChoice: List<String> = emptyList(),
    /** 这次 AI 请求的失败原因（已截断）；空表示没有失败。 */
    val aiError: String? = null,
    /** [aiError] 所属题目的题干纯文本；和错误一起保留、一起清空。 */
    val aiErrorQuestion: String? = null,
    val message: String,
    /** 只保留最近 [ZhsExamTaskProgress.MAX_LOGS] 条；不含账号、Cookie 或完整 URL。 */
    val logs: List<String>,
    val running: Boolean,
    val finished: Boolean,
    val success: Boolean,
    val startedAt: Long,
)

/** 刷分进度里可单测的纯逻辑：轮次粗估进度、日志裁剪、状态文案。 */
internal object ZhsExamTaskProgress {

    /** 进度页最多保留的日志条数。 */
    const val MAX_LOGS = 50

    /**
     * 整卷进度：有总分时按得分/满分，最直观且不会反跳；
     * 否则退回按轮次粗估（第 r 轮视为该轮跑到一半），无上限时返回 0。
     */
    fun fraction(round: Int, maxRounds: Int, score: Int?, totalScore: Int?): Float {
        if (score != null && totalScore != null && totalScore > 0) {
            return (score.toFloat() / totalScore).coerceIn(0f, 1f)
        }
        if (maxRounds <= 0) return 0f
        val r = round.coerceIn(0, maxRounds)
        if (r == 0) return 0f
        return ((r - 1 + 0.5f) / maxRounds).coerceIn(0f, 1f)
    }

    /** 追加一行日志，空行忽略，只留最近 [MAX_LOGS] 条。 */
    fun appendLog(logs: List<String>, line: String): List<String> {
        val cleaned = line.trim()
        if (cleaned.isEmpty()) return logs
        return (logs + cleaned).takeLast(MAX_LOGS)
    }

    /** 浮球/通知用的短状态：第几轮、多少分。无上限时只显示「第 N 轮」。 */
    fun statusText(round: Int, maxRounds: Int, score: Int?, totalScore: Int?): String {
        if (round <= 0) return "准备中"
        val r = if (maxRounds > 0) round.coerceIn(0, maxRounds) else round
        if (r <= 0) return "准备中"
        val roundPart = if (maxRounds > 0) "第 $r/$maxRounds 轮" else "第 $r 轮"
        val scorePart = when {
            score == null -> ""
            totalScore != null && totalScore > 0 -> " · $score/$totalScore 分"
            else -> " · $score 分"
        }
        return roundPart + scorePart
    }
}

/**
 * 刷分任务控制器，结构照 [ZhsTaskController]：
 * [start] 先同步置 running 并注册任务表，再在 IO 协程里跑 [ZhsRepository.brushExam]；
 * 页面离开、锁屏由前台服务保活，控制器本身不依赖任何 Activity。
 */
object ZhsExamTaskController {

    private const val TAG = "ZhsExamTaskController"

    /** 任务 id 固定：同一时刻只允许一个刷分任务。 */
    private const val TASK_ID = "zhs.exam"

    /** 任务表更新节流：进度回调频繁时不反复刷新浮球。 */
    private const val REGISTRY_MIN_INTERVAL_MS = 200L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<ZhsExamTaskState?>(null)
    private var job: Job? = null
    private var lastRegistryAt = 0L

    val state: StateFlow<ZhsExamTaskState?> = _state.asStateFlow()

    /**
     * 开始刷分。已有任务在跑时直接忽略。
     *
     * 先同步写 running 与任务表，再起协程：前台服务订阅到的首帧就是「运行中」，
     * 不会被误判为已结束而摘掉通知。
     */
    fun start(context: Context, course: ZhsCourse, item: ZhsExamItem, aiEnabled: Boolean) {
        if (_state.value?.running == true || job?.isActive == true) return
        val app = context.applicationContext
        val initial = ZhsExamTaskState(
            title = item.title.ifBlank { "单元测试" },
            chapter = item.chapter,
            itemId = item.id,
            round = 0,
            maxRounds = ZhsExamBrush.UNLIMITED_ROUNDS,
            score = item.score,
            totalScore = item.totalScore,
            message = "准备开始",
            logs = emptyList(),
            running = true,
            finished = false,
            success = false,
            startedAt = System.currentTimeMillis(),
        )
        _state.value = initial
        lastRegistryAt = 0L
        BrushTaskRegistry.register(snapshot(initial))

        job = scope.launch {
            try {
                val repo = ZhsRepository(app)
                val answerer = if (aiEnabled && LlmAssistant.hasConfiguredModel(app)) {
                    ZhsExamAi.answerer(app)
                } else {
                    null
                }
                // 与列表页原先的记忆 key 保持一致，已记住的答案继续生效。
                val memoryScope = ZhsExamMemoryCodec.scopeKey(
                    repo.account.orEmpty(),
                    course.courseId,
                    item.id,
                )
                val result = repo.brushExam(
                    course = course,
                    item = item,
                    store = ZhsExamStore(app),
                    scope = memoryScope,
                    answerer = answerer,
                    onProgress = ::publish,
                )
                finish(result.score, result.message, result.success, result.rounds)
            } catch (e: CancellationException) {
                // stop()/clear() 已写过终态，这里只保证任务表不残留。
                BrushTaskRegistry.unregister(TASK_ID)
                throw e
            } catch (e: Throwable) {
                // 只记异常种类，不把会话/账号相关文本带进日志。
                Log.w(TAG, "exam brush failed kind=${(e as? ZhsException)?.kind}")
                val prev = _state.value
                val expired = (e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED
                // 会话过期时拉起统一重登；刷分任务按失败停止，不自动续跑。
                if (expired) ZhsAuthCenter.requestRelogin()
                finish(
                    score = prev?.score,
                    message = if (expired) {
                        "登录已过期，请完成验证后重试"
                    } else {
                        e.zhsMessage().ifBlank { "刷分失败" }
                    },
                    success = false,
                    rounds = prev?.round ?: 0,
                )
            }
        }
    }

    /** 取消任务。已提交的卷不可撤回，不做任何补偿。 */
    fun stop() {
        val prev = _state.value ?: return
        if (!prev.running) return
        val active = job
        job = null
        active?.cancel()
        _state.value = prev.copy(
            message = "已停止",
            logs = ZhsExamTaskProgress.appendLog(prev.logs, "已停止"),
            running = false,
            finished = true,
            success = false,
        )
        BrushTaskRegistry.unregister(TASK_ID)
        ZhsExamRequests.bump()
    }

    /** 清空终态状态；运行中不允许清。 */
    fun clear() {
        if (_state.value?.running == true) return
        _state.value = null
    }

    private fun publish(progress: ZhsExamBrushProgress) {
        val prev = _state.value ?: return
        if (prev.finished) return
        val errorState = mergeAiError(
            choice = progress.aiChoice,
            error = progress.aiError,
            question = progress.aiQuestion,
            previous = AiErrorState(prev.aiError, prev.aiErrorQuestion),
        )
        val next = prev.copy(
            round = progress.round,
            maxRounds = progress.maxRounds,
            score = progress.score ?: prev.score,
            totalScore = progress.totalScore ?: prev.totalScore,
            answered = progress.answered,
            questionTotal = progress.questionTotal,
            aiQuestion = progress.aiQuestion ?: prev.aiQuestion,
            aiPrompt = progress.aiPrompt ?: prev.aiPrompt,
            aiOutput = progress.aiOutput ?: prev.aiOutput,
            aiOptions = if (progress.aiOptions.isNotEmpty()) {
                progress.aiOptions
            } else {
                prev.aiOptions
            },
            // 只有 AI 相关进度会带选项；普通刷题进度不清掉上一次的选择结果。
            aiChoice = if (progress.aiOptions.isNotEmpty()) {
                progress.aiChoice
            } else {
                prev.aiChoice
            },
            aiError = errorState.error,
            aiErrorQuestion = errorState.question,
            message = progress.message,
            logs = ZhsExamTaskProgress.appendLog(prev.logs, progress.message),
            running = true,
            finished = false,
        )
        _state.value = next
        updateRegistryThrottled(next)
    }

    private fun finish(score: Int?, message: String, success: Boolean, rounds: Int) {
        val prev = _state.value ?: return
        if (prev.finished) {
            BrushTaskRegistry.unregister(TASK_ID)
            return
        }
        _state.value = prev.copy(
            round = if (rounds > 0) rounds else prev.round,
            score = score ?: prev.score,
            message = message,
            logs = ZhsExamTaskProgress.appendLog(prev.logs, message),
            running = false,
            finished = true,
            success = success,
        )
        BrushTaskRegistry.unregister(TASK_ID)
        ZhsExamRequests.bump()
    }

    private fun updateRegistryThrottled(st: ZhsExamTaskState) {
        val now = System.currentTimeMillis()
        if (now - lastRegistryAt < REGISTRY_MIN_INTERVAL_MS) return
        lastRegistryAt = now
        BrushTaskRegistry.update(snapshot(st))
    }

    private fun snapshot(st: ZhsExamTaskState): BrushTaskSnapshot = BrushTaskSnapshot(
        id = TASK_ID,
        source = BrushTaskSource.ZHS_EXAM,
        title = st.title,
        subtitle = st.chapter.ifBlank { "单元测试" },
        progress = ZhsExamTaskProgress.fraction(st.round, st.maxRounds, st.score, st.totalScore),
        statusText = ZhsExamTaskProgress.statusText(st.round, st.maxRounds, st.score, st.totalScore),
        progressLabel = if (st.score != null && st.totalScore != null && st.totalScore > 0) {
            "${st.score} / ${st.totalScore} 分"
        } else {
            ""
        },
        running = st.running,
        startedAt = st.startedAt,
        route = BrushTaskRoutes.ZHS_EXAM,
    )
}

/** 一条 AI 失败原因以及与它绑定的题目；两者必须一起保留、一起清空。 */
internal data class AiErrorState(val error: String?, val question: String?)

/**
 * 合并一帧进度带来的 AI 失败原因（纯逻辑，可单测）：
 * - 本题拿到选择 → 错误与所属题目一起清空；
 * - 本题产生新原因 → 用新原因覆盖，并绑定到本帧的 [question]；
 * - 本帧换了题（[question] 非空且和上一条原因所属题不同）→ 清空，避免错误串题；
 * - 其它（同题普通进度、无题的进度帧）→ 保留上一条原因。
 */
internal fun mergeAiError(
    choice: List<String>,
    error: String?,
    question: String?,
    previous: AiErrorState,
): AiErrorState = when {
    choice.isNotEmpty() -> AiErrorState(null, null)
    error != null -> AiErrorState(error, question)
    question != null && question != previous.question -> AiErrorState(null, null)
    else -> previous
}