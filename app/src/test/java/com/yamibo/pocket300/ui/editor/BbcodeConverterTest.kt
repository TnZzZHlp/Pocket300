package com.yamibo.pocket300.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BbcodeConverterTest {
    @Test
    fun roundTripsNestedFormatting() {
        val code = "[b]粗体 [i]斜体 [u]下划线 [s]删除线[/s][/u][/i][/b]"
        assertEquals(code, roundTrip(code))
    }

    @Test
    fun normalizesColorAndSizeFromEditorHtml() {
        val html = """<font color="#FA0" size="7">甲</font><span style="color: rgb(3, 128, 255);font-size:13px">乙</span>"""
        val expected = "[color=#ffaa00][size=7]甲[/size][/color][color=#0380ff][size=2]乙[/size][/color]"
        assertEquals(expected, BbcodeConverter.htmlToBbcode(html))
        assertEquals(expected, roundTrip(expected))
    }

    @Test
    fun roundTripsQuoteAndAlignment() {
        val code = "[align=center][quote][b]引用[/b][/quote][/align]"
        assertEquals(code, roundTrip(code))
        assertEquals("[align=right]靠右[/align]", BbcodeConverter.htmlToBbcode("""<div style="text-align:right">靠右</div>"""))
    }

    @Test
    fun roundTripsNestedOrderedAndUnorderedLists() {
        val code = "[list=1][*]第一项[list][*]子项[/list][*]第二项[/list]"
        assertEquals("<ol><li>第一项<ul><li>子项</li></ul></li><li>第二项</li></ol>", BbcodeConverter.bbcodeToHtml(code))
        assertEquals(code, roundTrip(code))
    }

    @Test
    fun roundTripsLinksAndImagesWithEscapedParameters() {
        val url = "https://example.com/?a=1&b=2"
        val code = "[url=$url]链接[/url][img]$url[/img]"
        assertEquals(
            """<a href="https://example.com/?a=1&amp;b=2">链接</a><img src="https://example.com/?a=1&amp;b=2">""",
            BbcodeConverter.bbcodeToHtml(code),
        )
        assertEquals(code, roundTrip(code))
    }

    @Test
    fun previewsSmiliesAndUploadedAttachmentsWithoutLosingTheirTokens() {
        val code = "{:1_1019:}[attach]123[/attach]"
        val html = BbcodeConverter.bbcodeToHtml(
            code,
            smileyUrlByCode = mapOf("{:1_1019:}" to "https://bbs.yamibo.com/static/image/smiley/default/shutup.gif"),
            attachmentUrlById = mapOf(123 to "https://bbs.yamibo.com/data/attachment/forum/example.jpg"),
        )
        assertTrue(html.contains("""class="smiley" data-smiley="{:1_1019:}""""))
        assertTrue(html.contains("""class="attachment" data-aid="123""""))
        assertEquals(code, BbcodeConverter.htmlToBbcode(html))
        assertEquals(code, roundTrip(code))
    }

    @Test
    fun roundTripsPrivateAttachmentPreviewWithoutLeakingItsUrlIntoSource() {
        val name = "bd323a67-f10e-4ded-ad74-929b152788f1.jpg"
        val path = "/attachment-previews/$name"
        val preview = "$REPLY_EDITOR_ORIGIN$path"
        val code = "[attach]123[/attach]"
        val html = BbcodeConverter.bbcodeToHtml(code, attachmentUrlById = mapOf(123 to preview))
        assertEquals(name, replyAttachmentPreviewName(path))
        assertTrue(html.contains("src=\"$preview\""))
        assertEquals(code, BbcodeConverter.htmlToBbcode(html))
    }

    @Test
    fun extractsDistinctPositiveAttachmentsButNotInsideCode() {
        val code = "[attach]9[/attach][quote][ATTACH] 3 [/ATTACH][/quote][attach]9[/attach]" +
            "[attach]0[/attach][attach]-7[/attach][attach]99999999999[/attach][code][attach]4[/attach][/code]"
        assertEquals(listOf(9, 3), BbcodeConverter.extractAttachmentIds(code))
    }

    @Test
    fun extractsMixedAttachmentTagsInOrderOutsideArgumentsAndRawText() {
        val code = "[url=[attach]1[/attach][/url][img][attach]2[/attach][/img]" +
            "[ATTACHIMG] 7 [/attachimg][attach]3[/attach][attach]7[/attach]"
        assertEquals(listOf(7, 3), BbcodeConverter.extractAttachmentIds(code))
    }

    @Test
    fun keepsEscapingAndImplicitLinksInsideInlineFormatting() {
        val code = "[url][B]https://bbs.yamibo.com/path?a=1&b=2[/b][/url]"
        val url = "https://bbs.yamibo.com/path?a=1&amp;b=2"
        assertEquals("<a href=\"$url\"><b>$url</b></a>", BbcodeConverter.bbcodeToHtml(code))
    }

    @Test
    fun preservesLiteralUnclosedListAroundMatchedFormatting() {
        val code = "[LIST=1][*][b]one[/b][*]two"
        assertEquals("[LIST=1][*]<b>one</b>[*]two", BbcodeConverter.bbcodeToHtml(code))
    }

    @Test
    fun keepsCodeLiteralAndDecodesEntitiesOnce() {
        val code = "[code]\n[b]<tag>&amp;\n  甲[/b][/code]"
        assertEquals("<pre><code>\n[b]&lt;tag&gt;&amp;amp;\n  甲[/b]</code></pre>", BbcodeConverter.bbcodeToHtml(code))
        assertEquals(code, roundTrip(code))
    }

    @Test
    fun keepsPlainLineBreaksAndIgnoresEmptyFormatting() {
        assertEquals("甲\n\n乙", BbcodeConverter.htmlToBbcode("甲<div><br></div><div>乙<b></b></div>"))
        assertEquals("", BbcodeConverter.htmlToBbcode("<blockquote><br></blockquote>"))
        assertEquals("甲\n\n乙", roundTrip("甲\n\n乙"))
    }

    @Test
    fun escapesSourceTextAndDoesNotCreateUnsafeLinks() {
        val html = BbcodeConverter.bbcodeToHtml("<em>文字</em>[url=file:///example]链接[/url][b]未关闭")
        assertEquals("&lt;em&gt;文字&lt;/em&gt;链接[b]未关闭", html)
        assertFalse(html.contains("href"))
        assertEquals("正文", BbcodeConverter.htmlToBbcode("<script>discard</script><style>discard</style>正文"))
    }

    @Test
    fun stripsZeroWidthPlaceholderAndMapsCssKeywordFontSizes() {
        assertEquals("", BbcodeConverter.htmlToBbcode("<font size=\"5\">\u200B</font>"))
        assertEquals("[size=5]大号字[/size]", BbcodeConverter.htmlToBbcode("<font size=\"5\">\u200B大号字</font>"))
        assertEquals("[size=5]关键词[/size]", BbcodeConverter.htmlToBbcode("<span style=\"font-size: x-large\">关键词</span>"))
    }

    @Test
    fun convertsPastedAutoLinkedHtmlIntoBbcodeUrls() {
        val singleUrlHtml = """<a href="https://bbs.yamibo.com/thread-123-1-1.html">https://bbs.yamibo.com/thread-123-1-1.html</a>"""
        assertEquals(
            "[url=https://bbs.yamibo.com/thread-123-1-1.html]https://bbs.yamibo.com/thread-123-1-1.html[/url]",
            BbcodeConverter.htmlToBbcode(singleUrlHtml),
        )

        val mixedHtml = """推荐看 <a href="https://bbs.yamibo.com/thread-123-1-1.html">https://bbs.yamibo.com/thread-123-1-1.html</a>。<br>以及<a href="https://example.com/?a=1&amp;b=2">点击这里</a>"""
        assertEquals(
            "推荐看 [url=https://bbs.yamibo.com/thread-123-1-1.html]https://bbs.yamibo.com/thread-123-1-1.html[/url]。\n以及[url=https://example.com/?a=1&b=2]点击这里[/url]",
            BbcodeConverter.htmlToBbcode(mixedHtml),
        )
    }

    private fun roundTrip(code: String): String = BbcodeConverter.htmlToBbcode(BbcodeConverter.bbcodeToHtml(code))
}
