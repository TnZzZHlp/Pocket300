package com.yamibo.pocket300.ui.screens

internal fun String.trimmedStart(): Int {
    var start = 0
    while (start < length && this[start].isTrimSpace()) start++
    return start
}

internal fun String.trimmedEnd(start: Int): Int {
    var end = length
    while (end > start && this[end - 1].isTrimSpace()) end--
    return end
}

private fun Char.isTrimSpace(): Boolean = this == ' ' || this <= '\u3000' && isWhitespace()

internal fun String.matchesSlice(raw: String, start: Int, end: Int): Boolean =
    length == end - start && (this === raw || this.startsWithSlice(raw, start))

private fun String.startsWithSlice(raw: String, start: Int): Boolean {
    for (index in indices) if (this[index] != raw[start + index]) return false
    return true
}
