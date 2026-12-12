package com.yamibo.pocket300.ui

import com.yamibo.pocket300.api.YamiboPost

internal fun List<YamiboPost>.hasIncreasingPostIds(): Boolean {
    if (this !is RandomAccess) return false
    if (size < 2) return true
    var previous = this[0].id
    for (i in 1 until size) {
        val id = this[i].id
        if (id <= previous) return false
        previous = id
    }
    return true
}

internal fun List<YamiboPost>.lowerBoundPostId(id: Int): Int {
    var from = 0
    var to = size
    while (from < to) {
        val middle = (from + to) ushr 1
        if (this[middle].id < id) from = middle + 1 else to = middle
    }
    return from
}

internal fun List<YamiboPost>.firstPostIndex(id: Int): Int {
    if (this !is RandomAccess) return indexOfFirst { it.id == id }
    val count = size
    var index = 0
    while (index <= count - 4) {
        if (this[index].id == id) return index
        if (this[index + 1].id == id) return index + 1
        if (this[index + 2].id == id) return index + 2
        if (this[index + 3].id == id) return index + 3
        index += 4
    }
    while (index < count) {
        if (this[index].id == id) return index
        index++
    }
    return -1
}
