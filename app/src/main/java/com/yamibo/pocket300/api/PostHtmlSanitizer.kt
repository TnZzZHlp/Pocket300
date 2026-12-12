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
    var output: StringBuilder? = null
    var index = firstTag
    while (true) {
        val equals = html.indexOf('=', index)
        if (equals < 0) break
        index = equals + 1
        var nameEnd = equals
        while (nameEnd > 0 && html[nameEnd - 1].isHtmlSpace()) nameEnd--
        val name = nameEnd - 5
        if (name <= firstTag) continue
        val style = html.matchesAt(name, "style")
        if ((!style && !html.matchesAt(name, "class")) || html[name - 1].isWord()) continue
        val quote = html.skipHtmlSpace(index)
        if (quote == html.length || !html[quote].isQuote()) continue
        val end = html.attributeEnd(quote + 1, style)
        if (end == -1) continue
        if (end == AMBIGUOUS_ATTRIBUTE) return sanitizeOverlappingTags(html)

        val open = html.lastIndexOf('<', name - 1)
        if (open < cursor || html.indexOf('>', open) < name) continue
        val previous = html.lastIndexOf('<', open - 1)
        if (previous >= cursor && html.indexOf('>', previous) >= open) return sanitizeOverlappingTags(html)
        val tag = open + 1
        if (tag == name) continue
        if (html[tag].asciiLower() !in 'a'..'z') {
            if (html[tag] > '\u007f') return sanitizeOverlappingTags(html)
            continue
        }
        var tagEnd = tag + 1
        while (tagEnd < name && html[tagEnd].isTagChar()) tagEnd++
        if (style && (tagEnd < tag + 4 || !html.matchesAt(tag, "span") || html[tag + 4].isWord())) continue
        if (style) tagEnd = tag + 4
        if (!html[tagEnd - 1].isWord() || html[tagEnd] > '\u007f') return sanitizeOverlappingTags(html)
        val close = html.indexOf('>', end)
        if (close < 0) break
        val closing = html.indexOf('<', open + 1)
        val afterName = closing + 2 + tagEnd - tag
        if (closing <= close || afterName >= html.length || html[closing + 1] != '/' ||
            !html.regionMatches(closing + 2, html, tag, tagEnd - tag, ignoreCase = true)
        ) return sanitizeOverlappingTags(html)
        val last = html.skipHtmlSpace(afterName)
        if (last == html.length || html[last] != '>') return sanitizeOverlappingTags(html)
        val builder = output ?: StringBuilder(html.length).also { output = it }
        builder.append(html, cursor, open)
        cursor = last + 1
        index = cursor
    }
    return output?.append(html, cursor, html.length)?.toString() ?: html
}

private fun Char.isQuote() = this == '"' || this == '\''

private fun Char.isTagChar() = asciiLower() in 'a'..'z' || this in '0'..'9' || this == '_' || this == ':' || this == '-'

private const val AMBIGUOUS_ATTRIBUTE = -2

private fun String.attributeEnd(start: Int, style: Boolean): Int {
    var i = start
    var matched = false
    while (i < length && !this[i].isQuote()) {
        val c = this[i]
        if (c == '>' || c == '<') return AMBIGUOUS_ATTRIBUTE
        if (!matched && !this[i - 1].isWord()) {
            if (style && c.asciiLower() == 'd' && matchesAt(i, "display")) {
                val colon = skipHtmlSpace(i + 7)
                if (colon < length && this[colon] == ':') {
                    val none = skipHtmlSpace(colon + 1)
                    matched = matchesAt(none, "none") && none + 4 < length && !this[none + 4].isWord()
                }
            } else if (!style && c.asciiLower() == 'j' && matchesAt(i, "jammer")) {
                matched = i + 6 < length && !this[i + 6].isWord()
            }
        }
        i++
    }
    return if (matched && i < length && this[i] == this[start - 1]) i else -1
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
