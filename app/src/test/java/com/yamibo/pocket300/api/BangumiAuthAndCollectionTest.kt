package com.yamibo.pocket300.api

import com.yamibo.pocket300.ui.screens.buildBangumiCollectionUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BangumiAuthAndCollectionTest {
    @Test
    fun parsesOAuthTokenWithAbsoluteExpiry() {
        val token = parseBangumiOAuthToken(
            """{"access_token":"sample-access","refresh_token":"sample-refresh","expires_in":3600}""",
            nowMillis = 1_000L,
        )

        assertEquals("sample-access", token.accessToken)
        assertEquals("sample-refresh", token.refreshToken)
        assertEquals(3_601_000L, token.expiresAtMillis)
    }

    @Test
    fun acceptsRefreshResponseWithoutRotatedRefreshToken() {
        val token = parseBangumiOAuthToken(
            """{"access_token":"new-access","expires_in":3600}""",
            nowMillis = 1_000L,
        )

        assertNull(token.refreshToken)
    }

    @Test
    fun parsesCurrentUserAndAvatar() {
        val user = parseBangumiUser(
            """{"id":17,"username":"reader","nickname":"读者","avatar":{"large":null,"medium":"https://lain.bgm.tv/avatar/17.jpg"}}""",
        )

        assertEquals(
            BangumiUser(17, "reader", "读者", "https://lain.bgm.tv/avatar/17.jpg"),
            user,
        )
    }

    @Test
    fun distinguishesZeroProgressAndUnratedFromMissingValues() {
        val collection = parseBangumiUserCollection(
            """{"type":3,"ep_status":12,"vol_status":0,"rate":0,"comment":null}""",
        )

        assertEquals(BangumiUserCollection(3, 0, 12, 0, null), collection)
        assertEquals(BangumiUserCollection(1, null, null, null, null), parseBangumiUserCollection("""{"type":1}"""))
    }

    @Test
    fun encodesAuthorizationParameters() {
        assertEquals(
            "https://bgm.tv/oauth/authorize?client_id=sample%2Bid&response_type=code" +
                "&redirect_uri=pocket300%3A%2F%2Fbangumi-auth&state=a%26b",
            buildAuthorizeUrl("sample+id", "a&b"),
        )
    }

    @Test
    fun parsesCallbackCodeAndRequiresMatchingPendingState() {
        val callback = checkNotNull(parseBangumiOAuthCallback("pocket300://bangumi-auth?code=a%2Bb&state=nonce"))

        assertEquals("a+b", callback.code)
        assertNull(callback.error)
        assertTrue(callback.matchesState("nonce"))
        assertFalse(callback.matchesState("different"))
        assertFalse(callback.matchesState(null))
    }

    @Test
    fun parsesAuthorizationDenialWithState() {
        val callback = checkNotNull(
            parseBangumiOAuthCallback("pocket300://bangumi-auth?error=access_denied&state=nonce"),
        )

        assertEquals("access_denied", callback.error)
        assertNull(callback.code)
        assertTrue(callback.matchesState("nonce"))
    }

    @Test
    fun parsesCallbackWithTrailingSlashEmptyFragmentOrOmittedState() {
        val withSlash = checkNotNull(parseBangumiOAuthCallback("pocket300://bangumi-auth/?code=a&state=nonce#"))
        assertEquals("a", withSlash.code)
        assertTrue(withSlash.matchesState("nonce"))
        assertFalse(withSlash.matchesState("other"))

        val withoutState = checkNotNull(parseBangumiOAuthCallback("pocket300://bangumi-auth?code=a"))
        assertEquals("a", withoutState.code)
        assertNull(withoutState.state)
        assertTrue(withoutState.matchesState("nonce"))
        assertFalse(withoutState.matchesState(null))
        assertFalse(withoutState.matchesState(""))
    }

    @Test
    fun summarizesCallbackForLogWithoutLeakingSecrets() {
        val summary = summarizeBangumiOAuthCallbackForLog("pocket300://bangumi-auth/?code=secret-code&state=secret-state")

        assertTrue(summary.contains("queryKeys=[code, state]"))
        assertFalse(summary.contains("secret-code"))
        assertFalse(summary.contains("secret-state"))
    }

    @Test
    fun rejectsMalformedOrAmbiguousCallbacks() {
        assertNull(parseBangumiOAuthCallback("https://bangumi-auth?code=a&state=nonce"))
        assertNull(parseBangumiOAuthCallback("pocket300://bangumi-auth/another?code=a&state=nonce"))
        assertNull(parseBangumiOAuthCallback("pocket300://bangumi-auth?code=a&state=nonce#extra"))
        assertNull(parseBangumiOAuthCallback("pocket300://bangumi-auth?code=a&state=nonce&state=second"))
        assertNull(parseBangumiOAuthCallback("pocket300://bangumi-auth?code=a&error=access_denied&state=nonce"))
    }

    @Test
    fun decodesXorMaskedUtf8WithRepeatingMask() {
        val plainText = "令牌-test"
        val mask = byteArrayOf(-15, 19, 62)
        val bytes = plainText.encodeToByteArray()
        val encoded = ByteArray(bytes.size) { index ->
            (bytes[index].toInt() xor mask[index % mask.size].toInt()).toByte()
        }

        assertFalse(bytes.contentEquals(encoded))
        assertEquals(plainText, decodeBangumiOAuthCredential(encoded, mask))
    }

    @Test
    fun includesProgressOnlyForBookCollectionUpdates() {
        assertEquals(
            BangumiCollectionUpdate(type = 3, rate = 8, epStatus = 12, volStatus = 2),
            buildBangumiCollectionUpdate(subjectType = 1, type = 3, rate = 8, epStatus = 12, volStatus = 2),
        )
        assertEquals(
            BangumiCollectionUpdate(type = 3, rate = 8, epStatus = null, volStatus = null),
            buildBangumiCollectionUpdate(subjectType = 2, type = 3, rate = 8, epStatus = 12, volStatus = 2),
        )
    }
}
