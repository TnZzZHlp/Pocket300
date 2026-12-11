package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboProfileField
import com.yamibo.pocket300.api.YamiboUserProfile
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
}
