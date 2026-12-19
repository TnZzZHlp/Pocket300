package com.yamibo.pocket300.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class YamiboForumsApiTest {
    @Test
    fun parsesForumIndexAndSkipsInvisibleCategoryIds() {
        val result = parseForumIndex(JSONObject(FIXTURE))

        val forum = result.categories.single().forums.single()
        assertEquals(300, forum.id)
        assertEquals("动画", forum.name)
        assertEquals(12, forum.todayPostCount)
        assertEquals("动画讨论", forum.description)
    }

    @Test(expected = YamiboApiException::class)
    fun rejectsArrayWhereForumObjectIsRequired() {
        parseForumIndex(JSONObject("""{"forumlist":[[]],"catlist":[]}"""))
    }

    @Test
    fun deduplicatesCategoryAndForumIdsAcrossCategories() {
        val result = parseForumIndex(
            JSONObject(
                """
                {
                  "forumlist": [
                    {"fid":"5","name":"動漫區","posts":"10","threads":"2","todayposts":"1","description":""},
                    {"fid":"49","name":"文學區","posts":"20","threads":"4","todayposts":"2","description":""}
                  ],
                  "catlist": [
                    {"fid":"2","name":"江湖","forums":["5","5","49"]},
                    {"fid":"2","name":"重复江湖","forums":["49"]},
                    {"fid":"14","name":"庙堂","forums":["5"]}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertEquals(listOf(2, 14), result.categories.map(YamiboForumCategory::id))
        assertEquals(listOf(5, 49), result.categories[0].forums.map(YamiboForum::id))
        assertEquals(emptyList<Int>(), result.categories[1].forums.map(YamiboForum::id))
    }

    @Test
    fun duplicateCategoryDoesNotConsumeForumsBelongingToLaterValidCategory() {
        val result = parseForumIndex(
            JSONObject(
                """
                {
                  "forumlist": [
                    {"fid":"5","name":"動漫區","posts":"10","threads":"2","todayposts":"1","description":""},
                    {"fid":"49","name":"文學區","posts":"20","threads":"4","todayposts":"2","description":""},
                    {"fid":"16","name":"管理版","posts":"30","threads":"6","todayposts":"0","description":""}
                  ],
                  "catlist": [
                    {"fid":"2","name":"江湖","forums":["5"]},
                    {"fid":"2","name":"重复江湖","forums":["49"]},
                    {"fid":"14","name":"庙堂","forums":["49","16"]}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertEquals(listOf(2, 14), result.categories.map(YamiboForumCategory::id))
        assertEquals(listOf(5), result.categories[0].forums.map(YamiboForum::id))
        assertEquals(listOf(49, 16), result.categories[1].forums.map(YamiboForum::id))
    }

    @Test
    fun emptyFirstDuplicateCategoryDoesNotBlockLaterValidCategoryWithSameId() {
        val result = parseForumIndex(
            JSONObject(
                """
                {
                  "forumlist": [
                    {"fid":"5","name":"動漫區","posts":"10","threads":"2","todayposts":"1","description":""},
                    {"fid":"49","name":"文學區","posts":"20","threads":"4","todayposts":"2","description":""}
                  ],
                  "catlist": [
                    {"fid":"2","name":"江湖","forums":["999"]},
                    {"fid":"2","name":"江湖","forums":["5","49"]}
                  ]
                }
                """.trimIndent(),
            ),
        )

        val nonEmpty = result.categories.filter { it.forums.isNotEmpty() }
        assertEquals(1, nonEmpty.size)
        assertEquals(2, nonEmpty.single().id)
        assertEquals(listOf(5, 49), nonEmpty.single().forums.map(YamiboForum::id))
    }

    @Test
    fun blankNamedDuplicateCategoryOrForumDoesNotConsumeIdsOfLaterValidEntries() {
        val result = parseForumIndex(
            JSONObject(
                """
                {
                  "forumlist": [
                    {"fid":"5","name":"   ","posts":"1","threads":"1","todayposts":"0","description":""},
                    {"fid":"5","name":"動漫區","posts":"10","threads":"2","todayposts":"1","description":""}
                  ],
                  "catlist": [
                    {"fid":"2","name":"   ","forums":["5"]},
                    {"fid":"2","name":"江湖","forums":["5"]}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertEquals(1, result.categories.size)
        assertEquals(2, result.categories.single().id)
        assertEquals("江湖", result.categories.single().name)
        assertEquals(listOf(5), result.categories.single().forums.map(YamiboForum::id))
        assertEquals("動漫區", result.categories.single().forums.single().name)
    }

    private companion object {
        val FIXTURE = """
            {
              "forumlist": [{
                "fid":"300","name":"动画","posts":"99","threads":"20","todayposts":"12",
                "redirect":"","description":"动画讨论","icon":"",
                "sublist":[{"fid":"301","name":"新番","posts":"3","threads":"2","todayposts":"1","redirect":""}]
              }],
              "catlist":[{"fid":"1","name":"江湖","forums":["300","999"]}]
            }
        """.trimIndent()
    }
}
