package com.sdmu.guanlitong.data.rating

import java.text.Normalizer
import java.util.Locale

/**
 * 服务端课程键规则的 Kotlin 复刻（`server/app/adapters/__init__.py`）。
 *
 * - 名称与教师都做 NFKC + 去空白 + casefold（Kotlin 用 Locale.ROOT 小写近似）；
 * - 教师先取分号前的第一段，再取「工号/姓名/职称」中的姓名；
 * - 有课程号时优先用来源课程号段：教务 `jwxt:kch:<code>`，山管 `sdgy:id:<code>`；
 * - 没有课程号时回退 `sdmu|<名称>|<教师>`。
 */
object RatingCourseKey {

    const val SCHOOL = "sdmu"

    fun normName(value: String): String {
        val normalized = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFKC)
        return normalized.trim()
            .lowercase(Locale.ROOT)
            .filterNot { it.isWhitespace() }
    }

    fun normTeacher(value: String): String {
        var text = value.orEmpty().split(';', limit = 2)[0].trim()
        val parts = text.split('/').map { it.trim() }
        if (parts.size > 1 && parts[1].isNotEmpty()) {
            text = parts[1]
        }
        return normName(text)
    }

    fun nameKey(school: String, name: String, teacher: String): String =
        "${school.ifBlank { SCHOOL }}|${normName(name)}|${normTeacher(teacher)}"

    /** 课表里的显示教师名：与 normTeacher 同一套拆分，但保留原始大小写。 */
    fun displayTeacher(value: String): String {
        var text = value.orEmpty().split(';', limit = 2)[0].trim()
        val parts = text.split('/').map { it.trim() }
        if (parts.size > 1 && parts[1].isNotEmpty()) text = parts[1]
        return text.trim()
    }

    fun courseKey(
        source: RatingSource,
        code: String,
        name: String,
        teacher: String,
    ): String {
        val cleanCode = code.trim()
        if (cleanCode.isNotEmpty()) {
            val prefix = when (source) {
                RatingSource.Jwxt -> "jwxt:kch:"
                RatingSource.Grab -> "grab:id:"
                RatingSource.Sdgy -> "sdgy:id:"
            }
            return prefix + cleanCode
        }
        return nameKey(SCHOOL, name, teacher)
    }

    /** 服务端学期字符串：`2026-2027-1`；无法解析时退回当前学期。 */
    fun serverSemester(xnm: String, xqm: String): String {
        val years = Regex("""(20\d{2})""").findAll(xnm).map { it.value }.toList()
        val start = years.firstOrNull()?.toIntOrNull() ?: return currentSemester()
        val term = when (xqm.trim()) {
            "1", "3", "第一学期" -> 1
            "2", "12", "第二学期" -> 2
            else -> 1
        }
        return "$start-${start + 1}-$term"
    }

    /** 8 月–次年 1 月算第一学期，2–7 月算上一学年第二学期。 */
    fun currentSemester(now: java.time.LocalDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"))): String {
        val month = now.monthValue
        return when {
            month >= 8 -> "${now.year}-${now.year + 1}-1"
            month == 1 -> "${now.year - 1}-${now.year}-1"
            else -> "${now.year - 1}-${now.year}-2"
        }
    }
}