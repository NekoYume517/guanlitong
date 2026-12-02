package com.sdmu.guanlitong.data.zhs

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 刷分记忆的存取面。真机用 [ZhsExamStore]，单测用内存实现。 */
interface ZhsExamMemoryStore {
    fun load(scope: String): ZhsExamMemory

    fun save(scope: String, memory: ZhsExamMemory)
}

/**
 * 单元测试刷题的本地记忆。
 *
 * 只记两样东西，都按「账号 + 课程 + 试卷 + 题干」隔离：
 * - **对题答案**：题干 → 正确选项的**文本**。选项在每次发卷时会重新排序，
 *   记文本才能跨轮复用；记选项 id 会答错。
 * - **错题组合**：题干 → 已试过且判错的组合，避免反复撞同一组。
 *
 * 不写 Cookie、票据或密钥；key 带账号，换号或退出后自然读不到。
 */
class ZhsExamStore(context: Context) : ZhsExamMemoryStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(scope: String): ZhsExamMemory {
        val raw = prefs.getString(scope, null) ?: return ZhsExamMemory()
        return ZhsExamMemoryCodec.decode(raw)
    }

    override fun save(scope: String, memory: ZhsExamMemory) {
        prefs.edit().putString(scope, ZhsExamMemoryCodec.encode(memory)).apply()
    }

    fun clear(scope: String) {
        prefs.edit().remove(scope).apply()
    }

    private companion object {
        const val PREFS = "zhs_exam_memory"
    }
}

/** 记忆的序列化：与存储解耦，方便单测直接覆盖「账号隔离」「空值回退」这些分支。 */
internal object ZhsExamMemoryCodec {

    /** 记忆作用域：账号 + 课程 + 试卷。任何一项不同都不共享。 */
    fun scopeKey(account: String, courseId: Long, stuExamId: String): String =
        "${account.ifBlank { "anonymous" }}|$courseId|$stuExamId"

    fun encode(memory: ZhsExamMemory): String {
        val correct = JSONObject()
        memory.correct.forEach { (title, texts) -> correct.put(title, JSONArray(texts)) }
        val tried = JSONObject()
        memory.tried.forEach { (title, combos) ->
            val array = JSONArray()
            combos.forEach { combo -> array.put(JSONArray(combo)) }
            tried.put(title, array)
        }
        return JSONObject().put("correct", correct).put("tried", tried).toString()
    }

    fun decode(raw: String): ZhsExamMemory = runCatching {
        val json = JSONObject(raw)
        ZhsExamMemory(
            correct = readMap(json.optJSONObject("correct")),
            tried = readTried(json.optJSONObject("tried")),
        )
    }.getOrDefault(ZhsExamMemory())

    private fun readMap(json: JSONObject?): Map<String, List<String>> {
        if (json == null) return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        json.keys().forEach { key -> out[key] = readArray(json.optJSONArray(key)) }
        return out
    }

    private fun readTried(json: JSONObject?): Map<String, List<List<String>>> {
        if (json == null) return emptyMap()
        val out = LinkedHashMap<String, List<List<String>>>()
        json.keys().forEach { key ->
            val combos = json.optJSONArray(key) ?: return@forEach
            out[key] = buildList {
                for (i in 0 until combos.length()) add(readArray(combos.optJSONArray(i)))
            }
        }
        return out
    }

    private fun readArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                array.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }
}

/** 一份试卷刷到当前为止的记忆。 */
data class ZhsExamMemory(
    val correct: Map<String, List<String>> = emptyMap(),
    val tried: Map<String, List<List<String>>> = emptyMap(),
) {
    fun correctOf(title: String): List<String>? = correct[title]

    fun triedOf(title: String): List<List<String>> = tried[title].orEmpty()

    fun rememberCorrect(title: String, texts: List<String>): ZhsExamMemory =
        copy(correct = correct + (title to texts))

    fun rememberWrong(title: String, texts: List<String>): ZhsExamMemory {
        val existing = tried[title].orEmpty()
        if (existing.any { it == texts }) return this
        return copy(tried = tried + (title to existing + listOf(texts)))
    }

    fun forgetCorrect(title: String): ZhsExamMemory =
        if (correct.containsKey(title)) copy(correct = correct - title) else this
}

/**
 * 「作业考试 AI 作答」开关。规则与 [com.sdmu.guanlitong.data.cx.CxWorkAiSettings] 对齐：
 * 没有可用模型配置一律关闭；用户手动关掉后持久化关闭。
 */
class ZhsExamAiSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(hasModel: Boolean): Boolean {
        if (!hasModel) return false
        return if (prefs.contains(KEY_ENABLED)) prefs.getBoolean(KEY_ENABLED, true) else true
    }

    fun explicitlySet(): Boolean = prefs.contains(KEY_ENABLED)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private companion object {
        const val PREFS = "zhs_exam_ai"
        const val KEY_ENABLED = "exam_ai_enabled"
    }
}
