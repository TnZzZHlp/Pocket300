package com.yamibo.pocket300.api

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal data class BangumiUserCollection(
    val type: Int,
    val rate: Int?,
    val epStatus: Int?,
    val volStatus: Int?,
    val comment: String?,
)

internal data class BangumiCollectionUpdate(
    val type: Int? = null,
    val rate: Int? = null,
    val epStatus: Int? = null,
    val volStatus: Int? = null,
    val comment: String? = null,
)

internal class BangumiCollectionApi(private val http: BangumiHttp = BangumiHttp()) {
    suspend fun getCurrentUser(accessToken: String): BangumiUser {
        val url = baseUrl.newBuilder().addPathSegment("me").build()
        return http.execute(authenticatedRequest(accessToken).url(url).build(), parse = ::parseBangumiUser)
    }

    suspend fun getUserCollection(
        username: String,
        subjectId: Int,
        accessToken: String,
    ): BangumiUserCollection? {
        require(subjectId > 0)
        val url = baseUrl.newBuilder().addPathSegment("users").addPathSegment(username)
            .addPathSegment("collections").addPathSegment(subjectId.toString()).build()
        return http.execute(
            authenticatedRequest(accessToken).url(url).build(),
            onNotFound = { null },
            parse = ::parseBangumiUserCollection,
        )
    }

    suspend fun updateUserCollection(
        subjectId: Int,
        input: BangumiCollectionUpdate,
        accessToken: String,
    ) {
        require(subjectId > 0)
        val body = JSONObject().apply {
            input.type?.let { put("type", it) }
            input.rate?.let { put("rate", it) }
            input.epStatus?.let { put("ep_status", it) }
            input.volStatus?.let { put("vol_status", it) }
            input.comment?.let { put("comment", it) }
        }
        val url = baseUrl.newBuilder().addPathSegments("users/-/collections/$subjectId").build()
        val request = authenticatedRequest(accessToken)
            .url(url)
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        http.execute(request) { Unit }
    }

    private fun authenticatedRequest(accessToken: String) =
        http.requestBuilder().header("Authorization", "Bearer $accessToken")

    private companion object {
        val baseUrl = "https://api.bgm.tv/v0/".toHttpUrl()
        val jsonMediaType = "application/json".toMediaType()
    }
}
