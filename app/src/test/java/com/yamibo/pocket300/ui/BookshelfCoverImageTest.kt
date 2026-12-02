package com.yamibo.pocket300.ui

import coil.decode.DataSource
import com.yamibo.pocket300.data.BookshelfCoverCache
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.decodeHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookshelfCoverImageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun coverKeyTrimsWhitespaceForConsistentMemoryCaching() {
        assertEquals(
            "bookshelf_cover:$COVER_URL",
            bookshelfCoverKey("  $COVER_URL \n"),
        )
    }

    @Test
    fun fetcherReportsNetworkOnDownloadAndDiskOnCacheHit() = runBlocking {
        val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, destination ->
            destination.writeBytes("ffd8ff".decodeHex().toByteArray())
        })
        val fetcher = BookshelfCoverFetcher(COVER_URL, cache)

        val downloaded = fetcher.fetch()
        downloaded.source.use { assertEquals(DataSource.NETWORK, downloaded.dataSource) }

        val cached = fetcher.fetch()
        cached.source.use { assertEquals(DataSource.DISK, cached.dataSource) }
    }

    @Test
    fun fetcherThrowsIOExceptionWhenCoverCannotBeDownloaded() {
        assertThrows(IOException::class.java) {
            runBlocking {
                val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, _ ->
                    throw IOException("Download failed")
                })
                BookshelfCoverFetcher(COVER_URL, cache).fetch()
            }
        }
    }

    private companion object {
        const val COVER_URL = "https://example.com/cover.jpg"
    }
}
