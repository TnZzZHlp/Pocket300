package com.yamibo.pocket300.ui.editor

import java.net.URI
import java.util.regex.Pattern

object BbcodeConverter {
    fun htmlToBbcode(html: String): String {
        val nodes = parseEditorHtml(html)
        if (nodes.none(EditorNode::hasContent)) return ""
        return buildString { nodes.forEach { appendBbcode(it) } }.trim()
    }

    fun bbcodeToHtml(
        bbcode: String,
        smileyUrlByCode: Map<String, String> = emptyMap(),
        attachmentUrlById: Map<Int, String> = emptyMap(),
    ): String = BbcodeHtml(smileyUrlByCode, attachmentUrlById).render(parseBbcode(bbcode))

    fun extractAttachmentIds(bbcode: String): List<Int> = scanAttachmentIds(bbcode)
}

private val smileyCode = Pattern.compile("""\{:[^{}:\s]+:\}""")
private const val HEX_DIGITS = "0123456789abcdef"
private val unicodeRgbColor = Pattern.compile(
    """rgb\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)""",
    Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
)
private val rgbVerticalTabIsSpace = unicodeRgbColor.matcher("rgb(\u000b0,0,0)").matches()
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
private val textAlignments = setOf("left", "center", "right")

internal fun normalizedColor(color: String?): String? {
    if (color.isNullOrEmpty()) return null
    if (color[0] == '#') {
        val short = color.length == 4
        if (!short && color.length != 7) return null
        var packed = 0
        var uppercase = false
        for (index in 1 until color.length) {
            val ch = color[index]
            val digit = when (ch) {
                in '0'..'9' -> ch - '0'
                in 'a'..'f' -> ch - 'a' + 10
                in 'A'..'F' -> {
                    uppercase = true
                    ch - 'A' + 10
                }
                else -> return null
            }
            packed = if (short) (packed shl 8) or (digit * 17) else (packed shl 4) or digit
        }
        return if (short || uppercase) rgbHex(packed) else color
    }
    if (color.length < 10 || color.last() != ')' || !color.startsWith("rgb(", ignoreCase = true)) return null
    val end = color.lastIndex
    var cursor = 4
    var packed = 0
    var inRange = true
    for (channel in 0..2) {
        while (cursor < end && color[cursor].isRgbSpace()) cursor++
        val start = cursor
        var value = 0
        while (cursor < end && color[cursor] in '0'..'9') {
            if (cursor - start == 3) return null
            value = value * 10 + (color[cursor++] - '0')
        }
        val hasDigits = cursor != start
        while (cursor < end && color[cursor].isRgbSpace()) cursor++
        if (color[cursor] > '\u007f') return normalizeUnicodeRgb(color)
        if (!hasDigits || color[cursor] != (if (channel == 2) ')' else ',')) return null
        cursor++
        if (value > 255) inRange = false
        packed = (packed shl 8) or value
    }
    return if (cursor == color.length && inRange) rgbHex(packed) else null
}

private fun Char.isRgbSpace(): Boolean =
    this == ' ' || (this in '\t'..'\r' && (this != '\u000b' || rgbVerticalTabIsSpace))

private fun normalizeUnicodeRgb(color: String): String? {
    val matcher = unicodeRgbColor.matcher(color)
    if (!matcher.matches()) return null
    val red = matcher.group(1)!!.toInt()
    val green = matcher.group(2)!!.toInt()
    val blue = matcher.group(3)!!.toInt()
    return if (red <= 255 && green <= 255 && blue <= 255) rgbHex((red shl 16) or (green shl 8) or blue) else null
}

private fun rgbHex(packed: Int): String {
    val chars = CharArray(7)
    chars[0] = '#'
    for (index in 1..6) chars[index] = HEX_DIGITS[(packed ushr ((6 - index) * 4)) and 15]
    return chars.concatToString()
}

private fun discuzSize(size: String?): Int? = size?.toIntOrNull()?.takeIf { it in 1..7 }

internal fun editorHttpUrl(value: String): String? = runCatching { URI(value) }.getOrNull()
    ?.takeIf {
        (it.scheme.equals("https", ignoreCase = true) || it.scheme.equals("http", ignoreCase = true)) &&
            it.host != null && it.userInfo == null
    }
    ?.let { value }

private fun bbcodeUrl(value: String): String? = if ('[' in value || ']' in value) null else editorHttpUrl(value)

private fun isSmiley(value: String): Boolean = smileyCode.matcher(value).matches()

private fun EditorNode.hasContent(): Boolean = when (tag) {
    "" -> value.any { it != '\u200b' && !it.isWhitespace() }
    "img" -> attributes["data-aid"]?.toIntOrNull()?.let { it > 0 } == true ||
        attributes["data-smiley"]?.let(::isSmiley) == true || attributes["src"]?.let(::bbcodeUrl) != null
    else -> children.any(EditorNode::hasContent)
}

private fun StringBuilder.breakLine() {
    if (isNotEmpty() && last() != '\n') append('\n')
}

private fun StringBuilder.appendBbcode(node: EditorNode, inList: Boolean = false) {
    val tag = node.tag
    val attrs = node.attributes
    when (tag) {
        "" -> { append(node.value.replace('\u00a0', ' ').replace("\u200b", "")); return }
        "br" -> { append('\n'); return }
        "img" -> {
            val aid = attrs["data-aid"]?.toIntOrNull()?.takeIf { it > 0 }
            if (aid != null) append("[attach]").append(aid).append("[/attach]")
            else {
                val smiley = attrs["data-smiley"]?.takeIf(::isSmiley)
                if (smiley != null) append(smiley)
                else attrs["src"]?.let(::bbcodeUrl)?.let { append("[img]").append(it).append("[/img]") }
            }
            return
        }
        "pre" -> {
            append("[code]")
            node.appendPlainTextTo(this)
            append("[/code]")
            return
        }
    }
    val css = attrs["style"]?.let(::parseCss)
    val quote = tag == "blockquote"
    val url = if (tag == "a") attrs["href"]?.let(::bbcodeUrl) else null
    val align = (attrs["align"]?.lowercase() ?: css?.align ?: "center".takeIf { tag == "center" })
        ?.takeIf { it in textAlignments }
    val weight = css?.weight
    val bold = tag == "b" || tag == "strong" || weight == "bold" || (weight?.toIntOrNull() ?: 0) >= 600
    val style = css?.fontStyle
    val italic = tag == "i" || tag == "em" || style == "italic" || style == "oblique"
    val decoration = css?.decoration
    val decorationLine = css?.decorationLine
    val underline = tag == "u" || decoration?.contains("underline") == true || decorationLine?.contains("underline") == true
    val strike = tag == "s" || tag == "strike" || tag == "del" ||
        decoration?.contains("line-through") == true || decorationLine?.contains("line-through") == true
    val color = normalizedColor(css?.color ?: attrs["color"])
    val size = discuzSize(attrs["size"]) ?: css?.size?.let { cssSize ->
        fontKeywords[cssSize] ?: cssSize.takeIf { it.endsWith("px") }
            ?.removeSuffix("px")?.toIntOrNull()?.let { px ->
                fontPixels.indices.minBy { kotlin.math.abs(fontPixels[it] - px) } + 1
            }
    }
    val list = tag == "ul" || tag == "ol"
    val block = align == null && (tag == "p" || tag == "div" || tag == "center")
    val item = tag == "li"
    if (block) breakLine()
    val start = length
    if (item && inList) append("[*]")
    val formatStart = length
    if (quote) append("[quote]")
    if (url != null) append("[url=").append(url).append(']')
    if (align != null) append("[align=").append(align).append(']')
    if (bold) append("[b]")
    if (italic) append("[i]")
    if (underline) append("[u]")
    if (strike) append("[s]")
    if (color != null) append("[color=").append(color).append(']')
    if (size != null) append("[size=").append(size).append(']')
    if (list) append(if (tag == "ol") "[list=1]" else "[list]")
    val contentStart = length
    node.children.forEach { appendBbcode(it, inList || list) }
    if (length == contentStart && (contentStart != formatStart || !item)) setLength(start)
    else {
        if (list) append("[/list]")
        if (size != null) append("[/size]")
        if (color != null) append("[/color]")
        if (strike) append("[/s]")
        if (underline) append("[/u]")
        if (italic) append("[/i]")
        if (bold) append("[/b]")
        if (align != null) append("[/align]")
        if (url != null) append("[/url]")
        if (quote) append("[/quote]")
    }
    if (block) breakLine()
}

private class EditorCss {
    var align: String? = null
    var weight: String? = null
    var fontStyle: String? = null
    var decoration: String? = null
    var decorationLine: String? = null
    var color: String? = null
    var size: String? = null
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
            when (style.trimmedLowercase(start, colon)) {
                "text-align" -> css.align = value()
                "font-weight" -> css.weight = value()
                "font-style" -> css.fontStyle = value()
                "text-decoration" -> css.decoration = value()
                "text-decoration-line" -> css.decorationLine = value()
                "color" -> css.color = value()
                "font-size" -> css.size = value()
            }
        }
        start = end + 1
    }
    return css
}

private fun String.trimmedLowercase(start: Int, end: Int): String {
    var from = start
    var to = end
    while (from < to && this[from].isWhitespace()) from++
    while (to > from && this[to - 1].isWhitespace()) to--
    return substring(from, to).lowercase()
}

private class BbcodeHtml(
    private val smileys: Map<String, String>,
    private val attachments: Map<Int, String>,
) {
    fun render(nodes: List<EditorNode>): String = buildString { nodes.forEach { appendNode(it) } }

    private fun StringBuilder.appendNode(node: EditorNode) {
        val arg = node.value
        fun wrap(open: String, close: String) {
            append(open)
            node.children.forEach { appendNode(it) }
            append(close)
        }
        when (node.tag) {
            "" -> appendText(arg)
            "b" -> wrap("<b>", "</b>")
            "i" -> wrap("<i>", "</i>")
            "u" -> wrap("<u>", "</u>")
            "s" -> wrap("<s>", "</s>")
            "quote" -> wrap("<blockquote>", "</blockquote>")
            "code" -> {
                append("<pre><code>")
                appendEscapedHtml(arg)
                append("</code></pre>")
            }
            "color" -> {
                val color = normalizedColor(arg)
                if (color == null) wrap("", "")
                else {
                    append("<font color=\"").append(color)
                    wrap("\">", "</font>")
                }
            }
            "size" -> {
                val size = discuzSize(arg)
                if (size == null) wrap("", "")
                else {
                    append("<font size=\"").append(size)
                    wrap("\">", "</font>")
                }
            }
            "align" -> {
                val align = arg.lowercase()
                if (align !in textAlignments) wrap("", "")
                else {
                    append("<div style=\"text-align:").append(align)
                    wrap("\">", "</div>")
                }
            }
            "url" -> {
                val url = bbcodeUrl(arg.ifEmpty { node.plainText() })
                if (url != null) {
                    append("<a href=\"")
                    appendEscapedHtml(url)
                    wrap("\">", "</a>")
                } else wrap("", "")
            }
            "img" -> {
                val url = bbcodeUrl(arg)
                if (url != null) {
                    append("<img src=\"")
                    appendEscapedHtml(url)
                    append("\">")
                } else {
                    append("[img]")
                    appendText(arg)
                    append("[/img]")
                }
            }
            "attach" -> {
                val aid = arg.toIntOrNull()?.takeIf { it > 0 }
                val url = attachments[aid]?.let(::editorHttpUrl)
                if (aid != null && url != null) {
                    append("<img class=\"attachment\" data-aid=\"").append(aid).append("\" src=\"")
                    appendEscapedHtml(url)
                    append("\">")
                } else {
                    append("[attach]")
                    appendText(arg)
                    append("[/attach]")
                }
            }
            "list" -> {
                val ordered = arg == "1"
                append(if (ordered) "<ol>" else "<ul>")
                var item = false
                node.children.forEach {
                    if (it.tag == "*") {
                        if (item) append("</li>")
                        append("<li>")
                        item = true
                    } else if (item || it.tag != "" || it.value.isNotBlank()) {
                        if (!item) append("<li>")
                        item = true
                        appendNode(it)
                    }
                }
                if (item) append("</li>")
                append(if (ordered) "</ol>" else "</ul>")
            }
            "*" -> append("[*]")
        }
    }

    private fun StringBuilder.appendText(value: String) {
        if ("{:" !in value) {
            appendEscapedHtml(value, lineBreaks = true)
            return
        }
        val matcher = smileyCode.matcher(value)
        var start = 0
        while (matcher.find()) {
            val from = matcher.start()
            val to = matcher.end()
            appendEscapedHtml(value, start, from, lineBreaks = true)
            val url = smileys[matcher.group()]?.let(::editorHttpUrl)
            if (url == null) {
                append("<span data-smiley-pending=\"")
                appendEscapedHtml(value, from, to)
                append("\">")
                appendEscapedHtml(value, from, to)
                append("</span>")
            } else {
                append("<img class=\"smiley\" data-smiley=\"")
                appendEscapedHtml(value, from, to)
                append("\" src=\"")
                appendEscapedHtml(url)
                append("\">")
            }
            start = to
        }
        appendEscapedHtml(value, start, lineBreaks = true)
    }
}

internal fun htmlEscape(value: String): String = buildString(value.length) { appendEscapedHtml(value) }

private fun StringBuilder.appendEscapedHtml(
    value: String,
    start: Int = 0,
    end: Int = value.length,
    lineBreaks: Boolean = false,
) {
    var runStart = start
    for (index in start until end) {
        val escaped = when (value[index]) {
            '&' -> "&amp;"
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            '\'' -> "&#39;"
            '\n' -> if (lineBreaks) "<br>" else continue
            else -> continue
        }
        if (index > runStart) append(value, runStart, index)
        append(escaped)
        runStart = index + 1
    }
    if (runStart < end) append(value, runStart, end)
}
