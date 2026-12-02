package com.yamibo.pocket300.ui

import com.yamibo.pocket300.api.YAMIBO_ORIGIN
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

private val PID_FRAGMENT_PATTERN = Regex("^pid(\\d+)$", RegexOption.IGNORE_CASE)
private val THREAD_PATH_PATTERN = Regex("(?:^|/)thread-(\\d+)(?:-|\\.|/|$)", RegexOption.IGNORE_CASE)
private val FORUM_PATH_PATTERN = Regex("(?:^|/)forum-(\\d+)(?:-|\\.|/|$)", RegexOption.IGNORE_CASE)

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
        if (query.isNotEmpty()) {
            var fieldStart = 0
            val len = query.length
            while (fieldStart <= len) {
                var fieldEnd = query.indexOf('&', fieldStart)
                if (fieldEnd < 0) fieldEnd = len
                val eq = query.indexOf('=', fieldStart)
                if (eq in fieldStart until fieldEnd) {
                    val keyLen = eq - fieldStart
                    val valueStart = eq + 1
                    when (keyLen) {
                        3 -> when {
                            queryPid == null && query.regionMatches(fieldStart, "pid", 0, 3, ignoreCase = true) ->
                                queryPid = query.substring(valueStart, fieldEnd).toIntOrNull()
                            queryTid == null && query.regionMatches(fieldStart, "tid", 0, 3, ignoreCase = true) ->
                                queryTid = query.substring(valueStart, fieldEnd).toIntOrNull()
                            queryFid == null && query.regionMatches(fieldStart, "fid", 0, 3, ignoreCase = true) ->
                                queryFid = query.substring(valueStart, fieldEnd).toIntOrNull()
                        }
                        4 -> when {
                            queryPtid == null && query.regionMatches(fieldStart, "ptid", 0, 4, ignoreCase = true) ->
                                queryPtid = query.substring(valueStart, fieldEnd).toIntOrNull()
                            queryPage == null && query.regionMatches(fieldStart, "page", 0, 4, ignoreCase = true) ->
                                queryPage = query.substring(valueStart, fieldEnd).toIntOrNull()
                        }
                    }
                }
                fieldStart = fieldEnd + 1
            }
        }
        val postId = queryPid
            ?: uri.rawFragment?.let { frag ->
                PID_FRAGMENT_PATTERN.matchEntire(frag)?.groupValues?.get(1)?.toIntOrNull()
            }
        val threadId = queryTid
            // Discuz permanent links to a floor use ptid instead of tid.
            ?: queryPtid.takeIf { postId != null }
            ?: uri.path?.let { path ->
                THREAD_PATH_PATTERN.find(path)?.groupValues?.get(1)?.toIntOrNull()
            }
        if (threadId != null) {
            return PostLinkTarget.Thread(
                id = threadId,
                postId = postId,
                page = queryPage,
            )
        }

        val forumId = queryFid
            ?: uri.path?.let { path ->
                FORUM_PATH_PATTERN.find(path)?.groupValues?.get(1)?.toIntOrNull()
            }
        if (forumId != null) return PostLinkTarget.Forum(forumId)
    }
    return PostLinkTarget.External(url)
}

private fun parseUriOrNull(value: String): URI? = runCatching { URI(value) }.getOrNull()
