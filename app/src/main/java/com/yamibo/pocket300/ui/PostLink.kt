package com.yamibo.pocket300.ui

import com.yamibo.pocket300.api.YAMIBO_ORIGIN
import com.yamibo.pocket300.api.hasPlainUrlTail
import com.yamibo.pocket300.html.asciiLower
import com.yamibo.pocket300.html.isRegexDigit
import com.yamibo.pocket300.html.matchesAt
import java.net.URI

private const val YAMIBO_ORIGIN_PREFIX = "$YAMIBO_ORIGIN/"

internal sealed interface PostLinkTarget {
    data class Thread(
        val id: Int,
        val postId: Int? = null,
        val page: Int? = null,
    ) : PostLinkTarget
    data class Forum(val id: Int) : PostLinkTarget
    data class External(val url: String) : PostLinkTarget
}

internal fun resolvePostLink(rawUrl: String): PostLinkTarget {
    val value = rawUrl.trim()
    if ("&amp;" in value) return unescapedLink(value.replace("&amp;", "&"), true)
    return unescapedLink(value, false)
}

private fun unescapedLink(value: String, escaped: Boolean): PostLinkTarget {
    val start = when {
        value.startsWith(YAMIBO_ORIGIN_PREFIX) -> YAMIBO_ORIGIN.length
        value.startsWith("https://") -> return externalHttpLink(value, 8)
        value.startsWith("http://") -> return externalHttpLink(value, 7)
        value.startsWith("//") -> return resolveUri(value)
        else -> 0
    }
    if (escaped && "&amp;" in value) return resolveUri(value)
    return resolveYamiboLink(value, start)
}

private fun resolveYamiboLink(value: String, start: Int): PostLinkTarget {
    val hash = value.indexOf('#', start)
    val mainEnd = if (hash >= 0) hash else value.length
    if (hash >= 0) {
        for (i in start until mainEnd) {
            val c = value[i]
            if (c <= ' ' || c == '%' || c == '\\' || c == '<' || c == '>' || c == '"' || c == '{' || c == '}' || c == '|' || c == '^' || c == '`' || c == '[' || c == ']' || c > '\u007f') {
                return resolveUri(value)
            }
        }
        for (i in hash + 1 until value.length) {
            val c = value[i]
            if (c <= ' ' || c == '%' || c == '\\' || c == '<' || c == '>' || c == '"' || c > '\u007f') {
                return resolveUri(value)
            }
        }
    } else if (!value.hasPlainUrlTail(start)) {
        return resolveUri(value)
    }
    val query = value.indexOf('?', start).let { if (it in start until mainEnd) it else -1 }
    if (query >= 0 || hash >= 0) {
        val pathEnd = if (query >= 0) query else mainEnd
        val queryStart = if (query >= 0) query + 1 else mainEnd
        val fragmentStart = if (hash >= 0) hash + 1 else value.length
        resolveTarget(value, start, pathEnd, value, queryStart, mainEnd, value, fragmentStart, value.length)?.let { return it }
    } else if (value.indexOf('-', start) >= 0) {
        value.findId("thread-", start, mainEnd)?.let { return PostLinkTarget.Thread(it) }
        value.findId("forum-", start, mainEnd)?.let { return PostLinkTarget.Forum(it) }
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
    if (!value.hasPlainUrlTail(i)) return resolveUri(value)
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
        val rawFragment = uri.rawFragment.orEmpty()
        resolveTarget(path, 0, path.length, query, 0, query.length, rawFragment, 0, rawFragment.length)?.let { return it }
    }
    return PostLinkTarget.External(url)
}

private fun resolveTarget(
    path: String, pathStart: Int, pathEnd: Int,
    query: String, queryStart: Int, queryEnd: Int,
    fragment: String, fragmentStart: Int, fragmentEnd: Int,
): PostLinkTarget? {
    var queryPid: Int? = null
    var queryTid: Int? = null
    var queryPtid: Int? = null
    var queryPage: Int? = null
    var queryFid: Int? = null
    var fieldStart = queryStart
    while (fieldStart < queryEnd) {
        val amp = query.indexOf('&', fieldStart)
        val fieldEnd = if (amp in fieldStart until queryEnd) amp else queryEnd
        when (query[fieldStart].asciiLower()) {
            'p' -> when {
                queryPid == null && fieldEnd - fieldStart > 4 && query.matchesAt(fieldStart, "pid=") ->
                    queryPid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
                queryPtid == null && fieldEnd - fieldStart > 5 && query.matchesAt(fieldStart, "ptid=") ->
                    queryPtid = query.intInRangeOrNull(fieldStart + 5, fieldEnd)
                queryPage == null && fieldEnd - fieldStart > 5 && query.matchesAt(fieldStart, "page=") ->
                    queryPage = query.intInRangeOrNull(fieldStart + 5, fieldEnd)
            }
            't' -> if (queryTid == null && fieldEnd - fieldStart > 4 && query.matchesAt(fieldStart, "tid=")) {
                queryTid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
            }
            'f' -> if (queryFid == null && fieldEnd - fieldStart > 4 && query.matchesAt(fieldStart, "fid=")) {
                queryFid = query.intInRangeOrNull(fieldStart + 4, fieldEnd)
            }
        }
        fieldStart = fieldEnd + 1
    }
    val postId = queryPid ?: fragment.fragmentPid(fragmentStart, fragmentEnd)
    val threadId = queryTid ?: (if (postId != null) queryPtid else null) ?: path.findId("thread-", pathStart, pathEnd)
    if (threadId != null) return PostLinkTarget.Thread(threadId, postId, queryPage)
    val forumId = queryFid ?: path.findId("forum-", pathStart, pathEnd) ?: return null
    return PostLinkTarget.Forum(forumId)
}

private fun String.fragmentPid(start: Int, end: Int): Int? {
    if (end - start <= 3 || !matchesAt(start, "pid")) return null
    for (i in start + 3 until end) if (!this[i].isRegexDigit()) return null
    return intInRangeOrNull(start + 3, end)
}

private fun String.findId(prefix: String, start: Int, end: Int): Int? {
    var segment = if (start < end && this[start] == '/') start + 1 else start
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
    if (end - start <= 9 && this[start] in '0'..'9') {
        var n = 0
        for (i in start until end) {
            val digit = this[i] - '0'
            if (digit !in 0..9) return substring(start, end).toIntOrNull()
            n = n * 10 + digit
        }
        return n
    }
    return substring(start, end).toIntOrNull()
}

private fun parseUriOrNull(value: String): URI? = runCatching { URI(value) }.getOrNull()
