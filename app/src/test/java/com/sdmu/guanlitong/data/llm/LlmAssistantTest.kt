package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** LlmAssistant 的纯选择与聚合逻辑；不联网、不依赖 Android、不使用真实 Key。 */
class LlmAssistantTest {

    private fun config(
        id: String,
        model: String = "model-$id",
        baseUrl: String = "https://api.example.com/v1",
        masked: String = "••••0000",
    ): LlmConfig = LlmConfig(
        id = id,
        providerId = LlmProviders.CUSTOM_ID,
        name = id,
        baseUrl = baseUrl,
        model = model,
        apiKeyMasked = masked,
    )

    @Test
    fun defaultsToFirstUsableConfigInSavedOrder() {
        val configs = listOf(
            config("no-key", masked = ""),
            config("first"),
            config("second"),
        )
        assertEquals("first", LlmAssistant.pickConfig(configs)?.id)
    }

    @Test
    fun explicitConfigIdWinsWhenUsable() {
        val configs = listOf(config("first"), config("second"))
        assertEquals("second", LlmAssistant.pickConfig(configs, "second")?.id)
    }

    @Test
    fun selectedConfigIsPreferredOverSavedOrder() {
        val configs = listOf(config("first"), config("second"))
        assertEquals("second", LlmAssistant.pickConfig(configs, null, "second")?.id)
    }

    @Test
    fun explicitIdWinsOverSelected() {
        val configs = listOf(config("first"), config("second"))
        assertEquals(
            "first",
            LlmAssistant.pickConfig(configs, configId = "first", selectedId = "second")?.id,
        )
    }

    @Test
    fun unusableSelectedFallsBackToFirstUsable() {
        val configs = listOf(
            config("first"),
            config("no-key", masked = ""),
            config("second"),
        )
        assertEquals("first", LlmAssistant.pickConfig(configs, null, "no-key")?.id)
        assertEquals("first", LlmAssistant.pickConfig(configs, null, "missing")?.id)
    }

    @Test
    fun allUnusableEvenWithSelectedReturnsNull() {
        val configs = listOf(
            config("no-key", masked = ""),
            config("no-url", baseUrl = ""),
        )
        assertNull(LlmAssistant.pickConfig(configs, null, "no-key"))
        assertNull(LlmAssistant.pickConfig(configs, null, "no-url"))
    }

    @Test
    fun unusableOrUnknownIdFallsBackToFirstUsable() {
        val configs = listOf(
            config("first"),
            config("no-key", masked = ""),
            config("second"),
        )
        assertEquals("first", LlmAssistant.pickConfig(configs, "no-key")?.id)
        assertEquals("first", LlmAssistant.pickConfig(configs, "missing")?.id)
    }

    @Test
    fun allUnusableReturnsNull() {
        val configs = listOf(
            config("no-key", masked = ""),
            config("no-url", baseUrl = ""),
            config("no-model", model = ""),
        )
        assertNull(LlmAssistant.pickConfig(configs))
        assertTrue(LlmAssistant.usableConfigs(configs).isEmpty())
    }

    @Test
    fun textDeltasAreAggregatedWithUsage() {
        val usage = LlmUsage(inputTokens = 3, outputTokens = 5)
        val result = LlmAssistant.collectText(
            listOf(
                LlmStreamEvent.TextDelta("你"),
                LlmStreamEvent.TextDelta("好"),
                LlmStreamEvent.Completed("stop", usage),
            ),
        )
        assertTrue(result is LlmAssistantResult.Success)
        result as LlmAssistantResult.Success
        assertEquals("你好", result.text)
        assertEquals(usage, result.usage)
    }

    @Test
    fun failedEventMapsToFailure() {
        val result = LlmAssistant.collectText(listOf(LlmStreamEvent.Failed("请求失败（HTTP 500）")))
        assertEquals(
            LlmAssistantResult.Failure("请求失败（HTTP 500）", needsSetup = false),
            result,
        )
        assertFalse((result as LlmAssistantResult.Failure).needsSetup)
    }

    @Test
    fun noConfigFailureCarriesNeedsSetup() {
        val result = LlmAssistant.collectText(
            listOf(LlmStreamEvent.Failed(LlmAssistant.NO_CONFIG_MESSAGE)),
        )
        assertTrue(result is LlmAssistantResult.Failure)
        assertTrue((result as LlmAssistantResult.Failure).needsSetup)
        assertEquals(LlmAssistant.NO_CONFIG_MESSAGE, result.message)
    }

    @Test
    fun emptyTextWithoutFailureIsSuccess() {
        val result = LlmAssistant.collectText(
            listOf(LlmStreamEvent.Completed(stopReason = null)),
        )
        assertEquals(LlmAssistantResult.Success("", null), result)
    }

    @Test
    fun emptyEventsAreSuccessWithEmptyText() {
        assertEquals(LlmAssistantResult.Success("", null), LlmAssistant.collectText(emptyList()))
    }
}
