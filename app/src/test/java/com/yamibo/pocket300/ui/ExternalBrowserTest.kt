package com.yamibo.pocket300.ui

import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalBrowserTest {
    @Test
    fun buildsThreadWebUrlForFirstAndSubsequentPages() {
        assertEquals(
            "$YAMIBO_ORIGIN/thread-12345-1-1.html",
            threadWebUrl(threadId = 12345),
        )
        assertEquals(
            "$YAMIBO_ORIGIN/thread-12345-3-1.html",
            threadWebUrl(threadId = 12345, page = 3, webUrl = "$YAMIBO_ORIGIN/thread-12345-1-1.html"),
        )
        assertEquals(
            "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=12345",
            threadWebUrl(threadId = 12345, page = 1, webUrl = "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=12345"),
        )
    }

    @Test
    fun fallsBackToCanonicalUrlWhenProvidedWebUrlIsUnsafeOrBlank() {
        assertEquals(
            "$YAMIBO_ORIGIN/thread-99-1-1.html",
            threadWebUrl(threadId = 99, page = 1, webUrl = "javascript:alert(1)"),
        )
        assertEquals(
            "$YAMIBO_ORIGIN/thread-99-1-1.html",
            threadWebUrl(threadId = 99, page = 1, webUrl = "   "),
        )
    }

    @Test
    fun buildsUserProfileWebUrl() {
        assertEquals(
            "$YAMIBO_ORIGIN/home.php?mod=space&uid=42",
            userProfileWebUrl(42),
        )
    }

    @Test
    fun validatesUnusualAuthoritiesAndEscapesWithUriRules() {
        assertTrue(isSafeExternalHttpUrl("HTTPS://[::1]:8080/a%20b"))
        assertFalse(isSafeExternalHttpUrl("https:///thread-1"))
        assertFalse(isSafeExternalHttpUrl("http://example..com/path"))
        assertFalse(isSafeExternalHttpUrl("https://example.com/a b"))
        assertFalse(isSafeExternalHttpUrl("https://example.com/\nthread"))
        assertFalse(isSafeExternalHttpUrl("https://example.com/%xx"))
        assertFalse(isSafeExternalHttpUrl("https://example.com:bad/path"))
    }

    @Test
    fun validatesSafeExternalHttpUrls() {
        assertTrue(isSafeExternalHttpUrl("https://bbs.yamibo.com/thread-1-1-1.html"))
        assertTrue(isSafeExternalHttpUrl("http://example.com/path"))
        assertFalse(isSafeExternalHttpUrl("javascript:alert(1)"))
        assertFalse(isSafeExternalHttpUrl("file:///etc/passwd"))
        assertFalse(isSafeExternalHttpUrl("https://"))
        assertFalse(isSafeExternalHttpUrl(""))
    }
}
