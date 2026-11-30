package com.sdmu.guanlitong.data

import com.sdmu.guanlitong.data.cx.CxSignHistoryResult
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一次「真正完成」的摘要。
 *
 * 只允许这里列出的固定枚举，绝不写课程名、活动名、商户、金额、卡号等业务文本：
 * 最近使用缓存不承担业务内容，也不应把服务端返回的原始字段带进本机存储。
 * 每条摘要固定属于一个顶层功能，featureId 由枚举决定，调用方不能自行拼接。
 */
enum class RecentCompletionSummary(val featureId: String) {
    PAY_PAID("sdgy.pay"),
    CX_CHECKIN("cx.sign"),
    CX_STUDY_DONE("cx.courses"),
    ZHS_STUDY_DONE("zhs.courses"),
    PU_JOINED("pu.activities"),
    JWXT_COURSE_CHOSEN("jwxt.selection"),
    JWXT_COURSE_DROPPED("jwxt.selection"),
    JWXT_TEXTBOOK_ORDERED("jwxt.textbookOrders"),
}

/** 完成事件来自用户操作还是后台自动任务；仅作来源标记，不参与展示。 */
enum class RecentCompletionSource { USER, AUTO }

/** 一条完成事件；字段固定，[metric] 只允许整数（如通过数、新增秒数）。 */
data class RecentCompletionEvent(
    val summary: RecentCompletionSummary,
    val completedAt: Long,
    val featureId: String = summary.featureId,
    val metric: Int? = null,
    val source: RecentCompletionSource = RecentCompletionSource.USER,
)

/**
 * 完成事件的纯业务规则，不依赖 Android。
 *
 * 与打开事件共用 7 天窗口和「未来事件暂存但不计入排名」的约定；额外的短窗去重
 * 只压重复回调（例如付款轮询、签到重试），不改变真实完成次数。
 */
object RecentFeatureCompletions {
    const val WINDOW_MILLIS: Long = RecentFeatureHistory.WINDOW_MILLIS

    /**
     * 同一功能、同一摘要在该窗口内只记一次。
     *
     * 只压同一回调在极短时间内的重复（例如付款轮询、按钮连点），不能盖掉连续的真实
     * 操作：教务连着选两门课、短时间两笔付款、连续报名两个活动都应各记一次。各接入点
     * 已有自己的成功一次性/按钮防重，这里只做最后一道兜底。
     */
    const val DEDUP_MILLIS: Long = 2_000L

    /** 防止损坏数据或极端调用让事件无限增长。 */
    const val MAX_EVENTS: Int = 512

    fun record(
        events: List<RecentCompletionEvent>,
        event: RecentCompletionEvent,
    ): List<RecentCompletionEvent> {
        if (!event.isValid()) return events
        val duplicated = events.any {
            it.featureId == event.featureId &&
                it.summary == event.summary &&
                kotlin.math.abs(it.completedAt - event.completedAt) <= DEDUP_MILLIS
        }
        if (duplicated) return events
        return prune(events + event, event.completedAt)
    }

    /** 与打开事件相同：超过 7 天的删除，未来事件暂存但不计入排名。 */
    fun prune(events: List<RecentCompletionEvent>, now: Long): List<RecentCompletionEvent> =
        events.filter { it.isValid() && now - it.completedAt <= WINDOW_MILLIS }
            .takeLast(MAX_EVENTS)

    fun remove(events: List<RecentCompletionEvent>, featureId: String): List<RecentCompletionEvent> =
        events.filterNot { it.featureId == featureId }

    /**
     * 合并打开与完成计数：次数相加，最近时间取两者最大值。
     * 排序规则与 [RecentFeatureHistory.top] 一致，保证相同数据得到相同排名。
     */
    fun top(
        opens: List<RecentFeatureEvent>,
        completions: List<RecentCompletionEvent>,
        now: Long,
        limit: Int = RecentFeatureHistory.MAX_RESULTS,
    ): List<RecentFeatureCount> {
        if (limit <= 0) return emptyList()
        val merged = LinkedHashMap<String, RecentFeatureCount>()
        RecentFeatureHistory.top(opens, now, Int.MAX_VALUE).forEach {
            merged[it.featureId] = it
        }
        completions.asSequence()
            .filter { it.isValid() && inWindow(it.completedAt, now) }
            .groupBy { it.featureId }
            .forEach { (featureId, events) ->
                val current = merged[featureId]
                merged[featureId] = RecentFeatureCount(
                    featureId = featureId,
                    count = (current?.count ?: 0) + events.size,
                    lastOpenedAt = maxOf(current?.lastOpenedAt ?: 0L, events.maxOf { it.completedAt }),
                )
            }
        return merged.values
            .sortedWith(
                compareByDescending<RecentFeatureCount> { it.count }
                    .thenByDescending { it.lastOpenedAt }
                    .thenBy { it.featureId },
            )
            .take(limit)
    }

    private fun inWindow(at: Long, now: Long): Boolean = at <= now && now - at <= WINDOW_MILLIS

    private fun RecentCompletionEvent.isValid(): Boolean =
        featureId == summary.featureId &&
            featureId.length <= MAX_FEATURE_ID_LENGTH &&
            completedAt > 0 &&
            (metric == null || metric >= 0)

    private const val MAX_FEATURE_ID_LENGTH = 256
}

/** 完成事件的 JSON 编解码；字段固定，坏记录单独丢弃，不影响其他事件。 */
object RecentCompletionCodec {
    fun encode(events: List<RecentCompletionEvent>): String = JSONArray().apply {
        events.sortedBy { it.completedAt }.forEach { event ->
            if (event.completedAt <= 0 || event.featureId != event.summary.featureId) return@forEach
            put(JSONObject().apply {
                put("id", event.featureId)
                put("summary", event.summary.name)
                put("at", event.completedAt)
                event.metric?.let { put("metric", it) }
                put("source", event.source.name)
            })
        }
    }.toString()

    fun decode(raw: String?): List<RecentCompletionEvent> {
        if (raw.isNullOrBlank() || raw.length > MAX_SERIALIZED_LENGTH) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val summaryName = item.optString("summary").trim()
                val summary = RecentCompletionSummary.entries
                    .firstOrNull { it.name == summaryName } ?: continue
                // 功能 ID 以摘要为准；历史数据若挂错功能直接丢弃，避免串台。
                if (item.optString("id").trim() != summary.featureId) continue
                val at = item.optLong("at", 0)
                if (at <= 0) continue
                val metric = if (item.has("metric")) {
                    item.optInt("metric", -1).takeIf { it >= 0 }
                } else {
                    null
                }
                val source = RecentCompletionSource.entries
                    .firstOrNull { it.name == item.optString("source") } ?: RecentCompletionSource.USER
                add(RecentCompletionEvent(summary, at, summary.featureId, metric, source))
            }
        }
    }

    private const val MAX_SERIALIZED_LENGTH = 1_000_000
}

/**
 * 各接入点共用的「这次算不算真正完成」判定。
 *
 * 所有条件都只依赖服务端明确给出的成功信号；失败、取消、异常、结果不确定一律
 * 返回 false，调用方不得用文案（如「完成」开头）反推成功。
 */
object CompletionRules {

    /** 付款轮询：已支付且这张码还没记过。 */
    fun payPaid(paid: Boolean, code: String, alreadyRecorded: Set<String>): Boolean =
        paid && code.isNotBlank() && code !in alreadyRecorded

    /** 签到历史只有真正追加了新条目、且结果是成功时才记。 */
    fun cxSignSucceeded(result: CxSignHistoryResult, appended: Boolean): Boolean =
        appended && result == CxSignHistoryResult.SUCCESS

    /** 学习通刷课：有任务点、全部通过、无致命错误、无未取到章节、未取消。 */
    fun cxStudyCompleted(
        total: Int,
        passed: Int,
        allPassed: Boolean,
        fatalError: String?,
        missedCount: Int,
        cancelled: Boolean,
    ): Boolean = total > 0 && passed > 0 && allPassed && fatalError == null &&
        missedCount == 0 && !cancelled

    /**
     * 知到刷课：未触发滑块、未取消。
     *
     * 设了目标就必须达到目标才算完成——「目标 60 分钟、只新增 5 分钟后异常结束」不是
     * 完成；只有不设目标（targetSec <= 0，刷完所有未看完的）时才接受「确有新增」。
     */
    fun zhsStudyCompleted(captcha: Boolean, cancelled: Boolean, targetSec: Int, addedSec: Int): Boolean {
        if (captcha || cancelled) return false
        return if (targetSec > 0) addedSec >= targetSec else addedSec > 0
    }

    /** 写操作以服务端 success 为准；超时/异常走不到这里。 */
    fun actionSucceeded(success: Boolean): Boolean = success

    /** 教材预订只有「提交预订」成功才算；取消预订不记。 */
    fun textbookOrdered(success: Boolean, ordered: Boolean): Boolean = success && ordered
}
