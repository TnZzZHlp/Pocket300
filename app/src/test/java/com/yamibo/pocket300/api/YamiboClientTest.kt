package com.yamibo.pocket300.api

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboClientTest {

    private fun cookie(name: String, value: String): Cookie = Cookie.Builder()
        .name(name)
        .value(value)
        .domain("bbs.yamibo.com")
        .path("/")
        .build()

    private class CountingCookieJar(private val cookies: List<Cookie>) : CookieJar {
        var loadCount = 0
            private set

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            loadCount++
            return cookies
        }
    }

    @Test
    fun discuzAuthScopeKeyReturnsGuestWhenNoValidAuthCookieExists() {
        assertEquals(GUEST_AUTH_SCOPE_KEY, discuzAuthScopeKey(emptyList()))
        assertEquals(GUEST_AUTH_SCOPE_KEY, discuzAuthScopeKey(listOf(cookie("EeqY_2132_auth", ""))))
        assertEquals(GUEST_AUTH_SCOPE_KEY, discuzAuthScopeKey(listOf(cookie("EeqY_2132_auth", "deleted"))))
        assertEquals(GUEST_AUTH_SCOPE_KEY, discuzAuthScopeKey(listOf(cookie("saltkey", "abc"))))
    }

    @Test
    fun discuzAuthScopeKeyIsDeterministicAndDistinguishesDifferentAccounts() {
        val cookieA = cookie("EeqY_2132_auth", "token_user_a")
        val cookieB = cookie("EeqY_2132_auth", "token_user_b")

        val keyA1 = discuzAuthScopeKey(listOf(cookieA))
        val keyA2 = discuzAuthScopeKey(listOf(cookieA))
        val keyB = discuzAuthScopeKey(listOf(cookieB))

        assertTrue(keyA1.startsWith("auth_"))
        assertEquals(keyA1, keyA2)
        assertNotEquals(keyA1, keyB)
    }

    @Test
    fun clientInitializesAuthStateAndScopeWithSingleCookieRead() {
        val jar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_user_a")))
        val client = YamiboClient(cookieJar = jar)

        assertEquals(1, jar.loadCount)
        assertTrue(client.isAuthenticated.value)
        assertTrue(client.authScopeKey.value.startsWith("auth_"))
    }

    @Test
    fun staleSessionUpdateWithOldAuthVersionIsIgnored() {
        val jar = CountingCookieJar(emptyList())
        val client = YamiboClient(cookieJar = jar)
        val initialVersion = client.authVersion

        val sessionB = YamiboSession(
            avatarUrl = "",
            formHash = "hashB",
            groupId = 10,
            readAccess = 30,
            uid = 200,
            username = "userB",
        )
        client.updateCachedSession(sessionB)
        assertTrue(client.isAuthenticated.value)
        assertEquals("uid_200", client.authScopeKey.value)

        // Stale guest response from before login must be ignored.
        client.updateCachedSession(null, expectedAuthVersion = initialVersion)
        assertTrue(client.isAuthenticated.value)
        assertEquals("uid_200", client.authScopeKey.value)

        // Logout updates auth version and resets scope to guest.
        val loggedInVersion = client.authVersion
        client.updateCachedSession(null)
        assertFalse(client.isAuthenticated.value)
        assertEquals(GUEST_AUTH_SCOPE_KEY, client.authScopeKey.value)

        // Stale sessionB response from before logout must be ignored.
        client.updateCachedSession(sessionB, expectedAuthVersion = loggedInVersion)
        assertFalse(client.isAuthenticated.value)
        assertEquals(GUEST_AUTH_SCOPE_KEY, client.authScopeKey.value)
    }
}
