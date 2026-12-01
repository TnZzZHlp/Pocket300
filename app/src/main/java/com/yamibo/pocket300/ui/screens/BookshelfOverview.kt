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

internal fun sortCustomListOverviewItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    sort: CustomListOverviewSort,
): List<CustomListOverviewItem> = when (sort) {
    CustomListOverviewSort.DEFAULT -> items
    CustomListOverviewSort.UNREAD_DESC -> items
        .map { it to unreadCustomListThreadCount(it.threadIds, readThreadIds) }
        .sortedWith(
            compareByDescending<Pair<CustomListOverviewItem, Int>> { it.second }
                .thenByDescending { it.first.list.lastSyncedAt }
                .thenBy { it.first.list.id },
        )
        .map { it.first }
    CustomListOverviewSort.RECENT_SYNC -> items.sortedWith(
        compareByDescending<CustomListOverviewItem> { it.list.lastSyncedAt }
            .thenByDescending { it.list.updatedAt }
            .thenBy { it.list.id },
    )
    CustomListOverviewSort.NAME_ASC -> items.sortedWith(
        compareBy<CustomListOverviewItem> { it.list.bookshelfTitle().lowercase() }
            .thenBy { it.list.id },
    )
    CustomListOverviewSort.SCORE_DESC -> items.sortedWith(
        compareByDescending<CustomListOverviewItem> { it.list.bangumi?.score }
            .thenBy { it.list.id },
    )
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
