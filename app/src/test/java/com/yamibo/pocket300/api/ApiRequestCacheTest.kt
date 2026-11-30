package com.yamibo.pocket300.api

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ApiRequestCacheTest {
    @Test
    fun returnsCachedValueWithinTtlAndRefreshesAfterExpiry() = runBlocking {
        var now = 1_000L
        val cache = ApiTtlLruCache<String, Int>(
            maxEntries = 4,
            ttlMillis = 5_000L,
            clockMillis = { now },
        )
        var calls = 0

        assertEquals(1, cache.getOrFetch("a") { ++calls })
        now += 4_999L
        assertEquals(1, cache.getOrFetch("a") { ++calls })
        assertEquals(1, calls)

        now += 1L
        assertNull(cache.peek("a"))
        assertEquals(2, cache.getOrFetch("a") { ++calls })
        assertEquals(2, calls)
    }

    @Test
    fun evictsLeastRecentlyUsedEntryWhenCapacityExceeded() = runBlocking {
        val cache = ApiTtlLruCache<String, Int>(maxEntries = 2, ttlMillis = 60_000L)

        cache.put("a", 1)
        cache.put("b", 2)
        assertEquals(1, cache.peek("a"))
        cache.put("c", 3)

        assertEquals(1, cache.peek("a"))
        assertNull(cache.peek("b"))
        assertEquals(3, cache.peek("c"))
    }

    @Test
    fun coalescesConcurrentRequestsForSameKey() = runBlocking {
        val cache = ApiTtlLruCache<String, String>(maxEntries = 4, ttlMillis = 60_000L)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)

        val first = async {
            cache.getOrFetch("same") {
                calls.incrementAndGet()
                started.complete(Unit)
                release.await()
                "loaded"
            }
        }
        started.await()
        val second = async {
            cache.getOrFetch("same") {
                calls.incrementAndGet()
                "unexpected"
            }
        }
        release.complete(Unit)

        assertEquals("loaded", first.await())
        assertEquals("loaded", second.await())
        assertEquals(1, calls.get())
    }

    @Test
    fun bypassesCacheWhenForceRefreshRequestedAndInvalidatesMatches() = runBlocking {
        val cache = ApiTtlLruCache<String, Int>(maxEntries = 4, ttlMillis = 60_000L)
        var calls = 0

        assertEquals(1, cache.getOrFetch("t1-p1") { ++calls })
        assertEquals(2, cache.getOrFetch("t1-p1", forceRefresh = true) { ++calls })
        cache.put("t1-p2", 10)
        cache.put("t2-p1", 20)

        cache.invalidateWhere { it.startsWith("t1-") }

        assertNull(cache.peek("t1-p1"))
        assertNull(cache.peek("t1-p2"))
        assertEquals(20, cache.peek("t2-p1"))
    }
}
