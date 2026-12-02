package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort

internal data class CustomListOverviewItem(
    val list: CustomThreadList,
    val threadIds: Set<Int>,
)

internal fun CustomThreadList.bookshelfTitle(): String =
    name.takeIf(String::isNotBlank)
        ?: bangumi?.let { it.nameCn.ifBlank { it.name } }?.takeIf(String::isNotBlank)
        ?: name

internal fun filterBookshelfItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    downloadedThreadIds: Set<Int>,
    filter: BookshelfFilter,
): List<CustomListOverviewItem> = when (filter) {
    BookshelfFilter.ALL -> items
    BookshelfFilter.UNREAD -> items.filter { item -> item.threadIds.any { it !in readThreadIds } }
    BookshelfFilter.DOWNLOADED -> items.filter { item -> item.threadIds.any { it in downloadedThreadIds } }
    BookshelfFilter.BANGUMI_BOUND -> items.filter { it.list.bangumi != null }
    BookshelfFilter.BANGUMI_UNBOUND -> items.filter { it.list.bangumi == null }
}

private class UnreadKey(val item: CustomListOverviewItem, val count: Int)
private class NameKey(val item: CustomListOverviewItem, val title: String)

private val unreadDescendingComparator = Comparator<UnreadKey> { left, right ->
    val count = right.count.compareTo(left.count)
    if (count != 0) return@Comparator count
    val sync = compareValues(right.item.list.lastSyncedAt, left.item.list.lastSyncedAt)
    if (sync != 0) return@Comparator sync
    left.item.list.id.compareTo(right.item.list.id)
}

private val recentSyncComparator = Comparator<CustomListOverviewItem> { left, right ->
    val sync = compareValues(right.list.lastSyncedAt, left.list.lastSyncedAt)
    if (sync != 0) return@Comparator sync
    val updated = right.list.updatedAt.compareTo(left.list.updatedAt)
    if (updated != 0) return@Comparator updated
    left.list.id.compareTo(right.list.id)
}

private val nameAscendingComparator = Comparator<NameKey> { left, right ->
    val title = left.title.compareTo(right.title)
    if (title != 0) title else left.item.list.id.compareTo(right.item.list.id)
}

private val scoreDescendingComparator = Comparator<CustomListOverviewItem> { left, right ->
    val score = compareValues(right.list.bangumi?.score, left.list.bangumi?.score)
    if (score != 0) score else left.list.id.compareTo(right.list.id)
}

internal fun sortCustomListOverviewItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    sort: CustomListOverviewSort,
): List<CustomListOverviewItem> = when (sort) {
    CustomListOverviewSort.DEFAULT -> items
    CustomListOverviewSort.UNREAD_DESC -> items
        .mapTo(ArrayList(items.size)) { UnreadKey(it, unreadCustomListThreadCount(it.threadIds, readThreadIds)) }
        .apply { sortWith(unreadDescendingComparator) }
        .map { it.item }
    CustomListOverviewSort.RECENT_SYNC -> items.sortedWith(recentSyncComparator)
    CustomListOverviewSort.NAME_ASC -> if (items.size < 2) {
        items.toList()
    } else {
        items.mapTo(ArrayList(items.size)) { NameKey(it, it.list.bookshelfTitle().lowercase()) }
            .apply { sortWith(nameAscendingComparator) }
            .map { it.item }
    }
    CustomListOverviewSort.SCORE_DESC -> items.sortedWith(scoreDescendingComparator)
}

internal fun unreadCustomListThreadCount(
    threadIds: Set<Int>,
    readThreadIds: Set<Int>,
): Int = threadIds.count { it !in readThreadIds }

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
