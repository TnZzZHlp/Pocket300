package com.yamibo.pocket300.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.yamibo.pocket300.api.SharedHttpClients
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal sealed interface ReaderFontDownloadState {
    data object NotDownloaded : ReaderFontDownloadState
    data class Downloading(val progress: Float?) : ReaderFontDownloadState
    data object Downloaded : ReaderFontDownloadState
    data class Failed(val message: String) : ReaderFontDownloadState
}

internal fun fallbackFontFamilyFor(font: ReaderFont): FontFamily = when (font) {
    ReaderFont.SYSTEM_SERIF,
    ReaderFont.LXGW_WENKAI,
    ReaderFont.SOURCE_HAN_SERIF,
    -> FontFamily.Serif

    ReaderFont.SYSTEM_SANS,
    ReaderFont.SOURCE_HAN_SANS,
    -> FontFamily.SansSerif
}

internal class ReaderFontManager private constructor(
    fontsDirProvider: () -> File,
    private val scope: CoroutineScope,
    private val downloader: ((ReaderFont, File) -> Unit)? = null,
) {
    internal constructor(
        fontsDir: File,
        scope: CoroutineScope = newScope(),
        downloader: ((ReaderFont, File) -> Unit)? = null,
    ) : this({ fontsDir }, scope, downloader)

    private val fontsDir by lazy(fontsDirProvider)
    private val client by lazy {
        SharedHttpClients.base.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val fileLock = Any()
    private val baseTypefaces = ConcurrentHashMap<ReaderFont, Typeface>()
    private val weightedFamilies = ConcurrentHashMap<Pair<ReaderFont, ReaderFontWeight>, FontFamily>()
    private val activeDownloads = ConcurrentHashMap<ReaderFont, Boolean>()

    private val _states = MutableStateFlow<Map<ReaderFont, ReaderFontDownloadState>>(emptyMap())
    val states: StateFlow<Map<ReaderFont, ReaderFontDownloadState>> = _states.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val initial = initialStates()
            _states.update { current -> initial + current }
        }
    }

    private fun initialStates(): Map<ReaderFont, ReaderFontDownloadState> =
        ReaderFont.entries.associateWith { font ->
            if (!font.isDownloadable || isDownloaded(font)) {
                ReaderFontDownloadState.Downloaded
            } else {
                ReaderFontDownloadState.NotDownloaded
            }
        }

    fun fontFile(font: ReaderFont): File? = font.fileName?.let { File(fontsDir, it) }

    fun isDownloaded(font: ReaderFont): Boolean {
        if (!font.isDownloadable) return true
        val file = fontFile(font) ?: return false
        return file.isFile && file.length() >= MIN_VALID_FONT_BYTES
    }

    fun fontFileSizeBytes(font: ReaderFont): Long {
        if (!font.isDownloadable) return 0L
        val file = fontFile(font) ?: return 0L
        return if (file.isFile && file.length() >= MIN_VALID_FONT_BYTES) file.length() else 0L
    }

    fun isDownloading(font: ReaderFont): Boolean = activeDownloads.containsKey(font)

    fun deleteFont(font: ReaderFont): Boolean = synchronized(fileLock) {
        if (!font.isDownloadable || activeDownloads.containsKey(font)) return@synchronized false
        val file = fontFile(font) ?: return@synchronized false
        val tempFile = File(fontsDir, "${file.name}.tmp")
        val deletedMain = file.exists() && file.delete()
        if (tempFile.exists()) tempFile.delete()
        baseTypefaces.remove(font)
        weightedFamilies.keys.removeAll { it.first == font }
        if (!isDownloaded(font)) {
            _states.update { it + (font to ReaderFontDownloadState.NotDownloaded) }
        }
        deletedMain
    }

    fun clearDownloadedFonts(): Set<ReaderFont> = synchronized(fileLock) {
        val deleted = mutableSetOf<ReaderFont>()
        ReaderFont.entries.filter { it.isDownloadable }.forEach { font ->
            if (deleteFont(font)) deleted.add(font)
        }
        val activeTempNames = activeDownloads.keys.mapNotNull { font ->
            font.fileName?.let { "$it.tmp" }
        }.toSet()
        fontsDir.listFiles().orEmpty().forEach { file ->
            if (file.isFile && file.name.endsWith(".tmp") && file.name !in activeTempNames) {
                file.delete()
            }
        }
        deleted
    }

    fun cachedFontFamily(font: ReaderFont, weight: ReaderFontWeight): FontFamily? =
        weightedFamilies[font to weight]

    fun isFontStateDownloaded(font: ReaderFont): Boolean =
        _states.value[font] is ReaderFontDownloadState.Downloaded

    fun resolveFontFamily(font: ReaderFont, weight: ReaderFontWeight): FontFamily {
        if (!font.isDownloadable) return fallbackFontFamilyFor(font)
        cachedFontFamily(font, weight)?.let { return it }
        return synchronized(fileLock) {
            if (!isDownloaded(font)) return@synchronized fallbackFontFamilyFor(font)
            weightedFamilies.getOrPut(font to weight) {
                val base = baseTypefaces.getOrPut(font) {
                    val file = fontFile(font) ?: return@synchronized fallbackFontFamilyFor(font)
                    runCatching { Typeface.createFromFile(file) }.getOrElse { error ->
                        AppLogger.warn(TAG, error) { "Failed to load cached font ${font.name}; deleting corrupt file" }
                        file.delete()
                        _states.update { it + (font to ReaderFontDownloadState.NotDownloaded) }
                        return@synchronized fallbackFontFamilyFor(font)
                    }
                }
                val styled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    Typeface.create(base, weight.composeWeight.weight, false)
                } else {
                    val style = if (weight.composeWeight.weight >= 600) Typeface.BOLD else Typeface.NORMAL
                    Typeface.create(base, style)
                }
                FontFamily(styled)
            }
        }
    }

    fun ensureDownloaded(font: ReaderFont) {
        if (!font.isDownloadable) return
        val shouldStart = synchronized(fileLock) {
            if (isDownloaded(font)) {
                _states.update { it + (font to ReaderFontDownloadState.Downloaded) }
                return
            }
            if (activeDownloads.putIfAbsent(font, true) != null) return
            _states.update { it + (font to ReaderFontDownloadState.Downloading(progress = null)) }
            true
        }
        if (!shouldStart) return
        scope.launch {
            try {
                val destination = fontFile(font) ?: error("Font ${font.name} has no file name")
                if (downloader != null) {
                    downloader.invoke(font, destination)
                } else {
                    downloadFont(font)
                }
                synchronized(fileLock) {
                    weightedFamilies.keys.removeAll { it.first == font }
                    baseTypefaces.remove(font)
                    val nextState = if (isDownloaded(font)) {
                        ReaderFontDownloadState.Downloaded
                    } else {
                        ReaderFontDownloadState.NotDownloaded
                    }
                    _states.update { it + (font to nextState) }
                }
                AppLogger.info(TAG) { "Downloaded reader font ${font.name}" }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.warn(TAG, error) { "Failed to download reader font ${font.name}" }
                _states.update {
                    it + (font to ReaderFontDownloadState.Failed(error.message ?: "字体下载失败"))
                }
            } finally {
                synchronized(fileLock) {
                    activeDownloads.remove(font)
                }
            }
        }
    }

    private fun downloadFont(font: ReaderFont) {
        val destination = fontFile(font) ?: error("Font ${font.name} has no file name")
        if (!fontsDir.isDirectory && !fontsDir.mkdirs()) {
            throw IOException("无法创建字体缓存目录")
        }
        val tempFile = File(fontsDir, "${destination.name}.tmp")
        var lastError: Exception? = null
        for (url in font.downloadUrls) {
            try {
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}")
                    }
                    val body = response.body
                    val totalBytes = body.contentLength()
                    var downloadedBytes = 0L
                    var lastReportedBucket = -1
                    FileOutputStream(tempFile).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloadedBytes += read
                                if (totalBytes > 0L) {
                                    val progress = (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
                                    val bucket = (progress * 100).toInt()
                                    if (bucket != lastReportedBucket) {
                                        lastReportedBucket = bucket
                                        _states.update {
                                            it + (font to ReaderFontDownloadState.Downloading(progress))
                                        }
                                    }
                                }
                            }
                        }
                        output.fd.sync()
                    }
                    if (downloadedBytes < MIN_VALID_FONT_BYTES) {
                        throw IOException("下载的字体文件不完整")
                    }
                    // Validate font binary before committing to cache.
                    Typeface.createFromFile(tempFile)
                    if (destination.exists()) destination.delete()
                    if (!tempFile.renameTo(destination)) {
                        tempFile.copyTo(destination, overwrite = true)
                        tempFile.delete()
                    }
                    return
                }
            } catch (error: Exception) {
                tempFile.delete()
                lastError = error
                AppLogger.warn(TAG, error) { "Font mirror failed for ${font.name}: $url" }
            }
        }
        throw lastError ?: IOException("字体下载失败")
    }

    companion object {
        internal const val DIRECTORY_NAME = "reader_fonts"
        private const val TAG = "ReaderFontManager"
        private const val MIN_VALID_FONT_BYTES = 100L * 1024L

        @Volatile
        private var instance: ReaderFontManager? = null

        private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun getInstance(context: Context): ReaderFontManager =
            instance ?: synchronized(this) {
                instance ?: run {
                    val appContext = context.applicationContext
                    ReaderFontManager(
                        fontsDirProvider = { File(appContext.filesDir, DIRECTORY_NAME) },
                        scope = newScope(),
                    ).also { instance = it }
                }
            }
    }
}

@Composable
internal fun rememberReaderFontFamily(
    font: ReaderFont,
    weight: ReaderFontWeight,
): FontFamily {
    if (!font.isDownloadable) return fallbackFontFamilyFor(font)
    val context = LocalContext.current
    val manager = remember(context) { ReaderFontManager.getInstance(context) }
    return key(manager, font) {
        val isDownloaded = remember(manager, font) {
            manager.states.map { it[font] is ReaderFontDownloadState.Downloaded }.distinctUntilChanged()
        }.collectAsState(initial = remember(manager, font) { manager.isFontStateDownloaded(font) }).value
        manager.cachedFontFamily(font, weight) ?: key(weight, isDownloaded) {
            produceState(initialValue = fallbackFontFamilyFor(font), font, weight, isDownloaded) {
                value = withContext(Dispatchers.IO) {
                    if (isDownloaded) {
                        manager.resolveFontFamily(font, weight)
                    } else {
                        val state = manager.states.value[font]
                        if (state == null || state is ReaderFontDownloadState.NotDownloaded) {
                            manager.ensureDownloaded(font)
                        }
                        fallbackFontFamilyFor(font)
                    }
                }
            }.value
        }
    }
}
