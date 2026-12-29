package com.yamibo.pocket300.data

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.decodeHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookshelfCoverCacheTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun cachesValidImagesAndServesThemFromDiskWithoutRedownloading() = runBlocking {
        val directory = temporaryFolder.root.resolve(BookshelfCoverCache.DIRECTORY_NAME)
        val imageHeaders = mapOf(
            "$COVER_URL.jpg" to "ffd8ff",
            "$COVER_URL.png" to "89504e470d0a1a0a",
            "$COVER_URL.webp" to "524946460000000057454250",
        )
        val downloadedUrls = mutableListOf<String>()
        val cache = BookshelfCoverCache(directory, scope = this, downloadToFile = { url, destination ->
            downloadedUrls.add(url)
            destination.writeBytes(imageHeaders.getValue(url).decodeHex().toByteArray())
        })
        val reopenedCache = BookshelfCoverCache(directory, scope = this, downloadToFile = { _, _ ->
            error("Cached covers must not be downloaded again")
        })

        imageHeaders.keys.forEach { url ->
            val initial = requireNotNull(cache.ensureCached("  $url "))
            val reopened = requireNotNull(reopenedCache.ensureCached(url))

            assertFalse(initial.fromDiskCache)
            assertTrue(reopened.fromDiskCache)
            assertEquals(initial.file, reopened.file)
        }
        assertEquals(imageHeaders.keys.toList(), downloadedUrls)
    }

    @Test
    fun deduplicatesConcurrentDownloadsForSameUrl() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            var downloadCount = 0
            val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, destination ->
                downloadCount++
                started.complete(Unit)
                finish.await()
                destination.writeBytes(JPEG_HEADER)
            })

            val first = async { cache.ensureCached(COVER_URL) }
            started.await()
            val others = List(3) {
                async(start = CoroutineStart.UNDISPATCHED) { cache.ensureCached(" $COVER_URL ") }
            }
            finish.complete(Unit)

            val files = (others + first).awaitAll().map { requireNotNull(it).file }
            assertEquals(1, downloadCount)
            assertEquals(1, files.toSet().size)
        }
    }

    @Test
    fun cancellingOneCallerDoesNotCancelSharedDownload() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, destination ->
                started.complete(Unit)
                finish.await()
                destination.writeBytes(JPEG_HEADER)
            })

            val first = async { cache.ensureCached(COVER_URL) }
            started.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) { cache.ensureCached(COVER_URL) }
            first.cancelAndJoin()
            finish.complete(Unit)

            assertTrue(requireNotNull(second.await()).file.isFile)
        }
    }

    @Test
    fun rejectsNonImageResponseWithoutLeavingCacheFiles() = runBlocking {
        val directory = temporaryFolder.root
        val cache = BookshelfCoverCache(directory, scope = this, downloadToFile = { _, destination ->
            destination.writeText("<html>Not an image</html>")
        })

        assertNull(cache.ensureCached(COVER_URL))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun rejectsInvalidOrNonHttpUrlsWithoutDownloading() = runBlocking {
        var downloadCount = 0
        val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, _ ->
            downloadCount++
        })

        listOf(null, " ", "file:///cover.jpg", "javascript:void(0)").forEach { url ->
            assertNull(cache.ensureCached(url))
        }
        assertEquals(0, downloadCount)
    }

    @Test
    fun pruneUnusedKeepsActiveCoversAndFreshTemporaryFiles() = runBlocking {
        val directory = temporaryFolder.root
        val now = System.currentTimeMillis()
        val orphanUrl = "$COVER_URL/orphan"
        val cache = BookshelfCoverCache(directory, nowMillis = { now }, scope = this, downloadToFile = { _, destination ->
            destination.writeBytes(JPEG_HEADER)
        })
        val active = requireNotNull(cache.ensureCached(COVER_URL)).file
        val orphan = requireNotNull(cache.ensureCached(orphanUrl)).file
        val stale = directory.resolve("${active.name}.tmp.stale").apply {
            writeText("stale")
            assertTrue(setLastModified(now - 11 * 60 * 1000))
        }
        val fresh = directory.resolve("${active.name}.tmp.fresh").apply { writeText("fresh") }

        assertEquals(2, cache.pruneUnused(listOf(" $COVER_URL ")))

        assertTrue(active.isFile)
        assertTrue(fresh.isFile)
        assertFalse(orphan.exists())
        assertFalse(stale.exists())
    }

    @Test
    fun pruneUnusedKeepsAReplacementPublishedDuringTheDirectoryScan() = runBlocking {
        val scanned = CompletableDeferred<Unit>()
        val resumeScan = CountDownLatch(1)
        val directory = object : File(temporaryFolder.root.path) {
            override fun listFiles(): Array<File>? {
                val files = super.listFiles()
                scanned.complete(Unit)
                check(resumeScan.await(5, TimeUnit.SECONDS))
                return files
            }
        }
        val cache = BookshelfCoverCache(directory, scope = this, downloadToFile = { _, destination ->
            destination.writeBytes(JPEG_HEADER)
        })
        val cover = requireNotNull(cache.ensureCached(COVER_URL)).file
        val prune = async(Dispatchers.IO) { cache.pruneUnused(emptyList()) }
        try {
            withTimeout(5_000) { scanned.await() }
            assertTrue(cache.invalidate(COVER_URL))
            assertFalse(requireNotNull(cache.ensureCached(COVER_URL)).fromDiskCache)
        } finally {
            resumeScan.countDown()
        }
        assertEquals(0, prune.await())
        assertTrue(cover.isFile)
    }

    @Test
    fun pruneUnusedKeepsAnActiveTemporaryFileEvenWhenItLooksStale() = runBlocking {
        val now = System.currentTimeMillis()
        lateinit var cache: BookshelfCoverCache
        cache = BookshelfCoverCache(temporaryFolder.root, nowMillis = { now }, scope = this, downloadToFile = { _, temp ->
            temp.writeBytes(JPEG_HEADER)
            assertTrue(temp.setLastModified(now - 11 * 60 * 1000))
            assertEquals(0, cache.pruneUnused(emptyList()))
        })
        assertTrue(requireNotNull(cache.ensureCached(COVER_URL)).file.isFile)
    }

    @Test
    fun invalidateRemovesCachedCoverSoNextFetchRedownloads() = runBlocking {
        var downloadCount = 0
        val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, destination ->
            downloadCount++
            destination.writeBytes(JPEG_HEADER)
        })
        requireNotNull(cache.ensureCached(COVER_URL))

        assertTrue(cache.invalidate(COVER_URL))
        assertNull(cache.getCachedFile(COVER_URL))
        assertFalse(requireNotNull(cache.ensureCached(COVER_URL)).fromDiskCache)
        assertEquals(2, downloadCount)
    }

    @Test
    fun invalidationPreventsAnInFlightDownloadFromOverwritingTheReplacement() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            var downloadCount = 0
            val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, destination ->
                val version = ++downloadCount
                if (version == 1) {
                    started.complete(Unit)
                    finish.await()
                }
                destination.writeBytes(JPEG_HEADER + version.toByte())
            })

            val initial = async { cache.ensureCached(COVER_URL) }
            started.await()
            cache.invalidate(COVER_URL)
            val refreshed = requireNotNull(cache.ensureCached(COVER_URL))
            finish.complete(Unit)

            assertNull(initial.await())
            assertEquals(2, refreshed.file.readBytes().last().toInt())
        }
    }

    @Test
    fun prefetchCachesMissingUrlsAndSkipsExisting() = runBlocking {
        val newUrl = "$COVER_URL/new"
        val downloadedUrls = mutableListOf<String>()
        val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { url, destination ->
            downloadedUrls.add(url)
            destination.writeBytes(JPEG_HEADER)
        })
        requireNotNull(cache.ensureCached(COVER_URL))

        cache.prefetch(listOf(COVER_URL, newUrl, " $newUrl ")).join()

        assertEquals(listOf(COVER_URL, newUrl), downloadedUrls)
        assertTrue(cache.getCachedFile(newUrl)?.isFile == true)
    }

    @Test
    fun clearAllRemovesCachedCoversAndOrphanTemps() = runBlocking {
        val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { _, destination ->
            destination.writeBytes(JPEG_HEADER)
        })
        val coverA = requireNotNull(cache.ensureCached(COVER_URL)).file
        val coverB = requireNotNull(cache.ensureCached("$COVER_URL/b")).file
        val orphanTemp = File(temporaryFolder.root, "orphan.img.tmp.123").apply { writeText("tmp") }

        val deleted = cache.clearAll()

        assertEquals(3, deleted)
        assertFalse(coverA.exists())
        assertFalse(coverB.exists())
        assertFalse(orphanTemp.exists())
        assertNull(cache.getCachedFile(COVER_URL))
    }

    @Test
    fun clearAllPreventsQueuedPrefetchFromRepopulatingClearedCache() = runBlocking {
        withTimeout(5_000) {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val startedUrls = mutableListOf<String>()
            val cache = BookshelfCoverCache(temporaryFolder.root, scope = this, downloadToFile = { url, destination ->
                synchronized(startedUrls) {
                    startedUrls.add(url)
                    if (startedUrls.size == 3) started.complete(Unit)
                }
                release.await()
                destination.writeBytes(JPEG_HEADER)
            })

            val urls = (1..5).map { "$COVER_URL/$it" }
            val prefetchJob = cache.prefetch(urls)
            started.await()

            cache.clearAll()
            release.complete(Unit)
            prefetchJob.join()

            urls.forEach { url ->
                assertNull(cache.getCachedFile(url))
            }
        }
    }

    private companion object {
        const val COVER_URL = "https://example.com/cover"
        val JPEG_HEADER = "ffd8ff".decodeHex().toByteArray()
    }
}
