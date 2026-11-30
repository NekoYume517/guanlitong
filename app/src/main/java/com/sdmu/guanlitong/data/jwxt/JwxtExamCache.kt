package com.sdmu.guanlitong.data.jwxt

import android.content.Context
import com.sdmu.guanlitong.data.CacheShelf
import com.sdmu.guanlitong.data.CacheVersion
import com.sdmu.guanlitong.data.SharedPrefsShelf
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class CachedExams(
    val exams: List<ExamItem>,
    val savedAt: Long,
)

/**
 * 考试安排本地缓存（概览「现在可以做」只读它）。
 *
 * 按来源 + 教务数据根地址 + 账号名分 key，官方与抢课助手、换账号都互不覆盖；
 * [peek] 永远只读本地，坏数据按「没有缓存」处理，不影响卡片其它规则。
 */
object JwxtExamCache {

    private const val PREFS = "jwxt_exams_cache"

    private val versionState = CacheVersion()
    val version: StateFlow<Int> = versionState.value

    @Volatile
    private var store: JwxtExamCacheData? = null

    private fun store(context: Context): JwxtExamCacheData =
        store ?: synchronized(this) {
            store ?: JwxtExamCacheData(
                shelf = SharedPrefsShelf(context, PREFS),
                version = versionState,
            ).also { store = it }
        }

    fun peek(context: Context, source: String, origin: String, account: String): CachedExams? =
        store(context).peek(source, origin, account)

    fun save(
        context: Context,
        source: String,
        origin: String,
        account: String,
        exams: List<ExamItem>,
    ): CachedExams = store(context).save(source, origin, account, exams)

    fun clear(context: Context) = store(context).clear()
}

/** 缓存读写逻辑，脱离 Android 运行时，便于单测隔离与容错。 */
internal class JwxtExamCacheData(
    private val shelf: CacheShelf,
    val version: CacheVersion,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private var memory: CachedExams? = null
    private var memoryKey: String? = null

    fun peek(source: String, origin: String, account: String): CachedExams? {
        if (account.isBlank()) return null
        val key = cacheKey(source, origin, account)
        synchronized(this) {
            if (memoryKey == key) return memory
            val raw = shelf.get(key) ?: return null
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            if (root.optString("source") != source) return null
            if (root.optString("origin") != origin) return null
            if (root.optString("account") != account) return null
            val decoded = runCatching { decode(root) }.getOrNull() ?: return null
            memory = decoded
            memoryKey = key
            return decoded
        }
    }

    fun save(source: String, origin: String, account: String, exams: List<ExamItem>): CachedExams {
        // 没有活动账号就不落盘：退出登录后不留下可被读到的旧考试。
        if (account.isBlank()) return CachedExams(exams = exams, savedAt = clock())
        val cached = CachedExams(exams = exams, savedAt = clock())
        val key = cacheKey(source, origin, account)
        synchronized(this) {
            memory = cached
            memoryKey = key
            runCatching { shelf.put(key, encode(source, origin, account, cached).toString()) }
            version.bump()
        }
        return cached
    }

    fun clear() {
        synchronized(this) {
            memory = null
            memoryKey = null
            shelf.clear()
            version.bump()
        }
    }

    private fun cacheKey(source: String, origin: String, account: String): String =
        "exams_" + Integer.toHexString("$source|$origin|$account".hashCode())

    private fun encode(
        source: String,
        origin: String,
        account: String,
        cached: CachedExams,
    ): JSONObject =
        JSONObject().apply {
            put("source", source)
            put("origin", origin)
            put("account", account)
            put("savedAt", cached.savedAt)
            put("exams", JSONArray().apply {
                cached.exams.forEach { exam ->
                    put(JSONObject().apply {
                        put("name", exam.name)
                        put("timeText", exam.timeText)
                        put("date", exam.date)
                        put("start", exam.start)
                        put("end", exam.end)
                        put("location", exam.location)
                        put("type", exam.type)
                        put("teacher", exam.teacher)
                        put("campus", exam.campus)
                        put("semester", exam.semester)
                    })
                }
            })
        }

    private fun decode(root: JSONObject): CachedExams {
        val array = root.optJSONArray("exams") ?: JSONArray()
        val exams = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(
                    ExamItem(
                        name = item.optString("name"),
                        timeText = item.optString("timeText"),
                        date = item.optString("date"),
                        start = item.optString("start"),
                        end = item.optString("end"),
                        location = item.optString("location"),
                        type = item.optString("type"),
                        teacher = item.optString("teacher"),
                        campus = item.optString("campus"),
                        semester = item.optString("semester"),
                    )
                )
            }
        }
        return CachedExams(exams = exams, savedAt = root.optLong("savedAt", 0L))
    }
}