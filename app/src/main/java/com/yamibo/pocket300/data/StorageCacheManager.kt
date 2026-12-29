package com.yamibo.pocket300.data

import android.content.Context
import androidx.compose.runtime.Immutable
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.ReaderFont
import com.yamibo.pocket300.ui.ReaderFontManager
import com.yamibo.pocket300.ui.ReaderPreferencesStore
import com.yamibo.pocket300.ui.evictAllBookshelfCoverMemory
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Immutable
internal data class DownloadedFontStorageItem(
    val font: ReaderFont,
    val sizeBytes: Long,
)

@Immutable
internal data class AppStorageUsage(
    val imageAndTempCacheBytes: Long,
    val bookshelfCoverBytes: Long,
    val readerFontsBytes: Long,
    val downloadedFonts: List<DownloadedFontStorageItem>,
    val offlineDownloadsBytes: Long,
    val offlineThreadCount: Int,
) {
    val safeCacheBytes: Long
        get() = imageAndTempCacheBytes + bookshelfCoverBytes

    val totalBytes: Long
        get() = safeCacheBytes + readerFontsBytes + offlineDownloadsBytes
}

internal data class StorageClearResult(
    val freedBytes: Long,
    val usage: AppStorageUsage,
    val partialFailure: Boolean = false,
)

/**
 * Coordinates measuring and clearing app caches and downloaded assets without touching
 * authentication cookies, reading history, bookshelf databases, or user preferences.
 */
internal class StorageCacheManager(
    private val cacheDirectory: File,
    private val bookshelfCoverDirectory: File,
    private val readerFontsDirectory: File,
    private val offlineDownloadsDirectory: File,
    private val countOfflineThreads: suspend () -> Int,
    private val listDownloadedFonts: () -> List<DownloadedFontStorageItem>,
    private val clearImageCacheAction: suspend () -> Boolean,
    private val clearBookshelfCoversAction: suspend () -> Boolean,
    private val deleteReaderFontAction: suspend (ReaderFont) -> Boolean,
    private val clearReaderFontsAction: suspend () -> Boolean,
    private val clearOfflineDownloadsAction: suspend () -> Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val usageCache: UsageCache = UsageCache(),
) {
    class UsageCache(private val clockMillis: () -> Long = { System.nanoTime() / 1_000_000L }) {
        val mutex = Mutex()
        private var snapshot: AppStorageUsage? = null
        private var measuredAt = 0L

        fun current(): AppStorageUsage? = snapshot?.takeIf { clockMillis() - measuredAt < USAGE_TTL_MILLIS }

        fun invalidate() {
            snapshot = null
        }

        fun record(usage: AppStorageUsage) {
            snapshot = usage
            measuredAt = clockMillis()
        }
    }

    suspend fun measureUsage(forceRefresh: Boolean = false): AppStorageUsage = usageCache.mutex.withLock {
        if (!forceRefresh) usageCache.current()?.let { return@withLock it }
        withContext(ioDispatcher) { measureAndCacheUsage() }
    }

    private suspend fun measureAndCacheUsage(): AppStorageUsage = coroutineScope {
        val imageBytes = async { calculateDirectoryBytes(cacheDirectory) }
        val coverBytes = async { calculateDirectoryBytes(bookshelfCoverDirectory) }
        val fontBytes = async { calculateDirectoryBytes(readerFontsDirectory) }
        val offlineBytes = async { calculateDirectoryBytes(offlineDownloadsDirectory) }
        val downloadedFonts = async { listDownloadedFonts() }
        val offlineThreadCount = async { countOfflineThreads() }
        AppStorageUsage(
            imageAndTempCacheBytes = imageBytes.await(),
            bookshelfCoverBytes = coverBytes.await(),
            readerFontsBytes = fontBytes.await(),
            downloadedFonts = downloadedFonts.await(),
            offlineDownloadsBytes = offlineBytes.await(),
            offlineThreadCount = offlineThreadCount.await(),
        )
    }.also(usageCache::record)

    suspend fun clearImageAndTempCache(): StorageClearResult = measureTargetDelta(
        measureBeforeTarget = { calculateDirectoryBytes(cacheDirectory) },
        targetBytes = { it.imageAndTempCacheBytes },
    ) {
        clearImageCacheAction()
    }

    suspend fun clearBookshelfCovers(): StorageClearResult = measureTargetDelta(
        measureBeforeTarget = { calculateDirectoryBytes(bookshelfCoverDirectory) },
        targetBytes = { it.bookshelfCoverBytes },
    ) {
        clearBookshelfCoversAction()
    }

    suspend fun clearAllSafeCaches(): StorageClearResult = measureTargetDelta(
        measureBeforeTarget = {
            coroutineScope {
                val img = async { calculateDirectoryBytes(cacheDirectory) }
                val cov = async { calculateDirectoryBytes(bookshelfCoverDirectory) }
                img.await() + cov.await()
            }
        },
        targetBytes = { it.safeCacheBytes },
    ) {
        val imageOk = clearImageCacheAction()
        val coversOk = clearBookshelfCoversAction()
        imageOk && coversOk
    }

    suspend fun deleteReaderFont(font: ReaderFont): StorageClearResult = measureTargetDelta(
        measureBeforeTarget = { calculateDirectoryBytes(readerFontsDirectory) },
        targetBytes = { it.readerFontsBytes },
    ) {
        deleteReaderFontAction(font)
    }

    suspend fun clearDownloadedFonts(): StorageClearResult = measureTargetDelta(
        measureBeforeTarget = { calculateDirectoryBytes(readerFontsDirectory) },
        targetBytes = { it.readerFontsBytes },
    ) {
        clearReaderFontsAction()
    }

    suspend fun clearOfflineDownloads(): StorageClearResult = measureTargetDelta(
        measureBeforeTarget = { calculateDirectoryBytes(offlineDownloadsDirectory) },
        targetBytes = { it.offlineDownloadsBytes },
    ) {
        clearOfflineDownloadsAction()
    }

    private suspend fun measureTargetDelta(
        measureBeforeTarget: suspend () -> Long,
        targetBytes: (AppStorageUsage) -> Long,
        action: suspend () -> Boolean,
    ): StorageClearResult = withContext(ioDispatcher) {
        usageCache.mutex.withLock {
            usageCache.invalidate()
            val beforeBytes = measureBeforeTarget()
            val succeeded = action()
            val after = measureAndCacheUsage()
            StorageClearResult(
                freedBytes = (beforeBytes - targetBytes(after)).coerceAtLeast(0L),
                usage = after,
                partialFailure = !succeeded,
            )
        }
    }

    companion object {
        private const val TAG = "StorageCacheManager"
        private const val REPLY_PREVIEW_DIRECTORY = "reply-attachment-previews"
        internal const val REPLY_PREVIEW_PROTECT_AGE_MILLIS = 30 * 60 * 1000L
        private const val USAGE_TTL_MILLIS = 30_000L
        private val sharedUsageCache = UsageCache()

        @OptIn(ExperimentalCoilApi::class)
        fun fromContext(context: Context): StorageCacheManager {
            val appContext = context.applicationContext
            val app = appContext as? Pocket300Application
            val coverCache = app?.bookshelfCoverCache
                ?: BookshelfCoverCache(File(appContext.filesDir, BookshelfCoverCache.DIRECTORY_NAME))
            val fontManager = ReaderFontManager.getInstance(appContext)
            val readerPreferencesStore = ReaderPreferencesStore(appContext)
            val downloadManager = ThreadDownloadManager.getInstance(appContext)
            val cacheDir = appContext.cacheDir
            val bookshelfCoverDir = File(appContext.filesDir, BookshelfCoverCache.DIRECTORY_NAME)
            val readerFontsDir = File(appContext.filesDir, ReaderFontManager.DIRECTORY_NAME)
            val offlineDownloadsDir = ThreadDownloadManager.rootDirectory(appContext)

            return StorageCacheManager(
                cacheDirectory = cacheDir,
                bookshelfCoverDirectory = bookshelfCoverDir,
                readerFontsDirectory = readerFontsDir,
                offlineDownloadsDirectory = offlineDownloadsDir,
                usageCache = sharedUsageCache,
                countOfflineThreads = {
                    downloadManager.awaitInitialized()
                    downloadManager.downloads.value.size
                },
                listDownloadedFonts = {
                    ReaderFont.entries
                        .filter { it.isDownloadable }
                        .mapNotNull { font ->
                            val size = fontManager.fontFileSizeBytes(font)
                            if (size > 0L) DownloadedFontStorageItem(font = font, sizeBytes = size) else null
                        }
                },
                clearImageCacheAction = {
                    val imageLoader = appContext.imageLoader
                    imageLoader.memoryCache?.clear()
                    val coilDiskCacheDir = imageLoader.diskCache?.directory?.toFile()
                    var allSucceeded = true
                    runCatching { imageLoader.diskCache?.clear() }.onFailure { error ->
                        allSucceeded = false
                        AppLogger.warn(TAG, error) { "Failed to clear Coil disk cache" }
                    }
                    // Preserve Coil's disk-cache root directory and recent reply-draft previews.
                    val protectedPreviewDir = File(cacheDir, REPLY_PREVIEW_DIRECTORY)
                    val deletedLoose = deleteDirectoryContents(
                        root = cacheDir,
                        excludeDirectories = listOfNotNull(coilDiskCacheDir, protectedPreviewDir),
                    )
                    val deletedStalePreviews = deleteStaleFiles(
                        directory = protectedPreviewDir,
                        staleBeforeMillis = System.currentTimeMillis() - REPLY_PREVIEW_PROTECT_AGE_MILLIS,
                    )
                    allSucceeded && deletedLoose && deletedStalePreviews
                },
                clearBookshelfCoversAction = {
                    coverCache.clearAll()
                    evictAllBookshelfCoverMemory(appContext)
                    true
                },
                deleteReaderFontAction = { font ->
                    val deleted = fontManager.deleteFont(font)
                    if (deleted) {
                        readerPreferencesStore.resetFontIfIn(setOf(font))
                    }
                    deleted
                },
                clearReaderFontsAction = {
                    val deletedFonts = fontManager.clearDownloadedFonts()
                    readerPreferencesStore.resetFontIfIn(deletedFonts)
                    true
                },
                clearOfflineDownloadsAction = {
                    downloadManager.awaitInitialized()
                    downloadManager.deleteAll()
                    CustomListDatabase.getInstance(appContext).clearAutoDownloadRecords()
                    true
                },
            )
        }
    }
}

internal fun calculateDirectoryBytes(root: File, excludeDirectory: File? = null): Long {
    val rootPath = root.toPath()
    if (!Files.exists(rootPath)) return 0L
    val excludedCanonical = excludeDirectory?.canonicalOrAbsolutePath()
    var total = 0L
    runCatching {
        Files.walkFileTree(
            rootPath,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) return FileVisitResult.SKIP_SUBTREE
                    if (excludedCanonical != null && dir.toFile().canonicalOrAbsolutePath() == excludedCanonical) {
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (!attrs.isSymbolicLink && attrs.isRegularFile) {
                        val size = attrs.size()
                        if (size > 0L) total += size
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE
            },
        )
    }
    return total
}

internal fun deleteDirectoryContents(
    root: File,
    excludeDirectories: Collection<File> = emptyList(),
): Boolean {
    if (!root.isDirectory) return true
    val excludedCanonicals = excludeDirectories.mapTo(mutableSetOf()) { it.canonicalOrAbsolutePath() }
    var allSucceeded = true
    root.listFiles().orEmpty().forEach { child ->
        if (child.canonicalOrAbsolutePath() in excludedCanonicals) {
            return@forEach
        }
        if (!deleteRecursivelySafely(child, excludedCanonicals)) {
            allSucceeded = false
        }
    }
    return allSucceeded
}

internal fun deleteStaleFiles(directory: File, staleBeforeMillis: Long): Boolean {
    if (!directory.isDirectory) return true
    var allSucceeded = true
    directory.listFiles().orEmpty().forEach { file ->
        if (file.isFile && file.lastModified() < staleBeforeMillis) {
            if (!file.delete()) allSucceeded = false
        }
    }
    return allSucceeded
}

private fun deleteRecursivelySafely(target: File, excludedCanonicals: Set<String>): Boolean {
    if (target.canonicalOrAbsolutePath() in excludedCanonicals) return true
    if (Files.isSymbolicLink(target.toPath())) {
        return target.delete()
    }
    var allSucceeded = true
    if (target.isDirectory) {
        target.listFiles().orEmpty().forEach { child ->
            if (!deleteRecursivelySafely(child, excludedCanonicals)) {
                allSucceeded = false
            }
        }
    }
    if (!target.delete()) allSucceeded = false
    return allSucceeded
}

private fun File.canonicalOrAbsolutePath(): String =
    runCatching { canonicalPath }.getOrElse { absolutePath }

internal fun formatStorageBytes(bytes: Long): String {
    val safeBytes = bytes.coerceAtLeast(0L)
    if (safeBytes < 1024L) return "$safeBytes B"
    val kibTenths = ((safeBytes * 10.0) / 1024.0 + 0.5).toLong()
    if (safeBytes < 1024L * 1024L) return formatTenths(kibTenths, " KB")
    val mibTenths = ((safeBytes * 10.0) / (1024.0 * 1024.0) + 0.5).toLong()
    if (safeBytes < 1024L * 1024L * 1024L) return formatTenths(mibTenths, " MB")
    val gibHundredths = ((safeBytes * 100.0) / (1024.0 * 1024.0 * 1024.0) + 0.5).toLong()
    val whole = gibHundredths / 100L
    val frac = (gibHundredths % 100L).toInt()
    return buildString(12) {
        append(whole).append('.')
        if (frac < 10) append('0')
        append(frac).append(" GB")
    }
}

private fun formatTenths(tenths: Long, suffix: String): String = buildString(10) {
    append(tenths / 10L).append('.').append(tenths % 10L).append(suffix)
}
