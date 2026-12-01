package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本地回调请求行纯解析：成功/缺 code/多 code/state 不符/path 不符；不联网。 */
class DeepSeekCallbackServerTest {

    private val expectedState = "state-abcdef0123456789"

    private fun line(query: String, method: String = "GET", path: String = "/oauth/callback"): String =
        "$method $path?$query HTTP/1.1"

    @Test
    fun acceptsValidCallback() {
        val result = parseCallbackRequest(
            line("code=abc123&state=$expectedState"),
            expectedState,
        )
        assertEquals(DeepSeekCallbackParse.Success("abc123"), result)
    }

    @Test
    fun decodesCodeValue() {
        assertEquals(
            DeepSeekCallbackParse.Success("a+b"),
            parseCallbackRequest(line("code=a%2Bb&state=$expectedState"), expectedState),
        )
    }

    @Test
    fun missingOrDuplicateCodeIsInvalid() {
        assertTrue(
            parseCallbackRequest(line("state=$expectedState"), expectedState)
                is DeepSeekCallbackParse.Invalid,
        )
        assertTrue(
            parseCallbackRequest(
                line("code=a&code=b&state=$expectedState"),
                expectedState,
            ) is DeepSeekCallbackParse.Invalid,
        )
    }

    @Test
    fun missingOrDuplicateStateIsInvalid() {
        assertTrue(
            parseCallbackRequest(line("code=abc"), expectedState)
                is DeepSeekCallbackParse.Invalid,
        )
        assertTrue(
            parseCallbackRequest(
                line("code=abc&state=$expectedState&state=$expectedState"),
                expectedState,
            ) is DeepSeekCallbackParse.Invalid,
        )
    }

    @Test
    fun mismatchedStateIsInvalid() {
        assertTrue(
            parseCallbackRequest(
                line("code=abc&state=state-ffffffffffffffff"),
                expectedState,
            ) is DeepSeekCallbackParse.Invalid,
        )
        assertTrue(
            parseCallbackRequest(line("code=abc&state=short"), expectedState)
                is DeepSeekCallbackParse.Invalid,
        )
    }

    @Test
    fun wrongPathOrMethodIsInvalid() {
        assertTrue(
            parseCallbackRequest(line("code=abc&state=$expectedState", path = "/wrong"), expectedState)
                is DeepSeekCallbackParse.Invalid,
        )
        assertTrue(
            parseCallbackRequest(line("code=abc&state=$expectedState", method = "POST"), expectedState)
                is DeepSeekCallbackParse.Invalid,
        )
    }

    @Test
    fun malformedRequestLineIsInvalid() {
        assertTrue(parseCallbackRequest("", expectedState) is DeepSeekCallbackParse.Invalid)
        assertTrue(parseCallbackRequest("garbage", expectedState) is DeepSeekCallbackParse.Invalid)
    }
}
