package com.yamibo.pocket300.api

import android.webkit.CookieManager
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

const val YAMIBO_ORIGIN = "https://bbs.yamibo.com"
internal const val GUEST_AUTH_SCOPE_KEY = "guest"

internal fun hasDiscuzAuthCookie(cookies: List<Cookie>): Boolean = cookies.any(::isDiscuzAuthCookie)

private fun isDiscuzAuthCookie(cookie: Cookie): Boolean =
    (cookie.name == "auth" || cookie.name.endsWith("_auth")) &&
        cookie.value.isNotBlank() &&
        !cookie.value.equals("deleted", ignoreCase = true)

internal fun discuzAuthScopeKey(cookies: List<Cookie>): String {
    val authCookies = cookies
        .filter(::isDiscuzAuthCookie)
        .sortedWith(compareBy<Cookie> { it.name }.thenBy { it.value })
    if (authCookies.isEmpty()) return GUEST_AUTH_SCOPE_KEY
    val digest = MessageDigest.getInstance("SHA-256")
    authCookies.forEach { cookie ->
        digest.update(cookie.name.toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(cookie.value.toByteArray(Charsets.UTF_8))
        digest.update(0)
    }
    val hex = digest.digest().take(8).joinToString("") { byte -> "%02x".format(byte) }
    return "auth_$hex"
}

enum class YamiboApiErrorCode { INVALID_RESPONSE, NETWORK_ERROR, SERVER_ERROR }

class YamiboApiException(
    val code: YamiboApiErrorCode,
    message: String,
    val serverCode: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

data class DiscuzMessage(val message: String, val code: String)

data class DiscuzResponse(
    val variables: JSONObject?,
    val message: DiscuzMessage?,
    val error: String?,
    val version: String?,
    val charset: String?,
)

data class YamiboPageResponse(val html: String, val url: String)

data class YamiboNoticeCounts(
    val newPrompt: Int = 0,
    val newPm: Int = 0,
    val newMyPost: Int = 0,
    val newPush: Int = 0,
) {
    val unreadNotifications: Int
        get() = maxOf(newPrompt, newMyPost)

    val totalUnread: Int
        get() = unreadNotifications + newPm
}

internal fun parseNoticeCounts(variables: JSONObject?): YamiboNoticeCounts? {
    val notice = variables?.objectOrNull("notice") ?: return null
    fun countField(key: String): Int =
        notice.opt(key)?.toString()?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    return YamiboNoticeCounts(
        newPrompt = countField("newprompt"),
        newPm = countField("newpm"),
        newMyPost = countField("newmypost"),
        newPush = countField("newpush"),
    )
}

internal data class CachedSessionEntry(
    val session: YamiboSession?,
    val recordedAtMillis: Long,
)

/**
 * Shared Yamibo transport. A single cookie jar is deliberately retained for the
 * lifetime of the client because Discuz authentication is held in HttpOnly cookies.
 */
class YamiboClient(
    private val cookieJar: CookieJar = AndroidCookieJar(),
    timeoutMillis: Long = 15_000,
    userAgent: String = POCKET300_USER_AGENT,
    private val requestGate: YamiboRequestGate? = null,
    private val callFactory: Call.Factory = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .addInterceptor(Pocket300UserAgentInterceptor(userAgent))
        .connectTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build(),
    internal val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val initialCookieScopeKey: String = runCatching {
        discuzAuthScopeKey(cookieJar.loadForRequest(YAMIBO_ORIGIN.toHttpUrl()))
    }.getOrDefault(GUEST_AUTH_SCOPE_KEY)

    private val _isAuthenticated = MutableStateFlow(initialCookieScopeKey != GUEST_AUTH_SCOPE_KEY)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _authScopeKey = MutableStateFlow(initialCookieScopeKey)
    val authScopeKey: StateFlow<String> = _authScopeKey.asStateFlow()

    internal fun readCookieScopeKey(): String = runCatching {
        discuzAuthScopeKey(cookieJar.loadForRequest(YAMIBO_ORIGIN.toHttpUrl()))
    }.getOrDefault(GUEST_AUTH_SCOPE_KEY)

    private val _noticeCounts = MutableStateFlow(YamiboNoticeCounts())
    val noticeCounts: StateFlow<YamiboNoticeCounts> = _noticeCounts.asStateFlow()

    private val sessionLock = Any()
    private var cachedSessionEntry: CachedSessionEntry? = null
    private var lastKnownUid: Int? = null

    @Volatile
    internal var authVersion: Long = 0L
        private set

    internal val sessionFetchMutex = Mutex()

    internal fun updateAuthenticated(authenticated: Boolean) {
        synchronized(sessionLock) {
            val previousAuth = _isAuthenticated.value
            _isAuthenticated.value = authenticated
            if (!authenticated) {
                cachedSessionEntry = CachedSessionEntry(null, clockMillis())
                _noticeCounts.value = YamiboNoticeCounts()
                _authScopeKey.value = GUEST_AUTH_SCOPE_KEY
                if (lastKnownUid != null || previousAuth) {
                    lastKnownUid = null
                    authVersion++
                }
            } else {
                val uid = lastKnownUid
                if (uid != null && uid > 0) {
                    _authScopeKey.value = "uid_$uid"
                }
                if (!previousAuth) {
                    authVersion++
                }
            }
        }
    }

    internal fun updateCachedSession(
        session: YamiboSession?,
        expectedAuthVersion: Long? = null,
    ) {
        synchronized(sessionLock) {
            if (expectedAuthVersion != null && authVersion != expectedAuthVersion) {
                return
            }
            val previousSession = cachedSessionEntry?.session
            val merged = if (
                session != null &&
                session.formHash.isBlank() &&
                previousSession != null &&
                previousSession.uid == session.uid &&
                previousSession.formHash.isNotBlank()
            ) {
                session.copy(formHash = previousSession.formHash)
            } else {
                session
            }
            val nextUid = merged?.uid
            val previousAuth = _isAuthenticated.value
            val nextAuth = merged != null
            if (lastKnownUid != nextUid || previousAuth != nextAuth) {
                lastKnownUid = nextUid
                authVersion++
            }
            cachedSessionEntry = CachedSessionEntry(merged, clockMillis())
            _isAuthenticated.value = nextAuth
            _authScopeKey.value = if (nextUid != null && nextUid > 0) {
                "uid_$nextUid"
            } else {
                GUEST_AUTH_SCOPE_KEY
            }
        }
    }

    internal fun getFreshCachedSession(maxAgeMillis: Long): CachedSessionEntry? {
        val now = clockMillis()
        synchronized(sessionLock) {
            val entry = cachedSessionEntry ?: return null
            if (now - entry.recordedAtMillis >= maxAgeMillis) return null
            return entry
        }
    }

    internal fun clearUnreadPromptCount() {
        val current = _noticeCounts.value
        if (current.newPrompt != 0 || current.newMyPost != 0) {
            _noticeCounts.value = current.copy(newPrompt = 0, newMyPost = 0)
        }
    }

    internal fun clearUnreadPmCount() {
        val current = _noticeCounts.value
        if (current.newPm != 0) {
            _noticeCounts.value = current.copy(newPm = 0)
        }
    }

    internal fun invalidateSessionCache() {
        synchronized(sessionLock) {
            cachedSessionEntry = null
        }
    }

    suspend fun requestMobileApi(
        parameters: Map<String, String>,
        form: Map<String, String>? = null,
    ): DiscuzResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(mobileApiUrl(parameters)).apply {
            if (form != null) {
                val body = FormBody.Builder().apply {
                    form.forEach { (key, value) -> add(key, value) }
                }.build()
                post(body)
            }
        }.build()

        val requestAuthVersion = authVersion
        val isExplicitAuthMutation = parameters["module"] == "login" &&
            (parameters["loginsubmit"] == "yes" || parameters["mlogout"] == "1")
        val text = execute(request, expectJson = true)
        val root = try {
            JSONObject(text.body)
        } catch (error: JSONException) {
            AppLogger.error(TAG, error) {
                "Could not parse mobile API response; responseLength=${text.body.length}"
            }
            throw YamiboApiException(
                YamiboApiErrorCode.INVALID_RESPONSE,
                "百合会返回了无法解析的数据",
                cause = error,
            )
        }
        val variables = root.objectOrNull("Variables")
        if (root.has("Variables") && variables == null) {
            AppLogger.error(TAG) { "Mobile API response contained an invalid Variables field" }
            throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, "百合会返回了无法识别的数据")
        }
        val messageObject = root.objectOrNull("Message")
        DiscuzResponse(
            variables = variables,
            message = messageObject?.let {
                DiscuzMessage(it.stringOrEmpty("messagestr"), it.stringOrEmpty("messageval"))
            },
            error = root.nonBlankStringOrNull("error"),
            version = root.stringOrNull("Version"),
            charset = root.stringOrNull("Charset"),
        ).also { response ->
            if (!isExplicitAuthMutation && variables != null && variables.has("member_uid")) {
                when (val rawUid = variables.stringOrNull("member_uid")?.toIntOrNull()) {
                    0 -> updateCachedSession(null, expectedAuthVersion = requestAuthVersion)
                    else -> if (rawUid != null && rawUid > 0) {
                        parseSession(response)?.let { session ->
                            updateCachedSession(session, expectedAuthVersion = requestAuthVersion)
                        }
                    }
                }
            }
            if (authVersion == requestAuthVersion) {
                parseNoticeCounts(variables)?.let { counts ->
                    _noticeCounts.value = counts
                }
            }
        }
    }

    internal suspend fun requestMobileMultipart(
        parameters: Map<String, String>,
        body: MultipartBody,
    ): String = withContext(Dispatchers.IO) {
        execute(Request.Builder().url(mobileApiUrl(parameters)).post(body).build(), expectJson = false).body
    }

    private fun mobileApiUrl(parameters: Map<String, String>): HttpUrl = "$YAMIBO_ORIGIN/api/mobile/index.php"
        .toHttpUrl().newBuilder()
        .addQueryParameter("version", "4")
        .apply { parameters.forEach { (key, value) -> addQueryParameter(key, value) } }
        .build()

    suspend fun requestPage(
        path: String,
        parameters: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
    ): YamiboPageResponse = requestPageInternal(
        path = path,
        queryParameters = parameters.map { (key, value) -> key to value },
        formFields = form?.map { (key, value) -> key to value },
    )

    suspend fun requestPage(
        path: String,
        parameters: Map<String, String>,
        formFields: List<Pair<String, String>>,
    ): YamiboPageResponse = requestPageInternal(
        path = path,
        queryParameters = parameters.map { (key, value) -> key to value },
        formFields = formFields,
    )

    suspend fun requestPage(
        path: String,
        queryParameters: List<Pair<String, String>>,
        formFields: List<Pair<String, String>>? = null,
    ): YamiboPageResponse = requestPageInternal(path, queryParameters, formFields)

    private suspend fun requestPageInternal(
        path: String,
        queryParameters: List<Pair<String, String>>,
        formFields: List<Pair<String, String>>?,
    ): YamiboPageResponse = withContext(Dispatchers.IO) {
        require(path.startsWith('/') && !path.startsWith("//")) {
            "path must be an absolute Yamibo path"
        }
        val base = "$YAMIBO_ORIGIN$path".toHttpUrl()
        val url = base.newBuilder().apply {
            queryParameters.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val request = Request.Builder().url(url).apply {
            if (formFields != null) {
                val body = FormBody.Builder().apply {
                    formFields.forEach { (key, value) -> add(key, value) }
                }.build()
                post(body)
            }
        }.build()
        val response = execute(request, expectJson = false)
        YamiboPageResponse(response.body, response.url)
    }

    private suspend fun execute(request: Request, expectJson: Boolean): TextResponse {
        val firstAttempt = withContext(Dispatchers.IO) {
            executeOnce(request)
        }
        if (!isYamiboBrowserChallenge(firstAttempt.statusCode, firstAttempt.contentType, firstAttempt.body, expectJson)) {
            if (firstAttempt.statusCode !in 200..299) {
                throw YamiboApiException(
                    YamiboApiErrorCode.SERVER_ERROR,
                    "百合会请求失败（HTTP ${firstAttempt.statusCode}）",
                )
            }
            return TextResponse(firstAttempt.body, firstAttempt.url)
        }

        AppLogger.info(TAG) {
            "${request.safeLogSummary()} received browser verification challenge (HTTP ${firstAttempt.statusCode})"
        }
        val gate = requestGate ?: throw YamiboApiException(
            YamiboApiErrorCode.SERVER_ERROR,
            "百合会需要完成浏览器验证，请稍后重试",
            "browser_verification",
        )
        try {
            gate.awaitReady(request.url.toString())
        } catch (error: YamiboWafException) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                error.message ?: "百合会浏览器验证失败",
                "browser_verification",
                error,
            )
        }

        val retryAttempt = withContext(Dispatchers.IO) {
            executeOnce(request)
        }
        if (isYamiboBrowserChallenge(retryAttempt.statusCode, retryAttempt.contentType, retryAttempt.body, expectJson)) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "百合会需要完成浏览器验证，请稍后重试",
                "browser_verification",
            )
        }
        if (retryAttempt.statusCode !in 200..299) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "百合会请求失败（HTTP ${retryAttempt.statusCode}）",
            )
        }
        return TextResponse(retryAttempt.body, retryAttempt.url)
    }

    private fun executeOnce(request: Request): RawHttpResponse {
        val requestSummary = request.safeLogSummary()
        val startedAtNanos = System.nanoTime()
        AppLogger.debug(TAG) { "$requestSummary started" }
        try {
            callFactory.newCall(request).execute().use { response ->
                val contentType = response.body.contentType()?.toString()
                val body = try {
                    response.body.string()
                } catch (error: IOException) {
                    AppLogger.error(TAG, error) {
                        "$requestSummary response could not be read after ${elapsedMillis(startedAtNanos)} ms"
                    }
                    throw YamiboApiException(
                        YamiboApiErrorCode.INVALID_RESPONSE,
                        "百合会返回了无法读取的数据",
                        cause = error,
                    )
                }
                if (!response.isSuccessful) {
                    AppLogger.warn(TAG) {
                        "$requestSummary failed with HTTP ${response.code} in " +
                            "${elapsedMillis(startedAtNanos)} ms"
                    }
                } else {
                    AppLogger.debug(TAG) {
                        "$requestSummary completed with HTTP ${response.code} in " +
                            "${elapsedMillis(startedAtNanos)} ms; responseLength=${body.length}"
                    }
                }
                return RawHttpResponse(
                    statusCode = response.code,
                    contentType = contentType,
                    body = body,
                    url = response.request.url.toString(),
                )
            }
        } catch (error: YamiboApiException) {
            throw error
        } catch (error: IOException) {
            val timedOut = error is java.net.SocketTimeoutException || error is java.io.InterruptedIOException
            AppLogger.warn(TAG, error) {
                "$requestSummary ${if (timedOut) "timed out" else "failed"} after " +
                    "${elapsedMillis(startedAtNanos)} ms"
            }
            throw YamiboApiException(
                YamiboApiErrorCode.NETWORK_ERROR,
                if (timedOut) "连接百合会超时" else "无法连接百合会",
                cause = error,
            )
        }
    }

    private data class RawHttpResponse(
        val statusCode: Int,
        val contentType: String?,
        val body: String,
        val url: String,
    )

    private data class TextResponse(val body: String, val url: String)

    private companion object {
        const val TAG = "YamiboClient"

        fun elapsedMillis(startedAtNanos: Long): Long =
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanos)
    }
}

/**
 * Deliberately excludes query parameters, request headers, cookies, and form
 * bodies because they may contain credentials or user-provided content.
 */
internal fun Request.safeLogSummary(): String = "$method ${url.encodedPath}"

/**
 * Bridges OkHttp to Android's persistent cookie store. This preserves Discuz
 * login across API modules and app process restarts, including HttpOnly cookies.
 */
class AndroidCookieJar(
    private val manager: CookieManager = CookieManager.getInstance(),
) : CookieJar {
    init {
        manager.setAcceptCookie(true)
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { manager.setCookie(url.toString(), it.toString(), null) }
        manager.flush()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> = manager.getCookie(url.toString())
        ?.split(';')
        ?.mapNotNull { Cookie.parse(url, it.trim()) }
        .orEmpty()
}

internal fun JSONObject.objectOrNull(key: String): JSONObject? =
    if (!has(key) || isNull(key)) null else opt(key) as? JSONObject

internal fun JSONObject.arrayOrNull(key: String): JSONArray? =
    if (!has(key) || isNull(key)) null else opt(key) as? JSONArray

internal fun JSONObject.stringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else opt(key) as? String

internal fun JSONObject.stringOrEmpty(key: String): String = stringOrNull(key).orEmpty()

internal fun JSONObject.nonBlankStringOrNull(key: String): String? =
    stringOrNull(key)?.takeIf(String::isNotBlank)

internal fun invalidResponse(message: String): Nothing =
    throw YamiboApiException(YamiboApiErrorCode.INVALID_RESPONSE, message)

internal fun JSONObject.requiredString(key: String, context: String): String =
    stringOrNull(key) ?: invalidResponse("$context 缺少有效的 $key 字段")

internal fun JSONObject.positiveInt(key: String, context: String): Int {
    val value = requiredString(key, context).toIntOrNull()
    if (value == null || value <= 0) invalidResponse("$context 包含无效的 $key 字段")
    return value
}

internal fun JSONObject.nonNegativeInt(key: String, context: String, fallback: Int = 0): Int {
    val raw = stringOrNull(key) ?: return fallback
    val value = raw.toIntOrNull()
    if (value == null || value < 0) invalidResponse("$context 包含无效的 $key 字段")
    return value
}
