package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.RecentFeatureEvent
import com.sdmu.guanlitong.widget.CampusZone
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.min

/**
 * 「一天 24 小时循环」的通用使用概率模型：弱校园先验 + 在线个性化，纯 JVM、只读本地打开历史。
 *
 * 工作日（周一至周五）与周末（周六周日）是两套独立的 24 小时循环：先按事件日期筛出与
 * 当前日期同类的那一套，再按当前时刻前后 [WINDOW_MINUTES] 分钟的时段归集，对每个
 * featureId 统计天数，并用 [PRIOR_STRENGTH] 个虚拟日把一份很弱的校园时段先验平滑进去：
 *
 * `p = (featureDays + α × prior) / (activeDays + α)`
 *
 * - featureDays：该时段打开过这个功能的不同日期数；
 * - activeDays：该时段有任意打开的不同日期数；
 * - prior：当前「工作日/周末 × 钟点」的先验权重（0–1），不是 if-else 推荐规则。
 *
 * 分子和分母都只来自同类日子；周末证据不足时不会借工作日数据硬推，反之亦然。
 * 不少于 [MIN_DISTINCT_DAYS] 个不同日期时以真实概率为主；不足时只有先验里的功能才
 * 会用平滑后的概率出现（单条真实记录只做轻微调整，不覆盖先验）。未来事件不计；
 * 返回按概率降序、同概率按最近打开时间、再按 featureId 稳定排序的候选。结果只有
 * 功能 id、天数、概率和时间，不含任何业务文本、金额或课程名，也不写盘。
 */
object DailyRoutine {

    /** 以当前时刻为中心的时段半径（±60 分钟，跨午夜按环形分钟）。 */
    const val WINDOW_MINUTES = 60

    /** 至少两个不同日期才算真实习惯；更少时只允许先验里的功能出现。 */
    const val MIN_DISTINCT_DAYS = 2

    /** 先验强度：约等于一个虚拟日，用户真实打开很快覆盖。 */
    private const val PRIOR_STRENGTH = 1.0
    private const val DAY_MINUTES = 24 * 60
    private const val WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000

    /** 日期类型：工作日（周一至周五）与周末（周六周日）各自一套 24 小时循环。 */
    enum class DayType { WORKDAY, WEEKEND }

    fun dayTypeOf(date: LocalDate): DayType =
        if (isWeekend(date)) DayType.WEEKEND else DayType.WORKDAY

    private data class PriorBand(
        val dayType: DayType,
        val hours: IntRange,
        val weights: Map<String, Double>,
    )

    /**
     * 校园时段弱先验：只放少量常见入口，权重都小于 1，且没有付款/成绩等专属分支。
     * 早课时段课表/学习通，中午和晚饭一卡通/第二课堂，晚间学习通/知到/教务；
     * 周末不设早课先验，避免把工作日起床习惯硬塞到周末。
     */
    private val PRIORS = listOf(
        PriorBand(
            DayType.WORKDAY,
            hours = 7..10,
            weights = mapOf("jwxt.timetable" to 0.7, "cx.courses" to 0.5),
        ),
        PriorBand(
            DayType.WORKDAY,
            hours = 11..13,
            weights = mapOf("sdgy.pay" to 0.6, "pu.activities" to 0.5),
        ),
        PriorBand(
            DayType.WORKDAY,
            hours = 17..18,
            weights = mapOf("sdgy.pay" to 0.6, "pu.activities" to 0.5),
        ),
        PriorBand(
            DayType.WORKDAY,
            hours = 19..22,
            weights = mapOf("cx.courses" to 0.6, "zhs.courses" to 0.4, "jwxt.grades" to 0.4),
        ),
        PriorBand(
            DayType.WEEKEND,
            hours = 11..13,
            weights = mapOf("sdgy.pay" to 0.6, "pu.activities" to 0.5),
        ),
        PriorBand(
            DayType.WEEKEND,
            hours = 17..18,
            weights = mapOf("sdgy.pay" to 0.6, "pu.activities" to 0.5),
        ),
        PriorBand(
            DayType.WEEKEND,
            hours = 19..22,
            weights = mapOf("cx.courses" to 0.5, "zhs.courses" to 0.4, "jwxt.grades" to 0.3),
        ),
    )

    /** 一条候选：只含功能 id、时段内天数、后验概率和最近打开时间，不含业务文本。 */
    data class Candidate(
        val featureId: String,
        val featureDays: Int,
        val activeDays: Int,
        val probability: Double,
        val lastOpenedAt: Long,
    )

    /**
     * 调试快照：含概率为 0 的功能，只给调试界面用；不参与生产推荐。
     * [featureIds] 由调用方提供（通常来自 FeatureCatalog），保证所有功能都出现。
     */
    data class DebugStat(
        val featureId: String,
        val featureDays: Int,
        val activeDays: Int,
        val probability: Double,
        val lastOpenedAt: Long,
        val fromPrior: Boolean,
    )

    /** 某个整点被推荐的功能及其来源，便于把全天推荐时段与真实/预设口径对上。 */
    data class HourPick(
        val featureId: String,
        val fromHabit: Boolean,
        val featureDays: Int,
        val activeDays: Int,
        val lastOpenedAt: Long,
    )

    /** 某个整点会被推荐的功能；hour 为 0–23，按候选顺序排列。 */
    data class HourPlan(val hour: Int, val picks: List<HourPick>) {
        val featureIds: List<String> get() = picks.map { it.featureId }
    }

    /** 某个功能一天内的推荐汇总：任一时段来自真实天数即标为习惯。 */
    data class FeaturePlan(
        val featureId: String,
        val fromHabit: Boolean,
        val featureDays: Int,
        val activeDays: Int,
        val lastOpenedAt: Long,
        val ranges: List<IntRange>,
    )

    /**
     * 调试页的 24 小时推荐计划，不影响生产候选。
     *
     * 每个整点复用与 [candidates] 相同的筛选与排序：只保留真实天数达到
     * [MIN_DISTINCT_DAYS] 或命中先验的功能，按概率降序、最近打开降序、id 升序，
     * 取前 [limit] 个。先验时段同样算作推荐。
     */
    fun hourlyPlan(
        events: List<RecentFeatureEvent>,
        date: LocalDate,
        dayType: DayType,
        featureIds: Collection<String>,
        limit: Int = 2,
    ): List<HourPlan> = buildList {
        val ids = featureIds.distinct()
        for (hour in 0..23) {
            if (limit <= 0) {
                add(HourPlan(hour, emptyList()))
                continue
            }
            val slot = slotData(events, date.atTime(hour, 0), dayType)
            val plan = ids
                .mapNotNull { featureId ->
                    val featureDays = slot.realDays[featureId]?.size ?: 0
                    val priorWeight = slot.prior[featureId] ?: 0.0
                    if (featureDays < MIN_DISTINCT_DAYS && priorWeight <= 0.0) return@mapNotNull null
                    Candidate(
                        featureId = featureId,
                        featureDays = featureDays,
                        activeDays = slot.activeDays,
                        probability = posterior(featureDays, priorWeight, slot.activeDays),
                        lastOpenedAt = slot.lastOpened[featureId] ?: 0L,
                    )
                }
                .sortedWith(
                    compareByDescending<Candidate> { it.probability }
                        .thenByDescending { it.lastOpenedAt }
                        .thenBy { it.featureId },
                )
                .take(limit)
                .map {
                    HourPick(
                        featureId = it.featureId,
                        fromHabit = it.featureDays >= MIN_DISTINCT_DAYS,
                        featureDays = it.featureDays,
                        activeDays = it.activeDays,
                        lastOpenedAt = it.lastOpenedAt,
                    )
                }
            add(HourPlan(hour, plan))
        }
    }

    /** 某个功能在一天里被推荐的整点段（起止小时均含），相邻整点自动合并。 */
    fun recommendedHourRanges(plans: List<HourPlan>, featureId: String): List<IntRange> {
        val hours = plans.filter { featureId in it.featureIds }.map { it.hour }.sorted()
        if (hours.isEmpty()) return emptyList()
        val result = mutableListOf<IntRange>()
        var start = hours.first()
        var previous = start
        for (hour in hours.drop(1)) {
            if (hour == previous + 1) {
                previous = hour
            } else {
                result += start..previous
                start = hour
                previous = hour
            }
        }
        result += start..previous
        return result
    }

    /** 汇总每个有推荐的功能：来源取任一推荐整点即习惯，天数取推荐整点里的最大值。 */
    fun featurePlans(plans: List<HourPlan>): List<FeaturePlan> =
        plans.flatMap { plan -> plan.picks.map { plan.hour to it } }
            .groupBy { (_, pick) -> pick.featureId }
            .map { (featureId, entries) ->
                val picks = entries.map { it.second }
                FeaturePlan(
                    featureId = featureId,
                    fromHabit = picks.any { it.fromHabit },
                    featureDays = picks.maxOf { it.featureDays },
                    activeDays = picks.maxOf { it.activeDays },
                    lastOpenedAt = picks.maxOf { it.lastOpenedAt },
                    ranges = recommendedHourRanges(plans, featureId),
                )
            }
            .sortedWith(
                compareBy<FeaturePlan> { it.ranges.firstOrNull()?.first ?: 24 }
                    .thenBy { it.featureId },
            )

    fun candidates(
        events: List<RecentFeatureEvent>,
        now: LocalDateTime,
        limit: Int = 8,
    ): List<Candidate> {
        if (limit <= 0) return emptyList()
        val dayType = dayTypeOf(now.toLocalDate())
        val slot = slotData(events, now, dayType)
        return (slot.realDays.keys + slot.prior.keys)
            .distinct()
            .mapNotNull { featureId ->
                val featureDays = slot.realDays[featureId]?.size ?: 0
                val priorWeight = slot.prior[featureId] ?: 0.0
                if (featureDays < MIN_DISTINCT_DAYS && priorWeight <= 0.0) return@mapNotNull null
                Candidate(
                    featureId = featureId,
                    featureDays = featureDays,
                    activeDays = slot.activeDays,
                    probability = posterior(featureDays, priorWeight, slot.activeDays),
                    lastOpenedAt = slot.lastOpened[featureId] ?: 0L,
                )
            }
            .sortedWith(
                compareByDescending<Candidate> { it.probability }
                    .thenByDescending { it.lastOpenedAt }
                    .thenBy { it.featureId },
            )
            .take(limit)
    }

    /**
     * 调试用快照：按给定 dayType 给出 [featureIds] 每个功能的后验概率与计数，
     * 概率为 0 的功能也保留。不改变 [candidates] 的生产语义。
     */
    fun debugStats(
        events: List<RecentFeatureEvent>,
        now: LocalDateTime,
        dayType: DayType,
        featureIds: Collection<String>,
    ): List<DebugStat> {
        val slot = slotData(events, now, dayType)
        return featureIds.distinct()
            .map { featureId ->
                val featureDays = slot.realDays[featureId]?.size ?: 0
                val priorWeight = slot.prior[featureId] ?: 0.0
                DebugStat(
                    featureId = featureId,
                    featureDays = featureDays,
                    activeDays = slot.activeDays,
                    probability = posterior(featureDays, priorWeight, slot.activeDays),
                    lastOpenedAt = slot.lastOpened[featureId] ?: 0L,
                    fromPrior = priorWeight > 0.0,
                )
            }
            .sortedWith(
                compareByDescending<DebugStat> { it.probability }
                    .thenByDescending { it.featureDays }
                    .thenBy { it.featureId },
            )
    }

    private data class SlotData(
        val activeDays: Int,
        val realDays: Map<String, Set<LocalDate>>,
        val lastOpened: Map<String, Long>,
        val prior: Map<String, Double>,
    )

    private fun slotData(
        events: List<RecentFeatureEvent>,
        now: LocalDateTime,
        dayType: DayType,
    ): SlotData {
        val nowMs = now.atZone(CampusZone).toInstant().toEpochMilli()
        val nowMinute = minuteOfDay(now.toLocalTime())
        val weekend = dayType == DayType.WEEKEND
        val inSlot = events.filter { event ->
            event.featureId.isNotBlank() &&
                event.openedAt in (nowMs - WINDOW_MILLIS)..nowMs &&
                isWeekend(eventDate(event)) == weekend &&
                circularMinuteDistance(minuteOfDay(eventTime(event)), nowMinute) <= WINDOW_MINUTES
        }
        return SlotData(
            activeDays = inSlot.map { eventDate(it) }.distinct().size,
            realDays = inSlot.groupBy { it.featureId }
                .mapValues { (_, featureEvents) -> featureEvents.map { eventDate(it) }.toSet() },
            lastOpened = inSlot.groupBy { it.featureId }
                .mapValues { (_, featureEvents) -> featureEvents.maxOf { it.openedAt } },
            prior = priorFor(dayType, now.hour),
        )
    }

    private fun posterior(featureDays: Int, priorWeight: Double, activeDays: Int): Double =
        (featureDays + PRIOR_STRENGTH * priorWeight) / (activeDays + PRIOR_STRENGTH)

    private fun priorFor(dayType: DayType, hour: Int): Map<String, Double> =
        PRIORS.firstOrNull { it.dayType == dayType && hour in it.hours }?.weights.orEmpty()

    private fun eventDate(event: RecentFeatureEvent): LocalDate =
        Instant.ofEpochMilli(event.openedAt).atZone(CampusZone).toLocalDate()

    private fun eventTime(event: RecentFeatureEvent): LocalTime =
        Instant.ofEpochMilli(event.openedAt).atZone(CampusZone).toLocalTime()

    private fun isWeekend(date: LocalDate): Boolean = date.dayOfWeek.value >= 6

    private fun minuteOfDay(time: LocalTime): Int = time.hour * 60 + time.minute

    private fun circularMinuteDistance(a: Int, b: Int): Int {
        val diff = abs(a - b)
        return min(diff, DAY_MINUTES - diff)
    }
}
