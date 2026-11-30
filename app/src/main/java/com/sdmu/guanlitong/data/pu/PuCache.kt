package com.sdmu.guanlitong.data.pu

import android.content.Context
import com.sdmu.guanlitong.data.CacheShelf
import com.sdmu.guanlitong.data.CacheVersion
import com.sdmu.guanlitong.data.SharedPrefsShelf
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class CachedPu(
    val activities: List<PuActivity>,
    val totalCredit: Double,
    val savedAt: Long,
)

/**
 * 第二课堂本地缓存（桌面小组件与概览卡片的慢速读取口）。
 *
 * 保存首页活动列表与总学时；活动页拉取第一页成功时写、桌面预热也写。
 * [peek] 永远只读本地，不发请求。
 */
object PuCache {

    private const val PREFS = "pu_snapshot_cache"

    private val versionState = CacheVersion()
    val version: StateFlow<Int> = versionState.value

    @Volatile
    private var store: PuCacheData? = null

    private fun store(context: Context): PuCacheData =
        store ?: synchronized(this) {
            store ?: PuCacheData(
                shelf = SharedPrefsShelf(context, PREFS),
                version = versionState,
            ).also { store = it }
        }

    fun peek(context: Context, account: String = PuCredStore(context).account.orEmpty()): CachedPu? =
        store(context).peek(account)

    fun save(
        context: Context,
        activities: List<PuActivity>,
        totalCredit: Double,
        account: String = "",
    ): CachedPu = store(context).save(activities, totalCredit, account)

    fun clear(context: Context) = store(context).clear()
}

/** 缓存读写逻辑，脱离 Android 运行时，便于单测版本号。 */
internal class PuCacheData(
    private val shelf: CacheShelf,
    val version: CacheVersion,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private var memory: CachedPu? = null
    private var memoryAccount: String? = null

    fun peek(account: String = ""): CachedPu? {
        synchronized(this) {
            if (memoryAccount == account) return memory
            val raw = shelf.get(KEY) ?: return null
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            if (root.optString("account") != account) return null
            val decoded = runCatching { decode(root) }.getOrNull() ?: return null
            memory = decoded
            memoryAccount = account
            return decoded
        }
    }

    fun save(activities: List<PuActivity>, totalCredit: Double, account: String = ""): CachedPu {
        val cached = CachedPu(
            activities = activities,
            totalCredit = totalCredit,
            savedAt = clock(),
        )
        synchronized(this) {
            memory = cached
            memoryAccount = account
            runCatching { shelf.put(KEY, encode(cached, account).toString()) }
            version.bump()
        }
        return cached
    }

    fun clear() {
        synchronized(this) {
            memory = null
            memoryAccount = null
            shelf.clear()
            version.bump()
        }
    }

    private fun encode(cached: CachedPu, account: String): JSONObject = JSONObject().apply {
        put("savedAt", cached.savedAt)
        put("account", account)
        put("totalCredit", cached.totalCredit)
        put("activities", JSONArray().apply {
            cached.activities.forEach { put(it.raw) }
        })
    }

    private fun decode(root: JSONObject): CachedPu {
        val array = root.optJSONArray("activities") ?: JSONArray()
        val activities = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(item.toActivity())
            }
        }
        return CachedPu(
            activities = activities,
            totalCredit = root.optDouble("totalCredit", 0.0),
            savedAt = root.optLong("savedAt", 0L),
        )
    }

    private companion object {
        const val KEY = "snapshot"
    }
}