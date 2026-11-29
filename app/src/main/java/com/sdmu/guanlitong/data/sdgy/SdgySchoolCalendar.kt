package com.sdmu.guanlitong.data.sdgy

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 一个学期的起止日期，取自校历页面；客户端不推算开学和放假日期。 */
data class SdgySchoolTerm(val start: LocalDate, val end: LocalDate)

/** 校历里的一条事项（节假日、考试周、寒暑假等），标题和备注按服务端原文保存。 */
data class SdgyCalendarEvent(
    val id: String,
    val title: String,
    val start: LocalDate,
    val end: LocalDate,
    val remark: String,
) {
    fun covers(date: LocalDate): Boolean = start <= date && date <= end
}

/** 校历页面自带的信息：各学期起止日期，以及被事项覆盖的日期。 */
data class SdgySchoolCalendar(
    val terms: List<SdgySchoolTerm>,
    val marked: Set<LocalDate>,
)

/** 月份网格里的一行，从周一开始；week 为 null 表示这一周不在任何学期内。 */
data class SdgyCalendarWeek(val monday: LocalDate, val week: Int?)

object SdgySchoolCalendarCodec {
    private val INPUT = Regex("""<input\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("""<[^>]+>""")
    private val BREAK = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val NUMERIC_ENTITY = Regex("""&#(\d+);""")
    private val COMPACT_DATE = Regex("""\d{8}""")
    private val ID_ATTRIBUTE = attributeRegex("id")
    private val VALUE_ATTRIBUTE = attributeRegex("value")

    /** 解析校历页面：学期日期和事项日期都在隐藏域里，属性顺序和学期个数都不固定。 */
    fun parseIndex(html: String): SdgySchoolCalendar {
        val fields = LinkedHashMap<String, String>()
        for (match in INPUT.findAll(html)) {
            val attributes = match.groupValues[1]
            val id = attribute(attributes, ID_ATTRIBUTE) ?: continue
            fields[id] = attribute(attributes, VALUE_ATTRIBUTE).orEmpty()
        }
        val terms = fields.keys.filter { it.startsWith("startTime") }
            .mapNotNull { key -> term(fields[key], fields["endTime" + key.removePrefix("startTime")]) }
            .sortedBy { it.start }
        if (terms.isEmpty()) throw SdgyException("校历暂时读不出来，请稍后再试", "bad_page")
        val marked = fields["event"]?.let { raw ->
            runCatching { JSONArray(raw) }.getOrNull()?.let { array ->
                buildSet {
                    for (index in 0 until array.length()) {
                        compactDate(array.opt(index)?.toString())?.let(::add)
                    }
                }
            }
        }.orEmpty()
        return SdgySchoolCalendar(terms, marked)
    }

    /** 解析某个月的事项接口；没有标题或开始日期的条目忽略。 */
    fun parseEvents(json: String): List<SdgyCalendarEvent> {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: throw SdgyException("校历事项暂时读不出来，请稍后再试", "bad_page")
        val code = root.opt("code")?.toString()
        if (code != "0" && code != "200") {
            throw SdgyException("校历事项暂时读不出来，请稍后再试", "bad_page")
        }
        val list = root.optJSONObject("data")?.optJSONArray("list") ?: JSONArray()
        return sorted((0 until list.length()).mapNotNull { list.optJSONObject(it)?.let { event(it, clean = true) } })
    }

    /** 与官方页面一致：第一周是包含开学日期的那一周（周一起算），之后每周一依次加一；周一不在学期内则为空。 */
    fun weekNumber(date: LocalDate, terms: List<SdgySchoolTerm>): Int? {
        val monday = mondayOf(date)
        return terms.sortedBy { it.start }.firstNotNullOfOrNull { term ->
            val first = mondayOf(term.start)
            if (monday >= first && monday < term.end) {
                ChronoUnit.DAYS.between(first, monday).div(7).toInt() + 1
            } else {
                null
            }
        }
    }

    fun monthWeeks(month: YearMonth, terms: List<SdgySchoolTerm>): List<SdgyCalendarWeek> {
        val last = month.atEndOfMonth()
        return generateSequence(mondayOf(month.atDay(1))) { it.plusWeeks(1) }
            .takeWhile { it <= last }
            .map { SdgyCalendarWeek(it, weekNumber(it, terms)) }
            .toList()
    }

    fun mondayOf(date: LocalDate): LocalDate = date.minusDays((date.dayOfWeek.value - 1).toLong())

    /** 接口只返回开始日期在本月的事项，所以把上月的也并进来，跨月的事项才不会漏。 */
    fun eventsIn(month: YearMonth, byMonth: Map<YearMonth, List<SdgyCalendarEvent>>): List<SdgyCalendarEvent> {
        val first = month.atDay(1)
        val last = month.atEndOfMonth()
        return sorted(
            (byMonth[month.minusMonths(1)].orEmpty() + byMonth[month].orEmpty())
                .filter { it.start <= last && it.end >= first }
        ).distinctBy { it.id }
    }

    fun monthKey(month: YearMonth): String =
        String.format(Locale.ROOT, "%04d-%02d", month.year, month.monthValue)

    /** 事项的日期范围：同月省略月，跨年才写年份。 */
    fun dateRange(start: LocalDate, end: LocalDate): String {
        fun day(value: LocalDate, withYear: Boolean) =
            (if (withYear) "${value.year}年" else "") + "${value.monthValue}月${value.dayOfMonth}日"
        return when {
            start == end -> day(start, withYear = false)
            start.year != end.year -> day(start, withYear = true) + "–" + day(end, withYear = true)
            start.monthValue == end.monthValue -> "${start.monthValue}月${start.dayOfMonth}日–${end.dayOfMonth}日"
            else -> day(start, withYear = false) + "–" + day(end, withYear = false)
        }
    }

    /** 离线缓存：学期、事项日期和已取到的月份存成一份 JSON，事项字段与接口保持一致。 */
    fun encode(calendar: SdgySchoolCalendar, months: Map<YearMonth, List<SdgyCalendarEvent>>): String =
        JSONObject()
            .put(
                "terms",
                JSONArray().apply {
                    calendar.terms.forEach {
                        put(JSONObject().put("s", it.start.toString()).put("e", it.end.toString()))
                    }
                },
            )
            .put("marked", JSONArray(calendar.marked.map { it.toString() }))
            .put(
                "months",
                JSONObject().apply {
                    months.forEach { (month, events) ->
                        put(
                            monthKey(month),
                            JSONArray(
                                events.map {
                                    JSONObject().put("XLH", it.id).put("BT", it.title)
                                        .put("KSRQ", it.start.toString()).put("JSRQ", it.end.toString())
                                        .put("REMARK", if (it.remark.isBlank()) JSONObject.NULL else it.remark)
                                }
                            ),
                        )
                    }
                },
            )
            .toString()

    fun decode(raw: String): Pair<SdgySchoolCalendar, Map<YearMonth, List<SdgyCalendarEvent>>>? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val terms = root.optJSONArray("terms")?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                .mapNotNull { term(it.optString("s"), it.optString("e")) }
                .sortedBy { it.start }
        }.orEmpty()
        if (terms.isEmpty()) return null
        val marked = root.optJSONArray("marked")?.let { array ->
            buildSet { for (index in 0 until array.length()) date(array.optString(index))?.let(::add) }
        }.orEmpty()
        val months = LinkedHashMap<YearMonth, List<SdgyCalendarEvent>>()
        val saved = root.optJSONObject("months")
        saved?.keys()?.forEach { key ->
            val events = saved.optJSONArray(key) ?: return@forEach
            val month = runCatching { YearMonth.parse(key) }.getOrNull() ?: return@forEach
            months[month] = sorted(
                (0 until events.length()).mapNotNull { events.optJSONObject(it)?.let { event(it, clean = false) } }
            )
        }
        return SdgySchoolCalendar(terms, marked) to months
    }

    private fun attributeRegex(name: String) =
        Regex("""(^|\s)$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)

    private fun sorted(events: List<SdgyCalendarEvent>) =
        events.sortedWith(compareBy({ it.start }, { it.end }, { it.title }))

    private fun term(start: String?, end: String?): SdgySchoolTerm? {
        val first = date(start) ?: return null
        val last = date(end)?.takeIf { it >= first } ?: return null
        return SdgySchoolTerm(first, last)
    }

    private fun date(text: String?): LocalDate? = text?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** 页面里的事项日期清单不带分隔符，如 20261001。 */
    private fun compactDate(text: String?): LocalDate? {
        val value = text?.trim() ?: return null
        if (!COMPACT_DATE.matches(value)) return null
        return runCatching {
            LocalDate.of(
                value.substring(0, 4).toInt(),
                value.substring(4, 6).toInt(),
                value.substring(6, 8).toInt(),
            )
        }.getOrNull()
    }

    private fun event(item: JSONObject, clean: Boolean): SdgyCalendarEvent? {
        val start = date(item.optString("KSRQ")) ?: return null
        val title = item.optString("BT").trim()
        if (title.isEmpty()) return null
        val end = date(item.optString("JSRQ"))?.takeIf { it >= start } ?: start
        val value = item.opt("REMARK")
        val remark = if (value == null || value == JSONObject.NULL) "" else value.toString()
        return SdgyCalendarEvent(
            id = item.optString("XLH").trim().ifBlank { "$start|$end|$title" },
            title = title,
            start = start,
            end = end,
            remark = if (clean) plainText(remark) else remark,
        )
    }

    private fun attribute(attributes: String, pattern: Regex): String? {
        val match = pattern.find(attributes) ?: return null
        val value = match.groups[2]?.value ?: match.groups[3]?.value ?: match.groups[4]?.value ?: ""
        return decodeEntities(value.trim())
    }

    /** 备注里混有真实换行标签和转义过的换行标签，统一成换行并去掉其余标记。 */
    internal fun plainText(raw: String): String {
        var text = BREAK.replace(raw, "\n")
        text = decodeEntities(text)
        text = BREAK.replace(text, "\n")
        text = TAG.replace(text, "")
        return text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    internal fun decodeEntities(raw: String): String {
        var text = NUMERIC_ENTITY.replace(raw) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code == null) match.value else runCatching { String(Character.toChars(code)) }.getOrDefault(match.value)
        }
        for ((entity, char) in listOf(
            "&nbsp;" to " ",
            "&quot;" to "\"",
            "&apos;" to "'",
            "&lt;" to "<",
            "&gt;" to ">",
        )) {
            text = text.replace(entity, char)
        }
        return text.replace("&amp;", "&")
    }
}

/** 山管校历：页面和事项接口都公开可读，请求不带登录凭据，也不保存 Cookie。 */
object SdgySchoolCalendarApi {
    private val PAGE = SdgyConst.SERVER + "/thirdpart_ydxy/schoolCalendar/"
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun calendarUrl(): HttpUrl = (PAGE + "index").toHttpUrl()

    fun eventsUrl(month: YearMonth): HttpUrl =
        (PAGE + "getList").toHttpUrl().newBuilder()
            .addQueryParameter("xn", SdgySchoolCalendarCodec.monthKey(month))
            .build()

    fun calendar(): SdgySchoolCalendar =
        SdgySchoolCalendarCodec.parseIndex(text(calendarUrl(), accept = "*/*"))

    fun events(month: YearMonth): List<SdgyCalendarEvent> =
        SdgySchoolCalendarCodec.parseEvents(
            text(eventsUrl(month), accept = "application/json, text/javascript, */*; q=0.01")
        )

    private fun text(url: HttpUrl, accept: String): String {
        val request = Request.Builder().url(url)
            .header("User-Agent", "SDGY/3.2.0")
            .header("Accept", accept)
            .get()
            .build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw SdgyException("学校校历暂时打不开，请稍后再试", "bad_page")
                }
                return response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw IOException("学校校历暂时打不开，请稍后再试", e)
        }
    }
}
