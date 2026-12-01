package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.CustomListOverviewSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListScreenTest {
    @Test
    fun resolvesSyncTimeBadgesAcrossTimeRanges() {
        val now = 10_000_000_000L
        assertEquals(SyncTimeBadge.Never, resolveSyncTimeBadge(null, now))
        assertEquals(SyncTimeBadge.Never, resolveSyncTimeBadge(0L, now))
        assertEquals(SyncTimeBadge.JustNow, resolveSyncTimeBadge(now - 30_000L, now))
        assertEquals(SyncTimeBadge.MinutesAgo(15), resolveSyncTimeBadge(now - 15 * 60_000L, now))
        assertEquals(SyncTimeBadge.HoursAgo(3), resolveSyncTimeBadge(now - 3 * 3_600_000L, now))
        assertEquals(SyncTimeBadge.DaysAgo(2), resolveSyncTimeBadge(now - 2 * 86_400_000L, now))
    }

    @Test
    fun sortsCustomListOverviewItemsBySelectedOrder() {
        val items = listOf(
            overviewItem(id = 1L, name = "Beta", lastSyncedAt = 100L, threadIds = setOf(1, 2)),
            overviewItem(id = 2L, name = "Alpha", lastSyncedAt = 300L, threadIds = setOf(1, 2, 3, 4)),
            overviewItem(id = 3L, name = "Gamma", lastSyncedAt = 200L, threadIds = setOf(1)),
        )
        val readIds = setOf(1)

        assertEquals(
            listOf(1L, 2L, 3L),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.DEFAULT).map { it.list.id },
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.UNREAD_DESC).map { it.list.id },
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.RECENT_SYNC).map { it.list.id },
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.NAME_ASC).map { it.list.id },
        )
    }

    @Test
    fun hidesPullToRefreshSpinnerWhileBulkRefreshStatusBarIsVisible() {
        val list = overviewItem(id = 1L, name = "Alpha", lastSyncedAt = 100L, threadIds = emptySet()).list
        val progress = BulkRefreshProgress(index = 1, total = 3, list = list)

        assertFalse(shouldShowBookshelfPullRefreshIndicator(refreshingLists = false, bulkRefreshProgress = null))
        assertFalse(shouldShowBookshelfPullRefreshIndicator(refreshingLists = true, bulkRefreshProgress = progress))
        assertTrue(shouldShowBookshelfPullRefreshIndicator(refreshingLists = true, bulkRefreshProgress = null))
    }

    @Test
    fun bookshelfTitlePrefersListNameOverBangumiName() {
        val binding = BangumiSubjectBinding(
            subjectId = 1,
            subjectType = 1,
            name = "Original Title",
            nameCn = "Bangumi 中文名",
            coverUrl = null,
            summary = "",
            score = null,
            rank = null,
            totalEps = 0,
            totalVolumes = 0,
            tags = emptyList(),
            aliases = emptyList(),
            metadataUpdatedAt = 1L,
        )
        val namedList = overviewItem(id = 1L, name = "自定义条目名", lastSyncedAt = null, threadIds = emptySet())
            .list.copy(bangumi = binding)
        val blankNameList = namedList.copy(name = "   ")

        assertEquals("自定义条目名", namedList.bookshelfTitle())
        assertEquals("Bangumi 中文名", blankNameList.bookshelfTitle())
    }

    private fun overviewItem(
        id: Long,
        name: String,
        lastSyncedAt: Long?,
        threadIds: Set<Int>,
    ) = CustomListOverviewItem(
        list = CustomThreadList(
            id = id,
            name = name,
            keywords = listOf("kw"),
            searchType = YamiboThreadSearchType.KEYWORD,
            createdAt = 1L,
            updatedAt = 1L,
            lastSyncedAt = lastSyncedAt,
            threadCount = threadIds.size,
            excludedCount = 0,
        ),
        threadIds = threadIds,
    )
}
