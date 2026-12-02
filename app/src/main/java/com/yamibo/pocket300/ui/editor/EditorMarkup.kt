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
private val htmlEntity = Regex("""&(?:#(\d{1,7})|#[xX]([a-fA-F0-9]{1,6})|(amp|lt|gt|quot|apos|nbsp));""")

internal fun parseEditorHtml(html: String): List<EditorNode> {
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
            val open = stack.indexOfLast { it.tag == tag }
            if (open > 0) stack.subList(open, stack.size).clear()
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

private fun decodeEditorEntities(value: String): String = if ('&' !in value) value else htmlEntity.replace(value) { match ->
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

private val bbToken = Pattern.compile("""\[(/?)([a-zA-Z]+|\*)(?:=([^\]\r\n]*))?\]""")
private val bbPlainTags = setOf("b", "i", "u", "s", "quote")
private val bbOptionTags = setOf("url", "color", "size", "align", "list")
private val bbRawTags = setOf("code", "img", "attach")

internal fun parseBbcode(bbcode: String): List<EditorNode> {
    val root = EditorNode("root")
    val stack = mutableListOf(root)
    var missingRawEnd: MutableSet<String>? = null
    val token = bbToken.matcher(bbcode)
    var cursor = 0
    fun text(value: String) { if (value.isNotEmpty()) stack.last().addChild(EditorNode("", value)) }
    while (token.find()) {
        val start = token.start()
        if (cursor < start) text(bbcode.substring(cursor, start))
        cursor = token.end()
        val tag = token.group(2)!!.lowercase()
        val hasArg = token.start(3) >= 0
        when {
            token.start(1) != token.end(1) -> {
                if (!hasArg && stack.size > 1 && stack.last().tag == tag) {
                    val node = stack.removeAt(stack.lastIndex)
                    stack.last().addChild(node)
                } else text(token.group())
            }
            !hasArg && tag in bbRawTags -> {
                val closing = "[/$tag]"
                val end = if (missingRawEnd?.contains(tag) == true) -1 else bbcode.indexOf(closing, cursor, ignoreCase = true)
                if (end != -1) {
                    val raw = bbcode.substring(cursor, end)
                    stack.last().addChild(EditorNode(tag, if (tag == "code") raw else raw.trim()))
                    cursor = end + closing.length
                    token.region(cursor, bbcode.length)
                } else {
                    val missing = missingRawEnd ?: HashSet<String>().also { missingRawEnd = it }
                    missing += tag
                    text(token.group())
                }
            }
            !hasArg && tag == "*" && stack.last().tag == "list" -> stack.last().addChild(EditorNode(tag))
            stack.size <= MAX_NESTING && (tag in bbOptionTags || (tag in bbPlainTags && !hasArg)) ->
                stack += EditorNode(tag, token.group(3).orEmpty(), opening = token.group())
            else -> text(token.group())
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
