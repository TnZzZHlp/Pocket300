package com.yamibo.pocket300.ui.editor

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.ReplyImageException
import com.yamibo.pocket300.api.ReplyImageFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

internal data class ReplyImageFile(val bytes: ByteArray, val filename: String, val mediaType: String)

private const val MAX_UPLOAD_BYTES = 2 * 1024 * 1024
private const val MAX_DECODE_DIMENSION = 2048
private const val MAX_ORIGINAL_DIMENSION = 4096
private val imageExtensions = mapOf(
    "image/jpeg" to "jpg",
    "image/png" to "png",
    "image/gif" to "gif",
    "image/webp" to "webp",
)

internal suspend fun readReplyImage(resolver: ContentResolver, uri: Uri): ReplyImageFile = withContext(Dispatchers.IO) {
    try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw UnreadableReplyImage()
        val extension = imageExtensions[bounds.outMimeType]
        if (extension != null && maxSide <= MAX_ORIGINAL_DIMENSION) {
            val bytes = resolver.openInputStream(uri)?.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var count = stream.read(buffer)
                while (count > 0 && output.size() + count <= MAX_UPLOAD_BYTES) {
                    output.write(buffer, 0, count)
                    count = stream.read(buffer)
                }
                if (count < 0 && output.size() > 0) output.toByteArray() else null
            }
            if (bytes != null) return@withContext ReplyImageFile(bytes, "image.$extension", bounds.outMimeType)
        }
        val sample = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxSide / inSampleSize > MAX_DECODE_DIMENSION) inSampleSize *= 2
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sample) }
            ?: throw UnreadableReplyImage()
        try {
            val output = ByteArrayOutputStream()
            for (quality in listOf(90, 78, 64, 48)) {
                output.reset()
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output) && output.size() <= MAX_UPLOAD_BYTES) {
                    return@withContext ReplyImageFile(output.toByteArray(), "image.jpg", "image/jpeg")
                }
            }
            throw UnreadableReplyImage()
        } finally {
            bitmap.recycle()
        }
    } catch (_: IOException) {
        throw UnreadableReplyImage()
    } catch (_: SecurityException) {
        throw UnreadableReplyImage()
    }
}

internal class UnreadableReplyImage : Exception()

internal fun replyUploadErrorMessage(error: Exception): Int = when (error) {
    is UnreadableReplyImage -> R.string.reply_editor_image_unreadable
    is ReplyImageException -> when (error.failure) {
        ReplyImageFailure.Permission -> R.string.reply_editor_upload_denied
        ReplyImageFailure.Response -> R.string.reply_editor_upload_invalid_response
        ReplyImageFailure.Rejected -> when (error.serverCode) {
            "1", "4", "7", "-102", "-104" -> R.string.reply_editor_upload_unsupported_type
            "2", "3", "5" -> R.string.reply_editor_upload_too_large
            "6", "11" -> R.string.reply_editor_upload_daily_limit
            "-1", "8", "-103" -> R.string.reply_editor_upload_not_saved
            "9", "-101" -> R.string.reply_editor_image_unreadable
            "10" -> R.string.reply_editor_upload_denied
            else -> R.string.reply_editor_upload_rejected
        }
    }
    else -> R.string.reply_editor_upload_failed
}
