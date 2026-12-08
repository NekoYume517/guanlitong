package com.sdmu.guanlitong.data.cx

/** 答题卡一格的状态。 */
enum class CxAnswerCellStatus { ANSWERED, UNANSWERED, CURRENT }

/**
 * 答题卡状态：当前题优先标 CURRENT；其余按是否已有答案分已答/未答。
 * [currentIndex] 0-based。
 */
fun answerSheetStatuses(
    total: Int,
    currentIndex: Int,
    answeredIndexes: Set<Int>,
): List<CxAnswerCellStatus> = (0 until total.coerceAtLeast(0)).map { index ->
    when {
        index == currentIndex -> CxAnswerCellStatus.CURRENT
        index in answeredIndexes -> CxAnswerCellStatus.ANSWERED
        else -> CxAnswerCellStatus.UNANSWERED
    }
}

/**
 * 手动答案优先；AI 只填空位（auto 不覆盖用户手动修改）。
 */
fun mergeAnswers(
    manual: Map<Int, String>,
    ai: Map<Int, String>,
): Map<Int, String> {
    val merged = LinkedHashMap<Int, String>()
    val keys = (manual.keys + ai.keys).sorted()
    for (key in keys) {
        val manualValue = manual[key]?.trim().orEmpty()
        merged[key] = if (manualValue.isNotBlank()) manualValue else ai[key].orEmpty()
    }
    return merged
}

/** 把 index→显示答案 转成提交字段（answer<qid>/answers<qid>/answerEditor…）。 */
fun buildSubmitAnswerFields(
    page: CxSelfTestAnswerPage,
    answers: Map<Int, String>,
): Map<String, String> {
    val fields = LinkedHashMap<String, String>()
    page.questions.forEachIndexed { index, question ->
        val raw = answers[index]?.trim().orEmpty()
        if (raw.isBlank()) return@forEachIndexed
        val submitValue = CxSelfTestAi.submitValue(question, raw)
        page.answerFields(question.id).forEach { fields[it] = submitValue }
    }
    return fields
}

/** 单题暂存结果 + 回写了最新 enc/remainTime/lastUpdateTime 的页面副本。 */
data class CxSelfTestSaveOutcome(
    val result: CxSelfTestSubmitResult,
    val page: CxSelfTestAnswerPage,
)

/**
 * 暂存成功后把服务端返回的 enc / remainTimeParam / lastUpdateTime 写回工作副本。
 *
 * 旧项目 `exam.py save_answer()` 明确用响应 `data` 的三段更新后续请求参数；
 * 不回写就会一直拿旧 enc，交卷时服务端认不出这份答卷（空卷）。
 */
fun CxSelfTestAnswerPage.applySaveResult(
    result: CxSelfTestSubmitResult,
): CxSelfTestAnswerPage {
    if (!result.ok) return this
    return copy(
        enc = result.enc.ifBlank { enc },
        remainTimeParam = result.remainTimeParam.ifBlank { remainTimeParam },
        lastUpdateTime = result.lastUpdateTime.ifBlank { lastUpdateTime },
    )
}

/** 一道题暂存时要提交的原始答案（选项 value 映射与交卷字段同一套规则）。 */
fun saveAnswerValue(question: CxSelfTestQuestion, raw: String): String =
    CxSelfTestAi.submitValue(question, raw.trim())

/** 流式思考/正文的纯状态累加，便于单测。 */
data class CxSelfTestStreamState(
    val reasoning: String = "",
    val content: String = "",
)

fun appendReasoning(state: CxSelfTestStreamState, delta: String): CxSelfTestStreamState =
    state.copy(reasoning = state.reasoning + delta)

fun appendContent(state: CxSelfTestStreamState, delta: String): CxSelfTestStreamState =
    state.copy(content = state.content + delta)

/** 答卷快照编解码（rememberSaveable 用，JSON 字符串）。 */
fun encodeAnswersSnapshot(answers: Map<Int, String>): String {
    val json = org.json.JSONObject()
    answers.forEach { (index, value) -> if (value.isNotBlank()) json.put(index.toString(), value) }
    return json.toString()
}

fun decodeAnswersSnapshot(raw: String?): Map<Int, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    val json = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return emptyMap()
    val result = LinkedHashMap<Int, String>()
    json.keys().forEach { key ->
        val index = key.toIntOrNull() ?: return@forEach
        val value = json.optString(key)
        if (value.isNotBlank()) result[index] = value
    }
    return result
}