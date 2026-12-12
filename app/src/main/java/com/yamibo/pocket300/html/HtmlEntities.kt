package com.yamibo.pocket300.html

private object EntityTable {
    private val keys = IntArray(512)
    private val values = IntArray(512)

    private fun slot(key: Int) = (key * 0x9e3779b9.toInt()) ushr 23

    private fun put(name: String, value: Char, postOnly: Boolean = false) {
        var key = 0
        for (c in name) key = (key shl 5) or (c.code and 31)
        val index = slot(key)
        check(keys[index] == 0)
        keys[index] = key
        values[index] = if (postOnly) -value.code else value.code
    }

    init {
        put("amp", '&')
        put("lt", '<')
        put("gt", '>')
        put("quot", '\"')
        put("apos", '\'')
        put("nbsp", '\u00a0')
        put("ensp", ' ', postOnly = true)
        put("emsp", '\u3000', postOnly = true)
        put("thinsp", ' ', postOnly = true)
        put("mdash", '—', postOnly = true)
        put("ndash", '–', postOnly = true)
        put("hellip", '…', postOnly = true)
        put("ldquo", '“', postOnly = true)
        put("rdquo", '”', postOnly = true)
        put("lsquo", '‘', postOnly = true)
        put("rsquo", '’', postOnly = true)
        put("middot", '·', postOnly = true)
        put("bull", '•', postOnly = true)
        put("times", '×', postOnly = true)
        put("divide", '÷', postOnly = true)
        put("copy", '©', postOnly = true)
        put("reg", '®', postOnly = true)
        put("trade", '™', postOnly = true)
        put("laquo", '«', postOnly = true)
        put("raquo", '»', postOnly = true)
        put("hearts", '♥', postOnly = true)
        put("star", '☆', postOnly = true)
    }

    fun lookup(key: Int, post: Boolean): Int {
        val index = slot(key)
        if (key == 0 || keys[index] != key) return -1
        val value = values[index]
        return if (post && value < 0) -value else value
    }
}

private val digits = IntArray(128) { Character.digit(it.toChar(), 16) }

internal fun decodeHtmlEntities(text: String, post: Boolean): String {
    val amp = text.indexOf('&')
    if (amp < 0) return text
    return decodePass(text, amp, post, post)
}

@JvmInline
internal value class HtmlEntity(private val packed: Long) {
    constructor(end: Int, code: Int) : this((end.toLong() shl 32) or code.toLong())

    val code: Int get() = packed.toInt()
    val end: Int get() = (packed ushr 32).toInt()
}

private val invalidEntity = HtmlEntity(-1L)

internal fun readEntity(text: String, start: Int, limit: Int, post: Boolean): HtmlEntity {
    if (start + 1 >= limit) return invalidEntity
    if (text[start] == '#') return numericEntity(text, start + 1, limit, post)
    val c = text[start]
    if (start + 3 < limit && c == 'a' && text.startsWith("amp;", start)) return HtmlEntity(start + 4, '&'.code)
    if (start + 2 < limit && text[start + 1] == 't' && text[start + 2] == ';') {
        if (c == 'g') return HtmlEntity(start + 3, '>'.code)
        if (c == 'l') return HtmlEntity(start + 3, '<'.code)
    }
    var end = start
    var key = 0
    while (end < limit && end - start < 6) {
        val c = text[end].code or 32
        if (c !in 'a'.code..'z'.code) break
        key = (key shl 5) or (c and 31)
        end++
    }
    if (end == limit || text[end] != ';') return invalidEntity
    val code = EntityTable.lookup(key, post)
    return if (code < 0) invalidEntity else HtmlEntity(end + 1, code)
}

private fun numericEntity(input: String, from: Int, stop: Int, post: Boolean): HtmlEntity {
    if (from + 2 < stop && input[from + 2] == ';') {
        val a = input[from] - '0'
        val b = input[from + 1] - '0'
        if (a in 0..9 && b in 0..9 && (a != 0 || b != 0)) return HtmlEntity(from + 3, a * 10 + b)
    }
    val hex = input[from].asciiLower() == 'x'
    val start = if (hex) from + 1 else from
    val limit = if (!post) stop else minOf(stop, start + if (hex) 6 else 7)
    val radix = if (hex) 16 else 10
    var value = 0
    var end = start
    while (end < limit) {
        val char = input[end].code
        if (char == ';'.code) break
        val digit = when {
            char < digits.size -> digits[char]
            (!post || !hex) && input[end].isRegexDigit() -> Character.digit(char, 10)
            else -> return invalidEntity
        }
        if (digit < 0 || digit >= radix) return invalidEntity
        value = value * radix + digit
        if (value > Character.MAX_CODE_POINT) return invalidEntity
        end++
    }
    if (end == start || value == 0 && post || end == stop || input[end] != ';') return invalidEntity
    return HtmlEntity(end + 1, value)
}

private fun String.nextAmp(start: Int): Int = when {
    start >= length -> -1
    this[start] == '&' -> start
    start + 1 < length && this[start + 1] == '&' -> start + 1
    else -> indexOf('&', start + 1)
}

private fun CharArray.writeCodePoint(at: Int, code: Int, post: Boolean): Int {
    if (code >= Character.MIN_SUPPLEMENTARY_CODE_POINT) return Character.toChars(code, this, at)
    this[at] = if (post && code == '\u00a0'.code) ' ' else code.toChar()
    return 1
}

private fun decodePass(input: String, first: Int, post: Boolean, secondPass: Boolean): String {
    var amp = first
    var cursor = 0
    var output: CharArray? = null
    var size = 0
    var retry = -1
    while (amp >= 0 && amp < input.length - 2) {
        val entity = readEntity(input, amp + 1, input.length, post)
        val code = entity.code
        if (code >= 0) {
            val buffer = output ?: CharArray(input.length).also { output = it }
            if (amp == cursor + 1) {
                buffer[size++] = input[cursor]
            } else if (amp > cursor) {
                input.toCharArray(buffer, size, cursor, amp)
                size += amp - cursor
            }
            cursor = entity.end
            if (code == '&'.code && retry < 0 && cursor < input.length && input[cursor] > ' ') {
                retry = size
            }
            size += buffer.writeCodePoint(size, code, post)
            amp = input.nextAmp(cursor)
        } else {
            if (retry < 0) retry = size + amp - cursor
            amp = input.indexOf('&', amp + 1)
        }
    }
    if (output == null) return input
    input.toCharArray(output, size, cursor, input.length)
    val decoded = output.concatToString(0, size + (input.length - cursor))
    return if (secondPass && retry >= 0) decodePass(decoded, retry, post, false) else decoded
}
