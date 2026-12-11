package com.yamibo.pocket300.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YamiboQuoteReplyTest {
    @Test
    fun parsesDiscuzQuoteHiddenInputsPreservingApostrophesAndSinglePassEntities() {
        val html = """
            <form method="post" id="postform" action="forum.php?mod=post&action=reply">
              <input type="hidden" name="reppid" value="98765" />
              <input type="hidden" value="98766" name="reppost" />
              <input type="hidden" name="noticeauthor" value="q|42|Alice" />
              <input type="hidden" name="noticetrimstr" value="[quote]Alice's &amp;lt;tag&amp;gt;[/quote]" />
              <input type="hidden" name="noticeauthormsg" value="Alice's reply" />
            </form>
        """.trimIndent()

        val metadata = parseDiscuzQuoteMetadata(html, postId = 98765)
        assertEquals("98765", metadata.repPid)
        assertEquals("98766", metadata.repPost)
        assertEquals("q|42|Alice", metadata.noticeAuthor)
        assertEquals("Alice's reply", metadata.noticeAuthorMsg)
        assertEquals("[quote]Alice's &lt;tag&gt;[/quote]", metadata.noticeTrimStr)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsMismatchedRepPidInQuoteForm() {
        val html = """
            <form method="post" id="postform" action="forum.php?mod=post&action=reply">
              <input type="hidden" name="reppid" value="11111" />
              <input type="hidden" name="noticeauthor" value="q|42|Alice" />
            </form>
        """.trimIndent()

        parseDiscuzQuoteMetadata(html, postId = 98765)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsErrorPageWithoutReplyForm() {
        parseDiscuzQuoteMetadata("<html><body>请先登录</body></html>", postId = 98765)
    }

    @Test
    fun buildsQuoteReplyParametersAndForm() {
        val input = ReplyToThreadInput(
            forumId = 45,
            threadId = 1234,
            message = "同意！",
            quotePostId = 98765,
        )
        val params = replyToThreadParameters(input)
        assertEquals("98765", params["repquote"])
        assertEquals("sendreply", params["module"])

        val form = replyToThreadForm(
            formHash = "hash123",
            message = "同意！",
            quote = DiscuzQuoteMetadata(
                repPid = "98765",
                repPost = "98766",
                noticeAuthor = "q|42|Alice",
                noticeTrimStr = "[quote]test[/quote]",
                noticeAuthorMsg = "test",
            ),
        )
        assertEquals("98765", form["reppid"])
        assertEquals("98766", form["reppost"])
        assertEquals("q|42|Alice", form["noticeauthor"])
        assertEquals("[quote]test[/quote]", form["noticetrimstr"])
        assertEquals("test", form["noticeauthormsg"])

        val normalParams = replyToThreadParameters(input.copy(quotePostId = null))
        assertNull(normalParams["repquote"])
    }
}
