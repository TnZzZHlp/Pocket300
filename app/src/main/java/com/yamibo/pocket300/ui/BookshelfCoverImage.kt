package com.yamibo.pocket300.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.imageLoader
import coil.key.Keyer
import coil.request.ImageRequest
import coil.request.Options
import com.yamibo.pocket300.data.BookshelfCoverCache
import java.io.IOException
import okio.Path.Companion.toOkioPath

internal data class BookshelfCoverModel(val url: String)

internal class BookshelfCoverKeyer : Keyer<BookshelfCoverModel> {
    override fun key(data: BookshelfCoverModel, options: Options): String = bookshelfCoverKey(data.url)
}

internal class BookshelfCoverFetcher(
    private val url: String,
    private val cache: BookshelfCoverCache,
) : Fetcher {
    override suspend fun fetch(): SourceResult {
        val result = cache.ensureCached(url) ?: throw IOException("Failed to load bookshelf cover")
        return SourceResult(
            source = ImageSource(file = result.file.toOkioPath(), diskCacheKey = null),
            mimeType = null,
            dataSource = if (result.fromDiskCache) DataSource.DISK else DataSource.NETWORK,
        )
    }

    class Factory(private val cache: BookshelfCoverCache) : Fetcher.Factory<BookshelfCoverModel> {
        override fun create(data: BookshelfCoverModel, options: Options, imageLoader: ImageLoader): Fetcher =
            BookshelfCoverFetcher(data.url, cache)
    }
}

@Composable
internal fun rememberBookshelfCoverRequest(coverUrl: String, persist: Boolean = true): Any {
    if (!persist) return coverUrl
    val context = LocalContext.current
    val url = coverUrl.trim()
    return remember(context, url) {
        ImageRequest.Builder(context)
            .data(BookshelfCoverModel(url))
            .crossfade(false)
            .build()
    }
}

internal fun evictBookshelfCoverMemory(context: Context, coverUrl: String) {
    val memoryCache = context.imageLoader.memoryCache ?: return
    val key = bookshelfCoverKey(coverUrl)
    memoryCache.keys.filter { it.key == key }.forEach { memoryCache.remove(it) }
}

internal fun bookshelfCoverKey(url: String): String = "bookshelf_cover:${url.trim()}"
