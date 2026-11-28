package com.sdmu.guanlitong.data.sportsyun

import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 样例只含匿名化数据，测试不访问体测服务器。 */
class SportsyunParserTest {
    @Test fun currentKeepsAllItemsAndRawTotals() {
        val result = SportsyunParser.current(fixture("current.html"))
        assertEquals(10, result.items.size)
        assertEquals("177.7", result.items.first().result)
        assertEquals("1000米跑", result.items.first { it.name == "1000米跑" }.name)
        assertEquals("4.03", result.items.first { it.name == "1000米跑" }.result)
        assertEquals("71.4", result.totalScore)
        assertEquals("及格", result.grade)
        assertEquals("0", result.bonus)
        assertEquals("—", result.deduction)
        assertEquals("---", result.items.first().score)
    }

    @Test fun historyUsesNamedHeaders() {
        val result = SportsyunParser.history(fixture("history.html"))
        assertEquals(listOf(SportsyunHistoryRecord("2526", "67.9", "及格")), result)
    }

    @Test fun prescriptionReadsMetricsDiagnosisAndAdvice() {
        val result = SportsyunParser.prescription(fixture("prescription.html"))
        assertEquals("71.4", result.totalScore)
        assertEquals(7, result.metrics.size)
        assertEquals("4174.0", result.metrics.first { it.name == "肺活量" }.result)
        assertTrue(result.diagnosis.contains("生长发育正常"))
        assertTrue(result.exercises.any { it.first == "心肺机能" && it.second.contains("跑步") })
        assertTrue(result.exercises.any { it.first == "柔韧素质" })
    }

    @Test fun standardsRetainAllTwentyLevelsWithoutHeaderOffset() {
        val result = SportsyunParser.standards(fixture("standards.html"))
        assertEquals(20, result.male.entries.size)
        assertEquals(20, result.female.entries.size)
        assertEquals(12, result.male.metrics.size)
        assertEquals(12, result.female.metrics.size)
        assertEquals("100", result.male.entries.first().score)
        assertEquals("3.17", result.male.entries.first().values[result.male.metrics.indexOf("千米跑 （12年级）")])
        assertEquals("5040", result.male.entries.first().values[0])
        assertEquals("3400", result.female.entries.first().values[0])
        assertEquals("10", result.male.entries.last().score)
        assertTrue(result.male.entries.all { it.values.size == result.male.metrics.size })
        assertEquals("及格", result.male.entries.first { it.score == "78" }.level)
        assertTrue(result.male.weights.contains("肺活量" to "15"))
        assertTrue(result.male.weights.contains("引体向上" to "10"))
        assertTrue(result.bmi.rows.isNotEmpty())
        assertTrue(result.bmi.rows.isNotEmpty())
        assertTrue(result.bonus.rows.isNotEmpty())
    }

    private fun fixture(name: String): String {
        var dir = Path.of("").toAbsolutePath()
        repeat(6) {
            val candidate = dir.resolve("sportsyun-api/fixtures/$name")
            if (Files.isRegularFile(candidate)) return Files.readString(candidate)
            dir = dir.parent ?: return@repeat
        }
        error("找不到匿名测试样例 $name")
    }
}
