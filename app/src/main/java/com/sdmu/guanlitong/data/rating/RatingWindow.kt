package com.sdmu.guanlitong.data.rating

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 学年评价窗口：1-30 / 7-30 分界，半开区间 `[起点, 终点)`。
 *
 * 与 `server/app/timewindow.py` 一致；界面只用它显示「可修改到某日」和窗口结束文案。
 * 真正的改删权限以服务端返回的 `can_edit` / `can_delete` 为准。
 */
object RatingWindow {

    private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val DATE = DateTimeFormatter.ofPattern("yyyy年M月d日")

    fun bounds(nowEpochSeconds: Long, zone: ZoneId = ZONE): Pair<Long, Long> {
        val local = Instant.ofEpochSecond(nowEpochSeconds).atZone(zone).toLocalDateTime()
        val year = local.year
        val (start, end) = when {
            !local.isBefore(java.time.LocalDateTime.of(year, 7, 30, 0, 0)) ->
                java.time.LocalDateTime.of(year, 7, 30, 0, 0) to
                    java.time.LocalDateTime.of(year + 1, 1, 30, 0, 0)
            !local.isBefore(java.time.LocalDateTime.of(year, 1, 30, 0, 0)) ->
                java.time.LocalDateTime.of(year, 1, 30, 0, 0) to
                    java.time.LocalDateTime.of(year, 7, 30, 0, 0)
            else ->
                java.time.LocalDateTime.of(year - 1, 7, 30, 0, 0) to
                    java.time.LocalDateTime.of(year, 1, 30, 0, 0)
        }
        return start.atZone(zone).toEpochSecond() to end.atZone(zone).toEpochSecond()
    }

    fun isOpen(createdAt: Long, nowEpochSeconds: Long): Boolean {
        val (start, end) = bounds(nowEpochSeconds)
        return createdAt >= start && createdAt < end
    }

    fun dateText(epochSeconds: Long, zone: ZoneId = ZONE): String =
        Instant.ofEpochSecond(epochSeconds).atZone(zone).format(DATE)

    /** 评价项的窗口说明；已结束返回固定文案，未结束给出可修改截止日。 */
    fun editableText(editableUntil: Long, nowEpochSeconds: Long = System.currentTimeMillis() / 1000): String =
        if (editableUntil <= 0L || nowEpochSeconds >= editableUntil) {
            "本期评价窗口已结束"
        } else {
            "可在 ${dateText(editableUntil)} 前修改"
        }
}