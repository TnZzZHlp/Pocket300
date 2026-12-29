package com.yamibo.pocket300.data

import com.yamibo.pocket300.ui.PostContentSegment
import com.yamibo.pocket300.ui.parsePostContentSegments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PostAttachmentsAndBlocksTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun sanitizesAttachmentFilenamesAndInfersMimeTypes() {
        assertEquals("novel_ch1.epub", sanitizeAttachmentFilename("../dir/novel:ch1.epub", "https://example.com/a"))
        assertEquals("archive.zip", sanitizeAttachmentFilename("", "https://example.com/files/archive.zip?token=1"))
        assertEquals("application/epub+zip", inferAttachmentMimeType("book.epub", "application/octet-stream"))
        assertEquals("application/pdf", inferAttachmentMimeType("doc.pdf", null))
        assertEquals("text/plain", inferAttachmentMimeType("notes.txt", "text/html"))
    }

    @Test
    fun validatesTrustedDownloadHostsAndHtmlErrorDetection() {
        assertTrue(isTrustedYamiboDownloadHost("https://bbs.yamibo.com/forum.php?mod=attachment&aid=1"))
        assertTrue(isTrustedYamiboDownloadHost("https://img.yamibo.com/file.zip"))
        assertFalse(isTrustedYamiboDownloadHost("http://bbs.yamibo.com/file.zip"))
        assertFalse(isTrustedYamiboDownloadHost("https://evil.example.com/file.zip"))

        assertTrue(looksLikeHtmlErrorPage("  <!DOCTYPE html><html><body>Login</body></html>".toByteArray()))
        assertFalse(looksLikeHtmlErrorPage("PK\u0003\u0004zipcontent".toByteArray()))
    }

    @Test
    fun createsUniqueFilesAtomicallyWithoutOverwritingExisting() {
        val dir = temporaryFolder.newFolder("dl")
        val f1 = createUniqueFileAtomically(dir, "book.epub")
        val f2 = createUniqueFileAtomically(dir, "book.epub")
        assertEquals("book.epub", f1.name)
        assertEquals("book_1.epub", f2.name)
        assertTrue(f1.isFile)
        assertTrue(f2.isFile)
    }

    @Test
    fun keepsOrdinaryPostContentIntactAndSkipsBlankPosts() {
        assertEquals(emptyList<PostContentSegment>(), parsePostContentSegments(" \n\t"))
        for (html in listOf("  正文\n第二行  ", "<p>正文 &amp; <b>加粗</b></p>")) {
            assertEquals(listOf(PostContentSegment.Html(html)), parsePostContentSegments(html))
        }
    }

    @Test
    fun recognizesMixedCaseSpecialBlocksAndBalancesNestedTags() {
        val nested = "<details>内层</DETAILS>尾声"
        assertEquals(
            listOf(PostContentSegment.Spoiler("剧透 预警", nested)),
            parsePostContentSegments("<DETAILS><summary>剧透&nbsp; <b>预警</b></summary>$nested</Details>"),
        )
        assertEquals(
            listOf(PostContentSegment.Locked("请 回复", requiresReply = true)),
            parsePostContentSegments("<DiV class='locked'>请\n<div>回复</div></DIV>"),
        )
    }

    @Test
    fun parsesNestedSpoilerAndLockedSegmentsAccurately() {
        val html = """
            <p>前言内容</p>
            <div class="locked">游客，如果您要查看本帖隐藏内容请回复</div>
            <div class="locked">您所在的用户组无法查看此隐藏内容</div>
            <div class="spoiler"><div>内层剧透</div>外层后续</div>
            <details><summary>剧透预警</summary><p>真相在这里</p></details>
            <p>结语</p>
        """.trimIndent()

        val segments = parsePostContentSegments(html)
        assertEquals(6, segments.size)
        assertTrue(segments[0] is PostContentSegment.Html)

        val replyLocked = segments[1] as PostContentSegment.Locked
        assertTrue(replyLocked.requiresReply)

        val permLocked = segments[2] as PostContentSegment.Locked
        assertFalse(permLocked.requiresReply)

        val nestedSpoiler = segments[3] as PostContentSegment.Spoiler
        assertTrue(nestedSpoiler.bodyHtml.contains("内层剧透"))
        assertTrue(nestedSpoiler.bodyHtml.contains("外层后续"))

        val detailsSpoiler = segments[4] as PostContentSegment.Spoiler
        assertEquals("剧透预警", detailsSpoiler.title)
        assertTrue(detailsSpoiler.bodyHtml.contains("真相在这里"))

        assertTrue(segments[5] is PostContentSegment.Html)
    }
}
