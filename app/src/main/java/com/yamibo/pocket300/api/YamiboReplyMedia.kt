package com.yamibo.pocket300.api

import org.json.JSONObject

internal data class YamiboSmiley(val code: String, val imageUrl: String)
internal data class YamiboReplyImage(val aid: Int, val imageUrl: String)
internal data class ReplyUploadPermission(
    val uid: Int,
    val hash: String,
    /** Lowercase extension -> max size in bytes (`null` = unlimited). Empty means server didn't specify a per-extension map. */
    val allowedExtensions: Map<String, Long?> = emptyMap(),
)

internal enum class ReplyImageFailure { Permission, Response, Rejected }

internal class ReplyImageException(val failure: ReplyImageFailure, val serverCode: String? = null) : Exception()

internal fun parseSmileyGroups(variables: JSONObject?): List<List<YamiboSmiley>> {
    val groups = requireNotNull(variables?.optJSONArray("smilies")) { "Missing smiley groups" }
    return (0 until groups.length()).mapNotNull { index ->
        val group = groups.optJSONArray(index) ?: return@mapNotNull null
        (0 until group.length()).mapNotNull smiley@{ position ->
            val entry = group.optJSONObject(position) ?: return@smiley null
            val code = (entry.opt("code") as? String).orEmpty().removeSurrounding("/").replace("\\", "")
            val image = replyMediaPath(entry.opt("image") as? String) ?: return@smiley null
            if (code.isBlank()) return@smiley null
            YamiboSmiley(code, "$YAMIBO_ORIGIN/static/image/smiley/$image")
        }.takeIf(List<YamiboSmiley>::isNotEmpty)
    }
}

internal fun parseReplyUploadPermission(variables: JSONObject?): ReplyUploadPermission {
    val uid = variables?.opt("member_uid")?.toString()?.toIntOrNull()?.takeIf { it > 0 }
    val permission = variables?.optJSONObject("allowperm")
    val allowUploadValue = permission?.opt("allowupload")
    val hash = (permission?.opt("uploadhash") as? String)?.trim()?.takeIf(String::isNotEmpty)
    if (uid == null || hash == null) {
        throw ReplyImageException(ReplyImageFailure.Permission)
    }
    if (allowUploadValue == null) {
        return ReplyUploadPermission(uid, hash)
    }
    if (allowUploadValue === JSONObject.NULL) {
        throw ReplyImageException(ReplyImageFailure.Permission)
    }
    if (allowUploadValue is JSONObject) {
        val allowed = buildMap<String, Long?> {
            val keys = allowUploadValue.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val ext = rawKey.trim().lowercase()
                if (ext.isEmpty()) continue
                val limit = allowUploadValue.opt(rawKey)?.toString()?.trim()?.toLongOrNull() ?: continue
                when {
                    limit < 0L -> put(ext, null)
                    limit > 0L -> put(ext, limit)
                }
            }
        }
        if (allowed.isEmpty()) {
            throw ReplyImageException(ReplyImageFailure.Permission)
        }
        return ReplyUploadPermission(uid, hash, allowed)
    }
    val allowedText = allowUploadValue.toString().lowercase()
    if (allowedText in setOf("0", "false", "", "null")) {
        throw ReplyImageException(ReplyImageFailure.Permission)
    }
    return ReplyUploadPermission(uid, hash)
}

internal fun parseReplyImageUpload(body: String): YamiboReplyImage {
    val fields = body.trim().removePrefix("\uFEFF").split('|')
    if (fields.firstOrNull() != "DISCUZUPLOAD" || fields.getOrNull(1) != "1") {
        throw ReplyImageException(ReplyImageFailure.Response)
    }
    val code = fields.getOrNull(2)?.toIntOrNull() ?: throw ReplyImageException(ReplyImageFailure.Response)
    if (code != 0) throw ReplyImageException(ReplyImageFailure.Rejected, code.toString())
    val aid = fields.getOrNull(3)?.toIntOrNull()?.takeIf { it > 0 }
    val path = replyMediaPath(fields.getOrNull(5))
    if (aid == null || path == null) throw ReplyImageException(ReplyImageFailure.Response)
    return YamiboReplyImage(aid, "$YAMIBO_ORIGIN/data/attachment/forum/$path")
}

private val mediaPathSegment = Regex("[a-zA-Z0-9_.-]+")

private fun replyMediaPath(path: String?): String? = path?.takeIf {
    it.split('/').all { segment -> segment != "." && segment != ".." && mediaPathSegment.matches(segment) }
}
