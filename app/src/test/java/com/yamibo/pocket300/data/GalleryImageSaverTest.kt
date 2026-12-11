package com.yamibo.pocket300.data

import com.yamibo.pocket300.ui.formatSharePayload
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GalleryImageSaverTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun infersMimeAndExtensionStrictlyFromMagicBytesAndRejectsNonImages() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        val gif = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61)
        val webp = "RIFF1234WEBP".toByteArray()

        assertEquals("image/jpeg" to "jpg", inferImageMimeAndExtension(jpeg))
        assertEquals("image/png" to "png", inferImageMimeAndExtension(png))
        assertEquals("image/gif" to "gif", inferImageMimeAndExtension(gif))
        assertEquals("image/webp" to "webp", inferImageMimeAndExtension(webp))
        assertNull(inferImageMimeAndExtension("<html>login</html>".toByteArray()))
        assertNull(inferImageMimeAndExtension(byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun resolveTrustedLocalImageFileAcceptsDownloadsAndRejectsEscapes() {
        val root = temporaryFolder.newFolder("thread-downloads")
        val inside = File(root, "t1/images/00001.img").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val outside = temporaryFolder.newFile("secret.db").apply {
            writeBytes(byteArrayOf(9, 9, 9))
        }

        assertEquals(inside.canonicalFile, resolveTrustedLocalImageFile(inside.toURI().toString(), root))
        assertEquals(inside.canonicalFile, resolveTrustedLocalImageFile(inside.absolutePath, root))
        assertNull(resolveTrustedLocalImageFile(outside.toURI().toString(), root))
        assertNull(resolveTrustedLocalImageFile(outside.absolutePath, root))
    }

    @Test
    fun buildsSafeSavedImageDisplayName() {
        assertEquals(
            "pocket300_t1234_p3_1700000000.webp",
            buildSavedImageDisplayName(threadId = 1234, index = 2, extension = "WEBP!", timestampMillis = 1700000000L),
        )
    }

    @Test
    fun formatsSharePayloadWithOptionalTitle() {
        assertEquals(
            "标题\nhttps://bbs.yamibo.com/thread-1-1-1.html",
            formatSharePayload(" 标题 ", "https://bbs.yamibo.com/thread-1-1-1.html"),
        )
        assertEquals(
            "https://bbs.yamibo.com/thread-1-1-1.html",
            formatSharePayload("", "https://bbs.yamibo.com/thread-1-1-1.html"),
        )
    }
}
