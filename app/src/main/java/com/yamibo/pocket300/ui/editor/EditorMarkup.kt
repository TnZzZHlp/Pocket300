package com.yamibo.pocket300.ui.editor

import java.util.regex.Pattern

internal class EditorNode(
    val tag: String,
    val value: String = "",
    val attributes: Map<String, String> = emptyMap(),
    val opening: String = "",
) {
    private var childNodes: MutableList<EditorNode>? = null
    val children: List<EditorNode> get() = childNodes ?: emptyList()

    private fun mutableChildren(): MutableList<EditorNode> =
        childNodes ?: ArrayList<EditorNode>().also { childNodes = it }

    fun addChild(node: EditorNode) { mutableChildren().add(node) }

    fun addChildren(nodes: List<EditorNode>) {
        if (nodes.isNotEmpty()) mutableChildren().addAll(nodes)
    }

    fun plainText(): String = when (tag) {
        "" -> value
        "br" -> "\n"
        else -> buildString { appendPlainTextTo(this) }
    }

    fun appendPlainTextTo(out: StringBuilder) {
        when (tag) {
            "" -> out.append(value)
            "br" -> out.append('\n')
            else -> childNodes?.forEach { it.appendPlainTextTo(out) }
        }
    }
}

private const val MAX_NESTING = 64
private val htmlToken = Pattern.compile("""<!--[\s\S]*?(?:-->|$)|<(/?)([a-zA-Z][\w:-]*)(?:[^>"']++|"[^"]*"|'[^']*')*+>""")
private val htmlAttribute = Pattern.compile("""([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
private val voidElements = setOf("img", "br", "hr", "input", "meta", "link", "area", "base", "col", "embed", "param", "source", "track", "wbr")
private val nonContent = Regex(
    """<(script|style|noscript|iframe|object|svg|template)\b[^>]*>[\s\S]*?(?:</\1\s*>|$)""",
    RegexOption.IGNORE_CASE,
)
private val htmlEntity = Pattern.compile("""&(?:#(\d{1,7})|#[xX]([a-fA-F0-9]{1,6})|(amp|lt|gt|quot|apos|nbsp));""")

internal fun parseEditorHtml(html: String): List<EditorNode> {
    if ('<' !in html) return if (html.isEmpty()) emptyList() else listOf(EditorNode("", decodeEditorEntities(html)))
    val input = nonContent.replace(html, "")
    val root = EditorNode("root")
    val stack = mutableListOf(root)
    val token = htmlToken.matcher(input)
    val attribute = htmlAttribute.matcher(input)
    var cursor = 0
    fun text(start: Int, end: Int) {
        if (end > start) stack.last().addChild(EditorNode("", decodeEditorEntities(input.substring(start, end))))
    }
    while (token.find()) {
        text(cursor, token.start())
        cursor = token.end()
        val tagEnd = token.end(2)
        if (tagEnd < 0) continue
        val tag = token.group(2)!!.lowercase()
        if (token.start(1) != token.end(1)) {
            var open = stack.lastIndex
            while (open > 0 && stack[open].tag != tag) open--
            if (open > 0) {
                while (stack.size > open) stack.removeAt(stack.lastIndex)
            }
        } else if (stack.size <= MAX_NESTING) {
            var attrs: MutableMap<String, String>? = null
            if (tagEnd < cursor - 1) {
                attribute.region(tagEnd, cursor)
                while (attribute.find()) {
                    val values = attrs ?: LinkedHashMap<String, String>().also { attrs = it }
                    val value = attribute.group(2) ?: attribute.group(3) ?: attribute.group(4) ?: ""
                    values[attribute.group(1)!!.lowercase()] = decodeEditorEntities(value)
                }
            }
            val node = EditorNode(tag, attributes = attrs ?: emptyMap())
            stack.last().addChild(node)
            if (tag !in voidElements) stack += node
        }
    }
    text(cursor, input.length)
    return root.children
}

private fun decodeEditorEntities(value: String): String {
    if ('&' !in value) return value
    val entity = htmlEntity.matcher(value)
    if (!entity.find()) return value
    return buildString(value.length) {
        var cursor = 0
        do {
            val start = entity.start()
            val end = entity.end()
            append(value, cursor, start)
            when (entity.group(3)) {
                "amp" -> append('&')
                "lt" -> append('<')
                "gt" -> append('>')
                "quot" -> append('"')
                "apos" -> append('\'')
                "nbsp" -> append('\u00a0')
                else -> {
                    val code = entity.group(1)?.toIntOrNull() ?: entity.group(2)?.toIntOrNull(16)
                    if (code != null && code in 1..0x10ffff && code !in 0xd800..0xdfff) appendCodePoint(code)
                    else append(value, start, end)
                }
            }
            cursor = end
        } while (entity.find())
        append(value, cursor, value.length)
    }
}

private val bbPlainTags = setOf("b", "i", "u", "s", "quote")
private val bbOptionTags = setOf("url", "color", "size", "align", "list")

private enum class BbRawTag(val tag: String, val closing: String) {
    CODE("code", "[/code]"),
    IMG("img", "[/img]"),
    ATTACH("attach", "[/attach]"),
}

private class BbcodeTokens(private val source: String) {
    var start = 0
        private set
    var end = 0
        private set
    private var tagStart = 0
    private var tagEnd = 0
    private var argumentEnd = -1
    private var missingRawEnds = 0

    val closing: Boolean get() = tagStart != start + 1
    val hasArg: Boolean get() = tagEnd < end - 1

    fun next(): Boolean {
        var from = end
        while (true) {
            val opening = source.indexOf('[', from)
            if (opening < 0) return false
            from = opening + 1
            var name = from
            if (name < source.length && source[name] == '/') name++
            if (name == source.length) return false
            var afterName = name
            if (source[afterName] == '*') afterName++
            else while (afterName < source.length && source[afterName].isBbTagLetter()) afterName++
            if (afterName == name || afterName == source.length) continue

            val afterToken = when (source[afterName]) {
                ']' -> afterName + 1
                '=' -> {
                    val argument = afterName + 1
                    if (argument > argumentEnd) {
                        argumentEnd = argument
                        while (argumentEnd < source.length) {
                            val ch = source[argumentEnd]
                            if (ch == ']' || ch == '\r' || ch == '\n') break
                            argumentEnd++
                        }
                    }
                    if (argumentEnd == source.length || source[argumentEnd] != ']') continue
                    argumentEnd + 1
                }
                else -> continue
            }
            start = opening
            end = afterToken
            tagStart = name
            tagEnd = afterName
            return true
        }
    }

    fun tag(): String = source.substring(tagStart, tagEnd).lowercase()

    fun argument(): String = if (hasArg) source.substring(tagEnd + 1, end - 1) else ""

    fun rawTag(): BbRawTag? {
        if (closing || hasArg) return null
        val raw = when (tagEnd - tagStart) {
            3 -> BbRawTag.IMG
            4 -> BbRawTag.CODE
            6 -> BbRawTag.ATTACH
            else -> return null
        }
        return raw.takeIf { source.regionMatches(tagStart, it.tag, 0, it.tag.length, ignoreCase = true) }
    }

    fun consumeRaw(raw: BbRawTag): Int {
        val bit = 1 shl raw.ordinal
        if ((missingRawEnds and bit) != 0) return -1
        val closing = raw.closing
        val lastStart = source.length - closing.length
        var candidate = source.indexOf('[', end)
        while (candidate >= 0 && candidate <= lastStart) {
            if (source[candidate + 1] == '/' && closing.regionMatches(0, source, candidate, closing.length, ignoreCase = true)) {
                end = candidate + closing.length
                return candidate
            }
            candidate = source.indexOf('[', candidate + 1)
        }
        missingRawEnds = missingRawEnds or bit
        return -1
    }
}

private fun Char.isBbTagLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

internal fun scanAttachmentIds(bbcode: String): List<Int> {
    if (!bbcode.contains("[attach", ignoreCase = true)) return emptyList()
    val tokens = BbcodeTokens(bbcode)
    var ids: LinkedHashSet<Int>? = null
    while (tokens.next()) {
        val raw = tokens.rawTag() ?: continue
        val start = tokens.end
        val end = tokens.consumeRaw(raw)
        if (raw == BbRawTag.ATTACH && end >= 0) {
            val id = bbcode.attachmentId(start, end)
            if (id > 0) {
                val found = ids ?: LinkedHashSet<Int>().also { ids = it }
                found.add(id)
            }
        }
    }
    return ids?.toList().orEmpty()
}

private fun String.attachmentId(start: Int, end: Int): Int {
    var from = start
    var to = end
    while (from < to && this[from].isWhitespace()) from++
    while (to > from && this[to - 1].isWhitespace()) to--
    if (from < to && this[from] == '+') from++
    var id = 0
    while (from < to) {
        val digit = Character.digit(this[from++], 10)
        if (digit < 0 || id > (Int.MAX_VALUE - digit) / 10) return 0
        id = id * 10 + digit
    }
    return id
}

internal fun parseBbcode(bbcode: String): List<EditorNode> {
    if ('[' !in bbcode) return if (bbcode.isEmpty()) emptyList() else listOf(EditorNode("", bbcode))
    val root = EditorNode("root")
    val stack = mutableListOf(root)
    val token = BbcodeTokens(bbcode)
    var cursor = 0
    fun text(value: String) { if (value.isNotEmpty()) stack.last().addChild(EditorNode("", value)) }
    while (token.next()) {
        val start = token.start
        if (cursor < start) text(bbcode.substring(cursor, start))
        cursor = token.end
        val rawTag = token.rawTag()
        if (rawTag != null) {
            val end = token.consumeRaw(rawTag)
            if (end >= 0) {
                val raw = bbcode.substring(cursor, end)
                stack.last().addChild(EditorNode(rawTag.tag, if (rawTag == BbRawTag.CODE) raw else raw.trim()))
                cursor = token.end
            } else text(bbcode.substring(start, cursor))
            continue
        }
        val tag = token.tag()
        val hasArg = token.hasArg
        when {
            token.closing -> {
                if (!hasArg && stack.size > 1 && stack.last().tag == tag) {
                    val node = stack.removeAt(stack.lastIndex)
                    stack.last().addChild(node)
                } else text(bbcode.substring(start, cursor))
            }
            !hasArg && tag == "*" && stack.last().tag == "list" -> stack.last().addChild(EditorNode(tag))
            stack.size <= MAX_NESTING && (tag in bbOptionTags || (tag in bbPlainTags && !hasArg)) ->
                stack += EditorNode(tag, token.argument(), opening = bbcode.substring(start, cursor))
            else -> text(bbcode.substring(start, cursor))
        }
    }
    if (cursor < bbcode.length) text(bbcode.substring(cursor))
    while (stack.size > 1) {
        val node = stack.removeAt(stack.lastIndex)
        text(node.opening)
        stack.last().addChildren(node.children)
    }
    return root.children
}
