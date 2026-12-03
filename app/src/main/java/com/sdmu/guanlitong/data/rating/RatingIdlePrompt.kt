package com.sdmu.guanlitong.data.rating

import android.content.Context
import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.SettingsStore
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.refresh.CacheRefreshService
import com.sdmu.guanlitong.data.sdgy.SdgyTimetableSource
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

/**
 * 启动后空闲提示的取数与「同课同天只提示一次」记录。
 *
 * 只读现有统一课表缓存（教务优先、山管兜底），不发起任何新请求。
 */
object RatingIdlePrompt {

    private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    /** 找当前时间 ±30 分钟内最近开课的一门课；没有则返回 null。 */
    fun nearest(
        timetable: Timetable,
        now: LocalDateTime = LocalDateTime.now(ZONE),
        windowMinutes: Long = 30,
    ): Course? {
        val day = now.dayOfWeek.value
        val week = timetable.currentWeek
        return timetable.courses
            .asSequence()
            .filter { it.dayOfWeek == day }
            .filter { course -> course.weeks.isEmpty() || week <= 0 || week in course.weeks }
            .mapNotNull { course ->
                val start = parseTime(timetable.jcTimes[course.startPeriod]?.start) ?: return@mapNotNull null
                val startAt = now.toLocalDate().atTime(start)
                val diff = Duration.between(now, startAt).toMinutes()
                if (abs(diff) <= windowMinutes) course to abs(diff) else null
            }
            .minByOrNull { it.second }
            ?.first
    }

    /** 在真实设备上取目标课程；未登录、没有课表或今天已提示过都返回 null。 */
    fun pick(context: Context, now: LocalDateTime = LocalDateTime.now(ZONE)): RatingCourseTarget? {
        val repository = RatingRepository(context)
        if (!repository.configured) return null
        val identity = repository.identityKey() ?: return null
        val coordinator = CacheRefreshService.coordinator(context)
        val cached = coordinator.cached<Timetable>(CacheRefreshService.TIMETABLE)
        val timetable: Timetable
        val source: RatingSource
        if (cached != null) {
            timetable = cached.value
            source = if (SettingsStore(context).jwxtSource.value == JwxtSource.Grab) {
                RatingSource.Grab
            } else {
                RatingSource.Jwxt
            }
        } else {
            timetable = SdgyTimetableSource.toJwxtTimetable(context) ?: return null
            source = RatingSource.Sdgy
        }
        val course = nearest(timetable, now) ?: return null
        val courseKey = RatingCourseKey.courseKey(source, course.code, course.name, course.teacher)
        val date = now.toLocalDate().toString()
        if (!RatingIdlePromptStore(context).markIfNeeded(identity, courseKey, date)) return null
        return RatingCourseTarget(
            courseKey = courseKey,
            courseName = course.name,
            teacherName = RatingCourseKey.displayTeacher(course.teacher),
            semester = RatingCourseKey.serverSemester(timetable.xnm, timetable.xqm),
            source = source,
        )
    }

    private fun parseTime(raw: String?): LocalTime? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null
        val match = Regex("""(\d{1,2}):(\d{2})""").find(text) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        return runCatching { LocalTime.of(hour, minute) }.getOrNull()
    }
}

/** 同身份、同课程、同一天只提示一次。 */
class RatingIdlePromptStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("guanlitong_rating_prompt", Context.MODE_PRIVATE)

    /** 首次标记返回 true；已经提示过返回 false。 */
    fun markIfNeeded(identityKey: String, courseKey: String, date: String): Boolean {
        val key = keyOf(identityKey, courseKey, date)
        if (prefs.getBoolean(key, false)) return false
        prefs.edit().putBoolean(key, true).apply()
        return true
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun keyOf(identityKey: String, courseKey: String, date: String): String =
        "p_" + RatingSigning.sha256Hex(
            "$identityKey|$courseKey|$date".toByteArray(Charsets.UTF_8)
        ).take(32)
}