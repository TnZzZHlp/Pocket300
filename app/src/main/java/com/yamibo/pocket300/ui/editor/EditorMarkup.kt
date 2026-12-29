package com.yamibo.pocket300.ui.editor

import androidx.collection.MutableIntSet
import java.lang.ref.WeakReference

internal const val MAX_NESTING = 64

internal fun String.asciiMatches(start: Int, lowercase: String): Boolean {
    for (i in lowercase.indices) {
        val ch = this[start + i]
        if (ch == lowercase[i]) continue
        if (ch !in 'A'..'Z' || ch + 32 != lowercase[i]) return false
    }
    return true
}

internal enum class BbRawTag(val tag: String, val closing: String) {
    CODE("code", "[/code]"),
    IMG("img", "[/img]"),
    ATTACH("attach", "[/attach]"),
    ATTACH_IMG("attachimg", "[/attachimg]"),
}

internal class BbcodeTokens(private val source: String) {
    var start = 0
        private set
    var end = 0
        private set
    private var tagStart = 0
    private var tagEnd = 0
    private var argumentEnd = -1
    private var bracket = -1
    private var newline = -1
    private var carriageReturn = -1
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
            if (name + 1 < source.length && source[name + 1] == ']' &&
                (source[name].isBbTagLetter() || source[name] == '*')
            ) {
                start = opening
                tagStart = name
                tagEnd = name + 1
                end = name + 2
                return true
            }
            var afterName = name
            if (source[afterName] == '*') afterName++
            else while (afterName < source.length && source[afterName].isBbTagLetter()) afterName++
            if (afterName == name || afterName == source.length) continue

            val afterToken = when (source[afterName]) {
                ']' -> afterName + 1
                '=' -> {
                    val argument = afterName + 1
                    if (argument > argumentEnd) {
                        if (bracket < argument) bracket = source.nextOrEnd(']', argument)
                        if (newline < argument) newline = source.nextOrEnd('\n', argument)
                        if (carriageReturn < argument) carriageReturn = source.nextOrEnd('\r', argument)
                        argumentEnd = minOf(bracket, newline, carriageReturn)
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

    fun tag(): String {
        val tag = when (tagEnd - tagStart) {
            1 -> return when (source[tagStart]) {
                'b', 'B' -> "b"
                'i', 'I' -> "i"
                'u', 'U' -> "u"
                's', 'S' -> "s"
                '*' -> "*"
                else -> ""
            }
            3 -> "url"
            4 -> if (source[tagStart] == 'l' || source[tagStart] == 'L') "list" else "size"
            5 -> when (source[tagStart]) {
                'a', 'A' -> "align"
                'c', 'C' -> "color"
                else -> "quote"
            }
            else -> return ""
        }
        return if (source.asciiMatches(tagStart, tag)) tag else ""
    }

    fun argument(): String = if (hasArg) source.substring(tagEnd + 1, end - 1) else ""

    fun consumeInline(tag: Char): Int {
        val next = source.indexOf('[', end)
        if (next < 0 || next + 3 >= source.length || source[next + 1] != '/' ||
            (source[next + 2].code or 32) != tag.code || source[next + 3] != ']'
        ) return -1
        end = next + 4
        return next
    }

    fun closes(tag: String): Boolean = !hasArg && tag != "literal" &&
        tagEnd - tagStart == tag.length && source.asciiMatches(tagStart, tag)

    fun rawTag(): BbRawTag? {
        if (hasArg) return null
        val raw = when (tagEnd - tagStart) {
            3 -> BbRawTag.IMG
            4 -> BbRawTag.CODE
            6 -> BbRawTag.ATTACH
            else -> return null
        }
        return raw.takeIf { source.asciiMatches(tagStart, it.tag) }
    }

    fun nextRaw(): BbRawTag? {
        var from = end
        while (true) {
            val opening = source.indexOf('[', from, false)
            if (opening < 0 || opening + 4 >= source.length) return null
            from = opening + 1
            when (source[from].code or 32) {
                'a'.code, 'c'.code, 'i'.code -> {
                    if (source[from + 1] == ']') continue
                    val raw = source.rawName(from) ?: continue
                    if (source.insideArgument(opening)) continue
                    end = from + raw.tag.length + 1
                    return raw
                }
            }
        }
    }

    fun consumeRaw(raw: BbRawTag): Int {
        val bit = 1 shl raw.ordinal
        if ((missingRawEnds and bit) != 0) return -1
        val tagName = raw.tag
        val closingLen = tagName.length + 3
        val lastStart = source.length - closingLen
        var candidate = source.indexOf('[', end)
        while (candidate >= 0 && candidate <= lastStart) {
            if (source[candidate + 1] == '/' &&
                source[candidate + closingLen - 1] == ']' &&
                source.asciiMatches(candidate + 2, tagName)
            ) {
                end = candidate + closingLen
                return candidate
            }
            candidate = source.indexOf('[', candidate + 1)
        }
        missingRawEnds = missingRawEnds or bit
        return -1
    }
}

private fun Char.isBbTagLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

private fun String.nextOrEnd(ch: Char, start: Int): Int = indexOf(ch, start).let { if (it < 0) length else it }

private fun String.rawName(start: Int): BbRawTag? {
    val raw = when (this[start]) {
        'a', 'A' -> if (start + 6 < length && this[start + 6] == ']') BbRawTag.ATTACH else BbRawTag.ATTACH_IMG
        'i', 'I' -> BbRawTag.IMG
        'c', 'C' -> BbRawTag.CODE
        else -> return null
    }
    val stop = start + raw.tag.length
    if (stop >= length || this[stop] != ']' || !asciiMatches(start, raw.tag)) return null
    return raw
}

private fun String.insideArgument(opening: Int): Boolean {
    var i = opening - 1
    while (i >= 0) {
        when (this[i]) {
            ']', '\n', '\r' -> return false
            '=' -> {
                var name = i - 1
                if (name >= 0 && this[name] == '*') name--
                else while (name >= 0 && this[name].isBbTagLetter()) name--
                if (name < i - 1) {
                    if (name >= 0 && this[name] == '/') name--
                    if (name >= 0 && this[name] == '[') return true
                }
            }
        }
        i--
    }
    return false
}

private val emptyIds = IntArray(0)

private class AttachmentSpans(source: String, val bounds: IntArray) : WeakReference<String>(source)

@Volatile
private var lastAttachmentSpans: AttachmentSpans? = null

private fun attachmentBounds(bbcode: String): IntArray {
    if ('[' !in bbcode) return emptyIds
    val previous = lastAttachmentSpans
    if (previous != null && previous.get() === bbcode) return previous.bounds
    val tokens = BbcodeTokens(bbcode)
    var bounds = emptyIds
    var size = 0
    while (true) {
        val raw = tokens.nextRaw() ?: break
        val start = tokens.end
        val end = tokens.consumeRaw(raw)
        if (end < 0 || raw == BbRawTag.CODE || raw == BbRawTag.IMG) continue
        if (size == bounds.size) bounds = bounds.copyOf(maxOf(8, size * 2))
        bounds[size++] = start
        bounds[size++] = end
    }
    if (size != bounds.size) bounds = bounds.copyOf(size)
    if (size in 1..4096) lastAttachmentSpans = AttachmentSpans(bbcode, bounds)
    return bounds
}

internal fun scanAttachmentIds(bbcode: String): List<Int> {
    val bounds = attachmentBounds(bbcode)
    if (bounds.isEmpty()) return emptyList()
    val ids = IntArray(bounds.size / 2)
    var size = 0
    var largest = 0
    var seen: MutableIntSet? = null
    for (index in bounds.indices step 2) {
        val id = bbcode.attachmentId(bounds[index], bounds[index + 1])
        if (id <= 0) continue
        if (size < 16) {
            if (size == 0 || id > largest) {
                largest = id
                ids[size++] = id
                continue
            }
            var i = 0
            while (i < size && ids[i] != id) i++
            if (i < size) continue
        } else {
            val unique = seen ?: MutableIntSet(32).also {
                for (i in 0 until size) it.add(ids[i])
                seen = it
            }
            if (!unique.add(id)) continue
        }
        ids[size++] = id
    }
    if (size == 0) return emptyList()
    return (if (size == ids.size) ids else ids.copyOf(size)).asList()
}

internal fun String.attachmentId(start: Int, end: Int): Int {
    var from = start
    var to = end
    if (from < to && this[from] !in '0'..'9') {
        while (from < to && this[from].isWhitespace()) from++
    }
    if (from < to && this[to - 1] !in '0'..'9') {
        while (to > from && this[to - 1].isWhitespace()) to--
    }
    if (from < to && this[from] == '+') from++
    var id = 0
    while (from < to) {
        val ch = this[from++]
        val digit = if (ch in '0'..'9') ch - '0' else Character.digit(ch, 10)
        if (digit < 0 || id > Int.MAX_VALUE / 10 || id == Int.MAX_VALUE / 10 && digit > 7) return 0
        id = id * 10 + digit
    }
    return id
}
