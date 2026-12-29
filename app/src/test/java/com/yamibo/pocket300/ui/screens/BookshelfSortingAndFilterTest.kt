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
    fun sparseIdsGiveTheSameResultsWithAndWithoutSharedUnreadCounts() {
        val readIds = setOf(1, 1_000_000_000, Int.MAX_VALUE)
        val empty = CustomListOverviewItem(unbound.copy(id = 4L), emptySet())
        val allRead = CustomListOverviewItem(read.list, readIds)
        val partial = CustomListOverviewItem(partiallyRead.list, setOf(1, 7, Int.MAX_VALUE))
        val mostlyUnread = CustomListOverviewItem(unread.list, setOf(2, 4, 8, 1_000_000_000))
        val shelves = listOf(empty, allRead, partial, mostlyUnread)
        val counts = BookshelfUnreadCounts(readIds)

        assertEquals(listOf(0, 0, 1, 3), shelves.map(counts::count))
        assertEquals(listOf(false, false, true, true), shelves.map { it.threadIds.hasUnread(counts.readIds) })
        for (cache in listOf(null, counts)) {
            assertEquals(
                listOf(partial, mostlyUnread),
                filterBookshelfItems(shelves, readIds, emptySet(), BookshelfFilter.UNREAD, cache),
            )
            assertEquals(
                listOf(mostlyUnread, partial, allRead, empty),
                sortCustomListOverviewItems(shelves, readIds, CustomListOverviewSort.UNREAD_DESC, cache),
            )
        }
    }

    @Test
    fun downloadedFilterAndBadgeAgreeForLargerAndSmallerSparseSets() {
        val downloads = setOf(3, Int.MAX_VALUE)
        val large = CustomListOverviewItem(unbound.copy(id = 4L), setOf(1, 3, 5, Int.MAX_VALUE))
        val small = CustomListOverviewItem(unbound.copy(id = 5L), setOf(Int.MAX_VALUE))
        val shelves = listOf(read, large, small)

        assertEquals(listOf(0, 2, 1), shelves.map { it.threadIds.downloadedCount(downloads) })
        assertEquals(
            listOf(large, small),
            filterBookshelfItems(shelves, emptySet(), downloads, BookshelfFilter.DOWNLOADED),
        )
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
