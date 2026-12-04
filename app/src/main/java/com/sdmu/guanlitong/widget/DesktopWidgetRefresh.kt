package com.sdmu.guanlitong.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sdmu.guanlitong.data.AutoLogin
import com.sdmu.guanlitong.data.AutoLoginTrigger
import com.sdmu.guanlitong.data.jwxt.CachedGrades
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 桌面小组件的数据刷新与慢速预热。
 *
 * - 课表、成绩、第二课堂通过统一 RefreshCoordinator；App 冷启动不再依赖组件存在。
 * - 学习通不在桌面刷新范围内，因此不触碰签到轮询与「限制访问」风控通道。
 *
 * 纪律：
 * - 自动请求统一 30 分钟 TTL，手动刷新强制；同资源在途任务共享；
 * - 同一时刻只有一次刷新在跑，多个小组件实例共享同一次结果；
 * - 冷启动 / 刚登录且本地无缓存时允许立即拉一次，失败后按数据源进入冷却；
 * - 任意数据源失败都保留旧缓存；只有课表失败会标注在卡片上，成绩/二课只记录失败与日志；
 * - 账号未登录直接跳过，不做请求，也不清空缓存。
 */
object DesktopWidgetRefreshPolicy {
    /** 仅保留给旧策略测试；实际网络请求由 RefreshCoordinator 统一 30 分钟去重。 */
    const val DATA_TTL_MS = 60 * 60_000L

    /** 兼容旧名字：课表与其它数据共用同一 TTL。 */
    const val TIMETABLE_TTL_MS = DATA_TTL_MS

    /** 本地没有缓存时，一次失败后至少等这么久再试。 */
    const val NO_CACHE_RETRY_GAP_MS = 10 * 60_000L

    /** 有旧缓存时，一次失败后至少等这么久再试。 */
    const val STALE_RETRY_GAP_MS = 15 * 60_000L

    /** WorkManager 周期兜底，与缓存有效期保持一致。 */
    const val PERIODIC_REFRESH_MINUTES = 60L

    fun shouldRefresh(cachedAt: Long?, lastFailureAt: Long, now: Long): Boolean {
        if (cachedAt != null && now - cachedAt < DATA_TTL_MS) return false
        val gap = if (cachedAt == null) NO_CACHE_RETRY_GAP_MS else STALE_RETRY_GAP_MS
        return lastFailureAt <= 0 || now - lastFailureAt >= gap
    }
}

/** 桌面刷新涉及的三个数据源，各自记录失败冷却。 */
enum class DesktopRefreshSource(val key: String) {
    Timetable("timetable"),
    Grades("grades"),
    Pu("pu"),
}

sealed interface DesktopRefreshOutcome {
    /** 缓存还新鲜、失败冷却中，或桌面没有小组件。 */
    data object Skipped : DesktopRefreshOutcome

    /** 地址缺失或没有可用会话，不视为网络失败。 */
    data object NotLoggedIn : DesktopRefreshOutcome

    data class Updated(val savedAt: Long) : DesktopRefreshOutcome

    data class Failed(val message: String) : DesktopRefreshOutcome
}

/** 成绩 / 第二课堂预热的结论；与课表的 [DesktopRefreshOutcome] 分开，互不牵连。 */
sealed interface PrewarmOutcome {
    data object Skipped : PrewarmOutcome

    data object NotLoggedIn : PrewarmOutcome

    data class Updated(val savedAt: Long) : PrewarmOutcome

    data class Failed(val message: String) : PrewarmOutcome
}

data class DesktopRefreshReport(
    val timetable: DesktopRefreshOutcome = DesktopRefreshOutcome.Skipped,
    val grades: PrewarmOutcome = PrewarmOutcome.Skipped,
    val pu: PrewarmOutcome = PrewarmOutcome.Skipped,
)

/** Glance 必须覆盖本次实际更新的任一数据源；Fresh/Skipped 不代表缓存变化。 */
internal fun DesktopRefreshReport.shouldRenderWidgets(): Boolean =
    timetable is DesktopRefreshOutcome.Updated ||
        grades is PrewarmOutcome.Updated ||
        pu is PrewarmOutcome.Updated

sealed interface PrewarmDecision {
    data object Fetch : PrewarmDecision
    data object Fresh : PrewarmDecision
    data object Cooldown : PrewarmDecision
    data object NotLoggedIn : PrewarmDecision
}

/** 预热是否该发请求的纯逻辑；登录缺失优先于 TTL / 冷却判断。 */
object DesktopPrewarmPolicy {

    fun decide(
        now: Long,
        force: Boolean,
        loggedIn: Boolean,
        cachedAt: Long?,
        lastFailureAt: Long,
    ): PrewarmDecision = when {
        !loggedIn -> PrewarmDecision.NotLoggedIn
        force -> PrewarmDecision.Fetch
        cachedAt != null && now - cachedAt < DesktopWidgetRefreshPolicy.DATA_TTL_MS -> PrewarmDecision.Fresh
        lastFailureAt > 0 &&
            now - lastFailureAt <
            (if (cachedAt == null) DesktopWidgetRefreshPolicy.NO_CACHE_RETRY_GAP_MS
            else DesktopWidgetRefreshPolicy.STALE_RETRY_GAP_MS) -> PrewarmDecision.Cooldown
        else -> PrewarmDecision.Fetch
    }

    /** 成绩预热看当前教务数据来源对应的账号。 */
    fun jwxtLoggedIn(source: JwxtSource, accounts: Map<String, com.sdmu.guanlitong.data.Account>): Boolean =
        when (source) {
            JwxtSource.Official -> accounts["jwxt"]?.loggedIn == true
            JwxtSource.Grab -> accounts["grab"]?.loggedIn == true
        }

    fun puLoggedIn(accounts: Map<String, com.sdmu.guanlitong.data.Account>): Boolean =
        accounts["pu"]?.loggedIn == true
}

/**
 * 通用的单次预热执行器：登录缺失 / 缓存新鲜 / 冷却中直接跳过；
 * 拉取成功才落盘，失败只记录并保留旧缓存。
 *
 * 抽成独立函数是为了让 TTL、跳过、失败保留旧值都能直接单测。
 */
internal suspend fun <T> runPrewarm(
    now: Long,
    force: Boolean,
    loggedIn: Boolean,
    cachedAt: Long?,
    lastFailureAt: Long,
    fetch: suspend () -> T,
    onSuccess: (T) -> Long,
    onFailure: (Throwable, Long) -> PrewarmOutcome,
): PrewarmOutcome = when (
    DesktopPrewarmPolicy.decide(now, force, loggedIn, cachedAt, lastFailureAt)
) {
    PrewarmDecision.NotLoggedIn -> PrewarmOutcome.NotLoggedIn
    PrewarmDecision.Fresh, PrewarmDecision.Cooldown -> PrewarmOutcome.Skipped
    PrewarmDecision.Fetch -> try {
        PrewarmOutcome.Updated(onSuccess(fetch()))
    } catch (t: Throwable) {
        onFailure(t, now)
    }
}

/** 按教务数据根地址分 key 记录每个数据源的失败时间；换来源后互不影响。 */
class DesktopWidgetRefreshStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastFailureAt(
        origin: String,
        source: DesktopRefreshSource = DesktopRefreshSource.Timetable,
    ): Long = if (origin.isBlank()) 0L else prefs.getLong(keyFor(origin, source), 0L)

    fun markFailure(
        origin: String,
        now: Long,
        source: DesktopRefreshSource = DesktopRefreshSource.Timetable,
    ) {
        if (origin.isBlank()) return
        prefs.edit().putLong(keyFor(origin, source), now).apply()
    }

    fun markSuccess(
        origin: String,
        source: DesktopRefreshSource = DesktopRefreshSource.Timetable,
    ) {
        if (origin.isBlank()) return
        prefs.edit().remove(keyFor(origin, source)).apply()
    }

    private fun keyFor(origin: String, source: DesktopRefreshSource): String {
        val prefix = when (source) {
            // 保持升级前的 key，旧版本留下的课表失败记录继续生效。
            DesktopRefreshSource.Timetable -> "failed_at_"
            else -> "${source.key}_failed_at_"
        }
        return prefix + Integer.toHexString(origin.hashCode())
    }

    private companion object {
        const val PREFS = "desktop_widget_refresh"
    }
}

/** 同一时刻只跑一份任务；并发调用方拿到同一个 [Deferred]。 */
internal class SingleFlight<T> {

    private val lock = Any()
    private var inFlight: Deferred<T>? = null

    fun run(scope: CoroutineScope, block: suspend () -> T): Deferred<T> = synchronized(lock) {
        val running = inFlight
        if (running != null && running.isActive) {
            running
        } else {
            val deferred = scope.async { block() }
            inFlight = deferred
            deferred.invokeOnCompletion {
                synchronized(lock) { if (inFlight === deferred) inFlight = null }
            }
            deferred
        }
    }
}

object DesktopWidgetRefresher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 同资源单飞在协调器；force 只传给真实资源任务，不被桌面自己的 gate 吃掉。 */
    fun request(context: Context, force: Boolean = false): Deferred<DesktopRefreshReport> {
        val appContext = context.applicationContext
        if (!DesktopWidgetRefreshSchedule.hasAnyWidget(appContext)) {
            return CompletableDeferred(DesktopRefreshReport())
        }
        return scope.async {
            val report = runOnce(appContext, force)
            if (report.shouldRenderWidgets()) {
                renderDesktopWidgets(appContext)
            }
            report
        }
    }

    suspend fun refreshNow(context: Context, force: Boolean = false): DesktopRefreshReport =
        request(context, force).await()

    /** 强制刷新成绩的独立入口；与其它刷新共享同一次在途任务。 */
    suspend fun refreshGradesNow(context: Context, force: Boolean = true): PrewarmOutcome =
        refreshNow(context, force).grades

    /** 强制刷新第二课堂的独立入口；与其它刷新共享同一次在途任务。 */
    suspend fun refreshPuNow(context: Context, force: Boolean = true): PrewarmOutcome =
        refreshNow(context, force).pu

    /** 当前身份下的课表缓存；只读协调器，不触发网络。 */
    fun currentCachedTimetable(context: Context) =
        com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(context)
            .cached<com.sdmu.guanlitong.data.jwxt.Timetable>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.TIMETABLE)
            ?.let { com.sdmu.guanlitong.data.jwxt.CachedTimetable(it.value, it.savedAt) }

    /** 当前身份下的成绩缓存；只读协调器，不触发网络。 */
    fun currentCachedGrades(context: Context): CachedGrades? =
        com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(context)
            .cached<List<com.sdmu.guanlitong.data.jwxt.GradeItem>>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.GRADES)
            ?.let { CachedGrades(it.value, it.savedAt) }

    /** 第二课堂缓存；只读协调器，不触发网络。 */
    fun currentCachedPu(context: Context) =
        com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(context)
            .cached<com.sdmu.guanlitong.data.refresh.PuOverview>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.PU)
            ?.let { com.sdmu.guanlitong.data.pu.CachedPu(it.value.activities, it.value.totalCredit, it.savedAt) }

    private suspend fun runOnce(context: Context, force: Boolean): DesktopRefreshReport {
        // 组件刷新也是自动登录的触发点：先把各服务登录态恢复，再取数。
        AutoLogin.ensureAll(context, AutoLoginTrigger.WidgetRefresh)
        val coordinator = com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(context)
        fun timetableResult(result: com.sdmu.guanlitong.data.refresh.RefreshResult<com.sdmu.guanlitong.data.jwxt.Timetable>) = when (result) {
            is com.sdmu.guanlitong.data.refresh.RefreshResult.Updated -> DesktopRefreshOutcome.Updated(result.cached.savedAt)
            is com.sdmu.guanlitong.data.refresh.RefreshResult.Fresh -> DesktopRefreshOutcome.Skipped
            is com.sdmu.guanlitong.data.refresh.RefreshResult.Failed -> DesktopRefreshOutcome.Failed("刷新失败")
            com.sdmu.guanlitong.data.refresh.RefreshResult.NotLoggedIn -> DesktopRefreshOutcome.NotLoggedIn
        }
        val timetable = timetableResult(coordinator.refresh(com.sdmu.guanlitong.data.refresh.CacheRefreshService.TIMETABLE, force))
        val grades = prewarmResult(coordinator.refresh<List<com.sdmu.guanlitong.data.jwxt.GradeItem>>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.GRADES, force))
        val pu = prewarmResult(coordinator.refresh<com.sdmu.guanlitong.data.refresh.PuOverview>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.PU, force))
        return DesktopRefreshReport(timetable, grades, pu)
    }

    private fun prewarmResult(result: com.sdmu.guanlitong.data.refresh.RefreshResult<*>): PrewarmOutcome = when (result) {
        is com.sdmu.guanlitong.data.refresh.RefreshResult.Updated -> PrewarmOutcome.Updated(result.cached.savedAt)
        is com.sdmu.guanlitong.data.refresh.RefreshResult.Fresh -> PrewarmOutcome.Skipped
        is com.sdmu.guanlitong.data.refresh.RefreshResult.Failed -> PrewarmOutcome.Failed("刷新失败")
        com.sdmu.guanlitong.data.refresh.RefreshResult.NotLoggedIn -> PrewarmOutcome.NotLoggedIn
    }

}

/** 「上次更新 14:05」；不是今天时带上月日。 */
fun formatDesktopUpdatedLabel(savedAt: Long, now: Long = System.currentTimeMillis()): String {
    if (savedAt <= 0) return ""
    val saved = Instant.ofEpochMilli(savedAt).atZone(CampusZone)
    val today = Instant.ofEpochMilli(now).atZone(CampusZone).toLocalDate()
    val pattern = if (saved.toLocalDate() == today) "HH:mm" else "M月d日 HH:mm"
    val time = DateTimeFormatter.ofPattern(pattern, Locale.CHINA).format(saved)
    return "上次更新 $time"
}

/** 约 1 小时一次的兜底刷新；唯一任务，重复调用幂等。 */
class DesktopWidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!DesktopWidgetRefreshSchedule.hasAnyWidget(applicationContext)) {
            return Result.success()
        }
        runCatching { DesktopWidgetRefresher.refreshNow(applicationContext) }
        return Result.success()
    }
}

object DesktopWidgetRefreshSchedule {

    private const val WORK_NAME = "desktop_widget_refresh"

    fun ensurePeriodic(context: Context) {
        if (!hasAnyWidget(context)) return
        val request = PeriodicWorkRequestBuilder<DesktopWidgetRefreshWorker>(
            DesktopWidgetRefreshPolicy.PERIODIC_REFRESH_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelIfNoWidgets(context: Context) {
        if (hasAnyWidget(context)) return
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    }

    fun hasAnyWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return desktopReceivers.any { receiver ->
            manager.getAppWidgetIds(ComponentName(context, receiver)).isNotEmpty()
        }
    }

    private val desktopReceivers = listOf(
        SmallDesktopWidgetReceiver::class.java,
        MediumDesktopWidgetReceiver::class.java,
        LargeDesktopWidgetReceiver::class.java,
    )
}