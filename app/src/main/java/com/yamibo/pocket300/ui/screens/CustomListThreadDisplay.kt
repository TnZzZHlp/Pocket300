package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.ItemRank
import com.yamibo.pocket300.data.PublicationDay
import com.yamibo.pocket300.data.RankGroup
import com.yamibo.pocket300.ui.components.LocalSearchMatcher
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
    val matcher = if (query.isEmpty()) null else LocalSearchMatcher(query)
    val filtered = ArrayList<CustomListThread>(threads.size)
    val selectAll = readFilter == ThreadReadFilter.ALL
    val selectRead = readFilter == ThreadReadFilter.READ
    val counts = customListFilterCounts(threads, readThreadIds) { thread, read ->
        if (!selectAll && selectRead != read) return@customListFilterCounts
        if (matcher != null && thread.lastMatchingQuery != query) {
            if (!matcher.matches(thread.subject, thread.authorName, thread.forumName)) return@customListFilterCounts
            thread.lastMatchingQuery = query
        }
        filtered.add(thread)
    }
    return CustomListThreadsDisplaySnapshot(
        threads = threads,
        displayedThreads = sortByPublication(filtered, publicationOrder, today),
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
    if (readFilter == ThreadReadFilter.ALL && query.isBlank()) {
        if (threads.size == 1) return threads.toList()
        val source = if (threads is RandomAccess) threads else threads.toList()
        return sortByPublication(source, publicationOrder, today)
    }
    return buildCustomListThreadsDisplaySnapshot(
        threads,
        if (readFilter == ThreadReadFilter.ALL) emptySet() else readThreadIds,
        readFilter,
        publicationOrder,
        today,
        query,
    ).displayedThreads
}

private fun sortByPublication(
    filtered: List<CustomListThread>,
    publicationOrder: ThreadPublicationOrder,
    today: LocalDate,
): List<CustomListThread> {
    if (filtered.size < 2) return filtered

    val todayEpochDay = today.toEpochDay()
    val ascending = publicationOrder == ThreadPublicationOrder.OLDEST_FIRST
    filtered.byExistingRank(todayEpochDay, reverse = !ascending) { it.publicationRank }?.let { return it }
    val days = LongArray(filtered.size) { filtered[it].publicationEpochDay(today, todayEpochDay) }
    var hasTies = false
    val sorted = filtered.sortedByIndex { left, right ->
        val byDay = days[left].compareTo(days[right])
        val order = if (byDay != 0) byDay else filtered[left].threadId.compareTo(filtered[right].threadId)
        if (order == 0) hasTies = true
        if (ascending) order < 0 else order > 0
    }
    if (!hasTies && sorted.size >= MIN_RANKED_SIZE) {
        val group = RankGroup(sorted.size, todayEpochDay)
        for (index in sorted.indices) {
            sorted[index].publicationRank = ItemRank(group, if (ascending) index else sorted.lastIndex - index)
        }
    }
    return sorted
}

private val unknownPublicationEpochDay = LocalDate.MIN.toEpochDay()
private val datePatternUsesUnicodeDigits = Regex("\\d").matches("\u0660")
private val dateWhitespacePattern = Regex("\\s")
private val datePatternUsesUnicodeWhitespace = dateWhitespacePattern.matches("\u00a0")
private val datePatternMatchesVerticalTab = dateWhitespacePattern.matches("\u000b")
private val datePatternMatchesNextLine = dateWhitespacePattern.matches("\u0085")

private fun CustomListThread.publicationEpochDay(today: LocalDate, todayEpochDay: Long): Long {
    val cached = publicationDay
    if (cached != null && (cached.relativeTo == Long.MIN_VALUE || cached.relativeTo == todayEpochDay)) {
        return cached.epochDay
    }
    val parsed = parsePublicationDay(createdAtText, today, todayEpochDay)
    publicationDay = parsed
    return parsed.epochDay
}

private fun parsePublicationDay(text: String, today: LocalDate, todayEpochDay: Long): PublicationDay {
    var cursor = 0
    while (cursor < text.length && text[cursor].isWhitespace()) cursor++
    if (cursor + 1 < text.length && text[cursor + 1] == '天') {
        when (text[cursor]) {
            '今' -> return PublicationDay(todayEpochDay, todayEpochDay)
            '昨' -> return PublicationDay(today.relativeEpochDay(todayEpochDay, 1), todayEpochDay)
            '前' -> return PublicationDay(today.relativeEpochDay(todayEpochDay, 2), todayEpochDay)
        }
    }

    if (text.lastOrNull() == '前') {
        var end = cursor
        while (end < text.length && text[end] in '0'..'9') end++
        val unit = text.skipDateWhitespace(end)
        if (text.length - unit == 2 && text.startsWith("天前", unit) ||
            text.length - unit == 3 && text.startsWith("小时前", unit)
        ) return PublicationDay(unknownPublicationEpochDay)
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

                val date = publicationDay(
                    text.datePartValue(start, cursor),
                    text.datePartValue(monthStart, monthEnd),
                    text.datePartValue(dayStart, dayEnd),
                )
                if (date != unknownPublicationEpochDay) return PublicationDay(date)
                if (firstMonthDayStart < 0) firstMonthDayStart = monthStart
                break
            }
        }
    }

    if (firstMonthDayStart >= 0) {
        val monthEnd = text.datePartEnd(firstMonthDayStart)
        val dayStart = text.nextDatePart(monthEnd, '月')
        val dayEnd = text.datePartEnd(dayStart)
        val month = text.datePartValue(firstMonthDayStart, monthEnd)
        val day = text.datePartValue(dayStart, dayEnd)
        val candidate = publicationDay(today.year, month, day)
        val epochDay = when {
            candidate <= todayEpochDay -> candidate
            today.year == Year.MIN_VALUE -> LocalDate.of(today.year, month, day).minusYears(1).toEpochDay()
            else -> publicationDay(today.year - 1, month, if (month == 2 && day == 29) 28 else day)
        }
        return PublicationDay(epochDay, todayEpochDay)
    }

    return PublicationDay(unknownPublicationEpochDay)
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

private fun publicationDay(year: Int, month: Int, day: Int): Long {
    val maxDay = when (month) {
        2 -> if (Year.isLeap(year.toLong())) 29 else 28
        4, 6, 9, 11 -> 30
        1, 3, 5, 7, 8, 10, 12 -> 31
        else -> return unknownPublicationEpochDay
    }
    if (day !in 1..maxDay) return unknownPublicationEpochDay
    val marchYear = if (month <= 2) year - 1 else year
    val era = Math.floorDiv(marchYear, 400)
    val yearOfEra = marchYear - era * 400
    val marchMonth = if (month <= 2) month + 9 else month - 3
    val dayOfYear = (153 * marchMonth + 2) / 5 + day - 1
    return era * 146097L + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719468
}
