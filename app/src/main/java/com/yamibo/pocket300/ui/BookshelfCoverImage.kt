package com.yamibo.pocket300.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.imageLoader
import coil.key.Keyer
import coil.request.ImageRequest
import coil.request.Options
import coil.size.Precision
import coil.size.Size
import com.yamibo.pocket300.data.BookshelfCoverCache
import java.io.IOException
import okio.Path.Companion.toOkioPath

internal val BookshelfCoverThumbnailWidth = 104.dp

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
internal fun rememberBookshelfCoverRequest(
    coverUrl: String,
    persist: Boolean = true,
    thumbnailWidth: Dp? = null,
): Any {
    if (!persist) return coverUrl
    val context = LocalContext.current
    val url = coverUrl.trim()
    val size = thumbnailWidth?.let { width ->
        with(LocalDensity.current) { Size(width.roundToPx(), (width * 1.5f).roundToPx()) }
    }
    return remember(context, url, size) {
        val key = bookshelfCoverKey(url)
        ImageRequest.Builder(context)
            .data(BookshelfCoverModel(url))
            .memoryCacheKey(key)
            .placeholderMemoryCacheKey(key)
            .precision(Precision.INEXACT)
            .apply { if (size != null) size(size) }
            .crossfade(false)
            .build()
    }
}

internal fun evictBookshelfCoverMemory(context: Context, coverUrl: String) {
    val memoryCache = context.imageLoader.memoryCache ?: return
    val key = bookshelfCoverKey(coverUrl)
    memoryCache.keys.filter { it.key == key }.forEach { memoryCache.remove(it) }
}

internal fun evictAllBookshelfCoverMemory(context: Context) {
    val memoryCache = context.imageLoader.memoryCache ?: return
    memoryCache.keys
        .filter { it.key.startsWith(BOOKSHELF_COVER_KEY_PREFIX) }
        .forEach { memoryCache.remove(it) }
}

private const val BOOKSHELF_COVER_KEY_PREFIX = "bookshelf_cover:"

internal fun bookshelfCoverKey(url: String): String = "$BOOKSHELF_COVER_KEY_PREFIX${url.trim()}"
