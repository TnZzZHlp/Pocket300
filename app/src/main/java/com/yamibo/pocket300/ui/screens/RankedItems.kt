package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.ItemRank

internal const val MIN_RANKED_SIZE = 32

internal inline fun <reified T : Any> List<T>.byExistingRank(
    epochDay: Long = 0,
    reverse: Boolean = false,
    rankOf: (T) -> ItemRank?,
): List<T>? {
    val group = rankOf(first())?.group ?: return null
    if (group.epochDay != epochDay || group.size < size || group.size / MIN_RANKED_SIZE > size) return null
    val slots = arrayOfNulls<T>(group.size)
    for (item in this) {
        val rank = rankOf(item) ?: return null
        if (rank.group !== group) return null
        val index = if (reverse) slots.lastIndex - rank.position else rank.position
        if (slots[index] != null) return null
        slots[index] = item
    }
    val result = ArrayList<T>(size)
    for (item in slots) if (item != null) result.add(item)
    return result
}
