package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.ui.components.matchesLocalSearchTerms
import com.yamibo.pocket300.ui.components.parseLocalSearchTerms
import java.time.LocalDate
import java.time.Year

internal enum class ThreadReadFilter { ALL, READ, UNREAD }

internal enum class ThreadPublicationOrder { NEWEST_FIRST, OLDEST_FIRST }

internal data class CustomListThreadsDisplaySnapshot(
    val threads: List<CustomListThread> = emptyList(),
    val displayedThreads: List<CustomListThread> = emptyList(),
    val counts: CustomListFilterCounts = CustomListFilterCounts(unread = 0, read = 0, all = 0),
    val loaded: Boolean = false,
)

internal fun buildCustomListThreadsDisplaySnapshot(
    threads: List<CustomListThread>,
    readThreadIds: Set<Int>,
    readFilter: ThreadReadFilter,
    publicationOrder: ThreadPublicationOrder,
    today: LocalDate = LocalDate.now(),
    query: String = "",
): CustomListThreadsDisplaySnapshot {
    val counts = customListFilterCounts(threads, readThreadIds)
    val displayReadIds = if (readFilter == ThreadReadFilter.ALL) emptySet() else readThreadIds
    val displayedThreads = filterAndSortCustomListThreads(
        threads = threads,
        readThreadIds = displayReadIds,
        readFilter = readFilter,
        publicationOrder = publicationOrder,
        today = today,
        query = query,
    )
    return CustomListThreadsDisplaySnapshot(
        threads = threads,
        displayedThreads = displayedThreads,
        counts = counts,
        loaded = true,
    )
}

internal fun toggleThreadSelection(selectedThreadIds: Set<Int>, threadId: Int): Set<Int> =
    if (threadId in selectedThreadIds) selectedThreadIds - threadId
    else selectedThreadIds + threadId

internal fun toggleAllDisplayedThreads(
    selectedThreadIds: Set<Int>,
    displayedThreadIds: Collection<Int>,
): Set<Int> {
    val displayed = displayedThreadIds.toSet()
    return if (displayed.isNotEmpty() && selectedThreadIds.containsAll(displayed)) {
        selectedThreadIds - displayed
    } else {
        selectedThreadIds + displayed
    }
}

internal fun filterAndSortCustomListThreads(
    threads: List<CustomListThread>,
    readThreadIds: Set<Int>,
    readFilter: ThreadReadFilter,
    publicationOrder: ThreadPublicationOrder,
    today: LocalDate = LocalDate.now(),
    query: String = "",
): List<CustomListThread> {
    if (threads.isEmpty()) return emptyList()
    val terms = parseLocalSearchTerms(query)
    val filtered = ArrayList<CustomListThread>(threads.size)
    for (thread in threads) {
        val matchesReadFilter = when (readFilter) {
            ThreadReadFilter.ALL -> true
            ThreadReadFilter.READ -> thread.threadId in readThreadIds
            ThreadReadFilter.UNREAD -> thread.threadId !in readThreadIds
        }
        if (!matchesReadFilter) continue
        if (terms.isEmpty() || matchesLocalSearchTerms(terms, thread.subject, thread.authorName, thread.forumName)) {
            filtered.add(thread)
        }
    }
    if (filtered.size < 2) return filtered

    val todayEpochDay = today.toEpochDay()
    val dated = Array(filtered.size) { index ->
        val thread = filtered[index]
        DatedThread(thread, publicationEpochDay(thread.createdAtText, today, todayEpochDay))
    }
    dated.sortWith(
        if (publicationOrder == ThreadPublicationOrder.OLDEST_FIRST) oldestFirstComparator
        else newestFirstComparator,
    )
    for (index in dated.indices) filtered[index] = dated[index].thread
    return filtered
}

private class DatedThread(val thread: CustomListThread, val epochDay: Long)

private val oldestFirstComparator = Comparator<DatedThread> { left, right ->
    val dateOrder = left.epochDay.compareTo(right.epochDay)
    if (dateOrder != 0) dateOrder else left.thread.threadId.compareTo(right.thread.threadId)
}
private val newestFirstComparator = oldestFirstComparator.reversed()

private val unknownPublicationEpochDay = LocalDate.MIN.toEpochDay()
private val datePatternUsesUnicodeDigits = Regex("\\d").matches("\u0660")
private val dateWhitespacePattern = Regex("\\s")
private val datePatternUsesUnicodeWhitespace = dateWhitespacePattern.matches("\u00a0")
private val datePatternMatchesVerticalTab = dateWhitespacePattern.matches("\u000b")
private val datePatternMatchesNextLine = dateWhitespacePattern.matches("\u0085")

private fun publicationEpochDay(text: String, today: LocalDate, todayEpochDay: Long): Long {
    var cursor = 0
    while (cursor < text.length && text[cursor].isWhitespace()) cursor++
    when {
        text.startsWith("今天", cursor) -> return todayEpochDay
        text.startsWith("昨天", cursor) -> return today.relativeEpochDay(todayEpochDay, 1)
        text.startsWith("前天", cursor) -> return today.relativeEpochDay(todayEpochDay, 2)
    }

    var firstMonthDayStart = -1
    while (cursor < text.length) {
        val start = cursor
        var digits = 0
        while (text.isDateDigitAt(cursor)) {
            cursor += text.dateDigitWidthAt(cursor)
            digits++
        }
        when (digits) {
            0 -> cursor++
            1, 2 -> if (firstMonthDayStart < 0) {
                val dayStart = text.nextDatePart(cursor, '月')
                if (dayStart >= 0 && text.isDateDigitAt(dayStart)) firstMonthDayStart = start
            }
            4 -> {
                val monthStart = text.nextDatePart(cursor, '年')
                if (monthStart < 0) continue
                val monthEnd = text.datePartEnd(monthStart)
                if (monthEnd == monthStart) continue
                val dayStart = text.nextDatePart(monthEnd, '月')
                if (dayStart < 0) continue
                val dayEnd = text.datePartEnd(dayStart)
                if (dayEnd == dayStart) continue

                val date = safeDate(
                    text.datePartValue(start, cursor),
                    text.datePartValue(monthStart, monthEnd),
                    text.datePartValue(dayStart, dayEnd),
                )
                if (date != null) return date.toEpochDay()
                if (firstMonthDayStart < 0) firstMonthDayStart = monthStart
                break
            }
        }
    }

    if (firstMonthDayStart >= 0) {
        val monthEnd = text.datePartEnd(firstMonthDayStart)
        val dayStart = text.nextDatePart(monthEnd, '月')
        val dayEnd = text.datePartEnd(dayStart)
        val candidate = safeDate(
            today.year,
            text.datePartValue(firstMonthDayStart, monthEnd),
            text.datePartValue(dayStart, dayEnd),
        )
        if (candidate != null) {
            return (if (candidate.isAfter(today)) candidate.minusYears(1) else candidate).toEpochDay()
        }
    }

    // Discuz thread IDs are increasing; callers use the ID as a stable tie-breaker for
    // relative or unrecognized date labels.
    return unknownPublicationEpochDay
}

private fun LocalDate.relativeEpochDay(todayEpochDay: Long, daysAgo: Long): Long {
    val epochDay = todayEpochDay - daysAgo
    return if (epochDay >= unknownPublicationEpochDay) epochDay else minusDays(daysAgo).toEpochDay()
}

private fun String.isDateDigitAt(index: Int): Boolean = index < length &&
    (this[index] in '0'..'9' || datePatternUsesUnicodeDigits && Character.isDigit(codePointAt(index)))

private fun String.dateDigitWidthAt(index: Int): Int = if (Character.isHighSurrogate(this[index])) 2 else 1

private fun String.nextDatePart(end: Int, localSeparator: Char): Int {
    var index = skipDateWhitespace(end)
    if (index == length) return -1
    val separator = this[index++]
    if (separator != '-' && separator != '/' && separator != '.' && separator != localSeparator) return -1
    return skipDateWhitespace(index)
}

private fun String.skipDateWhitespace(start: Int): Int {
    var index = start
    while (index < length && this[index].isDateWhitespace()) index++
    return index
}

private fun Char.isDateWhitespace(): Boolean = when (this) {
    ' ', '\t', '\n', '\u000c', '\r' -> true
    '\u000b' -> datePatternMatchesVerticalTab
    '\u0085' -> datePatternMatchesNextLine
    else -> datePatternUsesUnicodeWhitespace && Character.isSpaceChar(this)
}

private fun String.datePartEnd(start: Int): Int {
    if (!isDateDigitAt(start)) return start
    val end = start + dateDigitWidthAt(start)
    return if (isDateDigitAt(end)) end + dateDigitWidthAt(end) else end
}

private fun String.datePartValue(start: Int, end: Int): Int {
    var value = 0
    for (index in start until end) {
        val char = this[index]
        val digit = if (char in '0'..'9') char - '0' else Character.digit(char, 10)
        if (digit < 0) return substring(start, end).toInt()
        value = value * 10 + digit
    }
    return value
}

private fun safeDate(year: Int, month: Int, day: Int): LocalDate? {
    val maxDay = when (month) {
        2 -> if (Year.isLeap(year.toLong())) 29 else 28
        4, 6, 9, 11 -> 30
        1, 3, 5, 7, 8, 10, 12 -> 31
        else -> return null
    }
    return if (day in 1..maxDay) LocalDate.of(year, month, day) else null
}
