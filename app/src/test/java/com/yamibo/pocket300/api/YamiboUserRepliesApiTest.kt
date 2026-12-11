package com.yamibo.pocket300.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboUserRepliesApiTest {
    @Test
    fun parsesMobileRepliesWithPostIdForumAndPagination() {
        val html = """
            <div class="threadlist">
              <ul>
                <li>
                  <a href="forum.php?mod=redirect&amp;goto=findpost&amp;ptid=9001&amp;pid=554433">冬季新番讨论楼</a>
                  <a href="forum-45-1.html">动漫区</a>
                  <div class="xg1">这集演出太强了</div>
                  <span>2026-12-11 21:30</span>
                </li>
                <li>
                  <a href="thread-9002-1-1.html">完结撒花</a>
                  <span>昨天 18:00</span>
                </li>
              </ul>
            </div>
            <div class="pg"><a class="nxt" href="home.php?mod=space&amp;uid=12&amp;do=thread&amp;type=reply&amp;page=2">下一页</a></div>
        """.trimIndent()

        val page = parseUserRepliesPage(
            html = html,
            responseUrl = "https://bbs.yamibo.com/home.php?mod=space&uid=12&do=thread&view=me&type=reply&page=1",
            uid = 12,
            page = 1,
        )

        assertEquals(2, page.replies.size)
        assertTrue(page.pagination.hasNextPage)

        val first = page.replies[0]
        assertEquals(9001, first.threadId)
        assertEquals(554433, first.postId)
        assertEquals("冬季新番讨论楼", first.subject)
        assertEquals("动漫区", first.forumName)
        assertEquals("这集演出太强了", first.replyExcerpt)
        assertEquals("2026-12-11 21:30", first.createdAtText)

        val second = page.replies[1]
        assertEquals(9002, second.threadId)
        assertNull(second.postId)
        assertEquals("完结撒花", second.subject)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsLoginRedirectPageForUserReplies() {
        parseUserRepliesPage(
            html = "<form id=\"loginform\"></form>",
            responseUrl = "https://bbs.yamibo.com/member.php?mod=logging&action=login",
            uid = 12,
            page = 1,
        )
    }

    @Test
    fun parsesEmptyRepliesListWithoutNextPage() {
        val html = """
            <div class="threadlist">
              <ul><li class="emp">还没有相关的帖子</li></ul>
            </div>
        """.trimIndent()

        val page = parseUserRepliesPage(
            html = html,
            responseUrl = "https://bbs.yamibo.com/home.php?mod=space&uid=12&do=thread&view=me&type=reply&page=1",
            uid = 12,
            page = 1,
        )
        assertTrue(page.replies.isEmpty())
        assertFalse(page.pagination.hasNextPage)
    }

    @Test
    fun mergesDesktopTwoRowTableEntryAndPreservesDistinctRepliesWithoutPostId() {
        val html = """
            <div class="tl">
              <table>
                <tr><th><a href="thread-500-1-1.html">主楼标题</a></th><td><a href="forum-10-1.html">文学区</a></td></tr>
                <tr class="bw0_all"><td colspan="2"><a href="forum.php?mod=redirect&amp;goto=findpost&amp;ptid=500&amp;pid=8881">精彩点评内容</a> 2026-12-10 10:00</td></tr>
                <tr><th><a href="thread-600-1-1.html">无PID贴</a></th><td><div class="xg1">第一条回复</div> 2026-12-10 11:00</td></tr>
                <tr><th><a href="thread-600-1-1.html">无PID贴</a></th><td><div class="xg1">第二条回复</div> 2026-12-10 12:00</td></tr>
              </table>
            </div>
        """.trimIndent()

        val page = parseUserRepliesPage(
            html = html,
            responseUrl = "https://bbs.yamibo.com/home.php?mod=space&uid=12&do=thread&view=me&type=reply&page=1",
            uid = 12,
            page = 1,
        )
        assertEquals(3, page.replies.size)
        assertEquals(500, page.replies[0].threadId)
        assertEquals(8881, page.replies[0].postId)
        assertEquals("主楼标题", page.replies[0].subject)
        assertEquals("精彩点评内容", page.replies[0].replyExcerpt)
        assertEquals("第一条回复", page.replies[1].replyExcerpt)
        assertEquals("第二条回复", page.replies[2].replyExcerpt)
    }
}
