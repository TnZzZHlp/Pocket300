package com.yamibo.pocket300.ui.screens

import androidx.collection.IntSet
import androidx.collection.MutableIntSet
import androidx.collection.MutableLongIntMap
import androidx.collection.emptyIntSet
import androidx.compose.runtime.Immutable
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ItemRank
import com.yamibo.pocket300.data.RankGroup
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort
import java.util.concurrent.atomic.AtomicReferenceArray

@Immutable
internal data class CustomListOverviewItem(
    val list: CustomThreadList,
    val threadIds: IntSet,
) {
    constructor(list: CustomThreadList, threadIds: Set<Int>) : this(list, threadIds.toThreadIdSet())

    val sortTitle = list.bookshelfTitle().lowercase()
    private val ranks = AtomicReferenceArray<ItemRank?>(CustomListOverviewSort.entries.size)

    @Volatile
    var unreadRank: ItemRank? = null

    fun cachedRank(sort: CustomListOverviewSort): ItemRank? = ranks[sort.ordinal]

    fun cacheRank(sort: CustomListOverviewSort, rank: ItemRank) {
        ranks[sort.ordinal] = rank
    }
}

private fun Set<Int>.toThreadIdSet(): IntSet {
    if (isEmpty()) return emptyIntSet()
    val ids = MutableIntSet(size)
    for (id in this) ids.add(id)
    return ids
}

internal class BookshelfUnreadCounts(readThreadIds: Set<Int>) {
    val readIds = readThreadIds.toThreadIdSet()
    private val counts = MutableLongIntMap()

    @Synchronized
    fun count(item: CustomListOverviewItem): Int = counts.getOrPut(item.list.id) {
        countMissing(item.threadIds, readIds)
    }
}

internal fun IntSet.hasUnread(readIds: IntSet): Boolean = size > readIds.size || any { it !in readIds }

internal fun IntSet.downloadedCount(downloadedIds: Set<Int>): Int =
    if (size <= downloadedIds.size) count { it in downloadedIds } else downloadedIds.count { it in this }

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
    BookshelfFilter.UNREAD -> {
        val read = unreadCounts?.readIds ?: readThreadIds.toThreadIdSet()
        items.filterTo(ArrayList(items.size)) { it.threadIds.hasUnread(read) }
    }
    BookshelfFilter.DOWNLOADED -> {
        val downloaded = downloadedThreadIds.toThreadIdSet()
        items.filterTo(ArrayList(items.size)) { item ->
            val ids = item.threadIds
            if (ids.size <= downloaded.size) ids.any { it in downloaded } else downloaded.any { it in ids }
        }
    }
    BookshelfFilter.BANGUMI_BOUND -> items.filterTo(ArrayList(items.size)) { it.list.bangumi != null }
    BookshelfFilter.BANGUMI_UNBOUND -> items.filterTo(ArrayList(items.size)) { it.list.bangumi == null }
}

internal fun sortCustomListOverviewItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    sort: CustomListOverviewSort,
    unreadCounts: BookshelfUnreadCounts? = null,
): List<CustomListOverviewItem> {
    if (sort == CustomListOverviewSort.DEFAULT) return items
    if (items.size < 2) return items.toList()
    if (sort != CustomListOverviewSort.UNREAD_DESC) return items.inBookshelfOrder(sort)
    val read = unreadCounts?.readIds ?: readThreadIds.toThreadIdSet()
    items.byExistingRank(readIds = read) { it.unreadRank }?.let { return it }
    val ordered = items.inBookshelfOrder(sort)
    val sorted = sortByUnreadCount(ordered, read, unreadCounts)
    if (sorted.size >= MIN_RANKED_SIZE) {
        val group = RankGroup(sorted.size, readIds = read)
        for (index in sorted.indices) sorted[index].unreadRank = ItemRank(group, index)
    }
    return sorted
}

private fun sortByUnreadCount(
    ordered: List<CustomListOverviewItem>,
    read: IntSet,
    unreadCounts: BookshelfUnreadCounts?,
): List<CustomListOverviewItem> {
    val counts = IntArray(ordered.size)
    var max = 0
    for (index in ordered.indices) {
        val item = ordered[index]
        val count = unreadCounts?.count(item) ?: countMissing(item.threadIds, read)
        counts[index] = count
        if (count > max) max = count
    }
    if (max == 0) return ordered
    if (max > ordered.size.coerceAtLeast(256)) {
        return ordered.sortedByIndex { a, b -> counts[a] > counts[b] }
    }
    val offsets = IntArray(max + 1)
    for (count in counts) offsets[count]++
    var next = 0
    for (count in max downTo 0) {
        val size = offsets[count]
        offsets[count] = next
        next += size
    }
    val result = arrayOfNulls<CustomListOverviewItem>(ordered.size)
    for (index in counts.indices) result[offsets[counts[index]]++] = ordered[index]
    return result.requireNoNulls().asList()
}

private fun List<CustomListOverviewItem>.inBookshelfOrder(sort: CustomListOverviewSort): List<CustomListOverviewItem> {
    byExistingRank { it.cachedRank(sort) }?.let { return it }
    val comparator = when (sort) {
        CustomListOverviewSort.NAME_ASC -> compareBy<CustomListOverviewItem> { it.sortTitle }
        CustomListOverviewSort.SCORE_DESC -> compareByDescending { it.list.bangumi?.score }
        CustomListOverviewSort.RECENT_SYNC -> compareByDescending<CustomListOverviewItem> { it.list.lastSyncedAt }
            .thenByDescending { it.list.updatedAt }
        CustomListOverviewSort.UNREAD_DESC -> compareByDescending { it.list.lastSyncedAt }
        CustomListOverviewSort.DEFAULT -> return this
    }.thenComparator { a, b -> a.list.id.compareTo(b.list.id) }
    val sorted = sortedWith(comparator)
    if (size >= MIN_RANKED_SIZE) {
        for (index in 1 until size) {
            if (comparator.compare(sorted[index - 1], sorted[index]) == 0) return sorted
        }
        val group = RankGroup(size)
        for (index in sorted.indices) sorted[index].cacheRank(sort, ItemRank(group, index))
    }
    return sorted
}

internal fun unreadCustomListThreadCount(
    threadIds: Set<Int>,
    readThreadIds: Set<Int>,
): Int = if (threadIds.size <= readThreadIds.size) {
    threadIds.count { it !in readThreadIds }
} else {
    threadIds.size - readThreadIds.count { it in threadIds }
}

private fun countMissing(ids: IntSet, other: IntSet): Int =
    if (ids.size <= other.size) ids.count { it !in other } else ids.size - other.count { it in ids }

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
