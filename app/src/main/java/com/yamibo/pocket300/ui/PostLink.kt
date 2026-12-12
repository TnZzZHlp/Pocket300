package com.yamibo.pocket300.ui

import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.html.isRegexDigit
import com.yamibo.pocket300.html.matchesAt
import java.net.URI

internal sealed interface PostLinkTarget {
    data class Thread(
        val id: Int,
        val postId: Int? = null,
        val page: Int? = null,
    ) : PostLinkTarget
    data class Forum(val id: Int) : PostLinkTarget
    data class External(val url: String) : PostLinkTarget
}

private val plainUriChars = BooleanArray(128) {
    val c = it.toChar()
    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.!~*'();/@&=+$,?"
}

internal fun resolvePostLink(rawUrl: String): PostLinkTarget {
    val trimmed = rawUrl.trim()
    val escaped = "&amp;" in trimmed
    val value = if (escaped) trimmed.replace("&amp;", "&") else trimmed
    val start = when {
        value.startsWith("$YAMIBO_ORIGIN/") -> YAMIBO_ORIGIN.length
        value.startsWith("https://") -> return externalHttpLink(value, 8)
        value.startsWith("http://") -> return externalHttpLink(value, 7)
        value.startsWith("//") -> return resolveUri(value)
        else -> 0
    }
    var query = value.length
    var fragment = value.length
    var hasDash = false
    for (i in start until value.length) {
        val c = value[i]
        when {
            c == '?' && query == value.length && fragment == value.length -> query = i
            c == '#' && fragment == value.length -> fragment = i
            c == '-' -> hasDash = true
            c.code >= plainUriChars.size || !plainUriChars[c.code] -> return resolveUri(value)
        }
    }
    if (escaped && "&amp;" in value) return resolveUri(value)
    if (query < fragment || hasDash) {
        resolveTarget(
            value, start, minOf(query, fragment),
            value, query + 1, fragment,
            value, fragment + 1,
        )?.let { return it }
    }
    val url = when {
        start > 0 -> value
        value.startsWith('/') -> "$YAMIBO_ORIGIN$value"
        else -> "$YAMIBO_ORIGIN/$value"
    }
    return PostLinkTarget.External(url)
}

private fun externalHttpLink(value: String, host: Int): PostLinkTarget {
    var i = host
    while (i < value.length && value[i] != '/') {
        val c = value[i]
        if (c !in 'a'..'z' && c !in 'A'..'Z' && c !in '0'..'9' && c != '.' && c != '-') return resolveUri(value)
        i++
    }
    if (i == host || value.matchesAt(i - 10, "yamibo.com")) return resolveUri(value)
    var fragment = false
    while (i < value.length) {
        val c = value[i++]
        if (c == '#' && !fragment) fragment = true
        else if (c.code >= plainUriChars.size || !plainUriChars[c.code]) return resolveUri(value)
    }
    return PostLinkTarget.External(value)
}

private fun resolveUri(value: String): PostLinkTarget {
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
        val path = uri.path.orEmpty()
        resolveTarget(path, 0, path.length, query, 0, query.length, uri.rawFragment.orEmpty(), 0)?.let { return it }
    }
    return PostLinkTarget.External(url)
}

private fun resolveTarget(
    path: String, pathStart: Int, pathEnd: Int,
    query: String, queryStart: Int, queryEnd: Int,
    fragment: String, fragmentStart: Int,
): PostLinkTarget? {
    var queryPid: Int? = null
    var queryTid: Int? = null
    var queryPtid: Int? = null
    var queryPage: Int? = null
    var queryFid: Int? = null
    var fieldStart = queryStart
    while (fieldStart < queryEnd) {
        val fieldEnd = query.indexOf('&', fieldStart).let { if (it < 0 || it > queryEnd) queryEnd else it }
        val fieldLength = fieldEnd - fieldStart
        when {
            fieldLength > 3 && query[fieldStart + 3] == '=' -> when {
                queryPid == null && query.matchesAt(fieldStart, "pid") ->
                    queryPid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
                queryTid == null && query.matchesAt(fieldStart, "tid") ->
                    queryTid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
                queryFid == null && query.matchesAt(fieldStart, "fid") ->
                    queryFid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
            }
            fieldLength > 4 && query[fieldStart + 4] == '=' -> when {
                queryPtid == null && query.matchesAt(fieldStart, "ptid") ->
                    queryPtid = query.intInRangeOrNull(fieldStart + 5, fieldEnd)
                queryPage == null && query.matchesAt(fieldStart, "page") ->
                    queryPage = query.intInRangeOrNull(fieldStart + 5, fieldEnd)
            }
        }
        fieldStart = fieldEnd + 1
    }
    val postId = queryPid ?: if (fragment.matchesAt(fragmentStart, "pid")) {
        val start = fragmentStart + 3
        if ((start until fragment.length).all { fragment[it].isRegexDigit() }) {
            fragment.intInRangeOrNull(start, fragment.length)
        } else null
    } else null
    val threadId = queryTid ?: queryPtid.takeIf { postId != null } ?: path.findId("thread-", pathStart, pathEnd)
    if (threadId != null) return PostLinkTarget.Thread(threadId, postId, queryPage)
    val forumId = queryFid ?: path.findId("forum-", pathStart, pathEnd)
    return forumId?.let { PostLinkTarget.Forum(it) }
}

private fun String.findId(prefix: String, start: Int, end: Int): Int? {
    var segment = start
    while (segment + prefix.length < end) {
        if (matchesAt(segment, prefix)) {
            val digits = segment + prefix.length
            var i = digits
            while (i < end && this[i].isRegexDigit()) i++
            if (i > digits && (i == end || this[i] == '-' || this[i] == '.' || this[i] == '/')) {
                return intInRangeOrNull(digits, i)
            }
        }
        val slash = indexOf('/', segment)
        if (slash < 0) break
        segment = slash + 1
    }
    return null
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
