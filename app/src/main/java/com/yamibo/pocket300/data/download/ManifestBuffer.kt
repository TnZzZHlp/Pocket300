package com.yamibo.pocket300.data.download

internal class ManifestBuffer(capacity: Int) {
    private var data = CharArray(capacity)
    private var size = 0

    private fun reserve(count: Int) {
        if (count <= data.size - size) return
        val required = size.toLong() + count
        if (required > Int.MAX_VALUE) throw OutOfMemoryError("Manifest too large")
        data = data.copyOf(maxOf(required.toInt(), data.size + data.size / 2))
    }

    fun append(value: String): ManifestBuffer {
        reserve(value.length)
        value.toCharArray(data, size)
        size += value.length
        return this
    }

    fun append(c: Char) {
        reserve(1)
        data[size++] = c
    }

    fun append(value: Boolean) = append(if (value) "true" else "false")

    fun append(value: Long) = append(value.toString())

    fun append(value: Int) {
        if (value < 0) {
            append(value.toString())
            return
        }
        reserve(10)
        var n = value
        val first = size
        do {
            data[size++] = '0' + n % 10
            n /= 10
        } while (n > 0)
        var left = first
        var right = size - 1
        while (left < right) {
            val c = data[left]
            data[left++] = data[right]
            data[right--] = c
        }
    }

    fun nullableString(value: String?) {
        if (value == null) {
            append("null")
        } else {
            append('"')
            escaped(value)
            append('"')
        }
    }

    fun escaped(value: String) {
        var i = nextEscape(value, 0)
        if (i == value.length) {
            append(value)
            return
        }
        var start = 0
        while (i < value.length) {
            val c = value[i]
            val escape = ESCAPES[c.code]
            reserve(i - start + if (escape == 'u') 6 else 2)
            if (start < i) {
                value.toCharArray(data, size, start, i)
                size += i - start
            }
            data[size++] = '\\'
            data[size++] = escape
            if (escape == 'u') {
                data[size++] = HEX[c.code ushr 12]
                data[size++] = HEX[(c.code ushr 8) and 15]
                data[size++] = HEX[(c.code ushr 4) and 15]
                data[size++] = HEX[c.code and 15]
            }
            start = i + 1
            i = nextEscape(value, start)
        }
        reserve(value.length - start)
        value.toCharArray(data, size, start, value.length)
        size += value.length - start
    }

    private fun nextEscape(value: String, start: Int): Int {
        for (i in start until value.length) {
            val c = value[i]
            if (ESCAPES[c.code] == '\u0000') continue
            if (c != '/' || i > 0 && value[i - 1] == '<') return i
        }
        return value.length
    }

    override fun toString(): String = data.concatToString(0, size)
}

private const val HEX = "0123456789abcdef"

private val ESCAPES = CharArray(Char.MAX_VALUE.code + 1).apply {
    for (code in 0..159) {
        this[code] = when (code.toChar()) {
            '"', '\\', '/' -> code.toChar()
            '\b' -> 'b'
            '\u000c' -> 'f'
            '\n' -> 'n'
            '\r' -> 'r'
            '\t' -> 't'
            in ' '..'\u007f' -> '\u0000'
            else -> 'u'
        }
    }
    fill('u', 0x2000, 0x2100)
}
