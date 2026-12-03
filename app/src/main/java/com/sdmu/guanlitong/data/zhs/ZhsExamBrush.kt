package com.sdmu.guanlitong.data.zhs

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * 单题作答器。返回该题要选的选项 id；返回空表示这题放弃（本轮沿用原答案）。
 *
 * [sink] 用来把「送给模型的提示词」和「模型流式输出」实时抛给界面，
 * 进度页据此显示 AI 交互细节。随机作答时用不到它。
 */
fun interface ZhsExamAnswerer {
    suspend fun answer(
        question: ZhsExamQuestion,
        tried: List<List<String>>,
        sink: ZhsExamAiSink,
    ): List<String>
}

/** AI 作答过程回调。实现必须轻量，不能阻塞模型流。 */
interface ZhsExamAiSink {
    /** 已经组好的提示词，模型还没开始回。 */
    fun onPrompt(prompt: String)

    /** 模型增量输出。 */
    fun onDelta(chunk: String)

    /** 请求失败（含超时）。[message] 已去掉换行并截断，可直接展示。 */
    fun onFailure(message: String) = Unit
}

/**
 * 单元测试刷分。
 *
 * 流程（每一步都能中断，进度经 [onProgress] 推给界面）：
 * 1. 先读现状：已提交就申请重做，正在作答就直接续；
 * 2. 拉当前卷子与已存答案，**已答对的题原样保留**，只处理错题与空题；
 * 3. 错题按注入的作答器重选（AI 会带上"这些组合试过且判错"的上下文，随机则避开它们）；
 * 4. 整卷保存 → 提交 → 逐题判分；
 * 5. 判对的写进记忆（下次直接复用），判错的记进"试过的组合"，进入下一轮。
 *
 * 默认不设轮数上限，一直刷到满分或用户手动停止；连续没有新进展（同分且没学到新信息）
 * 就停，不会空转。传正数 [maxRounds] 时仍按轮数上限结束。
 *
 * @param aiQuestionBudget 一轮里最多问模型几道题；超出后同轮剩余题目退回随机，
 *   避免长卷把一轮变成几十次模型调用。给 0 表示完全不用模型。
 */
internal class ZhsExamBrush(
    private val gateway: ZhsExamGateway,
    private val store: ZhsExamMemoryStore,
    private val scope: String,
    private val answerer: ZhsExamAnswerer?,
    private val maxRounds: Int = UNLIMITED_ROUNDS,
    private val pauseMs: Long = PAUSE_MS,
    private val aiQuestionBudget: Int = MAX_AI_QUESTIONS,
    private val random: Random = Random.Default,
) {

    suspend fun run(
        item: ZhsExamItem,
        onProgress: (ZhsExamBrushProgress) -> Unit = {},
    ): ZhsExamBrushResult {
        var memory = store.load(scope)
        var score = item.score
        var round = 0
        var lastScore: Int? = null
        // 已知信息量：已确认正确的题数 + 已试错的组合数。它变了就说明这轮学到了东西，值得继续。
        var lastKnowledge = knowledgeOf(memory)
        var lastSignature: String? = null
        // 同分且知识量没变已经连续了几轮。即使随机答案每轮签名不同，也不能无限空转。
        var stalledRounds = 0

        while (maxRounds <= 0 || round < maxRounds) {
            round++
            onProgress(
                ZhsExamBrushProgress(
                    examTitle = item.title, round = round, maxRounds = maxRounds,
                    message = "第 $round 轮：准备试卷", score = score, totalScore = item.totalScore,
                ),
            )

            if (score != null) {
                if (!gateway.redo(item.examId)) {
                    return ZhsExamBrushResult(score, round, "申请重做失败，可能已用过次数", score == 100)
                }
                // 重做生效有延迟：立刻写答案会被当成「已交卷的那份」而静默丢弃。
                delay(REDO_SETTLE_MS)
            }

            val paper = gateway.paper(item.id, item.examId)
            val questionTotal = paper.questions.size
            val paperTotal = paper.totalScore ?: item.totalScore
            onProgress(
                ZhsExamBrushProgress(
                    examTitle = item.title, round = round, maxRounds = maxRounds,
                    message = "已取到 $questionTotal 道题",
                    score = score, totalScore = paperTotal,
                    answered = 0, questionTotal = questionTotal,
                ),
            )

            val stored = gateway.storedAnswers(item.id, item.examId, paper.questions)

            // 每轮重置模型预算：一轮里只对有限道题问模型。
            var aiLeft = if (answerer == null) 0 else aiQuestionBudget
            // 本轮连续失败次数：配置/网络坏了就提前把剩余题交给随机，避免每题空等超时。
            var aiFailures = 0
            val plan = LinkedHashMap<ZhsExamQuestion, List<String>>()
            var kept = 0
            paper.questions.forEachIndexed { index, question ->
                val title = question.plainTitle
                val known = memory.correctOf(title)
                val fromMemory = known?.let { texts -> idsOf(question, texts) }
                if (!fromMemory.isNullOrEmpty()) {
                    plan[question] = fromMemory
                    kept++
                } else {
                    val current = stored[question.eid].orEmpty().filter { id ->
                        question.options.any { it.id == id }
                    }
                    val tried = memory.triedOf(title)
                    val picked = if (aiLeft > 0 && answerer != null) {
                        val viaAi = askAi(
                            picker = answerer,
                            question = question,
                            tried = tried,
                            round = round,
                            item = item,
                            score = score,
                            totalScore = paper.totalScore,
                            answered = index,
                            questionTotal = questionTotal,
                            onProgress = onProgress,
                        )
                        if (viaAi.isNotEmpty()) {
                            aiLeft--
                            aiFailures = 0
                            viaAi
                        } else {
                            aiFailures++
                            if (aiFailures >= AI_FAILURE_LIMIT) {
                                aiLeft = 0
                                onProgress(
                                    ZhsExamBrushProgress(
                                        examTitle = item.title, round = round, maxRounds = maxRounds,
                                        message = "AI 连续失败，本轮改用随机",
                                        score = score, totalScore = paper.totalScore,
                                        answered = index, questionTotal = questionTotal,
                                    ),
                                )
                            }
                            randomPick(question, tried, current)
                        }
                    } else {
                        randomPick(question, tried, current)
                    }
                    if (picked.isNotEmpty()) plan[question] = picked
                }
                // 每处理完一题（含沿用已对题）推一次轻量进度，驱动「本轮 x/n 题」。
                onProgress(
                    ZhsExamBrushProgress(
                        examTitle = item.title, round = round, maxRounds = maxRounds,
                        message = "本轮 ${index + 1} / $questionTotal 题",
                        score = score, totalScore = paperTotal,
                        answered = index + 1, questionTotal = questionTotal,
                    ),
                )
            }

            onProgress(
                ZhsExamBrushProgress(
                    examTitle = item.title, round = round, maxRounds = maxRounds,
                    message = "沿用已对 $kept 题，作答 ${plan.size - kept} 题",
                    score = score, totalScore = paperTotal,
                    answered = questionTotal, questionTotal = questionTotal,
                ),
            )

            gateway.saveAnswers(item.id, item.examId, plan.toList())
            // 保存可能被静默丢弃（重做未完全生效时），回读校验一次，必要时重试。
            if (!verifySaved(
                    item = item, plan = plan, round = round, paper = paper, score = score,
                    answered = questionTotal, questionTotal = questionTotal,
                    onProgress = onProgress,
                )
            ) {
                onProgress(
                    ZhsExamBrushProgress(
                        examTitle = item.title, round = round, maxRounds = maxRounds,
                        message = "保存未生效，跳过本轮提交",
                        score = score, totalScore = paperTotal,
                        answered = questionTotal, questionTotal = questionTotal,
                    ),
                )
                delay(pauseMs)
                continue
            }
            delay(pauseMs)

            val submitted = gateway.submit(item.id, item.examId)
            delay(pauseMs)

            val (reported, questions) = gateway.result(item.id, item.examId)
            score = submitted ?: reported
            onProgress(
                ZhsExamBrushProgress(
                    examTitle = item.title, round = round, maxRounds = maxRounds,
                    message = "本轮得分 $score", score = score, totalScore = paperTotal,
                    answered = questionTotal, questionTotal = questionTotal,
                ),
            )

            val marks = gateway.marks(item.id, item.examId, questions.map { it.numericId })
            memory = applyMarks(memory, paper, questions, marks)
            store.save(scope, memory)

            val full = paper.totalScore ?: item.totalScore
            if (score != null && full != null && score >= full) {
                return ZhsExamBrushResult(score, round, "已刷到满分", true)
            }
            if (score == 100) {
                return ZhsExamBrushResult(score, round, "已刷到 100 分", true)
            }

            // 分数没变且这轮也没拿到新信息，才算真的卡住；否则继续。
            // 无限轮下随机答案可能每轮签名都不同，所以连续两轮无进展也停，避免死循环。
            val knowledge = knowledgeOf(memory)
            val signature = signatureOf(plan)
            val stalled = lastScore != null && lastScore == score && knowledge == lastKnowledge
            if (stalled && (signature == lastSignature || stalledRounds >= 1)) {
                return ZhsExamBrushResult(score, round, "这轮没有新进展，先停在这里", false)
            }
            stalledRounds = if (stalled) stalledRounds + 1 else 0
            lastScore = score
            lastKnowledge = knowledge
            lastSignature = signature
            delay(pauseMs)
        }
        val done = if (maxRounds > 0) "已用满 $maxRounds 轮" else "没有新组合可试了"
        return ZhsExamBrushResult(score, round, done, score == 100)
    }

    /** 已知信息量：已确认正确 + 已试错组合总数。 */
    private fun knowledgeOf(memory: ZhsExamMemory): Int =
        memory.correct.size + memory.tried.values.sumOf { it.size }

    /**
     * 回读校验本次保存：逐题比对服务器上的答案。不一致时再存一次，
     * 仍不一致就返回 false（本轮不提交，避免用旧答案白刷一轮）。
     */
    private suspend fun verifySaved(
        item: ZhsExamItem,
        plan: Map<ZhsExamQuestion, List<String>>,
        round: Int,
        paper: ZhsExamPaper,
        score: Int?,
        answered: Int,
        questionTotal: Int,
        onProgress: (ZhsExamBrushProgress) -> Unit,
    ): Boolean {
        repeat(2) { attempt ->
            delay(SAVE_SETTLE_MS)
            val back = runCatching {
                gateway.storedAnswers(item.id, item.examId, plan.keys.toList())
            }.getOrNull() ?: return@repeat
            val mismatch = plan.filter { (question, ids) ->
                val actual = back[question.eid].orEmpty()
                    .filter { id -> question.options.any { it.id == id } }
                actual.sorted() != ids.sorted()
            }
            if (mismatch.isEmpty()) return true
            if (attempt == 0) {
                gateway.saveAnswers(item.id, item.examId, mismatch.toList())
                onProgress(
                    ZhsExamBrushProgress(
                        examTitle = item.title, round = round, maxRounds = maxRounds,
                        message = "有 ${mismatch.size} 题没保存上，重存一次",
                        score = score, totalScore = paper.totalScore ?: item.totalScore,
                        answered = answered, questionTotal = questionTotal,
                    ),
                )
            } else {
                return false
            }
        }
        return false
    }

    /** 一轮作答内容的签名，用于判断「这轮和上轮是不是同一套答案」。 */
    private fun signatureOf(plan: Map<ZhsExamQuestion, List<String>>): String =
        plan.entries.joinToString("\n") { (q, ids) -> q.eid + "=" + ids.joinToString(",") }

    /**
     * 一轮里给某题问模型。越界字母、空回答、**以及和已试错组合相同的答案**都算失败，
     * 交给随机在未试组合里挑，避免模型原地打转。
     */
    private suspend fun askAi(
        picker: ZhsExamAnswerer,
        question: ZhsExamQuestion,
        tried: List<List<String>>,
        round: Int,
        item: ZhsExamItem,
        score: Int?,
        totalScore: Int?,
        answered: Int,
        questionTotal: Int,
        onProgress: (ZhsExamBrushProgress) -> Unit,
    ): List<String> {
        val title = question.plainTitle
        val optionTexts = question.options.map { it.text }
        var output = StringBuilder()
        var lastEmit = 0L
        var aiError: String? = null
        fun emit(
            message: String,
            prompt: String? = null,
            choice: List<String> = emptyList(),
        ) {
            onProgress(
                ZhsExamBrushProgress(
                    examTitle = item.title, round = round, maxRounds = maxRounds,
                    message = message, score = score, totalScore = totalScore,
                    answered = answered, questionTotal = questionTotal,
                    aiQuestion = title, aiPrompt = prompt, aiOutput = output.toString(),
                    aiOptions = optionTexts, aiChoice = choice, aiError = aiError,
                    // 错误和它所属的题目绑定，避免下一题把上一题的错误带出来。
                    aiErrorQuestion = if (aiError != null) title else null,
                ),
            )
        }

        val sink = object : ZhsExamAiSink {
            override fun onPrompt(prompt: String) {
                emit("问模型：$title", prompt)
            }

            override fun onDelta(chunk: String) {
                output.append(chunk)
                val now = System.currentTimeMillis()
                if (now - lastEmit < AI_STREAM_THROTTLE_MS) return
                lastEmit = now
                emit("模型输出中…")
            }

            override fun onFailure(message: String) {
                aiError = ZhsExamAi.failureMessage(message).ifBlank { "模型返回错误" }
                emit("AI 请求失败：$aiError，转随机")
            }
        }

        // 不用 runCatching：它会把 CancellationException 也吞掉，停止任务时取消不生效。
        val picked = try {
            picker.answer(question, tried, sink)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ZhsException) {
            if (e.kind == ZhsErrorKind.EXPIRED) throw e
            aiError = ZhsExamAi.failureMessage(e.zhsMessage())
            emptyList()
        } catch (e: Throwable) {
            aiError = ZhsExamAi.failureMessage(e.zhsMessage())
            emptyList()
        }
        Log.i(TAG, "askAi q=${question.eid} tried=${tried.size} picked=${picked.size}")
        if (!valid(question, picked)) {
            // 请求本身没失败却解析不出，就把模型原文（清洗后截断）带进进度，
            // 让界面显示具体原因，而不是一律落到「未给出可用答案」。只用于展示，
            // 不改变已判错组合避让、随机兜底与连续失败降级的既有行为。
            val requestFailed = aiError != null
            if (!requestFailed) {
                val cleaned = ZhsExamAi.failureMessage(output.toString())
                aiError = if (cleaned.isBlank()) {
                    "模型输出为空"
                } else {
                    "模型输出无法解析：${cleaned.take(PARSE_PREVIEW_CHARS)}"
                }
            }
            Log.w(TAG, "askAi unusable q=${question.eid} error=$aiError")
            emit(
                if (requestFailed) {
                    "AI 请求失败：$aiError，转随机"
                } else {
                    "$aiError，转随机"
                },
            )
            return emptyList()
        }
        val texts = question.options.filter { it.id in picked }.map { it.text }.sorted()
        if (tried.any { it.sorted() == texts }) {
            // 模型给了合法但已判错的组合：也算一次失败，且要带上原因，界面才不会落回中性兜底。
            aiError = "模型又给出了已判错的组合：${texts.joinToString("、")}"
            Log.i(TAG, "askAi repeat-wrong q=${question.eid} error=$aiError")
            emit("$aiError，转随机")
            return emptyList()
        }
        Log.i(TAG, "askAi ok q=${question.eid} choice=${texts.joinToString("、")}")
        emit("模型选择：${texts.joinToString("、")}", choice = texts)
        return picked
    }

    /** 判分结果写回记忆：对题记答案，错题记组合。 */
    private fun applyMarks(
        memory: ZhsExamMemory,
        paper: ZhsExamPaper,
        questions: List<ZhsExamResultQuestion>,
        marks: Map<String, ZhsExamMark>,
    ): ZhsExamMemory {
        var next = memory
        val byTitle = paper.questions.associateBy { it.plainTitle }
        for (row in questions) {
            val title = ZhsExamText.plain(row.title)
            val question = byTitle[title] ?: continue
            val mark = marks[row.numericId] ?: continue
            val texts = question.options.filter { it.id in mark.answerIds }.map { it.text }
            next = if (mark.correct) {
                next.rememberCorrect(title, texts)
            } else {
                next.forgetCorrect(title).rememberWrong(title, texts)
            }
        }
        return next
    }

    private fun idsOf(question: ZhsExamQuestion, texts: List<String>): List<String> =
        texts.mapNotNull { text -> question.options.firstOrNull { it.text == text }?.id }

    private fun valid(question: ZhsExamQuestion, ids: List<String>): Boolean {
        if (ids.isEmpty()) return false
        if (!question.multiSelect && ids.size != 1) return false
        val all = question.options.map { it.id }.toSet()
        return ids.all { it in all }
    }

    /**
     * 随机作答：单选/判断直接排除已试过的单个选项；多选在合法组合里抽，
     * 尽量避开已试过的组合。选项全试完时退回当前答案（没有就取第一个）。
     *
     * 组合数随选项数指数增长，选项超过 [ENUMERATE_LIMIT] 个时改为随机抽样若干次，
     * 不做全枚举。
     */
    private fun randomPick(
        question: ZhsExamQuestion,
        tried: List<List<String>>,
        current: List<String>,
    ): List<String> {
        val ids = question.options.map { it.id }
        if (ids.isEmpty()) return emptyList()
        val triedSets = tried.map { it.toSet() }.toSet()

        if (!question.multiSelect) {
            val fresh = ids.filter { listOf(it).toSet() !in triedSets }
            if (fresh.isNotEmpty()) return listOf(fresh[random.nextInt(fresh.size)])
            return current.take(1).ifEmpty { listOf(ids[random.nextInt(ids.size)]) }
        }

        val candidates = if (ids.size <= ENUMERATE_LIMIT) {
            buildList {
                for (size in 1..ids.size) addAll(ids.combinations(size))
            }
        } else {
            // 选项很多时只抽样：重复抽样去重，次数有上限。
            buildList {
                repeat(SAMPLE_ATTEMPTS) {
                    val size = 1 + random.nextInt(ids.size)
                    add(ids.shuffled(random).take(size))
                }
            }
        }
        val fresh = candidates.filter { it.toSet() !in triedSets }
        val pool = fresh.ifEmpty { candidates }
        if (pool.isEmpty()) return current.ifEmpty { listOf(ids[random.nextInt(ids.size)]) }
        return pool[random.nextInt(pool.size)]
    }

    private fun List<String>.combinations(size: Int): List<List<String>> {
        if (size <= 0 || size > this.size) return emptyList()
        val out = ArrayList<List<String>>()
        fun walk(start: Int, acc: MutableList<String>) {
            if (acc.size == size) {
                out.add(acc.toList())
                return
            }
            for (i in start until this.size) {
                acc.add(this[i])
                walk(i + 1, acc)
                acc.removeAt(acc.size - 1)
            }
        }
        walk(0, ArrayList())
        return out
    }

    companion object {
        /** 与 [ZhsExamAi] 同一 TAG，`adb logcat -s ZhsExamAi` 一条命令就能看到整条链路。 */
        private const val TAG = "ZhsExamAi"

        /** 不限轮数：一直刷到满分、卡住、重做失败或用户手动停止。 */
        const val UNLIMITED_ROUNDS = 0

        /** 连续写请求之间的间隔，避免风控。 */
        const val PAUSE_MS = 900L

        /** 一轮里最多问模型多少道题。 */
        const val MAX_AI_QUESTIONS = 30

        /** 同一轮里 AI 连续失败这么多次，就把剩余题交给随机。 */
        const val AI_FAILURE_LIMIT = 3

        /** 超过这个选项数就不做全组合枚举，改为抽样。 */
        const val ENUMERATE_LIMIT = 6

        /** 重做生效的等待时间：太短会让后续保存被静默丢弃。 */
        const val REDO_SETTLE_MS = 2_000L

        /** 保存后回读校验前的等待。 */
        const val SAVE_SETTLE_MS = 700L

        /** 模型流式输出推给界面的最小间隔。 */
        const val AI_STREAM_THROTTLE_MS = 300L

        /** 解析失败时，带进 aiError 的模型原文最大字数。 */
        const val PARSE_PREVIEW_CHARS = 80

        /** 大量选项时的抽样次数。 */
        const val SAMPLE_ATTEMPTS = 24
    }
}
