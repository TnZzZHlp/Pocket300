package com.yamibo.pocket300.data

import com.yamibo.pocket300.logging.AppLogger
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8
import okio.buffer
import okio.source

internal data class BookshelfCoverFetchResult(val file: File, val fromDiskCache: Boolean)

internal class BookshelfCoverCache(
    private val cacheDirectory: File,
    private val downloadToFile: suspend (url: String, destination: File) -> Unit = ::downloadBookshelfCover,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val inFlight = ConcurrentHashMap<String, Deferred<BookshelfCoverFetchResult?>>()
    private val activeTempFiles = mutableSetOf<String>()
    private val publicationLock = Any()
    private var publishedDuringPrune: MutableSet<String>? = null
    private val prefetchPermits = Semaphore(permits = 3)
    private val maintenance = Mutex()
    private var cacheGeneration = 0L

    fun getCachedFile(url: String?): File? =
        normalizeUrl(url)?.let { cachedFile(cacheFileName(it)) }

    suspend fun ensureCached(url: String?): BookshelfCoverFetchResult? {
        val normalized = normalizeUrl(url) ?: return null
        val fileName = cacheFileName(normalized)
        cachedFile(fileName)?.let { return BookshelfCoverFetchResult(it, fromDiskCache = true) }
        val download = synchronized(inFlight) {
            inFlight[fileName] ?: createDownload(normalized, fileName)
        }
        return download.await()
    }

    fun prefetch(urls: Collection<String>): Job = scope.launch {
        val generation = synchronized(inFlight) { cacheGeneration }
        urls.mapNotNull(::normalizeUrl).toSet().forEach { url ->
            launch {
                prefetchPermits.withPermit {
                    if (synchronized(inFlight) { cacheGeneration != generation }) return@withPermit
                    ensureCached(url)
                }
            }
        }
    }

    fun maintainSavedCovers(activeUrls: () -> Set<String>, prefetchUrls: Collection<String>) {
        scope.launch {
            maintenance.withLock {
                try {
                    val active = activeUrls().mapNotNull(::normalizeUrl).toSet()
                    pruneUnused(active)
                    prefetch(prefetchUrls.mapNotNull(::normalizeUrl).filter { it in active })
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLogger.warn(TAG, failure) { "Could not maintain saved bookshelf covers" }
                }
            }
        }
    }

    fun invalidate(url: String?): Boolean {
        val fileName = normalizeUrl(url)?.let(::cacheFileName) ?: return false
        return synchronized(inFlight) {
            inFlight.remove(fileName)
            File(cacheDirectory, fileName).delete()
        }
    }

    suspend fun clearAll(): Int = maintenance.withLock {
        val (deleted, cancelledDownloads) = synchronized(inFlight) {
            cacheGeneration++
            val activeDownloads = inFlight.values.toList()
            inFlight.clear()
            val count = cacheDirectory.listFiles().orEmpty().count { file ->
                if (!file.isFile) return@count false
                val name = file.name
                val deletable = when {
                    ".tmp." in name -> name !in activeTempFiles
                    name.endsWith(".img") -> true
                    else -> false
                }
                deletable && file.delete()
            }
            count to activeDownloads
        }
        cancelledDownloads.forEach { it.cancel() }
        if (deleted > 0) AppLogger.debug(TAG) { "Cleared $deleted bookshelf cover cache files" }
        deleted
    }

    @Synchronized
    fun pruneUnused(activeUrls: Collection<String>): Int {
        val activeFileNames = activeUrls.mapNotNull(::normalizeUrl).mapTo(mutableSetOf(), ::cacheFileName)
        val staleBefore = nowMillis() - STALE_TEMP_AGE_MILLIS
        val published = mutableSetOf<String>()
        synchronized(publicationLock) { publishedDuringPrune = published }
        val deleted = try {
            val files = cacheDirectory.listFiles().orEmpty()
            val protectedNames = synchronized(inFlight) { activeTempFiles + inFlight.keys }
            files.count { file ->
                val name = file.name
                if (name in protectedNames || name in activeFileNames || !file.isFile) return@count false
                when {
                    ".tmp." in name -> file.lastModified() < staleBefore && file.delete()
                    name.endsWith(".img") -> synchronized(publicationLock) {
                        name !in published && !inFlight.containsKey(name) && file.delete()
                    }
                    else -> false
                }
            }
        } finally {
            synchronized(publicationLock) { publishedDuringPrune = null }
        }
        if (deleted > 0) AppLogger.debug(TAG) { "Pruned $deleted unused bookshelf cover files" }
        return deleted
    }

    private fun cachedFile(fileName: String): File? =
        File(cacheDirectory, fileName).takeIf { it.isFile && it.length() > 0L }

    private fun createDownload(url: String, fileName: String): Deferred<BookshelfCoverFetchResult?> {
        val target = File(cacheDirectory, fileName)
        val temp = File(cacheDirectory, "$fileName.tmp.${UUID.randomUUID()}")
        lateinit var download: Deferred<BookshelfCoverFetchResult?>
        download = scope.async(start = CoroutineStart.LAZY) {
            try {
                cachedFile(fileName)?.let { return@async BookshelfCoverFetchResult(it, fromDiskCache = true) }
                if (!cacheDirectory.isDirectory && !cacheDirectory.mkdirs() && !cacheDirectory.isDirectory) {
                    throw IOException("Could not create bookshelf cover directory")
                }
                downloadToFile(url, temp)
                ensureActive()
                if (!validateImageFile(temp)) throw IOException("Invalid bookshelf cover image")
                synchronized(publicationLock) {
                    synchronized(inFlight) {
                        if (inFlight[fileName] !== download) return@async null
                        try {
                            Files.move(temp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                        } catch (_: AtomicMoveNotSupportedException) {
                            Files.move(temp.toPath(), target.toPath(), REPLACE_EXISTING)
                        }
                    }
                    publishedDuringPrune?.add(fileName)
                }
                BookshelfCoverFetchResult(target, fromDiskCache = false)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLogger.warn(TAG, failure) { "Could not cache bookshelf cover" }
                null
            } finally {
                temp.delete()
            }
        }
        inFlight[fileName] = download
        activeTempFiles.add(temp.name)
        download.invokeOnCompletion {
            synchronized(inFlight) {
                inFlight.remove(fileName, download)
                activeTempFiles.remove(temp.name)
            }
        }
        return download
    }

    companion object {
        const val DIRECTORY_NAME = "bookshelf_covers"
        private const val STALE_TEMP_AGE_MILLIS = 10 * 60 * 1000L
        private const val TAG = "BookshelfCoverCache"

        private val IMAGE_HEADERS = listOf("ffd8ff", "89504e470d0a1a0a", "47494638", "424d")
            .map { it.decodeHex() }
        private val RIFF = "RIFF".encodeUtf8()
        private val WEBP = "WEBP".encodeUtf8()
        private val FTYP = "ftyp".encodeUtf8()
        private val HEIF_BRANDS = listOf("avif", "avis", "heic", "heix", "hevc", "hevx", "mif1", "msf1")
            .map { it.encodeUtf8() }

        private fun normalizeUrl(url: String?): String? = url?.trim()?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }

        private fun cacheFileName(url: String): String =
            url.encodeUtf8().sha256().hex() + ".img"

        private fun validateImageFile(file: File): Boolean {
            if (!file.isFile || file.length() !in 1..MAX_COVER_BYTES) return false
            return file.source().buffer().use { source ->
                IMAGE_HEADERS.any { source.rangeEquals(0, it) } ||
                    (source.rangeEquals(0, RIFF) && source.rangeEquals(8, WEBP)) ||
                    (source.rangeEquals(4, FTYP) && HEIF_BRANDS.any { source.rangeEquals(8, it) })
            }
        }
    }
}
