package com.yamibo.pocket300.api

internal fun String.decimalOrZero(): Int {
    val value = unsignedDecimalOrNegative()
    return if (value < 0) toIntOrNull() ?: 0 else value
}

internal fun String.unsignedDecimalOrNegative(): Int {
    if (length !in 1..10) return -1
    var value = 0L
    for (i in indices) {
        val digit = this[i] - '0'
        if (digit !in 0..9) return -1
        value = value * 10 + digit
    }
    return if (value <= Int.MAX_VALUE) value.toInt() else -1
}
