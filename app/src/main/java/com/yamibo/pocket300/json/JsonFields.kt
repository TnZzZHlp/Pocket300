package com.yamibo.pocket300.json

internal class JsonFields(
    vararg val names: String,
    optional: Set<String> = emptySet(),
) {
    private val byInitial = IntArray(32) { -1 }
    private val next = IntArray(names.size)
    private val quotedEnds = Array(names.size) { (names[it] + "\":").toCharArray() }
    val required: Int

    init {
        require(names.size <= Int.SIZE_BITS)
        var mask = 0
        for (index in names.indices.reversed()) {
            val name = names[index]
            if (name !in optional) mask = mask or (1 shl index)
            val initial = name[0].code and byInitial.lastIndex
            next[index] = byInitial[initial]
            byInitial[initial] = index
        }
        required = mask
    }

    fun matchQuoted(source: String, start: Int): Int {
        var index = byInitial[source[start].code and byInitial.lastIndex]
        while (index >= 0) {
            val token = quotedEnds[index]
            if (token.size <= source.length - start && source[start + token.size - 1] == ':') {
                var i = 0
                while (i < token.size - 1 && source[start + i] == token[i]) i++
                if (i == token.size - 1) return index
            }
            index = next[index]
        }
        return -1
    }
}
