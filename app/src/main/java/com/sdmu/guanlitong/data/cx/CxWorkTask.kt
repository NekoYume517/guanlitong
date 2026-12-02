package com.sdmu.guanlitong.data.cx

import android.content.Context
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 章节任务点里的作业/章节测验：取题 URL 对照参考 `api/base.py: study_work`。
 *
 * 所需的 ktoken / knowledgeid 来自章节页 `mArg.defaults`，enc 来自任务点卡片；
 * 缺少它们时取题接口会返回无效页，因此构建时全部原样带上（已 URL 编码）。
 */
object CxWorkTaskUrl {

    fun build(course: CxStudyCourse, card: CxTaskCard): String {
        val jobid = card.jobid
        val workId = jobid.removePrefix("work-")
        fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
        return buildString(384) {
            append("https://mooc1.chaoxing.com/mooc-ans/api/work?api=1")
            append("&workId=").append(enc(workId))
            append("&jobid=").append(enc(jobid))
            append("&originJobId=").append(enc(jobid))
            append("&needRedirect=true&skipHeader=true")
            append("&knowledgeid=").append(enc(card.knowledgeid))
            append("&ktoken=").append(enc(card.ktoken))
            append("&cpi=").append(enc(course.cpi))
            append("&ut=s")
            append("&clazzId=").append(enc(course.clazzId))
            append("&type=")
            append("&enc=").append(enc(card.enc))
            append("&mooc2=1")
            append("&courseid=").append(enc(course.courseId))
        }
    }
}

/** AI 作答一道作业题；返回 null 表示跳过（题型不支持 / 调用失败 / 格式不符）。 */
fun interface CxWorkAnswerer {
    suspend fun answer(question: CxWorkQuestion): String?
}

/**
 * 作业题提示词与答案校验（纯函数，便于单测）。
 *
 * 只处理格式明确的题型：单选、多选、判断、填空、简答/计算；连线/排序/内嵌计算
 * 等暂不自动作答，返回 null 跳过，绝不硬填。
 */
object CxWorkAi {

    const val SYSTEM_PROMPT =
        "你是答题助手。只输出答案本身，不解释、不加标点说明、不用 Markdown。" +
            "单选题输出一个选项字母（如 A）；多选题输出所有正确选项字母（如 ABD，按字母顺序）；" +
            "判断题输出 true 或 false；填空题每个空用竖线分隔（如 答案1|答案2）；" +
            "简答题/计算题直接输出答案正文。不确定时输出空字符串。"

    fun prompt(question: CxWorkQuestion): String = buildString {
        append("题型：").append(question.qtype.label).append('\n')
        append("题干：").append(question.title).append('\n')
        if (question.options.isNotEmpty()) {
            append("选项：\n")
            question.options.forEach { append(it.key).append(". ").append(it.text).append('\n') }
        }
        if (question.qtype == CxWorkQType.FILL && question.fillCount > 1) {
            append("共 ").append(question.fillCount).append(" 个空，用 | 分隔每空答案。\n")
        }
        append("只输出答案。")
    }

    /** 校验并规整 AI 答案；返回 null 表示这题应跳过。 */
    fun normalize(question: CxWorkQuestion, raw: String): String? {
        val text = raw.trim()
            .removePrefix("```").removeSuffix("```")
            .replace(Regex("""^[A-Za-z]+\s*[:：]\s*"""), "")
            .trim()
        if (text.isEmpty()) return null
        val keys = question.options.map { it.key.uppercase() }.toSet()
        return when (question.qtype) {
            CxWorkQType.SINGLE -> {
                val letter = Regex("""[A-Za-z]""").find(text)?.value?.uppercase() ?: return null
                letter.takeIf { keys.isEmpty() || it in keys }
            }

            CxWorkQType.MULTI -> {
                val letters = Regex("""[A-Za-z]""").findAll(text)
                    .map { it.value.uppercase() }
                    .distinct()
                    .sorted()
                    .toList()
                when {
                    letters.size < 2 -> null
                    keys.isNotEmpty() && letters.any { it !in keys } -> null
                    else -> letters.joinToString("")
                }
            }

            CxWorkQType.JUDGE -> when (text.lowercase()) {
                in TRUE_WORDS -> "true"
                in FALSE_WORDS -> "false"
                else -> null
            }

            CxWorkQType.FILL -> {
                if (question.fillCount > 1) {
                    val parts = text.split('|').map { it.trim() }
                    parts.takeIf { it.size == question.fillCount && it.all(String::isNotBlank) }
                        ?.joinToString("|")
                } else {
                    text.takeIf { '|' !in it }
                }
            }

            CxWorkQType.ESSAY, CxWorkQType.CALC -> text.takeIf { it.length >= 2 }

            else -> null
        }
    }

    private val TRUE_WORDS = setOf("true", "t", "对", "正确", "是", "√", "1", "yes")
    private val FALSE_WORDS = setOf("false", "f", "错", "错误", "否", "×", "0", "no")
}

/**
 * 全局 AI 限速：多课程并发时，所有任务点 AI 请求共用一把锁串行执行，
 * 相邻两次至少间隔 [MIN_INTERVAL_MS]，避免 8 门课同时狂打模型接口。
 */
object CxWorkAiLimiter {

    const val MIN_INTERVAL_MS = 3_000L

    private val mutex = Mutex()
    private var lastRequestAt = 0L

    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock {
        val wait = waitMs(lastRequestAt, System.currentTimeMillis())
        if (wait > 0) delay(wait)
        try {
            block()
        } finally {
            lastRequestAt = System.currentTimeMillis()
        }
    }

    /** 纯逻辑：距离下一次可请求还要等多久。 */
    fun waitMs(lastAt: Long, now: Long): Long =
        if (lastAt <= 0L) 0L else (MIN_INTERVAL_MS - (now - lastAt)).coerceAtLeast(0L)
}

/** 用 [LlmAssistant] 实现的任务点作答器；source 固定「学习通刷课」。 */
class CxWorkLlmAnswerer(private val context: Context) : CxWorkAnswerer {

    override suspend fun answer(question: CxWorkQuestion): String? =
        CxWorkAiLimiter.run {
            when (
                val result = com.sdmu.guanlitong.data.llm.LlmAssistant.complete(
                    context = context.applicationContext,
                    messages = listOf(
                        com.sdmu.guanlitong.data.llm.LlmMessage(
                            role = "user",
                            text = CxWorkAi.prompt(question),
                        ),
                    ),
                    system = CxWorkAi.SYSTEM_PROMPT,
                    temperature = 0.0,
                    source = "学习通刷课",
                )
            ) {
                is com.sdmu.guanlitong.data.llm.LlmAssistantResult.Success -> result.text
                is com.sdmu.guanlitong.data.llm.LlmAssistantResult.Failure -> null
            }
        }
}

/**
 * 单个作业/章节测验任务点的作答流程：取题 → 逐题问 AI → 校验 → 一次性提交。
 *
 * 格式不符的题跳过、不硬填；所有题都跳过就不提交。单题 AI 失败只影响该题，
 * 不在这里重试（重试与风控预算由上层网关统一控制）。
 */
class CxWorkTaskRunner(
    private val api: CxWorkApi,
    private val answerer: CxWorkAnswerer,
) {

    suspend fun answer(task: CxStudyTask): CxStudyOutcome {
        val url = CxWorkTaskUrl.build(task.course, task.card)
        val detail = api.fetchDetail(url)
        if (detail.questions.isEmpty()) {
            return CxStudyOutcome(false, "没有解析到作业题目，跳过")
        }

        val answers = LinkedHashMap<String, List<String>>()
        var skipped = 0
        for (question in detail.questions) {
            val raw = try {
                answerer.answer(question)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            val value = raw?.let { CxWorkAi.normalize(question, it) }
            if (value.isNullOrBlank()) {
                skipped++
                continue
            }
            answers[question.id] = if (question.qtype == CxWorkQType.FILL) {
                value.split('|')
            } else {
                listOf(value)
            }
        }
        if (answers.isEmpty()) {
            return CxStudyOutcome(false, "AI 没有给出可用答案（跳过 $skipped 题），未提交")
        }

        val result = api.submitTaskPoint(detail, answers)
        return CxStudyOutcome(
            passed = result.success,
            message = if (result.success) {
                "已提交（AI 作答 ${answers.size} 题" +
                    if (skipped > 0) "，跳过 $skipped 题）" else "）"
            } else {
                result.message
            },
        )
    }
}
