package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 用量聚合与裁剪的纯 JVM 单测；不依赖 Android、不联网、不触碰 Key。 */
class LlmUsageStoreTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val endDate: LocalDate = LocalDate.of(2026, 12, 1)

    private fun ts(date: LocalDate, hour: Int = 12): Long =
        date.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()

    private fun record(
        date: LocalDate,
        input: Int? = null,
        output: Int? = null,
        hour: Int = 12,
    ) = LlmUsageRecord(
        ts = ts(date, hour),
        input = input,
        output = output,
        model = "test-model",
        configId = "cfg-1",
    )

    @Test
    fun emptyRecordsStillProduceSevenZeroDays() {
        val days = LlmUsageStats.aggregateDaily(emptyList(), endDate, days = 7, zone = zone)
        assertEquals(7, days.size)
        assertEquals("11-25", days.first().date)
        assertEquals("12-01", days.last().date)
        assertTrue(days.all { it.input == 0L && it.output == 0L && it.total == 0L })
    }

    @Test
    fun recordsAreSummedByLocalDayAndMissingDaysAreZero() {
        val days = LlmUsageStats.aggregateDaily(
            records = listOf(
                record(endDate, input = 10, output = 5),
                record(endDate, input = 2, hour = 18),
                record(endDate.minusDays(1), input = 3, output = 7),
                record(endDate.minusDays(6), output = 4),
            ),
            endDate = endDate,
            days = 7,
            zone = zone,
        )
        assertEquals(7, days.size)
        assertEquals(LlmUsageDay("11-25", input = 0, output = 4), days[0])
        assertEquals(LlmUsageDay("11-26", input = 0, output = 0), days[1])
        assertEquals(LlmUsageDay("11-30", input = 3, output = 7), days[5])
        assertEquals(LlmUsageDay("12-01", input = 12, output = 5), days[6])
        assertEquals(17L, days[6].total)
    }

    @Test
    fun recordsOutsideWindowAreIgnored() {
        val days = LlmUsageStats.aggregateDaily(
            records = listOf(
                record(endDate.minusDays(7), input = 99, output = 99),
                record(endDate.plusDays(1), input = 88, output = 88),
                record(endDate, input = 1, output = 2),
            ),
            endDate = endDate,
            days = 7,
            zone = zone,
        )
        assertEquals(3L, days.sumOf { it.total })
        assertEquals(LlmUsageDay("12-01", 1, 2), days.last())
    }

    @Test
    fun nullInputOrOutputCountsAsZero() {
        val days = LlmUsageStats.aggregateDaily(
            records = listOf(
                record(endDate, input = 4),
                record(endDate, output = 6),
            ),
            endDate = endDate,
            days = 7,
            zone = zone,
        )
        assertEquals(LlmUsageDay("12-01", input = 4, output = 6), days.last())
    }

    @Test
    fun nonPositiveDaysReturnEmpty() {
        assertTrue(LlmUsageStats.aggregateDaily(emptyList(), endDate, 0, zone).isEmpty())
        assertTrue(LlmUsageStats.aggregateDaily(emptyList(), endDate, -3, zone).isEmpty())
    }

    @Test
    fun trimDropsRecordsOlderThanThirtyDays() {
        val records = listOf(
            record(endDate.minusDays(30), input = 1), // 窗口外
            record(endDate.minusDays(29), input = 2), // 窗口第一天
            record(endDate, input = 3),
        )
        val kept = LlmUsageStats.trim(records, endDate, zone)
        assertEquals(2, kept.size)
        assertEquals(2, kept.first().input)
        assertEquals(3, kept.last().input)
    }

    @Test
    fun trimKeepsAtMostThousandMostRecentRecords() {
        val records = (0 until 1005).map {
            LlmUsageRecord(
                ts = ts(endDate, hour = 0) + it * 1_000L,
                input = it,
                output = 0,
                model = "m",
                configId = null,
            )
        }
        val kept = LlmUsageStats.trim(records, endDate, zone, maxRecords = 1000)
        assertEquals(1000, kept.size)
        assertEquals("保留的是最后 1000 条", 5, kept.first().input)
        assertEquals(1004, kept.last().input)
    }

    @Test
    fun trimOfEmptyListIsEmpty() {
        assertTrue(LlmUsageStats.trim(emptyList(), endDate, zone).isEmpty())
    }

    @Test
    fun trimWithZeroLimitDropsEverything() {
        assertTrue(
            LlmUsageStats.trim(
                listOf(record(endDate, input = 1)),
                endDate,
                zone,
                maxRecords = 0,
            ).isEmpty(),
        )
    }
}