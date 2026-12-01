package com.yamibo.pocket300.api

import com.yamibo.pocket300.data.BangumiImportCandidate
import com.yamibo.pocket300.data.buildImportedKeywords
import com.yamibo.pocket300.data.toImportCandidate
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BangumiCollectionListTest {
    @Test
    fun parsesPaginationAndNestedSubject() {
        val page = parseBangumiCollectionPage(
            """
            {
              "total": 8, "limit": 2, "offset": 4,
              "data": [
                {
                  "subject_id": 42, "subject_type": 1, "type": 3, "ep_status": 12, "vol_status": 2, "rate": 8,
                  "subject": {
                    "id": 42, "type": 1, "name": "Original", "name_cn": "中文名",
                    "short_summary": "简介", "images": {"large": null, "common": "https://lain.bgm.tv/pic.jpg"},
                    "score": 8.5, "rank": 22, "eps": 24, "volumes": 4, "date": "2024-01-02"
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        assertEquals(8, page.total)
        assertEquals(2, page.limit)
        assertEquals(4, page.offset)
        assertTrue(page.hasMore)
        assertEquals(5, page.nextOffset)
        assertEquals(
            BangumiCollectionItem(
                subjectId = 42,
                collectionType = 3,
                epStatus = 12,
                volStatus = 2,
                rate = 8,
                subject = BangumiCollectionSubject(
                    id = 42,
                    type = 1,
                    name = "Original",
                    nameCn = "中文名",
                    shortSummary = "简介",
                    coverUrl = "https://lain.bgm.tv/pic.jpg",
                    score = 8.5,
                    rank = 22,
                    totalEps = 24,
                    totalVolumes = 4,
                    date = "2024-01-02",
                ),
            ),
            page.data.single(),
        )
        assertFalse(page.copy(total = 5).hasMore)
    }

    @Test
    fun toleratesMissingAndInvalidFieldsWithoutLosingPaginationPosition() {
        val page = parseBangumiCollectionPage(
            """
            {
              "total": 12, "offset": 3,
              "data": [
                null, 17, {"subject_id": -1},
                {"subject_id": 123, "subject_type": 2, "type": 6, "ep_status": null, "vol_status": -2,
                 "rate": 999, "subject": null},
                {"subject": {"id": 456, "type": 1, "name": " Original ", "name_cn": null, "score": "bad"}}
              ]
            }
            """.trimIndent(),
        )

        assertEquals(5, page.limit)
        assertEquals(8, page.nextOffset)
        assertEquals(listOf(123, 456), page.data.map { it.subjectId })
        val (missingSubject, sparseSubject) = page.data
        assertEquals(123, missingSubject.subject.id)
        assertEquals(2, missingSubject.subject.type)
        assertNull(missingSubject.collectionType)
        assertNull(missingSubject.epStatus)
        assertNull(missingSubject.volStatus)
        assertNull(missingSubject.rate)
        assertEquals("Original", sparseSubject.subject.name)
        assertEquals("", sparseSubject.subject.nameCn)
        assertEquals("", sparseSubject.subject.shortSummary)
        assertEquals(0, sparseSubject.subject.totalEps)
        assertNull(sparseSubject.subject.score)
        assertNull(sparseSubject.subject.coverUrl)
    }

    @Test
    fun treatsNullPageFieldsAsEmptyCollection() {
        val page = parseBangumiCollectionPage("""{"total":null,"limit":null,"offset":null,"data":null}""")
        assertEquals(BangumiCollectionPage(total = 0, limit = 0, offset = 0, data = emptyList()), page)
        assertFalse(page.hasMore)
        assertNull(page.nextOffset)
    }

    @Test(expected = JSONException::class)
    fun rejectsMalformedJsonSoLoadingCanBeRetried() {
        parseBangumiCollectionPage("{")
    }

    @Test
    fun convertsPublicSubjectWithoutPersonalCollectionState() {
        val subject = parseBangumiSubjectSearchPage(
            """
            {"data":[{"id":42,"type":1,"name":"Original","name_cn":"中文名","summary":"简介",
                "images":{"large":"cover"},"rating":{"score":8.5,"rank":22},"eps":24,"volumes":4,
                "date":"2024-01-02","tags":[{"name":"Tag"}],"infobox":[{"key":"别名","value":"Alias"}]}]}
            """.trimIndent(),
        ).data.single()

        assertEquals(
            BangumiImportCandidate(
                subjectId = 42,
                subjectType = 1,
                name = "Original",
                nameCn = "中文名",
                summary = "简介",
                coverUrl = "cover",
                score = 8.5,
                rank = 22,
                totalEps = 24,
                totalVolumes = 4,
                date = "2024-01-02",
                tags = listOf("Tag"),
                aliases = listOf("Alias"),
            ),
            subject.toImportCandidate(),
        )
    }

    @Test
    fun convertsCollectionSubjectWithPersonalStatusProgressAndRating() {
        val item = parseBangumiCollectionPage(
            """
            {"data":[{"subject_id":42,"type":3,"ep_status":12,"vol_status":0,"rate":8,
                "subject":{"type":1,"name":"Original","name_cn":"中文名","short_summary":"简介",
                "images":{"large":"cover"},"score":8.5,"rank":22,"eps":24,"volumes":4,"date":"2024-01-02"}}]}
            """.trimIndent(),
        ).data.single()

        assertEquals(
            BangumiImportCandidate(
                subjectId = 42,
                subjectType = 1,
                name = "Original",
                nameCn = "中文名",
                summary = "简介",
                coverUrl = "cover",
                score = 8.5,
                rank = 22,
                totalEps = 24,
                totalVolumes = 4,
                date = "2024-01-02",
                collectionType = 3,
                epStatus = 12,
                volStatus = 0,
                userRate = 8,
            ),
            item.toImportCandidate(),
        )
    }

    @Test
    fun usesOnlyChineseNameWhenAliasesAreDisabled() {
        assertEquals(listOf("中文名"), buildImportedKeywords(" 中文名 ", "Original", listOf("Alias"), false))
    }

    @Test
    fun includesOriginalNameAndDeduplicatesAliasesIgnoringCase() {
        assertEquals(
            listOf("中文名", "Original", "Alias"),
            buildImportedKeywords("中文名", "Original", listOf("Alias ", "ALIAS", "original", " "), true),
        )
    }

    @Test
    fun fallsBackToOriginalNameWhenChineseNameIsBlank() {
        assertEquals(listOf("Original"), buildImportedKeywords(" ", "Original", listOf("Alias"), false))
        assertEquals(listOf("Original", "Alias"), buildImportedKeywords("", "Original", listOf("Alias"), true))
    }
}
