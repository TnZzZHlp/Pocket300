package com.yamibo.pocket300.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yamibo.pocket300.api.AndroidCookieJar
import com.yamibo.pocket300.api.POCKET300_USER_AGENT
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.ui.isSafeExternalHttpUrl
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class SavedImageResult(
    val uri: Uri,
    val displayName: String,
)

internal object GalleryImageSaver {
    private const val MAX_IMAGE_BYTES = 50L * 1024L * 1024L
    private const val HEADER_PROBE_BYTES = 16

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(AndroidCookieJar(allowAuthCookieWrites = false))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun saveToGallery(
        context: Context,
        sourceUrl: String,
        threadId: Int,
        imageIndex: Int = 0,
        localPath: String? = null,
    ): SavedImageResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val downloadsRoot = ThreadDownloadManager.rootDirectory(appContext)
        val trustedLocalFile = resolveTrustedLocalImageFile(localPath, downloadsRoot)
        if (trustedLocalFile != null) {
            FileInputStream(trustedLocalFile).use { stream ->
                saveImageStreamToMediaStore(
                    context = appContext,
                    inputStream = stream,
                    threadId = threadId,
                    imageIndex = imageIndex,
                )
            }
        } else {
            if (!isSafeExternalHttpUrl(sourceUrl)) {
                throw IOException("不支持的图片来源地址")
            }
            val referer = if (threadId > 0) {
                "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=$threadId"
            } else {
                "$YAMIBO_ORIGIN/"
            }
            val request = Request.Builder()
                .url(sourceUrl)
                .header("User-Agent", POCKET300_USER_AGENT)
                .header("Referer", referer)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("下载图片失败（HTTP ${response.code}）")
                }
                val contentLength = response.body.contentLength()
                if (contentLength > MAX_IMAGE_BYTES) {
                    throw IOException("图片体积超出限制")
                }
                response.body.byteStream().use { stream ->
                    saveImageStreamToMediaStore(
                        context = appContext,
                        inputStream = stream,
                        threadId = threadId,
                        imageIndex = imageIndex,
                    )
                }
            }
        }
    }

    private fun saveImageStreamToMediaStore(
        context: Context,
        inputStream: InputStream,
        threadId: Int,
        imageIndex: Int,
    ): SavedImageResult {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(HEADER_PROBE_BYTES)
        val header = ByteArray(HEADER_PROBE_BYTES)
        var headerRead = 0
        while (headerRead < HEADER_PROBE_BYTES) {
            val n = buffered.read(header, headerRead, HEADER_PROBE_BYTES - headerRead)
            if (n <= 0) break
            headerRead += n
        }
        if (headerRead <= 0) throw IOException("图片数据为空")
        val (mimeType, extension) = inferImageMimeAndExtension(header.copyOf(headerRead))
            ?: throw IOException("响应内容不是有效的图片格式")
        buffered.reset()

        val displayName = buildSavedImageDisplayName(
            threadId = threadId,
            index = imageIndex,
            extension = extension,
            timestampMillis = System.currentTimeMillis(),
        )
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Pocket300")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values)
            ?: throw IOException("无法在系统相册中创建图片记录")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                val buffer = ByteArray(16 * 1024)
                var totalCopied = 0L
                while (true) {
                    val read = buffered.read(buffer)
                    if (read <= 0) break
                    totalCopied += read
                    if (totalCopied > MAX_IMAGE_BYTES) {
                        throw IOException("图片体积超出限制")
                    }
                    output.write(buffer, 0, read)
                }
                if (totalCopied <= 0L) throw IOException("图片数据为空")
                output.flush()
            } ?: throw IOException("无法写入相册文件")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val complete = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                val updated = resolver.update(uri, complete, null, null)
                if (updated != 1) {
                    throw IOException("无法发布相册图片")
                }
            }
            return SavedImageResult(uri = uri, displayName = displayName)
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }
}

internal fun resolveTrustedLocalImageFile(rawPath: String?, trustedRoot: File): File? {
    val trimmed = rawPath?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val candidate = when {
        trimmed.startsWith("file:", ignoreCase = true) ->
            runCatching { File(URI(trimmed)) }.getOrNull()
        trimmed.startsWith("/") -> File(trimmed)
        else -> null
    } ?: return null
    val rootCanonical = runCatching { trustedRoot.canonicalFile }.getOrNull() ?: return null
    val fileCanonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
    val rootPath = rootCanonical.path.trimEnd(File.separatorChar) + File.separatorChar
    if (!fileCanonical.path.startsWith(rootPath)) return null
    return fileCanonical.takeIf { it.isFile && it.length() > 0L }
}

internal fun inferImageMimeAndExtension(bytes: ByteArray): Pair<String, String>? {
    if (bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() &&
        bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte()
    ) {
        return "image/jpeg" to "jpg"
    }
    if (bytes.size >= 4 &&
        bytes[0] == 0x89.toByte() &&
        bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() &&
        bytes[3] == 0x47.toByte()
    ) {
        return "image/png" to "png"
    }
    if (bytes.size >= 4 &&
        bytes[0] == 0x47.toByte() &&
        bytes[1] == 0x49.toByte() &&
        bytes[2] == 0x46.toByte() &&
        bytes[3] == 0x38.toByte()
    ) {
        return "image/gif" to "gif"
    }
    if (bytes.size >= 12 &&
        bytes[0] == 0x52.toByte() &&
        bytes[1] == 0x49.toByte() &&
        bytes[2] == 0x46.toByte() &&
        bytes[3] == 0x46.toByte() &&
        bytes[8] == 0x57.toByte() &&
        bytes[9] == 0x45.toByte() &&
        bytes[10] == 0x42.toByte() &&
        bytes[11] == 0x50.toByte()
    ) {
        return "image/webp" to "webp"
    }
    if (bytes.size >= 2 && bytes[0] == 0x42.toByte() && bytes[1] == 0x4D.toByte()) {
        return "image/bmp" to "bmp"
    }
    return null
}

internal fun buildSavedImageDisplayName(
    threadId: Int,
    index: Int,
    extension: String,
    timestampMillis: Long,
): String {
    val safeExt = extension.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.ifBlank { "jpg" }
    val safeIndex = (index + 1).coerceAtLeast(1)
    val prefix = if (threadId > 0) "pocket300_t${threadId}_p$safeIndex" else "pocket300_img_$safeIndex"
    return "${prefix}_$timestampMillis.$safeExt"
}
