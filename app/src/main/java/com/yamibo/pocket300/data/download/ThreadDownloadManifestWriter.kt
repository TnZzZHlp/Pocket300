package com.yamibo.pocket300.data.download

import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.api.YamiboThreadPoll
import org.json.JSONObject

internal fun ThreadDownloadManifest.toManifestJson(): String {
    var capacity = 1024L + images.size * 256L
    for (post in snapshot.posts) {
        capacity += 320L + post.html.length + post.attachments.size * 96L + post.comments.size * 96L
    }
    return buildString(capacity.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) {
        append("{\"version\":").append(version)
        append(",\"requestedAt\":").append(requestedAt)
        append(",\"completedAt\":").append(completedAt)
        append(",\"snapshot\":{\"thread\":")
        writeThread(snapshot.thread)
        append(",\"poll\":")
        val poll = snapshot.poll
        if (poll == null) append("null") else writePoll(poll)
        append(",\"posts\":")
        writeArray(snapshot.posts) { writePost(it) }
        append(",\"capturedPageCount\":").append(snapshot.capturedPageCount)
        append(",\"sourcePageSize\":").append(snapshot.sourcePageSize)
        append(",\"sourceTotalPosts\":").append(snapshot.sourceTotalPosts)
        append("},\"images\":")
        writeArray(images) {
            append("{\"remoteUrl\":").quoted(it.remoteUrl)
            append(",\"relativePath\":").quoted(it.relativePath)
            append(",\"byteCount\":").append(it.byteCount)
            append(",\"sha256\":").quoted(it.sha256)
            append(",\"contentType\":").quoted(it.contentType)
            append('}')
        }
        append('}')
    }
}

private inline fun <T> StringBuilder.writeArray(values: List<T>, write: (T) -> Unit) {
    append('[')
    var first = true
    for (value in values) {
        if (!first) append(',')
        write(value)
        first = false
    }
    append(']')
}

internal fun StringBuilder.writeThread(thread: YamiboThreadDetails) {
    append("{\"author\":")
    writeAuthor(thread.author)
    append(",\"forumId\":").append(thread.forumId)
    append(",\"heat\":").append(thread.heat)
    append(",\"hasAttachment\":").append(thread.hasAttachment)
    append(",\"id\":").append(thread.id)
    append(",\"isClosed\":").append(thread.isClosed)
    append(",\"lastPostAtText\":").quoted(thread.lastPostAtText)
    append(",\"price\":").append(thread.price)
    append(",\"replyCount\":").append(thread.replyCount)
    append(",\"subject\":").quoted(thread.subject)
    append(",\"viewCount\":").append(thread.viewCount)
    append(",\"webUrl\":").quoted(thread.webUrl)
    append('}')
}

private fun StringBuilder.writePost(post: YamiboPost) {
    append("{\"attachments\":")
    writeArray(post.attachments) {
        append("{\"isImage\":").append(it.isImage)
        append(",\"url\":").quoted(it.url)
        append('}')
    }
    append(",\"author\":")
    writeAuthor(post.author)
    append(",\"comments\":")
    writeArray(post.comments) {
        append("{\"author\":")
        writeAuthor(it.author)
        append(",\"message\":").quoted(it.message)
        append('}')
    }
    append(",\"createdAtText\":").quoted(post.createdAtText)
    append(",\"html\":").quoted(post.html)
    append(",\"hasAttachment\":").append(post.hasAttachment)
    append(",\"id\":").append(post.id)
    append(",\"isOriginalPost\":").append(post.isOriginalPost)
    append(",\"number\":").append(post.number)
    append(",\"position\":").append(post.position)
    append(",\"ratingCount\":").append(post.ratingCount)
    append(",\"threadId\":").append(post.threadId)
    append('}')
}

private fun StringBuilder.writeAuthor(author: YamiboPostAuthor) {
    append("{\"avatarUrl\":").quoted(author.avatarUrl)
    append(",\"id\":")
    val id = author.id
    if (id == null) append("null") else append(id)
    append(",\"name\":").quoted(author.name)
    append('}')
}

private fun StringBuilder.writePoll(poll: YamiboThreadPoll) {
    append("{\"canVote\":").append(poll.canVote)
    append(",\"expiresAt\":")
    val expiresAt = poll.expiresAt
    if (expiresAt == null) append("null") else append(expiresAt)
    append(",\"maxChoices\":").append(poll.maxChoices)
    append(",\"multiple\":").append(poll.multiple)
    append(",\"options\":")
    writeArray(poll.options) {
        append("{\"color\":").quoted(it.color)
        append(",\"id\":").append(it.id)
        append(",\"percentage\":").append(JSONObject.numberToString(it.percentage))
        append(",\"text\":").quoted(it.text)
        append(",\"voteCount\":").append(it.voteCount)
        append('}')
    }
    append(",\"resultsHiddenUntilVote\":").append(poll.resultsHiddenUntilVote)
    append(",\"voterCount\":").append(poll.voterCount)
    append('}')
}

private val ESCAPES = arrayOfNulls<String>(160).apply {
    for (code in indices) {
        this[code] = when (code.toChar()) {
            '"' -> "\\\""
            '\\' -> "\\\\"
            '/' -> "\\/"
            '\b' -> "\\b"
            '\u000c' -> "\\f"
            '\n' -> "\\n"
            '\r' -> "\\r"
            '\t' -> "\\t"
            in ' '..'\u007f' -> null
            else -> "\\u" + code.toString(16).padStart(4, '0')
        }
    }
}

private fun StringBuilder.quoted(value: String?) {
    if (value == null) {
        append("null")
        return
    }
    append('"')
    var start = 0
    for (i in value.indices) {
        val c = value[i]
        if (c.code < ESCAPES.size) {
            val escape = ESCAPES[c.code] ?: continue
            if (c == '/' && (i == 0 || value[i - 1] != '<')) continue
            if (start < i) append(value, start, i)
            append(escape)
        } else {
            if (c !in '\u2000'..'\u20ff') continue
            if (start < i) append(value, start, i)
            append("\\u20")
            append("0123456789abcdef"[(c.code ushr 4) and 15])
            append("0123456789abcdef"[c.code and 15])
        }
        start = i + 1
    }
    if (start == 0) append(value) else if (start < value.length) append(value, start, value.length)
    append('"')
}
