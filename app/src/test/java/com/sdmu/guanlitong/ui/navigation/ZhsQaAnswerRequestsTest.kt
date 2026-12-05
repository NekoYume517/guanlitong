package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.zhs.ZhsQuestion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

class ZhsQaAnswerRequestsTest {

    @Before
    fun reset() = ZhsQaAnswerRequests.clear()

    @After
    fun cleanUp() = ZhsQaAnswerRequests.clear()

    private fun question(id: String, content: String = "问题 $id") =
        ZhsQuestion(id = id, content = content, answerCount = 0, time = "")

    @Test
    fun peekReadsBackByQuestionId() {
        // 回归：详情页只知道 questionId，暂存必须按它存取，不能返回随机句柄。
        val question = question("q-1")
        ZhsQaAnswerRequests.put(question)
        assertSame(question, ZhsQaAnswerRequests.peek("q-1"))
        assertNull(ZhsQaAnswerRequests.peek("q-2"))
    }

    @Test
    fun repeatedPeekKeepsTheQuestion() {
        val question = question("q-1")
        ZhsQaAnswerRequests.put(question)
        ZhsQaAnswerRequests.peek("q-1")
        assertSame(question, ZhsQaAnswerRequests.peek("q-1"))
    }

    @Test
    fun puttingSameIdAgainReplacesOlderCopy() {
        ZhsQaAnswerRequests.put(question("q-1"))
        val newer = question("q-1", content = "改过的问题")
        ZhsQaAnswerRequests.put(newer)
        assertSame(newer, ZhsQaAnswerRequests.peek("q-1"))
    }

    @Test
    fun evictsLeastRecentlyUsedBeyondCap() {
        repeat(ZhsQaAnswerRequests.MAX_ENTRIES + 10) { index ->
            ZhsQaAnswerRequests.put(question("q-$index"))
        }
        assertNull(ZhsQaAnswerRequests.peek("q-0"))
        assertEquals("问题 q-${ZhsQaAnswerRequests.MAX_ENTRIES + 9}",
            ZhsQaAnswerRequests.peek("q-${ZhsQaAnswerRequests.MAX_ENTRIES + 9}")?.content)
    }

    @Test
    fun removeDropsOnlyThatQuestion() {
        ZhsQaAnswerRequests.put(question("q-1"))
        ZhsQaAnswerRequests.put(question("q-2"))
        ZhsQaAnswerRequests.remove("q-1")
        assertNull(ZhsQaAnswerRequests.peek("q-1"))
        assertEquals("问题 q-2", ZhsQaAnswerRequests.peek("q-2")?.content)
    }
}
