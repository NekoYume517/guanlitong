package com.sdmu.guanlitong.data.cx

import android.content.Context
import org.json.JSONObject

/** 本地答卷草稿：只存答案 qid→文本、当前页、更新时间；不含 token/enc。 */
data class CxSelfTestAnswerDraft(
    val answers: Map<String, String>,
    val currentPage: Int,
    val updatedAtMs: Long,
)

/**
 * 自测答卷草稿（SharedPreferences）。退出页面/Activity 销毁后重新进入可恢复。
 *
 * 与整卷预览缓存同一个 prefs 文件，但键独立；TTL 90 分钟（略长于预览缓存 45 分钟）。
 */
class CxSelfTestDraftStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(
        courseId: String,
        clazzId: String,
        examId: String,
        answers: Map<String, String>,
        currentPage: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val nonBlank = answers.filterValues { it.isNotBlank() }
        if (nonBlank.isEmpty() && currentPage <= 0) {
            clear(courseId, clazzId, examId)
            return
        }
        prefs.edit()
            .putString(key(courseId, clazzId, examId), encodeDraft(nonBlank, currentPage, nowMs))
            .apply()
    }

    fun load(
        courseId: String,
        clazzId: String,
        examId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): CxSelfTestAnswerDraft? {
        val raw = prefs.getString(key(courseId, clazzId, examId), null) ?: return null
        val draft = decodeDraft(raw) ?: run {
            clear(courseId, clazzId, examId)
            return null
        }
        if (draft.updatedAtMs <= 0 || nowMs - draft.updatedAtMs > TTL_MS) {
            clear(courseId, clazzId, examId)
            return null
        }
        return draft
    }

    fun clear(courseId: String, clazzId: String, examId: String) {
        prefs.edit().remove(key(courseId, clazzId, examId)).apply()
    }

    private fun key(courseId: String, clazzId: String, examId: String) =
        "draft:$courseId:$clazzId:$examId"

    companion object {
        private const val PREFS = "guanlitong_cx_selftest"
        const val TTL_MS = 90 * 60 * 1000L
    }
}

internal fun encodeDraft(answers: Map<String, String>, currentPage: Int, updatedAtMs: Long): String {
    val answerJson = JSONObject()
    answers.forEach { (qid, value) -> answerJson.put(qid, value) }
    return JSONObject()
        .put("answers", answerJson)
        .put("currentPage", currentPage)
        .put("updatedAt", updatedAtMs)
        .toString()
}

internal fun decodeDraft(raw: String?): CxSelfTestAnswerDraft? {
    if (raw.isNullOrBlank()) return null
    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val answerJson = json.optJSONObject("answers") ?: JSONObject()
    val answers = LinkedHashMap<String, String>()
    answerJson.keys().forEach { qid ->
        val value = answerJson.optString(qid)
        if (value.isNotBlank()) answers[qid] = value
    }
    return CxSelfTestAnswerDraft(
        answers = answers,
        currentPage = json.optInt("currentPage", 0),
        updatedAtMs = json.optLong("updatedAt", 0),
    )
}

/**
 * 草稿合并到当前页：**本地草稿优先**（非空即覆盖页面初始值）；
 * 页面/草稿为空的题保持原状，互相不覆盖。
 */
fun mergeDraftIntoAnswers(
    page: CxSelfTestAnswerPage,
    existing: Map<Int, String>,
    draft: CxSelfTestAnswerDraft?,
): Map<Int, String> {
    val merged = LinkedHashMap(existing)
    if (draft == null) return merged
    page.questions.forEachIndexed { index, question ->
        val draftValue = draft.answers[question.id]?.trim().orEmpty()
        if (draftValue.isNotBlank()) merged[index] = draftValue
    }
    return merged
}

/**
 * 从整卷页解析出的服务端暂存答案（隐藏域）生成初始答案：
 * `answer<qid>`/`answers<qid>` 已在 question.existingAnswer；填空取 answerEditor<...>。
 */
fun initialAnswersFromPage(page: CxSelfTestAnswerPage): Map<Int, String> {
    val result = LinkedHashMap<Int, String>()
    page.questions.forEachIndexed { index, question ->
        val fillValue = page.formInputs
            .filterKeys { it.startsWith("answerEditor${question.id}") }
            .values
            .filter { it.isNotBlank() }
            .joinToString("|")
        val value = when {
            question.type == CxSelfTestQType.FILL && fillValue.isNotBlank() -> fillValue
            question.existingAnswer.isNotBlank() -> question.existingAnswer
            else -> ""
        }
        if (value.isNotBlank()) result[index] = value
    }
    return result
}