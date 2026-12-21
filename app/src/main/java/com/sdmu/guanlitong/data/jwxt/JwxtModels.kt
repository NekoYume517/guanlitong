package com.sdmu.guanlitong.data.jwxt

import java.time.LocalDate
import java.time.ZoneId

/** 教务系统的基础学期参数（来自课表首页预渲染字段）。 */
data class SemesterMeta(
    val xnm: String,
    val xqm: String,
    val xqhId: String,
    val sfbczc: String,
    val xnmOptions: List<SelectOption>,
    val xqmOptions: List<SelectOption>,
)

data class SelectOption(val value: String, val label: String)

/** 周次列表中的一项。 */
data class WeekInfo(val zs: String, val zcrq: String)

data class JcTime(
    val period: Int,
    val start: String,
    val end: String,
    val section: String,
)

data class Course(
    val name: String,
    val teacher: String,
    val className: String,
    val room: String,
    val campus: String,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: Set<Int>,
    val weeksDesc: String,
    val rawWeeks: String,
    /** 课程号（kch / kch_id）；没有时评价课程键回退到名称+教师。 */
    val code: String = "",
) {
    val periodSpan: Int get() = (endPeriod - startPeriod + 1).coerceAtLeast(1)
}

data class Timetable(
    val xnm: String,
    val xqm: String,
    val weeks: List<WeekInfo>,
    val currentWeek: Int,
    val courses: List<Course>,
    val jcTimes: Map<Int, JcTime>,
    val headerDates: Map<Int, String>,
    val studentName: String,
    val studentId: String,
    /** 可切换的学期；接口没提供下拉选项时为空。 */
    val semesterOptions: List<SelectOption> = emptyList(),
) {
    fun coursesInWeek(week: Int): List<Course> =
        courses.filter { it.weeks.isEmpty() || week in it.weeks }

    /**
     * 按周次表的起止日期算指定日期属于第几周。
     *
     * 接口返回的 [currentWeek] 只在拉取当天准确，缓存跨周后概览与桌面小组件会差一周
     * （例如课表页显示第 18 周、概览还停在第 17 周并误报「今天没课」）。有周次日期时
     * 一律以日期为准。
     *
     * 返回 null 表示「周次表可解析，但日期不在其中任何一周」：学期结束、还没开学、
     * 假期，或周次表本身被截断。调用方不应把旧缓存当成本周，应明确提示不在教学周。
     * 只有周次表为空或全部日期都无法解析（无从判断）时才退回 [currentWeek]。
     */
    fun weekOfOrNull(date: LocalDate = LocalDate.now(ZoneId.of("Asia/Shanghai"))): Int? {
        if (weeks.isEmpty()) return currentWeek
        var parsedAny = false
        weeks.forEachIndexed { index, week ->
            val start = parseWeekStart(week.zcrq) ?: return@forEachIndexed
            parsedAny = true
            if (!date.isBefore(start) && !date.isAfter(start.plusDays(6))) return index + 1
        }
        return if (parsedAny) null else currentWeek
    }

    /** 兼容旧调用：不在任何教学周时退回 [currentWeek]。需要区分「非教学周」的界面请用 [weekOfOrNull]。 */
    fun weekOf(date: LocalDate = LocalDate.now(ZoneId.of("Asia/Shanghai"))): Int =
        weekOfOrNull(date) ?: currentWeek

    /**
     * 课表页默认选中的周：今天在教学周内就选今天所在周；学期还没开始选第 1 周，
     * 已经结束选最后一周；周次日期都无法解析或周次表为空时退回 [currentWeek]。
     */
    fun defaultWeekFor(date: LocalDate = LocalDate.now(ZoneId.of("Asia/Shanghai"))): Int {
        weekOfOrNull(date)?.let { return it }
        val starts = weeks.mapNotNull { parseWeekStart(it.zcrq) }
        if (starts.isEmpty()) return currentWeek.coerceAtLeast(1)
        return if (date.isBefore(starts.min())) 1 else weeks.size
    }
}

/**
 * 「非标准节次」的连堂课在教务系统里会被拆成多条 kbList（一节一条），
 * 直接渲染会导致每一节都重复画一张卡片。这里把同一天、同课程信息且节次
 * 相邻或重叠的条目合并成一个连续区间；中间隔着别的课或信息不同则不合并。
 */
fun mergeAdjacentCourses(courses: List<Course>): List<Course> {
    if (courses.size < 2) return courses
    val sorted = courses.sortedWith(
        compareBy({ it.dayOfWeek }, { it.startPeriod }, { it.endPeriod }, { it.name }),
    )
    val result = ArrayList<Course>(sorted.size)
    for (course in sorted) {
        val last = result.lastOrNull()
        if (last != null &&
            last.dayOfWeek == course.dayOfWeek &&
            last.name == course.name &&
            last.teacher == course.teacher &&
            last.room == course.room &&
            last.className == course.className &&
            last.campus == course.campus &&
            last.code == course.code &&
            last.weeks == course.weeks &&
            course.startPeriod <= last.endPeriod + 1
        ) {
            result[result.lastIndex] = last.copy(endPeriod = maxOf(last.endPeriod, course.endPeriod))
        } else {
            result.add(course)
        }
    }
    return result
}

/** 教务系统会话失效（Cookie 缺失、被重定向到登录页、返回登录 HTML）。 */
class JwxtSessionExpiredException(message: String = "登录状态已失效，请重新登录") : Exception(message)

/** 其他可展示的业务错误。 */
class JwxtException(message: String) : Exception(message)

/**
 * 周次描述解析，移植自 sdmu-website-2 的 KbcxAPI.parse_zcd_weeks。
 *
 * 单/双周标记只作用于紧邻它的那一段，例如：
 *   "1-3周,5-7周(单),8-16周" → 1,2,3,5,7,8..16
 */
object ZcdParser {

    private val segRange = Regex("""(\d+)\s*(?:-\s*(\d+))?\s*周?""")

    fun parse(raw: String): List<Int> {
        if (raw.isBlank()) return emptyList()

        val text = raw
            .replace('，', ',')
            .replace('、', ',')
            .replace('；', ',')
            // 半角分号也必须切段，否则「(单)」会错误地作用到前一段，丢掉正常周次。
            .replace(';', ',')
            .replace('（', '(')
            .replace('）', ')')
            .replace("单周", "(单)")
            .replace("双周", "(双)")

        val weeks = sortedSetOf<Int>()
        text.split(',').forEach { segmentRaw ->
            val segment = segmentRaw.trim()
            if (segment.isEmpty()) return@forEach

            val odd = segment.contains("(单)") || segment.endsWith("单")
            val even = segment.contains("(双)") || segment.endsWith("双")
            val clean = segment
                .replace(Regex("""\([^)]*\)"""), "")
                .replace("单", "")
                .replace("双", "")

            segRange.findAll(clean).forEach { match ->
                val a = match.groupValues[1].toIntOrNull() ?: return@forEach
                val b = match.groupValues[2].toIntOrNull() ?: a
                val start = minOf(a, b)
                val end = maxOf(a, b)
                for (w in start..end) {
                    if (odd && w % 2 == 0) continue
                    if (even && w % 2 == 1) continue
                    weeks.add(w)
                }
            }
        }
        return weeks.toList()
    }

    /** 把周次列表压缩成 "1-4,6-8,10" 形式；连续单双周保留标注。 */
    fun describe(weeks: List<Int>): String {
        if (weeks.isEmpty()) return ""
        val sorted = weeks.distinct().sorted()

        // 1,3,5,7 这类单双周如果拉成 1-7 会误导，补上（单）/（双）。
        if (sorted.size > 2 && sorted.zipWithNext().all { (a, b) -> b - a == 2 }) {
            val parity = if (sorted.first() % 2 == 0) "双" else "单"
            return "${sorted.first()}-${sorted.last()}($parity)"
        }

        val parts = mutableListOf<String>()
        var i = 0
        while (i < sorted.size) {
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1] == sorted[j] + 1) j++
            parts += if (j == i) "${sorted[i]}" else "${sorted[i]}-${sorted[j]}"
            i = j + 1
        }
        return parts.joinToString(",")
    }
}

/** "1-2" / "3" / "1-2节" → 节次区间。 */
fun parsePeriodRange(jcor: String): IntRange {
    val numbers = Regex("""\d+""").findAll(jcor)
        .mapNotNull { it.value.toIntOrNull() }
        .toList()
    if (numbers.isEmpty()) return 1..1
    val start = numbers.min().coerceAtLeast(1)
    val end = numbers.max().coerceAtLeast(1)
    return start..end
}