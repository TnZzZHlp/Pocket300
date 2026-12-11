package com.yamibo.pocket300.api

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YamiboThreadsApiTest {
    @Test
    fun parsesStickyThreadAndPagination() {
        val page = parseForumThreads(JSONObject(FIXTURE))
        assertEquals("动画", page.forum.name)
        assertTrue(page.pagination.hasNextPage)
        assertEquals("动画", page.threadTypes.single().name)
        val thread = page.threads.single()
        assertEquals(1000, thread.id)
        assertEquals("alice", thread.author.name)
        assertEquals(42, thread.author.id)
        assertEquals(2, thread.stickyLevel)
        assertEquals("动画", thread.typeName)
        assertEquals("发布时间", thread.createdAtText)
        assertEquals(4, thread.replyCount)
    }

    @Test fun toleratesMissingAnonymousAndInvalidAuthorIds() {
        listOf(null, "0", "-1", "invalid").forEach { id ->
            val fixture = JSONObject(FIXTURE)
            fixture.getJSONArray("forum_threadlist").getJSONObject(0).put("authorid", id)
            assertNull(parseForumThreads(fixture).threads.single().author.id)
        }
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsInvalidPagination() {
        val fixture = JSONObject(FIXTURE).put("page", "0")
        parseForumThreads(fixture)
    }

    @Test
    fun buildsParametersForEveryForumSort() {
        val expectedSortParameters = mapOf(
            YamiboForumThreadSort.LATEST_REPLY to mapOf(
                "filter" to "lastpost",
                "orderby" to "lastpost",
            ),
            YamiboForumThreadSort.POPULAR to mapOf("filter" to "heat", "orderby" to "heats"),
            YamiboForumThreadSort.DIGEST to mapOf(
                "filter" to "digest",
                "orderby" to "heats",
                "digest" to "1",
            ),
            YamiboForumThreadSort.NEWEST to mapOf("filter" to "dateline", "orderby" to "dateline"),
        )
        assertEquals(expectedSortParameters.keys, YamiboForumThreadSort.entries.toSet())

        expectedSortParameters.forEach { (sort, sortParameters) ->
            val parameters = buildForumThreadsParameters(
                GetForumThreadsInput(forumId = 5, page = 2, pageSize = 50, typeId = 4, sort = sort)
            )

            assertEquals("5", parameters["fid"])
            assertEquals("forumdisplay", parameters["module"])
            assertEquals("2", parameters["page"])
            assertEquals("50", parameters["tpp"])
            assertEquals("4", parameters["typeid"])
            assertEquals(sortParameters, parameters.filterKeys { it in setOf("filter", "orderby", "digest") })
        }
    }

    @Test
    fun stopsPaginationWhenFilteredPageIsEmpty() {
        val fixture = JSONObject(FIXTURE).put("forum_threadlist", JSONArray())

        val page = parseForumThreads(fixture, hasUnknownTotal = true)

        assertFalse(page.pagination.hasNextPage)
    }

    @Test
    fun parsesUserThreadsMobilePageWithPaginationAndDeduplication() {
        val html = """
            <div class="threadlist">
              <ul>
                <li>
                  <a href="forum.php?mod=viewthread&amp;tid=12345&amp;mobile=2">
                    第一篇主题<span class="num">28</span>
                  </a>
                  <a href="forum-6-1.html">動漫區</a>
                  <span>2026-11-20 18:30</span>
                </li>
                <li>
                  <a href="thread-12345-1-1.html">重复主题应去重</a>
                </li>
                <li>
                  <a href="thread-67890-1-1.html">第二篇主题</a>
                  <span>回复 5 / 320</span>
                  <span>3 天前</span>
                </li>
              </ul>
              <div class="pg"><a class="nxt" href="home.php?mod=space&amp;uid=42&amp;do=thread&amp;page=2">下一页</a></div>
            </div>
        """.trimIndent()

        val page = parseUserThreadsPage(
            html = html,
            responseUrl = "$YAMIBO_ORIGIN/home.php?mod=space&uid=42&do=thread&page=1",
            uid = 42,
            page = 1,
        )

        assertEquals(42, page.uid)
        assertTrue(page.pagination.hasNextPage)
        assertEquals(2, page.threads.size)

        assertEquals(12345, page.threads[0].id)
        assertEquals("第一篇主题", page.threads[0].subject)
        assertEquals("動漫區", page.threads[0].forumName)
        assertEquals(28, page.threads[0].replyCount)
        assertEquals("2026-11-20 18:30", page.threads[0].createdAtText)

        assertEquals(67890, page.threads[1].id)
        assertEquals("第二篇主题", page.threads[1].subject)
        assertEquals(5, page.threads[1].replyCount)
        assertEquals(320, page.threads[1].viewCount)
        assertEquals("3 天前", page.threads[1].createdAtText)
    }

    @Test
    fun returnsEmptyUserThreadsPageWithoutNextPage() {
        val html = """<div class="threadlist"><ul><li>还没有相关的帖子</li></ul></div>"""
        val page = parseUserThreadsPage(
            html = html,
            responseUrl = "$YAMIBO_ORIGIN/home.php?mod=space&uid=42&do=thread&page=1",
            uid = 42,
            page = 1,
        )
        assertTrue(page.threads.isEmpty())
        assertFalse(page.pagination.hasNextPage)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsLoginRedirectWhenParsingUserThreads() {
        parseUserThreadsPage(
            html = "<form id='loginform'></form>",
            responseUrl = "$YAMIBO_ORIGIN/member.php?mod=logging&action=login",
            uid = 42,
            page = 1,
        )
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsMismatchedUidRedirectWhenParsingUserThreads() {
        parseUserThreadsPage(
            html = """<ul><li><a href="thread-1-1-1.html">他人主题</a></li></ul>""",
            responseUrl = "$YAMIBO_ORIGIN/home.php?mod=space&uid=999&do=thread",
            uid = 42,
            page = 1,
        )
    }

    private companion object {
        val FIXTURE = """
          {
            "page":"1","tpp":"20","reward_unit":"积分",
            "forum":{"fid":"300","name":"动画","autoclose":"0","description":"","password":"0","icon":"","fup":"0","posts":"100","rules":"","threadcount":"41","picstyle":"1"},
            "group":{"groupid":"7","grouptitle":"游客"},
            "groupiconid":null,
            "threadtypes":{"types":{"1":"动画"},"icons":{"1":""}},
            "sublist":[],
            "forum_threadlist":[{
              "author":"alice","authorid":"42","dbdateline":"10","dateline":"发布时间","digest":"0","message":"摘要","attachment":"1",
              "tid":"1000","attachmentImageNumber":"2","recommend":"1","rushreply":"0","dblastpost":"11","lastpost":"回复时间","lastposter":"bob",
              "price":"0","readperm":"0","recommend_add":"3","replies":"4","replycredit":"0","special":"1","displayorder":"2","subject":"主题",
              "typeid":"1","views":"12","reply":[],
              "attachmentImagePreviewList":[[],{"attachment":"2026/07/a b.jpg","remote":"0","width":"100","height":"0","filename":"a b.jpg","filesize":"20","aid":"9"}]
            }]
          }
        """.trimIndent()
    }
}
