package com.yamibo.pocket300.ui

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class PostHtmlRendererTest {
    @Test
    fun splitsReaderParagraphsWithoutLosingLinks() {
        val link = LinkAnnotation.Url("https://bbs.yamibo.com/")
        val text = buildAnnotatedString {
            append("First\n\n")
            pushLink(link)
            append("Linked")
            pop()
            append("\nLast")
        }

        val paragraphs = text.readerParagraphs()

        assertEquals(listOf("First", "Linked", "Last"), paragraphs.map { it.text })
        assertEquals(link, paragraphs[1].getLinkAnnotations(0, paragraphs[1].length).single().item)
    }

    @Test
    fun resolvesDownloadedImageByNormalizedRemoteUrl() {
        val remote = "https://bbs.yamibo.com/data/attachment/forum/example.jpg"
        val local = "file:/downloads/100/200/image-0001.bin"

        assertEquals(
            local,
            resolvePostImageSource(
                "/data/attachment/forum/example.jpg",
                mapOf(remote to local),
                allowRemoteImages = true,
            ),
        )
    }

    @Test
    fun keepsRemoteImageWhenNoDownloadExists() {
        assertEquals(
            "https://example.com/image.jpg",
            resolvePostImageSource(
                "https://example.com/image.jpg",
                emptyMap(),
                allowRemoteImages = true,
            ),
        )
    }

    @Test
    fun keepsLocalImageSchemesInsteadOfPrefixingForumOrigin() {
        assertEquals(
            "file:/downloads/image.bin",
            normalizePostImageUrl("file:/downloads/image.bin"),
        )
        assertEquals(
            "content://downloads/image",
            normalizePostImageUrl("content://downloads/image"),
        )
    }

    @Test
    fun offlineRenderingNeverFallsBackToUnmappedRemoteImage() {
        assertEquals(
            null,
            resolvePostImageSource(
                source = "https://example.com/smiley.png",
                localImageUrls = emptyMap(),
                allowRemoteImages = false,
            ),
        )
        assertEquals(
            "file:/downloads/smiley.bin",
            resolvePostImageSource(
                source = "https://example.com/smiley.png",
                localImageUrls = mapOf(
                    "https://example.com/smiley.png" to "file:/downloads/smiley.bin",
                ),
                allowRemoteImages = false,
            ),
        )
    }
}
