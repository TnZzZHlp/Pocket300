package com.yamibo.pocket300.data.download

import com.yamibo.pocket300.api.YamiboPollOption
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAttachment
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboPostComment
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.api.YamiboThreadPoll
import com.yamibo.pocket300.json.JsonCursor
import com.yamibo.pocket300.json.JsonFields

private val MANIFEST = JsonFields("version", "requestedAt", "completedAt", "snapshot", "images")
private val SNAPSHOT = JsonFields(
    "thread", "poll", "posts", "capturedPageCount", "sourcePageSize", "sourceTotalPosts",
    optional = setOf("poll"),
)
private val THREAD = JsonFields(
    "author", "forumId", "heat", "hasAttachment", "id", "isClosed", "lastPostAtText", "price",
    "replyCount", "subject", "viewCount", "webUrl",
)
private val POST = JsonFields(
    "attachments", "author", "comments", "createdAtText", "html", "hasAttachment", "id",
    "isOriginalPost", "number", "position", "ratingCount", "threadId",
)
private val AUTHOR = JsonFields("avatarUrl", "id", "name", optional = setOf("avatarUrl", "id"))
private val ATTACHMENT = JsonFields("isImage", "url")
private val COMMENT = JsonFields("author", "message")
private val POLL = JsonFields(
    "canVote", "expiresAt", "maxChoices", "multiple", "options", "resultsHiddenUntilVote", "voterCount",
    optional = setOf("expiresAt"),
)
private val OPTION = JsonFields("color", "id", "percentage", "text", "voteCount", optional = setOf("color"))
private val IMAGE = JsonFields(
    "remoteUrl", "relativePath", "byteCount", "sha256", "contentType",
    optional = setOf("contentType"),
)

internal fun JsonCursor.readManifest(): ThreadDownloadManifest {
    lateinit var snapshot: ThreadDownloadSnapshot
    lateinit var images: List<ThreadDownloadImage>
    var requestedAt = 0L
    var completedAt = 0L
    readObject(MANIFEST) {
        when (it) {
            "version" -> {
                val version = int()
                require(version == CURRENT_THREAD_DOWNLOAD_MANIFEST_VERSION) {
                    "Unsupported thread download manifest version: $version"
                }
            }
            "requestedAt" -> requestedAt = long()
            "completedAt" -> completedAt = long()
            "snapshot" -> snapshot = snapshot()
            "images" -> images = items { image() }
        }
    }
    return ThreadDownloadManifest(snapshot, images, requestedAt, completedAt)
}

private inline fun <T : Any> JsonCursor.items(capacity: Int = 10, read: () -> T): List<T> {
    var first: T? = null
    var result: ArrayList<T>? = null
    readArray {
        val item = read()
        val initial = first
        if (initial == null) {
            first = item
        } else {
            val list = result ?: ArrayList<T>(maxOf(2, capacity)).also {
                it.add(initial)
                result = it
            }
            list.add(item)
        }
    }
    return result ?: first?.let { listOf(it) } ?: emptyList()
}

private fun JsonCursor.snapshot(): ThreadDownloadSnapshot {
    lateinit var thread: YamiboThreadDetails
    var poll: YamiboThreadPoll? = null
    lateinit var posts: List<YamiboPost>
    var pages = 0
    var pageSize = 0
    var total = 0
    readObject(SNAPSHOT) {
        when (it) {
            "thread" -> thread = thread()
            "poll" -> if (!readNull()) poll = poll()
            "posts" -> posts = items { post() }
            "capturedPageCount" -> pages = int()
            "sourcePageSize" -> pageSize = int()
            "sourceTotalPosts" -> total = int()
        }
    }
    return ThreadDownloadSnapshot(thread, poll, posts, pages, pageSize, total)
}

private fun JsonCursor.thread(): YamiboThreadDetails {
    lateinit var author: YamiboPostAuthor
    var forumId = 0
    var heat = 0
    var hasAttachment = false
    var id = 0
    var closed = false
    lateinit var lastPost: String
    var price = 0
    var replies = 0
    lateinit var subject: String
    var views = 0
    lateinit var webUrl: String
    readObject(THREAD) {
        when (it) {
            "author" -> author = author()
            "forumId" -> forumId = int()
            "heat" -> heat = int()
            "hasAttachment" -> hasAttachment = boolean()
            "id" -> id = int()
            "isClosed" -> closed = boolean()
            "lastPostAtText" -> lastPost = string()
            "price" -> price = int()
            "replyCount" -> replies = int()
            "subject" -> subject = string()
            "viewCount" -> views = int()
            "webUrl" -> webUrl = string()
        }
    }
    return YamiboThreadDetails(
        author, forumId, heat, hasAttachment, id, closed, lastPost, price, replies, subject, views, webUrl,
    )
}

private fun JsonCursor.post(): YamiboPost {
    lateinit var attachments: List<YamiboPostAttachment>
    lateinit var author: YamiboPostAuthor
    lateinit var comments: List<YamiboPostComment>
    lateinit var createdAt: String
    lateinit var html: String
    var hasAttachment = false
    var id = 0
    var original = false
    var number = 0
    var position = 0
    var ratings = 0
    var threadId = 0
    readObject(POST) {
        when (it) {
            "attachments" -> attachments = items(1) { attachment() }
            "author" -> author = author()
            "comments" -> comments = items(1) { comment() }
            "createdAtText" -> createdAt = string()
            "html" -> html = string()
            "hasAttachment" -> hasAttachment = boolean()
            "id" -> id = int()
            "isOriginalPost" -> original = boolean()
            "number" -> number = int()
            "position" -> position = int()
            "ratingCount" -> ratings = int()
            "threadId" -> threadId = int()
        }
    }
    return YamiboPost(
        attachments, author, comments, createdAt, html, hasAttachment, id, original, number, position, ratings, threadId,
    )
}

private fun JsonCursor.attachment(): YamiboPostAttachment {
    var isImage = false
    lateinit var url: String
    readObject(ATTACHMENT) {
        when (it) {
            "isImage" -> isImage = boolean()
            "url" -> url = string()
        }
    }
    return YamiboPostAttachment(isImage, url)
}

private fun JsonCursor.comment(): YamiboPostComment {
    lateinit var author: YamiboPostAuthor
    lateinit var message: String
    readObject(COMMENT) {
        when (it) {
            "author" -> author = author()
            "message" -> message = string()
        }
    }
    return YamiboPostComment(author, message)
}

private fun JsonCursor.author(): YamiboPostAuthor {
    var avatar: String? = null
    var id: Int? = null
    lateinit var name: String
    readObject(AUTHOR) {
        when (it) {
            "avatarUrl" -> if (!readNull()) avatar = string()
            "id" -> if (!readNull()) id = int()
            "name" -> name = string()
        }
    }
    return YamiboPostAuthor(avatar, id, name)
}

private fun JsonCursor.poll(): YamiboThreadPoll {
    var canVote = false
    var expiresAt: Long? = null
    var maxChoices = 0
    var multiple = false
    lateinit var options: List<YamiboPollOption>
    var hidden = false
    var voters = 0
    readObject(POLL) {
        when (it) {
            "canVote" -> canVote = boolean()
            "expiresAt" -> if (!readNull()) expiresAt = long()
            "maxChoices" -> maxChoices = int()
            "multiple" -> multiple = boolean()
            "options" -> options = items { option() }
            "resultsHiddenUntilVote" -> hidden = boolean()
            "voterCount" -> voters = int()
        }
    }
    return YamiboThreadPoll(canVote, expiresAt, maxChoices, multiple, options, hidden, voters)
}

private fun JsonCursor.option(): YamiboPollOption {
    var color: String? = null
    var id = 0
    var percentage = 0.0
    lateinit var text: String
    var votes = 0
    readObject(OPTION) {
        when (it) {
            "color" -> if (!readNull()) color = string()
            "id" -> id = int()
            "percentage" -> percentage = double()
            "text" -> text = string()
            "voteCount" -> votes = int()
        }
    }
    return YamiboPollOption(color, id, percentage, text, votes)
}

private fun JsonCursor.image(): ThreadDownloadImage {
    lateinit var url: String
    lateinit var path: String
    var bytes = 0L
    lateinit var sha256: String
    var contentType: String? = null
    readObject(IMAGE) {
        when (it) {
            "remoteUrl" -> url = string()
            "relativePath" -> path = string()
            "byteCount" -> bytes = long()
            "sha256" -> sha256 = string()
            "contentType" -> if (!readNull()) contentType = string()
        }
    }
    return ThreadDownloadImage(url, path, bytes, sha256, contentType)
}
