package com.sdmu.guanlitong.data.zhs

import android.content.Context
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.data.llm.LlmStreamEvent
import kotlinx.coroutines.flow.collect

/**
 * 单元测试的 AI 作答：把题干、选项、以及「这些组合试过且判错」一起给模型，
 * 要求只回字母。解析时严格校验字母必须落在本题选项内，否则这题交回随机。
 */
object ZhsExamAi {

    private const val SYSTEM =
        "你是答题助手。只输出答案本身，不要解释、不要 Markdown、不要多余标点。" +
            "单选题与判断题输出一个选项字母（如 B）；" +
            "多选题输出全部正确选项字母并按字母顺序连写（如 ABD）。" +
            "不确定时输出空字符串。"

    /** 一轮最多问几道题，超出的部分交给随机，避免长卷把时间耗在模型上。 */
    const val MAX_AI_QUESTIONS = 30

    fun prompt(question: ZhsExamQuestion, tried: List<List<String>>): String = buildString {
        append("题型：").append(question.label).append('\n')
        append("题干：").append(question.plainTitle).append('\n')
        append("选项：\n")
        question.options.forEachIndexed { index, option ->
            append(letterOf(index)).append(". ").append(option.text).append('\n')
        }
        if (tried.isNotEmpty()) {
            append('\n')
            if (tried.size == 1) {
                append("这个题选")
                append(tried.first().joinToString("、") { "「$it」" })
                append("是错误的，请选择除前面答案之外的选项。\n")
            } else {
                append("这个题以下几种选法都是错误的：\n")
                tried.forEach { combo ->
                    append("- ").append(combo.joinToString("、") { "「$it」" }).append('\n')
                }
                append("请选择除前面答案之外的选项。\n")
            }
            if (question.multiSelect) {
                val all = question.options.map { it.text }
                if (tried.any { it.toSet() == all.toSet() }) {
                    append("注意：全选也被判错过，说明至少有一个选项是错的。\n")
                }
            }
        }
        append("\n只输出选项字母。")
    }

    /** 解析模型输出；字母不在本题范围内视为失败（返回空）。 */
    fun normalize(question: ZhsExamQuestion, raw: String): List<String> {
        val text = raw.trim().removePrefix("```").removeSuffix("```")
        if (text.isBlank()) return emptyList()
        val letters = Regex("[A-Za-z]").findAll(text)
            .map { it.value.uppercase() }
            .distinct()
            .toList()
        if (letters.isEmpty()) return emptyList()
        if (!question.multiSelect && letters.size != 1) return emptyList()
        if (letters.any { letterOfIndex(it) !in question.options.indices }) return emptyList()
        return letters.mapNotNull { letter ->
            question.options.getOrNull(letterOfIndex(letter))?.id
        }
    }

    private fun letterOf(index: Int): Char = ('A' + index)

    private fun letterOfIndex(letter: String): Int =
        if (letter.length == 1) letter[0] - 'A' else -1

    /** 用 App 里配置的大模型作答；没有配置时构造前就该被 [LlmAssistant.hasConfiguredModel] 拦下。 */
    fun answerer(context: Context): ZhsExamAnswerer {
        val appContext = context.applicationContext
        return ZhsExamAnswerer { question, tried, sink ->
            val promptText = prompt(question, tried)
            sink.onPrompt(promptText)
            val text = StringBuilder()
            var failed = false
            LlmAssistant.streamPrompt(
                context = appContext,
                prompt = promptText,
                system = SYSTEM,
                temperature = 0.0,
                maxTokens = 2_000,
                source = "知到单元测试",
            ).collect { event ->
                when (event) {
                    is LlmStreamEvent.TextDelta -> {
                        text.append(event.text)
                        sink.onDelta(event.text)
                    }
                    is LlmStreamEvent.Failed -> failed = true
                    else -> Unit
                }
            }
            if (failed) emptyList() else normalize(question, text.toString())
        }
    }
}
