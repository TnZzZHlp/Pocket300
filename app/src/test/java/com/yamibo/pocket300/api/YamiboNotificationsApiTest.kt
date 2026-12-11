package com.yamibo.pocket300.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboNotificationsApiTest {
    @Test
    fun parsesMobileNotificationsAndExtractsThreadAndPostTargets() {
        val variables = JSONObject(
            """
            {
              "perpage": "20",
              "count": "25",
              "list": [
                {
                  "id": "101",
                  "type": "post",
                  "new": "1",
                  "authorid": "42",
                  "author": "Alice",
                  "dateline": "1733900000",
                  "note": "<a href=\"home.php?mod=space&amp;uid=42\">Alice</a> 回复了您的帖子 <a href=\"forum.php?mod=redirect&amp;goto=findpost&amp;ptid=5001&amp;pid=998877\">百合漫推荐</a>"
                },
                {
                  "id": "102",
                  "type": "system",
                  "new": "0",
                  "authorid": "0",
                  "author": "",
                  "dateline": "昨天 12:30",
                  "note": "您获得了 <b>每日签到</b> 奖励"
                }
              ]
            }
            """.trimIndent(),
        )

        val allPage = parseMobileNotificationsPage(variables, page = 1, category = YamiboNotificationCategory.ALL)
        assertEquals(2, allPage.items.size)
        assertTrue(allPage.hasNextPage)

        val first = allPage.items[0]
        assertEquals(101, first.id)
        assertTrue(first.isUnread)
        assertEquals(42, first.author?.id)
        assertEquals("Alice", first.author?.name)
        assertEquals(YamiboNotificationTarget(threadId = 5001, postId = 998877), first.target)
        assertTrue(first.message.contains("回复了您的帖子"))

        val second = allPage.items[1]
        assertFalse(second.isUnread)
        assertNull(second.author)
        assertNull(second.target)
        assertEquals("昨天 12:30", second.datelineText)

        val postOnly = parseMobileNotificationsPage(variables, page = 1, category = YamiboNotificationCategory.POST)
        assertEquals(listOf(101), postOnly.items.map { it.id })

        val systemOnly = parseMobileNotificationsPage(variables, page = 1, category = YamiboNotificationCategory.SYSTEM)
        assertEquals(listOf(102), systemOnly.items.map { it.id })
    }

    @Test
    fun parsesHtmlFallbackNotificationsAndStaticThreadUrls() {
        val html = """
            <div class="nts">
              <dl class="cl" notice="778">
                <dd class="m avt mbn"><a href="space-uid-99.html"><img src="avatar.png" /></a></dd>
                <dt><span class="xg1 xw0">2026-12-11 20:00</span></dt>
                <dd class="ntc_body" style="font-weight: bold"><a href="space-uid-99.html">Bob</a> 点评了您的帖子 <a href="thread-6600-1-1.html">冬季新番</a></dd>
              </dl>
            </div>
        """.trimIndent()

        val page = parseHtmlNotificationsPage(html, page = 1)
        assertEquals(1, page.items.size)
        assertFalse(page.hasNextPage)
        val item = page.items.single()
        assertEquals(778, item.id)
        assertTrue(item.isUnread)
        assertEquals(99, item.author?.id)
        assertEquals("Bob", item.author?.name)
        assertEquals(YamiboNotificationTarget(threadId = 6600, postId = null), item.target)
        assertEquals("2026-12-11 20:00", item.datelineText)
    }

    @Test
    fun parsesDynamicAuthorUidAndHashPidAnchorAndValidatesHtmlPage() {
        val html = """
            <div class="nts">
              <dl class="cl" notice="889">
                <dd class="ntc_body"><a href="home.php?mod=space&amp;uid=321">Carol</a> 提到了您 <a href="forum.php?mod=viewthread&amp;tid=7001#pid445566">新帖</a></dd>
              </dl>
            </div>
            <div class="pg"><a href="home.php?mod=space&amp;do=notice&amp;page=2" class="nxt">下一页</a></div>
        """.trimIndent()

        assertTrue(isValidNotificationHtmlPage(html))
        assertFalse(isValidNotificationHtmlPage("<html><body>502 Bad Gateway</body></html>"))

        val page = parseHtmlNotificationsPage(html, page = 1)
        assertTrue(page.hasNextPage)
        val item = page.items.single()
        assertEquals(321, item.author?.id)
        assertEquals("Carol", item.author?.name)
        assertEquals(YamiboNotificationTarget(threadId = 7001, postId = 445566), item.target)
    }

    @Test
    fun parsesNoticeCountsFromDiscuzVariables() {
        val variables = JSONObject(
            """
            {
              "notice": {
                "newpush": "0",
                "newpm": "2",
                "newprompt": "5",
                "newmypost": "3"
              }
            }
            """.trimIndent(),
        )

        val counts = requireNotNull(parseNoticeCounts(variables))
        assertEquals(5, counts.unreadNotifications)
        assertEquals(2, counts.newPm)
        assertEquals(7, counts.totalUnread)
    }
}
