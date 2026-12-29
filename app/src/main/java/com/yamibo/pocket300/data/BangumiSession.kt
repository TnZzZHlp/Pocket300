package com.yamibo.pocket300.data

import android.util.Base64
import com.yamibo.pocket300.api.BangumiCollectionApi
import com.yamibo.pocket300.api.BangumiDirectTokenExchanger
import com.yamibo.pocket300.api.BangumiHttpException
import com.yamibo.pocket300.api.BangumiOAuthCredentials
import com.yamibo.pocket300.api.BangumiTokenExchanger
import com.yamibo.pocket300.api.buildAuthorizeUrl
import com.yamibo.pocket300.api.parseBangumiOAuthCallback
import com.yamibo.pocket300.api.summarizeBangumiOAuthCallbackForLog
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.SecureRandom

internal class BangumiSession(
    private val store: BangumiAuthStore,
    private val api: BangumiCollectionApi = BangumiCollectionApi(),
    private val exchanger: BangumiTokenExchanger = BangumiDirectTokenExchanger(),
) {
    private val mutex = Mutex()
    private val random by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { SecureRandom() }
    val account = store.account

    suspend fun beginOAuth(): String = mutex.withLock {
        check(BangumiOAuthCredentials.isConfigured && account.value == null)
        val bytes = ByteArray(32).also(random::nextBytes)
        val state = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        store.setPendingState(state, System.currentTimeMillis() + STATE_LIFETIME_MILLIS)
        AppLogger.info(TAG) { "Starting Bangumi OAuth flow" }
        buildAuthorizeUrl(BangumiOAuthCredentials.clientId(), state)
    }

    suspend fun finishOAuth(callbackUri: String): Boolean = mutex.withLock {
        val summary = summarizeBangumiOAuthCallbackForLog(callbackUri)
        AppLogger.info(TAG) { "Received Bangumi OAuth callback ($summary)" }
        val callback = parseBangumiOAuthCallback(callbackUri)
        if (callback == null) {
            AppLogger.warn(TAG) { "Rejected malformed Bangumi OAuth callback ($summary)" }
            return@withLock false
        }
        if (account.value != null) {
            AppLogger.warn(TAG) { "Ignoring Bangumi OAuth callback because an account is already signed in" }
            return@withLock false
        }
        val pendingState = store.pendingState(System.currentTimeMillis())
        if (!callback.matchesState(pendingState)) {
            AppLogger.warn(TAG) {
                "Rejected Bangumi OAuth callback due to state mismatch " +
                    "(hasCallbackState=${callback.state != null}, hasPendingState=${!pendingState.isNullOrBlank()})"
            }
            return@withLock false
        }
        if (callback.state == null) {
            AppLogger.info(TAG) { "Bangumi OAuth callback omitted state; accepted using active pending session" }
        }
        store.setPendingState(null)
        val code = callback.code
        if (code == null) {
            AppLogger.warn(TAG) { "Bangumi OAuth callback returned error=${callback.error}" }
            return@withLock false
        }
        AppLogger.info(TAG) { "Exchanging Bangumi OAuth authorization code for token" }
        val token = exchanger.exchangeCode(code)
        AppLogger.info(TAG) { "Fetching Bangumi user profile after token exchange" }
        val user = api.getCurrentUser(token.accessToken)
        store.saveAccount(
            BangumiAccount(BangumiAuthMode.OAUTH, token.accessToken, token.refreshToken, token.expiresAtMillis, user),
        )
        AppLogger.info(TAG) { "Bangumi OAuth sign-in succeeded (userId=${user.userId})" }
        true
    }

    suspend fun signInWithPersonalToken(accessToken: String) = mutex.withLock {
        check(account.value == null)
        val token = accessToken.trim()
        require(token.isNotEmpty())
        val user = api.getCurrentUser(token)
        store.saveAccount(BangumiAccount(BangumiAuthMode.PERSONAL_TOKEN, token, null, null, user))
    }

    suspend fun signOut() = mutex.withLock {
        store.saveAccount(null)
    }

    suspend fun <T> withAccount(
        userId: Int,
        action: suspend BangumiCollectionApi.(BangumiAccount) -> T,
    ): T = mutex.withLock {
        var active = account.value?.takeIf { it.user.userId == userId }
            ?: throw IOException("Bangumi account is no longer active")
        if (active.canRefresh() &&
            active.expiresAtMillis?.let { it <= System.currentTimeMillis() + REFRESH_WINDOW_MILLIS } == true
        ) {
            active = refresh(active)
        }
        currentCoroutineContext().ensureActive()
        try {
            api.action(active)
        } catch (failure: BangumiHttpException) {
            if (failure.status != 401 || !active.canRefresh()) throw failure
            currentCoroutineContext().ensureActive()
            val refreshed = refresh(active)
            currentCoroutineContext().ensureActive()
            api.action(refreshed)
        }
    }

    private fun BangumiAccount.canRefresh(): Boolean =
        authMode == BangumiAuthMode.OAUTH && refreshToken != null

    private suspend fun refresh(account: BangumiAccount): BangumiAccount = withContext(NonCancellable) {
        val previousRefreshToken = checkNotNull(account.refreshToken)
        val token = exchanger.refreshToken(previousRefreshToken)
        BangumiAccount(
            authMode = BangumiAuthMode.OAUTH,
            accessToken = token.accessToken,
            refreshToken = token.refreshToken ?: previousRefreshToken,
            expiresAtMillis = token.expiresAtMillis,
            user = account.user,
        ).also { store.saveAccount(it) }
    }

    private companion object {
        const val TAG = "BangumiOAuth"
        const val STATE_LIFETIME_MILLIS = 10 * 60 * 1000L
        const val REFRESH_WINDOW_MILLIS = 5 * 60 * 1000L
    }
}
