package com.sdmu.guanlitong.data.sdgy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class SdgyPowerInsightsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-11-29T04:00:00Z").toEpochMilli()

    @Test
    fun `真实用量与费用按有效日样本汇总`() {
        val summary = SdgyPowerInsights.summary(listOf(
            day("2026/11/1", "2.5", "1.50", "度"),
            day("2026-11-02", "1.5", "0.90", "度"),
        ))!!
        assertEquals(4.0, summary.usageSum, 0.0001)
        assertEquals(2.4, summary.costSum!!, 0.0001)
        assertEquals(2.0, summary.averageUsage!!, 0.0001)
        assertEquals(1.2, summary.averageCost!!, 0.0001)
        assertEquals("11/1 – 11/2", summary.dateRange)
    }

    @Test
    fun `归一化排序且不把缺失费用或非法值变成零`() {
        val days = SdgyPowerInsights.normalizeDaily(listOf(
            day("2026-11-03", "3", "", "度"),
            day("无效日期", "8", "4", "度"),
            day("2026-11-02", "-1", "0", "度"),
            day("2026-11-01", "NaN", "0", "度"),
            day("2026-11-01", "2", "", ""),
        ))
        assertEquals(2, days.size)
        assertEquals("2026-11-01", days[0].date)
        assertEquals("度", days[0].unit)
        assertEquals("", days[0].money)
        assertEquals("2026-11-03", days[1].date)
        assertNull(SdgyPowerInsights.summary(days)?.averageCost)
    }

    @Test
    fun `元余额只按真实日均费用估算`() {
        val forecast = SdgyPowerInsights.forecast(
            remain = "60",
            unit = "元",
            days = (1..30).map { day("2026-11-${it.toString().padStart(2, '0')}", "2", "3", "度") },
            now = now,
            zone = zone,
        )
        assertEquals(20.0, forecast.overall!!, 0.0001)
        assertEquals(20.0, forecast.recent!!, 0.0001)
        assertEquals(7, forecast.recentSamples)
        assertEquals(LocalDate.of(2026, 12, 19), forecast.exhaustedDate)
        assertEquals("日均费用", forecast.basis)
    }

    @Test
    fun `度余额只按真实日均用电量估算`() {
        val forecast = SdgyPowerInsights.forecast(
            remain = "24",
            unit = "度",
            days = (1..7).map { day("2026-11-1$it", if (it == 7) "5" else "1.5", "99", "度") },
            now = now,
            zone = zone,
        )
        assertEquals(12.0, forecast.overall!!, 0.0001)
        assertEquals(12.0, forecast.recent!!, 0.0001)
        assertEquals("日均用电量", forecast.basis)
    }

    @Test
    fun `近七天预测不把当天未结算样本计入`() {
        val days = (1..29).map { day("2026-11-${it.toString().padStart(2, '0')}", "1", "1", "度") }
        val forecast = SdgyPowerInsights.forecast("100", "度", days, now, zone)
        assertEquals(7, forecast.recentSamples)
        assertEquals(29, forecast.overallSamples)
        assertEquals(100.0, forecast.recent!!, 0.0001)
    }

    @Test
    fun `缺历史零消耗未知单位和缺费用都不伪造预测`() {
        assertNull(SdgyPowerInsights.forecast("60", "元", emptyList(), now, zone).overall)
        assertNull(SdgyPowerInsights.forecast("60", "元", listOf(day("2026-11-28", "2", "0", "度")), now, zone).overall)
        assertNull(SdgyPowerInsights.forecast("60", "未知", listOf(day("2026-11-28", "2", "1", "度")), now, zone).overall)
        assertNull(SdgyPowerInsights.forecast("60", "元", listOf(day("2026-11-28", "2", "", "度")), now, zone).overall)
        assertNull(SdgyPowerInsights.forecast("", "元", listOf(day("2026-11-28", "2", "1", "度")), now, zone).overall)
    }

    @Test
    fun `金额模式样本只数有费用的日期`() {
        // 30 天都有用量，只有最后一天有费用：不能把全部用量日当样本。
        val days = (1..30).map { index ->
            val date = "2026-11-${index.toString().padStart(2, '0')}"
            if (index == 28) day(date, "2", "3.5", "度") else day(date, "2", "", "度")
        }
        val forecast = SdgyPowerInsights.forecast("60", "元", days, now, zone)
        assertEquals(1, forecast.recentSamples)
        assertEquals(1, forecast.overallSamples)
        assertNull(forecast.recent)
        assertNull(forecast.overall)
        assertNull(forecast.exhaustedDate)
        assertEquals("日均费用", forecast.basis)
    }

    @Test
    fun `金额样本不足七个时不估算近七天和总体`() {
        val days = (1..7).map { index ->
            val date = "2026-11-2$index"
            day(date, "2", if (index <= 3) "3" else "", "度")
        }
        val forecast = SdgyPowerInsights.forecast("60", "元", days, now, zone)
        assertEquals(3, forecast.recentSamples)
        assertEquals(3, forecast.overallSamples)
        assertNull(forecast.recent)
        assertNull(forecast.overall)
        assertNull(forecast.exhaustedDate)
    }

    @Test
    fun `金额样本满七个才正常估算`() {
        val days = (1..7).map { index -> day("2026-11-2$index", "2", "3", "度") }
        val forecast = SdgyPowerInsights.forecast("60", "元", days, now, zone)
        assertEquals(7, forecast.recentSamples)
        assertEquals(7, forecast.overallSamples)
        assertEquals(20.0, forecast.recent!!, 0.0001)
        assertEquals(20.0, forecast.overall!!, 0.0001)
        assertEquals(LocalDate.of(2026, 12, 19), forecast.exhaustedDate)
    }

    @Test
    fun `金额为零按样本计入但不产生预测`() {
        val days = (1..7).map { index -> day("2026-11-2$index", "2", "0", "度") }
        val forecast = SdgyPowerInsights.forecast("60", "元", days, now, zone)
        // 0 是合法费用值，算样本；但均值为 0，不估算剩余天数。
        assertEquals(7, forecast.recentSamples)
        assertNull(forecast.recent)
        assertNull(forecast.overall)
        assertNull(forecast.exhaustedDate)
    }

    @Test
    fun `数值格式保留少量用电并避免过长小数`() {
        assertEquals("100", SdgyPowerInsights.formatNumber(100.04))
        assertEquals("12.35", SdgyPowerInsights.formatNumber(12.345))
        assertEquals("0.035", SdgyPowerInsights.formatNumber(0.03456))
    }

    @Test
    fun `抄表时间支持日期与到分钟时间非法值留空`() {
        assertEquals(Instant.parse("2026-11-29T04:05:00Z").toEpochMilli(), SdgyPowerInsights.readTimeMillis("2026-11-29 12:05", zone))
        assertEquals(Instant.parse("2026-11-28T16:00:00Z").toEpochMilli(), SdgyPowerInsights.readTimeMillis("2026/11/29", zone))
        assertNull(SdgyPowerInsights.readTimeMillis("不是时间", zone))
    }

    private fun day(date: String, value: String, cost: String, unit: String) =
        SdgyPowerApi.DayUsage(date, value, cost, unit)
}
