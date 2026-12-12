package com.yamibo.pocket300.api

private val plainUrlChars = BooleanArray(128) {
    val c = it.toChar()
    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.!~*'();/@&=+$,?"
}

internal fun String.hasPlainUrlTail(start: Int): Boolean {
    for (i in start until length) {
        val c = this[i].code
        if (c >= plainUrlChars.size || !plainUrlChars[c]) return false
    }
    return true
}
