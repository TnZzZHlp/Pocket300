package com.yamibo.pocket300.api

import android.webkit.CookieManager
import com.yamibo.pocket300.logging.AppLogger
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

internal fun isDiscuzAuthCookieName(name: String): Boolean =
    name == "auth" || name.endsWith("_auth") ||
        name == "saltkey" || name.endsWith("_saltkey") ||
        name == "sid" || name.endsWith("_sid")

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
    internal val acceptedAuthVersion: Long? = null,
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

internal data class YamiboNoticeCountsPatch(
    val newPrompt: Int? = null,
    val newPm: Int? = null,
    val newMyPost: Int? = null,
    val newPush: Int? = null,
) {
    val isEmpty: Boolean
        get() = newPrompt == null && newPm == null && newMyPost == null && newPush == null
}

internal fun parseNoticeCountsPatch(variables: JSONObject?): YamiboNoticeCountsPatch? {
    val notice = variables?.objectOrNull("notice") ?: return null
    fun countField(key: String): Int? {
        if (!notice.has(key) || notice.isNull(key)) return null
        return when (val raw = notice.opt(key)) {
            is Int -> raw.takeIf { it >= 0 }
            is Long -> raw.takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt()
            is String -> raw.trim().toIntOrNull()?.takeIf { it >= 0 }
            else -> null
        }
    }
    val patch = YamiboNoticeCountsPatch(
        newPrompt = countField("newprompt"),
        newPm = countField("newpm"),
        newMyPost = countField("newmypost"),
        newPush = countField("newpush"),
    )
    return patch.takeUnless { it.isEmpty }
}

internal fun parseNoticeCounts(variables: JSONObject?): YamiboNoticeCounts? {
    val patch = parseNoticeCountsPatch(variables) ?: return null
    return YamiboNoticeCounts(
        newPrompt = patch.newPrompt ?: 0,
        newPm = patch.newPm ?: 0,
        newMyPost = patch.newMyPost ?: 0,
        newPush = patch.newPush ?: 0,
    )
}

internal data class YamiboAuthState(
    val scopeKey: String,
    val explicitAuthEpoch: Long = 0L,
)

internal data class MobileApiMetaSnapshot(
    val authVersion: Long,
    val promptClearEpoch: Long,
    val pmClearEpoch: Long,
    val cookieWriteEpoch: Long = 0L,
)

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
    callFactory: Call.Factory? = null,
    internal val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val initialCookieScopeKey: String = runCatching {
        discuzAuthScopeKey(cookieJar.loadForRequest(YAMIBO_ORIGIN.toHttpUrl()))
    }.getOrDefault(GUEST_AUTH_SCOPE_KEY)

    private val _isAuthenticated = MutableStateFlow(initialCookieScopeKey != GUEST_AUTH_SCOPE_KEY)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _authScopeKey = MutableStateFlow(initialCookieScopeKey)
    val authScopeKey: StateFlow<String> = _authScopeKey.asStateFlow()

    private val _authState = MutableStateFlow(YamiboAuthState(scopeKey = initialCookieScopeKey, explicitAuthEpoch = 0L))
    internal val authState: StateFlow<YamiboAuthState> = _authState.asStateFlow()

    internal fun readCookieScopeKey(): String = runCatching {
        discuzAuthScopeKey(cookieJar.loadForRequest(YAMIBO_ORIGIN.toHttpUrl()))
    }.getOrDefault(GUEST_AUTH_SCOPE_KEY)

    private val _noticeCounts = MutableStateFlow(YamiboNoticeCounts())
    val noticeCounts: StateFlow<YamiboNoticeCounts> = _noticeCounts.asStateFlow()

    private val sessionLock = Any()
    private val requestAuthVersionLocal = ThreadLocal<Long?>()
    private val requestCookieWriteEpochLocal = ThreadLocal<Long?>()
    private val requestExplicitAuthTokenLocal = ThreadLocal<Long?>()
    private val requestExpectedUidLocal = ThreadLocal<Int?>()
    private val requestExpectedCookieScopeLocal = ThreadLocal<String?>()
    private val requestRequireConfirmedSessionLocal = ThreadLocal<Boolean?>()
    private var cachedSessionEntry: CachedSessionEntry? = null
    private var sessionCookieScopeKey: String = GUEST_AUTH_SCOPE_KEY
    private var lastKnownUid: Int? = null
    private var coldStartResolvedFromVersion: Long? = null
    private var coldStartResolvedUid: Int? = null
    private var coldStartNoticeUid: Int? = null
    private var explicitAuthEpoch: Long = 0L
    private var cookieWriteEpoch: Long = 0L
    private var nextExplicitAuthToken: Long = 0L
    private var activeExplicitAuthToken: Long? = null
    private var promptClearEpoch: Long = 0L
    private var promptClearUid: Int? = null
    private var pmClearEpoch: Long = 0L
    private var pmClearUid: Int? = null
    private var promptUpdatedForCurrentAuth: Boolean = false
    private var myPostUpdatedForCurrentAuth: Boolean = false
    private var pmUpdatedForCurrentAuth: Boolean = false
    private var pushUpdatedForCurrentAuth: Boolean = false

    @Volatile
    internal var currentCachedUid: Int? = null
        private set

    @Volatile
    internal var authVersion: Long = 0L
        private set

    internal val effectiveCookieJar: CookieJar = AuthVersionedCookieJar(cookieJar)

    private val actualCallFactory: Call.Factory = callFactory ?: SharedHttpClients.base.newBuilder()
        .cookieJar(effectiveCookieJar)
        .addInterceptor(Pocket300UserAgentInterceptor(userAgent))
        .connectTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private class AuthChangedIoException : IOException("登录状态已变化，请重新确认后再提交")

    private class ExplicitAuthTransactionElement(
        val token: Long,
    ) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<ExplicitAuthTransactionElement>
    }

    internal suspend fun <T> withExplicitAuthTransaction(block: suspend () -> T): T {
        val existing = coroutineContext[ExplicitAuthTransactionElement]
        if (existing != null) return block()
        return authMutationMutex.withLock {
            val cookieScopeBefore = readCookieScopeKey()
            val (token, authVersionBefore) = synchronized(sessionLock) {
                cookieWriteEpoch++
                coldStartResolvedFromVersion = null
                coldStartResolvedUid = null
                val allocated = ++nextExplicitAuthToken
                activeExplicitAuthToken = allocated
                allocated to authVersion
            }
            try {
                withContext(ExplicitAuthTransactionElement(token)) {
                    block()
                }
            } finally {
                val cookieScopeAfter = readCookieScopeKey()
                synchronized(sessionLock) {
                    if (activeExplicitAuthToken == token) {
                        cookieWriteEpoch++
                        activeExplicitAuthToken = null
                        if (authVersion == authVersionBefore && cookieScopeAfter != cookieScopeBefore) {
                            cachedSessionEntry = null
                            currentCachedUid = null
                            sessionCookieScopeKey = GUEST_AUTH_SCOPE_KEY
                            lastKnownUid = null
                            coldStartResolvedFromVersion = null
                            coldStartResolvedUid = null
                            coldStartNoticeUid = null
                            promptClearUid = null
                            pmClearUid = null
                            promptUpdatedForCurrentAuth = false
                            myPostUpdatedForCurrentAuth = false
                            pmUpdatedForCurrentAuth = false
                            pushUpdatedForCurrentAuth = false
                            authVersion++
                            _noticeCounts.value = YamiboNoticeCounts()
                            _isAuthenticated.value = cookieScopeAfter != GUEST_AUTH_SCOPE_KEY
                            _authScopeKey.value = cookieScopeAfter
                            _authState.value = YamiboAuthState(cookieScopeAfter, explicitAuthEpoch)
                        }
                    }
                }
            }
        }
    }

    private inner class AuthVersionedCookieJar(
        private val delegate: CookieJar,
    ) : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (cookies.isEmpty()) return
            val requestVersion = requestAuthVersionLocal.get()
            val requestCookieEpoch = requestCookieWriteEpochLocal.get()
            val requestExplicitToken = requestExplicitAuthTokenLocal.get()
            synchronized(sessionLock) {
                val activeToken = activeExplicitAuthToken
                val blockAuthCookies = if (activeToken != null) {
                    requestExplicitToken != activeToken
                } else {
                    val versionStale = requestVersion != null &&
                        !isAuthVersionValidLocked(requestVersion, allowColdStartContinuation = true)
                    val cookieEpochStale = requestCookieEpoch != null &&
                        requestCookieEpoch != cookieWriteEpoch
                    versionStale || cookieEpochStale
                }
                val filtered = if (blockAuthCookies) {
                    cookies.filterNot { isDiscuzAuthCookieName(it.name) }
                } else {
                    cookies
                }
                if (filtered.isNotEmpty()) {
                    delegate.saveFromResponse(url, filtered)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val expectedUid = requestExpectedUidLocal.get()
            val expectedCookieScope = requestExpectedCookieScopeLocal.get()
            val requireConfirmed = requestRequireConfirmedSessionLocal.get() ?: true
            return synchronized(sessionLock) {
                val cookies = delegate.loadForRequest(url)
                if (expectedUid != null || expectedCookieScope != null) {
                    verifyRequestIdentityLocked(
                        expectedUid = expectedUid,
                        expectedCookieScope = expectedCookieScope,
                        requireConfirmedSession = requireConfirmed,
                        actualCookieScope = discuzAuthScopeKey(cookies),
                    )
                }
                cookies
            }
        }
    }

    internal fun getCurrentCachedSession(): YamiboSession? = synchronized(sessionLock) {
        cachedSessionEntry?.session
    }

    internal val sessionFetchMutex = Mutex()
    internal val authMutationMutex = Mutex()

    internal fun updateAuthenticated(authenticated: Boolean) {
        synchronized(sessionLock) {
            val previousAuth = _isAuthenticated.value
            _isAuthenticated.value = authenticated
            if (!authenticated) {
                cachedSessionEntry = CachedSessionEntry(null, clockMillis())
                currentCachedUid = null
                _noticeCounts.value = YamiboNoticeCounts()
                _authScopeKey.value = GUEST_AUTH_SCOPE_KEY
                _authState.value = YamiboAuthState(GUEST_AUTH_SCOPE_KEY, explicitAuthEpoch)
                if (lastKnownUid != null || previousAuth) {
                    lastKnownUid = null
                    coldStartResolvedFromVersion = null
                    coldStartResolvedUid = null
                    coldStartNoticeUid = null
                    authVersion++
                }
            } else {
                val uid = lastKnownUid
                if (uid != null && uid > 0) {
                    val scope = "uid_$uid"
                    _authScopeKey.value = scope
                    _authState.value = YamiboAuthState(scope, explicitAuthEpoch)
                }
                if (!previousAuth) {
                    coldStartResolvedFromVersion = null
                    coldStartResolvedUid = null
                    coldStartNoticeUid = null
                    authVersion++
                }
            }
        }
    }

    internal fun updateCachedSession(
        session: YamiboSession?,
        expectedAuthVersion: Long? = null,
        noticeCounts: YamiboNoticeCounts? = null,
        isExplicitAuthAction: Boolean = false,
        explicitAuthToken: Long? = null,
    ): YamiboSession? {
        synchronized(sessionLock) {
            if (!isExplicitAuthAction && activeExplicitAuthToken != null) {
                return cachedSessionEntry?.session
            }
            if (isExplicitAuthAction && explicitAuthToken != null && activeExplicitAuthToken != explicitAuthToken) {
                return cachedSessionEntry?.session
            }
            if (expectedAuthVersion != null && authVersion != expectedAuthVersion) {
                return cachedSessionEntry?.session
            }
            if (isExplicitAuthAction) {
                explicitAuthEpoch++
            }
            val merged = applySessionLocked(session, isExplicitAuthAction = isExplicitAuthAction)
            if (noticeCounts != null) {
                _noticeCounts.value = noticeCounts
                promptUpdatedForCurrentAuth = true
                myPostUpdatedForCurrentAuth = true
                pmUpdatedForCurrentAuth = true
                pushUpdatedForCurrentAuth = true
            }
            return merged
        }
    }

    internal fun applyMobileApiMetadata(
        hasMemberUid: Boolean,
        rawUid: Int?,
        parsedSession: YamiboSession?,
        noticeCounts: YamiboNoticeCounts?,
        expectedAuthVersion: Long,
        expectedPromptClearEpoch: Long? = null,
        expectedPmClearEpoch: Long? = null,
    ): Long? = applyMobileApiMetadataPatch(
        hasMemberUid = hasMemberUid,
        rawUid = rawUid,
        parsedSession = parsedSession,
        noticePatch = noticeCounts?.let {
            YamiboNoticeCountsPatch(
                newPrompt = it.newPrompt,
                newPm = it.newPm,
                newMyPost = it.newMyPost,
                newPush = it.newPush,
            )
        },
        expectedAuthVersion = expectedAuthVersion,
        expectedPromptClearEpoch = expectedPromptClearEpoch,
        expectedPmClearEpoch = expectedPmClearEpoch,
    )

    internal fun applyMobileApiMetadataPatch(
        hasMemberUid: Boolean,
        rawUid: Int?,
        parsedSession: YamiboSession?,
        noticePatch: YamiboNoticeCountsPatch?,
        expectedAuthVersion: Long,
        expectedPromptClearEpoch: Long? = null,
        expectedPmClearEpoch: Long? = null,
        expectedCookieWriteEpoch: Long? = null,
    ): Long? {
        synchronized(sessionLock) {
            if (activeExplicitAuthToken != null) {
                return null
            }
            if (expectedCookieWriteEpoch != null && expectedCookieWriteEpoch != cookieWriteEpoch) {
                return null
            }
            val hasPositiveUid = hasMemberUid && rawUid != null && rawUid > 0
            val isSameAccountColdStartContinuation =
                coldStartResolvedFromVersion == expectedAuthVersion &&
                    hasPositiveUid &&
                    rawUid == coldStartResolvedUid
            if (authVersion != expectedAuthVersion) {
                if (!isSameAccountColdStartContinuation) return null
                if (noticePatch != null) {
                    val current = _noticeCounts.value
                    val promptBarrierMatchesUid = promptClearUid == null || promptClearUid == rawUid
                    val pmBarrierMatchesUid = pmClearUid == null || pmClearUid == rawUid
                    val promptClearAllows = expectedPromptClearEpoch == null ||
                        expectedPromptClearEpoch == promptClearEpoch ||
                        !promptBarrierMatchesUid
                    val pmClearAllows = expectedPmClearEpoch == null ||
                        expectedPmClearEpoch == pmClearEpoch ||
                        !pmBarrierMatchesUid
                    val allowPrompt = !promptUpdatedForCurrentAuth && promptClearAllows
                    val allowMyPost = !myPostUpdatedForCurrentAuth && promptClearAllows
                    val allowPm = !pmUpdatedForCurrentAuth && pmClearAllows
                    val allowPush = !pushUpdatedForCurrentAuth
                    _noticeCounts.value = YamiboNoticeCounts(
                        newPrompt = if (allowPrompt && noticePatch.newPrompt != null) noticePatch.newPrompt else current.newPrompt,
                        newPm = if (allowPm && noticePatch.newPm != null) noticePatch.newPm else current.newPm,
                        newMyPost = if (allowMyPost && noticePatch.newMyPost != null) noticePatch.newMyPost else current.newMyPost,
                        newPush = if (allowPush && noticePatch.newPush != null) noticePatch.newPush else current.newPush,
                    )
                    if (allowPrompt && noticePatch.newPrompt != null) {
                        promptUpdatedForCurrentAuth = true
                    }
                    if (allowMyPost && noticePatch.newMyPost != null) {
                        myPostUpdatedForCurrentAuth = true
                    }
                    if (allowPm && noticePatch.newPm != null) {
                        pmUpdatedForCurrentAuth = true
                    }
                    if (allowPush && noticePatch.newPush != null) {
                        pushUpdatedForCurrentAuth = true
                    }
                }
                return authVersion
            }
            val previousAuthVersion = authVersion
            val hadSameColdStartUid = lastKnownUid == null && coldStartNoticeUid != null && coldStartNoticeUid == rawUid
            if (hasMemberUid) {
                when (rawUid) {
                    null -> return null
                    0 -> applySessionLocked(null)
                    else -> if (rawUid > 0) {
                        if (parsedSession != null) {
                            applySessionLocked(parsedSession)
                        } else if (
                            (lastKnownUid != null && lastKnownUid != rawUid) ||
                            !_isAuthenticated.value ||
                            (lastKnownUid == null && coldStartNoticeUid != null && coldStartNoticeUid != rawUid)
                        ) {
                            return null
                        }
                    } else {
                        return null
                    }
                }
            }
            if (noticePatch != null && hasPositiveUid) {
                if (lastKnownUid == null) {
                    coldStartNoticeUid = rawUid
                }
                val identityChanged = authVersion != previousAuthVersion
                val wasColdStartResolution = identityChanged && coldStartResolvedFromVersion == previousAuthVersion
                val isRealAccountSwitch = identityChanged && !wasColdStartResolution
                val protectUpdatedColdStartFields = wasColdStartResolution && hadSameColdStartUid
                val base = if (isRealAccountSwitch) YamiboNoticeCounts() else _noticeCounts.value
                val promptBarrierMatchesUid = promptClearUid == null || promptClearUid == rawUid
                val pmBarrierMatchesUid = pmClearUid == null || pmClearUid == rawUid
                val promptClearAllows = isRealAccountSwitch ||
                    expectedPromptClearEpoch == null ||
                    expectedPromptClearEpoch == promptClearEpoch ||
                    !promptBarrierMatchesUid
                val pmClearAllows = isRealAccountSwitch ||
                    expectedPmClearEpoch == null ||
                    expectedPmClearEpoch == pmClearEpoch ||
                    !pmBarrierMatchesUid
                val allowPrompt = promptClearAllows && (!protectUpdatedColdStartFields || !promptUpdatedForCurrentAuth)
                val allowMyPost = promptClearAllows && (!protectUpdatedColdStartFields || !myPostUpdatedForCurrentAuth)
                val allowPm = pmClearAllows && (!protectUpdatedColdStartFields || !pmUpdatedForCurrentAuth)
                val allowPush = !protectUpdatedColdStartFields || !pushUpdatedForCurrentAuth
                _noticeCounts.value = YamiboNoticeCounts(
                    newPrompt = if (allowPrompt && noticePatch.newPrompt != null) noticePatch.newPrompt else base.newPrompt,
                    newPm = if (allowPm && noticePatch.newPm != null) noticePatch.newPm else base.newPm,
                    newMyPost = if (allowMyPost && noticePatch.newMyPost != null) noticePatch.newMyPost else base.newMyPost,
                    newPush = if (allowPush && noticePatch.newPush != null) noticePatch.newPush else base.newPush,
                )
                if (allowPrompt && noticePatch.newPrompt != null) {
                    promptUpdatedForCurrentAuth = true
                }
                if (allowMyPost && noticePatch.newMyPost != null) {
                    myPostUpdatedForCurrentAuth = true
                }
                if (allowPm && noticePatch.newPm != null) {
                    pmUpdatedForCurrentAuth = true
                }
                if (allowPush && noticePatch.newPush != null) {
                    pushUpdatedForCurrentAuth = true
                }
            }
            return authVersion
        }
    }

    private fun applySessionLocked(
        session: YamiboSession?,
        isExplicitAuthAction: Boolean = false,
    ): YamiboSession? {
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
        val identityChanged = lastKnownUid != nextUid || previousAuth != nextAuth
        if (identityChanged || isExplicitAuthAction) {
            val previousVersion = authVersion
            val isColdStartUidResolution =
                !isExplicitAuthAction && previousAuth && lastKnownUid == null && nextUid != null && nextUid > 0
            lastKnownUid = nextUid
            authVersion++
            if (isColdStartUidResolution) {
                coldStartResolvedFromVersion = previousVersion
                coldStartResolvedUid = nextUid
                if (coldStartNoticeUid != null && coldStartNoticeUid != nextUid) {
                    _noticeCounts.value = YamiboNoticeCounts()
                    promptUpdatedForCurrentAuth = false
                    myPostUpdatedForCurrentAuth = false
                    pmUpdatedForCurrentAuth = false
                    pushUpdatedForCurrentAuth = false
                }
                coldStartNoticeUid = null
            } else {
                cookieWriteEpoch++
                coldStartResolvedFromVersion = null
                coldStartResolvedUid = null
                coldStartNoticeUid = null
                promptClearUid = null
                pmClearUid = null
                promptUpdatedForCurrentAuth = false
                myPostUpdatedForCurrentAuth = false
                pmUpdatedForCurrentAuth = false
                pushUpdatedForCurrentAuth = false
                _noticeCounts.value = YamiboNoticeCounts()
            }
        }
        cachedSessionEntry = CachedSessionEntry(merged, clockMillis())
        currentCachedUid = merged?.uid
        sessionCookieScopeKey = if (merged != null) readCookieScopeKey() else GUEST_AUTH_SCOPE_KEY
        _isAuthenticated.value = nextAuth
        val nextScope = if (nextUid != null && nextUid > 0) {
            "uid_$nextUid"
        } else {
            GUEST_AUTH_SCOPE_KEY
        }
        _authScopeKey.value = nextScope
        _authState.value = YamiboAuthState(nextScope, explicitAuthEpoch)
        return merged
    }

    internal fun getFreshCachedSession(maxAgeMillis: Long): CachedSessionEntry? {
        val now = clockMillis()
        synchronized(sessionLock) {
            val entry = cachedSessionEntry ?: return null
            if (now - entry.recordedAtMillis >= maxAgeMillis) return null
            return entry
        }
    }

    internal fun captureMobileApiMetaSnapshot(): MobileApiMetaSnapshot = synchronized(sessionLock) {
        MobileApiMetaSnapshot(
            authVersion = authVersion,
            promptClearEpoch = promptClearEpoch,
            pmClearEpoch = pmClearEpoch,
            cookieWriteEpoch = cookieWriteEpoch,
        )
    }

    internal fun commitMobileApiMetadata(
        response: DiscuzResponse,
        snapshot: MobileApiMetaSnapshot,
    ): Long? {
        val variables = response.variables
        val hasMemberUid = variables != null && variables.has("member_uid")
        val rawUid = if (hasMemberUid) variables.memberUidOrNull() else null
        val parsedSession = if (rawUid != null && rawUid > 0) parseSession(response) else null
        return applyMobileApiMetadataPatch(
            hasMemberUid = hasMemberUid,
            rawUid = rawUid,
            parsedSession = parsedSession,
            noticePatch = parseNoticeCountsPatch(variables),
            expectedAuthVersion = snapshot.authVersion,
            expectedPromptClearEpoch = snapshot.promptClearEpoch,
            expectedPmClearEpoch = snapshot.pmClearEpoch,
            expectedCookieWriteEpoch = snapshot.cookieWriteEpoch,
        )
    }

    private fun isAuthVersionValidLocked(
        expectedAuthVersion: Long,
        allowColdStartContinuation: Boolean = false,
    ): Boolean = authVersion == expectedAuthVersion ||
        (allowColdStartContinuation && coldStartResolvedFromVersion == expectedAuthVersion)

    internal fun isAuthVersionValid(
        expectedAuthVersion: Long,
        allowColdStartContinuation: Boolean = false,
    ): Boolean = synchronized(sessionLock) {
        isAuthVersionValidLocked(expectedAuthVersion, allowColdStartContinuation)
    }

    internal fun isUidCompatibleWithAuthVersion(expectedAuthVersion: Long, uid: Int): Boolean =
        synchronized(sessionLock) {
            if (uid <= 0) return false
            if (authVersion == expectedAuthVersion) {
                (lastKnownUid == null || lastKnownUid == uid) &&
                    (coldStartNoticeUid == null || coldStartNoticeUid == uid)
            } else {
                coldStartResolvedFromVersion == expectedAuthVersion &&
                    coldStartResolvedUid == uid &&
                    (lastKnownUid == null || lastKnownUid == uid)
            }
        }

    internal fun clearUnreadPromptCount(
        expectedAuthVersion: Long? = null,
        allowColdStartContinuation: Boolean = false,
        expectedUid: Int? = null,
    ) {
        synchronized(sessionLock) {
            val coldStartMatches = allowColdStartContinuation &&
                coldStartResolvedFromVersion == expectedAuthVersion &&
                (expectedUid == null || coldStartResolvedUid == expectedUid)
            val versionMatches = expectedAuthVersion == null ||
                authVersion == expectedAuthVersion ||
                coldStartMatches
            if (!versionMatches) return
            if (expectedUid != null && lastKnownUid != null && lastKnownUid != expectedUid) return
            if (expectedUid != null && lastKnownUid == null && coldStartNoticeUid != null && coldStartNoticeUid != expectedUid) {
                return
            }
            promptClearEpoch++
            promptClearUid = expectedUid ?: lastKnownUid ?: coldStartNoticeUid
            val current = _noticeCounts.value
            if (current.newPrompt != 0 || current.newMyPost != 0) {
                _noticeCounts.value = current.copy(newPrompt = 0, newMyPost = 0)
            }
        }
    }

    internal fun clearUnreadPmCount(
        expectedAuthVersion: Long? = null,
        allowColdStartContinuation: Boolean = false,
        expectedUid: Int? = null,
    ) {
        synchronized(sessionLock) {
            val coldStartMatches = allowColdStartContinuation &&
                coldStartResolvedFromVersion == expectedAuthVersion &&
                (expectedUid == null || coldStartResolvedUid == expectedUid)
            val versionMatches = expectedAuthVersion == null ||
                authVersion == expectedAuthVersion ||
                coldStartMatches
            if (!versionMatches) return
            if (expectedUid != null && lastKnownUid != null && lastKnownUid != expectedUid) return
            if (expectedUid != null && lastKnownUid == null && coldStartNoticeUid != null && coldStartNoticeUid != expectedUid) {
                return
            }
            pmClearEpoch++
            pmClearUid = expectedUid ?: lastKnownUid ?: coldStartNoticeUid
            val current = _noticeCounts.value
            if (current.newPm != 0) {
                _noticeCounts.value = current.copy(newPm = 0)
            }
        }
    }

    internal fun invalidateSessionCache() {
        synchronized(sessionLock) {
            cachedSessionEntry = null
            currentCachedUid = null
        }
    }

    suspend fun requestMobileApi(
        parameters: Map<String, String>,
        form: Map<String, String>? = null,
        applyAuthMetadata: Boolean = true,
        expectedUid: Int? = null,
    ): DiscuzResponse {
        val isExplicitAuthMutation = parameters["module"] == "login" &&
            (parameters["loginsubmit"] == "yes" || parameters["mlogout"] == "1")
        val existingTransactionToken = coroutineContext[ExplicitAuthTransactionElement]?.token
        if (isExplicitAuthMutation && existingTransactionToken == null) {
            return withExplicitAuthTransaction {
                requestMobileApi(
                    parameters = parameters,
                    form = form,
                    applyAuthMetadata = applyAuthMetadata,
                    expectedUid = expectedUid,
                )
            }
        }
        val context = if (isExplicitAuthMutation || existingTransactionToken != null) {
            Dispatchers.IO + NonCancellable
        } else {
            Dispatchers.IO
        }
        return withContext(context) {
            val request = Request.Builder().url(mobileApiUrl(parameters)).apply {
                if (form != null) {
                    val body = FormBody.Builder().apply {
                        form.forEach { (key, value) -> add(key, value) }
                    }.build()
                    post(body)
                }
            }.build()

            val explicitAuthToken = existingTransactionToken
            val metaSnapshot = captureMobileApiMetaSnapshot()
            val text = execute(
                request = request,
                expectJson = true,
                expectedUid = expectedUid,
                explicitAuthToken = explicitAuthToken,
            )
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
            val baseResponse = DiscuzResponse(
                variables = variables,
                message = messageObject?.let {
                    DiscuzMessage(it.stringOrEmpty("messagestr"), it.stringOrEmpty("messageval"))
                },
                error = root.nonBlankStringOrNull("error"),
                version = root.stringOrNull("Version"),
                charset = root.stringOrNull("Charset"),
            )
            val acceptedAuthVersion = if (!applyAuthMetadata) {
                null
            } else if (isExplicitAuthMutation) {
                if (parameters["mlogout"] == "1" && variables?.memberUidOrNull() == 0) {
                    updateCachedSession(
                        null,
                        isExplicitAuthAction = true,
                        explicitAuthToken = explicitAuthToken,
                    )
                } else if (parameters["loginsubmit"] == "yes") {
                    parseSession(baseResponse)?.let { session ->
                        updateCachedSession(
                            session,
                            noticeCounts = parseNoticeCounts(variables),
                            isExplicitAuthAction = true,
                            explicitAuthToken = explicitAuthToken,
                        )
                    }
                }
                null
            } else {
                val hasMemberUid = variables != null && variables.has("member_uid")
                val rawUid = if (hasMemberUid) variables.memberUidOrNull() else null
                val parsedSession = if (rawUid != null && rawUid > 0) parseSession(baseResponse) else null
                applyMobileApiMetadataPatch(
                    hasMemberUid = hasMemberUid,
                    rawUid = rawUid,
                    parsedSession = parsedSession,
                    noticePatch = parseNoticeCountsPatch(variables),
                    expectedAuthVersion = metaSnapshot.authVersion,
                    expectedPromptClearEpoch = metaSnapshot.promptClearEpoch,
                    expectedPmClearEpoch = metaSnapshot.pmClearEpoch,
                    expectedCookieWriteEpoch = metaSnapshot.cookieWriteEpoch,
                )
            }
            baseResponse.copy(acceptedAuthVersion = acceptedAuthVersion)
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
        expectedUid: Int? = null,
        expectedCookieScope: String? = null,
        requireConfirmedSession: Boolean = true,
    ): YamiboPageResponse = requestPageInternal(
        path = path,
        queryParameters = parameters.map { (key, value) -> key to value },
        formFields = form?.map { (key, value) -> key to value },
        expectedUid = expectedUid,
        expectedCookieScope = expectedCookieScope,
        requireConfirmedSession = requireConfirmedSession,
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
        expectedUid: Int? = null,
        expectedCookieScope: String? = null,
        requireConfirmedSession: Boolean = true,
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
        val response = execute(
            request = request,
            expectJson = false,
            expectedUid = expectedUid,
            expectedCookieScope = expectedCookieScope,
            requireConfirmedSession = requireConfirmedSession,
        )
        YamiboPageResponse(response.body, response.url)
    }

    private fun verifyRequestIdentityLocked(
        expectedUid: Int?,
        expectedCookieScope: String?,
        requireConfirmedSession: Boolean,
        actualCookieScope: String,
    ) {
        val currentUid = cachedSessionEntry?.session?.uid
        val uidMismatch = when {
            expectedUid == null -> false
            requireConfirmedSession -> currentUid != expectedUid
            else -> currentUid != null && currentUid != expectedUid
        }
        val sessionCookieMismatch = expectedUid != null &&
            sessionCookieScopeKey != GUEST_AUTH_SCOPE_KEY &&
            actualCookieScope != sessionCookieScopeKey
        val expectedCookieMismatch = expectedCookieScope != null &&
            expectedCookieScope != GUEST_AUTH_SCOPE_KEY &&
            actualCookieScope != expectedCookieScope
        if (uidMismatch || sessionCookieMismatch || expectedCookieMismatch) {
            throw AuthChangedIoException()
        }
    }

    private fun verifyExpectedUid(
        expectedUid: Int?,
        expectedCookieScope: String? = null,
        requireConfirmedSession: Boolean = true,
    ) {
        if (expectedUid == null && expectedCookieScope == null) return
        try {
            synchronized(sessionLock) {
                verifyRequestIdentityLocked(
                    expectedUid = expectedUid,
                    expectedCookieScope = expectedCookieScope,
                    requireConfirmedSession = requireConfirmedSession,
                    actualCookieScope = readCookieScopeKey(),
                )
            }
        } catch (_: AuthChangedIoException) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重新确认后再提交",
                serverCode = "auth_changed",
            )
        }
    }

    private suspend fun execute(
        request: Request,
        expectJson: Boolean,
        expectedUid: Int? = null,
        expectedCookieScope: String? = null,
        requireConfirmedSession: Boolean = true,
        explicitAuthToken: Long? = null,
    ): TextResponse {
        val (requestAuthVersion, requestCookieWriteEpoch) = synchronized(sessionLock) {
            authVersion to cookieWriteEpoch
        }
        val firstAttempt = withContext(Dispatchers.IO) {
            verifyExpectedUid(expectedUid, expectedCookieScope, requireConfirmedSession)
            executeOnce(
                request = request,
                requestAuthVersion = requestAuthVersion,
                requestCookieWriteEpoch = requestCookieWriteEpoch,
                explicitAuthToken = explicitAuthToken,
                expectedUid = expectedUid,
                expectedCookieScope = expectedCookieScope,
                requireConfirmedSession = requireConfirmedSession,
            )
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
            verifyExpectedUid(expectedUid, expectedCookieScope, requireConfirmedSession)
            executeOnce(
                request = request,
                requestAuthVersion = requestAuthVersion,
                requestCookieWriteEpoch = requestCookieWriteEpoch,
                explicitAuthToken = explicitAuthToken,
                expectedUid = expectedUid,
                expectedCookieScope = expectedCookieScope,
                requireConfirmedSession = requireConfirmedSession,
            )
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

    private fun executeOnce(
        request: Request,
        requestAuthVersion: Long,
        requestCookieWriteEpoch: Long,
        explicitAuthToken: Long? = null,
        expectedUid: Int? = null,
        expectedCookieScope: String? = null,
        requireConfirmedSession: Boolean = true,
    ): RawHttpResponse {
        val requestSummary = request.safeLogSummary()
        val startedAtNanos = System.nanoTime()
        AppLogger.debug(TAG) { "$requestSummary started" }
        val previousVersion = requestAuthVersionLocal.get()
        val previousCookieWriteEpoch = requestCookieWriteEpochLocal.get()
        val previousExplicitAuthToken = requestExplicitAuthTokenLocal.get()
        val previousExpectedUid = requestExpectedUidLocal.get()
        val previousExpectedCookieScope = requestExpectedCookieScopeLocal.get()
        val previousRequireConfirmed = requestRequireConfirmedSessionLocal.get()
        requestAuthVersionLocal.set(requestAuthVersion)
        requestCookieWriteEpochLocal.set(requestCookieWriteEpoch)
        requestExplicitAuthTokenLocal.set(explicitAuthToken)
        requestExpectedUidLocal.set(expectedUid)
        requestExpectedCookieScopeLocal.set(expectedCookieScope)
        requestRequireConfirmedSessionLocal.set(requireConfirmedSession)
        try {
            actualCallFactory.newCall(request).execute().use { response ->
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
        } catch (_: AuthChangedIoException) {
            throw YamiboApiException(
                YamiboApiErrorCode.SERVER_ERROR,
                "登录状态已变化，请重新确认后再提交",
                serverCode = "auth_changed",
            )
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
        } finally {
            if (previousVersion == null) {
                requestAuthVersionLocal.remove()
            } else {
                requestAuthVersionLocal.set(previousVersion)
            }
            if (previousCookieWriteEpoch == null) {
                requestCookieWriteEpochLocal.remove()
            } else {
                requestCookieWriteEpochLocal.set(previousCookieWriteEpoch)
            }
            if (previousExplicitAuthToken == null) {
                requestExplicitAuthTokenLocal.remove()
            } else {
                requestExplicitAuthTokenLocal.set(previousExplicitAuthToken)
            }
            if (previousExpectedUid == null) {
                requestExpectedUidLocal.remove()
            } else {
                requestExpectedUidLocal.set(previousExpectedUid)
            }
            if (previousExpectedCookieScope == null) {
                requestExpectedCookieScopeLocal.remove()
            } else {
                requestExpectedCookieScopeLocal.set(previousExpectedCookieScope)
            }
            if (previousRequireConfirmed == null) {
                requestRequireConfirmedSessionLocal.remove()
            } else {
                requestRequireConfirmedSessionLocal.set(previousRequireConfirmed)
            }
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
    private val allowAuthCookieWrites: Boolean = true,
) : CookieJar {
    init {
        synchronized(COOKIE_MANAGER_LOCK) {
            manager.setAcceptCookie(true)
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val toSave = if (allowAuthCookieWrites) {
            cookies
        } else {
            cookies.filterNot { isDiscuzAuthCookieName(it.name) }
        }
        if (toSave.isEmpty()) return
        synchronized(COOKIE_MANAGER_LOCK) {
            toSave.forEach { manager.setCookie(url.toString(), it.toString(), null) }
            manager.flush()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(COOKIE_MANAGER_LOCK) {
        manager.getCookie(url.toString())
            ?.split(';')
            ?.mapNotNull { Cookie.parse(url, it.trim()) }
            .orEmpty()
    }

    private companion object {
        val COOKIE_MANAGER_LOCK = Any()
    }
}

internal fun JSONObject.objectOrNull(key: String): JSONObject? =
    if (!has(key) || isNull(key)) null else opt(key) as? JSONObject

internal fun JSONObject.arrayOrNull(key: String): JSONArray? =
    if (!has(key) || isNull(key)) null else opt(key) as? JSONArray

internal fun JSONObject.stringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else opt(key) as? String

internal fun JSONObject.memberUidOrNull(): Int? = when (val value = opt("member_uid")) {
    is Int -> value.takeIf { it >= 0 }
    is Long -> value.takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt()
    is String -> value.trim().toIntOrNull()?.takeIf { it >= 0 }
    else -> null
}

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
