package com.yamibo.pocket300.ui.editor

import java.util.regex.Pattern

private val unicodeEntityDigits = Pattern.compile("\\d").matcher("１").matches()

internal fun decodeEditorEntities(value: String): String {
    var start = value.indexOf('&')
    if (start < 0) return value
    val result = StringBuilder(value.length)
    var cursor = 0
    while (start >= 0) {
        var end = start + 1
        val code = when {
            value.startsWith("amp;", end) -> { end += 4; '&'.code }
            value.startsWith("lt;", end) -> { end += 3; '<'.code }
            value.startsWith("gt;", end) -> { end += 3; '>'.code }
            value.startsWith("quot;", end) -> { end += 5; '"'.code }
            value.startsWith("apos;", end) -> { end += 5; '\''.code }
            value.startsWith("nbsp;", end) -> { end += 5; '\u00a0'.code }
            end < value.length && value[end] == '#' -> {
                end++
                val hex = end < value.length && (value[end] == 'x' || value[end] == 'X')
                if (hex) end++
                val radix = if (hex) 16 else 10
                val limit = end + if (hex) 6 else 7
                var number = 0
                while (end < value.length && end < limit) {
                    val ch = value[end]
                    if (ch > '\u007f' && (hex || !unicodeEntityDigits)) break
                    val digit = Character.digit(ch, radix)
                    if (digit < 0) break
                    number = number * radix + digit
                    end++
                }
                if (end < value.length && value[end] == ';') { end++; number } else 0
            }
            else -> 0
        }
        if (code in 1..0x10ffff && code !in 0xd800..0xdfff) {
            result.append(value, cursor, start).appendCodePoint(code)
            cursor = end
        }
        start = value.indexOf('&', start + 1)
    }
    if (cursor == 0) return value
    return result.append(value, cursor, value.length).toString()
}

internal fun Char.isHtmlNameChar(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_' || this == ':' || this == '-'

private fun Char.isHtmlSpace(): Boolean = this == ' ' || this in '\t'..'\r'

internal class EditorAttributes {
    var aid: String? = null
    var smiley: String? = null
    private var srcStart = -1
    private var srcEnd = 0

    fun imageSource(html: String): String? =
        if (srcStart < 0) null else decodeEditorEntities(html.substring(srcStart, srcEnd))

    var href: String? = null
    var align: String? = null
    var color: String? = null
    var size: String? = null
    var css: EditorCss? = null
    private var lastStyle: String? = null
    private var lastCss: EditorCss? = null

    private fun style(html: String, from: Int, to: Int): EditorCss {
        val previous = lastStyle
        if (previous != null && previous.length == to - from && html.regionMatches(from, previous, 0, previous.length)) {
            return lastCss!!
        }
        val raw = html.substring(from, to)
        lastStyle = raw
        return parseCss(decodeEditorEntities(raw)).also { lastCss = it }
    }

    fun read(html: String, start: Int, end: Int) {
        aid = null
        smiley = null
        srcStart = -1
        href = null
        align = null
        color = null
        size = null
        var styleStart = -1
        var styleEnd = -1
        var i = start
        while (i < end) {
            if (!html[i].isHtmlNameChar()) { i++; continue }
            val name = i++
            while (i < end && html[i].isHtmlNameChar()) i++
            val length = i - name
            while (i < end && html[i].isHtmlSpace()) i++
            if (i == end || html[i] != '=') continue
            i++
            while (i < end && html[i].isHtmlSpace()) i++
            if (i == end) break
            val quote = html[i]
            val stop = if (quote == '"' || quote == '\'') html.indexOf(quote, i + 1) else -1
            val from: Int
            val to: Int
            if (stop in 0 until end) {
                from = i + 1
                to = stop
                i = stop + 1
            } else {
                from = i
                while (i < end && !html[i].isHtmlSpace() && html[i] != '>') i++
                if (from == i) continue
                to = i
            }
            fun value() = decodeEditorEntities(html.substring(from, to))
            when (length) {
                3 -> if (html.asciiMatches(name, "src")) {
                    srcStart = from
                    srcEnd = to
                }
                4 -> when {
                    html.asciiMatches(name, "href") -> href = value()
                    html.asciiMatches(name, "size") -> size = value()
                }
                5 -> when {
                    html.asciiMatches(name, "style") -> {
                        styleStart = from
                        styleEnd = to
                    }
                    html.asciiMatches(name, "align") -> align = value().lowercase()
                    html.asciiMatches(name, "color") -> color = value()
                }
                8 -> if (html.asciiMatches(name, "data-aid")) aid = value()
                11 -> if (html.asciiMatches(name, "data-smiley")) smiley = value()
            }
        }
        css = if (styleStart >= 0) style(html, styleStart, styleEnd) else null
    }
}

private val fontPixels = intArrayOf(10, 13, 16, 18, 24, 32, 48)
private val fontKeywords = mapOf(
    "xx-small" to 1,
    "x-small" to 1,
    "small" to 2,
    "medium" to 3,
    "large" to 4,
    "x-large" to 5,
    "xx-large" to 6,
    "xxx-large" to 7,
)

internal class EditorCss {
    var align: String? = null
    var weight: String? = null
    var fontStyle: String? = null
    var decoration: String? = null
    var decorationLine: String? = null
    var color: String? = null
    var normalizedColor: String? = null
    var fontSize: Int? = null
}

private fun parseCss(style: String): EditorCss {
    val css = EditorCss()
    var start = 0
    while (start < style.length) {
        val separator = style.indexOf(';', start)
        val end = if (separator < 0) style.length else separator
        var colon = start
        while (colon < end && style[colon] != ':') colon++
        if (colon < end) {
            val valueStart = colon + 1
            fun value(): String = style.trimmedLowercase(valueStart, end)
            var name = start
            var stop = colon
            while (name < stop && style[name].isWhitespace()) name++
            while (stop > name && style[stop - 1].isWhitespace()) stop--
            fun matches(key: String) = stop - name == key.length && style.asciiMatches(name, key)
            when {
                matches("color") -> css.color = value()
                matches("font-size") -> {
                    val size = value()
                    css.fontSize = fontKeywords[size] ?: size.takeIf { it.endsWith("px") }
                        ?.removeSuffix("px")?.toIntOrNull()?.let { px ->
                            fontPixels.indices.minBy { kotlin.math.abs(fontPixels[it] - px) } + 1
                        }
                }
                matches("text-align") -> css.align = value()
                matches("font-weight") -> css.weight = value()
                matches("font-style") -> css.fontStyle = value()
                matches("text-decoration") -> css.decoration = value()
                matches("text-decoration-line") -> css.decorationLine = value()
            }
        }
        start = end + 1
    }
    css.normalizedColor = normalizedColor(css.color)
    return css
}

private fun String.trimmedLowercase(start: Int, end: Int): String {
    var from = start
    var to = end
    while (from < to && this[from].isWhitespace()) from++
    while (to > from && this[to - 1].isWhitespace()) to--
    return substring(from, to).lowercase()
}
