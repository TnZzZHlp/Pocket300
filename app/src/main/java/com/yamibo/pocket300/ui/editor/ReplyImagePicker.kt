package com.yamibo.pocket300.ui.editor

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.ReplyImageException
import com.yamibo.pocket300.api.ReplyImageFailure
import com.yamibo.pocket300.api.ReplyUploadPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

internal data class ReplyImageFile(val bytes: ByteArray, val filename: String, val mediaType: String)

internal data class PassthroughImageSpec(
    val extension: String,
    val mediaType: String,
    val maxBytes: Int,
)

internal data class ConversionPlan(
    val allowPng: Boolean,
    val pngMaxBytes: Int,
    val allowJpeg: Boolean,
    val jpegMaxBytes: Int,
)

internal const val MAX_UPLOAD_BYTES = 2 * 1024 * 1024
private const val MAX_DECODE_DIMENSION = 2048
private const val MAX_ORIGINAL_DIMENSION = 4096

private val defaultPassthroughExtensions = setOf("jpg", "jpeg", "png", "gif")
private val jpegQualities = intArrayOf(90, 78, 64, 48, 36)
private val unsupportedReplyImageServerCodes = setOf("1", "4", "7", "-102", "-104")
private val mimeToExtension = mapOf(
    "image/jpeg" to "jpg",
    "image/jpg" to "jpg",
    "image/png" to "png",
    "image/gif" to "gif",
    "image/webp" to "webp",
)

internal fun resolvePassthroughSpec(
    mimeType: String?,
    allowedExtensions: Map<String, Long?>,
): PassthroughImageSpec? {
    val normalizedMime = mimeType?.trim()?.lowercase() ?: return null
    val extension = mimeToExtension[normalizedMime] ?: return null
    val maxBytes = effectiveMaxBytesForExtension(extension, allowedExtensions) ?: return null
    val canonicalMime = if (normalizedMime == "image/jpg") "image/jpeg" else normalizedMime
    return PassthroughImageSpec(extension = extension, mediaType = canonicalMime, maxBytes = maxBytes)
}

internal fun resolveConversionPlan(allowedExtensions: Map<String, Long?>): ConversionPlan {
    val jpegLimit = effectiveMaxBytesForExtension("jpg", allowedExtensions)
    val pngLimit = effectiveMaxBytesForExtension("png", allowedExtensions)
    return if (jpegLimit == null && pngLimit == null) {
        ConversionPlan(
            allowPng = false,
            pngMaxBytes = MAX_UPLOAD_BYTES,
            allowJpeg = true,
            jpegMaxBytes = MAX_UPLOAD_BYTES,
        )
    } else {
        ConversionPlan(
            allowPng = pngLimit != null,
            pngMaxBytes = pngLimit ?: MAX_UPLOAD_BYTES,
            allowJpeg = jpegLimit != null,
            jpegMaxBytes = jpegLimit ?: MAX_UPLOAD_BYTES,
        )
    }
}

private fun effectiveMaxBytesForExtension(
    extension: String,
    allowedExtensions: Map<String, Long?>,
): Int? {
    val candidates = if (extension == "jpg" || extension == "jpeg") {
        listOf("jpg", "jpeg")
    } else {
        listOf(extension)
    }
    if (allowedExtensions.isEmpty()) {
        return if (candidates.any { it in defaultPassthroughExtensions }) MAX_UPLOAD_BYTES else null
    }
    val matchedKey = candidates.firstOrNull { it in allowedExtensions } ?: return null
    val serverLimit = allowedExtensions[matchedKey]
    return when {
        serverLimit == null -> MAX_UPLOAD_BYTES
        serverLimit <= 0L -> null
        else -> serverLimit.coerceAtMost(MAX_UPLOAD_BYTES.toLong()).toInt()
    }
}

internal suspend fun readReplyImage(
    resolver: ContentResolver,
    uri: Uri,
    permission: ReplyUploadPermission? = null,
    forceJpeg: Boolean = false,
): ReplyImageFile = withContext(Dispatchers.IO) {
    val allowedExtensions = permission?.allowedExtensions.orEmpty()
    try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        val detectedMime = bounds.outMimeType ?: resolver.getType(uri)
        val passthrough = if (forceJpeg) null else resolvePassthroughSpec(detectedMime, allowedExtensions)
        if (passthrough != null && bounds.outWidth > 0 && bounds.outHeight > 0 && maxSide <= MAX_ORIGINAL_DIMENSION) {
            val knownSize = queryContentSize(resolver, uri)
            if (knownSize == null || knownSize <= passthrough.maxBytes) {
                val bytes = readBoundedBytes(resolver, uri, passthrough.maxBytes, knownSize?.toInt() ?: 0)
                if (bytes != null) {
                    return@withContext ReplyImageFile(
                        bytes = bytes,
                        filename = "image.${passthrough.extension}",
                        mediaType = passthrough.mediaType,
                    )
                }
            }
        }
        val bitmap = decodeForConversion(resolver, uri, bounds.outWidth, bounds.outHeight)
            ?: throw UnreadableReplyImage()
        try {
            val plan = if (forceJpeg) {
                val base = resolveConversionPlan(allowedExtensions)
                ConversionPlan(allowPng = false, pngMaxBytes = base.pngMaxBytes, allowJpeg = true, jpegMaxBytes = base.jpegMaxBytes)
            } else {
                resolveConversionPlan(allowedExtensions)
            }
            encodeConvertedBitmap(bitmap, plan)
        } finally {
            bitmap.recycle()
        }
    } catch (_: IOException) {
        throw UnreadableReplyImage()
    } catch (_: SecurityException) {
        throw UnreadableReplyImage()
    } catch (_: RuntimeException) {
        throw UnreadableReplyImage()
    }
}

private fun queryContentSize(resolver: ContentResolver, uri: Uri): Long? {
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) {
                val size = cursor.getLong(0)
                if (size > 0L) return size
            }
        }
    }
    return runCatching {
        resolver.openAssetFileDescriptor(uri, "r")?.use { afd -> afd.length.takeIf { it > 0L } }
    }.getOrNull()
}

private fun readBoundedBytes(resolver: ContentResolver, uri: Uri, maxBytes: Int, sizeHint: Int = 0): ByteArray? =
    resolver.openInputStream(uri)?.use { stream ->
        val initialCapacity = if (sizeHint in 1..maxBytes) sizeHint else 32 * 1024
        val output = ByteArrayOutputStream(initialCapacity)
        val buffer = ByteArray(16 * 1024)
        var count = stream.read(buffer)
        while (count > 0 && output.size() + count <= maxBytes) {
            output.write(buffer, 0, count)
            count = stream.read(buffer)
        }
        if (count < 0 && output.size() > 0) output.toByteArray() else null
    }

private fun decodeForConversion(
    resolver: ContentResolver,
    uri: Uri,
    knownWidth: Int,
    knownHeight: Int,
): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val maxSide = maxOf(width, height)
            if (maxSide > MAX_DECODE_DIMENSION) {
                val scale = MAX_DECODE_DIMENSION.toFloat() / maxSide.toFloat()
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }
    if (knownWidth <= 0 || knownHeight <= 0) return null
    val maxSide = maxOf(knownWidth, knownHeight)
    val sample = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxSide / inSampleSize > MAX_DECODE_DIMENSION) inSampleSize *= 2
    }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sample) }
}

private object SizeLimitExceeded : RuntimeException(null, null, false, false)

private class BoundedByteArrayOutputStream(private val maxBytes: Int) : ByteArrayOutputStream(64 * 1024) {
    override fun write(b: Int) {
        if (count + 1 > maxBytes) throw SizeLimitExceeded
        super.write(b)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (count + len > maxBytes) throw SizeLimitExceeded
        super.write(b, off, len)
    }
}

private fun compressWithinLimit(
    bitmap: Bitmap,
    format: Bitmap.CompressFormat,
    quality: Int,
    output: BoundedByteArrayOutputStream,
): ByteArray? {
    output.reset()
    return try {
        if (bitmap.compress(format, quality, output)) output.toByteArray() else null
    } catch (_: SizeLimitExceeded) {
        null
    }
}

private fun encodeConvertedBitmap(bitmap: Bitmap, plan: ConversionPlan): ReplyImageFile {
    var triedOriginalPng = false
    if (bitmap.hasAlpha() && plan.allowPng) {
        triedOriginalPng = true
        val output = BoundedByteArrayOutputStream(plan.pngMaxBytes)
        compressWithinLimit(bitmap, Bitmap.CompressFormat.PNG, 100, output)?.let {
            return ReplyImageFile(it, "image.png", "image/png")
        }
    }
    if (plan.allowJpeg) {
        val jpegBitmap = if (bitmap.hasAlpha()) flattenOnWhite(bitmap) else bitmap
        try {
            encodeJpegWithinLimit(jpegBitmap, plan.jpegMaxBytes)?.let { return it }
        } finally {
            if (jpegBitmap !== bitmap) jpegBitmap.recycle()
        }
    }
    if (plan.allowPng) {
        encodePngWithinLimit(bitmap, plan.pngMaxBytes, skipOriginal = triedOriginalPng)?.let { return it }
    }
    throw UnreadableReplyImage()
}

private fun encodeJpegWithinLimit(source: Bitmap, maxBytes: Int): ReplyImageFile? {
    val output = BoundedByteArrayOutputStream(maxBytes)
    var current = source
    var ownsCurrent = false
    try {
        repeat(3) { attempt ->
            compressWithinLimit(current, Bitmap.CompressFormat.JPEG, jpegQualities[0], output)?.let {
                return ReplyImageFile(it, "image.jpg", "image/jpeg")
            }
            var low = 1
            var high = jpegQualities.lastIndex
            var best: ByteArray? = null
            while (low <= high) {
                val mid = (low + high) ushr 1
                val encoded = compressWithinLimit(current, Bitmap.CompressFormat.JPEG, jpegQualities[mid], output)
                if (encoded != null) {
                    best = encoded
                    high = mid - 1
                } else {
                    low = mid + 1
                }
            }
            if (best != null) return ReplyImageFile(best, "image.jpg", "image/jpeg")
            if (attempt < 2) {
                val nextW = (current.width * 0.7f).roundToInt().coerceAtLeast(1)
                val nextH = (current.height * 0.7f).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(current, nextW, nextH, true)
                if (ownsCurrent) current.recycle()
                current = scaled
                ownsCurrent = scaled !== source
            }
        }
        return null
    } finally {
        if (ownsCurrent) current.recycle()
    }
}

private fun encodePngWithinLimit(source: Bitmap, maxBytes: Int, skipOriginal: Boolean = false): ReplyImageFile? {
    val output = BoundedByteArrayOutputStream(maxBytes)
    var current = source
    var ownsCurrent = false
    try {
        repeat(4) { attempt ->
            if (!(attempt == 0 && skipOriginal)) {
                compressWithinLimit(current, Bitmap.CompressFormat.PNG, 100, output)?.let {
                    return ReplyImageFile(it, "image.png", "image/png")
                }
            }
            if (attempt < 3) {
                val nextW = (current.width * 0.7f).roundToInt().coerceAtLeast(1)
                val nextH = (current.height * 0.7f).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(current, nextW, nextH, true)
                if (ownsCurrent) current.recycle()
                current = scaled
                ownsCurrent = scaled !== source
            }
        }
        return null
    } finally {
        if (ownsCurrent) current.recycle()
    }
}

private fun flattenOnWhite(source: Bitmap): Bitmap {
    val flattened = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(flattened)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(source, 0f, 0f, null)
    return flattened
}

internal class UnreadableReplyImage : Exception()

internal fun isUnsupportedReplyImageTypeError(error: ReplyImageException): Boolean =
    error.failure == ReplyImageFailure.Rejected && error.serverCode in unsupportedReplyImageServerCodes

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
