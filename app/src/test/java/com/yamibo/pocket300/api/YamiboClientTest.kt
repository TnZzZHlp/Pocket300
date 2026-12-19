package com.yamibo.pocket300.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun applyMobileApiMetadataCommitsNoticeCountsOnAuthConfirmationAndResetsOnAccountSwitch() {
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()))
        val guestVersion = client.authVersion
        val sessionA = YamiboSession("", "hashA", 10, 30, 101, "userA")
        val sessionB = YamiboSession("", "hashB", 10, 30, 202, "userB")

        // First response confirming login should commit both sessionA and its notice counts.
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 3, newPm = 2),
            expectedAuthVersion = guestVersion,
        )
        assertEquals("uid_101", client.authScopeKey.value)
        assertEquals(3, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)

        // Stale guest response must not clear sessionA or noticeCounts.
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 0,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 0, newPm = 0),
            expectedAuthVersion = guestVersion,
        )
        assertEquals("uid_101", client.authScopeKey.value)
        assertEquals(3, client.noticeCounts.value.newPrompt)

        // Switching to sessionB without notice counts must reset old account's notice counts.
        client.updateCachedSession(sessionB)
        assertEquals("uid_202", client.authScopeKey.value)
        assertEquals(YamiboNoticeCounts(), client.noticeCounts.value)

        // Login with notice counts commits both atomically, and stale clear calls are ignored.
        val versionA = client.authVersion
        client.updateCachedSession(sessionA, noticeCounts = YamiboNoticeCounts(newPrompt = 4, newPm = 5))
        assertEquals("uid_101", client.authScopeKey.value)
        assertEquals(4, client.noticeCounts.value.newPrompt)
        assertEquals(5, client.noticeCounts.value.newPm)

        client.clearUnreadPromptCount(expectedAuthVersion = versionA)
        client.clearUnreadPmCount(expectedAuthVersion = versionA)
        assertEquals(4, client.noticeCounts.value.newPrompt)
        assertEquals(5, client.noticeCounts.value.newPm)

        val currentVersion = client.authVersion
        client.clearUnreadPromptCount(expectedAuthVersion = currentVersion)
        assertEquals(0, client.noticeCounts.value.newPrompt)
        assertEquals(5, client.noticeCounts.value.newPm)
        client.clearUnreadPmCount(expectedAuthVersion = currentVersion)
        assertEquals(0, client.noticeCounts.value.newPm)
    }

    @Test
    fun memberUidOrNullAcceptsBothJsonIntegersAndNumericStrings() {
        assertEquals(0, JSONObject("""{"member_uid":0}""").memberUidOrNull())
        assertEquals(42, JSONObject("""{"member_uid":42}""").memberUidOrNull())
        assertEquals(0, JSONObject("""{"member_uid":"0"}""").memberUidOrNull())
        assertEquals(42, JSONObject("""{"member_uid":" 42 "}""").memberUidOrNull())
        assertNull(JSONObject("""{"member_uid":-1}""").memberUidOrNull())
        assertNull(JSONObject("""{"member_uid":"abc"}""").memberUidOrNull())
        assertNull(JSONObject("""{"member_uid":null}""").memberUidOrNull())
        assertNull(JSONObject("""{}""").memberUidOrNull())
    }

    @Test
    fun applyMobileApiMetadataRejectsNoticeCountsFromMismatchedUidWithoutUsernameAndAllowsColdStartClear() {
        val cookieClient = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_a"))),
        )
        val coldStartVersion = cookieClient.authVersion
        val sessionA = YamiboSession("", "hashA", 10, 30, 101, "userA")

        // Cold-start Cookie -> UID confirmation returns post-confirmation acceptedAuthVersion so clear succeeds.
        val acceptedVersion = cookieClient.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 2, newPm = 1),
            expectedAuthVersion = coldStartVersion,
        )
        assertNotNull(acceptedVersion)
        assertNotEquals(coldStartVersion, acceptedVersion)
        cookieClient.clearUnreadPromptCount(expectedAuthVersion = acceptedVersion)
        assertEquals(0, cookieClient.noticeCounts.value.newPrompt)
        assertEquals(1, cookieClient.noticeCounts.value.newPm)

        // Response with different UID (202) and missing username (parsedSession = null) must NOT overwrite UID 101's noticeCounts.
        val rejectedVersion = cookieClient.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 202,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 9, newPm = 8),
            expectedAuthVersion = acceptedVersion!!,
        )
        assertNull(rejectedVersion)
        assertEquals(0, cookieClient.noticeCounts.value.newPrompt)
        assertEquals(1, cookieClient.noticeCounts.value.newPm)

        // Concurrent cold-start request started at coldStartVersion for the SAME UID (101) is still accepted for unread clear,
        // but must NOT overwrite newer (already-cleared) noticeCounts with older pre-resolution counts.
        val concurrentSameUidVersion = cookieClient.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 5, newPm = 6),
            expectedAuthVersion = coldStartVersion,
        )
        assertEquals(acceptedVersion, concurrentSameUidVersion)
        assertEquals(0, cookieClient.noticeCounts.value.newPrompt)
        assertEquals(1, cookieClient.noticeCounts.value.newPm)
        cookieClient.clearUnreadPmCount(expectedAuthVersion = concurrentSameUidVersion)
        assertEquals(0, cookieClient.noticeCounts.value.newPm)

        // Concurrent cold-start request for a DIFFERENT UID (202) is rejected.
        val concurrentDifferentUidVersion = cookieClient.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 202,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 7, newPm = 7),
            expectedAuthVersion = coldStartVersion,
        )
        assertNull(concurrentDifferentUidVersion)
        assertEquals(0, cookieClient.noticeCounts.value.newPrompt)
    }

    @Test
    fun clearEpochBarriersBlockStaleSameVersionNoticeCountsAndHtmlColdStartClearSucceeds() {
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_a"))),
        )
        val coldStartVersion = client.authVersion
        val sessionA = YamiboSession("", "hashA", 10, 30, 101, "userA")

        // Confirm UID 101 with unread prompt=4, pm=3.
        val confirmedVersion = client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 4, newPm = 3),
            expectedAuthVersion = coldStartVersion,
        )!!
        assertEquals(4, client.noticeCounts.value.newPrompt)
        assertEquals(3, client.noticeCounts.value.newPm)

        // HTML fallback request started at coldStartVersion clears unread prompt after UID confirmation.
        client.clearUnreadPromptCount(expectedAuthVersion = coldStartVersion, allowColdStartContinuation = true)
        assertEquals(0, client.noticeCounts.value.newPrompt)
        assertEquals(3, client.noticeCounts.value.newPm)

        // Stale same-version request captured before prompt clear (epoch 0) must NOT restore newPrompt=4,
        // but may still update pm (epoch 0 == current pmClearEpoch 0).
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 4, newPm = 6),
            expectedAuthVersion = confirmedVersion,
            expectedPromptClearEpoch = 0L,
            expectedPmClearEpoch = 0L,
        )
        assertEquals(0, client.noticeCounts.value.newPrompt)
        assertEquals(6, client.noticeCounts.value.newPm)

        // Clear PM (pmClearEpoch becomes 1); stale pm epoch 0 must NOT restore pm, while fresh epoch 1 updates both.
        client.clearUnreadPmCount(expectedAuthVersion = confirmedVersion)
        assertEquals(0, client.noticeCounts.value.newPm)
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 2, newPm = 5),
            expectedAuthVersion = confirmedVersion,
            expectedPromptClearEpoch = 1L,
            expectedPmClearEpoch = 0L,
        )
        assertEquals(2, client.noticeCounts.value.newPrompt)
        assertEquals(0, client.noticeCounts.value.newPm)
    }

    @Test
    fun coldStartClearBeforeUidConfirmationIsNotOverwrittenByEarlierRequest() {
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_a"))),
        )
        val coldStartVersion = client.authVersion
        val sessionA = YamiboSession("", "hashA", 10, 30, 101, "userA")

        // Prompt cleared during cold start before UID confirmation (promptClearEpoch becomes 1).
        client.clearUnreadPromptCount(expectedAuthVersion = coldStartVersion, allowColdStartContinuation = true)
        assertEquals(0, client.noticeCounts.value.newPrompt)

        // Earlier request (promptClearEpoch = 0) finishes and confirms UID 101 with old newPrompt=4, newPm=2.
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = sessionA,
            noticeCounts = YamiboNoticeCounts(newPrompt = 4, newPm = 2),
            expectedAuthVersion = coldStartVersion,
            expectedPromptClearEpoch = 0L,
            expectedPmClearEpoch = 0L,
        )
        assertEquals("uid_101", client.authScopeKey.value)
        assertEquals(0, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)
    }

    @Test
    fun notificationsHtmlFallbackUsesLeadingSlashPathAndClearsUnreadPrompt() = runBlocking {
        val requestedPaths = mutableListOf<String>()
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                requestedPaths += request.url.encodedPath
                val isMobileApi = request.url.encodedPath.endsWith("/api/mobile/index.php")
                val body = if (isMobileApi) {
                    """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newprompt":"3","newpm":"1"}}}"""
                } else {
                    """<html><body><div class="nts"><dl class="cl" notice="778"><dt><span class="xg1 xw0">2026-12-11 20:00</span></dt><dd class="ntc_body">有人回复了你</dd></dl></div></body></html>"""
                }
                val mediaType = if (isMobileApi) {
                    "application/json; charset=utf-8".toMediaType()
                } else {
                    "text/html; charset=utf-8".toMediaType()
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody(mediaType))
                    .build()
            }
            .build()
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_a"))),
            callFactory = callFactory,
        )
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 3, newPm = 1),
            expectedAuthVersion = client.authVersion,
        )
        val notificationsApi = YamiboNotificationsApi(client)

        val page = notificationsApi.getNotifications(page = 1, category = YamiboNotificationCategory.ALL)

        assertTrue(requestedPaths.contains("/home.php"))
        assertEquals(1, page.items.size)
        assertEquals(101, page.ownerUid)
        assertEquals(0, client.noticeCounts.value.newPrompt)
        assertEquals(1, client.noticeCounts.value.newPm)
    }

    @Test
    fun logoutSecondaryVerifyRequiresExplicitGuestUidAndPrecheckEmitsOnce() = runBlocking {
        // Case 1: Secondary verify returns positive UID without username -> must fail, NOT log out.
        var verifyBody = """{"Version":"4","Variables":{"member_uid":"101"}}"""
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val body = if (request.url.queryParameter("mlogout") == "1") {
                    """{"Version":"4","Variables":{}}"""
                } else {
                    verifyBody
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(
            cookieJar = CountingCookieJar(emptyList()),
            callFactory = callFactory,
        )
        val authApi = YamiboAuthApi(client)
        client.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val positiveUidError = runCatching { authApi.logout() }.exceptionOrNull()
        assertTrue(positiveUidError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.SERVER_ERROR, (positiveUidError as YamiboApiException).code)
        assertTrue(client.isAuthenticated.value)

        // Case 2: Secondary verify misses Variables -> INVALID_RESPONSE, must NOT log out.
        verifyBody = """{"Version":"4"}"""
        val missingVarsError = runCatching { authApi.logout() }.exceptionOrNull()
        assertTrue(missingVarsError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (missingVarsError as YamiboApiException).code)
        assertTrue(client.isAuthenticated.value)

        // Case 3: Secondary verify returns member_uid=0 -> succeeds and emits single explicit logout.
        val epochBefore = client.authState.value.explicitAuthEpoch
        verifyBody = """{"Version":"4","Variables":{"member_uid":"0"}}"""
        authApi.logout()
        assertFalse(client.isAuthenticated.value)
        assertEquals(GUEST_AUTH_SCOPE_KEY, client.authScopeKey.value)
        assertEquals(epochBefore + 1, client.authState.value.explicitAuthEpoch)

        // Case 4: Pre-check finds already expired session (missing formHash -> refresh returns guest) ->
        // must emit ONLY a single explicit guest transition (no intermediate guest state with old epoch).
        val client2 = YamiboClient(
            cookieJar = CountingCookieJar(emptyList()),
            callFactory = callFactory,
        )
        val authApi2 = YamiboAuthApi(client2)
        client2.updateCachedSession(YamiboSession("", "", 10, 30, 101, "userA"))
        val emissions = mutableListOf<YamiboAuthState>()
        val collectorJob = launch(Dispatchers.Unconfined) {
            client2.authState.collect { emissions += it }
        }
        try {
            val epochBefore2 = client2.authState.value.explicitAuthEpoch
            authApi2.logout()
            assertFalse(client2.isAuthenticated.value)
            assertEquals(
                listOf(
                    YamiboAuthState("uid_101", epochBefore2),
                    YamiboAuthState(GUEST_AUTH_SCOPE_KEY, epochBefore2 + 1),
                ),
                emissions,
            )
        } finally {
            collectorJob.cancel()
        }

        // Case 5: Pre-check returns missing member_uid or positive UID without username -> INVALID_RESPONSE, keeps auth state.
        val client3 = YamiboClient(
            cookieJar = CountingCookieJar(emptyList()),
            callFactory = callFactory,
        )
        val authApi3 = YamiboAuthApi(client3)
        client3.updateCachedSession(YamiboSession("", "", 10, 30, 101, "userA"))

        verifyBody = """{"Version":"4","Variables":{}}"""
        val precheckMissingUidError = runCatching { authApi3.logout() }.exceptionOrNull()
        assertTrue(precheckMissingUidError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (precheckMissingUidError as YamiboApiException).code)
        assertTrue(client3.isAuthenticated.value)

        verifyBody = """{"Version":"4","Variables":{"member_uid":"101"}}"""
        val precheckMissingUsernameError = runCatching { authApi3.logout() }.exceptionOrNull()
        assertTrue(precheckMissingUsernameError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (precheckMissingUsernameError as YamiboApiException).code)
        assertTrue(client3.isAuthenticated.value)
    }

    @Test
    fun createThreadRejectsMismatchedExpectedAuthorUidBeforeSendingPost() = runBlocking {
        var postRequestSent = false
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.queryParameter("module") == "newthread") {
                    postRequestSent = true
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        """{"Version":"4","Variables":{"member_uid":"202","member_username":"userB","formhash":"hashB"}}"""
                            .toResponseBody("application/json; charset=utf-8".toMediaType()),
                    )
                    .build()
            }
            .build()
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(YamiboSession("", "hashB", 10, 30, 202, "userB"))
        val postsApi = YamiboPostsApi(client)

        val error = runCatching {
            postsApi.createThread(
                CreateThreadInput(
                    forumId = 5,
                    subject = "标题",
                    message = "正文内容",
                    expectedAuthorUid = 101,
                ),
            )
        }.exceptionOrNull()

        assertFalse(postRequestSent)
        assertTrue(error is YamiboApiException)
        assertEquals("auth_changed", (error as YamiboApiException).serverCode)
    }

    @Test
    fun notificationsAndPmRejectResponsesWhenAuthChangesMidFlight() = runBlocking {
        lateinit var client: YamiboClient
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                // Simulate account switch to UID 202 while UID 101's request is in flight.
                client.updateCachedSession(YamiboSession("", "hashB", 10, 30, 202, "userB"))
                val body = when (request.url.queryParameter("module")) {
                    "mynotelist" -> """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","list":[]}}"""
                    "mypm" -> """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","list":[]}}"""
                    else -> """{"Version":"4","Variables":{}}"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val notifError = runCatching { YamiboNotificationsApi(client).getNotifications() }.exceptionOrNull()
        assertTrue(notifError is YamiboApiException)
        assertEquals("auth_changed", (notifError as YamiboApiException).serverCode)

        client.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))
        val pmError = runCatching { YamiboPrivateMessagesApi(client, YamiboAuthApi(client)).getConversations() }.exceptionOrNull()
        assertTrue(pmError is YamiboApiException)
        assertEquals("auth_changed", (pmError as YamiboApiException).serverCode)

        client.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))
        val pmChatError = runCatching { YamiboPrivateMessagesApi(client, YamiboAuthApi(client)).getMessages(peerUid = 55) }.exceptionOrNull()
        assertTrue(pmChatError is YamiboApiException)
        assertEquals("auth_changed", (pmChatError as YamiboApiException).serverCode)
    }

    @Test
    fun notificationsDoesNotFallbackToHtmlAndClearNewAccountUnreadAfterMidFlightSwitch() = runBlocking {
        lateinit var client: YamiboClient
        var htmlRequested = false
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.encodedPath.endsWith("/home.php")) {
                    htmlRequested = true
                }
                // Switch to UID 202 with unread=7 while UID 101's mobile notification request fails with error.
                client.updateCachedSession(
                    YamiboSession("", "hashB", 10, 30, 202, "userB"),
                    noticeCounts = YamiboNoticeCounts(newPrompt = 7, newPm = 0),
                )
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"Version":"4","error":"temporary_error","Variables":{"member_uid":"101"}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val error = runCatching { YamiboNotificationsApi(client).getNotifications() }.exceptionOrNull()
        assertTrue(error is YamiboApiException)
        assertEquals("auth_changed", (error as YamiboApiException).serverCode)
        assertFalse(htmlRequested)
        assertEquals(7, client.noticeCounts.value.newPrompt)
    }

    @Test
    fun missingOrInvalidPmListThrowsInvalidResponseAndPreservesUnreadPm() = runBlocking {
        var responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA"}}"""
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 0, newPm = 4),
        )
        val pmApi = YamiboPrivateMessagesApi(client, YamiboAuthApi(client))

        val missingListError = runCatching { pmApi.getConversations() }.exceptionOrNull()
        assertTrue(missingListError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (missingListError as YamiboApiException).code)
        assertEquals(4, client.noticeCounts.value.newPm)

        responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newpm":"0"},"list":"invalid"}}"""
        val wrongTypeError = runCatching { pmApi.getConversations() }.exceptionOrNull()
        assertTrue(wrongTypeError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (wrongTypeError as YamiboApiException).code)
        assertEquals(4, client.noticeCounts.value.newPm)

        responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newpm":"0"},"list":[null,123]}}"""
        val invalidElementsError = runCatching { pmApi.getConversations() }.exceptionOrNull()
        assertTrue(invalidElementsError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (invalidElementsError as YamiboApiException).code)
        assertEquals(4, client.noticeCounts.value.newPm)

        responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newpm":"0"},"list":[{"isnew":"1"}]}}"""
        val unparseableEntryError = runCatching { pmApi.getConversations() }.exceptionOrNull()
        assertTrue(unparseableEntryError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (unparseableEntryError as YamiboApiException).code)
        assertEquals(4, client.noticeCounts.value.newPm)

        // Response missing member_uid must be rejected with auth_changed and NOT clear unread PM or unread prompt.
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 5, newPm = 4),
        )
        responseBody = """{"Version":"4","Variables":{"list":[]}}"""
        val pmMissingUidError = runCatching { pmApi.getConversations() }.exceptionOrNull()
        assertTrue(pmMissingUidError is YamiboApiException)
        assertEquals("auth_changed", (pmMissingUidError as YamiboApiException).serverCode)
        assertEquals(4, client.noticeCounts.value.newPm)

        val notifMissingUidError = runCatching { YamiboNotificationsApi(client).getNotifications() }.exceptionOrNull()
        assertTrue(notifMissingUidError is YamiboApiException)
        assertEquals("auth_changed", (notifMissingUidError as YamiboApiException).serverCode)
        assertEquals(5, client.noticeCounts.value.newPrompt)

        // Explicit guest/to_login response on PM list must commit guest state and keep noticeCounts at zero
        // even if the server includes non-zero notice counts alongside member_uid=0.
        responseBody = """{"Version":"4","Variables":{"member_uid":"0","notice":{"newprompt":"5","newpm":"3"}},"Message":{"messageval":"to_login","messagestr":"请先登录"}}"""
        val toLoginError = runCatching { pmApi.getConversations() }.exceptionOrNull()
        assertTrue(toLoginError is YamiboApiException)
        assertEquals("to_login", (toLoginError as YamiboApiException).serverCode)
        assertFalse(client.isAuthenticated.value)
        assertEquals(GUEST_AUTH_SCOPE_KEY, client.authScopeKey.value)
        assertEquals(YamiboNoticeCounts(), client.noticeCounts.value)
    }

    @Test
    fun invalidNotificationListElementsDoNotClearUnreadPrompt() = runBlocking {
        var htmlRequested = false
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val body = if (request.url.encodedPath.endsWith("/home.php")) {
                    htmlRequested = true
                    // HTML fallback fails with 500 to verify mobile response did not prematurely clear unread.
                    return@addInterceptor Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Internal Server Error")
                        .body("error".toResponseBody("text/plain; charset=utf-8".toMediaType()))
                        .build()
                } else {
                    """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newprompt":"0","newpm":"2"},"list":[null,123,{"id":"1"}]}}"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 6, newPm = 2),
        )

        val error = runCatching { YamiboNotificationsApi(client).getNotifications() }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(htmlRequested)
        assertEquals(6, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)
    }

    @Test
    fun coldStartPromptClearByOneUidDoesNotSuppressDifferentConfirmedUidNoticeCounts() {
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_x"))),
        )
        val snapshot = client.captureMobileApiMetaSnapshot()

        // During cold start, UID 101 clears unread prompt.
        client.clearUnreadPromptCount(expectedAuthVersion = snapshot.authVersion, expectedUid = 101)

        // Later, UID 202 is confirmed with newPrompt = 4 using the pre-clear snapshot ->
        // UID 101's clear MUST NOT zero out UID 202's prompt count.
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 202,
            parsedSession = YamiboSession("", "hashB", 10, 30, 202, "userB"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 4, newPm = 1),
            expectedAuthVersion = snapshot.authVersion,
            expectedPromptClearEpoch = snapshot.promptClearEpoch,
            expectedPmClearEpoch = snapshot.pmClearEpoch,
        )
        assertEquals("uid_202", client.authScopeKey.value)
        assertEquals(4, client.noticeCounts.value.newPrompt)
        assertEquals(1, client.noticeCounts.value.newPm)
    }

    @Test
    fun coldStartUidOnlyNoticeCountsAreDiscardedWhenDifferentUidIsConfirmed() {
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_x"))),
        )
        val coldStartVersion = client.authVersion

        // UID 101 response without username updates noticeCounts provisionally during cold start.
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 6, newPm = 3),
            expectedAuthVersion = coldStartVersion,
        )
        assertEquals(6, client.noticeCounts.value.newPrompt)
        assertEquals(3, client.noticeCounts.value.newPm)

        // Subsequent full session confirms UID 202 without notice field: UID 101's counts MUST be cleared.
        client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = 202,
            parsedSession = YamiboSession("", "hashB", 10, 30, 202, "userB"),
            noticeCounts = null,
            expectedAuthVersion = coldStartVersion,
        )
        assertEquals("uid_202", client.authScopeKey.value)
        assertEquals(YamiboNoticeCounts(), client.noticeCounts.value)
    }

    @Test
    fun identitylessResponseWithNoticeDoesNotOverwriteExistingNoticeCounts() {
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()))
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 3, newPm = 2),
        )
        val version = client.authVersion

        // Missing member_uid must NOT overwrite noticeCounts.
        client.applyMobileApiMetadata(
            hasMemberUid = false,
            rawUid = null,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 0, newPm = 0),
            expectedAuthVersion = version,
        )
        assertEquals(3, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)

        // Malformed member_uid must be rejected and NOT overwrite noticeCounts.
        val rejected = client.applyMobileApiMetadata(
            hasMemberUid = true,
            rawUid = null,
            parsedSession = null,
            noticeCounts = YamiboNoticeCounts(newPrompt = 9, newPm = 9),
            expectedAuthVersion = version,
        )
        assertNull(rejected)
        assertEquals(3, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)
    }

    @Test
    fun staleAuthVersionResponseCannotOverwriteAuthCookiesInCookieJar() = runBlocking {
        val storedCookies = mutableListOf(cookie("EeqY_2132_auth", "token_a"))
        val mutableJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies) {
                    cookies.forEach { incoming ->
                        storedCookies.removeAll { it.name == incoming.name }
                        storedCookies += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies) { storedCookies.toList() }
        }
        lateinit var client: YamiboClient
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                // While Account A's request is in flight, Account B logs in and replaces the auth cookie.
                mutableJar.saveFromResponse(request.url, listOf(cookie("EeqY_2132_auth", "token_b")))
                client.updateCachedSession(
                    YamiboSession("", "hashB", 10, 30, 202, "userB"),
                    isExplicitAuthAction = true,
                )
                // Account A's delayed response tries to write back Account A's auth cookie and a non-auth cookie.
                client.effectiveCookieJar.saveFromResponse(
                    request.url,
                    listOf(
                        cookie("EeqY_2132_auth", "token_a_stale"),
                        cookie("EeqY_2132_saltkey", "salt_stale"),
                        cookie("cf_clearance", "ok_clearance"),
                    ),
                )
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"Version":"4","Variables":{"member_uid":"101","member_username":"userA"}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client = YamiboClient(cookieJar = mutableJar, callFactory = callFactory)
        client.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        client.requestMobileApi(mapOf("module" to "forumindex"))

        val authCookie = storedCookies.single { it.name == "EeqY_2132_auth" }
        assertEquals("token_b", authCookie.value)
        assertTrue(storedCookies.none { it.name == "EeqY_2132_saltkey" })
        assertTrue(storedCookies.any { it.name == "cf_clearance" })
        assertEquals("uid_202", client.authScopeKey.value)

        // If external cookie tampering changes the real cookie jar away from the confirmed session,
        // sensitive submit (createThread with expectedAuthorUid) must reject with auth_changed.
        mutableJar.saveFromResponse(YAMIBO_ORIGIN.toHttpUrl(), listOf(cookie("EeqY_2132_auth", "token_tampered")))
        val postsApi = YamiboPostsApi(client)
        val submitError = runCatching {
            postsApi.createThread(
                CreateThreadInput(
                    forumId = 5,
                    subject = "标题",
                    message = "正文内容",
                    expectedAuthorUid = 202,
                ),
            )
        }.exceptionOrNull()
        assertTrue(submitError is YamiboApiException)
        assertEquals("auth_changed", (submitError as YamiboApiException).serverCode)
    }

    @Test
    fun notificationsHtmlFallbackRejectsMissingOwnerUidAndMidFlightAccountSwitch() = runBlocking {
        // Case 1: Cold-start mobile API fails without member_uid and no cached session ->
        // must NOT fetch HTML or clear unread.
        var htmlRequested = false
        val callFactory1 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.encodedPath.endsWith("/home.php")) {
                    htmlRequested = true
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"Version":"4","error":"temporary_error","Variables":{}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client1 = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_x"))),
            callFactory = callFactory1,
        )
        val err1 = runCatching { YamiboNotificationsApi(client1).getNotifications() }.exceptionOrNull()
        assertTrue(err1 is YamiboApiException)
        assertEquals("auth_changed", (err1 as YamiboApiException).serverCode)
        assertFalse(htmlRequested)

        // Case 2: Cold-start mobile API returns UID 101 with missing list (triggers HTML fallback),
        // then while HTML is in flight another request confirms UID 202 with unread=8 ->
        // HTML fallback must reject and preserve UID 202's unread count.
        lateinit var client2: YamiboClient
        val callFactory2 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isMobile = request.url.encodedPath.endsWith("/api/mobile/index.php")
                if (!isMobile) {
                    client2.updateCachedSession(
                        YamiboSession("", "hashB", 10, 30, 202, "userB"),
                        noticeCounts = YamiboNoticeCounts(newPrompt = 8, newPm = 0),
                    )
                }
                val body = if (isMobile) {
                    """{"Version":"4","Variables":{"member_uid":"101"}}"""
                } else {
                    """<html><body><div class="nts"><dl class="cl" notice="778"><dt><span class="xg1 xw0">2026-12-11 20:00</span></dt><dd class="ntc_body">回复</dd></dl></div></body></html>"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client2 = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_x"))),
            callFactory = callFactory2,
        )
        val err2 = runCatching { YamiboNotificationsApi(client2).getNotifications() }.exceptionOrNull()
        assertTrue(err2 is YamiboApiException)
        assertEquals("auth_changed", (err2 as YamiboApiException).serverCode)
        assertEquals(8, client2.noticeCounts.value.newPrompt)
    }

    @Test
    fun coldStartSameAccountConcurrentResponsePreservesNoticeCounts() {
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_a"))),
        )
        val v0Snapshot = client.captureMobileApiMetaSnapshot()

        // T2: session request confirms UID 101 with ONLY newprompt=5 -> authVersion becomes 1.
        client.applyMobileApiMetadataPatch(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticePatch = YamiboNoticeCountsPatch(newPrompt = 5, newPush = 9),
            expectedAuthVersion = v0Snapshot.authVersion,
            expectedPromptClearEpoch = v0Snapshot.promptClearEpoch,
            expectedPmClearEpoch = v0Snapshot.pmClearEpoch,
        )
        assertEquals("uid_101", client.authScopeKey.value)
        assertEquals(5, client.noticeCounts.value.newPrompt)
        assertEquals(0, client.noticeCounts.value.newMyPost)
        assertEquals(0, client.noticeCounts.value.newPm)
        assertEquals(9, client.noticeCounts.value.newPush)

        // T3: concurrent forumindex request (started at v0) returns UID 101 with newmypost=8, pm=3, and stale prompt=1, push=2 ->
        // same-account cold-start continuation MUST merge un-updated fields (newMyPost=8, newPm=3)
        // while NOT overwriting already-updated fields (newPrompt=5, newPush=9)!
        val accepted = client.applyMobileApiMetadataPatch(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = null,
            noticePatch = YamiboNoticeCountsPatch(newPrompt = 1, newMyPost = 8, newPm = 3, newPush = 2),
            expectedAuthVersion = v0Snapshot.authVersion,
            expectedPromptClearEpoch = v0Snapshot.promptClearEpoch,
            expectedPmClearEpoch = v0Snapshot.pmClearEpoch,
        )
        assertNotNull(accepted)
        assertEquals(5, client.noticeCounts.value.newPrompt)
        assertEquals(8, client.noticeCounts.value.newMyPost)
        assertEquals(3, client.noticeCounts.value.newPm)
        assertEquals(9, client.noticeCounts.value.newPush)
    }

    @Test
    fun partialAndEmptyNoticeObjectsPreserveOtherUnreadCountsViaRequestMobileApi() = runBlocking {
        var responseBody = """{"Version":"4","Variables":{"member_uid":"101","notice":{"newpm":"2"}}}"""
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 6, newPm = 4, newMyPost = 2, newPush = 1),
        )

        // Normal requestMobileApi path with partial notice updates newPm without zeroing other fields.
        client.requestMobileApi(mapOf("module" to "forumindex"))
        assertEquals(6, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)
        assertEquals(2, client.noticeCounts.value.newMyPost)
        assertEquals(1, client.noticeCounts.value.newPush)

        // Malformed notice object leaves existing counts intact.
        responseBody = """{"Version":"4","Variables":{"member_uid":"101","notice":{"newprompt":"bad"}}}"""
        client.requestMobileApi(mapOf("module" to "forumindex"))
        assertEquals(6, client.noticeCounts.value.newPrompt)
        assertEquals(2, client.noticeCounts.value.newPm)
        assertEquals(2, client.noticeCounts.value.newMyPost)
        assertEquals(1, client.noticeCounts.value.newPush)
    }

    @Test
    fun ordinaryHtmlPageWithNoticeNavLinkAndNonStringNoteAreRejected() = runBlocking {
        // Ordinary page with a nav link to do=notice or truncated <dl notice="123"> must NOT pass isValidNotificationHtmlPage.
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><nav><a href="home.php?mod=space&amp;do=notice">提醒</a></nav><p>普通页面</p></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage("""<html><body><div class="nts"><dl notice="123"></body></html>"""),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dt>2026-12-19 20:00</dt></dl></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dd class="ntc_body">有效提醒</dd></dl><dl notice="124"><dt>缺少正文</dt></dl></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dd class="ntc_body">有效提醒</dd></dl><dl notice='124'><dt>单引号缺少正文</dt></dl></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dd class="not_ntc_body">误匹配class</dd></dl></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dd class="ntc_body-placeholder">连字符token</dd></dl></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dd data-class="ntc_body">非class属性</dd></dl></div></body></html>""",
            ),
        )
        assertEquals(
            listOf("202"),
            extractScriptDiscuzUidValues(
                """<script>var siteurl = 'https://bbs.yamibo.com/', discuz_uid = 202; var msg = "discuz_uid = 999"; if (discuz_uid == 0) {}</script>""",
            ),
        )
        assertEquals(
            listOf("202"),
            extractScriptDiscuzUidValues(
                """<script>var pattern = /discuz_uid=999/; var discuz_uid = 202;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var pattern = /'/; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("202"),
            extractScriptDiscuzUidValues(
                """<script title="2 > 1">if (enabled) /'/.test(text); var discuz_uid = 202;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var result = count++ / 2; var discuz_uid = 999;</script >""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = traffic.in / traffic.out; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = 10. / 2; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = {valueOf: () => 10} / 2; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>switch (1) { case 1: {} /'/.test(text); break; } var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = ok ? {a: 1} : {} / 2; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = ok?.5:{} / 2; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = function() {} / 2; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var ratio = async function() {} / 2; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                """<script>var fn = function() { label: {} /'/.test(text); }; var discuz_uid = 999;</script>""",
            ),
        )
        assertEquals(
            YamiboNotificationTarget(threadId = 101, postId = null),
            extractNotificationTarget(
                html = """<span data-url="forum.php?mod=viewthread&tid=999">提示</span><a href="forum.php?mod=viewthread&tid=101">真实帖子</a><a href="other.php#pid888">其他</a>""",
                fromId = null,
                fromIdType = "",
            ),
        )
        assertEquals(
            listOf("999"),
            extractScriptDiscuzUidValues(
                "<script>// comment\u2028var discuz_uid = 999;</script>",
            ),
        )
        assertEquals(
            101,
            extractNotificationTarget(
                html = """<template><a href="forum.php?mod=viewthread&tid=999">隐藏</a></template><a href="forum.php?mod=viewthread&tid=101">真实</a>""",
                fromId = null,
                fromIdType = "",
            )?.threadId,
        )
        assertEquals(
            listOf(""),
            extractScriptDiscuzUidValues(
                """<script>var discuz_uid = 101
                    !== 101;</script>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div data-说明=" class=emp ">暂时没有新提醒</div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><dl notice="123"><dd class="ntc_body"><span title="2 > 1"></span></dd></dl></body></html>""",
            ),
        )
        val templateTargetPage = parseHtmlNotificationsPage(
            """<html><body><dl notice="123"><dd class="ntc_body"><template><template><a href="forum.php?mod=viewthread&tid=999">隐藏链接</a></template></template><a href="forum.php?mod=viewthread&tid=101">真实链接</a></dd></dl></body></html>""",
            page = 1,
        )
        assertEquals(1, templateTargetPage.items.size)
        assertEquals(101, templateTargetPage.items.single().target?.threadId)
        assertEquals(
            listOf(""),
            extractScriptDiscuzUidValues(
                """<script>var discuz_uid = 101
                    + 1;</script>""",
            ),
        )
        assertEquals(
            listOf(""),
            extractScriptDiscuzUidValues(
                """<script>var discuz_uid = '101'
                    + '9';</script>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="emp"><template>暂时没有新提醒</template></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                "<html><body><div class=\"\u00A0emp\">暂时没有新提醒</div></body></html>",
            ),
        )
        assertEquals(
            listOf(""),
            extractScriptDiscuzUidValues(
                """<script>var discuz_uid = 101 + 1;</script>""",
            ),
        )
        assertEquals(
            listOf(""),
            extractScriptDiscuzUidValues(
                """<script>var discuz_uid = '101' + '9';</script>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="emp"><script>暂时没有新提醒</script></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><dl notice="123"><dd class="ntc_body"><style>隐藏内容</style></dd></dl></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                "<html><body><div\u00A0fake class=\"emp\">暂时没有新提醒</div></body></html>",
            ),
        )
        assertEquals(
            listOf("101"),
            extractScriptDiscuzUidValues(
                """<style>.example::before { content: "<script>var discuz_uid = 999;</script>"; }</style><textarea><script>var discuz_uid = 888;</script></textarea><script>var discuz_uid = 101;</script>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><textarea><div class="emp">暂时没有新提醒</div></textarea><p>页面加载失败</p></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div.fake class="emp">暂时没有新提醒</div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><section data-template='<div class="emp">暂时没有新提醒</div>'>页面加载失败</section></body></html>""",
            ),
        )
        assertTrue(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><div class="emp">暂时没有新提醒</div></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><!-- <div class="emp">暂时没有新提醒</div> --><script>var s = '<div class="emp">暂时没有新提醒</div>';</script></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><article>为什么我的页面一直显示暂时没有新提醒？</article></body></html>""",
            ),
        )
        assertTrue(
            isValidNotificationHtmlPage(
                """<html><body><div>İSTANBUL İİİ</div><div class="nts"><dl notice="123"><dd title="2 > 1" class="ntc_body">正常提醒</dd></dl></div></body></html>""",
            ),
        )
        assertFalse(
            isValidNotificationHtmlPage(
                """<html><body><div class="nts"><dl notice="123"><dd title="示例 class='ntc_body' > 内容">非提醒正文</dd></dl></div></body></html>""",
            ),
        )
        assertTrue(isValidNotificationHtmlPage("""<html><body><div class="emp">暂时没有新提醒</div></body></html>"""))

        // Non-string note (JSONObject) in mobile notification item must fail validation and fall back to HTML.
        var htmlRequested = false
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.encodedPath.endsWith("/home.php")) {
                    htmlRequested = true
                    return@addInterceptor Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""<html><body><a href="home.php?mod=space&do=notice">提醒</a></body></html>""".toResponseBody("text/html; charset=utf-8".toMediaType()))
                        .build()
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newprompt":"0"},"list":[{"id":"1","note":{"nested":"obj"}}]}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 5, newPm = 0),
        )
        val error = runCatching { YamiboNotificationsApi(client).getNotifications() }.exceptionOrNull()
        assertTrue(error is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (error as YamiboApiException).code)
        assertTrue(htmlRequested)
        assertEquals(5, client.noticeCounts.value.newPrompt)
    }

    @Test
    fun invalidPmChatListThrowsInvalidResponseAndPreservesNoticeCounts() = runBlocking {
        var responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newpm":"0"},"list":"invalid"}}"""
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(cookieJar = CountingCookieJar(emptyList()), callFactory = callFactory)
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 0, newPm = 3),
        )
        val pmApi = YamiboPrivateMessagesApi(client, YamiboAuthApi(client))

        val wrongTypeError = runCatching { pmApi.getMessages(peerUid = 88) }.exceptionOrNull()
        assertTrue(wrongTypeError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (wrongTypeError as YamiboApiException).code)
        assertEquals(3, client.noticeCounts.value.newPm)

        responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newpm":"0"},"list":[null,123]}}"""
        val invalidElementsError = runCatching { pmApi.getMessages(peerUid = 88) }.exceptionOrNull()
        assertTrue(invalidElementsError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (invalidElementsError as YamiboApiException).code)
        assertEquals(3, client.noticeCounts.value.newPm)

        responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","notice":{"newpm":"0"},"list":[{"pmid":"1","message":{"invalid":true}}]}}"""
        val nonStringMessageError = runCatching { pmApi.getMessages(peerUid = 88) }.exceptionOrNull()
        assertTrue(nonStringMessageError is YamiboApiException)
        assertEquals(YamiboApiErrorCode.INVALID_RESPONSE, (nonStringMessageError as YamiboApiException).code)
        assertEquals(3, client.noticeCounts.value.newPm)

        // Pure image PM message must parse cleanly as placeholder instead of throwing INVALID_RESPONSE.
        responseBody = """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA","list":[{"pmid":"123","authorid":"88","message":"<img src=\"image.jpg\" alt=\"表情\">"}]}}"""
        val imagePage = pmApi.getMessages(peerUid = 88)
        assertEquals(1, imagePage.messages.size)
        assertEquals("[表情]", imagePage.messages.single().message)
    }

    @Test
    fun notificationsHtmlFallbackRejectsMismatchedDiscuzUidAndExplicitLoginBlocksColdStartCookieWrite() = runBlocking {
        // Case 1a: HTML fallback response contains commented unquoted discuz_uid /* c */ = 202 -> reject & keep unread.
        var htmlScript = """var discuz_uid /* comment */ = 202;"""
        val callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isMobile = request.url.encodedPath.endsWith("/api/mobile/index.php")
                val body = if (isMobile) {
                    """{"Version":"4","Variables":{"member_uid":"101"}}"""
                } else {
                    """<html><head><script>$htmlScript</script></head><body><div class="nts"><dl class="cl" notice="778"><dd class="ntc_body">私密提醒</dd></dl></div></body></html>"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_a"))),
            callFactory = callFactory,
        )
        client.updateCachedSession(
            YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticeCounts = YamiboNoticeCounts(newPrompt = 4, newPm = 0),
        )
        val htmlUidError = runCatching { YamiboNotificationsApi(client).getNotifications() }.exceptionOrNull()
        assertTrue(htmlUidError is YamiboApiException)
        assertEquals("auth_changed", (htmlUidError as YamiboApiException).serverCode)
        assertEquals(4, client.noticeCounts.value.newPrompt)

        // Case 1b: HTML containing discuz_uid = 101 AND comparison `if (discuz_uid == 0)` MUST succeed!
        htmlScript = """var discuz_uid = 101; if (discuz_uid == 0) { showLogin(); }"""
        val okPage = YamiboNotificationsApi(client).getNotifications()
        assertEquals(1, okPage.items.size)
        assertEquals(101, okPage.ownerUid)
        assertEquals(0, client.noticeCounts.value.newPrompt)

        // Case 2: Explicit login during cold start establishes a hard barrier so pre-login requests
        // cannot write auth cookies via cold-start continuation.
        val storedCookies = mutableListOf(cookie("EeqY_2132_auth", "token_cold"))
        val mutableJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies) {
                    cookies.forEach { incoming ->
                        storedCookies.removeAll { it.name == incoming.name }
                        storedCookies += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies) { storedCookies.toList() }
        }
        lateinit var coldClient: YamiboClient
        val coldCallFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                mutableJar.saveFromResponse(request.url, listOf(cookie("EeqY_2132_auth", "token_explicit_login")))
                coldClient.updateCachedSession(
                    YamiboSession("", "hashB", 10, 30, 202, "userB"),
                    isExplicitAuthAction = true,
                )
                coldClient.effectiveCookieJar.saveFromResponse(
                    request.url,
                    listOf(cookie("EeqY_2132_auth", "token_stale_cold")),
                )
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"Version":"4","Variables":{"member_uid":"202"}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        coldClient = YamiboClient(cookieJar = mutableJar, callFactory = coldCallFactory)
        coldClient.requestMobileApi(mapOf("module" to "forumindex"))

        assertEquals("token_explicit_login", storedCookies.single { it.name == "EeqY_2132_auth" }.value)

        // Case 3: Old request A is in-flight when explicit login B starts and writes B's cookie
        // BEFORE B finishes JSON parsing / updateCachedSession(). A's delayed cookie write MUST be blocked.
        val storedCookies3 = mutableListOf(cookie("EeqY_2132_auth", "token_a"))
        val mutableJar3 = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies3) {
                    cookies.forEach { incoming ->
                        storedCookies3.removeAll { it.name == incoming.name }
                        storedCookies3 += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies3) { storedCookies3.toList() }
        }
        val aStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val bCookieWritten = kotlinx.coroutines.CompletableDeferred<Unit>()
        val aFinishedCookieAttempt = kotlinx.coroutines.CompletableDeferred<Unit>()
        lateinit var client3: YamiboClient
        val callFactory3 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isLogin = request.url.queryParameter("loginsubmit") == "yes"
                if (!isLogin) {
                    aStarted.complete(Unit)
                    runBlocking { bCookieWritten.await() }
                    // A tries to write stale cookie while B has written its cookie but NOT yet updated session.
                    client3.effectiveCookieJar.saveFromResponse(
                        request.url,
                        listOf(cookie("EeqY_2132_auth", "token_a_overwrite")),
                    )
                    aFinishedCookieAttempt.complete(Unit)
                } else {
                    client3.effectiveCookieJar.saveFromResponse(
                        request.url,
                        listOf(cookie("EeqY_2132_auth", "token_b_login")),
                    )
                    bCookieWritten.complete(Unit)
                    runBlocking { aFinishedCookieAttempt.await() }
                }
                val body = if (isLogin) {
                    """{"Version":"4","Variables":{"member_uid":"202","member_username":"userB","formhash":"hashB"}}"""
                } else {
                    """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA"}}"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client3 = YamiboClient(cookieJar = mutableJar3, callFactory = callFactory3)
        client3.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val jobA = launch(Dispatchers.IO) {
            client3.requestMobileApi(mapOf("module" to "forumindex"))
        }
        aStarted.await()
        client3.requestMobileApi(
            parameters = mapOf("module" to "login", "loginsubmit" to "yes"),
            form = mapOf("username" to "userB"),
        )
        jobA.join()
        assertEquals("token_b_login", storedCookies3.single { it.name == "EeqY_2132_auth" }.value)
        assertEquals("uid_202", client3.authScopeKey.value)

        // Case 3b: Normal request R starts AFTER explicit login B starts (same cookieWriteEpoch)
        // and tries to write A's cookie BEFORE B finishes JSON parsing / updateCachedSession().
        val storedCookies3b = mutableListOf(cookie("EeqY_2132_auth", "token_a"))
        val mutableJar3b = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies3b) {
                    cookies.forEach { incoming ->
                        storedCookies3b.removeAll { it.name == incoming.name }
                        storedCookies3b += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies3b) { storedCookies3b.toList() }
        }
        val bCookieWritten3b = kotlinx.coroutines.CompletableDeferred<Unit>()
        val rFinishedCookieAttempt3b = kotlinx.coroutines.CompletableDeferred<Unit>()
        lateinit var client3b: YamiboClient
        val callFactory3b = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isLogin = request.url.queryParameter("loginsubmit") == "yes"
                if (isLogin) {
                    client3b.effectiveCookieJar.saveFromResponse(
                        request.url,
                        listOf(cookie("EeqY_2132_auth", "token_b_exclusive")),
                    )
                    bCookieWritten3b.complete(Unit)
                    runBlocking { rFinishedCookieAttempt3b.await() }
                } else {
                    client3b.effectiveCookieJar.saveFromResponse(
                        request.url,
                        listOf(cookie("EeqY_2132_auth", "token_a_during_login")),
                    )
                    rFinishedCookieAttempt3b.complete(Unit)
                }
                val body = if (isLogin) {
                    """{"Version":"4","Variables":{"member_uid":"202","member_username":"userB","formhash":"hashB"}}"""
                } else {
                    """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA"}}"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client3b = YamiboClient(cookieJar = mutableJar3b, callFactory = callFactory3b)
        client3b.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val jobB = launch(Dispatchers.IO) {
            client3b.requestMobileApi(
                parameters = mapOf("module" to "login", "loginsubmit" to "yes"),
                form = mapOf("username" to "userB"),
            )
        }
        bCookieWritten3b.await()
        // R starts AFTER B has already started and bumped cookieWriteEpoch, while B is still active.
        client3b.requestMobileApi(mapOf("module" to "forumindex"))
        jobB.join()
        assertEquals("token_b_exclusive", storedCookies3b.single { it.name == "EeqY_2132_auth" }.value)
        assertEquals("uid_202", client3b.authScopeKey.value)

        // Case 4: Cold start UID-only response sets newPrompt=5, then the same-UID session confirmation ITSELF
        // carries stale newPrompt=1 -> must NOT overwrite 5 with 1 (and subsequent V0 with newPrompt=2 also blocked).
        val client4 = YamiboClient(
            cookieJar = CountingCookieJar(listOf(cookie("EeqY_2132_auth", "token_x"))),
        )
        val snap0 = client4.captureMobileApiMetaSnapshot()
        client4.applyMobileApiMetadataPatch(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = null,
            noticePatch = YamiboNoticeCountsPatch(newPrompt = 5),
            expectedAuthVersion = snap0.authVersion,
        )
        assertEquals(5, client4.noticeCounts.value.newPrompt)
        client4.applyMobileApiMetadataPatch(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = YamiboSession("", "hashA", 10, 30, 101, "userA"),
            noticePatch = YamiboNoticeCountsPatch(newPrompt = 1, newPm = 3),
            expectedAuthVersion = snap0.authVersion,
        )
        assertEquals(5, client4.noticeCounts.value.newPrompt)
        assertEquals(3, client4.noticeCounts.value.newPm)
        client4.applyMobileApiMetadataPatch(
            hasMemberUid = true,
            rawUid = 101,
            parsedSession = null,
            noticePatch = YamiboNoticeCountsPatch(newPrompt = 2),
            expectedAuthVersion = snap0.authVersion,
        )
        assertEquals(5, client4.noticeCounts.value.newPrompt)

        // Case 5: Concurrent normal request returning member_uid=0 during explicit login B MUST NOT
        // bump authVersion/cookieWriteEpoch or block B's own auth cookie write.
        val storedCookies5 = mutableListOf(cookie("EeqY_2132_auth", "token_a"))
        val mutableJar5 = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies5) {
                    cookies.forEach { incoming ->
                        storedCookies5.removeAll { it.name == incoming.name }
                        storedCookies5 += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies5) { storedCookies5.toList() }
        }
        val loginStarted5 = kotlinx.coroutines.CompletableDeferred<Unit>()
        val guestRespDone5 = kotlinx.coroutines.CompletableDeferred<Unit>()
        lateinit var client5: YamiboClient
        val callFactory5 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isLogin = request.url.queryParameter("loginsubmit") == "yes"
                if (isLogin) {
                    loginStarted5.complete(Unit)
                    runBlocking { guestRespDone5.await() }
                    client5.effectiveCookieJar.saveFromResponse(
                        request.url,
                        listOf(cookie("EeqY_2132_auth", "token_b_survived_guest")),
                    )
                }
                val body = if (isLogin) {
                    """{"Version":"4","Variables":{"member_uid":"202","member_username":"userB","formhash":"hashB"}}"""
                } else {
                    """{"Version":"4","Variables":{"member_uid":"0"}}"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client5 = YamiboClient(cookieJar = mutableJar5, callFactory = callFactory5)
        client5.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val loginJob5 = launch(Dispatchers.IO) {
            client5.requestMobileApi(
                parameters = mapOf("module" to "login", "loginsubmit" to "yes"),
                form = mapOf("username" to "userB"),
            )
        }
        loginStarted5.await()
        // Concurrent getCurrentSession(forceRefresh = true) returns member_uid=0 while login B is active:
        // MUST NOT commit guest state or disrupt B's login!
        val authApi5 = YamiboAuthApi(client5)
        val concurrentSession = authApi5.getCurrentSession(forceRefresh = true)
        assertEquals(101, concurrentSession?.uid)
        assertTrue(client5.isAuthenticated.value)
        assertEquals("uid_101", client5.authScopeKey.value)
        guestRespDone5.complete(Unit)
        loginJob5.join()
        assertEquals("token_b_survived_guest", storedCookies5.single { it.name == "EeqY_2132_auth" }.value)
        assertEquals("uid_202", client5.authScopeKey.value)

        // Case 6: During logout() secondary verification, a concurrent normal request MUST NOT write back old auth cookie.
        val storedCookies6 = mutableListOf(cookie("EeqY_2132_auth", "token_a"))
        val mutableJar6 = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies6) {
                    cookies.forEach { incoming ->
                        storedCookies6.removeAll { it.name == incoming.name }
                        storedCookies6 += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies6) { storedCookies6.toList() }
        }
        val verifyEntered6 = kotlinx.coroutines.CompletableDeferred<Unit>()
        val staleWriteAttempted6 = kotlinx.coroutines.CompletableDeferred<Unit>()
        lateinit var client6: YamiboClient
        val callFactory6 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isLogout = request.url.queryParameter("mlogout") == "1"
                val isVerify = request.url.queryParameter("module") == "login" && !isLogout
                when {
                    isLogout -> {
                        storedCookies6.clear()
                    }
                    isVerify -> {
                        verifyEntered6.complete(Unit)
                        runBlocking { staleWriteAttempted6.await() }
                    }
                    else -> {
                        client6.effectiveCookieJar.saveFromResponse(
                            request.url,
                            listOf(cookie("EeqY_2132_auth", "token_a_resurrected")),
                        )
                        staleWriteAttempted6.complete(Unit)
                    }
                }
                val body = when {
                    isLogout -> """{"Version":"4","Variables":{}}"""
                    isVerify -> """{"Version":"4","Variables":{"member_uid":"0"}}"""
                    else -> """{"Version":"4","Variables":{"member_uid":"101","member_username":"userA"}}"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        client6 = YamiboClient(cookieJar = mutableJar6, callFactory = callFactory6)
        client6.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))
        val authApi6 = YamiboAuthApi(client6)

        val logoutJob6 = launch(Dispatchers.IO) { authApi6.logout() }
        verifyEntered6.await()
        client6.requestMobileApi(mapOf("module" to "forumindex"))
        logoutJob6.join()
        assertTrue(storedCookies6.isEmpty())
        assertFalse(client6.isAuthenticated.value)

        // Case 7: Explicit login writes B's cookie then fails JSON parsing; A's stale in-flight request
        // MUST NOT bind A's session to B's cookie, and A's session is invalidated to cookie scope.
        val storedCookies7 = mutableListOf(cookie("EeqY_2132_auth", "token_a"))
        val mutableJar7 = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(storedCookies7) {
                    cookies.forEach { incoming ->
                        storedCookies7.removeAll { it.name == incoming.name }
                        storedCookies7 += incoming
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                synchronized(storedCookies7) { storedCookies7.toList() }
        }
        val aInFlight7 = kotlinx.coroutines.CompletableDeferred<Unit>()
        val loginFailed7 = kotlinx.coroutines.CompletableDeferred<Unit>()
        lateinit var client7: YamiboClient
        val callFactory7 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isLogin = request.url.queryParameter("loginsubmit") == "yes"
                if (!isLogin) {
                    aInFlight7.complete(Unit)
                    runBlocking { loginFailed7.await() }
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"Version":"4","Variables":{"member_uid":"101","member_username":"userA"}}""".toResponseBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                } else {
                    client7.effectiveCookieJar.saveFromResponse(
                        request.url,
                        listOf(cookie("EeqY_2132_auth", "token_b_failed_parse")),
                    )
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("not-valid-json".toResponseBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                }
            }
            .build()
        client7 = YamiboClient(cookieJar = mutableJar7, callFactory = callFactory7)
        client7.updateCachedSession(YamiboSession("", "hashA", 10, 30, 101, "userA"))

        val jobA7 = launch(Dispatchers.IO) {
            client7.requestMobileApi(mapOf("module" to "forumindex"))
        }
        aInFlight7.await()
        val loginErr7 = runCatching {
            client7.requestMobileApi(
                parameters = mapOf("module" to "login", "loginsubmit" to "yes"),
                form = mapOf("username" to "userB"),
            )
        }.exceptionOrNull()
        assertTrue(loginErr7 is YamiboApiException)
        loginFailed7.complete(Unit)
        jobA7.join()

        assertNull(client7.getCurrentCachedSession())
        assertTrue(client7.authScopeKey.value.startsWith("auth_"))
    }
}
