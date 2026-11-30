package com.sdmu.guanlitong.widget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.jwxt.CachedTimetable
import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.Timetable
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** 概览与桌面共用的时间规则，避免桌面和应用内出现不同的「下一节课」。 */
val CampusZone: ZoneId = ZoneId.of("Asia/Shanghai")

/**
 * 时间线列宽，概览（Compose）与桌面（Glance）、预览三处共用，避免各写一套。
 *
 * 左列固定宽度后，所有行的右列都从同一个 x 起点开始；小号卡片不放两列，
 * 仍走单列的「大字号时间 + 课名」，只有中/大号使用这个列宽。
 */
val NextLabelWidth: Dp = 92.dp

/** 今日课程三列：节次、课程名（weight）、时间。 */
val TodayPeriodWidth: Dp = 54.dp
val TodayTimeWidth: Dp = 88.dp

/**
 * 半宽小卡片的两行布局：第一行课名占满，第二行只有「节次 | 开始时间」。
 *
 * 小号宽度放不下完整区间和教室，右列只给开始钟点（如 16:00）；节次列按 10sp 的
 * 「10–12节」留到 44dp，时间列 40dp 刚好容纳 HH:mm，两列加间距后左右边缘对齐。
 */
val TodayPeriodWidthSmall: Dp = 44.dp
val TodayTimeWidthSmall: Dp = 40.dp

data class UpcomingClass(
    val course: Course,
    val date: LocalDate,
    val start: LocalTime?,
    val end: LocalTime?,
    val isOngoing: Boolean,
    val minutesUntil: Long?,
) {
    val timeLabel: String
        get() = when {
            start != null && end != null -> "${formatClock(start)}–${formatClock(end)}"
            start != null -> formatClock(start)
            else -> "${course.startPeriod}–${course.endPeriod} 节"
        }
}

data class NextClassSnapshot(
    val upcoming: List<UpcomingClass>,
    val hasTimetable: Boolean,
    val sessionLost: Boolean,
    val savedAt: Long,
    val today: LocalDate,
)

fun nextClassSnapshot(
    cached: CachedTimetable?,
    loggedIn: Boolean,
    now: LocalDateTime = LocalDateTime.now(CampusZone),
): NextClassSnapshot = NextClassSnapshot(
    upcoming = cached?.timetable?.let { upcomingClasses(it, cached.savedAt, now, limit = 5) }.orEmpty(),
    hasTimetable = cached?.timetable != null,
    sessionLost = !loggedIn,
    savedAt = cached?.savedAt ?: 0L,
    today = now.toLocalDate(),
)

/** 缓存的 currentWeek 属于 savedAt 当天，先反推基周一，再算目标日期的周次。 */
fun upcomingClasses(
    timetable: Timetable,
    cachedAt: Long,
    now: LocalDateTime,
    limit: Int = 5,
): List<UpcomingClass> {
    val today = now.toLocalDate()
    val baseDate = if (cachedAt > 0) {
        Instant.ofEpochMilli(cachedAt).atZone(CampusZone).toLocalDate()
    } else {
        today
    }
    val baseMonday = baseDate.minusDays((baseDate.dayOfWeek.value - 1).toLong())
    fun weekOf(date: LocalDate): Int {
        val monday = date.minusDays((date.dayOfWeek.value - 1).toLong())
        return timetable.currentWeek + ChronoUnit.WEEKS.between(baseMonday, monday).toInt()
    }
    val result = mutableListOf<UpcomingClass>()
    for (offset in 0L..6L) {
        val date = today.plusDays(offset)
        val courses = timetable.coursesInWeek(weekOf(date))
            .filter { it.dayOfWeek == date.dayOfWeek.value }
            .sortedBy { it.startPeriod }
        for (course in courses) {
            val start = parseClock(timetable.jcTimes[course.startPeriod]?.start)
            val end = parseClock(timetable.jcTimes[course.endPeriod]?.end)
            val startsAt = start?.let { date.atTime(it) }
            val endsAt = end?.let { date.atTime(it) }
            val ongoing = startsAt != null && endsAt != null &&
                !now.isBefore(startsAt) && now.isBefore(endsAt)
            if (!ongoing && startsAt != null && !now.isBefore(startsAt)) continue
            result += UpcomingClass(
                course = course,
                date = date,
                start = start,
                end = end,
                isOngoing = ongoing,
                minutesUntil = startsAt?.let { minutesUntil(it, now) },
            )
            if (result.size >= limit) return result
        }
    }
    return result
}

fun parseClock(raw: String?): LocalTime? {
    val parts = raw?.trim()?.split(':') ?: return null
    if (parts.size < 2) return null
    return runCatching { LocalTime.of(parts[0].toInt(), parts[1].toInt()) }.getOrNull()
}

/**
 * 今日课程行的时间区间：开始取 [Course.startPeriod] 的 start，结束取 [Course.endPeriod] 的 end。
 *
 * 只取 startPeriod 会漏掉后一节的结束时间（如 7–8 节显示成 16:00–16:45）；
 * 缺结束时间时退回开始时间，两者都缺才退回节次文本，不伪造结束时间。
 */
fun courseClockLabel(timetable: Timetable, course: Course): String {
    val start = parseClock(timetable.jcTimes[course.startPeriod]?.start)
    val end = parseClock(timetable.jcTimes[course.endPeriod]?.end)
    return when {
        start != null && end != null -> "${formatClock(start)}–${formatClock(end)}"
        start != null -> formatClock(start)
        else -> "${course.startPeriod}–${course.endPeriod} 节"
    }
}

fun formatClock(time: LocalTime): String = String.format(Locale.CHINA, "%02d:%02d", time.hour, time.minute)

/**
 * 按缓存里的「保存当天周次 + 周一基准」反推现在的教学周，离线跨周也会自然递增。
 *
 * 缓存学期已经结束（超出课表给出的周数）、或还没开学时返回 null，调用方不要伪造周次。
 */
fun teachingWeek(timetable: Timetable, cachedAt: Long, now: LocalDate): Int? {
    val baseDate = if (cachedAt > 0) {
        Instant.ofEpochMilli(cachedAt).atZone(CampusZone).toLocalDate()
    } else {
        now
    }
    val baseMonday = baseDate.minusDays((baseDate.dayOfWeek.value - 1).toLong())
    val monday = now.minusDays((now.dayOfWeek.value - 1).toLong())
    val week = timetable.currentWeek + ChronoUnit.WEEKS.between(baseMonday, monday).toInt()
    if (week < 1) return null
    val totalWeeks = timetable.weeks.mapNotNull { it.zs.toIntOrNull() }.maxOrNull()
    if (totalWeeks != null && week > totalWeeks) return null
    return week
}

fun dayPrefix(item: UpcomingClass, today: LocalDate): String = when {
    item.date == today -> ""
    item.date == today.plusDays(1) -> "明天"
    else -> "${item.date.monthValue}/${item.date.dayOfMonth}"
}

/** 右列的「开始时间」：跨天带「明天 / 月日」，同一天只给 HH:mm。 */
fun startLabel(item: UpcomingClass, today: LocalDate): String {
    val prefix = dayPrefix(item, today)
    val clock = item.start?.let(::formatClock) ?: "${item.course.startPeriod}–${item.course.endPeriod}节"
    return listOf(prefix, clock).filter { it.isNotBlank() }.joinToString(" ")
}

/** 每次本地重绘都用当前时刻重算；不创建周期任务，也不触发数据拉取。 */
fun minutesUntil(start: LocalDateTime, now: LocalDateTime): Long =
    Duration.between(now, start).toMinutes().coerceAtLeast(0)

fun countdownLabel(item: UpcomingClass): String = when {
    item.isOngoing -> "正在上课"
    item.minutesUntil == null -> "待上课"
    item.minutesUntil <= 0L -> "马上开始"
    item.minutesUntil < 60L -> "${item.minutesUntil}分钟后"
    else -> {
        val hours = item.minutesUntil / 60
        val minutes = item.minutesUntil % 60
        if (minutes == 0L) "${hours}小时后" else "${hours}小时${minutes}分钟后"
    }
}
