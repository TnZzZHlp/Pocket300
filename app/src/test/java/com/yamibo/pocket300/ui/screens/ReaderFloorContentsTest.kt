package com.yamibo.pocket300.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderFloorContentsTest {
    @Test
    fun joinsInlineTextAndCollapsesBlockImageAndWhitespaceSeparators() {
        val html = " \t<p>第<b title='1 > 0'>一</b>章</p><div>正文<BR/>\n\t下一行" +
            "<img src=\"a>b\">\uFFFC&nbsp;结束</div> "

        assertEquals("第一章 正文 下一行 结束", floorContentsPreview(html))
        assertEquals("", floorContentsPreview("<br><img src='x'>\uFFFC&nbsp;"))
    }

    @Test
    fun skipsHiddenBlocksAndCommentsWithoutExposingTheirMarkup() {
        val html = "a<!-- <b>hidden</b> --><sCrIpT type='text/javascript'>a < b</SCRIPT>" +
            "b<style>p { color: red }</style><noscript>fallback</noscript>c<script>unfinished"

        assertEquals("abc", floorContentsPreview(html))
    }

    @Test
    fun decodesEscapedEntitiesAsTextWithoutTreatingThemAsTags() {
        val html = "1 < 2 &amp;amp; &amp;lt;b&amp;gt;&#32;&#x20000;&nbsp; &unknown;"

        assertEquals("1 < 2 & <b> 𠀀 &unknown;", floorContentsPreview(html))
    }

    @Test
    fun limitsCollapsedTextRatherThanEncodedInputAndKeepsSurrogatePairsIntact() {
        val prefix = "&amp;<b></b>".repeat(118)

        assertEquals("&".repeat(118) + " X", floorContentsPreview(prefix + "  <br>&nbsp;XYZ"))
        assertEquals("&".repeat(118) + "𠀀", floorContentsPreview(prefix + "&#x20000;tail"))
        assertEquals("&".repeat(118) + "X", floorContentsPreview(prefix + "X𠀀tail"))
    }

    @Test
    fun retainsRawInputLimitForMarkupHeavyPosts() {
        assertEquals("", floorContentsPreview("<br>".repeat(1000) + "outside the preview"))
    }
}
