package com.yamibo.pocket300.ui.screens

import androidx.collection.IntSet
import com.yamibo.pocket300.data.ItemRank

internal const val MIN_RANKED_SIZE = 32

internal inline fun <reified T : Any> List<T>.byExistingRank(
    epochDay: Long = 0,
    reverse: Boolean = false,
    readIds: IntSet? = null,
    rankOf: (T) -> ItemRank?,
): List<T>? {
    val group = rankOf(first())?.group ?: return null
    if (group.epochDay != epochDay || group.size < size || group.readIds != readIds) return null
    if (size * 4L < group.size) {
        val positions = IntArray(size)
        for ((index, item) in withIndex()) {
            val rank = rankOf(item) ?: return null
            if (rank.group !== group) return null
            positions[index] = rank.position
        }
        return sortedByIndex { left, right ->
            if (reverse) positions[left] > positions[right] else positions[left] < positions[right]
        }
    }
    val slots = arrayOfNulls<T>(group.size)
    for (item in this) {
        val rank = rankOf(item) ?: return null
        if (rank.group !== group) return null
        val index = if (reverse) slots.lastIndex - rank.position else rank.position
        if (slots[index] != null) return null
        slots[index] = item
    }
    if (size == group.size) return slots.requireNoNulls().asList()
    val result = ArrayList<T>(size)
    for (item in slots) if (item != null) result.add(item)
    return result
}
