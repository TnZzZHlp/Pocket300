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
    return ManifestBuffer(capacity.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).apply {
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
            append("{\"remoteUrl\":\"").escaped(it.remoteUrl)
            append("\",\"relativePath\":\"").escaped(it.relativePath)
            append("\",\"byteCount\":").append(it.byteCount)
            append(",\"sha256\":\"").append(it.sha256)
            append("\",\"contentType\":").nullableString(it.contentType)
            append('}')
        }
        append('}')
    }.toString()
}

private inline fun <T> ManifestBuffer.writeArray(values: List<T>, write: (T) -> Unit) {
    append('[')
    var first = true
    for (value in values) {
        if (!first) append(',')
        write(value)
        first = false
    }
    append(']')
}

internal fun ManifestBuffer.writeThread(thread: YamiboThreadDetails) {
    append("{\"author\":")
    writeAuthor(thread.author)
    append(",\"forumId\":").append(thread.forumId)
    append(",\"heat\":").append(thread.heat)
    append(",\"hasAttachment\":").append(thread.hasAttachment)
    append(",\"id\":").append(thread.id)
    append(",\"isClosed\":").append(thread.isClosed)
    append(",\"lastPostAtText\":\"").escaped(thread.lastPostAtText)
    append("\",\"price\":").append(thread.price)
    append(",\"replyCount\":").append(thread.replyCount)
    append(",\"subject\":\"").escaped(thread.subject)
    append("\",\"viewCount\":").append(thread.viewCount)
    append(",\"webUrl\":\"").escaped(thread.webUrl)
    append("\"}")
}

private fun ManifestBuffer.writePost(post: YamiboPost) {
    append("{\"attachments\":")
    writeArray(post.attachments) {
        append("{\"isImage\":").append(it.isImage)
        append(",\"url\":\"").escaped(it.url)
        append("\"}")
    }
    append(",\"author\":")
    writeAuthor(post.author)
    append(",\"comments\":")
    writeArray(post.comments) {
        append("{\"author\":")
        writeAuthor(it.author)
        append(",\"message\":\"").escaped(it.message)
        append("\"}")
    }
    append(",\"createdAtText\":\"").escaped(post.createdAtText)
    append("\",\"html\":\"").escaped(post.html)
    append("\",\"hasAttachment\":").append(post.hasAttachment)
    append(",\"id\":").append(post.id)
    append(",\"isOriginalPost\":").append(post.isOriginalPost)
    append(",\"number\":").append(post.number)
    append(",\"position\":").append(post.position)
    append(",\"ratingCount\":").append(post.ratingCount)
    append(",\"threadId\":").append(post.threadId)
    append('}')
}

private fun ManifestBuffer.writeAuthor(author: YamiboPostAuthor) {
    append("{\"avatarUrl\":").nullableString(author.avatarUrl)
    append(",\"id\":")
    val id = author.id
    if (id == null) append("null") else append(id)
    append(",\"name\":\"").escaped(author.name)
    append("\"}")
}

private fun ManifestBuffer.writePoll(poll: YamiboThreadPoll) {
    append("{\"canVote\":").append(poll.canVote)
    append(",\"expiresAt\":")
    val expiresAt = poll.expiresAt
    if (expiresAt == null) append("null") else append(expiresAt)
    append(",\"maxChoices\":").append(poll.maxChoices)
    append(",\"multiple\":").append(poll.multiple)
    append(",\"options\":")
    writeArray(poll.options) {
        append("{\"color\":").nullableString(it.color)
        append(",\"id\":").append(it.id)
        append(",\"percentage\":").append(JSONObject.numberToString(it.percentage))
        append(",\"text\":\"").escaped(it.text)
        append("\",\"voteCount\":").append(it.voteCount)
        append('}')
    }
    append(",\"resultsHiddenUntilVote\":").append(poll.resultsHiddenUntilVote)
    append(",\"voterCount\":").append(poll.voterCount)
    append('}')
}
