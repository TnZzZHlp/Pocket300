package com.yamibo.pocket300.ui.components

private val unicodeSpaces: Boolean
private val nextLineSeparator: Boolean

private val whitespaceFlagsInit = run {
    val whitespace = Regex("\\s")
    unicodeSpaces = whitespace.matches("\u00a0")
    nextLineSeparator = whitespace.matches("\u0085")
}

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

@Volatile
private var lastSearch: LocalSearchMatcher? = null

private fun prepareSearch(query: String): LocalSearchMatcher {
    val current = lastSearch
    if (current != null && current.query == query) return current
    val matcher = LocalSearchMatcher(query)
    if (query.length <= 256) lastSearch = matcher
    return matcher
}

internal fun matchesLocalSearch(query: String, first: String, second: String, third: String): Boolean =
    prepareSearch(query).matches(first, second, third)

internal fun matchesLocalSearch(query: String, vararg values: String): Boolean {
    if (values.isEmpty()) return query.isBlank()
    val matcher = prepareSearch(query)
    for (index in 0 until matcher.size) {
        if (values.none { matcher.contains(it, index) }) return false
    }
    return true
}

internal class LocalSearchMatcher(val query: String) {
    private val terms: List<SearchTerm>
    val size: Int get() = terms.size

    init {
        var list: ArrayList<SearchTerm>? = null
        query.forEachSearchTerm { start, length ->
            val target = list ?: ArrayList<SearchTerm>(3).also { list = it }
            target.add(SearchTerm(query.substring(start, start + length)))
        }
        terms = list ?: emptyList()
    }

    inline fun <T> filter(items: List<T>, match: LocalSearchMatcher.(T) -> Boolean): List<T> {
        if (items !is RandomAccess) return items.filter { match(it) }
        for (index in items.indices) {
            if (match(items[index])) continue
            val result = ArrayList<T>(index)
            for (i in 0 until index) result.add(items[i])
            for (i in index + 1 until items.size) {
                val item = items[i]
                if (match(item)) result.add(item)
            }
            return result
        }
        return items
    }

    fun term(index: Int): String = terms[index].text

    fun contains(value: String, index: Int): Boolean = terms[index].matches(value)

    fun matches(first: String, second: String, third: String? = null): Boolean {
        for (index in terms.indices) {
            val term = terms[index]
            if (!term.matches(first) && !term.matches(second) && (third == null || !term.matches(third))) return false
        }
        return true
    }
}

private class SearchTerm(val text: String) {
    private val exact = text.all { it.isUncased() }
    private val anchor = if (exact) 0 else text.indexOfLast { it.isUncased() }.coerceAtLeast(0)
    private val initial = text[anchor]
    private val folded = initial.code or 32
    private val ascii = initial.code < 128 && folded in 'a'.code..'z'.code &&
        folded != 'i'.code && folded != 's'.code && folded != 'k'.code

    fun matches(value: String): Boolean {
        if (value.length < text.length) return false
        if (exact) {
            if (text.length != 2) return value.indexOf(text, 0, false) >= 0
            val start = value.indexOf(initial, 0, false)
            if (start < 0 || start + 1 == value.length) return false
            return value[start + 1] == text[1] || value.indexOf(text, start + 1, false) >= 0
        }
        if (ascii) return matchesFrom(value, initial) || matchesFrom(value, (initial.code xor 32).toChar())
        if (initial.isUncased()) return matchesFrom(value, initial)
        return value.contains(text, ignoreCase = true)
    }

    private fun matchesFrom(value: String, letter: Char): Boolean {
        val last = value.length - text.length
        var start = value.indexOf(letter, anchor) - anchor
        while (start in 0..last) {
            if (value.regionMatches(start, text, 0, text.length, ignoreCase = true)) return true
            start = value.indexOf(letter, start + anchor + 1) - anchor
        }
        return false
    }
}

private fun Char.isUncased(): Boolean =
    this in '\u3400'..'\u9fff' || code < 128 && (code or 32) !in 'a'.code..'z'.code
