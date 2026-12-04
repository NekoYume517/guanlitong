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
 * 启动后空闲提示的取数与「同一课程窗口只提示一次」记录。
 *
 * 课表只读现有统一缓存（教务优先、山管兜底）；「我是否已经评价过」向服务端确认，
 * 已评价不再提示。确认失败时按「已评价」处理：此时即便弹卡也提交不了，
 * 宁可这一节不提示，也不反复打扰。
 */
object RatingIdlePrompt {

    private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    /**
     * 取今天距离现在最近的一门课，按课程中间时刻算距离。
     *
     * 不设时间窗口：当天只有一门上午的课时，晚上打开也能选中它，
     * 这样任何时间冷启动都有课可提示；只按「最近」排序，不按「是否在窗口内」过滤。
     */
    fun nearest(
        timetable: Timetable,
        now: LocalDateTime = LocalDateTime.now(ZONE),
    ): Course? {
        val day = now.dayOfWeek.value
        val week = timetable.currentWeek
        return timetable.courses
            .asSequence()
            .filter { it.dayOfWeek == day }
            .filter { course -> course.weeks.isEmpty() || week <= 0 || week in course.weeks }
            .mapNotNull { course ->
                val start = parseTime(timetable.jcTimes[course.startPeriod]?.start) ?: return@mapNotNull null
                val end = parseTime(timetable.jcTimes[course.endPeriod]?.end) ?: start
                val startAt = now.toLocalDate().atTime(start)
                val endAt = now.toLocalDate().atTime(if (end < start) start else end)
                val middleAt = startAt.plusSeconds(Duration.between(startAt, endAt).seconds / 2)
                course to abs(Duration.between(now, middleAt).toMinutes())
            }
            .minByOrNull { it.second }
            ?.first
    }

    /** 在真实设备上取目标课程；开关关闭、未登录、没有课表、这节已提示过或已经评价过都返回 null。 */
    suspend fun pick(context: Context, now: LocalDateTime = LocalDateTime.now(ZONE)): RatingCourseTarget? {
        if (!SettingsStore(context).ratingIdlePromptEnabled.value) return null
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
            val sdgy = SdgyTimetableSource.toJwxtTimetable(context) ?: return null
            timetable = sdgy
            source = RatingSource.Sdgy
        }
        val course = nearest(timetable, now) ?: return null
        val courseKey = RatingCourseKey.courseKey(source, course.code, course.name, course.teacher)
        val date = now.toLocalDate().toString()
        val target = RatingCourseTarget(
            courseKey = courseKey,
            courseName = course.name,
            teacherName = RatingCourseKey.displayTeacher(course.teacher),
            semester = RatingCourseKey.serverSemester(timetable.xnm, timetable.xqm),
            source = source,
        )
        // 以「我的评价」可见记录为准：只统计本设备、当前窗口、未被删除的评价。
        // 不能用按学号查的单课接口，它会命中别的设备或已删除记录，把提醒永久压住。
        val rated = try {
            val history = repository.myRatings()
            history.items.any {
                it.courseKey == target.courseKey ||
                    (it.courseName == target.courseName && it.teacherName == target.teacherName)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // 查询失败按「未评价」处理，保证提醒能出来；重复提交由服务端兜底。
            false
        }
        if (rated) return null
        // 确认未评价后才占位：网络失败或已评价都不写记录，
        // 避免一次查询失败把当天这节课永久吞掉。
        if (!RatingIdlePromptStore(context).markIfNeeded(identity, courseKey, date, course.startPeriod)) {
            android.util.Log.d("RatingIdle", "blocked: already prompted today")
            return null
        }
        return target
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

/** 同身份、同课程、同一天、同一节次只提示一次。 */
class RatingIdlePromptStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("guanlitong_rating_prompt", Context.MODE_PRIVATE)

    /** 首次标记返回 true；这个课程窗口已经提示过返回 false。 */
    fun markIfNeeded(identityKey: String, courseKey: String, date: String, startPeriod: Int): Boolean {
        val key = keyOf(identityKey, courseKey, date, startPeriod)
        if (prefs.getBoolean(key, false)) return false
        prefs.edit().putBoolean(key, true).apply()
        return true
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun keyOf(identityKey: String, courseKey: String, date: String, startPeriod: Int): String =
        "p_" + RatingSigning.sha256Hex(
            "$identityKey|$courseKey|$date|$startPeriod".toByteArray(Charsets.UTF_8)
        ).take(32)
}