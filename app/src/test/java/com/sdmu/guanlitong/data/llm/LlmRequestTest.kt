package com.sdmu.guanlitong.data.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 三种格式的请求体结构（含文本与图片）；纯函数断言，不联网、不打印密钥。 */
class LlmRequestTest {

    private val image = LlmImage(mimeType = "image/png", base64 = "AAAA")

    private fun request(format: LlmApiFormat): LlmRequest = LlmRequest(
        format = format,
        baseUrl = "https://api.example.com/v1/",
        apiKey = "sk-test-0000",
        model = "test-model",
        messages = listOf(
            LlmMessage(role = "user", text = "描述这张图", images = listOf(image)),
        ),
        system = "你是助手",
        temperature = 0.2,
        maxTokens = 100,
    )

    @Test
    fun chatCompletionsUsesContentArrayWithDataUrl() {
        val body = JSONObject(LlmRequestBodies.buildJson(request(LlmApiFormat.CHAT_COMPLETIONS)))
        assertEquals("test-model", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals(0.2, body.getDouble("temperature"), 0.0001)
        assertEquals(100, body.getInt("max_tokens"))

        val messages = body.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("你是助手", messages.getJSONObject(0).getString("content"))

        val user = messages.getJSONObject(1)
        assertEquals("user", user.getString("role"))
        val content = user.getJSONArray("content")
        assertEquals("text", content.getJSONObject(0).getString("type"))
        assertEquals("描述这张图", content.getJSONObject(0).getString("text"))
        assertEquals("image_url", content.getJSONObject(1).getString("type"))
        assertEquals(
            "data:image/png;base64,AAAA",
            content.getJSONObject(1).getJSONObject("image_url").getString("url"),
        )
        assertFalse("请求体不得包含 Key", body.toString().contains("sk-test-0000"))
    }

    @Test
    fun responsesUsesInputArrayAndInstructions() {
        val body = JSONObject(LlmRequestBodies.buildJson(request(LlmApiFormat.RESPONSES)))
        assertEquals("test-model", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals("你是助手", body.getString("instructions"))
        assertEquals(100, body.getInt("max_output_tokens"))
        assertFalse(body.has("max_tokens"))

        val content = body.getJSONArray("input")
            .getJSONObject(0)
            .getJSONArray("content")
        assertEquals("input_text", content.getJSONObject(0).getString("type"))
        assertEquals("描述这张图", content.getJSONObject(0).getString("text"))
        assertEquals("input_image", content.getJSONObject(1).getString("type"))
        assertEquals("data:image/png;base64,AAAA", content.getJSONObject(1).getString("image_url"))
        assertFalse(body.toString().contains("sk-test-0000"))
    }

    @Test
    fun anthropicSeparatesSystemAndUsesBase64Source() {
        val body = JSONObject(LlmRequestBodies.buildJson(request(LlmApiFormat.ANTHROPIC)))
        assertEquals("test-model", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals("你是助手", body.getString("system"))
        assertEquals(100, body.getInt("max_tokens"))

        val content = body.getJSONArray("messages")
            .getJSONObject(0)
            .getJSONArray("content")
        assertEquals("text", content.getJSONObject(0).getString("type"))
        val source = content.getJSONObject(1).getJSONObject("source")
        assertEquals("base64", source.getString("type"))
        assertEquals("image/png", source.getString("media_type"))
        assertEquals("AAAA", source.getString("data"))
        assertFalse(body.toString().contains("sk-test-0000"))
    }

    @Test
    fun anthropicDefaultsMaxTokensAndAutoFallsBackToChat() {
        val bare = LlmRequest(
            format = LlmApiFormat.ANTHROPIC,
            baseUrl = "https://api.example.com/v1",
            apiKey = "sk-test-0000",
            model = "claude-test",
            messages = listOf(LlmMessage(role = "user", text = "hi")),
        )
        assertEquals(1024, JSONObject(LlmRequestBodies.buildJson(bare)).getInt("max_tokens"))

        val auto = JSONObject(LlmRequestBodies.buildJson(request(LlmApiFormat.AUTO)))
        assertTrue("AUTO 按 Chat Completions 构造", auto.has("messages"))
        assertFalse(auto.has("input"))
    }

    @Test
    fun endpointsJoinBaseUrlWithoutDoubleSlash() {
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            LlmRequestBodies.endpointOf(request(LlmApiFormat.CHAT_COMPLETIONS)),
        )
        assertEquals(
            "https://api.example.com/v1/responses",
            LlmRequestBodies.endpointOf(request(LlmApiFormat.RESPONSES)),
        )
        assertEquals(
            "https://api.example.com/v1/messages",
            LlmRequestBodies.endpointOf(request(LlmApiFormat.ANTHROPIC)),
        )
    }

    @Test
    fun authTokenPrefersOfficialAccountHeader() {
        val official = request(LlmApiFormat.CHAT_COMPLETIONS).copy(
            authToken = "fake-account-token",
        )
        assertEquals(
            LlmRequestBodies.LlmAuthHeader("x-dsh-auth-token", "fake-account-token"),
            LlmRequestBodies.authHeader(official),
        )
        assertEquals(
            "Authorization",
            LlmRequestBodies.authHeader(request(LlmApiFormat.CHAT_COMPLETIONS)).name,
        )
        assertEquals(
            "x-api-key",
            LlmRequestBodies.authHeader(request(LlmApiFormat.ANTHROPIC)).name,
        )
    }

    // ── stream_options 与取消思考 ─────────────────────────────

    @Test
    fun chatAsksForUsageInStreamForDeepSeek() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.CHAT_COMPLETIONS).copy(providerId = LlmProviders.DEEPSEEK_ID),
            ),
        )
        assertTrue(body.getJSONObject("stream_options").getBoolean("include_usage"))
    }

    @Test
    fun unknownCustomProviderDoesNotGetStreamOptions() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.CHAT_COMPLETIONS).copy(providerId = LlmProviders.CUSTOM_ID),
            ),
        )
        assertFalse("自定义厂商可能不认该字段，不能默认加上", body.has("stream_options"))
    }

    @Test
    fun disableReasoningUsesDeepSeekThinkingDisabled() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.CHAT_COMPLETIONS).copy(
                    providerId = LlmProviders.DEEPSEEK_ID,
                    disableReasoning = true,
                ),
            ),
        )
        assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
    }

    @Test
    fun disableReasoningDetectsDeepSeekByBaseUrlToo() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.CHAT_COMPLETIONS).copy(
                    providerId = LlmProviders.CUSTOM_ID,
                    baseUrl = "https://api.deepseek.com/v1",
                    disableReasoning = true,
                ),
            ),
        )
        assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
    }

    @Test
    fun disableReasoningUsesReasoningEffortForOpenCodeGo() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.CHAT_COMPLETIONS).copy(
                    providerId = LlmProviders.OPENCODE_GO_ID,
                    disableReasoning = true,
                ),
            ),
        )
        assertEquals("none", body.getString("reasoning_effort"))
        assertFalse(body.has("thinking"))
    }

    @Test
    fun disableReasoningIsOmittedForUnknownCustomProvider() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.CHAT_COMPLETIONS).copy(
                    providerId = LlmProviders.CUSTOM_ID,
                    disableReasoning = true,
                ),
            ),
        )
        assertFalse("未知厂商不加可能 400 的字段", body.has("thinking"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun responsesDisableReasoningUsesMinimalEffort() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.RESPONSES).copy(disableReasoning = true),
            ),
        )
        assertEquals("minimal", body.getJSONObject("reasoning").getString("effort"))
    }

    @Test
    fun anthropicIgnoresDisableReasoning() {
        val body = JSONObject(
            LlmRequestBodies.buildJson(
                request(LlmApiFormat.ANTHROPIC).copy(disableReasoning = true),
            ),
        )
        assertFalse(body.has("thinking"))
        assertFalse(body.has("reasoning"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun defaultRequestAddsNoReasoningFields() {
        val body = JSONObject(LlmRequestBodies.buildJson(request(LlmApiFormat.CHAT_COMPLETIONS)))
        assertFalse(body.has("thinking"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun plainTextMessageStaysAStringForChat() {
        val plain = request(LlmApiFormat.CHAT_COMPLETIONS).copy(
            messages = listOf(LlmMessage(role = "user", text = "纯文本")),
        )
        val user = JSONObject(LlmRequestBodies.buildJson(plain))
            .getJSONArray("messages")
            .getJSONObject(1)
        assertEquals("纯文本", user.getString("content"))
    }
}
