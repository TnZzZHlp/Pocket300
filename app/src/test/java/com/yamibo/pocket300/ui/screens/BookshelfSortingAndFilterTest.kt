package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort
import org.junit.Assert.assertEquals
import org.junit.Test

class BookshelfSortingAndFilterTest {
    private val unbound = CustomThreadList(
        id = 1L,
        name = "Local title",
        keywords = listOf("manga"),
        searchType = YamiboThreadSearchType.TITLE,
        createdAt = 1L,
        updatedAt = 400L,
        lastSyncedAt = null,
        threadCount = 1,
        excludedCount = 0,
    )
    private val binding = BangumiSubjectBinding(
        subjectId = 100,
        subjectType = 1,
        name = "Original title",
        nameCn = "中文书名",
        coverUrl = null,
        summary = "",
        score = 8.2,
        rank = 42,
        totalEps = 0,
        totalVolumes = 0,
        tags = emptyList(),
        aliases = emptyList(),
        metadataUpdatedAt = 1L,
    )
    private val read = CustomListOverviewItem(unbound, setOf(1))
    private val partiallyRead = CustomListOverviewItem(
        unbound.copy(id = 2L, name = "Zebra", bangumi = binding, lastSyncedAt = 300L, threadCount = 2),
        setOf(1, 2),
    )
    private val unread = CustomListOverviewItem(
        unbound.copy(
            id = 3L,
            name = "Aardvark",
            bangumi = binding.copy(subjectId = 101, nameCn = "beta", score = 7.0),
            lastSyncedAt = 100L,
            threadCount = 2,
        ),
        setOf(3, 4),
    )
    private val items = listOf(read, partiallyRead, unread)
    private val readIds = setOf(1)
    private val downloadedIds = setOf(3, 99)

    @Test
    fun filtersEntriesWithAnyUnreadThread() {
        assertEquals(
            listOf(partiallyRead, unread),
            filterBookshelfItems(items, readIds, downloadedIds, BookshelfFilter.UNREAD),
        )
    }

    @Test
    fun filtersEntriesWithDownloadedThreads() {
        assertEquals(
            listOf(unread),
            filterBookshelfItems(items, readIds, downloadedIds, BookshelfFilter.DOWNLOADED),
        )
    }

    @Test
    fun filtersBoundEntriesEvenWithoutACover() {
        assertEquals(
            listOf(partiallyRead, unread),
            filterBookshelfItems(items, readIds, downloadedIds, BookshelfFilter.BANGUMI_BOUND),
        )
    }

    @Test
    fun filtersUnboundEntries() {
        assertEquals(
            listOf(read),
            filterBookshelfItems(items, readIds, downloadedIds, BookshelfFilter.BANGUMI_UNBOUND),
        )
    }

    @Test
    fun reordersFilteredBookshelvesWhenReadIdsChange() {
        val shelves = List(80) { index ->
            CustomListOverviewItem(unbound.copy(id = index.toLong()), setOf(index, index + 1))
        }
        val read = (0..40).toMutableSet()
        sortCustomListOverviewItems(shelves, read, CustomListOverviewSort.UNREAD_DESC)
        read.clear()
        read.addAll(40..80)
        val filtered = filterBookshelfItems(shelves.reversed(), read, emptySet(), BookshelfFilter.UNREAD)
        assertEquals(shelves.take(40), sortCustomListOverviewItems(filtered, read, CustomListOverviewSort.UNREAD_DESC))
    }

    @Test
    fun sortsByUnreadCountRatherThanTotalThreadCount() {
        assertEquals(
            listOf(unread, partiallyRead, read),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.UNREAD_DESC),
        )
    }

    @Test
    fun sortsHigherScoresFirstAndMissingScoresLast() {
        val unrated = unread.copy(list = unread.list.copy(id = 4L, bangumi = binding.copy(score = null)))
        assertEquals(
            listOf(partiallyRead, unread, read, unrated),
            sortCustomListOverviewItems(
                listOf(unrated, read, unread, partiallyRead),
                readIds,
                CustomListOverviewSort.SCORE_DESC,
            ),
        )
    }

    @Test
    fun sortsByDisplayedTitleIgnoringCase() {
        assertEquals(
            listOf(unread, read, partiallyRead),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.NAME_ASC),
        )
    }

    @Test
    fun sortsByLatestSyncAndPlacesNeverSyncedEntriesLast() {
        assertEquals(
            listOf(partiallyRead, unread, read),
            sortCustomListOverviewItems(items, readIds, CustomListOverviewSort.RECENT_SYNC),
        )
    }

    @Test
    fun prefersLocalTitleThenChineseTitleThenOriginalTitle() {
        assertEquals("Local title", unbound.copy(bangumi = binding).bookshelfTitle())
        assertEquals("中文书名", unbound.copy(name = " ", bangumi = binding).bookshelfTitle())
        assertEquals("Original title", unbound.copy(name = "", bangumi = binding.copy(nameCn = " ")).bookshelfTitle())
        assertEquals("Local title", unbound.bookshelfTitle())
    }
}
