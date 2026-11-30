package com.sdmu.guanlitong.data.refresh

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** 缓存身份只参与内存索引；持久化保存不可逆摘要，避免写入账号、Cookie 或完整 URL。 */
data class RefreshIdentity(val source: String, val origin: String = "", val account: String = "") {
    val stableKey: String get() = "$source|$origin|$account"
}

data class CachedValue<T>(val value: T, val savedAt: Long)

/**
 * 一个缓存数据源的全部职责。注册后，冷启动、页面、桌面都通过协调器调用同一实现。
 * 实现缓存时必须同时校验当前身份，不能只把身份用于协调器 key。
 */
interface CacheRefreshSource<T : Any> {
    val key: String
    val startup: Boolean get() = true
    fun identity(): RefreshIdentity?
    /** 已保存登录状态但会话暂时失效；用于与真正未登录区分。 */
    fun loginUnavailable(): Boolean = false
    fun cached(identity: RefreshIdentity): CachedValue<T>?
    /** 网络返回后、落盘前再次核对，防止旧请求覆盖刚切换的账号。 */
    fun isCurrent(identity: RefreshIdentity): Boolean = this.identity() == identity
    /** 网络成功并完整落盘后才返回；失败必须上抛，由协调器统一记冷却。 */
    suspend fun fetch(identity: RefreshIdentity): CachedValue<T>
}

sealed interface RefreshResult<out T> {
    data class Fresh<T>(val cached: CachedValue<T>) : RefreshResult<T>
    data class Updated<T>(val cached: CachedValue<T>) : RefreshResult<T>
    data class Failed<T>(val cached: CachedValue<T>?, val error: Throwable) : RefreshResult<T>
    data object NotLoggedIn : RefreshResult<Nothing>
}

data class RefreshTimestamps(val lastAttempt: Long = 0L, val lastSuccess: Long = 0L)

interface RefreshHistoryStore {
    fun read(key: String): RefreshTimestamps
    fun markAttempt(key: String, at: Long)
    fun markSuccess(key: String, at: Long)
    fun invalidate(key: String)
}

class SharedPreferencesRefreshHistory(context: Context) : RefreshHistoryStore {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences("cache_refresh_history", Context.MODE_PRIVATE)

    override fun read(key: String): RefreshTimestamps = RefreshTimestamps(
        lastAttempt = prefs.getLong("attempt:$key", 0L),
        lastSuccess = prefs.getLong("success:$key", 0L),
    )

    override fun markAttempt(key: String, at: Long) {
        prefs.edit().putLong("attempt:$key", at).apply()
    }

    override fun markSuccess(key: String, at: Long) {
        prefs.edit().putLong("success:$key", at).remove("attempt:$key").apply()
    }

    override fun invalidate(key: String) {
        prefs.edit().remove("success:$key").remove("attempt:$key").apply()
    }
}

/** 纯逻辑决策；时钟回拨时不会把数据永久视为新鲜。 */
object RefreshGatePolicy {
    const val DEFAULT_TTL_MS = 30 * 60_000L
    const val FAILURE_COOLDOWN_MS = 5 * 60_000L

    fun shouldFetch(
        timestamps: RefreshTimestamps,
        now: Long,
        force: Boolean,
        ttlMs: Long = DEFAULT_TTL_MS,
        cooldownMs: Long = FAILURE_COOLDOWN_MS,
    ): Boolean {
        if (force) return true
        if (timestamps.lastAttempt > timestamps.lastSuccess) {
            val age = now - timestamps.lastAttempt
            if (age in 0 until cooldownMs) return false
        }
        if (timestamps.lastSuccess > 0) {
            val age = now - timestamps.lastSuccess
            if (age in 0 until ttlMs) return false
        }
        return true
    }
}

/** 同资源 single-flight；任务由协调器的长生命周期 scope 持有，页面离开不取消真实拉取。 */
class RefreshCoordinator(
    private val history: RefreshHistoryStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = RefreshGatePolicy.DEFAULT_TTL_MS,
    private val cooldownMs: Long = RefreshGatePolicy.FAILURE_COOLDOWN_MS,
) {
    private val lock = Any()
    private val sources = linkedMapOf<String, CacheRefreshSource<*>>()
    private val flights = mutableMapOf<String, Deferred<RefreshResult<*>>>()
    private val invalidations = mutableMapOf<String, Long>()
    private val confirmedAfterInvalidation = mutableSetOf<String>()
    @Volatile private var accountGeneration: String? = null

    fun register(source: CacheRefreshSource<*>) {
        require(source.key.isNotBlank()) { "数据源 key 不能为空" }
        synchronized(lock) {
            require(sources.put(source.key, source) == null) { "重复注册数据源：${source.key}" }
        }
    }

    fun keys(): Set<String> = synchronized(lock) { sources.keys.toSet() }

    /** 登录代次变化时让已有资源失效；真实缓存仍按身份隔离。 */
    fun onAccountsChanged(generation: String) {
        if (accountGeneration == generation) return
        val previous = accountGeneration
        accountGeneration = generation
        if (previous == null) return
        synchronized(lock) { sources.keys.toList() }.forEach(::invalidate)
    }

    fun invalidate(key: String) {
        val at = clock()
        synchronized(lock) {
            invalidations[key] = at
            confirmedAfterInvalidation.removeAll { it.startsWith("$key:") }
        }
        // 保留 success 时间供一次性失效比较；只清冷却，避免登录变化后仍被旧失败挡住。
    }

    fun <T : Any> cached(key: String): CachedValue<T>? {
        @Suppress("UNCHECKED_CAST")
        val source = synchronized(lock) { sources[key] } as? CacheRefreshSource<T>
            ?: throw IllegalArgumentException("未注册数据源")
        val identity = source.identity() ?: return null
        return source.cached(identity)
    }

    fun <T : Any> request(key: String, force: Boolean = false): Deferred<RefreshResult<T>> {
        @Suppress("UNCHECKED_CAST")
        val source = synchronized(lock) { sources[key] } as? CacheRefreshSource<T>
            ?: throw IllegalArgumentException("未注册数据源")
        val identity = source.identity() ?: return CompletableDeferred(
            if (source.loginUnavailable()) RefreshResult.Failed(null, IllegalStateException("登录已过期，请重新登录"))
            else RefreshResult.NotLoggedIn,
        )
        val resource = "${source.key}:${identity.stableKey.hashCode().toUInt().toString(16)}"
        val task = synchronized(lock) {
            // 手动刷新也只合并同一资源的在途请求；没有在途任务时才按 force 立即发起。
            flights[resource]?.let {
                @Suppress("UNCHECKED_CAST")
                return it as Deferred<RefreshResult<T>>
            }
            val started = scope.async { runSource(source, identity, resource, force) }
            flights[resource] = started
            started.invokeOnCompletion {
                synchronized(lock) { if (flights[resource] === started) flights.remove(resource) }
            }
            started
        }
        @Suppress("UNCHECKED_CAST")
        return task as Deferred<RefreshResult<T>>
    }

    suspend fun <T : Any> refresh(key: String, force: Boolean = false): RefreshResult<T> =
        request<T>(key, force).await()

    /** 各服务独立失败；一个源异常不影响其它启动预热。 */
    fun prewarmStartup(only: Set<String>? = null): Deferred<List<Pair<String, RefreshResult<*>>>> = scope.async {
        coroutineScope {
            (only ?: keys()).mapNotNull { key ->
                synchronized(lock) { sources[key] }?.takeIf { it.startup }?.let {
                    async {
                        val result = runCatching { request<Any>(key).await() }.getOrElse { error ->
                            if (error is CancellationException) throw error
                            RefreshResult.Failed(null, error)
                        }
                        key to result
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun <T : Any> runSource(
        source: CacheRefreshSource<T>,
        identity: RefreshIdentity,
        resource: String,
        force: Boolean,
    ): RefreshResult<T> {
        val cached = source.cached(identity)
        val now = clock()
        val invalidatedAt = synchronized(lock) { invalidations[source.key] ?: 0L }
        val confirmed = synchronized(lock) { confirmedAfterInvalidation.contains(resource) }
        val cacheInvalidated = !confirmed && cached != null && invalidatedAt > 0L && cached.savedAt <= invalidatedAt
        val timestamps = history.read(resource).let {
            if (cacheInvalidated || (!confirmed && invalidatedAt > 0L && it.lastSuccess <= invalidatedAt)) {
                it.copy(lastAttempt = 0L, lastSuccess = 0L)
            } else it
        }
        if (!RefreshGatePolicy.shouldFetch(timestamps, now, force, ttlMs, cooldownMs) && cached != null) {
            return RefreshResult.Fresh(cached)
        }
        history.markAttempt(resource, now)
        return try {
            val updated = source.fetch(identity)
            if (!source.isCurrent(identity)) return RefreshResult.Failed(cached, IllegalStateException("账号已切换，已丢弃旧请求"))
            val invalidatedAt = synchronized(lock) { invalidations[source.key] ?: 0L }
            history.markSuccess(resource, clock())
            synchronized(lock) { if (invalidatedAt > 0L) confirmedAfterInvalidation += resource }
            RefreshResult.Updated(updated)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            RefreshResult.Failed(cached, error)
        }
    }
}
