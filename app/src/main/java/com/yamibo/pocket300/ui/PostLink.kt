package com.yamibo.pocket300.ui

import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import java.net.URI
import java.util.regex.Pattern

internal sealed interface PostLinkTarget {
    data class Thread(
        val id: Int,
        val postId: Int? = null,
        val page: Int? = null,
    ) : PostLinkTarget
    data class Forum(val id: Int) : PostLinkTarget
    data class External(val url: String) : PostLinkTarget
}

private val PID_FRAGMENT_PATTERN = Regex("^pid(\\d+)$", RegexOption.IGNORE_CASE).toPattern()
private val THREAD_PATH_PATTERN = Regex("(?:^|/)thread-(\\d+)(?:-|\\.|/|$)", RegexOption.IGNORE_CASE).toPattern()
private val FORUM_PATH_PATTERN = Regex("(?:^|/)forum-(\\d+)(?:-|\\.|/|$)", RegexOption.IGNORE_CASE).toPattern()

internal fun resolvePostLink(rawUrl: String): PostLinkTarget {
    val trimmed = rawUrl.trim()
    val value = if ("&amp;" in trimmed) trimmed.replace("&amp;", "&") else trimmed
    val absolute = if (!value.startsWith("/") && ':' in value) {
        parseUriOrNull(value)?.takeIf { it.scheme != null }
    } else {
        null
    }
    val url = when {
        value.startsWith("//") -> "https:$value"
        absolute != null -> value
        value.startsWith("/") -> "$YAMIBO_ORIGIN$value"
        else -> "$YAMIBO_ORIGIN/$value"
    }
    val uri = absolute ?: parseUriOrNull(url) ?: return PostLinkTarget.External(url)
    val host = uri.host
    val isYamibo = host != null && (
        host.equals("yamibo.com", ignoreCase = true) ||
            (host.length > 11 && host.endsWith(".yamibo.com", ignoreCase = true))
        )
    if (isYamibo) {
        val rawQuery = uri.rawQuery.orEmpty()
        val query = if ("&amp;" in rawQuery) rawQuery.replace("&amp;", "&") else rawQuery
        var queryPid: Int? = null
        var queryTid: Int? = null
        var queryPtid: Int? = null
        var queryPage: Int? = null
        var queryFid: Int? = null
        var fieldStart = 0
        while (fieldStart < query.length) {
            val fieldEnd = query.indexOf('&', fieldStart).let { if (it < 0) query.length else it }
            val fieldLength = fieldEnd - fieldStart
            when {
                fieldLength > 3 && query[fieldStart + 3] == '=' -> when {
                    queryPid == null && query.regionMatches(fieldStart, "pid", 0, 3, ignoreCase = true) ->
                        queryPid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
                    queryTid == null && query.regionMatches(fieldStart, "tid", 0, 3, ignoreCase = true) ->
                        queryTid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
                    queryFid == null && query.regionMatches(fieldStart, "fid", 0, 3, ignoreCase = true) ->
                        queryFid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
                }
                fieldLength > 4 && query[fieldStart + 4] == '=' -> when {
                    queryPtid == null && query.regionMatches(fieldStart, "ptid", 0, 4, ignoreCase = true) ->
                        queryPtid = query.intInRangeOrNull(fieldStart + 5, fieldEnd)
                    queryPage == null && query.regionMatches(fieldStart, "page", 0, 4, ignoreCase = true) ->
                        queryPage = query.intInRangeOrNull(fieldStart + 5, fieldEnd)
                }
            }
            fieldStart = fieldEnd + 1
        }
        val postId = queryPid ?: uri.rawFragment?.let { fragment ->
            val matcher = PID_FRAGMENT_PATTERN.matcher(fragment)
            if (matcher.matches()) fragment.intInRangeOrNull(matcher.start(1), matcher.end(1)) else null
        }
        // Discuz permanent links to a floor use ptid instead of tid.
        val queryThreadId = queryTid ?: queryPtid.takeIf { postId != null }
        val seoPath = if (queryThreadId == null) uri.path?.takeIf { '-' in it } else null
        val threadId = queryThreadId ?: seoPath?.let { THREAD_PATH_PATTERN.findId(it) }
        if (threadId != null) return PostLinkTarget.Thread(threadId, postId, queryPage)

        val forumId = queryFid ?: seoPath?.let { FORUM_PATH_PATTERN.findId(it) }
        if (forumId != null) return PostLinkTarget.Forum(forumId)
    }
    return PostLinkTarget.External(url)
}

private fun Pattern.findId(text: String): Int? {
    val matcher = matcher(text)
    return if (matcher.find()) text.intInRangeOrNull(matcher.start(1), matcher.end(1)) else null
}

private fun String.intInRangeOrNull(start: Int, end: Int): Int? {
    if (start == end) return null
    val negative = this[start] == '-'
    var index = if (negative || this[start] == '+') start + 1 else start
    if (index == end) return null

    val limit = if (negative) -(Int.MIN_VALUE.toLong()) else Int.MAX_VALUE.toLong()
    var value = 0L
    while (index < end) {
        val char = this[index++]
        val digit = if (char in '0'..'9') char - '0' else Character.digit(char, 10)
        if (digit < 0) return null
        value = value * 10 + digit
        if (value > limit) return null
    }
    return (if (negative) -value else value).toInt()
}

private fun parseUriOrNull(value: String): URI? = runCatching { URI(value) }.getOrNull()
