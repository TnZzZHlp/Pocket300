package com.yamibo.pocket300.data

import android.content.Context
import com.yamibo.pocket300.api.BangumiUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

internal enum class BangumiAuthMode { OAUTH, PERSONAL_TOKEN }

internal class BangumiAccount(
    val authMode: BangumiAuthMode,
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long?,
    val user: BangumiUser,
)

internal class BangumiAuthStore(context: Context) {
    private val preferences = context.getSharedPreferences("bangumi_auth", Context.MODE_PRIVATE)
    private val currentAccount = MutableStateFlow(loadAccount())
    val account: StateFlow<BangumiAccount?> = currentAccount.asStateFlow()

    suspend fun saveAccount(account: BangumiAccount?) = withContext(Dispatchers.IO) {
        val editor = preferences.edit().clear()
        if (account != null) {
            editor.putString("authMode", account.authMode.name)
                .putString("accessToken", account.accessToken)
                .putString("refreshToken", account.refreshToken)
                .putInt("userId", account.user.userId)
                .putString("username", account.user.username)
                .putString("nickname", account.user.nickname)
                .putString("avatarUrl", account.user.avatarUrl)
            account.expiresAtMillis?.let { editor.putLong("expiresAtMillis", it) }
        }
        if (!editor.commit()) throw IOException("Could not save Bangumi account")
        currentAccount.value = account
    }

    suspend fun setPendingState(state: String?, expiresAtMillis: Long = 0L): Unit = withContext(Dispatchers.IO) {
        val editor = preferences.edit()
        if (state == null) {
            editor.remove("pendingState").remove("pendingStateExpiresAt")
        } else {
            editor.putString("pendingState", state).putLong("pendingStateExpiresAt", expiresAtMillis)
        }
        if (!editor.commit()) throw IOException("Could not save Bangumi OAuth state")
    }

    fun pendingState(nowMillis: Long): String? =
        preferences.getString("pendingState", null)
            ?.takeIf { preferences.getLong("pendingStateExpiresAt", 0L) > nowMillis }

    private fun loadAccount(): BangumiAccount? {
        val modeName = preferences.getString("authMode", null)
        val mode = BangumiAuthMode.entries.firstOrNull { it.name == modeName } ?: return null
        val accessToken = preferences.getString("accessToken", null)?.takeIf(String::isNotBlank) ?: return null
        val username = preferences.getString("username", null) ?: return null
        val userId = preferences.getInt("userId", 0).takeIf { it > 0 } ?: return null
        return BangumiAccount(
            authMode = mode,
            accessToken = accessToken,
            refreshToken = preferences.getString("refreshToken", null),
            expiresAtMillis = preferences.getLong("expiresAtMillis", 0L).takeIf { it > 0 },
            user = BangumiUser(
                userId = userId,
                username = username,
                nickname = preferences.getString("nickname", null) ?: username,
                avatarUrl = preferences.getString("avatarUrl", null),
            ),
        )
    }
}
