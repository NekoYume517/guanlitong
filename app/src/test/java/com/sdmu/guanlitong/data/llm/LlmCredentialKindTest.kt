package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 凭据类型序列化回退与官方账号配置识别；纯 JVM。 */
class LlmCredentialKindTest {

    @Test
    fun fromIdRoundTripsAndFallsBackToApiKey() {
        assertEquals(
            LlmCredentialKind.DEEPSEEK_ACCOUNT,
            LlmCredentialKind.fromId("deepseek_account"),
        )
        assertEquals(LlmCredentialKind.API_KEY, LlmCredentialKind.fromId("api_key"))
        assertEquals(LlmCredentialKind.API_KEY, LlmCredentialKind.fromId(null))
        assertEquals(LlmCredentialKind.API_KEY, LlmCredentialKind.fromId("unknown"))
    }

    @Test
    fun configDefaultsToApiKey() {
        val config = LlmConfig(
            id = "id",
            providerId = LlmProviders.CUSTOM_ID,
            name = "x",
            baseUrl = "https://example.com/v1",
            model = "m",
            apiKeyMasked = "••••0000",
        )
        assertEquals(LlmCredentialKind.API_KEY, config.credentialKind)
        assertFalse(config.isDeepSeekAccount)
    }

    @Test
    fun accountConfigIsRecognizedByKindOrProvider() {
        val byKind = LlmConfig(
            id = "a",
            providerId = LlmProviders.CUSTOM_ID,
            name = "a",
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-flash",
            apiKeyMasked = "••••0000",
            credentialKind = LlmCredentialKind.DEEPSEEK_ACCOUNT,
        )
        val byProvider = byKind.copy(
            providerId = LlmProviders.DEEPSEEK_ACCOUNT_ID,
            credentialKind = LlmCredentialKind.API_KEY,
        )
        assertTrue(byKind.isDeepSeekAccount)
        assertTrue(byProvider.isDeepSeekAccount)
        assertEquals("D", byProvider.initial)
        assertEquals("a", byProvider.displayName)
        assertEquals("官方账号", byProvider.copy(name = "").displayName)
    }
}
