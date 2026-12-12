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
        val offsetSeconds = if (zoneId is ZoneOffset) zoneId.totalSeconds else {
            val rules = zoneId.rules
            rules.getOffset(if (rules.isFixedOffset) Instant.EPOCH else Instant.ofEpochMilli(downloadedAt)).totalSeconds
        }
        val localMillis = downloadedAt + offsetSeconds * 1000L
        val epochDay = if (localMillis >= 0) localMillis / MILLIS_PER_DAY else Math.floorDiv(localMillis, MILLIS_PER_DAY)
        if (epochDay in fourDigitYearDays) {
            val minute = (localMillis - epochDay * MILLIS_PER_DAY).toInt() / 60_000
            return localMinuteBuffer.get()!!.format(epochDay.toInt(), minute)
        }
    }
    return Instant.ofEpochMilli(downloadedAt).atZone(zoneId).format(downloadTimeFormatter(pattern))
}

private class CivilMinuteBuffer {
    private val output = "0000-00-00 00:00".toCharArray()
    private var day = Int.MIN_VALUE

    fun format(epochDay: Int, minute: Int): String {
        if (day != epochDay) {
            output.putDate(epochDay)
            day = epochDay
        }
        output.putDigits(11, minute / 60)
        output.putDigits(14, minute % 60)
        return String(output)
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
