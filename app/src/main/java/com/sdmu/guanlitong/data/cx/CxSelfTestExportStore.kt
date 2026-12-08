package com.sdmu.guanlitong.data.cx

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 已导出自测的本地库（SharedPreferences）。
 *
 * 按账号过滤；只存题目内容与正确答案，不含 Cookie/答题记录 id 等会话信息。
 */
class CxSelfTestExportStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(accountKey: String): List<CxSelfTestExport> =
        decodeExports(prefs.getString(KEY, null))
            .filter { accountKey.isBlank() || it.accountKey == accountKey }
            .sortedByDescending { it.exportedAtMs }

    fun find(accountKey: String, id: String): CxSelfTestExport? =
        list(accountKey).firstOrNull { it.id == id }

    @Synchronized
    fun save(export: CxSelfTestExport) {
        val all = decodeExports(prefs.getString(KEY, null))
            .filterNot { it.id == export.id }
        prefs.edit().putString(KEY, encodeExports(all + export)).apply()
    }

    @Synchronized
    fun delete(accountKey: String, id: String) {
        val all = decodeExports(prefs.getString(KEY, null))
            .filterNot { it.id == id && (accountKey.isBlank() || it.accountKey == accountKey) }
        prefs.edit().putString(KEY, encodeExports(all)).apply()
    }

    private companion object {
        const val PREFS = "cx_selftest_exports"
        const val KEY = "exports"
    }
}

internal fun encodeExports(exports: List<CxSelfTestExport>): String {
    val array = JSONArray()
    exports.forEach { e ->
        val questions = JSONArray()
        e.questions.forEach { q ->
            questions.put(
                JSONObject()
                    .put("index", q.index)
                    .put("type", q.type)
                    .put("title", q.title)
                    .put("options", JSONArray(q.options))
                    .put("correctAnswer", q.correctAnswer)
                    .put("analysis", q.analysis)
                    .put("difficulty", q.difficulty),
            )
        }
        array.put(
            JSONObject()
                .put("id", e.id)
                .put("accountKey", e.accountKey)
                .put("courseName", e.courseName)
                .put("title", e.title)
                .put("exportedAtMs", e.exportedAtMs)
                .put("questions", questions),
        )
    }
    return array.toString()
}

internal fun decodeExports(raw: String?): List<CxSelfTestExport> {
    if (raw.isNullOrBlank()) return emptyList()
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    val result = ArrayList<CxSelfTestExport>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val qArr = obj.optJSONArray("questions") ?: JSONArray()
        val questions = ArrayList<CxSelfTestExportQuestion>(qArr.length())
        for (j in 0 until qArr.length()) {
            val q = qArr.optJSONObject(j) ?: continue
            val opts = q.optJSONArray("options") ?: JSONArray()
            questions += CxSelfTestExportQuestion(
                index = q.optInt("index"),
                type = q.optString("type"),
                title = q.optString("title"),
                options = (0 until opts.length()).map { opts.optString(it) },
                correctAnswer = q.optString("correctAnswer"),
                analysis = q.optString("analysis"),
                difficulty = q.optString("difficulty"),
            )
        }
        result += CxSelfTestExport(
            id = obj.optString("id"),
            accountKey = obj.optString("accountKey"),
            courseName = obj.optString("courseName"),
            title = obj.optString("title"),
            exportedAtMs = obj.optLong("exportedAtMs"),
            questions = questions,
        )
    }
    return result
}
