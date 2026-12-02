package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 作业考试解析与刷题记忆：字段缺失要能兜底，选项在每轮重排时按文本复用答案。
 */
class ZhsExamParserTest {

    @Test
    fun parsesListWithPendingAndSubmitted() {
        val body = """
            {"rt":{"studentHomeworkList":[
              {"id":"abc","examId":"xy","examName":"第一章单元测试","cpOrderNumber":"第一章",
               "score":"60","state":4,"backNum":3,"totalScore":"100"},
              {"id":"def","examId":"zz","examName":"第二章单元测试","cpOrderNumber":"第二章",
               "score":null,"state":5,"totalScore":"100"}
            ]}}
        """.trimIndent()
        val items = ZhsExamParser.parseList(body, pending = false)
        assertEquals(2, items.size)
        assertEquals(60, items[0].score)
        assertTrue(items[0].submitted)
        assertEquals("第一章", items[0].chapter)
        assertFalse(items[1].submitted)
        assertTrue(items[1].inProgress)
    }

    @Test
    fun dropsRowsWithoutStableIds() {
        val body = """
            {"rt":{"studentHomeworkList":[
              {"examName":"没有 id 的卷子"},
              {"id":"ok","examId":"e","examName":"正常卷"}
            ]}}
        """.trimIndent()
        val items = ZhsExamParser.parseList(body, pending = true)
        assertEquals(1, items.size)
        assertEquals("ok", items[0].id)
    }

    @Test
    fun parsesPaperQuestionsAndOptions() {
        val body = """
            {"rt":{"examBase":{"name":"第四章单元测试","toChapter":"第四章","totalScore":"100",
              "workExamParts":[{"questionDtos":[
                {"eid":"Q1==","name":"<p>题干一</p>","questionType":{"id":2},
                 "questionOptions":[{"id":"11","content":"A 选项"},{"id":"12","content":"B 选项"}]},
                {"eid":"Q2==","name":"<p>题干二</p>","questionType":{"id":14},
                 "questionOptions":[{"id":"21","content":"对"},{"id":"22","content":"错"}]}
              ]}]}}}
        """.trimIndent()
        val paper = ZhsExamParser.parsePaper(body, "stu", "exam")
        assertEquals(2, paper.questions.size)
        assertEquals("题干一", paper.questions[0].plainTitle)
        assertTrue(paper.questions[0].multiSelect)
        assertEquals("Q2==", paper.questions[1].eid)
        assertEquals(ZhsExamQuestion.TYPE_JUDGE, paper.questions[1].typeId)
    }

    @Test
    fun parsesStoredAnswersAndMarks() {
        val stored = """{"rt":{"Q1==":{"answer":"11,12"},"Q2==":{"answer":""}}}"""
        val answers = ZhsExamParser.parseStoredAnswers(stored)
        assertEquals(listOf("11", "12"), answers["Q1=="])
        assertEquals(emptyList<String>(), answers["Q2=="])

        val marks = """{"rt":{"9001":{"score":"10"},"9002":{"score":"0"}}}"""
        val parsed = ZhsExamParser.parseMarks(marks)
        assertTrue(parsed["9001"]!!.correct)
        assertFalse(parsed["9002"]!!.correct)
    }

    @Test
    fun submitScoreReadsFailureMessage() {
        val repeated = """{"rt":{"msg":"不能重复提交","statu":"-1","score":"80"}}"""
        val error = runCatching { ZhsExamParser.parseSubmitScore(repeated) }.exceptionOrNull()
        assertTrue(error is ZhsException)
        val ok = ZhsExamParser.parseSubmitScore("""{"rt":{"msg":"提交成功","statu":"0","score":"100"}}""")
        assertEquals(100, ok)
    }
}

/** 刷题记忆：对题按文本记，错题组合用于下一轮避开。 */
class ZhsExamMemoryTest {

    @Test
    fun remembersCorrectAndWrongCombos() {
        var memory = ZhsExamMemory()
        memory = memory.rememberCorrect("题干", listOf("A 选项"))
        assertEquals(listOf("A 选项"), memory.correctOf("题干"))

        memory = memory.rememberWrong("题干", listOf("B 选项"))
        assertEquals(listOf(listOf("B 选项")), memory.triedOf("题干"))

        // 同一个组合不重复记。
        memory = memory.rememberWrong("题干", listOf("B 选项"))
        assertEquals(1, memory.triedOf("题干").size)

        // 判错后要把旧的"正确"记忆丢掉，避免下一轮沿用。
        memory = memory.forgetCorrect("题干")
        assertEquals(null, memory.correctOf("题干"))
    }
}
