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
    var amp = text.indexOf('&')
    if (amp < 0) return text
    var input = text
    var secondPass = post
    while (true) {
        var cursor = 0
        var output: CharArray? = null
        var size = 0
        var retry = -1
        while (amp >= 0 && amp < input.length - 2) {
            var end = amp + 1
            var code = -1
            if (input[end] == '#') {
                end++
                val hex = input[end].asciiLower() == 'x'
                if (hex) end++
                val start = end
                val limit = if (!post) input.length else minOf(input.length, start + if (hex) 6 else 7)
                val radix = if (hex) 16 else 10
                var value = 0
                while (end < limit) {
                    val char = input[end].code
                    val digit = when {
                        char < digits.size -> digits[char]
                        (!post || !hex) && input[end].isRegexDigit() -> Character.digit(char, 10)
                        else -> break
                    }
                    if (digit < 0 || digit >= radix) break
                    value = value * radix + digit
                    if (value > Character.MAX_CODE_POINT) break
                    end++
                }
                if (end > start && (value != 0 || !post)) code = value
            } else {
                var key = 0
                while (end < input.length && end - amp <= 6) {
                    val c = input[end].code or 32
                    if (c !in 'a'.code..'z'.code) break
                    key = (key shl 5) or (c and 31)
                    end++
                }
                code = EntityTable.lookup(key, post)
            }
            if (code >= 0 && end < input.length && input[end] == ';') {
                val buffer = output ?: CharArray(input.length).also { output = it }
                if (amp > cursor) {
                    input.toCharArray(buffer, size, cursor, amp)
                    size += amp - cursor
                }
                if (code == '&'.code && retry < 0 && end + 1 < input.length && input[end + 1] > ' ') {
                    retry = size
                }
                if (code < Character.MIN_SUPPLEMENTARY_CODE_POINT) {
                    buffer[size++] = if (post && code == '\u00a0'.code) ' ' else code.toChar()
                } else {
                    size += Character.toChars(code, buffer, size)
                }
                cursor = end + 1
                amp = input.indexOf('&', cursor)
            } else {
                if (retry < 0) retry = size + amp - cursor
                amp = input.indexOf('&', amp + 1)
            }
        }
        if (output == null) return input
        input.toCharArray(output, size, cursor, input.length)
        input = output.concatToString(0, size + input.length - cursor)
        if (!secondPass || retry < 0) return input
        secondPass = false
        amp = retry
    }
}
