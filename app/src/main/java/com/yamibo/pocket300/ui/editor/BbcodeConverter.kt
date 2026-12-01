package com.yamibo.pocket300.ui.editor

import java.net.URI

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

    fun extractAttachmentIds(bbcode: String): List<Int> = buildSet {
        fun collect(nodes: List<EditorNode>) {
            for (node in nodes) {
                if (node.tag == "attach") node.value.toIntOrNull()?.takeIf { it > 0 }?.let(::add)
                else collect(node.children)
            }
        }
        collect(parseBbcode(bbcode))
    }.toList()
}

private val smileyCode = Regex("""\{:[^{}:\s]+:\}""")
private val hexColor = Regex("#[0-9a-fA-F]{6}")
private val rgbColor = Regex("""rgb\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)""", RegexOption.IGNORE_CASE)
private val fontPixels = listOf(10, 13, 16, 18, 24, 32, 48)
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
    if (color == null) return null
    if (hexColor.matches(color)) return color.lowercase()
    if (Regex("#[0-9a-fA-F]{3}").matches(color)) {
        return "#" + color.drop(1).lowercase().map { "$it$it" }.joinToString("")
    }
    val rgb = rgbColor.matchEntire(color)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
    return rgb.takeIf { it.all { channel -> channel <= 255 } }
        ?.joinToString("", prefix = "#") { it.toString(16).padStart(2, '0') }
}

private fun discuzSize(size: String?): Int? = size?.toIntOrNull()?.takeIf { it in 1..7 }

internal fun editorHttpUrl(value: String): String? = runCatching { URI(value) }.getOrNull()
    ?.takeIf { it.scheme?.lowercase() in setOf("https", "http") && it.host != null && it.userInfo == null }
    ?.let { value }

private fun bbcodeUrl(value: String): String? = editorHttpUrl(value)?.takeUnless { '[' in it || ']' in it }

private fun EditorNode.hasContent(): Boolean = when (tag) {
    "" -> value.replace("\u200b", "").isNotBlank()
    "img" -> attributes["data-aid"]?.toIntOrNull()?.let { it > 0 } == true ||
        attributes["data-smiley"]?.let(smileyCode::matches) == true || attributes["src"]?.let(::bbcodeUrl) != null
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
            val smiley = attrs["data-smiley"]?.takeIf(smileyCode::matches)
            val url = attrs["src"]?.let(::bbcodeUrl)
            when {
                aid != null -> append("[attach]$aid[/attach]")
                smiley != null -> append(smiley)
                url != null -> append("[img]$url[/img]")
            }
            return
        }
        "pre" -> {
            append("[code]")
            node.children.forEach { append(it.plainText()) }
            append("[/code]")
            return
        }
    }
    val css = attrs["style"].orEmpty().split(';').mapNotNull {
        val colon = it.indexOf(':')
        if (colon < 0) null else it.take(colon).trim().lowercase() to it.substring(colon + 1).trim().lowercase()
    }.toMap()
    val decoration = css["text-decoration"].orEmpty() + " " + css["text-decoration-line"].orEmpty()
    val formats = buildList {
        fun format(name: String, value: Any? = null) { add(name to value) }
        when (tag) {
            "blockquote" -> format("quote")
            "a" -> attrs["href"]?.let(::bbcodeUrl)?.let { format("url", it) }
        }
        (attrs["align"]?.lowercase() ?: css["text-align"] ?: "center".takeIf { tag == "center" })
            ?.takeIf { it in textAlignments }?.let { format("align", it) }
        if (tag in setOf("b", "strong") || css["font-weight"] == "bold" ||
            (css["font-weight"]?.toIntOrNull() ?: 0) >= 600) format("b")
        if (tag in setOf("i", "em") || css["font-style"] in setOf("italic", "oblique")) format("i")
        if (tag == "u" || "underline" in decoration) format("u")
        if (tag in setOf("s", "strike", "del") || "line-through" in decoration) format("s")
        normalizedColor(css["color"] ?: attrs["color"])?.let { format("color", it) }
        val size = discuzSize(attrs["size"]) ?: css["font-size"]?.let { cssSize ->
            fontKeywords[cssSize] ?: cssSize.takeIf { it.endsWith("px") }
                ?.removeSuffix("px")?.toIntOrNull()?.let { px ->
                    fontPixels.indices.minBy { kotlin.math.abs(fontPixels[it] - px) } + 1
                }
        }
        size?.let { format("size", it) }
        if (tag == "ul" || tag == "ol") format("list", if (tag == "ol") 1 else null)
    }
    val block = tag in setOf("p", "div", "center") && formats.none { it.first == "align" }
    if (block) breakLine()
    val start = length
    if (tag == "li" && inList) append("[*]")
    formats.forEach { (name, value) -> append(if (value == null) "[$name]" else "[$name=$value]") }
    val contentStart = length
    node.children.forEach { appendBbcode(it, inList || tag == "ul" || tag == "ol") }
    if (length == contentStart && (formats.isNotEmpty() || tag != "li")) setLength(start)
    else formats.asReversed().forEach { (name, _) -> append("[/$name]") }
    if (block) breakLine()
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
            "b", "i", "u", "s" -> wrap("<${node.tag}>", "</${node.tag}>")
            "quote" -> wrap("<blockquote>", "</blockquote>")
            "code" -> append("<pre><code>${htmlEscape(arg)}</code></pre>")
            "color" -> normalizedColor(arg)?.let { wrap("<font color=\"$it\">", "</font>") } ?: wrap("", "")
            "size" -> discuzSize(arg)?.let { wrap("<font size=\"$it\">", "</font>") } ?: wrap("", "")
            "align" -> arg.lowercase().takeIf { it in textAlignments }
                ?.let { wrap("<div style=\"text-align:$it\">", "</div>") } ?: wrap("", "")
            "url" -> {
                val url = bbcodeUrl(arg.ifEmpty { node.plainText() })
                if (url != null) wrap("<a href=\"${htmlEscape(url)}\">", "</a>") else wrap("", "")
            }
            "img" -> bbcodeUrl(arg)?.let { append("<img src=\"${htmlEscape(it)}\">") }
                ?: appendText("[img]$arg[/img]")
            "attach" -> {
                val aid = arg.toIntOrNull()?.takeIf { it > 0 }
                val url = attachments[aid]?.let(::editorHttpUrl)
                if (aid != null && url != null) {
                    append("<img class=\"attachment\" data-aid=\"$aid\" src=\"${htmlEscape(url)}\">")
                } else appendText("[attach]$arg[/attach]")
            }
            "list" -> {
                val tag = if (arg == "1") "ol" else "ul"
                append("<$tag>")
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
                append("</$tag>")
            }
            "*" -> append("[*]")
        }
    }

    private fun StringBuilder.appendText(value: String) {
        var start = 0
        smileyCode.findAll(value).forEach { match ->
            if (match.range.first > start) append(htmlEscape(value.substring(start, match.range.first)).replace("\n", "<br>"))
            val code = htmlEscape(match.value)
            val url = smileys[match.value]?.let(::editorHttpUrl)
            if (url == null) append("<span data-smiley-pending=\"$code\">$code</span>")
            else append("<img class=\"smiley\" data-smiley=\"$code\" src=\"${htmlEscape(url)}\">")
            start = match.range.last + 1
        }
        append(htmlEscape(value.substring(start)).replace("\n", "<br>"))
    }
}

internal fun htmlEscape(value: String): String = buildString {
    value.forEach {
        append(when (it) {
            '&' -> "&amp;"
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            '\'' -> "&#39;"
            else -> it.toString()
        })
    }
}
