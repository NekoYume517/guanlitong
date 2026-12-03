package com.sdmu.guanlitong.data.zhs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 刷分主线：复用已对题、避开已试组合、两轮同分停止、满分停止。
 * 用内存假 gateway，不走网络。
 */
class ZhsExamBrushTest {

    private val q1 = ZhsExamQuestion(
        eid = "Q1==",
        typeId = ZhsExamQuestion.TYPE_SINGLE,
        title = "<p>第一题</p>",
        options = listOf(ZhsExamOption("a1", "甲"), ZhsExamOption("a2", "乙")),
    )
    private val q2 = ZhsExamQuestion(
        eid = "Q2==",
        typeId = ZhsExamQuestion.TYPE_MULTI,
        title = "<p>第二题</p>",
        options = listOf(
            ZhsExamOption("b1", "一"),
            ZhsExamOption("b2", "二"),
            ZhsExamOption("b3", "三"),
        ),
    )

    private fun paper() = ZhsExamPaper("stu", "exam", "第一章单元测试", "第一章", 100, listOf(q1, q2))

    private fun item(score: Int? = 60) = ZhsExamItem(
        id = "stu", examId = "exam", title = "第一章单元测试", chapter = "第一章",
        score = score, state = if (score == null) ZhsExamItem.STATE_IN_PROGRESS else ZhsExamItem.STATE_SUBMITTED,
        backNum = 3, totalScore = 100,
    )

    @Test
    fun reusesRememberedCorrectAnswerAndSkipsAi() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        gateway.correctTexts["第一题"] = listOf("甲")
        val memory = ZhsExamMemory().rememberCorrect("第一题", listOf("甲"))
        val store = FakeStore(memory)
        val asked = mutableListOf<String>()
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = store,
            scope = "acc|1|stu",
            answerer = { question, _, _ ->
                asked += question.plainTitle
                listOf(question.options.first().id)
            },
            maxRounds = 3,
            pauseMs = 0,
        )

        val result = brush.run(item(score = null))

        assertTrue(result.success)
        assertEquals(1, result.rounds)
        // 已记住的题不再问模型，只问剩下那题。
        assertFalse(asked.contains("第一题"))
        assertTrue(asked.contains("第二题"))
        val saved = gateway.saved.first().toMap()
        assertEquals(listOf("a1"), saved[q1])
    }

    @Test
    fun randomPickAvoidsTriedCombination() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        // 单选试过「乙」，所以这次只能是「甲」。
        val memory = ZhsExamMemory().rememberWrong("第二题", listOf("一"))
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(memory),
            scope = "acc|1|stu",
            answerer = null,
            maxRounds = 1,
            pauseMs = 0,
            random = Random(7),
        )

        brush.run(item(score = null))

        val saved = gateway.saved.first().toMap()
        // 第二题被记过「一」判错，随机应从其余组合里抽。
        assertFalse(saved[q2].orEmpty().contains("b1"))
        assertTrue(saved[q2].orEmpty().isNotEmpty())
    }

    @Test
    fun keepsTryingAcrossRoundsUntilRoundLimit() = runBlocking {
        // 平台一直不给满分时不能"试两次就放弃"：要把轮数跑满，尽量多试新组合。
        val gateway = FakeGateway(listOf(50, 50, 90))
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = { q, _, _ -> listOf(q.options.first().id) },
            maxRounds = 5,
            pauseMs = 0,
            random = Random(7),
        )

        val result = brush.run(item(score = 60))

        assertEquals(5, result.rounds)
        assertEquals(90, result.score)
        assertFalse(result.success)
        // 每轮都真的重做并提交过。
        assertEquals(5, gateway.redoCount)
        assertEquals(5, gateway.saved.size)
    }

    @Test
    fun unlimitedRoundsStopsWhenStuck() = runBlocking {
        // 不限轮数时，平台一直给同分且没有新信息，必须自行停下，不能死循环。
        val gateway = FakeGateway(listOf(50))
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = null,
            maxRounds = ZhsExamBrush.UNLIMITED_ROUNDS,
            pauseMs = 0,
            random = Random(1),
        )

        val result = brush.run(item(score = 60))

        assertTrue(result.rounds in 1 until 50)
        assertEquals(50, result.score)
        assertFalse(result.success)
    }

    @Test
    fun redoFailureStopsUnlimitedRun() = runBlocking {
        val gateway = FakeGateway(listOf(100), redoResult = false)
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = null,
            maxRounds = ZhsExamBrush.UNLIMITED_ROUNDS,
            pauseMs = 0,
        )

        val result = brush.run(item(score = 60))

        assertEquals(1, result.rounds)
        assertFalse(result.success)
        assertTrue(result.message.contains("重做失败"))
    }

    @Test
    fun stopsImmediatelyWhenFullScore() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = null,
            maxRounds = 5,
            pauseMs = 0,
        )

        val result = brush.run(item(score = 60))

        assertTrue(result.success)
        assertEquals(100, result.score)
        assertEquals(1, result.rounds)
        assertEquals(1, gateway.redoCount)
    }

    @Test
    fun aiBudgetFallsBackToRandomAfterLimit() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        var asked = 0
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = { q, _, _ ->
                asked++
                listOf(q.options.first().id)
            },
            maxRounds = 1,
            pauseMs = 0,
            aiQuestionBudget = 1,
        )

        brush.run(item(score = null))

        // 两道题，但预算只有 1：只问一次模型，另一题随机。
        assertEquals(1, asked)
        assertTrue(gateway.saved.first().isNotEmpty())
    }

    @Test
    fun aiConsecutiveFailuresFallBackToRandomForRestOfRound() = runBlocking {
        // 三题都答错且一直走 AI；AI 前两次失败后，第三次不再问模型。
        val gateway = FakeGateway(listOf(100))
        var asked = 0
        val progress = mutableListOf<ZhsExamBrushProgress>()
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = { _, _, sink ->
                asked++
                sink.onFailure("HTTP 401")
                emptyList()
            },
            maxRounds = 1,
            pauseMs = 0,
            aiQuestionBudget = 10,
        )

        brush.run(item(score = null)) { progress += it }

        // 只有两题，两题都问过；失败计数到 2，未达 3，所以第二题仍问。
        assertEquals(2, asked)
        assertTrue(progress.any { it.message == "AI 请求失败：HTTP 401，转随机" })
        assertTrue(progress.any { it.aiError == "HTTP 401" })
    }

    @Test
    fun aiRepeatWrongCombinationCarriesReason() = runBlocking {
        // 记忆里「甲」已判错，模型又返回同一个合法组合：这是「放弃本题」的一种，
        // 必须带上真实原因，界面才不会退回「AI 未给出可用答案」。
        val gateway = FakeGateway(listOf(100))
        gateway.correctTexts["第一题"] = listOf("乙")
        val memory = ZhsExamMemory().rememberWrong("第一题", listOf("甲"))
        val progress = mutableListOf<ZhsExamBrushProgress>()
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(memory),
            scope = "acc|1|stu",
            answerer = { question, _, _ ->
                if (question.plainTitle == "第一题") {
                    listOf("a1")
                } else {
                    listOf(question.options.first().id)
                }
            },
            maxRounds = 1,
            pauseMs = 0,
            aiQuestionBudget = 10,
        )

        brush.run(item(score = null)) { progress += it }

        assertTrue(
            progress.any {
                it.aiQuestion == "第一题" && it.aiError != null && it.message.contains("已判错")
            },
        )
    }

    @Test
    fun aiStopsAfterThreeConsecutiveFailures() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        var asked = 0
        val progress = mutableListOf<ZhsExamBrushProgress>()
        // 四道题的卷子，预算足够；AI 每次都失败。
        val questions = (1..4).map { index ->
            ZhsExamQuestion(
                "QX$index==", ZhsExamQuestion.TYPE_SINGLE, "<p>题$index</p>",
                listOf(ZhsExamOption("x${index}a", "甲"), ZhsExamOption("x${index}b", "乙")),
            )
        }
        gateway.overrideQuestions = questions
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = { _, _, sink ->
                asked++
                sink.onFailure("请求超时")
                emptyList()
            },
            maxRounds = 1,
            pauseMs = 0,
            aiQuestionBudget = 10,
        )

        brush.run(item(score = null)) { progress += it }

        // 连续失败 3 次后，第 4 题直接随机，不再问模型。
        assertEquals(3, asked)
        assertTrue(progress.any { it.message == "AI 连续失败，本轮改用随机" })
        assertTrue(gateway.saved.first().isNotEmpty())
    }

    @Test
    fun aiSuccessResetsConsecutiveFailureCount() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        var asked = 0
        val questions = (1..5).map { index ->
            ZhsExamQuestion(
                "QY$index==", ZhsExamQuestion.TYPE_SINGLE, "<p>题$index</p>",
                listOf(ZhsExamOption("y${index}a", "甲"), ZhsExamOption("y${index}b", "乙")),
            )
        }
        gateway.overrideQuestions = questions
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            // 失败、失败、成功、失败、失败：中间一次成功清零，最终只有 2 次连续失败。
            answerer = { _, _, sink ->
                asked++
                if (asked == 3) {
                    listOf("y3a")
                } else {
                    sink.onFailure("HTTP 500")
                    emptyList()
                }
            },
            maxRounds = 1,
            pauseMs = 0,
            aiQuestionBudget = 10,
        )

        brush.run(item(score = null))

        assertEquals(5, asked)
    }

    @Test
    fun pickerExpiredIsRethrown() = runBlocking {
        val gateway = FakeGateway(listOf(100))
        val brush = ZhsExamBrush(
            gateway = gateway,
            store = FakeStore(ZhsExamMemory()),
            scope = "acc|1|stu",
            answerer = { _, _, _ -> throw ZhsException("登录已过期", ZhsErrorKind.EXPIRED) },
            maxRounds = 1,
            pauseMs = 0,
        )

        var expired = false
        try {
            brush.run(item(score = null))
        } catch (e: ZhsException) {
            expired = e.kind == ZhsErrorKind.EXPIRED
        }
        assertTrue(expired)
    }
}

/** 内存 gateway：按脚本返回分数，并记下所有写入。 */
internal class FakeGateway(
    private val scores: List<Int>,
    var correctTexts: MutableMap<String, List<String>> = mutableMapOf(),
    private val redoResult: Boolean = true,
) : ZhsExamGateway {

    val saved = mutableListOf<List<Pair<ZhsExamQuestion, List<String>>>>()
    /** 覆盖默认两道题的卷面，用于多题场景。 */
    var overrideQuestions: List<ZhsExamQuestion>? = null
    /** 服务器侧已存答案，用来模拟「保存后回读」。 */
    private val storedMap = mutableMapOf<String, List<String>>()
    var redoCount = 0
    private var round = 0
    private var questions: List<ZhsExamQuestion> = emptyList()

    override suspend fun redo(examId: String): Boolean {
        redoCount++
        // 重做等于开一份新卷：服务器上的答案清空。
        storedMap.clear()
        return redoResult
    }

    override suspend fun paper(stuExamId: String, examId: String): ZhsExamPaper {
        questions = overrideQuestions ?: listOf(
            ZhsExamQuestion(
                "Q1==", ZhsExamQuestion.TYPE_SINGLE, "<p>第一题</p>",
                listOf(ZhsExamOption("a1", "甲"), ZhsExamOption("a2", "乙")),
            ),
            ZhsExamQuestion(
                "Q2==", ZhsExamQuestion.TYPE_MULTI, "<p>第二题</p>",
                listOf(ZhsExamOption("b1", "一"), ZhsExamOption("b2", "二"), ZhsExamOption("b3", "三")),
            ),
        )
        return ZhsExamPaper(stuExamId, examId, "第一章单元测试", "第一章", 100, questions)
    }

    override suspend fun storedAnswers(
        stuExamId: String,
        examId: String,
        questions: List<ZhsExamQuestion>,
    ): Map<String, List<String>> =
        questions.associate { it.eid to storedMap[it.eid].orEmpty() }.filterValues { it.isNotEmpty() }

    override suspend fun saveAnswers(
        stuExamId: String,
        examId: String,
        answers: List<Pair<ZhsExamQuestion, List<String>>>,
    ) {
        saved += answers
        answers.forEach { (question, ids) -> storedMap[question.eid] = ids }
    }

    override suspend fun submit(stuExamId: String, examId: String): Int? {
        val value = scores.getOrElse(round) { scores.last() }
        round++
        return value
    }

    override suspend fun result(
        stuExamId: String,
        examId: String,
    ): Pair<Int?, List<ZhsExamResultQuestion>> {
        val value = scores.getOrElse(round - 1) { scores.last() }
        return value to questions.mapIndexed { index, q ->
            ZhsExamResultQuestion("${9000 + index}", q.title, emptyList())
        }
    }

    override suspend fun marks(
        stuExamId: String,
        examId: String,
        numericIds: List<String>,
    ): Map<String, ZhsExamMark> {
        val out = LinkedHashMap<String, ZhsExamMark>()
        questions.forEachIndexed { index, question ->
            val title = question.plainTitle
            val chosen = saved.lastOrNull()?.toMap()?.get(question) ?: emptyList()
            val texts = question.options.filter { it.id in chosen }.map { it.text }
            val expected = correctTexts[title]
            val ok = expected != null && expected.toSet() == texts.toSet()
            out["${9000 + index}"] = ZhsExamMark(chosen, if (ok) 10.0 else 0.0, 10.0)
        }
        return out
    }
}

/** 内存记忆存储。 */
internal class FakeStore(private var memory: ZhsExamMemory = ZhsExamMemory()) : ZhsExamMemoryStore {
    override fun load(scope: String): ZhsExamMemory = memory

    override fun save(scope: String, memory: ZhsExamMemory) {
        this.memory = memory
    }
}
