package com.yamibo.pocket300.api

import org.json.JSONException
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest

internal fun parseBangumiOAuthToken(json: String, nowMillis: Long): BangumiOAuthToken {
    val body = JSONObject(json)
    val accessToken = body.nonBlankString("access_token")
        ?: throw JSONException("Missing Bangumi access token")
    val expiresIn = body.optLong("expires_in").takeIf { it > 0 }
        ?: throw JSONException("Missing or invalid Bangumi token lifetime")
    val expiresAt = Math.addExact(nowMillis, Math.multiplyExact(expiresIn, 1000L))
    return BangumiOAuthToken(accessToken, body.nonBlankString("refresh_token"), expiresAt)
}

internal fun parseBangumiUser(json: String): BangumiUser {
    val body = JSONObject(json)
    val id = body.optInt("id").takeIf { it > 0 } ?: throw JSONException("Missing Bangumi user ID")
    val username = body.nonBlankString("username") ?: throw JSONException("Missing Bangumi username")
    val avatars = body.optJSONObject("avatar")
    return BangumiUser(
        userId = id,
        username = username,
        nickname = body.nonBlankString("nickname") ?: username,
        avatarUrl = listOf("large", "medium", "small").firstNotNullOfOrNull {
            avatars?.nonBlankString(it)
        },
    )
}

internal fun parseBangumiUserCollection(json: String): BangumiUserCollection {
    val body = JSONObject(json)
    val type = body.optInt("type").takeIf { it in 1..5 }
        ?: throw JSONException("Missing or invalid Bangumi collection type")
    return BangumiUserCollection(
        type = type,
        rate = body.optInt("rate", -1).takeIf { it in 0..10 },
        epStatus = body.optInt("ep_status", -1).takeIf { it >= 0 },
        volStatus = body.optInt("vol_status", -1).takeIf { it >= 0 },
        comment = body.opt("comment") as? String,
    )
}

internal class BangumiOAuthCallback(val state: String, val code: String?, val error: String?) {
    fun matchesState(pendingState: String?): Boolean =
        !pendingState.isNullOrBlank() &&
            MessageDigest.isEqual(state.toByteArray(), pendingState.toByteArray())
}

internal fun parseBangumiOAuthCallback(value: String): BangumiOAuthCallback? = runCatching {
    val uri = URI(value)
    if ("${uri.scheme}://${uri.rawAuthority}" != BangumiOAuthCredentials.REDIRECT_URI ||
        !uri.rawPath.isNullOrEmpty() || uri.rawFragment != null
    ) return null

    val params = mutableMapOf<String, String>()
    for (part in uri.rawQuery.orEmpty().split('&')) {
        val name = URLDecoder.decode(part.substringBefore('='), "UTF-8")
        if (name !in setOf("code", "state", "error")) continue
        val value = URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
        if (params.put(name, value) != null) return null
    }
    val state = params["state"]?.takeIf(String::isNotBlank) ?: return null
    val code = params["code"]?.takeIf(String::isNotBlank)
    val error = params["error"]?.takeIf(String::isNotBlank)
    if ((code == null) == (error == null)) return null
    BangumiOAuthCallback(state, code, error)
}.getOrNull()

private fun JSONObject.nonBlankString(key: String): String? =
    (opt(key) as? String)?.takeIf(String::isNotBlank)
