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
        rate = body.collectionRate(),
        epStatus = body.nonNegativeInt("ep_status"),
        volStatus = body.nonNegativeInt("vol_status"),
        comment = body.opt("comment") as? String,
    )
}

internal fun parseBangumiCollectionPage(json: String): BangumiCollectionPage {
    val body = JSONObject(json)
    val entries = body.optJSONArray("data")
    val entriesRead = entries?.length() ?: 0
    val offset = body.nonNegativeInt("offset") ?: 0
    val data = entries.objects().mapNotNull { entry ->
        val nestedSubject = entry.optJSONObject("subject")
        val nestedId = nestedSubject?.positiveInt("id")
        val id = entry.positiveInt("subject_id") ?: nestedId ?: return@mapNotNull null
        val subject = nestedSubject?.takeIf { nestedId == null || nestedId == id } ?: JSONObject()
        BangumiCollectionItem(
            subjectId = id,
            collectionType = entry.optInt("type").takeIf { it in 1..5 },
            epStatus = entry.nonNegativeInt("ep_status"),
            volStatus = entry.nonNegativeInt("vol_status"),
            rate = entry.collectionRate(),
            subject = BangumiCollectionSubject(
                id = id,
                type = subject.positiveInt("type") ?: entry.positiveInt("subject_type") ?: 0,
                name = subject.text("name").orEmpty(),
                nameCn = subject.text("name_cn").orEmpty(),
                shortSummary = subject.text("short_summary").orEmpty(),
                coverUrl = subject.coverUrl(),
                score = subject.score(),
                rank = subject.rank(),
                totalEps = subject.totalEps(),
                totalVolumes = subject.totalVolumes(),
                date = subject.text("date"),
            ),
        )
    }.toList()
    val endOffset = (offset.toLong() + entriesRead).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return BangumiCollectionPage(
        total = body.nonNegativeInt("total") ?: endOffset,
        limit = body.positiveInt("limit") ?: entriesRead,
        offset = offset,
        data = data,
        entriesRead = entriesRead,
    )
}

private fun JSONObject.collectionRate(): Int? = nonNegativeInt("rate")?.takeIf { it <= 10 }

internal class BangumiOAuthCallback(val state: String?, val code: String?, val error: String?) {
    fun matchesState(pendingState: String?): Boolean {
        if (pendingState.isNullOrBlank()) return false
        val callbackState = state ?: return true
        return MessageDigest.isEqual(callbackState.toByteArray(), pendingState.toByteArray())
    }
}

internal fun parseBangumiOAuthCallback(value: String): BangumiOAuthCallback? = runCatching {
    val uri = URI(value)
    val path = uri.rawPath.orEmpty()
    val fragment = uri.rawFragment
    if ("${uri.scheme}://${uri.rawAuthority}" != BangumiOAuthCredentials.REDIRECT_URI ||
        (path.isNotEmpty() && path != "/") ||
        !fragment.isNullOrEmpty()
    ) return null

    val params = mutableMapOf<String, String>()
    for (part in uri.rawQuery.orEmpty().split('&')) {
        if (part.isEmpty()) continue
        val name = URLDecoder.decode(part.substringBefore('='), "UTF-8")
        if (name !in setOf("code", "state", "error")) continue
        val paramValue = URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
        if (params.put(name, paramValue) != null) return null
    }
    val state = params["state"]?.takeIf(String::isNotBlank)
    val code = params["code"]?.takeIf(String::isNotBlank)
    val error = params["error"]?.takeIf(String::isNotBlank)
    if ((code == null) == (error == null)) return null
    BangumiOAuthCallback(state, code, error)
}.getOrNull()

internal fun summarizeBangumiOAuthCallbackForLog(value: String): String = runCatching {
    val uri = URI(value)
    val paramNames = uri.rawQuery.orEmpty()
        .split('&')
        .filter(String::isNotEmpty)
        .map { URLDecoder.decode(it.substringBefore('='), "UTF-8") }
        .distinct()
        .sorted()
    "scheme=${uri.scheme}, authority=${uri.rawAuthority}, path='${uri.rawPath.orEmpty()}', " +
        "hasFragment=${uri.rawFragment != null}, queryKeys=$paramNames"
}.getOrElse { "unparseable_uri" }

private fun JSONObject.nonBlankString(key: String): String? =
    (opt(key) as? String)?.takeIf(String::isNotBlank)
