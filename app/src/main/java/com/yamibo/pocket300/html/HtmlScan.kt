package com.yamibo.pocket300.html

internal fun Char.asciiLower(): Char = if (this in 'A'..'Z') (code or 32).toChar() else this

private val unicodeWord = Regex("""\b""").containsMatchIn("é")
private val unicodeDigits = Regex("""\d""").matches("１")

internal fun Char.isRegexDigit() = this in '0'..'9' || this > '\u007f' && unicodeDigits && isDigit()

internal fun Char.isWord() = this == '_' || this in '0'..'9' || asciiLower() in 'a'..'z' ||
    this > '\u007f' && unicodeWord && isLetterOrDigit()

internal fun Char.isHtmlSpace(): Boolean = this == ' ' || this in '\t'..'\r'

internal fun String.skipHtmlSpace(from: Int): Int {
    var i = from
    while (i < length && this[i].isHtmlSpace()) i++
    return i
}

internal fun String.matchesAt(offset: Int, lower: String): Boolean {
    if (offset < 0 || offset > length - lower.length) return false
    for (i in lower.indices) {
        val c = this[offset + i]
        if (c != lower[i] && c.asciiLower() != lower[i]) {
            return c > '\u007f' && regionMatches(offset, lower, 0, lower.length, ignoreCase = true)
        }
    }
    return true
}
