package com.yamibo.pocket300.api

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class BangumiApi(client: OkHttpClient? = null) {
    private val http: BangumiHttp by lazy(LazyThreadSafetyMode.NONE) {
        if (client != null) BangumiHttp(client) else BangumiHttp(defaultClient)
    }

    suspend fun searchSubjects(
        keyword: String,
        types: List<Int> = listOf(1),
        limit: Int = 20,
        offset: Int = 0,
    ): List<BangumiSubjectSearchItem> = browseSubjects(keyword, types, limit = limit, offset = offset).data

    suspend fun browseSubjects(
        keyword: String,
        types: List<Int> = listOf(1),
        sort: String = if (keyword.isBlank()) "heat" else "match",
        limit: Int = 24,
        offset: Int = 0,
    ): BangumiSubjectSearchPage {
        val url = baseUrl.newBuilder()
            .addPathSegments("search/subjects")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
            .build()
        val body = JSONObject().apply {
            put("keyword", keyword.trim())
            put("sort", sort)
            if (types.isNotEmpty()) put("filter", JSONObject().put("type", JSONArray(types)))
        }
        val request = http.requestBuilder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        return http.execute(request, parse = ::parseBangumiSubjectSearchPage)
    }

    suspend fun getSubjectDetail(subjectId: Int): BangumiSubjectDetail {
        require(subjectId > 0)
        val url = baseUrl.newBuilder().addPathSegments("subjects/$subjectId").build()
        return http.execute(http.requestBuilder().url(url).build(), parse = ::parseBangumiSubjectDetail).also {
            if (it.id != subjectId) throw IOException("Bangumi returned a different subject")
        }
    }

    private companion object {
        val baseUrl = "https://api.bgm.tv/v0/".toHttpUrl()
        val defaultClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            SharedHttpClients.base
        }
        val jsonMediaType = "application/json".toMediaType()
    }
}
