package com.sdmu.guanlitong.data.cx

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** AI 一道题的原始返回。 */
data class CxSelfTestAiAnswer(val ok: Boolean, val answer: String = "", val message: String = "")

/** 注入答题模型，便于单测；UI 用 [LlmAssistant] 实现。 */
fun interface CxSelfTestAnswerer {
    suspend fun answer(question: CxSelfTestQuestion): CxSelfTestAiAnswer
}

/** 保存/翻页/交卷能力；[CxSelfTestRepository] 实现，单测用假实现。 */
interface CxSelfTestAnswerSink {
    suspend fun saveAnswer(
        page: CxSelfTestAnswerPage,
        questionId: String,
        answer: String,
    ): CxSelfTestSubmitResult

    /** 整卷浏览：优先一次拿全部题目；失败/空由 Solver 回退逐页。 */
    suspend fun wholePaper(page: CxSelfTestAnswerPage): CxSelfTestAnswerPage

    /** 手机端一页一题：取 nextIndex 指定的下一题页。 */
    suspend fun nextQuestion(page: CxSelfTestAnswerPage): CxSelfTestAnswerPage

    /** 交卷：把各页累积的答案字段一起提交。 */
    suspend fun submit(
        page: CxSelfTestAnswerPage,
        answers: Map<String, String>,
    ): CxSelfTestSubmitResult
}

/** 一页里某道题实际要写的表单字段（多选/单选 answers<qid>，填空 answerEditor…）。 */
internal fun CxSelfTestAnswerPage.answerFields(questionId: String): List<String> {
    val editors = formInputs.keys.filter { it.startsWith("answerEditor$questionId") }
    if (editors.isNotEmpty()) return editors
    return listOf(
        if (formInputs.containsKey("answers$questionId")) "answers$questionId"
        else "answer$questionId",
    )
}

/** 逐题作答的进度回调。 */
data class CxSelfTestSolveProgress(
    val index: Int,
    val total: Int,
    val question: CxSelfTestQuestion,
    val status: String,
)

data class CxSelfTestSolveResult(
    val answered: Int,
    val skipped: Int,
    val submitted: Boolean,
    val message: String,
)

/**
 * 模拟测验的自动作答：逐题问 AI → 校验格式 → 暂存 → 全部结束后交卷。
 *
 * 规则（与验收口径一致）：
 * - 全程串行，题间间隔 [pauseMs]；
 * - 题型不确定或 AI 返回格式不符（字母不在选项里、多空数量不对等）时**跳过**，
 *   不乱填，也不对单题无限重试；
 * - 跳过不阻塞后续题；一题都没答出来则不交卷；
 * - 答案一共输出到选项字母 / 判断 true·false / 填空用 `|` 分空。
 */
/** AI 提示词与答案格式校验（纯函数，便于单测）。 */
object CxSelfTestAi {

    const val SYSTEM_PROMPT =
        "你是答题助手。只输出答案本身，不解释、不加标点说明、不用 Markdown。" +
            "单选题输出一个选项字母（如 A）；多选题输出所有正确选项字母（如 ABD，按字母顺序）；" +
            "判断题输出 true 或 false；填空题每个空用竖线分隔（如 答案1|答案2）；" +
            "简答题直接输出答案正文。不确定时输出空字符串。"

    fun prompt(question: CxSelfTestQuestion): String = buildString {
        append("题型：").append(question.type.label).append('\n')
        append("题干：").append(question.title).append('\n')
        if (question.options.isNotEmpty()) {
            append("选项：\n")
            question.options.forEach { append(it.key).append(". ").append(it.text).append('\n') }
        }
        if (question.type == CxSelfTestQType.FILL && question.fillCount > 1) {
            append("共 ").append(question.fillCount).append(" 个空，用 | 分隔每空答案。\n")
        }
        append("只输出答案。")
    }

    /** 校验并规整 AI 答案；选项字母必须落在该题选项内。 */
    fun normalize(question: CxSelfTestQuestion, raw: String): CxSelfTestAiAnswer {
        val text = raw.trim()
            .removePrefix("```").removeSuffix("```")
            .replace(Regex("""^[A-Za-z]+\s*[:：]\s*"""), "")
            .trim()
        if (text.isEmpty()) return CxSelfTestAiAnswer(false, message = "AI 返回空答案")
        val keys = question.options.map { it.key.uppercase() }.toSet()
        return when (question.type) {
            CxSelfTestQType.SINGLE -> {
                val letter = Regex("""[A-Za-z]""").find(text)?.value?.uppercase()
                    ?: return CxSelfTestAiAnswer(false, message = "AI 未给出选项字母")
                if (keys.isNotEmpty() && letter !in keys) {
                    CxSelfTestAiAnswer(false, message = "选项 $letter 不在题目里")
                } else {
                    CxSelfTestAiAnswer(true, letter)
                }
            }

            CxSelfTestQType.MULTI -> {
                val letters = Regex("""[A-Za-z]""").findAll(text)
                    .map { it.value.uppercase() }
                    .distinct()
                    .sorted()
                    .toList()
                if (letters.size < 2) {
                    CxSelfTestAiAnswer(false, message = "多选题答案不足两个选项")
                } else if (keys.isNotEmpty() && letters.any { it !in keys }) {
                    CxSelfTestAiAnswer(false, message = "答案含题目外的选项")
                } else {
                    CxSelfTestAiAnswer(true, letters.joinToString(""))
                }
            }

            CxSelfTestQType.JUDGE -> {
                val value = text.lowercase()
                when {
                    value in TRUE_WORDS -> CxSelfTestAiAnswer(true, "true")
                    value in FALSE_WORDS -> CxSelfTestAiAnswer(true, "false")
                    else -> CxSelfTestAiAnswer(false, message = "判断题答案不是 true/false")
                }
            }

            CxSelfTestQType.FILL -> {
                // 多空填空的分隔格式尚未在真实页面确认（手机端可能用 JSON 数组），
                // 确认前只答单空，避免把猜测格式提交上去。
                if (question.fillCount > 1) {
                    CxSelfTestAiAnswer(false, message = "多空填空题暂不自动作答")
                } else if (text.contains('|')) {
                    CxSelfTestAiAnswer(false, message = "单空填空题答案不应含分隔符")
                } else {
                    CxSelfTestAiAnswer(true, text)
                }
            }

            CxSelfTestQType.ESSAY ->
                if (text.length < 2) CxSelfTestAiAnswer(false, message = "简答题答案过短")
                else CxSelfTestAiAnswer(true, text)

            CxSelfTestQType.UNKNOWN ->
                CxSelfTestAiAnswer(false, message = "题型未知，跳过")
        }
    }

    /**
     * 把规整后的答案转换成要提交给页面的值。
     *
     * 手机端选项 input 的 value 可能是内部 id 而不是字母：单选按 key 找 value；
     * 多选逐字母替换后拼接；判断题按选项顺序映射 true/false。
     */
    fun submitValue(question: CxSelfTestQuestion, answer: String): String {
        fun valueOf(key: String): String =
            question.options.firstOrNull { it.key.equals(key, ignoreCase = true) }
                ?.value?.takeIf { it.isNotBlank() } ?: key

        return when (question.type) {
            CxSelfTestQType.SINGLE -> valueOf(answer.uppercase())
            CxSelfTestQType.MULTI -> answer.uppercase().map { valueOf(it.toString()) }.joinToString("")
            CxSelfTestQType.JUDGE -> {
                val index = if (answer == "true") 0 else 1
                question.options.getOrNull(index)?.value?.takeIf { it.isNotBlank() } ?: answer
            }

            else -> answer
        }
    }

    private val TRUE_WORDS = setOf("true", "t", "对", "正确", "是", "√", "1", "yes")
    private val FALSE_WORDS = setOf("false", "f", "错", "错误", "否", "×", "x", "0", "no")
}