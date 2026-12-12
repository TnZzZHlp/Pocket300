package com.yamibo.pocket300.ui.screens

private const val INSERTION_RUN = 16

internal inline fun <T> List<T>.sortedByIndex(before: (Int, Int) -> Boolean): List<T> {
    val count = size
    if (count < 2) return toList()
    var order = IntArray(count) { it }
    var start = 0
    while (start < count) {
        val end = start + minOf(INSERTION_RUN, count - start)
        for (index in start + 1 until end) {
            var position = index
            while (position > start && before(index, order[position - 1])) {
                order[position] = order[position - 1]
                position--
            }
            order[position] = index
        }
        start = end
    }
    if (count > INSERTION_RUN) {
        var buffer = IntArray(count)
        var width = INSERTION_RUN
        while (width < count) {
            start = 0
            while (start < count) {
                val mid = start + minOf(width, count - start)
                val end = mid + minOf(width, count - mid)
                var left = start
                var right = mid
                var dest = start
                if (right < end && before(order[right], order[mid - 1])) {
                    while (left < mid && right < end) {
                        buffer[dest++] = if (before(order[right], order[left])) order[right++] else order[left++]
                    }
                }
                if (right == mid) {
                    order.copyInto(buffer, dest, left, end)
                } else if (left == mid) {
                    order.copyInto(buffer, dest, right, end)
                } else {
                    order.copyInto(buffer, dest, left, mid)
                }
                start = end
            }
            val swap = order
            order = buffer
            buffer = swap
            width += minOf(width, count - width)
        }
    }
    return List(count) { this[order[it]] }
}
