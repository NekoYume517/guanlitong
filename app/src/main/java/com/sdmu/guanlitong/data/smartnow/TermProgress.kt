package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.cx.CxProgressRecord
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.zhs.ZhsProgressSnapshot
import com.sdmu.guanlitong.widget.CampusZone
import com.sdmu.guanlitong.widget.teachingWeek
import java.time.LocalDateTime

/** 一门落后课程的最少展示信息（课程名 + 百分比；学习通另带通过/总数）。 */
data class TermCourseBrief(
    val name: String,
    val percent: Int,
    val passed: Int = 0,
    val total: Int = 0,
)

/** 一个数据源的落后汇总；只含计数和课程名前缀，不含任何凭据。 */
data class TermSourceLag(
    val lagCount: Int,
    val syncedCount: Int,
    val unknownCount: Int,
    val mayHaveMore: Boolean,
    val top: List<TermCourseBrief>,
    val ageDays: Long,
)

/** 学期进度判定结果；只有 week/totalWeeks 和两个来源的汇总。 */
data class TermProgressResult(
    val week: Int,
    val totalWeeks: Int,
    val remaining: Int,
    val termEnding: Boolean,
    val zhs: TermSourceLag?,
    val cx: TermSourceLag?,
)

/**
 * 学期末课程进度落后判定，纯 JVM。
 *
 * 期望进度 = 当前教学周 / 总周数；实际进度落后 25 个百分点及以上才算落后。
 * 判定前提：有课表缓存、有有效周次（总周数、当前周都大于 0）。
 * 知到/学习通任一侧拿不到可靠数据时宁可不出，不猜进度。
 */
object TermProgress {

    const val LAG_PERCENT = 25
    const val STALE_MS = 7L * 24 * 60 * 60 * 1000
    const val EXPIRE_MS = 10L * 24 * 60 * 60 * 1000
    const val AGE_NOTICE_MS = 72L * 60 * 60 * 1000
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun evaluate(
        timetable: Timetable?,
        cachedAt: Long,
        now: LocalDateTime,
        zhs: ZhsProgressSnapshot?,
        cx: List<CxProgressRecord>,
        /** 当前课程列表里的学习通课程数；为 0 时只能按已知记录估算未知数。 */
        cxCourseCount: Int = 0,
    ): TermProgressResult? {
        if (timetable == null || cachedAt <= 0L) return null
        if (timetable.currentWeek <= 0 || timetable.weeks.isEmpty()) return null
        val totalWeeks = timetable.weeks.mapNotNull { it.zs.toIntOrNull() }.maxOrNull() ?: return null
        if (totalWeeks <= 0) return null
        val week = teachingWeek(timetable, cachedAt, now.toLocalDate()) ?: return null
        val expected = week * 100 / totalWeeks

        val zhsLag = zhsSummary(zhs, expected, now)?.takeIf { it.lagCount > 0 }
        val cxLag = cxSummary(cx, expected, now, cxCourseCount)?.takeIf { it.lagCount > 0 }
        if (zhsLag == null && cxLag == null) return null
        val remaining = (totalWeeks - week).coerceAtLeast(0)
        return TermProgressResult(
            week = week,
            totalWeeks = totalWeeks,
            remaining = remaining,
            termEnding = remaining in 0..2,
            zhs = zhsLag,
            cx = cxLag,
        )
    }

    private fun zhsSummary(
        snapshot: ZhsProgressSnapshot?,
        expected: Int,
        now: LocalDateTime,
    ): TermSourceLag? {
        if (snapshot == null || snapshot.savedAt <= 0L || snapshot.courses.isEmpty()) return null
        val nowMs = now.atZone(CampusZone).toInstant().toEpochMilli()
        val age = nowMs - snapshot.savedAt
        if (age > EXPIRE_MS) return null
        val synced = snapshot.courses.filter { it.progress != null }
        val lagging = synced.filter { expected - it.progress!! >= LAG_PERCENT }
        return TermSourceLag(
            lagCount = lagging.size,
            syncedCount = synced.size,
            unknownCount = snapshot.courses.size - synced.size,
            mayHaveMore = snapshot.mayHaveMore,
            top = lagging.sortedBy { it.progress }
                .take(2)
                .map { TermCourseBrief(it.name, it.progress!!, passed = it.progress!!, total = 100) },
            ageDays = age / DAY_MS,
        )
    }

    private fun cxSummary(
        records: List<CxProgressRecord>,
        expected: Int,
        now: LocalDateTime,
        cxCourseCount: Int,
    ): TermSourceLag? {
        if (records.isEmpty()) return null
        val nowMs = now.atZone(CampusZone).toInstant().toEpochMilli()
        val usable = records.filter { it.savedAt > 0L && nowMs - it.savedAt <= EXPIRE_MS }
        if (usable.isEmpty()) return null
        val synced = usable.filter { it.isFresh(nowMs) }
        val lagging = synced.filter { expected - (it.passed * 100 / it.total) >= LAG_PERCENT }
        val latestSavedAt = synced.maxOfOrNull { it.savedAt } ?: 0L
        val ageDays = if (latestSavedAt > 0L) (nowMs - latestSavedAt) / DAY_MS else 0L
        return TermSourceLag(
            lagCount = lagging.size,
            syncedCount = synced.size,
            unknownCount = if (cxCourseCount > 0) {
                (cxCourseCount - synced.size).coerceAtLeast(0)
            } else {
                (records.size - synced.size).coerceAtLeast(0)
            },
            mayHaveMore = false,
            top = lagging.sortedBy { it.passed * 100 / it.total }
                .take(2)
                .map {
                    TermCourseBrief(
                        name = it.name,
                        percent = it.passed * 100 / it.total,
                        passed = it.passed,
                        total = it.total,
                    )
                },
            ageDays = ageDays,
        )
    }
}
