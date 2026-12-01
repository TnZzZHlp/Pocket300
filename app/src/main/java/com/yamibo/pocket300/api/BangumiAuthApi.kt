package com.yamibo.pocket300.api

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class BangumiOAuthToken(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long,
)

internal data class BangumiUser(
    val userId: Int,
    val username: String,
    val nickname: String,
    val avatarUrl: String?,
)

internal interface BangumiTokenExchanger {
    suspend fun exchangeCode(code: String): BangumiOAuthToken
    suspend fun refreshToken(refreshToken: String): BangumiOAuthToken
}

internal class BangumiDirectTokenExchanger(
    private val http: BangumiHttp = BangumiHttp(),
) : BangumiTokenExchanger {
    override suspend fun exchangeCode(code: String) =
        requestToken("authorization_code", "code", code)

    override suspend fun refreshToken(refreshToken: String) =
        requestToken("refresh_token", "refresh_token", refreshToken)

    private suspend fun requestToken(grant: String, key: String, value: String): BangumiOAuthToken {
        check(BangumiOAuthCredentials.isConfigured)
        val body = FormBody.Builder()
            .add("grant_type", grant)
            .add("client_id", BangumiOAuthCredentials.clientId())
            .add("client_secret", BangumiOAuthCredentials.clientSecret())
            .add("redirect_uri", BangumiOAuthCredentials.REDIRECT_URI)
            .add(key, value)
            .build()
        val request = http.requestBuilder().url("https://bgm.tv/oauth/access_token").post(body).build()
        return http.execute(request) { parseBangumiOAuthToken(it, System.currentTimeMillis()) }
    }
}

internal fun buildAuthorizeUrl(clientId: String, state: String): String =
    "https://bgm.tv/oauth/authorize".toHttpUrl().newBuilder()
        .addQueryParameter("client_id", clientId)
        .addQueryParameter("response_type", "code")
        .addQueryParameter("redirect_uri", BangumiOAuthCredentials.REDIRECT_URI)
        .addQueryParameter("state", state)
        .build()
        .toString()

internal fun decodeBangumiOAuthCredential(encoded: ByteArray, mask: ByteArray): String =
    ByteArray(encoded.size) { index ->
        (encoded[index].toInt() xor mask[index % mask.size].toInt()).toByte()
    }.decodeToString()
