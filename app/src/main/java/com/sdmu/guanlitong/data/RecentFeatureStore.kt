package com.sdmu.guanlitong.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 功能打开与完成历史的本地存储；功能名称、图标和路由仍由目录与山管功能表提供。
 *
 * 打开事件（[record]）与完成事件（[recordCompletion]）分开存储：SmartNow 依赖
 * 打开事件做同分排序和 24 小时使用概率；完成事件只参与最近使用的合并计数。
 *
 * 服务、页面和桌面组件必须通过 [get] 取同一个实例，否则后台写完完成事件后，
 * 已打开界面的 StateFlow 不会刷新。
 */
class RecentFeatureStore private constructor(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()
    private var events = RecentFeatureCodec.decode(prefs.getString(KEY_EVENTS, null))
    private var completions = RecentCompletionCodec.decode(prefs.getString(KEY_COMPLETIONS, null))
    private val state = MutableStateFlow(
        RecentFeatureCompletions.top(events, completions, clock()),
    )
    private val openEventsVersionState = MutableStateFlow(0)

    val counts: StateFlow<List<RecentFeatureCount>> = state.asStateFlow()
    /** 任何打开历史变化都会递增，即使该功能不在 Top 8、counts 内容未变化。 */
    val openEventsVersion: StateFlow<Int> = openEventsVersionState.asStateFlow()

    /**
     * 只读的原始打开事件快照（近 7 天，已按时间裁剪）。
     *
     * 「现在可以做」需要按 30 分钟时段分桶，counts 的汇总不够用；这里只复制，不改变
     * 现有的 7 天窗口与计数规则，也不触发任何写入。完成事件不进入这个快照。
     */
    fun eventsSnapshot(): List<RecentFeatureEvent> = synchronized(lock) {
        RecentFeatureHistory.prune(events, clock())
    }

    /** 由统一功能入口调用；一次调用最多产生一条记录。 */
    fun record(featureId: String) {
        synchronized(lock) {
            val now = clock()
            val next = RecentFeatureHistory.record(events, featureId, now)
            if (next == events) return
            events = next
            prefs.edit().putString(KEY_EVENTS, RecentFeatureCodec.encode(next)).apply()
            openEventsVersionState.value += 1
            state.value = RecentFeatureCompletions.top(next, completions, now)
        }
    }

    /**
     * 记录一次真正完成的操作；只在服务端明确成功的分支调用。
     * 相同功能 + 相同摘要在 2 秒内只记一次，只压重复回调；连续的真实操作各记一次。
     */
    fun recordCompletion(
        summary: RecentCompletionSummary,
        metric: Int? = null,
        source: RecentCompletionSource = RecentCompletionSource.USER,
    ) {
        synchronized(lock) {
            val now = clock()
            val next = RecentFeatureCompletions.record(
                completions,
                RecentCompletionEvent(summary = summary, completedAt = now, metric = metric, source = source),
            )
            if (next == completions) return
            completions = next
            prefs.edit().putString(KEY_COMPLETIONS, RecentCompletionCodec.encode(next)).apply()
            state.value = RecentFeatureCompletions.top(events, next, now)
        }
    }

    /** 删除指定功能的全部打开与完成事件；不会收藏/取消收藏，也不会新增使用记录。 */
    fun remove(featureId: String) {
        synchronized(lock) {
            val nextEvents = RecentFeatureHistory.remove(events, featureId)
            val nextCompletions = RecentFeatureCompletions.remove(completions, featureId)
            if (nextEvents == events && nextCompletions == completions) return
            val openEventsChanged = nextEvents != events
            events = nextEvents
            completions = nextCompletions
            prefs.edit()
                .putString(KEY_EVENTS, RecentFeatureCodec.encode(nextEvents))
                .putString(KEY_COMPLETIONS, RecentCompletionCodec.encode(nextCompletions))
                .apply()
            if (openEventsChanged) openEventsVersionState.value += 1
            state.value = RecentFeatureCompletions.top(nextEvents, nextCompletions, clock())
        }
    }

    /** 进入最近使用页及其停留期间刷新，过期记录不会一直留在排名里。 */
    fun refresh() {
        synchronized(lock) {
            val now = clock()
            val nextEvents = RecentFeatureHistory.prune(events, now)
            val nextCompletions = RecentFeatureCompletions.prune(completions, now)
            val openEventsChanged = nextEvents != events
            if (nextEvents != events || nextCompletions != completions) {
                events = nextEvents
                completions = nextCompletions
                prefs.edit()
                    .putString(KEY_EVENTS, RecentFeatureCodec.encode(nextEvents))
                    .putString(KEY_COMPLETIONS, RecentCompletionCodec.encode(nextCompletions))
                    .apply()
            }
            if (openEventsChanged) openEventsVersionState.value += 1
            state.value = RecentFeatureCompletions.top(nextEvents, nextCompletions, now)
        }
    }

    companion object {
        @Volatile
        private var shared: RecentFeatureStore? = null

        /** 进程级单例：界面与服务共用同一份 StateFlow。 */
        fun get(context: Context): RecentFeatureStore = shared ?: synchronized(this) {
            shared ?: RecentFeatureStore(context.applicationContext).also { shared = it }
        }

        private const val PREFS = "guanlitong_recent_features"
        private const val KEY_EVENTS = "open_events"
        private const val KEY_COMPLETIONS = "completion_events"
    }
}
