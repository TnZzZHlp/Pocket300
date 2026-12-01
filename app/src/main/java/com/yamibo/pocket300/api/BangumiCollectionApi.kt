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

internal data class BangumiCollectionItem(
    val subjectId: Int,
    val collectionType: Int?,
    val epStatus: Int?,
    val volStatus: Int?,
    val rate: Int?,
    val subject: BangumiCollectionSubject,
)

internal data class BangumiCollectionSubject(
    val id: Int,
    val type: Int,
    val name: String,
    val nameCn: String,
    val shortSummary: String,
    val coverUrl: String?,
    val score: Double?,
    val rank: Int?,
    val totalEps: Int,
    val totalVolumes: Int,
    val date: String?,
)

internal data class BangumiCollectionPage(
    val total: Int,
    val limit: Int,
    val offset: Int,
    val data: List<BangumiCollectionItem>,
    private val entriesRead: Int = data.size,
) {
    val hasMore: Boolean get() = offset.toLong() + data.size < total

    internal val nextOffset: Int?
        get() = (offset.toLong() + entriesRead)
            .takeIf { hasMore && entriesRead > 0 && it < total }
            ?.toInt()
}

internal class BangumiCollectionApi(private val http: BangumiHttp = BangumiHttp()) {
    suspend fun getCurrentUser(accessToken: String): BangumiUser {
        val url = baseUrl.newBuilder().addPathSegment("me").build()
        return http.execute(authenticatedRequest(accessToken).url(url).build(), parse = ::parseBangumiUser)
    }

    suspend fun listUserCollections(
        username: String,
        subjectType: Int? = 1,
        collectionType: Int? = 3,
        limit: Int = 30,
        offset: Int = 0,
        accessToken: String,
    ): BangumiCollectionPage {
        val url = baseUrl.newBuilder().addPathSegment("users").addPathSegment(username)
            .addPathSegment("collections")
            .apply {
                subjectType?.let { addQueryParameter("subject_type", it.toString()) }
                collectionType?.let { addQueryParameter("type", it.toString()) }
            }
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
            .build()
        return http.execute(
            authenticatedRequest(accessToken).url(url).build(),
            parse = ::parseBangumiCollectionPage,
        )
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
