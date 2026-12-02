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
        source: String = LlmUsageStats.DEFAULT_SOURCE,
    ) = LlmUsageRecord(
        ts = ts(date, hour),
        input = input,
        output = output,
        model = "test-model",
        configId = "cfg-1",
        source = source,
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

    @Test
    fun legacyRecordWithoutSourceDefaultsToOther() {
        // 旧 JSON 没有 source 字段时 parse 会得到空串，统一回退「其他」。
        assertEquals("其他", LlmUsageStats.normalizeSource(null))
        assertEquals("其他", LlmUsageStats.normalizeSource(""))
        assertEquals("其他", LlmUsageStats.normalizeSource("   "))
        assertEquals("其他", LlmUsageRecord(0L, 1, 2, "m", null).source)
        assertEquals("知到问答", LlmUsageStats.normalizeSource(" 知到问答 "))
    }

    @Test
    fun sourceTotalsGroupsBySourceAndSortsByTotalDescending() {
        val totals = LlmUsageStats.sourceTotals(
            records = listOf(
                record(endDate, input = 10, output = 5, source = "知到问答"),
                record(endDate.minusDays(1), input = 1, output = 2, source = "知到问答"),
                record(endDate, input = 30, output = 20, source = "学习通自测"),
                record(endDate, input = 2, output = 2),
                // 窗口外，不应计入。
                record(endDate.minusDays(7), input = 999, output = 999, source = "学习通自测"),
            ),
            endDate = endDate,
            days = 7,
            zone = zone,
        )
        assertEquals(3, totals.size)
        assertEquals(
            listOf("学习通自测", "知到问答", "其他"),
            totals.map { it.source },
        )
        assertEquals(LlmUsageSourceTotal("学习通自测", 30, 20), totals[0])
        assertEquals(LlmUsageSourceTotal("知到问答", 11, 7), totals[1])
        assertEquals(LlmUsageSourceTotal("其他", 2, 2), totals[2])
        assertEquals(50L, totals[0].total)
    }

    @Test
    fun blankSourceIsMergedIntoOther() {
        val totals = LlmUsageStats.sourceTotals(
            records = listOf(
                record(endDate, input = 1, source = ""),
                record(endDate, input = 2, source = "  "),
                record(endDate, input = 3, source = "其他"),
            ),
            endDate = endDate,
            days = 7,
            zone = zone,
        )
        assertEquals(listOf(LlmUsageSourceTotal("其他", 6, 0)), totals)
    }

    @Test
    fun dailyBySourceKeepsOneSeriesPerSourceAndFillsMissingDays() {
        val series = LlmUsageStats.dailyBySource(
            records = listOf(
                record(endDate, input = 10, output = 2, source = "知到问答"),
                record(endDate.minusDays(2), output = 4, source = "知到问答"),
                record(endDate, input = 1, output = 1, source = "学习通自测"),
            ),
            endDate = endDate,
            days = 7,
            zone = zone,
        )
        assertEquals(listOf("知到问答", "学习通自测"), series.keys.toList())
        val zhs = series.getValue("知到问答")
        assertEquals(7, zhs.size)
        assertEquals("11-25", zhs.first().date)
        assertEquals("12-01", zhs.last().date)
        assertEquals(LlmUsageDay("11-29", input = 0, output = 4), zhs[4])
        assertEquals(LlmUsageDay("12-01", input = 10, output = 2), zhs[6])
        assertTrue(zhs[0].total == 0L && zhs[1].total == 0L && zhs[2].total == 0L)

        val cx = series.getValue("学习通自测")
        assertEquals(7, cx.size)
        assertEquals(LlmUsageDay("12-01", input = 1, output = 1), cx.last())
    }

    @Test
    fun totalDailySeriesMatchesSumOfSourceSeries() {
        val records = listOf(
            record(endDate, input = 10, output = 5, source = "知到问答"),
            record(endDate.minusDays(3), input = 2, output = 8, source = "学习通自测"),
            record(endDate.minusDays(6), input = 7, source = "其他"),
        )
        val totals = LlmUsageStats.aggregateDaily(records, endDate, 7, zone)
        val bySource = LlmUsageStats.dailyBySource(records, endDate, 7, zone)
        val sourceTotals = LlmUsageStats.sourceTotals(records, endDate, 7, zone)

        for (i in totals.indices) {
            val sumInput = bySource.values.sumOf { it[i].input }
            val sumOutput = bySource.values.sumOf { it[i].output }
            assertEquals(totals[i].input, sumInput)
            assertEquals(totals[i].output, sumOutput)
        }
        assertEquals(totals.sumOf { it.input }, sourceTotals.sumOf { it.input })
        assertEquals(totals.sumOf { it.output }, sourceTotals.sumOf { it.output })
        assertEquals(
            totals.sumOf { it.total },
            sourceTotals.sumOf { it.total },
        )
    }

    @Test
    fun nonPositiveDaysReturnEmptySourceAggregates() {
        val records = listOf(record(endDate, input = 1, source = "知到问答"))
        assertTrue(LlmUsageStats.sourceTotals(records, endDate, 0, zone).isEmpty())
        assertTrue(LlmUsageStats.dailyBySource(records, endDate, -1, zone).isEmpty())
    }

    @Test
    fun trimPreservesSource() {
        val kept = LlmUsageStats.trim(
            listOf(record(endDate, input = 1, source = "学习通自测")),
            endDate,
            zone,
        )
        assertEquals("学习通自测", kept.single().source)
    }
}