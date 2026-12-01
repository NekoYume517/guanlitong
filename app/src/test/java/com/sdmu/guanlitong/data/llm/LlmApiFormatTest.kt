package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Test

/** 格式枚举的持久化 id 与容错回退；不依赖 Android、不联网。 */
class LlmApiFormatTest {

    @Test
    fun idsRoundTrip() {
        assertEquals(LlmApiFormat.AUTO, LlmApiFormat.fromId("auto"))
        assertEquals(LlmApiFormat.CHAT_COMPLETIONS, LlmApiFormat.fromId("chat_completions"))
        assertEquals(LlmApiFormat.RESPONSES, LlmApiFormat.fromId("responses"))
        assertEquals(LlmApiFormat.ANTHROPIC, LlmApiFormat.fromId("anthropic"))
        LlmApiFormat.entries.forEach { format ->
            assertEquals("id 必须可往返", format, LlmApiFormat.fromId(format.id))
        }
    }

    @Test
    fun unknownAndMissingFallBackToAuto() {
        assertEquals(LlmApiFormat.AUTO, LlmApiFormat.fromId(null))
        assertEquals(LlmApiFormat.AUTO, LlmApiFormat.fromId(""))
        assertEquals(LlmApiFormat.AUTO, LlmApiFormat.fromId("gemini"))
    }

    @Test
    fun idsAndDisplayNamesAreStable() {
        assertEquals("auto", LlmApiFormat.AUTO.id)
        assertEquals("chat_completions", LlmApiFormat.CHAT_COMPLETIONS.id)
        assertEquals("responses", LlmApiFormat.RESPONSES.id)
        assertEquals("anthropic", LlmApiFormat.ANTHROPIC.id)
        assertEquals("自动探测", LlmApiFormat.AUTO.displayName)
        assertEquals(4, LlmApiFormat.entries.size)
    }
}
