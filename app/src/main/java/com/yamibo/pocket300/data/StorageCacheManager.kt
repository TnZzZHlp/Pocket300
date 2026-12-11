package com.yamibo.pocket300.data

import android.content.Context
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
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class DownloadedFontStorageItem(
    val font: ReaderFont,
    val sizeBytes: Long,
)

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
    private val clearMutex: Mutex = sharedClearMutex,
) {
    suspend fun measureUsage(): AppStorageUsage = withContext(ioDispatcher) {
        val downloadedFonts = listDownloadedFonts()
        val offlineThreadCount = countOfflineThreads()
        AppStorageUsage(
            imageAndTempCacheBytes = calculateDirectoryBytes(cacheDirectory),
            bookshelfCoverBytes = calculateDirectoryBytes(bookshelfCoverDirectory),
            readerFontsBytes = calculateDirectoryBytes(readerFontsDirectory),
            downloadedFonts = downloadedFonts,
            offlineDownloadsBytes = calculateDirectoryBytes(offlineDownloadsDirectory),
            offlineThreadCount = offlineThreadCount,
        )
    }

    suspend fun clearImageAndTempCache(): StorageClearResult = measureTargetDelta(
        targetBytes = { it.imageAndTempCacheBytes },
    ) {
        clearImageCacheAction()
    }

    suspend fun clearBookshelfCovers(): StorageClearResult = measureTargetDelta(
        targetBytes = { it.bookshelfCoverBytes },
    ) {
        clearBookshelfCoversAction()
    }

    suspend fun clearAllSafeCaches(): StorageClearResult = measureTargetDelta(
        targetBytes = { it.safeCacheBytes },
    ) {
        val imageOk = clearImageCacheAction()
        val coversOk = clearBookshelfCoversAction()
        imageOk && coversOk
    }

    suspend fun deleteReaderFont(font: ReaderFont): StorageClearResult = measureTargetDelta(
        targetBytes = { it.readerFontsBytes },
    ) {
        deleteReaderFontAction(font)
    }

    suspend fun clearDownloadedFonts(): StorageClearResult = measureTargetDelta(
        targetBytes = { it.readerFontsBytes },
    ) {
        clearReaderFontsAction()
    }

    suspend fun clearOfflineDownloads(): StorageClearResult = measureTargetDelta(
        targetBytes = { it.offlineDownloadsBytes },
    ) {
        clearOfflineDownloadsAction()
    }

    private suspend fun measureTargetDelta(
        targetBytes: (AppStorageUsage) -> Long,
        action: suspend () -> Boolean,
    ): StorageClearResult = withContext(ioDispatcher) {
        clearMutex.withLock {
            val before = measureUsage()
            val succeeded = action()
            val after = measureUsage()
            StorageClearResult(
                freedBytes = (targetBytes(before) - targetBytes(after)).coerceAtLeast(0L),
                usage = after,
                partialFailure = !succeeded,
            )
        }
    }

    companion object {
        private const val TAG = "StorageCacheManager"
        private const val REPLY_PREVIEW_DIRECTORY = "reply-attachment-previews"
        internal const val REPLY_PREVIEW_PROTECT_AGE_MILLIS = 30 * 60 * 1000L
        private val sharedClearMutex = Mutex()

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
                    CustomListDatabase(appContext).clearAutoDownloadRecords()
                    true
                },
            )
        }
    }
}

internal fun calculateDirectoryBytes(root: File, excludeDirectory: File? = null): Long {
    if (!root.exists()) return 0L
    val excludedCanonical = excludeDirectory?.canonicalOrAbsolutePath()
    var total = 0L
    val stack = ArrayDeque<File>()
    stack.add(root)
    while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        if (Files.isSymbolicLink(current.toPath())) continue
        if (excludedCanonical != null && current.canonicalOrAbsolutePath() == excludedCanonical) continue
        if (current.isFile) {
            val length = current.length()
            if (length > 0L) total += length
        } else if (current.isDirectory) {
            current.listFiles().orEmpty().forEach(stack::add)
        }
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
    val kib = safeBytes / 1024.0
    if (kib < 1024.0) return String.format(Locale.US, "%.1f KB", kib)
    val mib = kib / 1024.0
    if (mib < 1024.0) return String.format(Locale.US, "%.1f MB", mib)
    val gib = mib / 1024.0
    return String.format(Locale.US, "%.2f GB", gib)
}
