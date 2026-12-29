package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.CustomListThread
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomListThreadDisplayTest {
    private val today = LocalDate.of(2026, 7, 15)
    private val threads = listOf(
        thread(200, "今天"),
        thread(300, "2025-12-31"),
        thread(100, "昨天"),
    )

    @Test
    fun keepsOnlyReadThreads() {
        assertEquals(
            listOf(200, 300),
            display(ThreadReadFilter.READ, ThreadPublicationOrder.NEWEST_FIRST, setOf(200, 300)),
        )
    }

    @Test
    fun keepsOnlyUnreadThreads() {
        assertEquals(
            listOf(100),
            display(ThreadReadFilter.UNREAD, ThreadPublicationOrder.NEWEST_FIRST, setOf(200, 300)),
        )
    }

    @Test
    fun sortsByPublicationTimeDescending() {
        assertEquals(
            listOf(200, 100, 300),
            display(ThreadReadFilter.ALL, ThreadPublicationOrder.NEWEST_FIRST),
        )
    }

    @Test
    fun sortsByPublicationTimeAscending() {
        assertEquals(
            listOf(300, 100, 200),
            display(ThreadReadFilter.ALL, ThreadPublicationOrder.OLDEST_FIRST),
        )
    }

    @Test
    fun understandsMonthDayDatesFromTheCurrentAndPreviousYear() {
        val dated = listOf(thread(20, "12 月 31 日"), thread(10, "7 月 14 日"))
        assertEquals(
            listOf(20, 10),
            filterAndSortCustomListThreads(
                dated,
                emptySet(),
                ThreadReadFilter.ALL,
                ThreadPublicationOrder.OLDEST_FIRST,
                today,
            ).map(CustomListThread::threadId),
        )
    }

    @Test
    fun reevaluatesRelativePublicationOrderAfterMidnight() {
        val rows = List(40) { thread(it, "今天") } + thread(100, today.toString())
        val order = ThreadPublicationOrder.NEWEST_FIRST
        filterAndSortCustomListThreads(rows, emptySet(), ThreadReadFilter.ALL, order, today)
        val next = filterAndSortCustomListThreads(rows, emptySet(), ThreadReadFilter.ALL, order, today.plusDays(1))
        assertEquals(100, next.last().threadId)
    }

    @Test
    fun reordersSparseSearchResultsWhenMonthDayMovesIntoThisYear() {
        val rows = List(40) { thread(it, "2025-12-01") } +
            listOf(thread(41, "7 月 16 日"), thread(42, "2026-02-01")).map { it.copy(subject = "匹配") }
        val order = ThreadPublicationOrder.NEWEST_FIRST
        filterAndSortCustomListThreads(rows, emptySet(), ThreadReadFilter.ALL, order, today)

        val first = filterAndSortCustomListThreads(rows, emptySet(), ThreadReadFilter.ALL, order, today, "匹配")
        val next = filterAndSortCustomListThreads(rows, emptySet(), ThreadReadFilter.ALL, order, today.plusDays(1), "匹配")

        assertEquals(listOf(42, 41), first.map(CustomListThread::threadId))
        assertEquals(listOf(41, 42), next.map(CustomListThread::threadId))
    }

    @Test
    fun preservesPublicationTiesAndUnknownRelativeLabelsAcrossSortRuns() {
        val dates = listOf("3 天前", "2 小时前", "2024-02-29", "前天", "昨天", "今天")
        val rows = List(73) { index ->
            thread(index % 5, dates[index % dates.size]).copy(subject = index.toString())
        }
        val expected = compareBy<CustomListThread> { dates.indexOf(it.createdAtText).coerceAtLeast(1) }
            .thenBy { it.threadId }
        for (order in ThreadPublicationOrder.entries) {
            val actual = filterAndSortCustomListThreads(rows, emptySet(), ThreadReadFilter.ALL, order, today)
            val comparator = if (order == ThreadPublicationOrder.OLDEST_FIRST) expected else expected.reversed()
            assertEquals(rows.sortedWith(comparator), actual)
        }
    }

    @Test
    fun countsUnreadReadAndAllThreadsIgnoringIdsOutsideList() {
        val counts = customListFilterCounts(threads, setOf(200, 999))
        assertEquals(CustomListFilterCounts(unread = 2, read = 1, all = 3), counts)
        assertEquals(CustomListFilterCounts(unread = 0, read = 0, all = 0), customListFilterCounts(emptyList(), setOf(200)))
    }

    @Test
    fun filtersThreadsByLocalSearchQueryAcrossSubjectAuthorAndForum() {
        val searchable = listOf(
            thread(1, "今天").copy(subject = "百合小说连载", authorName = "小明", forumName = "文学区"),
            thread(2, "昨天").copy(subject = "同人漫画合集", authorName = "阿花", forumName = "漫画区"),
        )
        assertEquals(
            listOf(1),
            filterAndSortCustomListThreads(
                searchable,
                emptySet(),
                ThreadReadFilter.ALL,
                ThreadPublicationOrder.NEWEST_FIRST,
                today,
                query = "小明 文学区",
            ).map(CustomListThread::threadId),
        )
        assertEquals(
            listOf(2),
            filterAndSortCustomListThreads(
                searchable,
                emptySet(),
                ThreadReadFilter.ALL,
                ThreadPublicationOrder.NEWEST_FIRST,
                today,
                query = "漫画",
            ).map(CustomListThread::threadId),
        )
    }

    @Test
    fun buildsDisplaySnapshotWithCountsAndFilteredSortedThreads() {
        val snapshot = buildCustomListThreadsDisplaySnapshot(
            threads = threads,
            readThreadIds = setOf(200),
            readFilter = ThreadReadFilter.UNREAD,
            publicationOrder = ThreadPublicationOrder.OLDEST_FIRST,
            today = today,
            query = "",
        )
        assertTrue(snapshot.loaded)
        assertEquals(threads, snapshot.threads)
        assertEquals(CustomListFilterCounts(unread = 2, read = 1, all = 3), snapshot.counts)
        assertEquals(listOf(300, 100), snapshot.displayedThreads.map(CustomListThread::threadId))
    }

    @Test
    fun displaySnapshotKeepsFullCountsWhenShowingAllWithSearchQuery() {
        val searchable = listOf(
            thread(1, "今天").copy(subject = "百合小说连载"),
            thread(2, "昨天").copy(subject = "同人漫画合集"),
        )
        val snapshot = buildCustomListThreadsDisplaySnapshot(
            threads = searchable,
            readThreadIds = setOf(1),
            readFilter = ThreadReadFilter.ALL,
            publicationOrder = ThreadPublicationOrder.NEWEST_FIRST,
            today = today,
            query = "漫画",
        )
        assertTrue(snapshot.loaded)
        assertEquals(CustomListFilterCounts(unread = 1, read = 1, all = 2), snapshot.counts)
        assertEquals(listOf(2), snapshot.displayedThreads.map(CustomListThread::threadId))
    }

    private fun display(
        filter: ThreadReadFilter,
        order: ThreadPublicationOrder,
        readIds: Set<Int> = emptySet(),
    ) = filterAndSortCustomListThreads(threads, readIds, filter, order, today)
        .map(CustomListThread::threadId)

    private fun thread(id: Int, createdAt: String) = CustomListThread(
        listId = 1,
        threadId = id,
        forumId = 300,
        forumName = "测试",
        subject = "主题 $id",
        authorName = "作者",
        createdAtText = createdAt,
        excerpt = null,
        replyCount = 0,
        viewCount = 0,
        webUrl = "https://example.com/$id",
    )
}
