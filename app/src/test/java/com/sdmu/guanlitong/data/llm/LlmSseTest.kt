package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 三种格式的 SSE 纯解析：只喂虚构 JSON，不联网、不使用真实密钥。 */
class LlmSseTest {

    @Test
    fun chatCompletionsReadsDeltaAndFinish() {
        val delta = LlmSse.parseEvent(
            LlmApiFormat.CHAT_COMPLETIONS,
            null,
            """{"choices":[{"delta":{"content":"你好"},"finish_reason":null}]}""",
        )
        assertEquals(LlmStreamEvent.TextDelta("你好"), delta)

        val finish = LlmSse.parseEvent(
            LlmApiFormat.CHAT_COMPLETIONS,
            null,
            """{"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":3,"completion_tokens":5}}""",
        )
        assertEquals(
            LlmStreamEvent.Completed("stop", LlmUsage(inputTokens = 3, outputTokens = 5)),
            finish,
        )
    }

    @Test
    fun chatUsageOnlyFinalChunkCompletesWithUsage() {
        // stream_options.include_usage 的最后一帧 choices 为空，只带 usage。
        assertEquals(
            LlmStreamEvent.Completed(
                stopReason = null,
                usage = LlmUsage(inputTokens = 9, outputTokens = 12),
            ),
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[],"usage":{"prompt_tokens":9,"completion_tokens":12}}""",
            ),
        )
        assertNull(
            "空 choices 且无 usage 不产生事件",
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[]}""",
            ),
        )
    }

    @Test
    fun chatKeepaliveAndEmptyDeltaAreIgnored() {
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"role":"assistant"},"finish_reason":null}]}""",
            ),
        )
    }

    @Test
    fun nullOrMissingContentNeverBecomesText() {
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"content":null},"finish_reason":null}]}""",
            ),
        )
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"content":"null"},"finish_reason":null}]}""",
            ),
        )
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{},"finish_reason":null}]}""",
            ),
        )
    }

    @Test
    fun responsesAndAnthropicNullTextAreIgnored() {
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.RESPONSES,
                null,
                """{"type":"response.output_text.delta","delta":null}""",
            ),
        )
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.RESPONSES,
                null,
                """{"type":"response.output_text.delta","delta":"null"}""",
            ),
        )
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.ANTHROPIC,
                "content_block_delta",
                """{"type":"content_block_delta","delta":{"type":"text_delta","text":null}}""",
            ),
        )
        assertNull(
            LlmSse.parseEvent(
                LlmApiFormat.ANTHROPIC,
                "content_block_delta",
                """{"type":"content_block_delta","delta":{"type":"text_delta","text":"null"}}""",
            ),
        )
    }

    @Test
    fun responsesReadsOutputDeltaAndCompletion() {
        val delta = LlmSse.parseEvent(
            LlmApiFormat.RESPONSES,
            null,
            """{"type":"response.output_text.delta","delta":"世界"}""",
        )
        assertEquals(LlmStreamEvent.TextDelta("世界"), delta)

        val completed = LlmSse.parseEvent(
            LlmApiFormat.RESPONSES,
            null,
            """{"type":"response.completed","response":{"stop_reason":"end_turn","usage":{"input_tokens":7,"output_tokens":9}}}""",
        )
        assertEquals(
            LlmStreamEvent.Completed("end_turn", LlmUsage(inputTokens = 7, outputTokens = 9)),
            completed,
        )
    }

    @Test
    fun responsesFailureCarriesMessage() {
        val failed = LlmSse.parseEvent(
            LlmApiFormat.RESPONSES,
            null,
            """{"type":"response.failed","error":{"message":"模型不可用"}}""",
        )
        assertEquals(LlmStreamEvent.Failed("模型不可用"), failed)
    }

    @Test
    fun anthropicReadsTextDeltaAndMessageDelta() {
        val delta = LlmSse.parseEvent(
            LlmApiFormat.ANTHROPIC,
            "content_block_delta",
            """{"type":"content_block_delta","delta":{"type":"text_delta","text":"嗨"}}""",
        )
        assertEquals(LlmStreamEvent.TextDelta("嗨"), delta)

        val stop = LlmSse.parseEvent(
            LlmApiFormat.ANTHROPIC,
            "message_delta",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":11}}""",
        )
        assertEquals(LlmStreamEvent.Completed("end_turn", LlmUsage(outputTokens = 11)), stop)
    }

    @Test
    fun anthropicMessageStopCompletesAndErrorFails() {
        assertEquals(
            LlmStreamEvent.Completed(stopReason = null),
            LlmSse.parseEvent(LlmApiFormat.ANTHROPIC, "message_stop", """{"type":"message_stop"}"""),
        )
        assertEquals(
            LlmStreamEvent.Failed("超载"),
            LlmSse.parseEvent(
                LlmApiFormat.ANTHROPIC,
                "error",
                """{"type":"error","error":{"message":"超载"}}""",
            ),
        )
    }

    @Test
    fun doneAndGarbageAreHandled() {
        assertEquals(
            LlmStreamEvent.Completed(stopReason = "done"),
            LlmSse.parseEvent(LlmApiFormat.CHAT_COMPLETIONS, null, "[DONE]"),
        )
        assertNull("非 JSON 行不抛异常", LlmSse.parseEvent(LlmApiFormat.CHAT_COMPLETIONS, null, "not-json"))
        assertNull("空数据不产生事件", LlmSse.parseEvent(LlmApiFormat.ANTHROPIC, null, "   "))
    }

    // ── 思考增量（ReasoningDelta） ────────────────────────────────

    @Test
    fun chatReasoningContentBecomesReasoningDelta() {
        assertEquals(
            LlmStreamEvent.ReasoningDelta("先想一想"),
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"reasoning_content":"先想一想"},"finish_reason":null}]}""",
            ),
        )
        // 兼容 delta.reasoning 字段。
        assertEquals(
            LlmStreamEvent.ReasoningDelta("兼容"),
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"reasoning":"兼容"},"finish_reason":null}]}""",
            ),
        )
    }

    @Test
    fun chatNullOrMissingReasoningIsIgnored() {
        assertNull(
            "reasoning_content 为 JSON null 不发事件",
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"reasoning_content":null},"finish_reason":null}]}""",
            ),
        )
        assertNull(
            "reasoning_content 为字符串 null 不发事件",
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"reasoning_content":"null"},"finish_reason":null}]}""",
            ),
        )
        assertNull(
            "缺失 reasoning_content 不发事件",
            LlmSse.parseEvent(
                LlmApiFormat.CHAT_COMPLETIONS,
                null,
                """{"choices":[{"delta":{"role":"assistant"},"finish_reason":null}]}""",
            ),
        )
    }

    @Test
    fun chatReasoningAndContentSameFrameAreNotMixed() {
        // 同帧同时出现时，先思考后正文，各自独立成事件，不混进彼此。
        val events = LlmSse.parseEvents(
            LlmApiFormat.CHAT_COMPLETIONS,
            null,
            """{"choices":[{"delta":{"reasoning_content":"想","content":"答"},"finish_reason":null}]}""",
        )
        assertEquals(
            listOf(
                LlmStreamEvent.ReasoningDelta("想"),
                LlmStreamEvent.TextDelta("答"),
            ),
            events,
        )
    }

    @Test
    fun chatNullReasoningStillEmitsContent() {
        val events = LlmSse.parseEvents(
            LlmApiFormat.CHAT_COMPLETIONS,
            null,
            """{"choices":[{"delta":{"reasoning_content":null,"content":"正文"},"finish_reason":null}]}""",
        )
        assertEquals(listOf(LlmStreamEvent.TextDelta("正文")), events)
    }

    @Test
    fun responsesReasoningSummaryBecomesReasoningDelta() {
        assertEquals(
            LlmStreamEvent.ReasoningDelta("摘要"),
            LlmSse.parseEvent(
                LlmApiFormat.RESPONSES,
                null,
                """{"type":"response.reasoning_summary_text.delta","delta":"摘要"}""",
            ),
        )
        assertEquals(
            LlmStreamEvent.ReasoningDelta("推理正文"),
            LlmSse.parseEvent(
                LlmApiFormat.RESPONSES,
                null,
                """{"type":"response.reasoning_text.delta","delta":"推理正文"}""",
            ),
        )
        assertNull(
            "reasoning 增量为字符串 null 不发事件",
            LlmSse.parseEvent(
                LlmApiFormat.RESPONSES,
                null,
                """{"type":"response.reasoning_summary_text.delta","delta":"null"}""",
            ),
        )
    }

    @Test
    fun anthropicThinkingDeltaBecomesReasoningDelta() {
        assertEquals(
            LlmStreamEvent.ReasoningDelta("推理"),
            LlmSse.parseEvent(
                LlmApiFormat.ANTHROPIC,
                "content_block_delta",
                """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"推理"}}""",
            ),
        )
        assertNull(
            "thinking 为字符串 null 不发事件",
            LlmSse.parseEvent(
                LlmApiFormat.ANTHROPIC,
                "content_block_delta",
                """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"null"}}""",
            ),
        )
    }
}
