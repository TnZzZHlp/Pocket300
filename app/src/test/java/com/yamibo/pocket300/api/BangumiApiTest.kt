package com.yamibo.pocket300.api

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BangumiApiTest {
    @Test
    fun parsesSearchResultsAndSkipsInvalidSubjects() {
        val results = parseBangumiSubjectSearch(
            """
            {"data":[
                {"id":123,"type":1,"name":"Original","name_cn":"中文名","summary":"简介",
                 "images":{"large":" ","common":"https://lain.bgm.tv/common.jpg","medium":"medium"},
                 "rating":{"score":8.2,"rank":42},"eps":18,"volumes":2,"date":"2024-02-03"},
                null, {"id":0}, {"name":"missing ID"}
            ]}
            """.trimIndent(),
        )

        assertEquals(
            BangumiSubjectSearchItem(
                id = 123,
                type = 1,
                name = "Original",
                nameCn = "中文名",
                summary = "简介",
                coverUrl = "https://lain.bgm.tv/common.jpg",
                score = 8.2,
                rank = 42,
                totalEps = 18,
                totalVolumes = 2,
                tags = emptyList(),
                aliases = emptyList(),
                date = "2024-02-03",
            ),
            results.single(),
        )
    }

    @Test
    fun parsesPlatformAndMetaTagsForSearchSubjects() {
        val results = parseBangumiSubjectSearch(
            """
            {"data":[
                {"id":456,"type":1,"name":"Yuri Novel","name_cn":"百合轻小说",
                 "platform":"小说","meta_tags":["小说","轻小说","日本","小说"],
                 "tags":[{"name":"百合","count":88},{"name":"校园","count":40}]}
            ]}
            """.trimIndent(),
        )

        val item = results.single()
        assertEquals("小说", item.platform)
        assertEquals(listOf("小说", "轻小说", "日本"), item.metaTags)
        assertEquals(listOf("百合", "校园"), item.tags)
    }

    @Test
    fun advancesSearchPaginationPastInvalidEntries() {
        val page = parseBangumiSubjectSearchPage(
            """{"total":12,"limit":4,"offset":5,"data":[{"id":123},null,{"id":0}]}""",
        )

        assertEquals(12, page.total)
        assertEquals(4, page.limit)
        assertEquals(5, page.offset)
        assertEquals(listOf(123), page.data.map { it.id })
        assertEquals(8, page.nextOffset)
        assertNull(page.copy(total = 8).nextOffset)
    }

    @Test
    fun handlesOutOfOrderSearchFieldsAndRatingFallbacks() {
        val subject = parseBangumiSubjectSearch(
            """
            {"data":[{"rating":{"rank":0},"score":7.5,"rank":"12","total_episodes":-1,"eps":"9",
              "infobox":[{"value":[{"v":" A "},{"v":"B"}],"key":"别名"},{"value":"A","key":"中文名"}],
              "images":{"grid":"grid","large":"large"},"id":"42"}]}
            """.trimIndent(),
        ).single()

        assertNull(subject.score)
        assertEquals(12, subject.rank)
        assertEquals(9, subject.totalEps)
        assertEquals("large", subject.coverUrl)
        assertEquals(listOf("A", "B"), subject.aliases)
    }

    @Test
    fun matchesCollectionParserForNumericStrings() {
        for (value in listOf("7", "7.8", "7e0", "07", "+7", " 7 ", "4294967297", "invalid")) {
            val subject = JSONObject().put("id", 1).put("rank", value).put("score", value)
            val parsed = parseBangumiSubjectSearch("""{"data":[$subject]}""").single()
            assertEquals(value, subject.rank(), parsed.rank)
            assertEquals(value, subject.score(), parsed.score)
        }
    }

    @Test
    fun rejectsDuplicateSubjectKeysAndTruncatedUnknownValues() {
        assertThrows(JSONException::class.java) { parseBangumiSubjectSearch("""{"data":[{"id":1,"id":2}]}""") }
        assertThrows(JSONException::class.java) { parseBangumiSubjectSearch("""{"unknown":[{"item":""") }
    }

    @Test
    fun doesNotAdvanceAnEmptySearchPage() {
        val page = parseBangumiSubjectSearchPage("""{"total":12,"limit":4,"offset":4,"data":[]}""")

        assertNull(page.nextOffset)
    }

    @Test
    fun parsesDetailAndKeepsTheTwelveHighestCountNonblankTags() {
        val result = parseBangumiSubjectDetail(
            """
            {
                "id":123,"type":1,"name":"Original","name_cn":"中文名","summary":"简介",
                "images":{"large":"large","common":"common","medium":"medium","grid":"grid"},
                "rating":{"score":8.6,"rank":51},"total_episodes":24,"eps":12,"volumes":3,
                "tags":[
                    {"name":"one","count":1},{"name":"ten","count":10},
                    {"name":"   ","count":100},{"name":"thirteen","count":13},
                    {"name":"two","count":2},{"name":"three","count":3},
                    {"name":"four","count":4},{"name":"five","count":5},
                    {"name":"six","count":6},{"name":"seven","count":7},
                    {"name":"eight","count":8},{"name":"nine","count":9},
                    {"name":"eleven","count":11},{"name":"twelve","count":12},null
                ]
            }
            """.trimIndent(),
        )

        assertEquals(
            BangumiSubjectDetail(
                id = 123,
                type = 1,
                name = "Original",
                nameCn = "中文名",
                summary = "简介",
                coverUrl = "large",
                score = 8.6,
                rank = 51,
                totalEps = 24,
                totalVolumes = 3,
                tags = listOf(
                    "thirteen", "twelve", "eleven", "ten", "nine", "eight",
                    "seven", "six", "five", "four", "three", "two",
                ),
                aliases = emptyList(),
            ),
            result,
        )
    }

    @Test
    fun extractsDistinctAliasesFromStringAndArrayValuesOnly() {
        val result = parseBangumiSubjectDetail(
            """
            {"id":123,"infobox":[
                {"key":"中文名","value":" 简体名 "},
                {"key":"别名","value":[{"k":"繁体","v":"繁體名"},{"v":"简体名"},{"v":" "},{"v":123},null]},
                {"key":"别名","value":"Short title"},
                {"key":"别名","value":null},
                {"key":"作者","value":"Not an alias"}
            ]}
            """.trimIndent(),
        )

        assertEquals(listOf("简体名", "繁體名", "Short title"), result.aliases)
    }

    @Test
    fun toleratesMissingFieldsAndFallsBackFromInvalidCountsAndImages() {
        val result = parseBangumiSubjectDetail(
            """{"id":123,"name":null,"images":{"large":null,"common":{},"grid":"grid"},
                "rating":{"score":"unknown","rank":0},"total_episodes":0,"eps":12,"volumes":-1}""",
        )

        assertEquals("", result.name)
        assertEquals("", result.summary)
        assertEquals("grid", result.coverUrl)
        assertEquals(12, result.totalEps)
        assertEquals(0, result.totalVolumes)
        assertNull(result.score)
        assertNull(result.rank)
        assertNull(parseBangumiSubjectDetail("""{"id":124,"rating":{"score":0}}""").score)
        assertEquals(emptyList<String>(), result.tags)
        assertEquals(emptyList<BangumiSubjectSearchItem>(), parseBangumiSubjectSearch("{}"))
    }

    @Test
    fun rejectsMalformedJsonAndDetailWithoutAValidId() {
        assertThrows(JSONException::class.java) { parseBangumiSubjectSearch("not JSON") }
        assertThrows(JSONException::class.java) { parseBangumiSubjectDetail("""{"id":"invalid"}""") }
    }
}
