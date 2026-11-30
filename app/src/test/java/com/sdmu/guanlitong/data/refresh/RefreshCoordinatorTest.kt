package com.sdmu.guanlitong.data.refresh

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class RefreshCoordinatorTest {
    private val clock = longArrayOf(1_000_000L)
    private val history = MemoryHistory()
    private lateinit var scope: CoroutineScope
    private lateinit var coordinator: RefreshCoordinator

    private fun setup(source: FakeSource) {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        coordinator = RefreshCoordinator(history, scope, clock = { clock[0] })
        source.now = { clock[0] }
        coordinator.register(source)
    }

    @Test fun `ttl fresh entries are shared by all automatic callers`() = runBlocking {
        val source = FakeSource()
        setup(source)
        assertEquals("v1", value(coordinator.refresh("courses")))
        assertEquals(1, source.calls.get())
        clock[0] += 29 * 60_000L
        assertEquals("v1", value(coordinator.refresh("courses")))
        coordinator.prewarmStartup().await()
        assertEquals(1, source.calls.get())
        clock[0] += 60_000L
        assertEquals("v2", value(coordinator.refresh("courses")))
        assertEquals(2, source.calls.get())
        cleanup()
    }

    @Test fun `inflight automatic and forced calls are one request`() = runBlocking {
        val source = FakeSource(blockFirst = true)
        setup(source)
        val first = coordinator.request<String>("courses")
        val other = coordinator.request<String>("courses", force = true)
        assertSame(first, other)
        source.release.complete(Unit)
        assertEquals("v1", value(first.await()))
        assertEquals("v1", value(other.await()))
        assertEquals(1, source.calls.get())
        // 在途任务结束后，用户再次手动刷新仍可绕过 30 分钟 TTL。
        assertEquals("v2", value(coordinator.refresh("courses", force = true)))
        assertEquals(2, source.calls.get())
        cleanup()
    }

    @Test fun `success timestamp persists and cache is reused`() = runBlocking {
        val source = FakeSource()
        setup(source)
        coordinator.refresh<String>("courses")
        val next = FakeSource(cached = source.snapshot)
        next.identityValue = source.identityValue
        setup(next)
        assertTrue(coordinator.refresh<String>("courses") is RefreshResult.Fresh)
        assertEquals(0, next.calls.get())
        cleanup()
    }

    @Test fun `failure keeps old cache and cools down then manual bypasses`() = runBlocking {
        val source = FakeSource()
        setup(source)
        coordinator.refresh<String>("courses")
        clock[0] = history.values.values.first().lastSuccess + RefreshGatePolicy.DEFAULT_TTL_MS
        source.fail = true
        val failed = coordinator.refresh<String>("courses")
        assertTrue(failed is RefreshResult.Failed)
        assertEquals("v1", (failed as RefreshResult.Failed).cached?.value)
        clock[0] += 60_000L
        assertTrue(coordinator.refresh<String>("courses") is RefreshResult.Fresh)
        assertEquals(2, source.calls.get())
        source.fail = false
        assertEquals("v3", value(coordinator.refresh("courses", force = true)))
        assertEquals(3, source.calls.get())
        cleanup()
    }

    @Test fun `automatic retry resumes after failure cooldown`() = runBlocking {
        val source = FakeSource(cached = CachedValue("old", 1000L))
        setup(source)
        source.fail = true
        assertTrue(coordinator.refresh<String>("courses") is RefreshResult.Failed)
        clock[0] += RefreshGatePolicy.FAILURE_COOLDOWN_MS - 1
        coordinator.refresh<String>("courses")
        assertEquals(1, source.calls.get())
        source.fail = false
        clock[0] += 1
        assertEquals("v2", value(coordinator.refresh("courses")))
        assertEquals(2, source.calls.get())
        cleanup()
    }

    @Test fun `identity and origin are isolated`() = runBlocking {
        val source = FakeSource()
        setup(source)
        source.identityValue = RefreshIdentity("official", "origin-a", "account-a")
        assertEquals("v1", value(coordinator.refresh("courses")))
        source.identityValue = RefreshIdentity("grab", "origin-b", "account-b")
        assertEquals("v2", value(coordinator.refresh("courses")))
        source.identityValue = RefreshIdentity("official", "origin-a", "account-a")
        assertTrue(coordinator.refresh<String>("courses") is RefreshResult.Fresh)
        assertEquals(2, source.calls.get())
        cleanup()
    }

    @Test fun `account change invalidates freshness`() = runBlocking {
        val source = FakeSource()
        setup(source)
        coordinator.onAccountsChanged("generation-a")
        coordinator.refresh<String>("courses")
        coordinator.onAccountsChanged("generation-b")
        coordinator.refresh<String>("courses")
        coordinator.refresh<String>("courses")
        coordinator.prewarmStartup().await()
        assertEquals(2, source.calls.get())
        coordinator.onAccountsChanged("generation-c")
        coordinator.refresh<String>("courses")
        coordinator.refresh<String>("courses")
        assertEquals(3, source.calls.get())
        cleanup()
    }

    @Test fun `login after cold start refreshes once and logout stops fetching`() = runBlocking {
        val source = FakeSource(loggedIn = false)
        setup(source)
        assertEquals(RefreshResult.NotLoggedIn, coordinator.refresh<String>("courses"))
        assertEquals(0, source.calls.get())
        source.loggedIn = true
        source.identityValue = RefreshIdentity("official", "origin-a", "account-a")
        assertEquals("v1", value(coordinator.refresh("courses")))
        assertEquals(1, source.calls.get())
        coordinator.refresh<String>("courses")
        assertEquals(1, source.calls.get())
        source.loggedIn = false
        assertEquals(RefreshResult.NotLoggedIn, coordinator.refresh<String>("courses"))
        assertEquals(1, source.calls.get())
        cleanup()
    }

    @Test fun `slow request cannot publish after identity changes`() = runBlocking {
        val source = FakeSource(blockFirst = true)
        setup(source)
        val task = coordinator.request<String>("courses")
        source.identityValue = RefreshIdentity("official", "origin-a", "account-b")
        source.release.complete(Unit)
        val result = task.await()
        assertTrue(result is RefreshResult.Failed)
        assertEquals("account-a", source.lastSavedBy)
        assertEquals(0, history.read("courses:${RefreshIdentity("official", "origin-a", "account-b").stableKey.hashCode().toUInt().toString(16)}").lastSuccess)
        cleanup()
    }

    @Test fun `not logged in does not fetch`() = runBlocking {
        val source = FakeSource(loggedIn = false)
        setup(source)
        assertEquals(RefreshResult.NotLoggedIn, coordinator.refresh<String>("courses"))
        assertEquals(0, source.calls.get())
        cleanup()
    }

    private fun value(result: RefreshResult<String>) = when (result) {
        is RefreshResult.Updated -> result.cached.value
        is RefreshResult.Fresh -> result.cached.value
        else -> error("unexpected result")
    }

    private fun cleanup() = scope.cancel()

    private class FakeSource(
        loggedIn: Boolean = true,
        cached: CachedValue<String>? = null,
        private val blockFirst: Boolean = false,
    ) : CacheRefreshSource<String> {
        override val key = "courses"
        var loggedIn = loggedIn
        var identityValue = RefreshIdentity("official", "origin-a", "account-a")
        private val snapshots = ConcurrentHashMap<String, CachedValue<String>>()
        init { cached?.let { snapshots[identityValue.stableKey] = it } }
        var snapshot: CachedValue<String>?
            get() = snapshots[identityValue.stableKey]
            set(value) {
                val key = identityValue.stableKey
                if (value == null) snapshots.remove(key) else snapshots[key] = value
            }
        var now: () -> Long = System::currentTimeMillis
        var fail = false
        var lastSavedBy: String? = null
        val calls = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        override fun identity() = identityValue.takeIf { loggedIn }
        override fun cached(identity: RefreshIdentity): CachedValue<String>? = snapshots[identity.stableKey]
        override suspend fun fetch(identity: RefreshIdentity): CachedValue<String> {
            val call = calls.incrementAndGet()
            if (fail) error("offline")
            if (blockFirst && call == 1) release.await()
            return CachedValue("v$call", now()).also {
                snapshots[identity.stableKey] = it
                lastSavedBy = identity.account
            }
        }
    }

    private class MemoryHistory : RefreshHistoryStore {
        val values = ConcurrentHashMap<String, RefreshTimestamps>()
        override fun read(key: String) = values[key] ?: RefreshTimestamps()
        override fun markAttempt(key: String, at: Long) {
            values[key] = read(key).copy(lastAttempt = at)
        }
        override fun markSuccess(key: String, at: Long) {
            values[key] = RefreshTimestamps(lastAttempt = 0, lastSuccess = at)
        }
        override fun invalidate(key: String) { values.remove(key) }
    }
}
