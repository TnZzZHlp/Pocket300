package com.yamibo.pocket300.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Test

class PostHtmlRendererTest {
    @Test
    fun plainTextTrimsOnlyOuterWhitespaceForUnmarkedText() {
        assertEquals("", plainText(""))
        assertEquals("", plainText(" \n\t "))
        assertEquals("甲  乙\n　丙", plainText(" \t甲  乙\n　丙\n"))
    }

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
    fun convertsRichTextAndLinkDecorationToComposeSpanStyle() {
        val color = Color(0xff123456)
        val style = PostTextFormat(bold = true, italic = true, strike = true).spanStyle(color, linked = true)

        assertEquals(color, style.color)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(FontStyle.Italic, style.fontStyle)
        assertEquals(TextDecoration.Underline + TextDecoration.LineThrough, style.textDecoration)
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

    @Test
    fun stripsStyleScriptNoscriptAndCommentsFromPostHtml() {
        val raw = """
            <p>正文内容</p>
            <!-- hidden comment -->
            <style type="text/css">
            .a_pr { display: none; }
            body { color: #333; }
            </style>
            <script>alert('x')</script>
            <noscript>fallback</noscript>
            <style>.unclosed { font-size: 12px;
        """.trimIndent()

        assertEquals("<p>正文内容</p>", sanitizePostHtml(raw).trim())
    }

    @Test
    fun limitsDecodingToTwoPassesWhenEntitiesFormAcrossBoundaries() {
        assertEquals("&lt; A", decodePostHtmlEntities("&amp;amp;lt; &#&#54;5;"))
    }

    @Test
    fun decodesSingleAndDoubleEscapedHtmlEntities() {
        assertEquals(
            "“你好” & '世界' — 测试… <tag>",
            decodePostHtmlEntities("&ldquo;你好&rdquo; &amp;amp; &#39;世界&#x27; &amp;mdash; 测试&hellip; &lt;tag&gt;"),
        )
        assertEquals(
            "空格 与 缩进\u3000结束",
            decodePostHtmlEntities("空格&nbsp;与&amp;nbsp;缩进&emsp;结束"),
        )
        assertEquals(
            "https://bbs.yamibo.com/forum.php?mod=redirect&goto=findpost&pid=1",
            decodePostHtmlEntities("https://bbs.yamibo.com/forum.php?mod=redirect&amp;goto=findpost&amp;pid=1"),
        )
    }

    @Test
    fun preservesBareNewlinesAndLeadingIndentInPostHtml() {
        val raw = "    第一段\r\n    第二段\r\n\r\n　　第三段"

        assertEquals(
            "&nbsp;&nbsp;&nbsp;&nbsp;第一段<br />&nbsp;&nbsp;&nbsp;&nbsp;第二段<br /><br />　　第三段",
            normalizePostHtmlForParsing(raw),
        )
    }

    @Test
    fun avoidsDoublingDiscuzBrNewlinesWhileKeepingExtraBlankLines() {
        val raw = "第一段<br />\r\n第二段<br />\r\n\r\n第三段"

        assertEquals(
            "第一段<br />第二段<br /><br />第三段",
            normalizePostHtmlForParsing(raw),
        )
    }

    @Test
    fun keepsHtmlTagAttributeNewlinesAndSeparatesTableRowsAndHr() {
        val raw = "<img\nsrc=\"a.jpg\" /><table><tr><td>甲</td><td>乙</td></tr>\n<tr><td>丙</td></tr></table><hr class=\"l\" />丁"

        assertEquals(
            "<img\nsrc=\"a.jpg\" /><table><tr><td>甲</td> <td>乙</td> </tr><br /><tr><td>丙</td> </tr><br /></table><br />丁",
            normalizePostHtmlForParsing(raw),
        )
    }

    @Test
    fun trimsOnlyLeadingBlankLinesWhilePreservingParagraphIndent() {
        assertEquals("　　第一段\n　　第二段", trimLeadingBlankLines("\n  \n　　第一段\n　　第二段"))
        assertEquals("    缩进文本", trimLeadingBlankLines("\n    缩进文本"))
        assertEquals("", trimLeadingBlankLines(" \n\t\n  "))
    }

    @Test
    fun readerParagraphBlocksPreservesBlankLinesAndCapsExcessiveGaps() {
        val text = buildAnnotatedString {
            append("　　第一段\n　　第二段\n\n　　场景切换\n   \n\n\n\n　　尾声")
        }

        val blocks = text.readerParagraphBlocks()

        assertEquals(
            listOf("　　第一段", "　　第二段", "　　场景切换", "　　尾声"),
            blocks.map { it.text.text },
        )
        assertEquals(listOf(0, 0, 1, 2), blocks.map { it.blankLinesBefore })
    }
}
