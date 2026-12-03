package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** publish() 的 aiError 合并规则：错误必须绑定题目，换题就清掉，不能串到下一题。 */
class ZhsExamTaskControllerTest {

    private fun prev(error: String?, question: String?) = AiErrorState(error, question)

    @Test
    fun newQuestionClearsPreviousReason() {
        // 换到新题（question 变了）时，即使本帧没有新原因，也要清掉上一题的原因，
        // 否则界面会把上一题的红字显示在当前题上。
        val merged = mergeAiError(emptyList(), null, "第二题", prev("模型响应超时", "第一题"))
        assertNull(merged.error)
        assertNull(merged.question)
    }

    @Test
    fun sameQuestionProgressKeepsReason() {
        // 同一题内的普通进度帧（question 为空或相同）要保留原因，让用户看到真实失败原因。
        val merged = mergeAiError(emptyList(), null, null, prev("模型响应超时", "第一题"))
        assertEquals(AiErrorState("模型响应超时", "第一题"), merged)
        val mergedSame = mergeAiError(emptyList(), null, "第一题", prev("模型响应超时", "第一题"))
        assertEquals(AiErrorState("模型响应超时", "第一题"), mergedSame)
    }

    @Test
    fun newErrorOverridesAndBindsQuestion() {
        assertEquals(
            AiErrorState("HTTP 500", "第二题"),
            mergeAiError(emptyList(), "HTTP 500", "第二题", prev("模型响应超时", "第一题")),
        )
    }

    @Test
    fun choiceClearsReasonAndQuestion() {
        // 本题拿到选择后错误与所属题一起清空，让成功状态盖掉旧原因。
        assertEquals(
            AiErrorState(null, null),
            mergeAiError(listOf("甲"), "HTTP 500", "第二题", prev("模型响应超时", "第一题")),
        )
    }

    @Test
    fun noPreviousReasonStaysNull() {
        assertEquals(
            AiErrorState(null, null),
            mergeAiError(emptyList(), null, null, AiErrorState(null, null)),
        )
    }
}
