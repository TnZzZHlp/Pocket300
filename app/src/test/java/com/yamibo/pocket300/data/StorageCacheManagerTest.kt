package com.yamibo.pocket300.data

import com.yamibo.pocket300.ui.ReaderFont
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageCacheManagerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun managerWithCache(
        usageCache: StorageCacheManager.UsageCache,
        clearImageCacheAction: suspend () -> Boolean = { true },
    ) = StorageCacheManager(
        cacheDirectory = File(temporaryFolder.root, "cache"),
        bookshelfCoverDirectory = File(temporaryFolder.root, "covers"),
        readerFontsDirectory = File(temporaryFolder.root, "fonts"),
        offlineDownloadsDirectory = File(temporaryFolder.root, "downloads"),
        countOfflineThreads = { 0 },
        listDownloadedFonts = { emptyList() },
        clearImageCacheAction = clearImageCacheAction,
        clearBookshelfCoversAction = { true },
        deleteReaderFontAction = { false },
        clearReaderFontsAction = { true },
        clearOfflineDownloadsAction = { true },
        usageCache = usageCache,
    )

    @Test
    fun sharesSnapshotUntilThirtySecondsAndBypassesItOnManualRefresh() = runBlocking {
        var now = 0L
        val cache = StorageCacheManager.UsageCache { now }
        val settings = managerWithCache(cache)
        val storage = managerWithCache(cache)
        val image = File(temporaryFolder.newFolder("cache"), "image")
        val initial = settings.measureUsage()
        image.writeBytes(ByteArray(12))
        now = 29_999L
        assertSame(initial, storage.measureUsage())
        now = 30_000L
        assertEquals(12L, storage.measureUsage().totalBytes)
        image.writeBytes(ByteArray(25))
        val refreshed = storage.measureUsage(forceRefresh = true)
        assertEquals(25L, refreshed.totalBytes)
        assertSame(refreshed, settings.measureUsage())
    }

    @Test
    fun clearMeasuresActualDeltaAndReplacesSharedSnapshot() = runBlocking {
        val cache = StorageCacheManager.UsageCache { 0L }
        val settings = managerWithCache(cache)
        val image = File(temporaryFolder.newFolder("cache"), "image")
        val storage = managerWithCache(cache) { image.delete() }
        image.writeBytes(ByteArray(8))
        assertEquals(8L, settings.measureUsage().totalBytes)
        image.writeBytes(ByteArray(32))
        val cleared = storage.clearImageAndTempCache()
        assertEquals(32L, cleared.freedBytes)
        assertEquals(0L, cleared.usage.totalBytes)
        assertSame(cleared.usage, settings.measureUsage())
    }

    @Test
    fun failedClearCannotLeavePreClearSnapshotVisible() = runBlocking {
        val cache = StorageCacheManager.UsageCache { 0L }
        val settings = managerWithCache(cache)
        val image = File(temporaryFolder.newFolder("cache"), "image")
        val failure = IllegalStateException("interrupted cleanup")
        val storage = managerWithCache(cache) {
            image.delete()
            throw failure
        }
        image.writeBytes(ByteArray(8))
        assertEquals(8L, settings.measureUsage().totalBytes)
        val error = runCatching { storage.clearAllSafeCaches() }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(failure.message, error?.message)
        assertEquals(0L, settings.measureUsage().totalBytes)
    }

    @Test
    fun measuresAllStorageBucketsAccurately() = runBlocking {
        val cacheDir = temporaryFolder.newFolder("cache")
        val coverDir = temporaryFolder.newFolder("covers")
        val fontsDir = temporaryFolder.newFolder("fonts")
        val downloadsDir = temporaryFolder.newFolder("downloads")

        File(cacheDir, "sub/a.bin").apply { parentFile?.mkdirs(); writeBytes(ByteArray(1_200)) }
        File(coverDir, "cover1.img").writeBytes(ByteArray(2_400))
        File(fontsDir, "lxgw.ttf").writeBytes(ByteArray(3_600))
        File(downloadsDir, "thread-1/images/00001.img").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(4_800))
        }

        val manager = StorageCacheManager(
            cacheDirectory = cacheDir,
            bookshelfCoverDirectory = coverDir,
            readerFontsDirectory = fontsDir,
            offlineDownloadsDirectory = downloadsDir,
            countOfflineThreads = { 3 },
            listDownloadedFonts = {
                listOf(DownloadedFontStorageItem(ReaderFont.LXGW_WENKAI, 3_600L))
            },
            clearImageCacheAction = { true },
            clearBookshelfCoversAction = { true },
            deleteReaderFontAction = { false },
            clearReaderFontsAction = { true },
            clearOfflineDownloadsAction = { true },
        )

        val usage = manager.measureUsage()
        assertEquals(1_200L, usage.imageAndTempCacheBytes)
        assertEquals(2_400L, usage.bookshelfCoverBytes)
        assertEquals(3_600L, usage.readerFontsBytes)
        assertEquals(4_800L, usage.offlineDownloadsBytes)
        assertEquals(3_600L, usage.safeCacheBytes)
        assertEquals(12_000L, usage.totalBytes)
        assertEquals(3, usage.offlineThreadCount)
        assertEquals(1, usage.downloadedFonts.size)
    }

    @Test
    fun clearAllSafeCachesOnlyClearsImageAndBookshelfCaches() = runBlocking {
        val cacheDir = temporaryFolder.newFolder("cache")
        val coverDir = temporaryFolder.newFolder("covers")
        val fontsDir = temporaryFolder.newFolder("fonts")
        val downloadsDir = temporaryFolder.newFolder("downloads")

        File(cacheDir, "temp.dat").writeBytes(ByteArray(1_000))
        File(coverDir, "cover.img").writeBytes(ByteArray(2_000))
        val fontFile = File(fontsDir, "font.ttf").apply { writeBytes(ByteArray(5_000)) }
        val offlineFile = File(downloadsDir, "snap.json").apply { writeBytes(ByteArray(7_000)) }

        var clearedOffline = false
        var clearedFonts = false
        val manager = StorageCacheManager(
            cacheDirectory = cacheDir,
            bookshelfCoverDirectory = coverDir,
            readerFontsDirectory = fontsDir,
            offlineDownloadsDirectory = downloadsDir,
            countOfflineThreads = { if (offlineFile.exists()) 1 else 0 },
            listDownloadedFonts = {
                if (fontFile.exists()) listOf(DownloadedFontStorageItem(ReaderFont.LXGW_WENKAI, 5_000L))
                else emptyList()
            },
            clearImageCacheAction = { deleteDirectoryContents(cacheDir) },
            clearBookshelfCoversAction = { deleteDirectoryContents(coverDir) },
            deleteReaderFontAction = { false },
            clearReaderFontsAction = { clearedFonts = true; true },
            clearOfflineDownloadsAction = { clearedOffline = true; true },
        )

        val result = manager.clearAllSafeCaches()

        assertEquals(3_000L, result.freedBytes)
        assertFalse(result.partialFailure)
        assertEquals(0L, result.usage.imageAndTempCacheBytes)
        assertEquals(0L, result.usage.bookshelfCoverBytes)
        assertEquals(5_000L, result.usage.readerFontsBytes)
        assertEquals(7_000L, result.usage.offlineDownloadsBytes)
        assertFalse(clearedFonts)
        assertFalse(clearedOffline)
        assertTrue(fontFile.exists())
        assertTrue(offlineFile.exists())
    }

    @Test
    fun targetBucketFreedBytesIgnoresUnrelatedOfflineGrowth() = runBlocking {
        val cacheDir = temporaryFolder.newFolder("cache")
        val coverDir = temporaryFolder.newFolder("covers")
        val fontsDir = temporaryFolder.newFolder("fonts")
        val downloadsDir = temporaryFolder.newFolder("downloads")

        File(cacheDir, "temp.dat").writeBytes(ByteArray(2_000))

        val manager = StorageCacheManager(
            cacheDirectory = cacheDir,
            bookshelfCoverDirectory = coverDir,
            readerFontsDirectory = fontsDir,
            offlineDownloadsDirectory = downloadsDir,
            countOfflineThreads = { 1 },
            listDownloadedFonts = { emptyList() },
            clearImageCacheAction = {
                deleteDirectoryContents(cacheDir)
                // Simulate concurrent offline download growing during image cache clear.
                File(downloadsDir, "growing.img").writeBytes(ByteArray(10_000))
                true
            },
            clearBookshelfCoversAction = { true },
            deleteReaderFontAction = { false },
            clearReaderFontsAction = { true },
            clearOfflineDownloadsAction = { true },
        )

        val result = manager.clearImageAndTempCache()
        assertEquals(2_000L, result.freedBytes)
        assertEquals(10_000L, result.usage.offlineDownloadsBytes)
    }

    @Test
    fun deleteDirectoryContentsPreservesExcludedSubdirectoriesAndStaleHelperProtectsRecentFiles() {
        val root = temporaryFolder.newFolder("cache-root")
        val excluded = File(root, "image_cache").apply { mkdirs() }
        val journal = File(excluded, "journal").apply { writeText("coil-journal") }
        val previews = File(root, "reply-attachment-previews").apply { mkdirs() }
        val recentPreview = File(previews, "recent.jpg").apply {
            writeBytes(ByteArray(64))
            setLastModified(10_000L)
        }
        val stalePreview = File(previews, "stale.jpg").apply {
            writeBytes(ByteArray(64))
            setLastModified(1_000L)
        }
        val looseFile = File(root, "loose.tmp").apply { writeBytes(ByteArray(32)) }

        assertTrue(deleteDirectoryContents(root, excludeDirectories = listOf(excluded, previews)))
        assertTrue(deleteStaleFiles(previews, staleBeforeMillis = 5_000L))

        assertTrue(excluded.isDirectory)
        assertTrue(journal.isFile)
        assertTrue(recentPreview.isFile)
        assertFalse(stalePreview.exists())
        assertFalse(looseFile.exists())
    }

    @Test
    fun formatStorageBytesFormatsExpectedUnits() {
        assertEquals("0 B", formatStorageBytes(-10L))
        assertEquals("0 B", formatStorageBytes(0L))
        assertEquals("512 B", formatStorageBytes(512L))
        assertEquals("1.0 KB", formatStorageBytes(1024L))
        assertEquals("1.5 KB", formatStorageBytes(1536L))
        assertEquals("2.5 MB", formatStorageBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("1.25 GB", formatStorageBytes((1.25 * 1024 * 1024 * 1024).toLong()))
    }
}
