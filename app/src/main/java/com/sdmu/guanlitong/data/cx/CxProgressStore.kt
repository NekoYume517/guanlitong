package com.sdmu.guanlitong.data.cx

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 学习通一门课的进度记录。
 *
 * 只保留课程身份、通过/总任务点、未通过章节数与保存时间；不写 personId、Cookie、
 * 密码或任何请求凭据。
 */
data class CxProgressRecord(
    val courseId: String,
    val clazzId: String,
    val name: String,
    val passed: Int,
    val total: Int,
    val unpassedChapters: Int,
    val savedAt: Long,
) {
    /** 只有「有可靠 total 且 7 天内同步过」才参与落后判定。 */
    fun isFresh(nowMs: Long): Boolean =
        total > 0 && savedAt > 0 && nowMs - savedAt <= STALE_MS

    companion object {
        const val STALE_MS = 7L * 24 * 60 * 60 * 1000
    }
}

/**
 * 学习通课程进度的轻量本地持久化，按 [signAccountKey] 隔离账号。
 *
 * 每条记录由章节扫描或刷课结束回写；拿不到可靠 total 的入口不写，避免猜进度。
 */
object CxProgressStore {

    private const val PREFS = "cx_progress"
    private const val KEY_PREFIX = "courses_"

    fun load(context: Context, accountKey: String): List<CxProgressRecord> {
        if (accountKey.isBlank()) return emptyList()
        val raw = prefs(context).getString(KEY_PREFIX + accountKey, null) ?: return emptyList()
        return CxProgressCodec.decode(raw)
    }

    /** 同一 courseId + clazzId 覆盖旧记录，其余课程保留。 */
    fun save(context: Context, accountKey: String, record: CxProgressRecord) {
        if (accountKey.isBlank()) return
        val next = (load(context, accountKey)
            .filterNot { it.courseId == record.courseId && it.clazzId == record.clazzId } + record)
        prefs(context).edit()
            .putString(KEY_PREFIX + accountKey, CxProgressCodec.encode(next))
            .apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** 学习通进度记录的 JSON 编解码；坏记录单独丢弃。 */
object CxProgressCodec {

    fun encode(records: List<CxProgressRecord>): String = JSONArray().apply {
        records.forEach { record ->
            put(JSONObject().apply {
                put("courseId", record.courseId)
                put("clazzId", record.clazzId)
                put("name", record.name)
                put("passed", record.passed)
                put("total", record.total)
                put("unpassedChapters", record.unpassedChapters)
                put("savedAt", record.savedAt)
            })
        }
    }.toString()

    fun decode(raw: String?): List<CxProgressRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val courseId = item.optString("courseId")
                    val clazzId = item.optString("clazzId")
                    if (courseId.isBlank() || clazzId.isBlank()) continue
                    val total = item.optInt("total", 0)
                    if (total <= 0) continue
                    add(
                        CxProgressRecord(
                            courseId = courseId,
                            clazzId = clazzId,
                            name = item.optString("name"),
                            passed = item.optInt("passed", 0).coerceIn(0, total),
                            total = total,
                            unpassedChapters = item.optInt("unpassedChapters", 0).coerceAtLeast(0),
                            savedAt = item.optLong("savedAt", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
