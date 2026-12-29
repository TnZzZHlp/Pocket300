package com.yamibo.pocket300.ui

import com.yamibo.pocket300.html.asciiLower
import com.yamibo.pocket300.html.isWord
import com.yamibo.pocket300.html.matchesAt

private enum class HiddenBlock(val prefix: String, val closing: String) {
    Style("style", "</style>"),
    Script("script", "</script>"),
    NoScript("noscript", "</noscript>"),
    Comment("!--", "-->"),
}

internal fun sanitizePostHtml(html: String): String = stripBlocks(html, null)

private fun String.nextBlockCandidate(start: Int): Int {
    var i = indexOf('<', start)
    while (i >= 0 && i < lastIndex) {
        when (this[i + 1]) {
            's', 'S', '\u017f', 'n', 'N', '!' -> return i
        }
        i = indexOf('<', i + 1)
    }
    return -1
}

private fun String.blockAt(name: Int): HiddenBlock? {
    if (name >= length) return null
    val block = when (this[name].asciiLower()) {
        's', '\u017f' -> when {
            matchesAt(name, "script") -> HiddenBlock.Script
            matchesAt(name, "style") -> HiddenBlock.Style
            else -> return null
        }
        'n' -> if (matchesAt(name, "noscript")) HiddenBlock.NoScript else return null
        '!' -> return if (startsWith("!--", name)) HiddenBlock.Comment else null
        else -> return null
    }
    val boundary = name + block.prefix.length
    return if (boundary < length && !this[boundary].isWord()) block else null
}

private fun stripBlocks(html: String, only: HiddenBlock?): String {
    var open = html.nextBlockCandidate(0)
    var cursor = 0
    var output: CharArray? = null
    var size = 0
    while (open >= 0) {
        val block = html.blockAt(open + 1)
        if (block == null || only != null && block != only) {
            open = html.nextBlockCandidate(open + 1)
            continue
        }
        if (only == null) {
            val previous = html.lastIndexOf('<', open - 1)
            if (previous >= cursor && html.indexOf('>', previous) >= open) return stripInOrder(html)
        }
        val closing = block.closing
        val content = open + 1 + block.prefix.length
        val close = if (block == HiddenBlock.Comment) {
            val end = html.indexOf(closing, content)
            if (only == null) {
                if (end < 0) return stripInOrder(html)
                var inner = html.indexOf('<', content)
                while (inner in content until end) {
                    val c = html[inner + 1]
                    if (c == 's' || c == 'S' || c == '\u017f' || c == 'n' || c == 'N') {
                        val nested = html.blockAt(inner + 1)
                        if (nested != null && nested.ordinal < block.ordinal) return stripInOrder(html)
                    }
                    inner = html.indexOf('<', inner + 1)
                }
            }
            end
        } else {
            val tagEnd = html.indexOf('>', content)
            if (tagEnd < 0) break
            var next = html.indexOf('<', content)
            while (next >= 0 && (next < tagEnd || !html.matchesAt(next, closing))) {
                if (only == null && block != HiddenBlock.Style && next + 1 < html.length) {
                    val c = html[next + 1]
                    if (c == 's' || c == 'S' || c == '\u017f') {
                        val nested = html.blockAt(next + 1)
                        if (nested != null && nested.ordinal < block.ordinal) return stripInOrder(html)
                    }
                }
                next = html.indexOf('<', next + 1)
            }
            next
        }
        if (close < 0 && only != null) break
        if (close < 0 && output == null) return html.substring(0, open)
        val buffer = output ?: CharArray(html.length - (close + closing.length - open)).also { output = it }
        html.toCharArray(buffer, size, cursor, open)
        size += open - cursor
        if (close < 0) return buffer.concatToString(0, size)
        cursor = close + closing.length
        open = html.nextBlockCandidate(cursor)
    }
    if (output == null) return html
    html.toCharArray(output, size, cursor, html.length)
    return output.concatToString(0, size + (html.length - cursor))
}

private fun stripInOrder(html: String): String {
    var result = html
    for (block in HiddenBlock.entries) result = stripBlocks(result, block)
    var open = result.indexOf('<')
    while (open >= 0) {
        val block = result.blockAt(open + 1)
        if (block != null && block != HiddenBlock.Comment && result.indexOf('>', open) >= 0) {
            return result.substring(0, open)
        }
        open = result.indexOf('<', open + 1)
    }
    return result
}
