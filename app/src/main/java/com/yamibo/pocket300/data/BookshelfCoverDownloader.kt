package com.yamibo.pocket300.data

import com.yamibo.pocket300.BuildConfig
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.buffer
import okio.sink

internal const val MAX_COVER_BYTES = 20 * 1024 * 1024L

private val bookshelfCoverClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}

internal fun downloadBookshelfCover(url: String, destination: File) {
    val httpUrl = url.toHttpUrlOrNull() ?: throw IOException("Invalid bookshelf cover URL")
    val request = Request.Builder()
        .url(httpUrl)
        .header("User-Agent", "Pocket300/${BuildConfig.VERSION_NAME} (Android)")
        .build()
    bookshelfCoverClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IOException("Bookshelf cover request failed with HTTP ${response.code}")
        val body = response.body
        if (body.contentLength() > MAX_COVER_BYTES) throw IOException("Bookshelf cover exceeds size limit")
        val source = body.source()
        val buffer = Buffer()
        destination.sink().buffer().use { sink ->
            var total = 0L
            while (true) {
                val count = source.read(buffer, 8192)
                if (count == -1L) break
                total += count
                if (total > MAX_COVER_BYTES) throw IOException("Bookshelf cover exceeds size limit")
                sink.write(buffer, count)
            }
        }
    }
}
