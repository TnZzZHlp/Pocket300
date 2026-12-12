package com.yamibo.pocket300.json

import org.json.JSONException
import org.json.JSONTokener

private val NO_FIELDS = JsonFields()

internal class JsonCursor(private val source: String) {
    private var position = 0
    private var scratch: StringBuilder? = null
    private var unknownName = ""

    fun peek(): Char {
        var i = position
        while (i < source.length) {
            val c = source[i]
            if (c > ' ') {
                position = i
                return c
            }
            if (c == '\u0000') break
            i++
        }
        fail("Unexpected end of input")
    }

    private fun take(c: Char): Boolean {
        if (peek() != c) return false
        position++
        return true
    }

    private fun expect(c: Char) {
        if (!take(c)) fail("Expected '$c'")
    }

    private fun hasNext(end: Char): Boolean {
        val c = peek()
        position++
        if (c == end) return false
        if (c != ',' && !(end == '}' && c == ';')) fail("Expected ',' or '$end'")
        return !take(end)
    }

    inline fun readObject(
        fields: JsonFields,
        required: Int = fields.required,
        depth: Int = 0,
        read: (String) -> Unit,
    ) {
        expect('{')
        var seen = 0
        var unknown: HashSet<String>? = null
        if (!take('}')) {
            do {
                val index = fieldIndex(fields)
                expect(':')
                if (index < 0) {
                    if (unknown == null) unknown = HashSet()
                    if (!unknown.add(unknownName)) fail("Duplicate key $unknownName")
                    skipValue(depth + 1)
                } else {
                    val bit = 1 shl index
                    val name = fields.names[index]
                    if (seen and bit != 0) fail("Duplicate key $name")
                    seen = seen or bit
                    read(name)
                }
            } while (hasNext('}'))
        }
        val missing = required and seen.inv()
        if (missing != 0) fail("Missing ${fields.names[missing.countTrailingZeroBits()]}")
    }

    inline fun readArray(allowHoles: Boolean = false, read: () -> Unit): Int {
        expect('[')
        var count = 0
        if (!take(']')) {
            do {
                if (!allowHoles || peek() != ',') read()
                count++
            } while (hasNext(']'))
        }
        return count
    }

    private fun fieldIndex(fields: JsonFields): Int {
        val quote = peek()
        if (quote == '"' && position + 1 < source.length) {
            val index = fields.matchQuoted(source, position + 1)
            if (index >= 0) {
                position += fields.names[index].length + 2
                return index
            }
        }
        val name = if (quote == '"' || quote == '\'') quoted() else bareToken()
        unknownName = name
        return fields.names.indexOf(name)
    }

    fun skipValue(depth: Int = 0) {
        if (depth > 512) fail("Nesting too deep")
        when (peek()) {
            '{' -> readObject(NO_FIELDS, depth = depth) {}
            '[' -> readArray(allowHoles = true) { skipValue(depth + 1) }
            '"', '\'' -> quoted(skip = true)
            else -> bareEnd()
        }
    }

    fun readNull(): Boolean {
        val first = peek()
        if ((first == 'n' || first == 'N') &&
            source.regionMatches(position, "null", 0, 4, true) && isEnd(position + 4)
        ) {
            position += 4
            return true
        }
        return false
    }

    fun string(): String = when (peek()) {
        '"', '\'' -> quoted()
        else -> bareValue() as? String ?: fail("Expected string")
    }

    fun text(): String? {
        val value = when (peek()) {
            '"', '\'' -> quoted()
            '{', '[' -> {
                skipValue()
                return null
            }
            else -> bareValue() as? String ?: return null
        }
        if (value.isEmpty()) return null
        if (!value.first().isWhitespace() && !value.last().isWhitespace()) return value
        return value.trim().takeIf { it.isNotEmpty() }
    }

    private fun quoted(skip: Boolean = false): String {
        val quote = source[position++]
        var start = position
        var i = start
        var buffer: StringBuilder? = null
        while (i < source.length) {
            val c = source[i++]
            if (c == quote) {
                position = i
                if (skip) return ""
                return buffer?.append(source, start, i - 1)?.toString() ?: source.substring(start, i - 1)
            }
            if (c == '\\') {
                if (i == source.length) fail("Unterminated escape")
                val end = i - 1
                val escaped = when (val escape = source[i++]) {
                    '"', '\'', '/', '\\' -> escape
                    'b' -> '\b'
                    'f' -> '\u000c'
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    'u' -> {
                        if (source.length - i < 4) fail("Incomplete unicode escape")
                        var code = 0
                        repeat(4) {
                            val digit = source[i++].digitToIntOrNull(16) ?: fail("Invalid unicode escape")
                            code = code * 16 + digit
                        }
                        code.toChar()
                    }
                    else -> fail("Invalid escape")
                }
                if (!skip) {
                    if (buffer == null) {
                        buffer = scratch ?: StringBuilder(128).also { scratch = it }
                        buffer.setLength(0)
                    }
                    buffer.append(source, start, end).append(escaped)
                }
                start = i
            } else if (c == '\n' || c == '\r' || c == '\u0000') {
                fail("Unterminated string")
            }
        }
        fail("Unterminated string")
    }

    fun boolean(): Boolean {
        val first = peek()
        if (first == 't' && source.startsWith("true", position)) {
            position += 4
            return true
        }
        if (first == 'f' && source.startsWith("false", position)) {
            position += 5
            return false
        }
        val token = if (first == '"' || first == '\'') quoted() else bareToken()
        if (token.equals("true", true)) return true
        if (token.equals("false", true)) return false
        fail("Expected boolean")
    }

    fun int(): Int {
        val first = peek()
        if (first == '"' || first == '\'') return quoted().toIntOrNull() ?: fail("Expected integer")
        val start = position
        val value = integerLiteral()
        if (position != start) return value.toInt()
        return when (val raw = bareValue()) {
            is Number -> raw.toInt()
            is String -> raw.toIntOrNull() ?: fail("Expected integer")
            else -> fail("Expected integer")
        }
    }

    fun long(): Long {
        val first = peek()
        if (first == '"' || first == '\'') return quoted().toLongOrNull() ?: fail("Expected long")
        val start = position
        val value = integerLiteral()
        if (position != start) return value
        return when (val raw = bareValue()) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull() ?: fail("Expected long")
            else -> fail("Expected long")
        }
    }

    fun optInt(fallback: Int = 0): Int {
        val token = when (peek()) {
            '{', '[' -> {
                skipValue()
                return fallback
            }
            '"', '\'' -> quoted()
            else -> {
                val start = position
                val value = integerLiteral()
                if (position != start) return value.toInt()
                bareToken()
            }
        }
        if (!isNumericToken(token)) return fallback
        return token.toIntOrNull() ?: token.toBigDecimalOrNull()?.toInt() ?: fallback
    }

    private fun isNumericToken(token: String): Boolean {
        if (token.isEmpty() || (token[0] !in '0'..'9' && token[0] != '-')) return false
        val start = if (token[0] == '-') 1 else 0
        if (token.any { it == '.' || it == 'e' || it == 'E' }) return true
        if (token.length > start + 1 && token[start] == '0' && token[start + 1] in '0'..'9') return false
        for (i in start until token.length) if (!token[i].isDigit()) return false
        return start < token.length
    }

    private fun integerLiteral(): Long {
        var i = position
        val negative = source[i] == '-'
        if (negative) i++
        val start = i
        var result = 0L
        while (i < source.length) {
            val digit = source[i].code - '0'.code
            if (digit !in 0..9) break
            result = result * 10 + digit
            i++
        }
        if (i == start || i - start > 18 || (i - start > 1 && source[start] == '0') || !isEnd(i)) return 0
        position = i
        return if (negative) -result else result
    }

    fun double(optional: Boolean = false): Double {
        val token = when (peek()) {
            '"', '\'' -> quoted()
            '{', '[' -> {
                if (!optional) fail("Expected number")
                skipValue()
                return Double.NaN
            }
            else -> {
                if (source[position] in '0'..'9') {
                    val value = shortDecimal()
                    if (!value.isNaN()) return value
                }
                bareToken()
            }
        }
        if (optional && !isNumericToken(token)) return Double.NaN
        return try {
            token.toDouble()
        } catch (_: NumberFormatException) {
            if (!optional) fail("Expected number")
            Double.NaN
        }
    }

    private fun shortDecimal(): Double {
        var i = position
        var value = 0L
        var divisor = 1L
        var fractional = false
        while (i < source.length && i - position < 15) {
            val c = source[i]
            if (c in '0'..'9') {
                value = value * 10 + (c - '0')
                if (fractional) divisor *= 10
            } else if (c == '.' && !fractional) {
                fractional = true
            } else break
            i++
        }
        if (!isEnd(i) || (!fractional && i - position > 1 && source[position] == '0')) return Double.NaN
        position = i
        return value.toDouble() / divisor
    }

    private fun isEnd(index: Int): Boolean = index == source.length || when (source[index]) {
        ',', '}', ']', ';', ' ', '\r', '\n', '\t' -> true
        else -> false
    }

    private fun bareValue(): Any = JSONTokener(bareToken()).nextValue()

    private fun bareToken(): String {
        val start = position
        return source.substring(start, bareEnd())
    }

    private fun bareEnd(): Int {
        var i = position
        while (i < source.length) {
            val c = source[i]
            if (c < ' ' || c in ",:]}/\\\"[{;=#") break
            i++
        }
        if (i == position) fail("Expected value")
        position = i
        while (source[i - 1] == ' ') i--
        return i
    }

    private fun fail(message: String): Nothing = throw JSONException("$message at character $position")
}
