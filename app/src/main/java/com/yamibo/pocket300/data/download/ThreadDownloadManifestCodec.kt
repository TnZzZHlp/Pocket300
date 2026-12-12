package com.yamibo.pocket300.data.download

import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.json.JsonCursor
import org.json.JSONObject

enum class ThreadDownloadRequestState {
    PENDING,
    FAILED,
}

data class StoredThreadDownloadRequest(
    val request: ThreadDownloadRequest,
    val state: ThreadDownloadRequestState,
    val queueOrder: Long = request.requestedAt,
)

class ThreadDownloadManifestCodec {
    fun encodeRequest(
        request: ThreadDownloadRequest,
        state: ThreadDownloadRequestState = ThreadDownloadRequestState.PENDING,
        queueOrder: Long = request.requestedAt,
    ): String = ManifestBuffer(512).apply {
        append("{\"version\":").append(CURRENT_THREAD_DOWNLOAD_MANIFEST_VERSION)
        append(",\"queueState\":\"").append(state.name).append('"')
        append(",\"queueOrder\":").append(queueOrder)
        append(",\"requestedAt\":").append(request.requestedAt)
        append(",\"thread\":")
        writeThread(request.thread)
        append('}')
    }.toString()

    fun decodeStoredRequest(json: String): StoredThreadDownloadRequest {
        val root = JSONObject(json)
        requireVersion(root)
        val state = root.optString(
            "queueState",
            ThreadDownloadRequestState.PENDING.name,
        ).let(ThreadDownloadRequestState::valueOf)
        val requestedAt = root.getLong("requestedAt")
        val queueOrder = root.optLong("queueOrder", requestedAt)
        require(queueOrder >= 0) { "Thread download queue order must not be negative" }
        return StoredThreadDownloadRequest(
            request = ThreadDownloadRequest(
                thread = decodeThread(root.getJSONObject("thread")),
                requestedAt = requestedAt,
            ),
            state = state,
            queueOrder = queueOrder,
        )
    }

    fun encodeManifest(manifest: ThreadDownloadManifest): String = manifest.toManifestJson()

    fun decodeManifest(json: String): ThreadDownloadManifest = JsonCursor(json).readManifest()

    private fun requireVersion(root: JSONObject) {
        require(root.getInt("version") == CURRENT_THREAD_DOWNLOAD_MANIFEST_VERSION) {
            "Unsupported thread download manifest version: ${root.getInt("version")}"
        }
    }
}

private fun decodeThread(value: JSONObject): YamiboThreadDetails = YamiboThreadDetails(
    author = decodeAuthor(value.getJSONObject("author")),
    forumId = value.getInt("forumId"),
    heat = value.getInt("heat"),
    hasAttachment = value.getBoolean("hasAttachment"),
    id = value.getInt("id"),
    isClosed = value.getBoolean("isClosed"),
    lastPostAtText = value.getString("lastPostAtText"),
    price = value.getInt("price"),
    replyCount = value.getInt("replyCount"),
    subject = value.getString("subject"),
    viewCount = value.getInt("viewCount"),
    webUrl = value.getString("webUrl"),
)

private fun decodeAuthor(value: JSONObject): YamiboPostAuthor = YamiboPostAuthor(
    avatarUrl = value.optionalString("avatarUrl"),
    id = value.optionalInt("id"),
    name = value.getString("name"),
)

private fun JSONObject.optionalString(key: String): String? =
    if (!has(key) || isNull(key)) null else getString(key)

private fun JSONObject.optionalInt(key: String): Int? =
    if (!has(key) || isNull(key)) null else getInt(key)
