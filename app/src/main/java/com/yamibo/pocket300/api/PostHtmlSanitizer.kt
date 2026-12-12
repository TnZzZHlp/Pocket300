package com.yamibo.pocket300.api

import com.yamibo.pocket300.html.asciiLower
import com.yamibo.pocket300.html.isHtmlSpace
import com.yamibo.pocket300.html.isWord
import com.yamibo.pocket300.html.matchesAt
import com.yamibo.pocket300.html.skipHtmlSpace

internal fun sanitizePostHtml(html: String): String {
    val firstTag = html.indexOf('<')
    if (firstTag < 0) return html
    var cursor = 0
    var output: CharArray? = null
    var size = 0
    var index = firstTag
    while (true) {
        val equals = html.nextAttribute(index)
        if (equals < 0) break
        index = equals + 1
        var nameEnd = equals
        while (nameEnd > 0 && html[nameEnd - 1].isHtmlSpace()) nameEnd--
        val name = nameEnd - 5
        if (name <= firstTag) continue
        val style = html[nameEnd - 1].asciiLower() == 'e'
        if (!html.matchesAt(name, if (style) "style" else "class") || html[name - 1].isWord()) continue
        val quote = html.skipHtmlSpace(index)
        if (quote == html.length || !html[quote].isQuote()) continue
        val end = html.attributeEnd(quote + 1, style)
        if (end == NOT_HIDDEN) continue
        if (end == AMBIGUOUS_ATTRIBUTE) return sanitizeOverlappingTags(html)
        val open = html.lastIndexOf('<', name - 1)
        if (open < cursor || html.indexOf('>', open) < name) continue
        val last = html.hiddenTagEnd(open, name, end, cursor, style)
        when (last) {
            NOT_HIDDEN -> continue
            AMBIGUOUS_ATTRIBUTE -> return sanitizeOverlappingTags(html)
            UNTERMINATED_TAG -> break
        }
        val buffer = output ?: CharArray(html.length - (last + 1 - open)).also { output = it }
        html.toCharArray(buffer, size, cursor, open)
        size += open - cursor
        cursor = last + 1
        index = cursor
    }
    if (output == null) return html
    html.toCharArray(output, size, cursor, html.length)
    return output.concatToString(0, size + (html.length - cursor))
}

private fun String.hiddenTagEnd(open: Int, name: Int, end: Int, cursor: Int, style: Boolean): Int {
    val previous = lastIndexOf('<', open - 1)
    if (previous >= cursor && indexOf('>', previous) >= open) return AMBIGUOUS_ATTRIBUTE
    val tag = open + 1
    if (tag == name) return NOT_HIDDEN
    if (this[tag].asciiLower() !in 'a'..'z') {
        return if (this[tag] > '\u007f') AMBIGUOUS_ATTRIBUTE else NOT_HIDDEN
    }
    var tagEnd = tag + 1
    while (tagEnd < name && this[tagEnd].isTagChar()) tagEnd++
    if (style) {
        if (tagEnd < tag + 4 || !matchesAt(tag, "span") || this[tag + 4].isWord()) return NOT_HIDDEN
        tagEnd = tag + 4
    }
    if (!this[tagEnd - 1].isWord() || this[tagEnd] > '\u007f') return AMBIGUOUS_ATTRIBUTE
    return closingTag(tag, tagEnd - tag, end)
}

private fun String.closingTag(tag: Int, tagLength: Int, end: Int): Int {
    val close = indexOf('>', end)
    if (close < 0) return UNTERMINATED_TAG
    val closing = indexOf('<', tag)
    val afterName = closing + 2 + tagLength
    if (closing <= close || afterName >= length || this[closing + 1] != '/' ||
        !regionMatches(closing + 2, this, tag, tagLength, ignoreCase = true)
    ) return AMBIGUOUS_ATTRIBUTE
    val last = skipHtmlSpace(afterName)
    return if (last < length && this[last] == '>') last else AMBIGUOUS_ATTRIBUTE
}

private fun String.nextAttribute(from: Int): Int {
    var equals = indexOf('=', from)
    while (equals > 0) {
        val c = this[equals - 1]
        if (c == 's' || c == 'e' || c == 'S' || c == 'E' || c == '\u017f' || c.isHtmlSpace()) return equals
        equals = indexOf('=', equals + 1)
    }
    return -1
}

private fun Char.isQuote() = this == '"' || this == '\''

private fun Char.isTagChar() = asciiLower() in 'a'..'z' || this in '0'..'9' || this == '_' || this == ':' || this == '-'

private const val NOT_HIDDEN = -1
private const val AMBIGUOUS_ATTRIBUTE = -2
private const val UNTERMINATED_TAG = -3

private fun String.attributeEnd(start: Int, style: Boolean): Int {
    var i = start
    if (!style && matchesAt(start, "jammer") && start + 6 < length && this[start + 6] == this[start - 1]) return start + 6
    var matched = false
    while (i < length && !this[i].isQuote()) {
        val c = this[i]
        if (c == '>' || c == '<') return AMBIGUOUS_ATTRIBUTE
        if (!matched && c.asciiLower() == (if (style) 'd' else 'j') && !this[i - 1].isWord()) {
            if (style && matchesAt(i, "display")) {
                val colon = skipHtmlSpace(i + 7)
                if (colon < length && this[colon] == ':') {
                    val none = skipHtmlSpace(colon + 1)
                    matched = matchesAt(none, "none") && none + 4 < length && !this[none + 4].isWord()
                }
            } else if (!style && matchesAt(i, "jammer")) {
                matched = i + 6 < length && !this[i + 6].isWord()
            }
        }
        i++
    }
    return if (matched && i < length && this[i] == this[start - 1]) i else NOT_HIDDEN
}

private object OverlappingTags {
    val hiddenPostSpan = Regex(
        """<span\b(?=[^>]*\bstyle\s*=\s*([\"'])[^\"']*\bdisplay\s*:\s*none\b[^\"']*+\1)[^>]*+>[\s\S]*?</span\s*>""",
        RegexOption.IGNORE_CASE,
    )
    val postJammerElement = Regex(
        """<([a-z][\w:-]*)\b(?=[^>]*\bclass\s*=\s*([\"'])[^\"']*\bjammer\b[^\"']*+\2)[^>]*+>[\s\S]*?</\1\s*>""",
        RegexOption.IGNORE_CASE,
    )
}

private fun sanitizeOverlappingTags(html: String): String {
    var sanitized = html
    do {
        val previousLength = sanitized.length
        if (sanitized.contains("<span", ignoreCase = true) && sanitized.contains("display", ignoreCase = true)) {
            sanitized = OverlappingTags.hiddenPostSpan.replace(sanitized, "")
        }
        if (sanitized.contains("jammer", ignoreCase = true)) {
            sanitized = OverlappingTags.postJammerElement.replace(sanitized, "")
        }
    } while (sanitized.length != previousLength)
    return sanitized
}
