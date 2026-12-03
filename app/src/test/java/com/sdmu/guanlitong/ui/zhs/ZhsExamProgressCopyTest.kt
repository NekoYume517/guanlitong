package com.sdmu.guanlitong.ui.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI 卡片的兜底文案：请求中显示「正在请求模型…」，有原因显示原因，且错误不能串题。 */
class ZhsExamProgressCopyTest {

    @Test
    fun requestingShowsProgressCopyInsteadOfNeutral() {
        assertEquals("正在请求模型…", aiPendingText(null, requesting = true))
    }

    @Test
    fun errorShowsRealReasonEvenWhileRequesting() {
        // 只传原因（题目默认都为空）时仍显示原因，避免瞬间丢因。
        assertEquals("AI 请求失败：模型响应超时，已转随机", aiPendingText("模型响应超时", requesting = true))
    }

    @Test
    fun noRequestShowsNeutralFallback() {
        assertEquals("AI 未给出可用答案，已转随机", aiPendingText(null, requesting = false))
    }

    @Test
    fun currentQuestionErrorIsShown() {
        assertEquals(
            "AI 请求失败：模型响应超时，已转随机",
            aiPendingText("模型响应超时", requesting = true, errorQuestion = "第二题", currentQuestion = "第二题"),
        )
    }

    @Test
    fun previousQuestionErrorIsNotShownOnCurrentQuestion() {
        // 关键回归：上一题的错误不能显示在当前题上，请求中退回「正在请求模型…」。
        assertEquals(
            "正在请求模型…",
            aiPendingText("模型响应超时", requesting = true, errorQuestion = "第一题", currentQuestion = "第二题"),
        )
        // 没在请求时显示中性兜底，而不是上一题的错误。
        assertEquals(
            "AI 未给出可用答案，已转随机",
            aiPendingText("模型响应超时", requesting = false, errorQuestion = "第一题", currentQuestion = "第二题"),
        )
    }

    @Test
    fun requestingIsDetectedFromProgressMessage() {
        assertTrue(aiRequesting("问模型：第一题"))
        assertTrue(aiRequesting("模型输出中…"))
        assertFalse(aiRequesting("本轮 1 / 2 题"))
        assertFalse(aiRequesting("准备中"))
    }
}
