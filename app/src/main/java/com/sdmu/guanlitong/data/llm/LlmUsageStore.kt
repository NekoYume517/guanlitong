package com.sdmu.guanlitong.data.llm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 一次模型调用的用量；输入或输出未知时对应字段为 null。 */
data class LlmUsageRecord(
    val ts: Long,
    val input: Int?,
    val output: Int?,
    val model: String,
    val configId: String?,
    /** 调用来源，例如「知到问答」「学习通自测」；旧记录没有该字段时为「其他」。 */
    val source: String = LlmUsageStats.DEFAULT_SOURCE,
)

/** 某一天聚合后的 token 用量；[date] 为本地日期 `MM-dd`。 */
data class LlmUsageDay(
    val date: String,
    val input: Long,
    val output: Long,
) {
    val total: Long get() = input + output
}

/** 某个来源在统计窗口内的输入/输出合计。 */
data class LlmUsageSourceTotal(
    val source: String,
    val input: Long,
    val output: Long,
) {
    val total: Long get() = input + output
}

/**
 * 用量聚合与裁剪的纯逻辑；不依赖 Android，可直接 JVM 单测。
 *
 * 用本地时区的自然日聚合，缺失日期补 0；结果按日期升序。
 */
object LlmUsageStats {
    const val MAX_RECORDS = 1000
    const val MAX_AGE_DAYS = 30

    /** 没有标记来源的调用（含旧记录）统一归到该来源。 */
    const val DEFAULT_SOURCE = "其他"

    private val MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd", Locale.ROOT)

    /** 来源名去空白；空值回退到 [DEFAULT_SOURCE]，保证聚合时不会出现空来源。 */
    fun normalizeSource(source: String?): String =
        source?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_SOURCE

    /**
     * 把记录聚合成 [days] 天（含 [endDate]），按日期升序返回；
     * 窗口内没有记录的日期补 0。
     */
    fun aggregateDaily(
        records: List<LlmUsageRecord>,
        endDate: LocalDate,
        days: Int = 7,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LlmUsageDay> {
        if (days <= 0) return emptyList()
        val start = endDate.minusDays((days - 1).toLong())
        val buckets = LinkedHashMap<LocalDate, LongArray>(days)
        var day = start
        while (!day.isAfter(endDate)) {
            buckets[day] = LongArray(2)
            day = day.plusDays(1)
        }
        for (record in records) {
            val date = Instant.ofEpochMilli(record.ts).atZone(zone).toLocalDate()
            val bucket = buckets[date] ?: continue
            bucket[0] += (record.input ?: 0).toLong()
            bucket[1] += (record.output ?: 0).toLong()
        }
        return buckets.map { (date, values) ->
            LlmUsageDay(date.format(MONTH_DAY), values[0], values[1])
        }
    }

    /**
     * 按来源汇总窗口内用量，按合计 token 降序；同合计时按来源名排序，结果稳定。
     * 窗口外的记录、空来源不参与；没有记录时返回空列表。
     */
    fun sourceTotals(
        records: List<LlmUsageRecord>,
        endDate: LocalDate,
        days: Int = 7,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LlmUsageSourceTotal> {
        if (days <= 0) return emptyList()
        val start = endDate.minusDays((days - 1).toLong())
        val sums = LinkedHashMap<String, LongArray>()
        for (record in records) {
            val date = Instant.ofEpochMilli(record.ts).atZone(zone).toLocalDate()
            if (date.isBefore(start) || date.isAfter(endDate)) continue
            val bucket = sums.getOrPut(normalizeSource(record.source)) { LongArray(2) }
            bucket[0] += (record.input ?: 0).toLong()
            bucket[1] += (record.output ?: 0).toLong()
        }
        return sums
            .map { (source, values) -> LlmUsageSourceTotal(source, values[0], values[1]) }
            .sortedWith(compareByDescending<LlmUsageSourceTotal> { it.total }.thenBy { it.source })
    }

    /**
     * 每个来源一条每日序列，供折线图按来源分线。
     *
     * 返回的 Map 按来源合计 token 降序；每条序列都是 [days] 天、日期升序，
     * 缺失日期补 0，与 [aggregateDaily] 的日期轴一致。没有记录时返回空 Map。
     */
    fun dailyBySource(
        records: List<LlmUsageRecord>,
        endDate: LocalDate,
        days: Int = 7,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<String, List<LlmUsageDay>> {
        if (days <= 0) return emptyMap()
        val start = endDate.minusDays((days - 1).toLong())
        val axis = generateSequence(start) { day ->
            if (day.isBefore(endDate)) day.plusDays(1) else null
        }.toList()
        val buckets = LinkedHashMap<String, LinkedHashMap<LocalDate, LongArray>>()
        for (record in records) {
            val date = Instant.ofEpochMilli(record.ts).atZone(zone).toLocalDate()
            if (date.isBefore(start) || date.isAfter(endDate)) continue
            val sourceBuckets = buckets.getOrPut(normalizeSource(record.source)) { LinkedHashMap() }
            val bucket = sourceBuckets.getOrPut(date) { LongArray(2) }
            bucket[0] += (record.input ?: 0).toLong()
            bucket[1] += (record.output ?: 0).toLong()
        }
        return buckets.entries
            .sortedByDescending { (_, sourceBuckets) ->
                sourceBuckets.values.sumOf { it[0] + it[1] }
            }
            .associateTo(LinkedHashMap()) { (source, sourceBuckets) ->
                source to axis.map { date ->
                    val values = sourceBuckets[date] ?: LongArray(2)
                    LlmUsageDay(date.format(MONTH_DAY), values[0], values[1])
                }
            }
    }

    /**
     * 裁剪记录：先丢弃 [endDate] 往前 [maxAgeDays] 天之外的，再只留最近 [maxRecords] 条。
     * 输入按时间先后追加，因此保留末尾即可。
     */
    fun trim(
        records: List<LlmUsageRecord>,
        endDate: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        maxRecords: Int = MAX_RECORDS,
        maxAgeDays: Int = MAX_AGE_DAYS,
    ): List<LlmUsageRecord> {
        if (records.isEmpty()) return emptyList()
        val window = maxAgeDays.coerceAtLeast(1)
        val cutoff = endDate.minusDays((window - 1).toLong())
        val kept = records.filter {
            !Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate().isBefore(cutoff)
        }
        val limit = maxRecords.coerceAtLeast(0)
        return if (kept.size <= limit) kept else kept.takeLast(limit)
    }
}

/**
 * 大模型 API 用量存储：单文件 SharedPreferences，`records` 为 JSON 数组。
 *
 * - 每次成功拿到 usage 追加一条；最多保留最近 1000 条或 30 天；
 * - 只存 token 数量、模型名、配置 id 与调用来源，不存 Key、请求或响应正文；
 * - 读写都加锁，跨页面实例串行化。
 */
class LlmUsageStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /** 用量按手机本地自然日归档。 */
    private val zone: ZoneId = ZoneId.systemDefault()

    /** 记一次用量；输入与输出都未知时不写。[source] 标记调用来源，默认「其他」。 */
    fun record(
        input: Int?,
        output: Int?,
        model: String,
        configId: String?,
        source: String = LlmUsageStats.DEFAULT_SOURCE,
    ) {
        if (input == null && output == null) return
        synchronized(LOCK) {
            val array = readRaw()
            val entry = JSONObject()
                .put(FIELD_TS, System.currentTimeMillis())
                .put(FIELD_MODEL, model)
                .put(FIELD_SOURCE, LlmUsageStats.normalizeSource(source))
            input?.let { entry.put(FIELD_INPUT, it) }
            output?.let { entry.put(FIELD_OUTPUT, it) }
            configId?.takeIf { it.isNotBlank() }?.let { entry.put(FIELD_CONFIG_ID, it) }
            array.put(entry)
            val kept = LlmUsageStats.trim(parse(array), LocalDate.now(zone), zone)
            prefs.edit().putString(KEY_RECORDS, toJson(kept).toString()).apply()
        }
    }

    /** 最近 [days] 天的每日总用量（所有来源合并），按日期升序；无记录时全部补 0。 */
    fun dailyTotals(days: Int = 7): List<LlmUsageDay> = synchronized(LOCK) {
        LlmUsageStats.aggregateDaily(parse(readRaw()), LocalDate.now(zone), days, zone)
    }

    /** 最近 [days] 天按来源汇总的用量，按合计 token 降序。 */
    fun sourceTotals(days: Int = 7): List<LlmUsageSourceTotal> = synchronized(LOCK) {
        LlmUsageStats.sourceTotals(parse(readRaw()), LocalDate.now(zone), days, zone)
    }

    /** 最近 [days] 天每个来源的每日序列，按来源合计降序，供折线图分线。 */
    fun dailyBySource(days: Int = 7): Map<String, List<LlmUsageDay>> = synchronized(LOCK) {
        LlmUsageStats.dailyBySource(parse(readRaw()), LocalDate.now(zone), days, zone)
    }

    fun clear() = synchronized(LOCK) {
        prefs.edit().remove(KEY_RECORDS).apply()
    }

    private fun parse(array: JSONArray): List<LlmUsageRecord> = buildList {
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val ts = entry.optLong(FIELD_TS, 0L).takeIf { it > 0 } ?: continue
            add(
                LlmUsageRecord(
                    ts = ts,
                    input = readInt(entry, FIELD_INPUT),
                    output = readInt(entry, FIELD_OUTPUT),
                    model = entry.optString(FIELD_MODEL).trim(),
                    configId = entry.optString(FIELD_CONFIG_ID).trim().takeIf { it.isNotEmpty() },
                    // 旧记录没有 source 字段：optString 返回空串，统一回退到「其他」。
                    source = LlmUsageStats.normalizeSource(entry.optString(FIELD_SOURCE)),
                ),
            )
        }
    }

    private fun readInt(entry: JSONObject, key: String): Int? =
        if (entry.has(key) && !entry.isNull(key)) entry.optInt(key) else null

    private fun toJson(records: List<LlmUsageRecord>): JSONArray {
        val array = JSONArray()
        records.forEach { record ->
            val entry = JSONObject()
                .put(FIELD_TS, record.ts)
                .put(FIELD_MODEL, record.model)
                .put(FIELD_SOURCE, LlmUsageStats.normalizeSource(record.source))
            record.input?.let { entry.put(FIELD_INPUT, it) }
            record.output?.let { entry.put(FIELD_OUTPUT, it) }
            record.configId?.takeIf { it.isNotBlank() }?.let { entry.put(FIELD_CONFIG_ID, it) }
            array.put(entry)
        }
        return array
    }

    private fun readRaw(): JSONArray {
        val text = prefs.getString(KEY_RECORDS, null) ?: return JSONArray()
        return runCatching { JSONArray(text) }.getOrElse { JSONArray() }
    }

    private companion object {
        const val PREF_NAME = "guanlitong_llm_usage"
        const val KEY_RECORDS = "records"

        const val FIELD_TS = "ts"
        const val FIELD_INPUT = "input"
        const val FIELD_OUTPUT = "output"
        const val FIELD_MODEL = "model"
        const val FIELD_CONFIG_ID = "configId"
        const val FIELD_SOURCE = "source"

        /** 进程内可能有多个实例，跨实例写操作串行化。 */
        val LOCK = Any()
    }
}
