package com.yamibo.pocket300.ui.screens

import androidx.collection.MutableLongIntMap
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort

internal data class CustomListOverviewItem(
    val list: CustomThreadList,
    val threadIds: Set<Int>,
) {
    val sortTitle = list.bookshelfTitle().lowercase()
}

internal class BookshelfUnreadCounts(private val readThreadIds: Set<Int>) {
    private val counts = MutableLongIntMap()

    fun count(item: CustomListOverviewItem): Int = counts.getOrPut(item.list.id) {
        unreadCustomListThreadCount(item.threadIds, readThreadIds)
    }
}

internal fun CustomThreadList.bookshelfTitle(): String =
    name.takeIf(String::isNotBlank)
        ?: bangumi?.let { it.nameCn.ifBlank { it.name } }?.takeIf(String::isNotBlank)
        ?: name

internal fun filterBookshelfItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    downloadedThreadIds: Set<Int>,
    filter: BookshelfFilter,
    unreadCounts: BookshelfUnreadCounts? = null,
): List<CustomListOverviewItem> = when (filter) {
    BookshelfFilter.ALL -> items
    BookshelfFilter.UNREAD -> items.filter { item ->
        if (unreadCounts != null) unreadCounts.count(item) > 0
        else item.threadIds.size > readThreadIds.size || !readThreadIds.containsAll(item.threadIds)
    }
    BookshelfFilter.DOWNLOADED -> items.filter { item -> intersects(item.threadIds, downloadedThreadIds) }
    BookshelfFilter.BANGUMI_BOUND -> items.filter { it.list.bangumi != null }
    BookshelfFilter.BANGUMI_UNBOUND -> items.filter { it.list.bangumi == null }
}

private fun <T> intersects(ids: Set<T>, other: Set<T>): Boolean =
    if (ids.size <= other.size) ids.any { it in other } else other.any { it in ids }

internal fun sortCustomListOverviewItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    sort: CustomListOverviewSort,
    unreadCounts: BookshelfUnreadCounts? = null,
): List<CustomListOverviewItem> {
    val source = if (sort == CustomListOverviewSort.DEFAULT || items is RandomAccess) items else items.toList()
    return when (sort) {
        CustomListOverviewSort.DEFAULT -> items
        CustomListOverviewSort.UNREAD_DESC -> {
            val counts = IntArray(source.size) { index ->
                val item = source[index]
                unreadCounts?.count(item) ?: unreadCustomListThreadCount(item.threadIds, readThreadIds)
            }
            source.sortedByIndex { a, b ->
                if (counts[a] != counts[b]) {
                    counts[a] > counts[b]
                } else {
                    val left = source[a].list
                    val right = source[b].list
                    val sync = compareValues(left.lastSyncedAt, right.lastSyncedAt)
                    if (sync != 0) sync > 0 else left.id < right.id
                }
            }
        }
        CustomListOverviewSort.RECENT_SYNC -> source.sortedByIndex { a, b ->
            val left = source[a].list
            val right = source[b].list
            val sync = compareValues(left.lastSyncedAt, right.lastSyncedAt)
            when {
                sync != 0 -> sync > 0
                left.updatedAt != right.updatedAt -> left.updatedAt > right.updatedAt
                else -> left.id < right.id
            }
        }
        CustomListOverviewSort.NAME_ASC -> source.sortedByIndex { a, b ->
            val left = source[a]
            val right = source[b]
            val title = left.sortTitle.compareTo(right.sortTitle)
            if (title != 0) title < 0 else left.list.id < right.list.id
        }
        CustomListOverviewSort.SCORE_DESC -> source.sortedByIndex { a, b ->
            val left = source[a].list
            val right = source[b].list
            val score = compareValues(left.bangumi?.score, right.bangumi?.score)
            if (score != 0) score > 0 else left.id < right.id
        }
    }
}

internal fun unreadCustomListThreadCount(
    threadIds: Set<Int>,
    readThreadIds: Set<Int>,
): Int = if (readThreadIds.isEmpty()) threadIds.size else countMissing(threadIds, readThreadIds)

private fun <T> countMissing(ids: Set<T>, other: Set<T>): Int {
    var count = 0
    for (id in ids) if (id !in other) count++
    return count
}

internal sealed interface SyncTimeBadge {
    data object Never : SyncTimeBadge
    data object JustNow : SyncTimeBadge
    data class MinutesAgo(val minutes: Int) : SyncTimeBadge
    data class HoursAgo(val hours: Int) : SyncTimeBadge
    data class DaysAgo(val days: Int) : SyncTimeBadge
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_HOUR = 60 * MILLIS_PER_MINUTE
private const val MILLIS_PER_DAY = 24 * MILLIS_PER_HOUR

internal fun resolveSyncTimeBadge(lastSyncedAt: Long?, nowMillis: Long): SyncTimeBadge {
    if (lastSyncedAt == null || lastSyncedAt <= 0L) return SyncTimeBadge.Never
    val elapsed = (nowMillis - lastSyncedAt).coerceAtLeast(0L)
    return when {
        elapsed < MILLIS_PER_MINUTE -> SyncTimeBadge.JustNow
        elapsed < MILLIS_PER_HOUR -> SyncTimeBadge.MinutesAgo((elapsed / MILLIS_PER_MINUTE).toInt())
        elapsed < MILLIS_PER_DAY -> SyncTimeBadge.HoursAgo((elapsed / MILLIS_PER_HOUR).toInt())
        else -> SyncTimeBadge.DaysAgo((elapsed / MILLIS_PER_DAY).toInt())
    }
}
