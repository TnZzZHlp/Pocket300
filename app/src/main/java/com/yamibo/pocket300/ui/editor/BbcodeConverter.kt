package com.yamibo.pocket300.ui.editor

import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import java.net.URI
import java.util.regex.Pattern

object BbcodeConverter {
    fun htmlToBbcode(html: String): String = editorHtmlToBbcode(html)

    fun bbcodeToHtml(
        bbcode: String,
        smileyUrlByCode: Map<String, String> = emptyMap(),
        attachmentUrlById: Map<Int, String> = emptyMap(),
    ): String = BbcodeHtml(bbcode, smileyUrlByCode, attachmentUrlById).render()

    fun extractAttachmentIds(bbcode: String): List<Int> = scanAttachmentIds(bbcode)
}

private val smileyCode = Pattern.compile("""\{:[^{}:\s]+:\}""")
private const val HEX_DIGITS = "0123456789abcdef"
private val unicodeRgbColor = Pattern.compile(
    """rgb\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)""",
    Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
)
private val rgbVerticalTabIsSpace = unicodeRgbColor.matcher("rgb(\u000b0,0,0)").matches()
internal val textAlignments = setOf("left", "center", "right")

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

internal fun discuzSize(size: String?): Int? = size?.toIntOrNull()?.takeIf { it in 1..7 }

internal fun editorHttpUrl(value: String): String? {
    if (value.isSimpleEditorUrl()) return value
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    return value.takeIf {
        (uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)) &&
            uri.host != null && uri.userInfo == null
    }
}

private fun String.isSimpleEditorUrl(start: Int = 0, end: Int = length): Boolean {
    if (end - start <= YAMIBO_ORIGIN.length || !startsWith("$YAMIBO_ORIGIN/", start)) return false
    for (i in start + YAMIBO_ORIGIN.length + 1 until end) {
        when (this[i]) {
            in 'a'..'z', in 'A'..'Z', in '0'..'9', '/', '.', '_', '-' -> continue
            else -> return false
        }
    }
    return true
}

internal fun bbcodeUrl(value: String): String? = if ('[' in value || ']' in value) null else editorHttpUrl(value)

internal fun isSmiley(value: String): Boolean = value.startsWith("{:") && smileyCode.matcher(value).matches()

private class BbcodeHtml(
    private val source: String,
    private val smileys: Map<String, String>,
    private val attachments: Map<Int, String>,
) {
    private class Frame {
        var tag = ""
        var start = 0
        var close = ""
        var item = false
        var plainUrl: StringBuilder? = null
        var linkStart = 0
    }

    private val out = StringBuilder(source.length + source.length / 2)
    private val stack = ArrayList<Frame>()
    private var nextSmiley = source.indexOf("{:")
    private var depth = 0
    private var implicitLinks = 0

    fun render(): String {
        scan(null)
        if (depth > 0) {
            val unmatched = IntArray(depth) { stack[it].start }
            out.setLength(0)
            depth = 0
            implicitLinks = 0
            nextSmiley = source.indexOf("{:")
            scan(unmatched)
        }
        return out.toString()
    }

    private fun scan(unmatched: IntArray?) {
        val token = BbcodeTokens(source)
        var cursor = 0
        var literal = 0
        while (token.next()) {
            val start = token.start
            if (cursor < start) text(cursor, start)
            cursor = token.end
            if (token.closing) {
                val parent = if (depth > 0) stack[depth - 1] else null
                if (parent != null && token.closes(parent.tag)) {
                    depth--
                    if (parent.item) out.append("</li>")
                    parent.plainUrl?.let {
                        implicitLinks--
                        val url = bbcodeUrl(it.toString())
                        if (url != null) {
                            out.insert(parent.linkStart, "<a href=\"" + htmlEscape(url) + "\">")
                            out.append("</a>")
                        }
                    }
                    out.append(parent.close)
                } else text(start, cursor)
                continue
            }
            val raw = token.rawTag()
            if (raw != null) {
                val end = token.consumeRaw(raw)
                if (end < 0) text(start, cursor)
                else {
                    beginItem()
                    appendRaw(raw, cursor, end)
                    cursor = token.end
                }
                continue
            }
            val tag = token.tag()
            if (tag.length == 1 && tag != "*" && !token.hasArg && depth < MAX_NESTING) {
                val end = token.consumeInline(tag[0])
                if (end >= 0) {
                    beginItem()
                    when (tag) {
                        "b" -> inlineText(cursor, end, "<b>", "</b>")
                        "i" -> inlineText(cursor, end, "<i>", "</i>")
                        "u" -> inlineText(cursor, end, "<u>", "</u>")
                        "s" -> inlineText(cursor, end, "<s>", "</s>")
                    }
                    cursor = token.end
                    continue
                }
            }
            val parent = if (depth > 0) stack[depth - 1] else null
            when {
                tag == "*" && !token.hasArg && parent?.tag == "list" -> {
                    if (parent.item) out.append("</li>")
                    out.append("<li>")
                    parent.item = true
                }
                tag == "" || tag == "*" || depth == MAX_NESTING ||
                    token.hasArg && (tag.length == 1 || tag == "quote") -> text(start, cursor)
                unmatched != null && literal < unmatched.size && unmatched[literal] == start -> {
                    literal++
                    text(start, cursor)
                    push("literal", start)
                }
                else -> {
                    beginItem()
                    val frame = push(tag, start)
                    frame.close = if (tag == "url" && token.hasArg && source.isSimpleEditorUrl(start + 5, cursor - 1)) {
                        out.append("<a href=\"").append(source, start + 5, cursor - 1).append("\">")
                        "</a>"
                    } else {
                        open(frame, token.argument())
                    }
                }
            }
        }
        if (cursor < source.length) text(cursor, source.length)
    }

    private fun inlineText(start: Int, end: Int, open: String, close: String) {
        out.append(open)
        if (implicitLinks == 0) out.appendText(start, end) else text(start, end)
        out.append(close)
    }

    private fun push(tag: String, start: Int): Frame {
        if (depth == stack.size) stack.add(Frame())
        val frame = stack[depth++]
        frame.tag = tag
        frame.start = start
        frame.close = ""
        frame.item = false
        frame.plainUrl = null
        return frame
    }

    private fun beginItem() {
        if (depth == 0) return
        val parent = stack[depth - 1]
        if (parent.tag == "list" && !parent.item) {
            out.append("<li>")
            parent.item = true
        }
    }

    private fun text(start: Int, end: Int) {
        if (implicitLinks > 0) {
            for (i in 0 until depth) stack[i].plainUrl?.append(source, start, end)
        }
        if (depth > 0) {
            val parent = stack[depth - 1]
            if (parent.tag == "list" && !parent.item) {
                var i = start
                while (i < end && source[i].isWhitespace()) i++
                if (i == end) return
                beginItem()
            }
        }
        out.appendText(start, end)
    }

    private fun open(frame: Frame, arg: String): String {
        when (frame.tag) {
            "b" -> { out.append("<b>"); return "</b>" }
            "i" -> { out.append("<i>"); return "</i>" }
            "u" -> { out.append("<u>"); return "</u>" }
            "s" -> { out.append("<s>"); return "</s>" }
            "quote" -> { out.append("<blockquote>"); return "</blockquote>" }
            "color" -> {
                val color = normalizedColor(arg) ?: return ""
                out.append("<font color=\"").append(color).append("\">")
                return "</font>"
            }
            "size" -> {
                val size = discuzSize(arg) ?: return ""
                out.append("<font size=\"").append(size).append("\">")
                return "</font>"
            }
            "align" -> {
                val align = arg.lowercase()
                if (align !in textAlignments) return ""
                out.append("<div style=\"text-align:").append(align).append("\">")
                return "</div>"
            }
            "url" -> {
                if (arg.isEmpty()) {
                    frame.plainUrl = StringBuilder()
                    frame.linkStart = out.length
                    implicitLinks++
                    return ""
                }
                val url = bbcodeUrl(arg) ?: return ""
                out.append("<a href=\"")
                out.appendEscapedHtml(url)
                out.append("\">")
                return "</a>"
            }
            "list" -> {
                if (arg == "1") { out.append("<ol>"); return "</ol>" }
                out.append("<ul>")
                return "</ul>"
            }
            else -> return ""
        }
    }

    private fun appendRaw(raw: BbRawTag, start: Int, end: Int) {
        if (raw == BbRawTag.CODE) {
            out.append("<pre><code>")
            out.appendEscapedHtml(source, start, end)
            out.append("</code></pre>")
            return
        }
        var from = start
        var to = end
        while (from < to && source[from].isWhitespace()) from++
        while (to > from && source[to - 1].isWhitespace()) to--
        if (raw == BbRawTag.IMG) {
            if (source.isSimpleEditorUrl(from, to)) {
                out.append("<img src=\"").append(source, from, to).append("\">")
                return
            }
            val url = bbcodeUrl(source.substring(from, to))
            if (url != null) {
                out.append("<img src=\"")
                out.appendEscapedHtml(url)
                out.append("\">")
                return
            }
            out.append("[img]")
        } else {
            if (attachments.isNotEmpty()) {
                val aid = source.attachmentId(from, to)
                val url = if (aid > 0) attachments[aid] else null
                val simple = url != null && url.isSimpleEditorUrl()
                if (url != null && (simple || editorHttpUrl(url) != null)) {
                    out.append("<img class=\"attachment\" data-aid=\"").append(aid).append("\" src=\"")
                    if (simple) out.append(url) else out.appendEscapedHtml(url)
                    out.append("\">")
                    return
                }
            }
            out.append("[attach]")
        }
        out.appendText(from, to)
        out.append(raw.closing)
    }

    private fun StringBuilder.appendText(fromIndex: Int, end: Int) {
        val value = source
        if (nextSmiley >= 0 && nextSmiley < fromIndex) nextSmiley = value.indexOf("{:", fromIndex)
        val opening = nextSmiley
        if (opening < 0 || opening >= end) {
            appendEscapedHtml(value, fromIndex, end, lineBreaks = true)
            return
        }
        val matcher = smileyCode.matcher(value).region(opening, end)
        var start = fromIndex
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
        appendEscapedHtml(value, start, end, lineBreaks = true)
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
