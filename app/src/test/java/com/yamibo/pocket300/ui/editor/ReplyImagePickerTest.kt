package com.yamibo.pocket300.ui.editor

import com.yamibo.pocket300.api.ReplyImageException
import com.yamibo.pocket300.api.ReplyImageFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyImagePickerTest {

    @Test
    fun defaultsToConvertingWebpAndHeicWhilePassingThroughJpgPngGif() {
        assertEquals(
            PassthroughImageSpec("jpg", "image/jpeg", MAX_UPLOAD_BYTES),
            resolvePassthroughSpec("image/jpeg", emptyMap()),
        )
        assertEquals(
            PassthroughImageSpec("png", "image/png", MAX_UPLOAD_BYTES),
            resolvePassthroughSpec("image/png", emptyMap()),
        )
        assertEquals(
            PassthroughImageSpec("gif", "image/gif", MAX_UPLOAD_BYTES),
            resolvePassthroughSpec("image/gif", emptyMap()),
        )
        assertNull(resolvePassthroughSpec("image/webp", emptyMap()))
        assertNull(resolvePassthroughSpec("image/heic", emptyMap()))
        assertNull(resolvePassthroughSpec("image/avif", emptyMap()))
    }

    @Test
    fun respectsServerAllowedExtensionsAndSizeCaps() {
        val serverAllowed = mapOf("jpeg" to 512_000L, "webp" to 1_000_000L)
        assertEquals(
            PassthroughImageSpec("jpg", "image/jpeg", 512_000),
            resolvePassthroughSpec("image/jpeg", serverAllowed),
        )
        assertEquals(
            PassthroughImageSpec("webp", "image/webp", 1_000_000),
            resolvePassthroughSpec("image/webp", serverAllowed),
        )
        assertNull(resolvePassthroughSpec("image/png", serverAllowed))
        assertNull(resolvePassthroughSpec("image/gif", serverAllowed))
    }

    @Test
    fun capsServerLimitsAtClientMaxUploadBytes() {
        val serverAllowed = mapOf("jpg" to 10_000_000L, "png" to null)
        assertEquals(
            PassthroughImageSpec("jpg", "image/jpeg", MAX_UPLOAD_BYTES),
            resolvePassthroughSpec("image/jpeg", serverAllowed),
        )
        assertEquals(
            PassthroughImageSpec("png", "image/png", MAX_UPLOAD_BYTES),
            resolvePassthroughSpec("image/png", serverAllowed),
        )
    }

    @Test
    fun resolvesConversionPlanFromServerAllowedExtensions() {
        val jpgOnly = resolveConversionPlan(mapOf("jpg" to 700_000L))
        assertTrue(jpgOnly.allowJpeg)
        assertFalse(jpgOnly.allowPng)
        assertEquals(700_000, jpgOnly.jpegMaxBytes)

        val pngOnly = resolveConversionPlan(mapOf("png" to 900_000L))
        assertFalse(pngOnly.allowJpeg)
        assertTrue(pngOnly.allowPng)
        assertEquals(900_000, pngOnly.pngMaxBytes)
    }

    @Test
    fun detectsUnsupportedReplyImageTypeServerCodes() {
        assertTrue(isUnsupportedReplyImageTypeError(ReplyImageException(ReplyImageFailure.Rejected, "1")))
        assertTrue(isUnsupportedReplyImageTypeError(ReplyImageException(ReplyImageFailure.Rejected, "7")))
        assertTrue(isUnsupportedReplyImageTypeError(ReplyImageException(ReplyImageFailure.Rejected, "-104")))
        assertFalse(isUnsupportedReplyImageTypeError(ReplyImageException(ReplyImageFailure.Rejected, "2")))
        assertFalse(isUnsupportedReplyImageTypeError(ReplyImageException(ReplyImageFailure.Permission)))
    }
}
