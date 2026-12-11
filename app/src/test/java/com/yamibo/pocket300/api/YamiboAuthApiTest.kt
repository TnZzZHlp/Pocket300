package com.yamibo.pocket300.api

import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboAuthApiTest {
    @Test
    fun parsesAuthenticatedSession() {
        val response = DiscuzResponse(
            variables = JSONObject(
                """{"member_uid":"42","member_username":"alice","member_avatar":"a","formhash":"h","groupid":"10","readaccess":"20"}""",
            ),
            message = null,
            error = null,
            version = "4",
            charset = "UTF-8",
        )
        val session = requireNotNull(parseSession(response))
        assertEquals(42, session.uid)
        assertEquals("alice", session.username)
        assertEquals("h", session.formHash)
    }

    @Test
    fun treatsGuestAsNoSession() {
        val response = DiscuzResponse(JSONObject("""{"member_uid":"0","member_username":""}"""), null, null, null, null)
        assertNull(parseSession(response))
    }

    @Test
    fun parsesSecurityQuestions() {
        val html = """<select name="questionid"><option value="0">未设置</option><option value='2'>爷爷&amp;奶奶</option></select>"""
        assertEquals(
            listOf(SecurityQuestionOption(0, "未设置"), SecurityQuestionOption(2, "爷爷&奶奶")),
            parseSecurityQuestionsFromLoginPage(html),
        )
    }

    @Test
    fun parsesProfileAndNormalizesAvatar() {
        val html = """
            <title>Alice 的个人资料 - 百合会</title>
            <img src="/uc_server/avatar.php?uid=42&amp;size=small">
            <ul><li><em>注册时间：</em>2020-01-01</li></ul>
        """.trimIndent()
        val profile = parseUserProfilePage(html, "$YAMIBO_ORIGIN/home.php?uid=42", 42)
        assertEquals("Alice", profile.displayName)
        assertEquals("$YAMIBO_ORIGIN/uc_server/avatar.php?uid=42&size=small", profile.avatarUrl)
        assertEquals(listOf(YamiboProfileField("注册时间", "2020-01-01")), profile.fields)
    }

    @Test
    fun parsesStaticProfileAvatarAndPreservesCacheVersion() {
        val html = """
            <img src="/uc_server/avatar.php?uid=42&amp;size=small">
            <img src="/uc_server/data/avatar/000/59/42/15_avatar_small.jpg?ts=1742136902&amp;v=2" class="user_avatar">
        """.trimIndent()
        val profile = parseUserProfilePage(html, "$YAMIBO_ORIGIN/home.php?uid=594215", 594215)
        assertEquals(
            "$YAMIBO_ORIGIN/uc_server/data/avatar/000/59/42/15_avatar_small.jpg?ts=1742136902&v=2",
            profile.avatarUrl,
        )
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsLoginPageAsProfile() {
        parseUserProfilePage("<form id='loginform'>", "$YAMIBO_ORIGIN/member.php?mod=logging", 42)
    }

    @Test
    fun parsesMobileProfileResponseWithCreditsAndGroup() {
        val response = DiscuzResponse(
            variables = JSONObject(
                """
                {
                  "space": {
                    "uid": "42",
                    "username": "Alice",
                    "credits": "1280",
                    "threads": "12",
                    "posts": "345",
                    "friends": "8",
                    "extcredits1": "50",
                    "regdate": "2021-03-04",
                    "oltime": "25",
                    "sightml": "<b>Hello</b>",
                    "group": { "grouptitle": "<font color=\"#f00\">正式会员</font>" }
                  },
                  "extcredits": {
                    "1": { "title": "对象", "unit": "个" }
                  }
                }
                """.trimIndent(),
            ),
            message = null,
            error = null,
            version = "4",
            charset = "UTF-8",
        )
        val profile = requireNotNull(parseMobileProfileResponse(response, 42))
        assertEquals(42, profile.uid)
        assertEquals("Alice", profile.displayName)
        assertEquals("$YAMIBO_ORIGIN/home.php?mod=space&uid=42", profile.profileUrl)
        assertTrue(profile.fields.contains(YamiboProfileField("用户组", "正式会员")))
        assertTrue(profile.fields.contains(YamiboProfileField("积分", "1280")))
        assertTrue(profile.fields.contains(YamiboProfileField("主题", "12")))
        assertTrue(profile.fields.contains(YamiboProfileField("回帖", "345")))
        assertTrue(profile.fields.contains(YamiboProfileField("对象", "50 个")))
        assertTrue(profile.fields.contains(YamiboProfileField("在线时间", "25 小时")))
        assertTrue(profile.fields.contains(YamiboProfileField("个人签名", "Hello")))
    }

    @Test
    fun formatsUnixTimestampsInMobileProfileFieldsAndRejectsMismatchedUid() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        assertEquals("2019-05-24 09:39", formatProfileTimeValue("1558661954", zone))
        assertEquals("2021-03-04", formatProfileTimeValue("2021-03-04", zone))
        assertNull(formatProfileTimeValue("0", zone))

        val mismatched = DiscuzResponse(
            variables = JSONObject("""{"space":{"uid":999,"username":"Other"}}"""),
            message = null,
            error = null,
            version = "4",
            charset = "UTF-8",
        )
        assertNull(parseMobileProfileResponse(mismatched, 42))

        val missingUid = DiscuzResponse(
            variables = JSONObject("""{"space":{"username":"NoUid"}}"""),
            message = null,
            error = null,
            version = "4",
            charset = "UTF-8",
        )
        assertNull(parseMobileProfileResponse(missingUid, 42))
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsDiscuzErrorPageWhenParsingOtherUserProfile() {
        val errorHtml = """<div id="messagetext" class="alert_error"><p>抱歉，您没有权限查看该用户资料</p></div>"""
        parseUserProfilePage(errorHtml, "$YAMIBO_ORIGIN/home.php?mod=space&uid=42", 42, requireValidProfile = true)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsEmptyHtmlWhenValidProfileIsRequired() {
        parseUserProfilePage("<html><body></body></html>", "$YAMIBO_ORIGIN/home.php?mod=space&uid=42", 42, requireValidProfile = true)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsRedirectedOtherUserProfilePageWhenValidProfileIsRequired() {
        val otherHtml = """<title>Other 的个人资料 - 百合会</title><ul><li><em>用户组：</em>普通会员</li></ul>"""
        parseUserProfilePage(otherHtml, "$YAMIBO_ORIGIN/home.php?mod=space&uid=999", 42, requireValidProfile = true)
    }

    @Test
    fun parsesNumericLastVisitAndMergesSupplementalProfileFields() {
        val response = DiscuzResponse(
            variables = JSONObject(
                """
                {
                  "space": {
                    "uid": 42,
                    "username": "Alice",
                    "credits": 500,
                    "lastvisit": 1700000000
                  }
                }
                """.trimIndent(),
            ),
            message = null,
            error = null,
            version = "4",
            charset = "UTF-8",
        )
        val mobileProfile = requireNotNull(parseMobileProfileResponse(response, 42))
        assertTrue(mobileProfile.fields.any { it.label == "最后访问" && it.value.startsWith("2023-11-") })

        val base = YamiboUserProfile(
            avatarUrl = "$YAMIBO_ORIGIN/avatar.jpg",
            displayName = "Alice",
            fields = listOf(YamiboProfileField("积分", "500")),
            profileUrl = "$YAMIBO_ORIGIN/home.php?mod=space&uid=42",
            uid = 42,
        )
        val supplemental = YamiboUserProfile(
            avatarUrl = "$YAMIBO_ORIGIN/avatar.jpg",
            displayName = "Alice",
            fields = listOf(
                YamiboProfileField("积分", "999"),
                YamiboProfileField("最后访问", "2026-12-11 16:00"),
            ),
            profileUrl = "$YAMIBO_ORIGIN/home.php?mod=space&uid=42",
            uid = 42,
        )
        val merged = mergeUserProfiles(base, supplemental)
        assertEquals(
            listOf(
                YamiboProfileField("积分", "500"),
                YamiboProfileField("最后访问", "2026-12-11 16:00"),
            ),
            merged.fields,
        )
    }

    @Test
    fun detectsMobileProfileAuthAndNotFoundErrors() {
        val loginError = parseMobileProfileError(
            DiscuzResponse(null, DiscuzMessage(message = "请先登录", code = "to_login"), null, "4", "UTF-8"),
        )
        assertEquals("not_authenticated", loginError?.serverCode)

        val missingError = parseMobileProfileError(
            DiscuzResponse(null, DiscuzMessage(message = "用户不存在", code = "space_does_not_exist"), null, "4", "UTF-8"),
        )
        assertEquals("space_does_not_exist", missingError?.serverCode)
    }

    @Test
    fun fetchesOtherUserProfileWithoutMycenterWhenFallingBackToHtml() = runBlocking {
        val requestedUrls = mutableListOf<String>()
        val client = YamiboClient(
            cookieJar = CookieJar.NO_COOKIES,
            callFactory = stubCallFactory { request ->
                requestedUrls += request.url.toString()
                if (request.url.encodedPath.contains("api/mobile")) {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("HTTP 200")
                        .body("""{"Version":"4","Variables":{}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("HTTP 200")
                        .body(
                            """<title>Bob 的个人资料 - 百合会</title><ul><li><em>用户组：</em>普通会员</li></ul>"""
                                .toResponseBody("text/html".toMediaType()),
                        )
                        .build()
                }
            },
        )
        val profile = YamiboAuthApi(client).getUserProfile(99, isSelf = false)
        assertEquals("Bob", profile.displayName)
        assertEquals(2, requestedUrls.size)
        assertTrue(requestedUrls[0].contains("module=profile"))
        assertTrue(requestedUrls[1].contains("uid=99"))
        assertFalse(requestedUrls[1].contains("mycenter=1"))
    }

    @Test
    fun detectsValidDiscuzAuthCookiesAndRejectsDeletedOrBlankValues() {
        val domain = "bbs.yamibo.com"
        assertTrue(
            hasDiscuzAuthCookie(
                listOf(Cookie.Builder().domain(domain).name("EeqY_2132_auth").value("token").build()),
            ),
        )
        assertTrue(
            hasDiscuzAuthCookie(
                listOf(Cookie.Builder().domain(domain).name("auth").value("token").build()),
            ),
        )
        assertFalse(
            hasDiscuzAuthCookie(
                listOf(Cookie.Builder().domain(domain).name("EeqY_2132_auth").value("deleted").build()),
            ),
        )
        assertFalse(
            hasDiscuzAuthCookie(
                listOf(Cookie.Builder().domain(domain).name("EeqY_2132_auth").value("").build()),
            ),
        )
        assertFalse(
            hasDiscuzAuthCookie(
                listOf(Cookie.Builder().domain(domain).name("EeqY_2132_saltkey").value("abc").build()),
            ),
        )
        assertFalse(hasDiscuzAuthCookie(emptyList()))
    }

    @Test
    fun seedsAndUpdatesClientAuthenticationStateFromSessionResponses() = runBlocking {
        val cookieClient = YamiboClient(
            cookieJar = object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
                override fun loadForRequest(url: HttpUrl): List<Cookie> = listOf(
                    Cookie.Builder().domain("bbs.yamibo.com").name("EeqY_2132_auth").value("token").build(),
                )
            },
        )
        assertTrue(cookieClient.isAuthenticated.value)

        val responses = ArrayDeque(
            listOf(
                """{"Version":"4","Variables":{"member_uid":"42","member_username":"alice"}}""",
                """{"Version":"4","Variables":{"member_uid":"0","member_username":""}}""",
            ),
        )
        val guestClient = YamiboClient(
            cookieJar = CookieJar.NO_COOKIES,
            callFactory = stubCallFactory { request ->
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("HTTP 200")
                    .body(responses.removeFirst().toResponseBody("application/json".toMediaType()))
                    .build()
            },
        )
        assertFalse(guestClient.isAuthenticated.value)

        guestClient.requestMobileApi(mapOf("module" to "login"))
        assertTrue(guestClient.isAuthenticated.value)

        guestClient.requestMobileApi(mapOf("module" to "login"))
        assertFalse(guestClient.isAuthenticated.value)
    }

    @Test
    fun reusesCachedSessionFromMobileApiResponsesWithoutExtraLoginRequest() = runBlocking {
        var now = 10_000L
        var requestCount = 0
        val client = YamiboClient(
            cookieJar = CookieJar.NO_COOKIES,
            clockMillis = { now },
            callFactory = stubCallFactory { request ->
                requestCount++
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("HTTP 200")
                    .body(
                        """{"Version":"4","Variables":{"member_uid":"42","member_username":"alice","formhash":"hash-1"}}"""
                            .toResponseBody("application/json".toMediaType()),
                    )
                    .build()
            },
        )
        val auth = YamiboAuthApi(client)

        // Any mobile API response populates the cached session.
        client.requestMobileApi(mapOf("module" to "forumindex"))
        assertEquals(1, requestCount)

        val cached = requireNotNull(auth.getCurrentSession())
        assertEquals(42, cached.uid)
        assertEquals("hash-1", cached.formHash)
        assertEquals(1, requestCount)

        // Force refresh bypasses the cache.
        auth.getCurrentSession(forceRefresh = true)
        assertEquals(2, requestCount)

        // Advancing past TTL triggers a fresh request.
        now += 120_000L
        auth.getCurrentSession()
        assertEquals(3, requestCount)
    }

    @Test
    fun cachesLoginSecurityQuestionsAfterFirstFetch() = runBlocking {
        var requestCount = 0
        val client = YamiboClient(
            cookieJar = CookieJar.NO_COOKIES,
            callFactory = stubCallFactory { request ->
                requestCount++
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("HTTP 200")
                    .body(
                        """<select name="questionid"><option value="0">未设置</option><option value="1">问题一</option></select>"""
                            .toResponseBody("text/html".toMediaType()),
                    )
                    .build()
            },
        )
        val auth = YamiboAuthApi(client)

        val first = auth.getLoginSecurityQuestions()
        val second = auth.getLoginSecurityQuestions()

        assertEquals(first, second)
        assertEquals(2, first.size)
        assertEquals(1, requestCount)
    }

    private fun stubCallFactory(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()
}
