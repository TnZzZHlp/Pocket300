package com.yamibo.pocket300.ui.components

private val whitespace = Regex("\\s")
private val unicodeSpaces = whitespace.matches("\u00a0")
private val nextLineSeparator = whitespace.matches("\u0085")

private fun Char.isSearchTermSeparator(): Boolean = when (this) {
    ' ', in '\t'..'\r' -> true
    '\u0085' -> nextLineSeparator
    else -> unicodeSpaces && Character.isSpaceChar(this)
}

private inline fun String.forEachSearchTerm(visit: (Int, Int) -> Unit) {
    var start = 0
    var end = length
    while (start < end && this[start] <= '\u3000' && this[start].isWhitespace()) start++
    while (end > start && this[end - 1] <= '\u3000' && this[end - 1].isWhitespace()) end--
    while (start < end) {
        if (this[start].isSearchTermSeparator()) {
            start++
            continue
        }
        var next = start + 1
        while (next < end && !this[next].isSearchTermSeparator()) next++
        visit(start, next - start)
        start = next + 1
    }
}

internal fun matchesLocalSearch(query: String, vararg values: String): Boolean {
    if (values.isEmpty()) return query.isBlank()
    query.forEachSearchTerm { start, length ->
        if (values.none { it.containsSearchTerm(query, start, length) }) return false
    }
    return true
}

internal class LocalSearchMatcher(private val query: String) {
    private var ranges = IntArray(6)
    var size = 0
        private set

    init {
        query.forEachSearchTerm { start, length ->
            if (size * 2 == ranges.size) ranges = ranges.copyOf(ranges.size * 2)
            ranges[size * 2] = start
            ranges[size * 2 + 1] = length
            size++
        }
    }

    fun contains(value: String, index: Int): Boolean =
        value.containsSearchTerm(query, ranges[index * 2], ranges[index * 2 + 1])

    fun matches(first: String, second: String, third: String? = null): Boolean {
        for (index in 0 until size) {
            if (!contains(first, index) && !contains(second, index) &&
                (third == null || !contains(third, index))
            ) return false
        }
        return true
    }
}

private fun String.containsSearchTerm(query: String, start: Int, termLength: Int): Boolean {
    val last = length - termLength
    if (last < 0) return false
    val first = query[start]
    val folded = first.code or 32
    if (first in '\u3400'..'\u9fff' || first.code < 128 && folded !in 'a'.code..'z'.code) {
        var offset = indexOf(first)
        while (offset in 0..last) {
            var index = 1
            while (index < termLength && this[offset + index] == query[start + index]) index++
            if (index == termLength || regionMatches(offset, query, start, termLength, ignoreCase = true)) return true
            offset = indexOf(first, offset + 1)
        }
    } else if (first.code < 128) {
        val special = folded == 'i'.code || folded == 's'.code || folded == 'k'.code
        for (offset in 0..last) {
            val c = this[offset].code
            if ((c or 32) != folded && !(special && c >= 128)) continue
            if (regionMatches(offset, query, start, termLength, ignoreCase = true)) return true
        }
    } else {
        for (offset in 0..last) {
            if (regionMatches(offset, query, start, termLength, ignoreCase = true)) return true
        }
    }
    return false
}
