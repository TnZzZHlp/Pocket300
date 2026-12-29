package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboForumPagination
import com.yamibo.pocket300.api.YamiboProfileField
import com.yamibo.pocket300.api.YamiboUserProfile
import com.yamibo.pocket300.api.YamiboUserThread
import com.yamibo.pocket300.api.YamiboUserThreadsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileScreenTest {
    @Test
    fun cachesProfilesWithTtlAndEvictsEldestBeyondLimit() {
        var now = 1_000L
        val cache = UserProfileCacheStore(clockMillis = { now }, ttlMillis = 5_000L, maxEntries = 2)
        val first = YamiboUserProfile("https://example.com/1.jpg", "One", listOf(YamiboProfileField("积分", "10")), "https://example.com/u1", 1)
        val second = YamiboUserProfile("https://example.com/2.jpg", "Two", emptyList(), "https://example.com/u2", 2)
        val third = YamiboUserProfile("https://example.com/3.jpg", "Three", emptyList(), "https://example.com/u3", 3)

        cache.put(1, first)
        assertTrue(cache.isFresh(1))
        assertEquals("One", cache.get(1)?.displayName)

        now += 6_000L
        assertFalse(cache.isFresh(1))
        assertEquals("One", cache.get(1)?.displayName)

        cache.put(2, second)
        cache.put(3, third)
        assertNull(cache.get(1))
        assertEquals("Two", cache.get(2)?.displayName)
        assertEquals("Three", cache.get(3)?.displayName)

        cache.setScope(1)
        assertNull(cache.get(2))
        assertNull(cache.get(3))
    }

    @Test
    fun bothCachesEvictLeastRecentlyReadAndRejectStaleScopeChanges() {
        val profiles = UserProfileCacheStore(maxEntries = 2)
        val threads = UserThreadsCacheStore(maxEntries = 2)
        fun put(uid: Int, scope: Int) {
            profiles.put(uid, YamiboUserProfile("", "User $uid", emptyList(), "", uid), scope)
            threads.put(uid, YamiboUserThreadsPage(uid, emptyList(), YamiboForumPagination(false, 1)), scope)
        }

        profiles.setScope(1)
        threads.setScope(1)
        put(1, 1)
        put(2, 1)
        assertTrue(profiles.isFresh(1))
        assertTrue(threads.isFresh(1))
        put(3, 1)
        assertNull(profiles.get(2))
        assertNull(threads.get(2))

        put(4, 0)
        profiles.remove(1, expectedScopeKey = 0)
        threads.remove(1, expectedScopeKey = 0)
        assertNull(profiles.get(4))
        assertNull(threads.get(4))
        assertTrue(profiles.isFresh(1))
        assertTrue(threads.isFresh(1))
        assertTrue(profiles.isFresh(3))
        assertTrue(threads.isFresh(3))
    }

    @Test
    fun mergesUserThreadPagesWithoutDuplicateIds() {
        val t1 = YamiboUserThread(1, "A", "板块", "2026-01-01", 1, 10, "https://bbs.yamibo.com/thread-1-1-1.html")
        val t2 = YamiboUserThread(2, "B", "板块", "2026-01-02", 2, 20, "https://bbs.yamibo.com/thread-2-1-1.html")
        val t3 = YamiboUserThread(3, "C", "板块", "2026-01-03", 3, 30, "https://bbs.yamibo.com/thread-3-1-1.html")

        val merged = mergeUserThreadPages(listOf(t1, t2), listOf(t2, t3))
        assertEquals(listOf(1, 2, 3), merged.map(YamiboUserThread::id))
    }

    @Test
    fun invalidatesUserThreadsCacheOnScopeChangeAndRemoval() {
        var now = 1_000L
        val cache = UserThreadsCacheStore(clockMillis = { now }, ttlMillis = 5_000L, maxEntries = 2)
        val page = YamiboUserThreadsPage(42, emptyList(), YamiboForumPagination(false, 1))

        cache.put(42, page)
        assertTrue(cache.isFresh(42))
        cache.remove(42)
        assertNull(cache.get(42))

        cache.put(42, page)
        cache.setScope(2)
        assertNull(cache.get(42))

        // Stale in-flight write from old scope must be ignored
        cache.put(42, page, expectedScopeKey = 1)
        assertNull(cache.get(42))
    }
}
