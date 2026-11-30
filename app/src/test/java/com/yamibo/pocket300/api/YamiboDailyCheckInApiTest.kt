package com.yamibo.pocket300.api

import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class YamiboDailyCheckInApiTest {
    @Test
    fun parsesAvailableCheckInAndToken() {
        val page = parseDailyCheckInPage(
            """
                <div class="signbtn cl">
                    <a href="plugin.php?id=zqlj_sign&amp;sign=abc123ef" class="btna">点击打卡</a>
                </div>
            """.trimIndent(),
            "$YAMIBO_ORIGIN/plugin.php?id=zqlj_sign",
        )

        assertEquals(YamiboDailyCheckInState.AVAILABLE, page.status.state)
        assertEquals("abc123ef", page.signToken)
    }

    @Test
    fun parsesCompletedCheckIn() {
        val page = parseDailyCheckInPage(
            """<div class='signbtn cl'><span class='btna'>今日已打卡</span></div>""",
            "$YAMIBO_ORIGIN/plugin.php?id=zqlj_sign",
        )

        assertEquals(YamiboDailyCheckInState.CHECKED_IN, page.status.state)
        assertNull(page.signToken)
    }

    @Test
    fun parsesSuccessfulCheckInSubmissionMessage() {
        val page = parseDailyCheckInSubmission(
            """<div id="messagetext"><p>恭喜您，打卡成功！</p></div>""",
            "$YAMIBO_ORIGIN/plugin.php?id=zqlj_sign&sign=abc123ef",
        )

        assertEquals(YamiboDailyCheckInState.CHECKED_IN, page.status.state)
        assertNull(page.signToken)
    }

    @Test
    fun parsesAlreadyCheckedInSubmissionMessage() {
        val page = parseDailyCheckInSubmission(
            """<script>showDialog('您今天已经打过卡了，请勿重复操作！');</script>""",
            "$YAMIBO_ORIGIN/plugin.php?id=zqlj_sign&sign=abc123ef",
        )

        assertEquals(YamiboDailyCheckInState.CHECKED_IN, page.status.state)
        assertNull(page.signToken)
    }

    @Test
    fun doesNotTreatRankingStatusAsViewerCheckIn() {
        assertCheckInError(YamiboApiErrorCode.INVALID_RESPONSE) {
            parseDailyCheckInPage(
                """<th>今日状态</th><td>今日已打卡</td>""",
                "$YAMIBO_ORIGIN/plugin.php?id=zqlj_sign",
            )
        }
    }

    @Test
    fun rejectsLoginRedirect() {
        assertCheckInError(YamiboApiErrorCode.SERVER_ERROR) {
            parseDailyCheckInPage(
                """<form id="loginform"></form>""",
                "$YAMIBO_ORIGIN/member.php?mod=logging&action=login",
            )
        }
    }

    @Test
    fun surfacesPluginErrorMessage() {
        try {
            parseDailyCheckInSubmission(
                """<div id="messagetext"><p>当前用户组无权打卡&amp;领取奖励</p></div>""",
                "$YAMIBO_ORIGIN/plugin.php?id=zqlj_sign&sign=abc123ef",
            )
            fail("Expected YamiboApiException")
        } catch (error: YamiboApiException) {
            assertEquals(YamiboApiErrorCode.SERVER_ERROR, error.code)
            assertEquals("当前用户组无权打卡&领取奖励", error.message)
        }
    }

    @Test
    fun reusesCachedSignTokenAndCheckedInStatusWithinSameDay() = runBlocking {
        var now = 1_000L
        var today = LocalDate.of(2026, 11, 30)
        val requestedUrls = mutableListOf<String>()
        val client = YamiboClient(
            cookieJar = CookieJar.NO_COOKIES,
            clockMillis = { now },
            callFactory = stubCallFactory { request ->
                val url = request.url.toString()
                requestedUrls += url
                val (contentType, body) = when {
                    "module=login" in url -> "application/json" to
                        """{"Version":"4","Variables":{"member_uid":"42","member_username":"alice","formhash":"h1"}}"""
                    "sign=abc123ef" in url -> "text/html" to
                        """<div id="messagetext"><p>恭喜您，打卡成功！</p></div>"""
                    else -> "text/html" to
                        """<div class="signbtn cl"><a href="plugin.php?id=zqlj_sign&amp;sign=abc123ef">点击打卡</a></div>"""
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("HTTP 200")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            },
        )
        val checkInApi = YamiboDailyCheckInApi(client, dayKeyProvider = { today })

        assertEquals(YamiboDailyCheckInState.AVAILABLE, checkInApi.getStatus().state)
        assertEquals(2, requestedUrls.size) // login + status page

        // Subsequent status read hits cache.
        assertEquals(YamiboDailyCheckInState.AVAILABLE, checkInApi.getStatus().state)
        assertEquals(2, requestedUrls.size)

        // Check-in reuses cached signToken instead of refetching the status page.
        assertEquals(YamiboDailyCheckInState.CHECKED_IN, checkInApi.checkIn().state)
        assertEquals(3, requestedUrls.size)

        // Checked-in status stays cached for the rest of the calendar day.
        now += 600_000L
        assertEquals(YamiboDailyCheckInState.CHECKED_IN, checkInApi.getStatus().state)
        assertEquals(4, requestedUrls.size) // session refreshed after TTL, check-in page still cached

        // Next day invalidates the checked-in cache.
        today = today.plusDays(1)
        assertEquals(YamiboDailyCheckInState.AVAILABLE, checkInApi.getStatus().state)
        assertEquals(5, requestedUrls.size)
    }

    private fun stubCallFactory(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()

    private fun assertCheckInError(
        expected: YamiboApiErrorCode,
        block: () -> Unit,
    ) {
        try {
            block()
            fail("Expected YamiboApiException")
        } catch (error: YamiboApiException) {
            assertEquals(expected, error.code)
        }
    }
}
