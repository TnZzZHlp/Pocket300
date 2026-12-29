package com.yamibo.pocket300.ui.editor

import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

private const val PREVIEW_PATH_PREFIX = "/attachment-previews/"
private const val PREVIEW_DIRECTORY = "reply-attachment-previews"
private val previewName = Regex("[a-f0-9-]{36}\\.(jpg|png|gif|webp)")
private val previewMimeTypes = mapOf(
    "jpg" to "image/jpeg",
    "png" to "image/png",
    "gif" to "image/gif",
    "webp" to "image/webp",
)
private val previewExtensionsByMime = previewMimeTypes.entries.associate { (ext, mime) -> mime to ext }

internal suspend fun cacheReplyAttachmentPreview(cacheDir: File, image: ReplyImageFile): String? =
    withContext(Dispatchers.IO) {
        val extension = previewExtensionsByMime[image.mediaType] ?: return@withContext null
        val name = "${UUID.randomUUID()}.$extension"
        val directory = File(cacheDir, PREVIEW_DIRECTORY)
        val file = File(directory, name)
        try {
            directory.mkdirs()
            file.writeBytes(image.bytes)
            "$REPLY_EDITOR_ORIGIN$PREVIEW_PATH_PREFIX$name"
        } catch (_: IOException) {
            file.delete()
            null
        }
    }

internal fun replyAttachmentPreview(cacheDir: File, path: String?): WebResourceResponse? {
    val name = replyAttachmentPreviewName(path) ?: return null
    val type = previewMimeTypes.getValue(name.substringAfterLast('.'))
    val file = File(File(cacheDir, PREVIEW_DIRECTORY), name)
    return try {
        WebResourceResponse(type, null, file.inputStream())
    } catch (_: IOException) {
        null
    }
}

internal fun replyAttachmentPreviewName(path: String?): String? = path
    ?.takeIf { it.startsWith(PREVIEW_PATH_PREFIX) }
    ?.removePrefix(PREVIEW_PATH_PREFIX)
    ?.takeIf(previewName::matches)
