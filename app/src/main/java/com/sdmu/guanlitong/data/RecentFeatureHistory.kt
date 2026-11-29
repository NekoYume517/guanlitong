package com.sdmu.guanlitong.data

import org.json.JSONArray
import org.json.JSONObject

/** 一次功能打开记录；只保存稳定的目录 ID 和打开时间。 */
data class RecentFeatureEvent(
    val featureId: String,
    val openedAt: Long,
)

/** 滚动窗口内的一个功能及其次数和最近打开时间。 */
data class RecentFeatureCount(
    val featureId: String,
    val count: Int,
    val lastOpenedAt: Long,
)

/** 最近使用的纯业务规则，不依赖 Android，便于验证时间边界和稳定排序。 */
object RecentFeatureHistory {
    const val WINDOW_MILLIS: Long = 7L * 24 * 60 * 60 * 1000
    const val MAX_RESULTS: Int = 8

    /** 同一次入口调用只追加一个事件，同时丢弃已经不可能影响排名的历史。 */
    fun record(
        events: List<RecentFeatureEvent>,
        featureId: String,
        openedAt: Long,
    ): List<RecentFeatureEvent> {
        if (featureId.isBlank() || openedAt <= 0) return events
        return prune(events + RecentFeatureEvent(featureId, openedAt), openedAt)
    }

    /**
     * 按近 7 天次数降序取前 8；窗口左端包含、右端不包含未来事件。
     * 同频时最近打开的优先，再按功能 ID 升序，保证相同数据始终得到相同排名。
     */
    fun top(
        events: List<RecentFeatureEvent>,
        now: Long,
        limit: Int = MAX_RESULTS,
    ): List<RecentFeatureCount> {
        if (limit <= 0) return emptyList()
        return events.asSequence()
            .filter { it.isValid() && inWindow(it.openedAt, now) }
            .groupBy { it.featureId }
            .map { (featureId, uses) ->
                RecentFeatureCount(
                    featureId = featureId,
                    count = uses.size,
                    lastOpenedAt = uses.maxOf { it.openedAt },
                )
            }
            .sortedWith(
                compareByDescending<RecentFeatureCount> { it.count }
                    .thenByDescending { it.lastOpenedAt }
                    .thenBy { it.featureId },
            )
            .take(limit)
            .toList()
    }

    /** 明确移除某个功能的全部历史；不会触发打开计数，也不影响其他功能。 */
    fun remove(events: List<RecentFeatureEvent>, featureId: String): List<RecentFeatureEvent> =
        events.filterNot { it.featureId == featureId }

    /**
     * 存储只保留仍可能进入当前或未来窗口的事件；未来事件暂存但不计入排名。
     * 当前时刻之前超过 7 天的记录立即删除，重复打开也不会无限积累。
     */
    fun prune(events: List<RecentFeatureEvent>, now: Long): List<RecentFeatureEvent> =
        events.filter { it.isValid() && now - it.openedAt <= WINDOW_MILLIS }

    private fun inWindow(openedAt: Long, now: Long): Boolean =
        openedAt <= now && now - openedAt <= WINDOW_MILLIS

    private fun RecentFeatureEvent.isValid(): Boolean =
        featureId.isNotBlank() && featureId.length <= MAX_FEATURE_ID_LENGTH && openedAt > 0

    private const val MAX_FEATURE_ID_LENGTH = 256
}

/** SharedPreferences 中 JSON 字符串的独立编解码；坏记录不影响其他有效记录。 */
object RecentFeatureCodec {
    fun encode(events: List<RecentFeatureEvent>): String = JSONArray().apply {
        events.sortedWith(compareBy({ it.featureId }, { it.openedAt })).forEach { event ->
            if (event.featureId.isBlank() || event.openedAt <= 0) return@forEach
            put(JSONObject().apply {
                put("id", event.featureId)
                put("openedAt", event.openedAt)
            })
        }
    }.toString()

    fun decode(raw: String?): List<RecentFeatureEvent> {
        if (raw.isNullOrBlank() || raw.length > MAX_SERIALIZED_LENGTH) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val featureId = item.optString("id").trim()
                val openedAt = item.optLong("openedAt", 0)
                if (featureId.isNotEmpty() && featureId.length <= 256 && openedAt > 0) {
                    add(RecentFeatureEvent(featureId, openedAt))
                }
            }
        }
    }

    private const val MAX_SERIALIZED_LENGTH = 1_000_000
}
