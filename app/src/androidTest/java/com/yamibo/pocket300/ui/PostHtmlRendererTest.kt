package com.yamibo.pocket300.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PostHtmlRendererTest {
    @Test
    fun plainTextStillParsesTagsAndStandaloneEntities() {
        assertEquals("正文", plainText("<b>正文</b>"))
        assertEquals("甲 & 乙", plainText("甲 &amp; 乙"))
    }

    @Test
    fun separatesQuotedTextFromSurroundingParagraphs() {
        val parts = parsePostHtml("<p>正文</p><blockquote>引用</blockquote><p>后文</p>")
            .filterIsInstance<PostHtmlPart.Text>()
        assertFalse(parts.first { "正文" in it.value }.quoted)
        assertTrue(parts.first { "引用" in it.value }.quoted)
        assertFalse(parts.first { "后文" in it.value }.quoted)
    }

    @Test
    fun preservesLinksAndImageSourcesInsideQuotes() {
        val parts = parsePostHtml(
            """<blockquote><a href="https://bbs.yamibo.com/forum.php?mod=viewthread&amp;tid=12">链接</a><img src="https://bbs.yamibo.com/example.jpg"></blockquote>""",
        )
        val link = parts.filterIsInstance<PostHtmlPart.Text>().first { it.url != null }
        assertEquals("https://bbs.yamibo.com/forum.php?mod=viewthread&tid=12", link.url)
        assertTrue(link.quoted)
        val image = parts.filterIsInstance<PostHtmlPart.Image>().single()
        assertEquals("https://bbs.yamibo.com/example.jpg", image.url)
        assertTrue(image.quoted)
    }

    @Test
    fun preservesOverlappingStyleSpansWithoutLeakingIntoPlainText() {
        val parts = parsePostHtml(
            """甲<b>乙<i><u><s><font color="#123456">丙</font></s></u></i>丁</b>戊""",
        ).filterIsInstance<PostHtmlPart.Text>()

        assertEquals(listOf("甲", "乙", "丙", "丁", "戊"), parts.map { it.value })
        assertEquals(
            listOf(
                PostTextFormat(),
                PostTextFormat(bold = true),
                PostTextFormat(bold = true, italic = true, underline = true, strike = true, color = 0xff123456.toInt()),
                PostTextFormat(bold = true),
                PostTextFormat(),
            ),
            parts.map { it.format },
        )
    }

    @Test
    fun adjacentNormalLinksDoNotInheritQuoteFormatting() {
        val parts = parsePostHtml(
            """<blockquote>引用</blockquote><a href="https://bbs.yamibo.com/">正文链接</a>""",
        )
        assertFalse(parts.filterIsInstance<PostHtmlPart.Text>().single { it.url != null }.quoted)
    }

    @Test
    fun preservesBareNewlinesAndLeadingIndentationInNovelPosts() {
        val html = "　　第一段正文。\r\n    第二段正文。\r\n\r\n　　第三段场景切换。"
        val text = parsePostHtml(html)
            .filterIsInstance<PostHtmlPart.Text>()
            .joinToString("") { it.value }

        assertEquals(
            "　　第一段正文。\n\u00A0\u00A0\u00A0\u00A0第二段正文。\n\n　　第三段场景切换。",
            text,
        )
    }

    @Test
    fun preservesLineBreaksAroundInlineSmileyImages() {
        val html = """第一段<img src="https://bbs.yamibo.com/static/image/smiley/default/smile.gif" /><br />第二段<br /><img src="https://bbs.yamibo.com/static/image/smiley/default/smile.gif" />第三段"""
        val parts = parsePostHtml(html)

        assertEquals(5, parts.size)
        assertEquals("第一段", (parts[0] as PostHtmlPart.Text).value)
        assertTrue(parts[1] is PostHtmlPart.Image)
        assertEquals("\n第二段\n", (parts[2] as PostHtmlPart.Text).value)
        assertTrue(parts[3] is PostHtmlPart.Image)
        assertEquals("第三段", (parts[4] as PostHtmlPart.Text).value)
    }

    @Test
    fun preservesDiscuzBrAndBlankLinesWithoutCollapsingIntoSingleParagraph() {
        val html = "　　第一段<br />\r\n　　第二段<br />\r\n<br />\r\n　　第三段"
        val text = parsePostHtml(html)
            .filterIsInstance<PostHtmlPart.Text>()
            .joinToString("") { it.value }

        assertEquals("　　第一段\n　　第二段\n\n　　第三段", text)
    }

    @Test
    fun separatesTableRowsAndHorizontalRulesIntoDistinctLines() {
        val html = "<table><tr><td>第一行</td></tr><tr><td>第二行</td></tr></table><hr />第三行"
        val text = parsePostHtml(html)
            .filterIsInstance<PostHtmlPart.Text>()
            .joinToString("") { it.value }

        assertTrue("Expected distinct lines, got: $text", text.lines().map(String::trim).filter(String::isNotEmpty) == listOf("第一行", "第二行", "第三行"))
    }
}
