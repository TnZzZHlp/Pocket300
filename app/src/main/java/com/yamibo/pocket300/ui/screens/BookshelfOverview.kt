package com.yamibo.pocket300.ui.screens

import androidx.collection.MutableLongIntMap
import androidx.compose.runtime.Immutable
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ItemRank
import com.yamibo.pocket300.data.RankGroup
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.CustomListOverviewSort

@Immutable
internal data class CustomListOverviewItem(
    val list: CustomThreadList,
    val threadIds: Set<Int>,
) {
    val sortTitle = list.bookshelfTitle().lowercase()
    private val ranks = arrayOfNulls<ItemRank>(CustomListOverviewSort.entries.size)

    fun cachedRank(sort: CustomListOverviewSort): ItemRank? = ranks[sort.ordinal]

    fun cacheRank(sort: CustomListOverviewSort, rank: ItemRank) {
        ranks[sort.ordinal] = rank
    }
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
    BookshelfFilter.UNREAD -> {
        val read = if (unreadCounts == null) readThreadIds.denseMembership(items.size) else null
        items.filterTo(ArrayList(items.size)) { item ->
            when {
                unreadCounts != null -> unreadCounts.count(item) > 0
                item.threadIds.size > readThreadIds.size -> true
                read != null -> item.threadIds.any { !read.contains(it) }
                else -> !readThreadIds.containsAll(item.threadIds)
            }
        }
    }
    BookshelfFilter.DOWNLOADED -> {
        val downloaded = downloadedThreadIds.denseMembership(items.size)
        items.filterTo(ArrayList(items.size)) { item ->
            if (downloaded == null) intersects(item.threadIds, downloadedThreadIds)
            else item.threadIds.any { downloaded.contains(it) }
        }
    }
    BookshelfFilter.BANGUMI_BOUND -> items.filterTo(ArrayList(items.size)) { it.list.bangumi != null }
    BookshelfFilter.BANGUMI_UNBOUND -> items.filterTo(ArrayList(items.size)) { it.list.bangumi == null }
}

private fun <T> intersects(ids: Set<T>, other: Set<T>): Boolean =
    if (ids.size <= other.size) ids.any { it in other } else other.any { it in ids }

private class DenseMembership(private val start: Int, private val present: IntArray) {
    fun contains(id: Int): Boolean {
        val index = id - start
        return index in present.indices && present[index] != 0
    }

    fun countMissing(ids: Set<Int>): Int {
        var missing = ids.size
        for (id in ids) {
            val index = id - start
            if (index in present.indices) missing -= present[index]
        }
        return missing
    }
}

private fun Set<Int>.denseMembership(listCount: Int): DenseMembership? {
    if (listCount < 64 || size !in 1..16384 || size / 4 > listCount) return null
    var min = Int.MAX_VALUE
    var max = Int.MIN_VALUE
    for (id in this) {
        min = minOf(min, id)
        max = maxOf(max, id)
        if (max.toLong() - min > size * 8) return null
    }
    val present = IntArray(max - min + 1)
    for (id in this) present[id - min] = 1
    return DenseMembership(min, present)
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
    val read = if (unreadCounts == null) readThreadIds.denseMembership(items.size) else null
    val ordered = items.inBookshelfOrder(sort)
    val counts = IntArray(ordered.size)
    var max = 0
    for (index in ordered.indices) {
        val item = ordered[index]
        val count = when {
            unreadCounts != null -> unreadCounts.count(item)
            read != null -> read.countMissing(item.threadIds)
            else -> unreadCustomListThreadCount(item.threadIds, readThreadIds)
        }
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
