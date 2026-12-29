package com.yamibo.pocket300.ui.screens

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val DEFAULT_DOWNLOAD_TIME_PATTERN = "yyyy-MM-dd HH:mm"
private const val MAX_CACHED_DOWNLOAD_TIME_PATTERNS = 16
private const val MILLIS_PER_DAY = 86_400_000L
private val localMinuteBuffer = ThreadLocal.withInitial(::CivilMinuteBuffer)
private val fourDigitYearDays = -719162L..2932896L
private val customDownloadTimeFormatters = ConcurrentHashMap<String, DateTimeFormatter>()

internal fun formatDownloadTime(
    downloadedAt: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    pattern: String = DEFAULT_DOWNLOAD_TIME_PATTERN,
): String {
    if (pattern == DEFAULT_DOWNLOAD_TIME_PATTERN) {
        val buffer = localMinuteBuffer.get()!!
        val localMillis = buffer.localMillis(downloadedAt, zoneId)
        val epochDay = if (localMillis >= 0) localMillis / MILLIS_PER_DAY else Math.floorDiv(localMillis, MILLIS_PER_DAY)
        if (epochDay in fourDigitYearDays) {
            val minute = (localMillis - epochDay * MILLIS_PER_DAY).toInt() / 60_000
            return buffer.format(epochDay.toInt(), minute)
        }
    }
    return Instant.ofEpochMilli(downloadedAt).atZone(zoneId).format(downloadTimeFormatter(pattern))
}

internal fun formatHistoryTime(readAt: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
    val buffer = localMinuteBuffer.get()!!
    val localMillis = buffer.localMillis(readAt, zoneId)
    val epochDay = Math.floorDiv(localMillis, MILLIS_PER_DAY)
    if (epochDay !in fourDigitYearDays) {
        return Instant.ofEpochMilli(readAt).atZone(zoneId).format(downloadTimeFormatter("MM-dd HH:mm"))
    }
    val minute = (localMillis - epochDay * MILLIS_PER_DAY).toInt() / 60_000
    return buffer.format(epochDay.toInt(), minute, start = 5)
}

internal fun formatLogTimestamp(timestamp: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
    val buffer = localMinuteBuffer.get()!!
    val localMillis = buffer.localMillis(timestamp, zoneId)
    val epochDay = Math.floorDiv(localMillis, MILLIS_PER_DAY)
    if (epochDay !in fourDigitYearDays) {
        return Instant.ofEpochMilli(timestamp).atZone(zoneId).format(downloadTimeFormatter("MM-dd HH:mm:ss.SSS"))
    }
    val dayMillis = (localMillis - epochDay * MILLIS_PER_DAY).toInt()
    return buffer.formatLog(epochDay.toInt(), dayMillis)
}

private class CivilMinuteBuffer {
    private val output = "0000-00-00 00:00:00.000".toCharArray()
    private var day = Int.MIN_VALUE
    private var cachedZone: ZoneId? = null
    private var windowStartMillis = Long.MAX_VALUE
    private var windowEndMillis = Long.MIN_VALUE
    private var cachedOffsetSeconds = 0

    fun localMillis(timestamp: Long, zoneId: ZoneId): Long {
        if (zoneId is ZoneOffset) return timestamp + zoneId.totalSeconds * 1000L
        if (zoneId === cachedZone && timestamp >= windowStartMillis && timestamp < windowEndMillis) {
            return timestamp + cachedOffsetSeconds * 1000L
        }
        val zoneRules = zoneId.rules
        val seconds: Int
        if (zoneRules.isFixedOffset) {
            seconds = zoneRules.getOffset(Instant.EPOCH).totalSeconds
            windowStartMillis = Long.MIN_VALUE
            windowEndMillis = Long.MAX_VALUE
        } else {
            val instant = Instant.ofEpochMilli(timestamp)
            seconds = zoneRules.getOffset(instant).totalSeconds
            val prev = zoneRules.previousTransition(instant)
            val next = zoneRules.nextTransition(instant)
            windowStartMillis = prev?.instant?.let { runCatching { it.toEpochMilli() }.getOrNull() } ?: Long.MIN_VALUE
            windowEndMillis = next?.instant?.let { runCatching { it.toEpochMilli() }.getOrNull() } ?: Long.MAX_VALUE
        }
        cachedZone = zoneId
        cachedOffsetSeconds = seconds
        return timestamp + seconds * 1000L
    }

    fun format(epochDay: Int, minute: Int, start: Int = 0): String {
        writeMinute(epochDay, minute)
        return String(output, start, 16 - start)
    }

    fun formatLog(epochDay: Int, dayMillis: Int): String {
        writeMinute(epochDay, dayMillis / 60_000)
        output.putDigits(17, dayMillis / 1000 % 60)
        output[20] = '0' + dayMillis / 100 % 10
        output.putDigits(21, dayMillis % 100)
        return String(output, 5, 18)
    }

    private fun writeMinute(epochDay: Int, minute: Int) {
        if (day != epochDay) {
            output.putDate(epochDay)
            day = epochDay
        }
        output.putDigits(11, minute / 60)
        output.putDigits(14, minute % 60)
    }
}

private fun CharArray.putDate(epochDay: Int) {
    val days = epochDay + 719468
    val era = days / 146097
    val dayOfEra = days - era * 146097
    val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36524 - dayOfEra / 146096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val marchMonth = (5 * dayOfYear + 2) / 153
    val day = dayOfYear - (153 * marchMonth + 2) / 5 + 1
    val month = if (marchMonth < 10) marchMonth + 3 else marchMonth - 9
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0

    putDigits(0, year / 100)
    putDigits(2, year % 100)
    putDigits(5, month)
    putDigits(8, day)
}

private fun CharArray.putDigits(start: Int, value: Int) {
    this[start] = '0' + value / 10
    this[start + 1] = '0' + value % 10
}

private fun downloadTimeFormatter(pattern: String): DateTimeFormatter {
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    customDownloadTimeFormatters[pattern]?.let { formatter ->
        if (formatter.locale == locale) return formatter
        return formatter.withLocale(locale).also { customDownloadTimeFormatters[pattern] = it }
    }
    val formatter = DateTimeFormatter.ofPattern(pattern, locale)
    synchronized(customDownloadTimeFormatters) {
        if (customDownloadTimeFormatters.size < MAX_CACHED_DOWNLOAD_TIME_PATTERNS) {
            customDownloadTimeFormatters.putIfAbsent(pattern, formatter)
        }
    }
    return formatter
}
