package com.yamibo.pocket300.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboEditPostTest {
    @Test
    fun parsesEditablePostFormFromDiscuzHtml() {
        val html = """
            <form id="postform" method="post" action="forum.php?mod=post&action=edit&editsubmit=yes">
              <input type="hidden" name="formhash" value="hash_edit_1" />
              <input type="hidden" name="posttime" value="1733900123" />
              <select name="typeid"><option value="1">杂谈</option><option value="9" selected="selected">推荐</option></select>
              <input type="text" name="subject" value="Alice's &amp;lt;主题&amp;gt;" />
              <textarea name="message">[b]原帖正文[/b] &amp; 补充</textarea>
            </form>
        """.trimIndent()

        val form = parseEditablePostForm(
            html = html,
            responseUrl = "https://bbs.yamibo.com/forum.php?mod=post&action=edit&fid=45&tid=100&pid=200",
            forumId = 45,
            threadId = 100,
            postId = 200,
            isOriginalPost = true,
        )
        assertEquals("hash_edit_1", form.formHash)
        assertEquals("1733900123", form.postTime)
        assertEquals("Alice's &lt;主题&gt;", form.subject)
        assertEquals("[b]原帖正文[/b] & 补充", form.message)
        assertEquals(9, form.typeId)
        assertTrue(form.isOriginalPost)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsNoPermissionEditPage() {
        val html = """<div class="alert_error">抱歉，您无权编辑此帖子</div>"""
        parseEditablePostForm(
            html = html,
            responseUrl = "https://bbs.yamibo.com/forum.php?mod=post&action=edit",
            forumId = 45,
            threadId = 100,
            postId = 200,
            isOriginalPost = false,
        )
    }

    @Test
    fun buildsEditPostFormAndValidatesRedirectSuccess() {
        val form = buildEditPostForm(
            EditPostInput(
                forumId = 45,
                threadId = 100,
                postId = 200,
                formHash = "hash1",
                postTime = "1733900123",
                isOriginalPost = true,
                subject = "新标题",
                message = "新正文",
                attachmentIds = listOf(55),
            ),
        )
        assertEquals("hash1", form["formhash"])
        assertEquals("true", form["editsubmit"])
        assertEquals("新标题", form["subject"])
        assertEquals("新正文", form["message"])
        assertEquals("", form["attachnew[55][description]"])

        validateEditPostResponse(
            html = "<html><body>ok</body></html>",
            responseUrl = "https://bbs.yamibo.com/thread-100-1-1.html",
            threadId = 100,
        )
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsUnredirectedEditFormUrlContainingTid() {
        validateEditPostResponse(
            html = "<form id=\"postform\"></form>",
            responseUrl = "https://bbs.yamibo.com/forum.php?mod=post&action=edit&editsubmit=yes&fid=45&tid=100&pid=200",
            threadId = 100,
        )
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsEditResponseWithErrorDiv() {
        validateEditPostResponse(
            html = """<div id="messagetext">您的帖子内容太短</div>""",
            responseUrl = "https://bbs.yamibo.com/forum.php?mod=post&action=edit",
            threadId = 100,
        )
    }
}
