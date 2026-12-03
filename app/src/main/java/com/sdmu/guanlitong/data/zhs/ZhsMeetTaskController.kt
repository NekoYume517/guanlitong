package com.sdmu.guanlitong.data.zhs

import android.content.Context
import com.sdmu.guanlitong.service.BrushTaskRegistry
import com.sdmu.guanlitong.service.BrushTaskRoutes
import com.sdmu.guanlitong.service.BrushTaskSnapshot
import com.sdmu.guanlitong.service.BrushTaskSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 见面课刷时长的进程内状态；界面、浮球、通知都订阅它。 */
data class ZhsMeetTaskState(
    val title: String,
    val doneMinutes: Int,
    val totalMinutes: Int,
    val speedLabel: String,
    val message: String,
    val running: Boolean,
    val finished: Boolean,
    val success: Boolean,
    val startedAt: Long,
    /** 本轮连续失败的分钟数；有失败时即使跑满也不算成功。 */
    val failed: Int = 0,
) {
    val fraction: Float
        get() = if (totalMinutes <= 0) 0f else (doneMinutes.toFloat() / totalMinutes).coerceIn(0f, 1f)
}

/**
 * 见面课刷时长的控制器，结构照 [ZhsExamTaskController]：
 * 任务跑在进程内，前台服务负责保活与通知，页面离开/锁屏都继续。
 */
object ZhsMeetTaskController {

    private const val TASK_ID = "zhs.meet"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<ZhsMeetTaskState?>(null)
    private var job: Job? = null
    private var lastRegistryAt = 0L
    private lateinit var storeContext: Context

    /** 启动时的账号：进度缓存必须与账号绑定，中途重登也不会写到别人名下。 */
    private var account: String? = null

    /** 正在刷的场次；[stop] 需要它的 liveId 保存断点。 */
    private var currentItem: ZhsMeetItem? = null

    /** 上一次落盘的分钟数，避免每 5 分钟重复写同一个值。 */
    private var lastSavedMinutes = 0

    val state: StateFlow<ZhsMeetTaskState?> = _state.asStateFlow()

    fun start(
        context: Context,
        course: ZhsCourse,
        item: ZhsMeetItem,
        speed: ZhsMeetSpeed,
    ) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        storeContext = app
        account = ZhsSessionStore(app).session?.account
        currentItem = item
        lastSavedMinutes = item.reportedMinutes
        val initial = ZhsMeetTaskState(
            title = item.title,
            doneMinutes = item.reportedMinutes,
            totalMinutes = item.totalMinutes,
            speedLabel = speed.label,
            message = "准备开始",
            running = true,
            finished = false,
            success = false,
            startedAt = System.currentTimeMillis(),
        )
        _state.value = initial
        BrushTaskRegistry.register(snapshot(initial).copy(running = true))
        job = scope.launch {
            try {
                val session = ZhsSessionStore(app).session ?: throw ZhsLearnApi.expired()
                val client = ZhsMeetClient(session, course)
                val brush = ZhsMeetBrush(client, gapMs = speed.gapMs)
                val result = brush.run(item) { progress ->
                    publish(progress, speed, item)
                }
                publish(
                    ZhsMeetBrushProgress(
                        title = item.title,
                        totalMinutes = result.totalMinutes,
                        doneMinutes = result.doneMinutes,
                        message = result.message,
                        finished = true,
                        failed = result.failed,
                    ),
                    speed,
                    item,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val expired = (e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED
                if (expired) ZhsAuthCenter.requestRelogin()
                _state.value = (_state.value ?: initial).copy(
                    running = false,
                    finished = true,
                    success = false,
                    message = if (expired) {
                        "登录已过期，请完成验证后重试"
                    } else {
                        e.zhsMessage().ifBlank { "刷时长失败" }
                    },
                )
            } finally {
                job = null
                BrushTaskRegistry.unregister(TASK_ID)
            }
        }
    }

    fun stop() {
        val prev = _state.value
        // 先保存断点，再写终态：进程随后被杀也能从已报分钟续刷。
        if (prev != null) saveProgress(currentItem?.liveId, prev.doneMinutes)
        job?.cancel()
        job = null
        _state.value = prev?.copy(running = false, finished = true, message = "已手动停止")
        BrushTaskRegistry.unregister(TASK_ID)
    }

    private fun publish(progress: ZhsMeetBrushProgress, speed: ZhsMeetSpeed, item: ZhsMeetItem) {
        val st = ZhsMeetTaskState(
            title = progress.title,
            doneMinutes = progress.doneMinutes,
            totalMinutes = progress.totalMinutes,
            speedLabel = speed.label,
            message = progress.message,
            running = !progress.finished,
            finished = progress.finished,
            success = progress.finished &&
                progress.doneMinutes >= progress.totalMinutes &&
                progress.failed == 0,
            startedAt = _state.value?.startedAt ?: System.currentTimeMillis(),
            failed = progress.failed,
        )
        _state.value = st
        val now = System.currentTimeMillis()
        if (progress.finished) {
            BrushTaskRegistry.update(snapshot(st))
        } else if (now - lastRegistryAt >= 400) {
            lastRegistryAt = now
            BrushTaskRegistry.update(snapshot(st))
        }
        // 每 5 分钟落一次盘 + 结束时落盘：被杀进程最多丢 4 分钟进度。
        if (progress.doneMinutes > lastSavedMinutes &&
            (progress.finished || progress.doneMinutes % 5 == 0)
        ) {
            saveProgress(item.liveId, progress.doneMinutes)
        }
    }

    /** 把断点写到启动时的账号名下；没用账号时回退 anonymous。 */
    private fun saveProgress(liveId: Long?, minutes: Int) {
        if (liveId == null || !::storeContext.isInitialized) return
        ZhsMeetStore(storeContext, account).saveReported(liveId, minutes)
        lastSavedMinutes = minutes
    }

    private fun snapshot(st: ZhsMeetTaskState): BrushTaskSnapshot = BrushTaskSnapshot(
        id = TASK_ID,
        source = BrushTaskSource.ZHS_MEET,
        title = st.title,
        subtitle = "见面课回放",
        progress = st.fraction,
        statusText = "${st.doneMinutes}/${st.totalMinutes} 分钟",
        running = st.running,
        startedAt = st.startedAt,
        route = BrushTaskRoutes.ZHS_MEET,
    )

    /** 停止时给界面一点时间刷新，避免立刻覆盖终态。 */
    suspend fun awaitIdle() {
        while (job?.isActive == true) delay(200)
    }
}

/**
 * 见面课列表与已报分钟数的本地存储。
 *
 * key 带账号：换账号后不能读到上一个身份看到的场次和已报分钟，否则会跳着报、刷不满。
 * 账号为空时统一回退 `anonymous`，未登录状态的缓存也不会串到登录账号。
 */
class ZhsMeetStore(private val context: Context, private val account: String? = null) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhs_meet", Context.MODE_PRIVATE)

    fun items(course: Long): List<ZhsMeetItem> {
        val raw = prefs.getString(itemsKey(account, course), null) ?: return emptyList()
        return raw.split('\n').mapNotNull { line -> decode(line, course) }
    }

    fun put(course: Long, item: ZhsMeetItem) {
        val rest = items(course).filterNot { it.liveId == item.liveId }
        save(course, rest + item)
    }

    fun remove(course: Long, liveId: Long) {
        save(course, items(course).filterNot { it.liveId == liveId })
    }

    fun reported(liveId: Long): Int =
        prefs.getInt(doneKey(account, liveId), 0)

    fun saveReported(liveId: Long, minutes: Int) {
        prefs.edit().putInt(doneKey(account, liveId), minutes).apply()
    }

    private fun save(course: Long, list: List<ZhsMeetItem>) {
        prefs.edit()
            .putString(itemsKey(account, course), list.joinToString("\n") { encode(it) })
            .apply()
    }

    private fun encode(item: ZhsMeetItem): String =
        listOf(item.liveId, item.courseId, item.recruitId, item.durationSec, item.videoId, item.title)
            .joinToString("\u0001")

    private fun decode(line: String, course: Long): ZhsMeetItem? {
        val parts = line.split('\u0001')
        if (parts.size < 6) return null
        val liveId = parts[0].toLongOrNull() ?: return null
        return ZhsMeetItem(
            liveId = liveId,
            courseId = parts[1].toLongOrNull() ?: course,
            recruitId = parts[2].toLongOrNull() ?: 0,
            durationSec = parts[3].toIntOrNull() ?: 0,
            videoId = parts[4].toLongOrNull() ?: 0,
            title = parts[5],
            status = 1,
            reportedMinutes = reported(liveId),
        )
    }

    internal companion object {
        /** 账号隔离 key：空账号回退 anonymous。 */
        internal fun itemsKey(account: String?, course: Long): String =
            "items_${accountId(account)}_$course"

        internal fun doneKey(account: String?, liveId: Long): String =
            "done_${accountId(account)}_$liveId"

        private fun accountId(account: String?): String =
            account?.trim().takeUnless { it.isNullOrBlank() } ?: "anonymous"
    }
}
