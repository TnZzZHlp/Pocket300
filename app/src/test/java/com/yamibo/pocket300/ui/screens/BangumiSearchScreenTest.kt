package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.BangumiSubjectSearchItem
import com.yamibo.pocket300.data.BangumiSubjectBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BangumiSearchScreenTest {
    @Test
    fun prioritizesPlatformThenMetaTagsThenUserTagsWithoutDuplicates() {
        val item = BangumiSubjectSearchItem(
            id = 10,
            type = 1,
            name = "Original",
            nameCn = "中文名",
            summary = "",
            coverUrl = null,
            score = 8.1,
            rank = 100,
            totalEps = 0,
            totalVolumes = 3,
            tags = listOf("漫画", "百合", "校园", "恋爱", "日常", "治愈"),
            aliases = emptyList(),
            date = "2025-01-01",
            platform = "漫画",
            metaTags = listOf("漫画", "日本", "连载"),
        )

        assertEquals(
            listOf("漫画", "日本", "连载", "百合", "校园", "恋爱"),
            bangumiSearchDisplayTags(item, maxCount = 6),
        )
        val padded = item.copy(
            platform = "  漫画  ",
            metaTags = listOf(" ", "漫画", " 连载"),
            tags = listOf("连载 ", " 百合 ", "校园"),
        )
        assertEquals(listOf("漫画", "连载", "百合"), bangumiSearchDisplayTags(padded, maxCount = 3))
        assertEquals(listOf("漫画"), bangumiSearchDisplayTags(padded, maxCount = 1))
        assertEquals(listOf("漫画", "连载", "百合", "校园"), bangumiSearchDisplayTags(padded))
    }

    @Test
    fun preservesTrackingFieldsWhenRebindingSameSubject() {
        val previous = BangumiSubjectBinding(
            subjectId = 42,
            subjectType = 1,
            name = "Old",
            nameCn = "旧名",
            coverUrl = null,
            summary = "",
            score = 7.5,
            rank = 200,
            totalEps = 10,
            totalVolumes = 2,
            tags = emptyList(),
            aliases = emptyList(),
            collectionType = 3,
            epStatus = 5,
            volStatus = 1,
            userRate = 8,
            metadataUpdatedAt = 100L,
            collectionSyncedAt = 200L,
        )
        val incomingSame = previous.copy(
            nameCn = "新名",
            collectionType = null,
            epStatus = null,
            volStatus = null,
            userRate = null,
            collectionSyncedAt = null,
        )
        val mergedSame = mergeBangumiBinding(previous, incomingSame)
        assertEquals("新名", mergedSame.nameCn)
        assertEquals(3, mergedSame.collectionType)
        assertEquals(5, mergedSame.epStatus)
        assertEquals(1, mergedSame.volStatus)
        assertEquals(8, mergedSame.userRate)
        assertEquals(200L, mergedSame.collectionSyncedAt)

        val incomingDifferent = incomingSame.copy(subjectId = 99)
        val mergedDifferent = mergeBangumiBinding(previous, incomingDifferent)
        assertEquals(99, mergedDifferent.subjectId)
        assertNull(mergedDifferent.collectionType)
        assertNull(mergedDifferent.epStatus)
    }
}
