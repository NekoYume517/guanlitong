package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自定义请求头解析/清洗纯逻辑；全部虚构，不联网、不打印值。 */
class LlmHeadersTest {

    @Test
    fun parsesLinesAndSkipsCommentsAndBlanks() {
        val result = parseHeaders(
            """
            # 注释
            X-Trace: abc

            X-Custom: value
            """.trimIndent(),
        )
        assertNull(result.error)
        assertEquals(mapOf("X-Trace" to "abc", "X-Custom" to "value"), result.headers)
    }

    @Test
    fun rejectsMissingColonAndInvalidName() {
        assertNotNull(parseHeaders("X-Trace abc").error)
        assertNotNull(parseHeaders("Bad Name: x").error)
        assertNotNull(parseHeaders(": x").error)
    }

    @Test
    fun sanitizeDropsReservedHeadersCaseInsensitively() {
        val sanitized = sanitizeHeaders(
            mapOf(
                "Authorization" to "Bearer x",
                "x-dsh-auth-token" to "t",
                "X-Api-Key" to "k",
                "Host" to "h",
                "Content-Type" to "json",
                "X-Custom" to "ok",
            ),
        )
        assertEquals(mapOf("X-Custom" to "ok"), sanitized)
    }

    @Test
    fun sanitizeDropsInvalidNamesAndNewlineValues() {
        val sanitized = sanitizeHeaders(
            mapOf(
                "Bad Name" to "x",
                "X-Multi" to "a\nb",
                "X-Ok" to "fine",
            ),
        )
        assertEquals(mapOf("X-Ok" to "fine"), sanitized)
    }

    @Test
    fun headersToTextRoundTripsSorted() {
        val text = headersToText(mapOf("X-B" to "2", "X-A" to "1"))
        assertEquals("X-A: 1\nX-B: 2", text)
        val parsed = parseHeaders(text)
        assertEquals(mapOf("X-A" to "1", "X-B" to "2"), parsed.headers)
    }

    @Test
    fun openCodeHeadersOnlyCarriesSession() {
        assertEquals(
            mapOf("x-opencode-session" to "ses_abc123"),
            openCodeHeaders("abc123"),
        )
        assertTrue(newOpenCodeSessionId().isNotBlank())
        assertTrue(openCodeHeaders(newOpenCodeSessionId()).keys == setOf("x-opencode-session"))
    }

    @Test
    fun emptyTextIsEmptyMap() {
        val result = parseHeaders("   \n\n")
        assertNull(result.error)
        assertTrue(result.headers.isEmpty())
    }
}
