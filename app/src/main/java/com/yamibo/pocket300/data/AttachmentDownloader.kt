package com.yamibo.pocket300.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yamibo.pocket300.api.AndroidCookieJar
import com.yamibo.pocket300.api.POCKET300_USER_AGENT
import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.ui.isSafeExternalHttpUrl
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class DownloadedAttachmentResult(
    val displayName: String,
    val sizeBytes: Long,
)

internal object AttachmentDownloader {
    private const val MAX_ATTACHMENT_BYTES = 100L * 1024L * 1024L
    private const val MAX_REDIRECTS = 5
    private const val HTML_PEEK_BYTES = 256

    private val authenticatedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(AndroidCookieJar(allowAuthCookieWrites = false))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val anonymousClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    suspend fun downloadToDownloads(
        context: Context,
        url: String,
        filename: String,
        threadId: Int,
    ): DownloadedAttachmentResult = withContext(Dispatchers.IO) {
        if (!isSafeExternalHttpUrl(url)) {
            throw IOException("不支持的附件下载地址")
        }
        val safeName = sanitizeAttachmentFilename(filename, url)
        val referer = if (threadId > 0) {
            "$YAMIBO_ORIGIN/forum.php?mod=viewthread&tid=$threadId"
        } else {
            "$YAMIBO_ORIGIN/"
        }
        val response = executeFollowingRedirects(initialUrl = url, referer = referer)
        response.use { res ->
            if (!res.isSuccessful) {
                throw IOException("下载附件失败（HTTP ${res.code}）")
            }
            val contentType = res.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
            val hasAttachmentDisposition = res.header("Content-Disposition")
                ?.contains("attachment", ignoreCase = true) == true
            val expectsHtml = safeName.endsWith(".html", ignoreCase = true) ||
                safeName.endsWith(".htm", ignoreCase = true)
            if (contentType == "text/html" && (!expectsHtml || !hasAttachmentDisposition)) {
                throw IOException("附件需要登录、回复或权限后才能下载")
            }
            val contentLength = res.body.contentLength()
            if (contentLength > MAX_ATTACHMENT_BYTES) {
                throw IOException("附件体积超出限制")
            }
            val mimeType = inferAttachmentMimeType(safeName, contentType)
            val buffered = BufferedInputStream(res.body.byteStream())
            buffered.mark(HTML_PEEK_BYTES)
            val peek = ByteArray(HTML_PEEK_BYTES)
            val peekRead = buffered.read(peek).coerceAtLeast(0)
            if (peekRead <= 0) throw IOException("附件内容为空")
            if (!expectsHtml && looksLikeHtmlErrorPage(peek.copyOf(peekRead))) {
                throw IOException("附件需要登录、回复或权限后才能下载")
            }
            buffered.reset()
            writeToDownloads(
                context = context.applicationContext,
                input = buffered,
                displayName = safeName,
                mimeType = mimeType,
                checkActive = { coroutineContext.ensureActive() },
            )
        }
    }

    private fun executeFollowingRedirects(initialUrl: String, referer: String): Response {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            val trusted = isTrustedYamiboDownloadHost(currentUrl)
            val client = if (trusted) authenticatedClient else anonymousClient
            val request = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", POCKET300_USER_AGENT)
                .apply {
                    if (trusted) header("Referer", referer)
                }
                .build()
            val response = client.newCall(request).execute()
            if (response.code in setOf(301, 302, 303, 307, 308)) {
                val location = response.header("Location")
                response.close()
                if (location.isNullOrBlank()) {
                    throw IOException("附件重定向缺少目标地址")
                }
                val resolved = currentUrl.toHttpUrlOrNull()?.resolve(location)?.toString()
                    ?: throw IOException("无法解析附件重定向地址")
                if (!isSafeExternalHttpUrl(resolved)) {
                    throw IOException("不安全的附件重定向地址")
                }
                currentUrl = resolved
            } else {
                return response
            }
        }
        throw IOException("附件重定向次数过多")
    }

    private fun writeToDownloads(
        context: Context,
        input: InputStream,
        displayName: String,
        mimeType: String,
        checkActive: () -> Unit,
    ): DownloadedAttachmentResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Pocket300")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法在下载目录创建文件")
            try {
                val written = resolver.openOutputStream(uri)?.use { output ->
                    copyBounded(input, output, checkActive)
                } ?: throw IOException("无法写入下载文件")
                val complete = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                if (resolver.update(uri, complete, null, null) != 1) {
                    throw IOException("无法完成下载文件保存")
                }
                return DownloadedAttachmentResult(displayName = displayName, sizeBytes = written)
            } catch (error: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Pocket300",
            )
            if (!downloadsDir.isDirectory && !downloadsDir.mkdirs() && !downloadsDir.isDirectory) {
                throw IOException("无法创建下载目录")
            }
            val target = createUniqueFileAtomically(downloadsDir, displayName)
            try {
                val written = FileOutputStream(target).use { output ->
                    copyBounded(input, output, checkActive)
                }
                return DownloadedAttachmentResult(displayName = target.name, sizeBytes = written)
            } catch (error: Exception) {
                target.delete()
                throw error
            }
        }
    }

    private fun copyBounded(
        input: InputStream,
        output: java.io.OutputStream,
        checkActive: () -> Unit,
    ): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            checkActive()
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_ATTACHMENT_BYTES) {
                throw IOException("附件体积超出限制")
            }
            output.write(buffer, 0, read)
        }
        if (total <= 0L) throw IOException("附件内容为空")
        output.flush()
        return total
    }
}

internal fun isTrustedYamiboDownloadHost(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase() ?: return false
    return host == "bbs.yamibo.com" || host == "yamibo.com" || host.endsWith(".yamibo.com")
}

internal fun looksLikeHtmlErrorPage(prefixBytes: ByteArray): Boolean {
    val text = String(prefixBytes, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
    return text.startsWith("<!doctype html") || text.startsWith("<html")
}

internal fun createUniqueFileAtomically(directory: File, filename: String): File {
    val first = File(directory, filename)
    if (first.createNewFile()) return first
    val dot = filename.lastIndexOf('.')
    val stem = if (dot > 0) filename.substring(0, dot) else filename
    val ext = if (dot > 0) filename.substring(dot) else ""
    for (index in 1..999) {
        val candidate = File(directory, "${stem}_$index$ext")
        if (candidate.createNewFile()) return candidate
    }
    throw IOException("同名下载文件过多，请清理下载目录后重试")
}

internal fun sanitizeAttachmentFilename(raw: String, fallbackUrl: String): String {
    val candidate = raw.trim().ifEmpty {
        fallbackUrl.substringBefore('?').substringBefore('#')
    }.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = candidate
        .replace(Regex("""[/\\:*?"<>|\r\n\t]+"""), "_")
        .trim('.', ' ', '_')
        .take(120)
    return cleaned.ifEmpty { "attachment_${System.currentTimeMillis()}.bin" }
}

internal fun inferAttachmentMimeType(filename: String, serverContentType: String?): String {
    if (!serverContentType.isNullOrBlank() &&
        serverContentType != "application/octet-stream" &&
        serverContentType != "text/html"
    ) {
        return serverContentType
    }
    return when (filename.substringAfterLast('.', "").lowercase()) {
        "txt" -> "text/plain"
        "pdf" -> "application/pdf"
        "epub" -> "application/epub+zip"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        else -> "application/octet-stream"
    }
}
