package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 固定 128K 上下文与图片能力合并规则；纯 JVM，不联网。 */
class LlmModelCatalogTest {

    @Test
    fun contextIsAlways128KRegardlessOfModel() {
        val ids = listOf("gpt-4o-mini", "gpt-4.1", "claude-3-5-sonnet", "deepseek-flash", "some-new-model")
        ids.forEach { id ->
            val info = LlmModelCatalog.infer(id, LlmProviders.CUSTOM_ID)
            assertEquals("$id 的上下文固定 128K", 128_000, info.contextWindow)
        }
        assertEquals(128_000, LlmModelCatalog.DEFAULT_CONTEXT_WINDOW)
    }

    @Test
    fun knownFamiliesKeepVisionCapability() {
        assertTrue(LlmModelCatalog.infer("gpt-4o-mini", LlmProviders.CUSTOM_ID).supportsVision)
        assertTrue(LlmModelCatalog.infer("gpt-4.1", LlmProviders.CUSTOM_ID).supportsVision)
        assertTrue(LlmModelCatalog.infer("claude-3-5-sonnet", LlmProviders.CUSTOM_ID).supportsVision)
    }

    @Test
    fun onlyDeepSeekFlashIsKnownToSupportImages() {
        assertTrue(
            "deepseek-flash 实测可接收 image_url",
            LlmModelCatalog.infer("deepseek-flash", LlmProviders.DEEPSEEK_ID).supportsVision,
        )
        assertFalse(
            LlmModelCatalog.infer("deepseek-chat", LlmProviders.DEEPSEEK_ID).supportsVision,
        )
        assertFalse(
            LlmModelCatalog.infer("deepseek-v4-pro", LlmProviders.DEEPSEEK_ID).supportsVision,
        )
    }

    @Test
    fun unknownModelKeepsNoVision() {
        val info = LlmModelCatalog.infer("some-new-model", LlmProviders.CUSTOM_ID)
        assertEquals("some-new-model", info.id)
        assertEquals("some-new-model", info.displayName)
        assertEquals(128_000, info.contextWindow)
        assertFalse("未知模型不默认识别图片", info.supportsVision)
    }

    @Test
    fun apiModalitiesWinEvenWhenKnownTableDisagrees() {
        val vision = LlmModelCatalog.infer(
            modelId = "deepseek-chat",
            providerId = LlmProviders.DEEPSEEK_ID,
            apiInputModalities = listOf("text", "image"),
        )
        assertTrue("厂商明确返回 image 时优先", vision.supportsVision)

        val textOnly = LlmModelCatalog.infer(
            modelId = "claude-3-5-sonnet",
            providerId = LlmProviders.CUSTOM_ID,
            apiInputModalities = listOf("text"),
        )
        assertFalse("厂商明确只给 text 时不保留已知图片能力", textOnly.supportsVision)
    }

    @Test
    fun emptyModalitiesMeansExplicitlyNoImage() {
        val info = LlmModelCatalog.infer(
            modelId = "gpt-4o",
            providerId = LlmProviders.CUSTOM_ID,
            apiInputModalities = emptyList(),
        )
        assertFalse(info.supportsVision)
    }

    @Test
    fun contextShortFormatsCompactly() {
        assertEquals("128K", LlmModelCatalog.contextShort(128_000))
        assertEquals("1M", LlmModelCatalog.contextShort(1_000_000))
        assertEquals("12345", LlmModelCatalog.contextShort(12_345))
        assertNull(LlmModelCatalog.contextShort(null))
        assertNull(LlmModelCatalog.contextShort(0))
    }
}
