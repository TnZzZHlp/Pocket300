package com.yamibo.pocket300.ui.editor

private val voidElements = setOf("img", "br", "hr", "input", "meta", "link", "area", "base", "col", "embed", "param", "source", "track", "wbr")
private val nonContent = Regex(
    """<(script|style|noscript|iframe|object|svg|template)\b[^>]*>[\s\S]*?(?:</\1\s*>|$)""",
    RegexOption.IGNORE_CASE,
)

internal fun editorHtmlToBbcode(html: String): String {
    if ('<' !in html) return decodeEditorEntities(html).replace('\u00a0', ' ').replace("\u200b", "").trim()
    return EditorHtml(html.withoutNonContent()).render()
}

private fun String.withoutNonContent(): String {
    var i = indexOf('<')
    while (i >= 0 && i + 4 < length) {
        if (matchesNonContentTag(i + 1)) return nonContent.replace(this, "")
        i = indexOf('<', i + 1)
    }
    return this
}

private fun String.matchesNonContentTag(start: Int): Boolean {
    val name = when (this[start]) {
        's', 'S' -> when (this[start + 1]) {
            'c', 'C' -> "script"
            't', 'T' -> "style"
            'v', 'V' -> "svg"
            else -> return false
        }
        'n', 'N' -> "noscript"
        'i', 'I' -> "iframe"
        'o', 'O' -> "object"
        't', 'T' -> "template"
        else -> return false
    }
    val end = start + name.length
    if (end > length || !asciiMatches(start, name)) return false
    if (end == length) return true
    val boundary = this[end]
    return boundary !in 'a'..'z' && boundary !in 'A'..'Z' && boundary !in '0'..'9' && boundary != '_'
}

private fun String.htmlName(start: Int, end: Int): String {
    when (end - start) {
        1 -> when (this[start]) {
            'p', 'P' -> return "p"
            'b', 'B' -> return "b"
            'i', 'I' -> return "i"
            's', 'S' -> return "s"
            'u', 'U' -> return "u"
            'a', 'A' -> return "a"
        }
        2 -> when {
            asciiMatches(start, "br") -> return "br"
            asciiMatches(start, "em") -> return "em"
            asciiMatches(start, "ul") -> return "ul"
            asciiMatches(start, "ol") -> return "ol"
            asciiMatches(start, "li") -> return "li"
        }
        3 -> when {
            asciiMatches(start, "img") -> return "img"
            asciiMatches(start, "div") -> return "div"
            asciiMatches(start, "pre") -> return "pre"
            asciiMatches(start, "del") -> return "del"
        }
        4 -> when {
            asciiMatches(start, "span") -> return "span"
            asciiMatches(start, "font") -> return "font"
            asciiMatches(start, "code") -> return "code"
        }
        6 -> when {
            asciiMatches(start, "center") -> return "center"
            asciiMatches(start, "strong") -> return "strong"
            asciiMatches(start, "strike") -> return "strike"
        }
        10 -> when {
            asciiMatches(start, "blockquote") -> return "blockquote"
        }
    }
    return substring(start, end).lowercase()
}

private fun String.unclosedCommentEnd(): Int = when (last()) {
    '\n' -> if (endsWith("\r\n")) length - 2 else lastIndex
    '\r', '\u0085', '\u2028', '\u2029' -> lastIndex
    else -> length
}

private fun StringBuilder.breakLine() {
    if (isNotEmpty() && last() != '\n') append('\n')
}

private class EditorHtml(private val html: String) {
    private val out = StringBuilder(html.length)
    private val stack = arrayOfNulls<String>(MAX_NESTING + 1)
    private val attributes = EditorAttributes()
    private var cursor = 0
    private var closing = MAX_NESTING + 1
    private var hasContent = false
    private var unclosedQuoteEnd = -1

    fun render(): String {
        children(0, inList = false, plain = false)
        if (!hasContent) return ""
        var first = 0
        var last = out.length
        while (first < last && out[first].isWhitespace()) first++
        while (last > first && out[last - 1].isWhitespace()) last--
        return out.substring(first, last)
    }

    private fun children(depth: Int, inList: Boolean, plain: Boolean) {
        var search = cursor
        while (cursor < html.length) {
            val start = html.indexOf('<', search)
            if (start < 0) {
                text(cursor, html.length, plain)
                cursor = html.length
                return
            }
            search = start + 1
            if (search < html.length && html[search] == '!' && html.startsWith("<!--", start)) {
                text(cursor, start, plain)
                val end = html.indexOf("-->", start + 4)
                cursor = if (end < 0) html.unclosedCommentEnd() else end + 3
                search = cursor
                continue
            }
            val close = search < html.length && html[search] == '/'
            val name = if (close) search + 1 else search
            if (name >= html.length || html[name] !in 'a'..'z' && html[name] !in 'A'..'Z') continue
            var after = name + 1
            while (after < html.length && html[after].isHtmlNameChar()) after++
            val end = tagEnd(after)
            if (end < 0) continue
            text(cursor, start, plain)
            cursor = end + 1
            if (close) {
                var i = depth
                while (i > 0) {
                    val tag = stack[i]!!
                    if (tag.length == after - name && html.asciiMatches(name, tag)) break
                    i--
                }
                if (i > 0) {
                    closing = i
                    return
                }
            } else if (depth < MAX_NESTING) {
                val tag = html.htmlName(name, after)
                stack[depth + 1] = tag
                open(tag, after, end, depth + 1, inList, plain)
                if (closing <= depth) return
                closing = MAX_NESTING + 1
            }
            search = cursor
        }
    }

    private fun open(tag: String, after: Int, end: Int, depth: Int, inList: Boolean, plain: Boolean) {
        when {
            tag == "br" -> out.append('\n')
            tag == "img" -> {
                attributes.read(html, after, end)
                image(plain)
            }
            plain -> if (tag !in voidElements) children(depth, inList, plain = true)
            tag == "pre" -> {
                out.append("[code]")
                children(depth, inList, plain = true)
                out.append("[/code]")
            }
            after == end -> when (tag) {
                "b", "strong" -> format("[b]", "[/b]", depth, inList)
                "i", "em" -> format("[i]", "[/i]", depth, inList)
                "u" -> format("[u]", "[/u]", depth, inList)
                "s", "strike", "del" -> format("[s]", "[/s]", depth, inList)
                "blockquote" -> format("[quote]", "[/quote]", depth, inList)
                "p", "div" -> {
                    out.breakLine()
                    children(depth, inList, plain = false)
                    out.breakLine()
                }
                else -> out.element(tag, null, depth, inList)
            }
            else -> {
                attributes.read(html, after, end)
                out.element(tag, attributes, depth, inList)
            }
        }
    }

    private fun tagEnd(start: Int): Int {
        if (unclosedQuoteEnd >= 0 && start <= unclosedQuoteEnd) {
            // A previous scan already proved a quote starting at unclosedQuoteEnd is unclosed through EOF.
            var i = start
            while (i < unclosedQuoteEnd) {
                when (val c = html[i]) {
                    '>' -> return i
                    '"', '\'' -> {
                        i = html.indexOf(c, i + 1)
                        if (i < 0) return -1
                    }
                }
                i++
            }
            if (i == unclosedQuoteEnd) return -1
        }
        var i = start
        while (i < html.length) {
            when (val c = html[i]) {
                '>' -> return i
                '"', '\'' -> {
                    val next = html.indexOf(c, i + 1)
                    if (next < 0) {
                        unclosedQuoteEnd = i
                        return -1
                    }
                    i = next
                }
            }
            i++
        }
        return -1
    }

    private fun text(start: Int, end: Int, plain: Boolean) {
        if (start == end) return
        var from = start
        var i = start
        while (i < end) {
            val ch = html[i]
            if (ch == '&') {
                val decoded = decodeEditorEntityAt(html, i, end)
                if (decoded != null) {
                    if (i > from) out.append(html, from, i)
                    val code = decoded.code
                    if (!hasContent && code != 0x200b && !Character.isWhitespace(code)) hasContent = true
                    if (plain) {
                        out.appendCodePoint(code)
                    } else if (code == 0x00a0) {
                        out.append(' ')
                    } else if (code != 0x200b) {
                        out.appendCodePoint(code)
                    }
                    i = decoded.end
                    from = i
                    continue
                }
                if (!hasContent) hasContent = true
            } else {
                if (!hasContent && ch != '\u200b' && !ch.isWhitespace()) hasContent = true
                if (!plain && (ch == '\u00a0' || ch == '\u200b')) {
                    if (i > from) out.append(html, from, i)
                    if (ch == '\u00a0') out.append(' ')
                    from = i + 1
                }
            }
            i++
        }
        if (from < end) out.append(html, from, end)
    }

    private fun image(plain: Boolean) {
        val aid = attributes.aid?.toIntOrNull() ?: 0
        val smiley = attributes.smiley
        when {
            aid > 0 -> if (!plain) out.append("[attach]").append(aid).append("[/attach]")
            smiley != null && isSmiley(smiley) -> if (!plain) out.append(smiley)
            else -> {
                val url = attributes.imageSource(html)?.let(::bbcodeUrl) ?: return
                if (!plain) out.append("[img]").append(url).append("[/img]")
            }
        }
        hasContent = true
    }

    private fun format(open: String, close: String, depth: Int, inList: Boolean) {
        val start = out.length
        out.append(open)
        val next = html.indexOf('<', cursor)
        val tag = stack[depth]!!
        val end = next + 2 + tag.length
        if (next >= 0 && end < html.length && html[next + 1] == '/' &&
            html[end] == '>' && html.asciiMatches(next + 2, tag)
        ) {
            text(cursor, next, plain = false)
            cursor = end + 1
        } else {
            children(depth, inList, plain = false)
        }
        if (out.length == start + open.length) out.setLength(start) else out.append(close)
    }

    private fun StringBuilder.element(tag: String, attrs: EditorAttributes?, depth: Int, inList: Boolean) {
        if (tag in voidElements) return
        val css = attrs?.css
        val quote = tag == "blockquote"
        val url = if (tag == "a") attrs?.href?.let(::bbcodeUrl) else null
        val align = (attrs?.align ?: css?.align ?: "center".takeIf { tag == "center" })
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
        val color = if (css?.color != null) css.normalizedColor else normalizedColor(attrs?.color)
        val size = discuzSize(attrs?.size) ?: css?.fontSize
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
        children(depth, inList || list, plain = false)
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
}
