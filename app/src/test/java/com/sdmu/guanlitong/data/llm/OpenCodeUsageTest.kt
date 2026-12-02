package com.sdmu.guanlitong.data.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenCode Go 限额响应纯解析；全部虚构数据，不联网，不包含任何真实 Key。 */
class OpenCodeUsageTest {

    private val fixture = """
        {"usage":{
          "rolling":{"status":"ok","percent":4,"resetsAt":"2026-12-01T20:44:25.000Z"},
          "weekly":{"status":"ok","percent":35,"resetsAt":"2026-12-07T00:00:00.000Z"},
          "monthly":{"status":"ok","percent":33,"resetsAt":"2026-12-24T12:09:44.000Z"}
        }}
    """.trimIndent()

    @Test
    fun parsesThreeMetersAndKeepsResetsAtVerbatim() {
        val result = OpenCodeUsageApi.parseUsage(JSONObject(fixture)) as OpenCodeUsageResult.Success
        val usage = result.usage

        assertEquals(4, usage.rolling?.percent)
        assertEquals(35, usage.weekly?.percent)
        assertEquals(33, usage.monthly?.percent)
        assertEquals("ok", usage.rolling?.status)
        assertEquals("2026-12-01T20:44:25.000Z", usage.rolling?.resetsAt)
        assertEquals("2026-12-07T00:00:00.000Z", usage.weekly?.resetsAt)
        assertEquals("2026-12-24T12:09:44.000Z", usage.monthly?.resetsAt)
        assertEquals("5 小时", usage.rolling?.label)
        assertEquals("本周", usage.weekly?.label)
        assertEquals("本月", usage.monthly?.label)
    }

    @Test
    fun clampsPercentIntoRange() {
        val json = JSONObject(
            """{"usage":{
               "rolling":{"status":"ok","percent":-5,"resetsAt":"2026-12-01T20:44:25.000Z"},
               "weekly":{"status":"ok","percent":140,"resetsAt":"2026-12-07T00:00:00.000Z"},
               "monthly":{"status":"ok","percent":100,"resetsAt":"2026-12-24T12:09:44.000Z"}
            }}""",
        )
        val usage = (OpenCodeUsageApi.parseUsage(json) as OpenCodeUsageResult.Success).usage
        assertEquals(0, usage.rolling?.percent)
        assertEquals(100, usage.weekly?.percent)
        assertEquals(100, usage.monthly?.percent)
    }

    @Test
    fun acceptsDoubleAndStringPercent() {
        val json = JSONObject(
            """{"usage":{
               "rolling":{"status":"ok","percent":4.6,"resetsAt":"2026-12-01T20:44:25.000Z"},
               "weekly":{"status":"ok","percent":"35","resetsAt":"2026-12-07T00:00:00.000Z"},
               "monthly":{"status":"ok","percent":"33.4","resetsAt":"2026-12-24T12:09:44.000Z"}
            }}""",
        )
        val usage = (OpenCodeUsageApi.parseUsage(json) as OpenCodeUsageResult.Success).usage
        assertEquals(5, usage.rolling?.percent)
        assertEquals(35, usage.weekly?.percent)
        assertEquals(33, usage.monthly?.percent)
    }

    @Test
    fun missingMeterIsSkippedWhenAnotherExists() {
        val json = JSONObject(
            """{"usage":{"weekly":{"status":"ok","percent":35,"resetsAt":"2026-12-07T00:00:00.000Z"}}}""",
        )
        val result = OpenCodeUsageApi.parseUsage(json) as OpenCodeUsageResult.Success
        assertNull(result.usage.rolling)
        assertEquals(35, result.usage.weekly?.percent)
        assertNull(result.usage.monthly)
    }

    @Test
    fun meterWithoutPercentIsSkipped() {
        val json = JSONObject(
            """{"usage":{
               "rolling":{"status":"ok","resetsAt":"2026-12-01T20:44:25.000Z"},
               "weekly":{"status":"ok","percent":35,"resetsAt":"2026-12-07T00:00:00.000Z"}
            }}""",
        )
        val usage = (OpenCodeUsageApi.parseUsage(json) as OpenCodeUsageResult.Success).usage
        assertNull(usage.rolling)
        assertEquals(35, usage.weekly?.percent)
        assertNull(usage.monthly)
    }

    @Test
    fun missingUsageOrAllMetersMissingFails() {
        assertTrue(OpenCodeUsageApi.parseUsage(JSONObject("{}")) is OpenCodeUsageResult.Failure)
        assertTrue(
            OpenCodeUsageApi.parseUsage(JSONObject("""{"usage":"oops"}"""))
                is OpenCodeUsageResult.Failure,
        )
        assertTrue(
            OpenCodeUsageApi.parseUsage(JSONObject("""{"usage":{"rolling":{}}}"""))
                is OpenCodeUsageResult.Failure,
        )
    }

    @Test
    fun statusIsPassedThrough() {
        val json = JSONObject(
            """{"usage":{
               "rolling":{"status":"rate-limited","percent":100,"resetsAt":"2026-12-01T20:44:25.000Z"}
            }}""",
        )
        val usage = (OpenCodeUsageApi.parseUsage(json) as OpenCodeUsageResult.Success).usage
        assertEquals("rate-limited", usage.rolling?.status)
    }

    @Test
    fun resetsAtMissingBecomesNull() {
        val json = JSONObject("""{"usage":{"rolling":{"status":"ok","percent":4}}}""")
        val usage = (OpenCodeUsageApi.parseUsage(json) as OpenCodeUsageResult.Success).usage
        assertNull(usage.rolling?.resetsAt)
    }

    @Test
    fun endpointDerivesFromBaseUrlAndRejectsOtherHosts() {
        assertEquals(
            "https://opencode.ai/inference/go/v1/usage",
            OpenCodeUsageApi.usageEndpoint("https://opencode.ai/inference/go/openai/v1"),
        )
        assertEquals(
            "https://opencode.ai/inference/go/v1/usage",
            OpenCodeUsageApi.usageEndpoint("https://opencode.ai"),
        )
        assertNull(OpenCodeUsageApi.usageEndpoint("https://api.deepseek.com/v1"))
        assertNull(OpenCodeUsageApi.usageEndpoint("not a url"))
        assertTrue(OpenCodeUsageApi.isOpenCodeBaseUrl("https://opencode.ai/inference/go/openai/v1"))
        assertTrue(!OpenCodeUsageApi.isOpenCodeBaseUrl("https://api.deepseek.com/v1"))
    }
}
