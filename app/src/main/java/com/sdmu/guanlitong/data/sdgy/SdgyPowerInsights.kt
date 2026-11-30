package com.sdmu.guanlitong.data.sdgy

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalQueries
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.ceil

/** 用电趋势与余额估算，只使用接口返回的有效日样本，不补造无数据日期。 */
object SdgyPowerInsights {
    const val REQUESTED_DAYS = 30
    const val RECENT_SAMPLE_DAYS = 7

    data class Summary(
        val usageSum: Double,
        val costSum: Double?,
        val averageUsage: Double?,
        val averageCost: Double?,
        val unit: String,
        val dateRange: String,
    )

    data class Forecast(
        val recent: Double?,
        val overall: Double?,
        val recentSamples: Int,
        val overallSamples: Int,
        val basis: String,
        val exhaustedDate: LocalDate?,
    )

    fun normalizeDaily(days: List<SdgyPowerApi.DayUsage>): List<SdgyPowerApi.DayUsage> {
        return days.mapNotNull { day ->
            val date = day.date.toLocalDate() ?: return@mapNotNull null
            val value = day.value.toFiniteNonNegativeDouble() ?: return@mapNotNull null
            val cost = day.money.toFiniteNonNegativeDouble()
            SdgyPowerApi.DayUsage(
                date = date.toString(),
                value = value.toString(),
                money = cost?.toString().orEmpty(),
                unit = day.unit.trim().ifBlank { "度" },
            )
        }.sortedBy { it.date }
    }

    fun summary(days: List<SdgyPowerApi.DayUsage>): Summary? {
        if (days.isEmpty()) return null
        val costs = days.mapNotNull { it.money.toFiniteNonNegativeDouble() }
        val usages = days.map { it.value.toFiniteNonNegativeDouble() ?: 0.0 }
        return Summary(
            usageSum = usages.sum(),
            costSum = costs.sum().takeIf { it.isFinite() && costs.isNotEmpty() },
            averageUsage = usages.average(),
            averageCost = costs.takeIf { it.isNotEmpty() }?.average(),
            unit = days.last().unit,
            dateRange = "${shortDate(days.first().date)} – ${shortDate(days.last().date)}",
        )
    }

    fun forecast(
        remain: String,
        unit: String,
        days: List<SdgyPowerApi.DayUsage>,
        now: Long,
        zone: ZoneId,
    ): Forecast {
        val balance = remain.toFiniteNonNegativeDouble()
        val normalizedUnit = unit.trim()
        val moneyBalance = normalizedUnit.contains("元")
        val powerBalance = normalizedUnit.contains("度") ||
            normalizedUnit.equals("kwh", ignoreCase = true) ||
            normalizedUnit.equals("kw·h", ignoreCase = true)
        val basis = when {
            moneyBalance -> "日均费用"
            powerBalance -> "日均用电量"
            else -> ""
        }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val recent = days.filterNot { day ->
            day.date.toLocalDate()?.let { !it.isBefore(today) } == true
        }.takeLast(RECENT_SAMPLE_DAYS)
        // 样本数按当前口径的字段计数：金额模式只算有费用的日，不能拿全部用量日充数。
        val recentSamples = sampleCount(recent, moneyBalance, powerBalance)
        val overallSamples = sampleCount(days, moneyBalance, powerBalance)
        val enoughRecent = recentSamples >= RECENT_SAMPLE_DAYS
        // 金额模式样本不足时近 7 日也不估算，避免用一两天的费用硬算剩余天数。
        val recentRate = if (moneyBalance && !enoughRecent) {
            null
        } else {
            dailyRate(recent, moneyBalance, powerBalance)
        }
        val overallRate = if (enoughRecent) dailyRate(days, moneyBalance, powerBalance) else null
        val recentDays = balance?.let { b -> recentRate?.let { b / it } }
        val overallDays = balance?.let { b -> overallRate?.let { b / it } }
        return Forecast(
            recent = recentDays,
            overall = overallDays,
            recentSamples = recentSamples,
            overallSamples = overallSamples,
            basis = basis,
            exhaustedDate = overallDays?.let { today.plusDays(ceil(it).toLong()) },
        )
    }

    /** 当前口径下真正可用于估算的样本数；未知单位不估算，样本记 0。 */
    private fun sampleCount(
        days: List<SdgyPowerApi.DayUsage>,
        moneyBalance: Boolean,
        powerBalance: Boolean,
    ): Int = when {
        moneyBalance -> days.count { it.money.toFiniteNonNegativeDouble() != null }
        powerBalance -> days.count { it.value.toFiniteNonNegativeDouble() != null }
        else -> 0
    }

    fun shortDate(value: String): String = value.toLocalDate()?.let {
        "${it.monthValue}/${it.dayOfMonth}"
    } ?: value.takeLast(5)

    fun formatNumber(value: Double): String = when {
        value >= 100 -> String.format(Locale.CHINA, "%.1f", value).removeSuffix(".0")
        value >= 1 -> String.format(Locale.CHINA, "%.2f", value).trimTrailingZero()
        else -> String.format(Locale.CHINA, "%.3f", value).trimTrailingZero()
    }

    private fun dailyRate(
        days: List<SdgyPowerApi.DayUsage>,
        moneyBalance: Boolean,
        powerBalance: Boolean,
    ): Double? {
        val rates = when {
            moneyBalance -> days.mapNotNull { it.money.toFiniteNonNegativeDouble() }
            powerBalance -> days.mapNotNull { it.value.toFiniteNonNegativeDouble() }
            else -> emptyList()
        }
        return rates.average().takeIf { rates.isNotEmpty() && it.isFinite() && it > 0.0 }
    }

    /** 抄表日期可能只有到分钟的精度，统一补齐后再转成本地时间。 */
    fun readTimeMillis(value: String, zone: ZoneId): Long? {
        val text = value.trim().replace('T', ' ').replace('/', '-')
        val formatter = DateTimeFormatter.ofPattern("uuuu-M-d[ H:m[:ss]]", Locale.CHINA)
            .withResolverStyle(ResolverStyle.STRICT)
        return try {
            val parsed = formatter.parseBest(
                text,
                LocalDateTime::from,
                { it.query(TemporalQueries.localDate()) },
            )
            val dateTime = when (parsed) {
                is LocalDateTime -> parsed
                is LocalDate -> parsed.atTime(LocalTime.MIN)
                else -> return null
            }
            dateTime.atZone(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

private fun String.toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
    val text = trim().replace('T', ' ').substringBefore(' ').replace('/', '-')
    return try {
        LocalDate.parse(
            text,
            DateTimeFormatter.ofPattern("uuuu-M-d", Locale.CHINA)
                .withResolverStyle(ResolverStyle.STRICT),
        )
    } catch (_: DateTimeParseException) {
        SdgyPowerInsights.readTimeMillis(this, zone)?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    }
}

private fun String.toFiniteNonNegativeDouble(): Double? =
    trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }

private fun String.trimTrailingZero(): String =
    if (contains('.')) trimEnd('0').trimEnd('.') else this
