package com.yamibo.pocket300.api

import com.yamibo.pocket300.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class BangumiApi(private val client: OkHttpClient = defaultClient) {
    suspend fun searchSubjects(
        keyword: String,
        types: List<Int> = listOf(1),
        limit: Int = 20,
        offset: Int = 0,
    ): List<BangumiSubjectSearchItem> {
        val url = baseUrl.newBuilder()
            .addPathSegments("search/subjects")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
            .build()
        val body = JSONObject().apply {
            put("keyword", keyword.trim())
            if (types.isNotEmpty()) put("filter", JSONObject().put("type", JSONArray(types)))
        }
        val request = requestBuilder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        return execute(request, ::parseBangumiSubjectSearch)
    }

    suspend fun getSubjectDetail(subjectId: Int): BangumiSubjectDetail {
        require(subjectId > 0)
        val url = baseUrl.newBuilder().addPathSegments("subjects/$subjectId").build()
        return execute(requestBuilder().url(url).build(), ::parseBangumiSubjectDetail).also {
            if (it.id != subjectId) throw IOException("Bangumi returned a different subject")
        }
    }

    private fun requestBuilder() = Request.Builder()
        .header("User-Agent", "Pocket300/${BuildConfig.VERSION_NAME} (Android)")
        .header("Accept", "application/json")

    private suspend fun <T> execute(request: Request, parse: (String) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            if (!it.isSuccessful) {
                                throw IOException("Bangumi request failed with HTTP ${it.code}")
                            }
                            parse(it.body.string())
                        }
                    })
                }
            })
        }

    private companion object {
        val baseUrl = "https://api.bgm.tv/v0/".toHttpUrl()
        val defaultClient = OkHttpClient()
        val jsonMediaType = "application/json".toMediaType()
    }
}
