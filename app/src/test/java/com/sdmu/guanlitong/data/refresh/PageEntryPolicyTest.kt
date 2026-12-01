package com.sdmu.guanlitong.data.refresh

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

class PageEntryPolicyTest {

    @Test fun `first page instance forces one refresh`() {
        assertTrue(PageEntryPolicy.shouldForce(entryConsumed = false))
    }

    @Test fun `recomposition rotation and reentry with consumed marker do not force`() {
        assertFalse(PageEntryPolicy.shouldForce(entryConsumed = true))
    }

    @Test fun `page entry shows cache then forces once while rotation reuses ttl`() = runBlocking {
        val now = 1_000_000L
        val history = MemoryHistory()
        var calls = 0
        val source = object : CacheRefreshSource<String> {
            override val key = "courses"
            override fun identity() = RefreshIdentity("official", "origin", "account")
            override fun cached(identity: RefreshIdentity) = CachedValue("cached", now)
            override suspend fun fetch(identity: RefreshIdentity): CachedValue<String> {
                calls++
                return CachedValue("network", now)
            }
        }
        val coordinator = RefreshCoordinator(history, clock = { now })
        coordinator.register(source)
        assertEquals("cached", coordinator.cached<String>("courses")?.value)

        val first = coordinator.refresh<String>("courses", PageEntryPolicy.shouldForce(false))
        assertEquals("network", (first as RefreshResult.Updated<String>).cached.value)
        assertEquals(1, calls)

        val afterRotation = coordinator.refresh<String>("courses", PageEntryPolicy.shouldForce(true))
        assertTrue(afterRotation is RefreshResult.Fresh)
        assertEquals(1, calls)
    }

    private class MemoryHistory : RefreshHistoryStore {
        private val values = ConcurrentHashMap<String, RefreshTimestamps>()
        override fun read(key: String) = values[key] ?: RefreshTimestamps()
        override fun markAttempt(key: String, at: Long) {
            values[key] = read(key).copy(lastAttempt = at)
        }
        override fun markSuccess(key: String, at: Long) {
            values[key] = RefreshTimestamps(lastSuccess = at)
        }
        override fun invalidate(key: String) {
            values.remove(key)
        }
    }
}
