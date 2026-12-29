package com.yamibo.pocket300.api

import com.yamibo.pocket300.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class BangumiHttp(private val clientProvider: () -> OkHttpClient = { authenticatedClient }) {
    constructor(client: OkHttpClient) : this({ client })

    private val client: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { clientProvider() }
    fun requestBuilder() = Request.Builder()
        .header("User-Agent", "Pocket300/${BuildConfig.VERSION_NAME} (Android)")
        .header("Accept", "application/json")

    suspend fun <T> execute(
        request: Request,
        onNotFound: (() -> T)? = null,
        parse: (String) -> T,
    ): T = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resumeWith(runCatching {
                    response.use {
                        when {
                            it.isSuccessful -> parse(it.body.string())
                            it.code == 404 && onNotFound != null -> onNotFound()
                            else -> {
                                val detail = extractSafeBangumiErrorDetail(runCatching { it.body.string() }.getOrNull())
                                throw BangumiHttpException(it.code, detail)
                            }
                        }
                    }
                })
            }
        })
    }

    private companion object {
        val authenticatedClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            SharedHttpClients.base.newBuilder()
                .callTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}

internal class BangumiHttpException(
    val status: Int,
    val errorDetail: String? = null,
) : IOException(
    if (errorDetail.isNullOrBlank()) {
        "Bangumi request failed with HTTP $status"
    } else {
        "Bangumi request failed with HTTP $status ($errorDetail)"
    },
)

private fun extractSafeBangumiErrorDetail(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return runCatching {
        val json = JSONObject(body)
        val error = json.optString("error").takeIf(String::isNotBlank)
            ?: json.optString("title").takeIf(String::isNotBlank)
        val description = json.optString("error_description").takeIf(String::isNotBlank)
            ?: json.optString("description").takeIf(String::isNotBlank)
        listOfNotNull(error, description).joinToString(": ").take(160).ifBlank { null }
    }.getOrNull()
}
