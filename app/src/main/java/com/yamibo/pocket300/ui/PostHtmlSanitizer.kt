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
    var open = html.indexOf('<')
    var previous = -1
    var cursor = 0
    var output: StringBuilder? = null
    while (open >= 0) {
        val block = html.blockAt(open + 1)
        if (block == null || only != null && block != only) {
            previous = open
            open = html.indexOf('<', open + 1)
            continue
        }
        if (only == null && previous >= cursor && html.indexOf('>', previous) >= open) {
            return stripInOrder(html)
        }
        val closing = block.closing
        val content = open + 1 + block.prefix.length
        val close = if (block == HiddenBlock.Comment) {
            val end = html.indexOf(closing, content)
            if (only == null && (end < 0 || html.indexOf('<', content) in content until end)) {
                return stripInOrder(html)
            }
            end
        } else {
            val tagEnd = html.indexOf('>', content)
            if (tagEnd < 0) break
            var next = html.indexOf('<', content)
            while (next >= 0 && (next < tagEnd || !html.matchesAt(next, closing))) {
                if (only == null) return stripInOrder(html)
                next = html.indexOf('<', next + 1)
            }
            next
        }
        if (close < 0 && only != null) break
        val builder = output ?: StringBuilder(html.length).also { output = it }
        builder.append(html, cursor, open)
        if (close < 0) return builder.toString()
        cursor = close + closing.length
        open = html.indexOf('<', cursor)
    }
    return output?.append(html, cursor, html.length)?.toString() ?: html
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
