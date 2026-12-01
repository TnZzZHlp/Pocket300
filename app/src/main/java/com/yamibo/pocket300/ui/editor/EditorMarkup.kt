package com.yamibo.pocket300.ui.editor

internal class EditorNode(
    val tag: String,
    val value: String = "",
    val attributes: Map<String, String> = emptyMap(),
    val children: MutableList<EditorNode> = mutableListOf(),
    val opening: String = "",
) {
    fun plainText(): String = when (tag) {
        "" -> value
        "br" -> "\n"
        else -> children.joinToString("") { it.plainText() }
    }
}

private const val MAX_NESTING = 64
private val htmlToken = Regex("""<!--[\s\S]*?(?:-->|$)|</?[a-zA-Z][\w:-]*(?:[^>"']++|"[^"]*"|'[^']*')*+>""")
private val htmlTag = Regex("""^<(/?)([\w:-]+)""")
private val htmlAttribute = Regex("""([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
private val voidElements = setOf("img", "br", "hr", "input", "meta", "link", "area", "base", "col", "embed", "param", "source", "track", "wbr")
private val nonContent = Regex(
    """<(script|style|noscript|iframe|object|svg|template)\b[^>]*>[\s\S]*?(?:</\1\s*>|$)""",
    RegexOption.IGNORE_CASE,
)
private val htmlEntity = Regex("""&(?:#(\d{1,7})|#[xX]([a-fA-F0-9]{1,6})|(amp|lt|gt|quot|apos|nbsp));""")

internal fun parseEditorHtml(html: String): List<EditorNode> {
    val input = nonContent.replace(html, "")
    val root = EditorNode("root")
    val stack = mutableListOf(root)
    var cursor = 0
    fun text(end: Int) {
        if (end > cursor) stack.last().children += EditorNode("", decodeEditorEntities(input.substring(cursor, end)))
    }
    htmlToken.findAll(input).forEach { match ->
        text(match.range.first)
        cursor = match.range.last + 1
        val prefix = htmlTag.find(match.value) ?: return@forEach
        val tag = prefix.groupValues[2].lowercase()
        if (prefix.groupValues[1].isNotEmpty()) {
            val open = stack.indexOfLast { it.tag == tag }
            if (open > 0) stack.subList(open, stack.size).clear()
        } else if (stack.size <= MAX_NESTING) {
            val attrs = htmlAttribute.findAll(match.value, prefix.value.length).associate {
                it.groupValues[1].lowercase() to decodeEditorEntities(it.groups[2]?.value ?: it.groups[3]?.value ?: it.groupValues[4])
            }
            val node = EditorNode(tag, attributes = attrs)
            stack.last().children += node
            if (tag !in voidElements) stack += node
        }
    }
    text(input.length)
    return root.children
}

private fun decodeEditorEntities(value: String): String = htmlEntity.replace(value) { match ->
    when (match.groupValues[3]) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        "nbsp" -> "\u00a0"
        else -> {
            val code = match.groups[1]?.value?.toIntOrNull() ?: match.groups[2]?.value?.toIntOrNull(16)
            if (code != null && code in 1..0x10ffff && code !in 0xd800..0xdfff) String(Character.toChars(code))
            else match.value
        }
    }
}

private val bbToken = Regex("""\[(/?)([a-zA-Z]+|\*)(?:=([^\]\r\n]*))?\]""")
private val bbPlainTags = setOf("b", "i", "u", "s", "quote")
private val bbOptionTags = setOf("url", "color", "size", "align", "list")
private val bbRawTags = setOf("code", "img", "attach")

internal fun parseBbcode(bbcode: String): List<EditorNode> {
    val root = EditorNode("root")
    val stack = mutableListOf(root)
    val missingRawEnd = mutableSetOf<String>()
    var cursor = 0
    fun text(value: String) { if (value.isNotEmpty()) stack.last().children += EditorNode("", value) }
    var match = bbToken.find(bbcode)
    while (match != null) {
        text(bbcode.substring(cursor, match.range.first))
        cursor = match.range.last + 1
        val (_, slash, originalTag, arg) = match.groupValues
        val tag = originalTag.lowercase()
        val hasArg = match.groups[3] != null
        when {
            slash.isNotEmpty() -> {
                if (!hasArg && stack.size > 1 && stack.last().tag == tag) {
                    val node = stack.removeAt(stack.lastIndex)
                    stack.last().children += node
                } else text(match.value)
            }
            !hasArg && tag in bbRawTags -> {
                val closing = "[/$tag]"
                val end = if (tag in missingRawEnd) -1 else bbcode.indexOf(closing, cursor, ignoreCase = true)
                if (end != -1) {
                    val raw = bbcode.substring(cursor, end)
                    stack.last().children += EditorNode(tag, if (tag == "code") raw else raw.trim())
                    cursor = end + closing.length
                } else {
                    missingRawEnd += tag
                    text(match.value)
                }
            }
            !hasArg && tag == "*" && stack.last().tag == "list" -> stack.last().children += EditorNode(tag)
            stack.size <= MAX_NESTING && (tag in bbOptionTags || (tag in bbPlainTags && !hasArg)) ->
                stack += EditorNode(tag, arg, opening = match.value)
            else -> text(match.value)
        }
        match = bbToken.find(bbcode, cursor)
    }
    text(bbcode.substring(cursor))
    while (stack.size > 1) {
        val node = stack.removeAt(stack.lastIndex)
        text(node.opening)
        stack.last().children += node.children
    }
    return root.children
}
