package com.yamibo.pocket300.api

import com.yamibo.pocket300.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class BangumiHttp(private val client: OkHttpClient = authenticatedClient) {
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
                            else -> throw BangumiHttpException(it.code)
                        }
                    }
                })
            }
        })
    }

    private companion object {
        val authenticatedClient = OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

internal class BangumiHttpException(val status: Int) :
    IOException("Bangumi request failed with HTTP $status")
