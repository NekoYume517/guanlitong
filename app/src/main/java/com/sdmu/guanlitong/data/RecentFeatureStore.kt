package com.sdmu.guanlitong.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 功能打开历史的本地存储；功能名称、图标和路由仍由目录与山管功能表提供。 */
class RecentFeatureStore(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()
    private var events = RecentFeatureCodec.decode(prefs.getString(KEY_EVENTS, null))
    private val state = MutableStateFlow(RecentFeatureHistory.top(events, clock()))

    val counts: StateFlow<List<RecentFeatureCount>> = state.asStateFlow()

    /** 由统一功能入口调用；一次调用最多产生一条记录。 */
    fun record(featureId: String) {
        synchronized(lock) {
            val now = clock()
            val next = RecentFeatureHistory.record(events, featureId, now)
            if (next == events) return
            events = next
            prefs.edit().putString(KEY_EVENTS, RecentFeatureCodec.encode(next)).apply()
            state.value = RecentFeatureHistory.top(next, now)
        }
    }

    /** 删除指定功能的所有打开事件；不会收藏/取消收藏，也不会新增使用记录。 */
    fun remove(featureId: String) {
        synchronized(lock) {
            val next = RecentFeatureHistory.remove(events, featureId)
            if (next == events) return
            events = next
            prefs.edit().putString(KEY_EVENTS, RecentFeatureCodec.encode(next)).apply()
            state.value = RecentFeatureHistory.top(next, clock())
        }
    }

    /** 进入最近使用页及其停留期间刷新，过期记录不会一直留在排名里。 */
    fun refresh() {
        synchronized(lock) {
            val now = clock()
            val next = RecentFeatureHistory.prune(events, now)
            if (next != events) {
                events = next
                prefs.edit().putString(KEY_EVENTS, RecentFeatureCodec.encode(next)).apply()
            }
            state.value = RecentFeatureHistory.top(next, now)
        }
    }

    private companion object {
        const val PREFS = "guanlitong_recent_features"
        const val KEY_EVENTS = "open_events"
    }
}
