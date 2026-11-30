package com.yamibo.pocket300.api

import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

enum class YamiboDailyCheckInState { AVAILABLE, CHECKED_IN }

data class YamiboDailyCheckInStatus(
    val state: YamiboDailyCheckInState,
)

class YamiboDailyCheckInApi(
    private val client: YamiboClient,
    private val dayKeyProvider: () -> LocalDate = { LocalDate.now() },
) {
    private data class CachedCheckInEntry(
        val authVersion: Long,
        val uid: Int,
        val day: LocalDate,
        val page: ParsedDailyCheckInPage,
        val recordedAtMillis: Long,
    )

    private val cacheLock = Any()
    private val fetchMutex = Mutex()
    private var cachedEntry: CachedCheckInEntry? = null

    suspend fun getStatus(forceRefresh: Boolean = false): YamiboDailyCheckInStatus {
        val session = requireSession()
        val authVersion = client.authVersion
        val today = dayKeyProvider()
        if (!forceRefresh) {
            getCachedPage(authVersion, session.uid, today)?.let { return it.status }
        }
        return fetchMutex.withLock {
            if (!forceRefresh) {
                getCachedPage(authVersion, session.uid, today)?.let { return@withLock it.status }
            }
            val fetched = requestStatus()
            saveCachedPage(authVersion, session.uid, today, fetched)
            fetched.status
        }
    }

    suspend fun checkIn(): YamiboDailyCheckInStatus {
        val session = requireSession()
        val authVersion = client.authVersion
        val today = dayKeyProvider()
        val cached = getCachedPage(authVersion, session.uid, today)
        val current = if (cached != null) {
            cached
        } else {
            requestStatus().also { saveCachedPage(authVersion, session.uid, today, it) }
        }
        if (current.status.state == YamiboDailyCheckInState.CHECKED_IN) {
            AppLogger.debug(TAG) { "Daily check-in skipped because it is already complete" }
            return current.status
        }

        val token = current.signToken ?: checkInInvalid("百合会签到页缺少打卡校验值")
        val response = client.requestPage(
            "/plugin.php",
            mapOf(
                "id" to CHECK_IN_PLUGIN_ID,
                "mobile" to "2",
                "sign" to token,
            ),
        )
        val result = parseDailyCheckInSubmission(response.html, response.url)
        if (result.status.state != YamiboDailyCheckInState.CHECKED_IN) {
            throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "签到未完成，请稍后重试")
        }
        saveCachedPage(authVersion, session.uid, today, result)
        AppLogger.info(TAG) { "Daily check-in completed successfully" }
        return result.status
    }

    private fun getCachedPage(
        authVersion: Long,
        uid: Int,
        today: LocalDate,
    ): ParsedDailyCheckInPage? {
        val now = client.clockMillis()
        synchronized(cacheLock) {
            val entry = cachedEntry ?: return null
            if (entry.authVersion != authVersion || entry.uid != uid || entry.day != today) {
                return null
            }
            if (entry.page.status.state == YamiboDailyCheckInState.CHECKED_IN) {
                return entry.page
            }
            if (now - entry.recordedAtMillis >= AVAILABLE_STATUS_TTL_MILLIS) {
                return null
            }
            return entry.page
        }
    }

    private fun saveCachedPage(
        authVersion: Long,
        uid: Int,
        today: LocalDate,
        page: ParsedDailyCheckInPage,
    ) {
        val now = client.clockMillis()
        synchronized(cacheLock) {
            cachedEntry = CachedCheckInEntry(
                authVersion = authVersion,
                uid = uid,
                day = today,
                page = page,
                recordedAtMillis = now,
            )
        }
    }

    private suspend fun requireSession(): YamiboSession =
        YamiboAuthApi(client).getCurrentSession()
            ?: throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")

    private suspend fun requestStatus(): ParsedDailyCheckInPage {
        val response = client.requestPage(
            "/plugin.php",
            mapOf("id" to CHECK_IN_PLUGIN_ID, "mobile" to "2"),
        )
        return parseDailyCheckInPage(response.html, response.url)
    }

    private companion object {
        const val TAG = "DailyCheckIn"
        const val AVAILABLE_STATUS_TTL_MILLIS = 300_000L
    }
}

internal data class ParsedDailyCheckInPage(
    val status: YamiboDailyCheckInStatus,
    val signToken: String?,
)

internal fun parseDailyCheckInSubmission(html: String, responseUrl: String): ParsedDailyCheckInPage {
    if (!isDailyCheckInLoginPage(html, responseUrl)) {
        val message = dailyCheckInText(html)
        if (CHECK_IN_SUCCESS_MESSAGES.any { it in message }) {
            return ParsedDailyCheckInPage(
                YamiboDailyCheckInStatus(YamiboDailyCheckInState.CHECKED_IN),
                null,
            )
        }
    }
    return parseDailyCheckInPage(html, responseUrl)
}

internal fun parseDailyCheckInPage(html: String, responseUrl: String): ParsedDailyCheckInPage {
    if (isDailyCheckInLoginPage(html, responseUrl)) {
        throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, "请先登录百合会", "not_authenticated")
    }

    val button = Regex(
        """<div\b[^>]*class=["'][^"']*\bsignbtn\b[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE,
    ).find(html)?.groupValues?.get(1)
    if (button == null) {
        val message = Regex(
            """<div\b[^>]*\bid=["']messagetext["'][^>]*>[\s\S]*?<p\b[^>]*>([\s\S]*?)</p>""",
            RegexOption.IGNORE_CASE,
        ).find(html)?.groupValues?.get(1)?.let(::dailyCheckInText)
        if (!message.isNullOrEmpty()) {
            throw YamiboApiException(YamiboApiErrorCode.SERVER_ERROR, message)
        }
        checkInInvalid("百合会返回了无法识别的签到页")
    }
    val buttonText = dailyCheckInText(button)

    if ("今日已打卡" in buttonText) {
        return ParsedDailyCheckInPage(
            YamiboDailyCheckInStatus(YamiboDailyCheckInState.CHECKED_IN),
            null,
        )
    }

    val token = Regex(
        """href=["'][^"']*\bsign=([A-Za-z0-9]+)[^"']*["'][^>]*>\s*点击打卡\s*</a>""",
        RegexOption.IGNORE_CASE,
    ).find(button)?.groupValues?.get(1)
        ?: checkInInvalid("百合会签到页缺少可用的打卡入口")
    return ParsedDailyCheckInPage(
        YamiboDailyCheckInStatus(YamiboDailyCheckInState.AVAILABLE),
        token,
    )
}

private fun isDailyCheckInLoginPage(html: String, responseUrl: String): Boolean =
    responseUrl.contains("member.php", ignoreCase = true) &&
        responseUrl.contains("mod=logging", ignoreCase = true) ||
        Regex("""<form\b[^>]*\bid=["']loginform""", RegexOption.IGNORE_CASE).containsMatchIn(html)

private fun dailyCheckInText(value: String): String = value
    .replace(Regex("""<[^>]+>"""), " ")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(Regex("""\s+"""), " ")
    .trim()

private fun checkInInvalid(message: String): Nothing =
    throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, message)

private const val CHECK_IN_PLUGIN_ID = "zqlj_sign"
private val CHECK_IN_SUCCESS_MESSAGES = listOf(
    "恭喜您，打卡成功",
    "您今天已经打过卡了",
)
