package com.yamibo.pocket300.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONObject

internal data class PersistedReplyDraft(
    val text: String,
    val previews: Map<Int, String> = emptyMap(),
    val quotePostId: Int = 0,
    val quotePostNumber: Int = 0,
    val quoteAuthorName: String = "",
    val quoteIsOriginalPost: Boolean = false,
    val updatedAtMillis: Long = 0L,
) {
    val isEmpty: Boolean
        get() = text.isBlank() && previews.isEmpty()
}

internal data class PersistedNewThreadDraft(
    val subject: String,
    val typeId: Int? = null,
    val text: String,
    val previews: Map<Int, String> = emptyMap(),
    val updatedAtMillis: Long = 0L,
) {
    val isEmpty: Boolean
        get() = subject.isBlank() && text.isBlank() && previews.isEmpty()
}

internal class EditorDraftStore(
    context: Context,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadReplyDraft(uid: Int, threadId: Int): PersistedReplyDraft? = synchronized(storeLock) {
        if (uid <= 0 || threadId <= 0) return null
        val raw = preferences.getString(replyKey(uid, threadId), null) ?: return null
        decodeReplyDraft(raw)
    }

    fun saveReplyDraft(uid: Int, threadId: Int, draft: PersistedReplyDraft) = synchronized(storeLock) {
        if (uid <= 0 || threadId <= 0) return
        if (draft.isEmpty) {
            preferences.edit { remove(replyKey(uid, threadId)) }
            return
        }
        val stamped = draft.copy(updatedAtMillis = nowMillis())
        preferences.edit {
            putString(replyKey(uid, threadId), encodeReplyDraft(stamped))
        }
        pruneOverflowLocked()
    }

    fun clearReplyDraft(uid: Int, threadId: Int) = synchronized(storeLock) {
        if (uid <= 0 || threadId <= 0) return
        preferences.edit { remove(replyKey(uid, threadId)) }
    }

    fun loadNewThreadDraft(uid: Int, forumId: Int): PersistedNewThreadDraft? = synchronized(storeLock) {
        if (uid <= 0 || forumId <= 0) return null
        val raw = preferences.getString(newThreadKey(uid, forumId), null) ?: return null
        decodeNewThreadDraft(raw)
    }

    fun saveNewThreadDraft(uid: Int, forumId: Int, draft: PersistedNewThreadDraft) = synchronized(storeLock) {
        if (uid <= 0 || forumId <= 0) return
        if (draft.isEmpty) {
            preferences.edit { remove(newThreadKey(uid, forumId)) }
            return
        }
        val stamped = draft.copy(updatedAtMillis = nowMillis())
        preferences.edit {
            putString(newThreadKey(uid, forumId), encodeNewThreadDraft(stamped))
        }
        pruneOverflowLocked()
    }

    fun clearNewThreadDraft(uid: Int, forumId: Int) = synchronized(storeLock) {
        if (uid <= 0 || forumId <= 0) return
        preferences.edit { remove(newThreadKey(uid, forumId)) }
    }

    private fun pruneOverflowLocked() {
        val all = preferences.all
        if (all.size <= MAX_PERSISTED_DRAFTS) return
        val keysToRemove = selectKeysToEvict(
            entries = all.mapNotNull { (key, value) ->
                val raw = value as? String ?: return@mapNotNull null
                key to extractUpdatedAt(raw)
            },
            maxEntries = MAX_PERSISTED_DRAFTS,
        )
        if (keysToRemove.isNotEmpty()) {
            preferences.edit { keysToRemove.forEach(::remove) }
        }
    }

    private companion object {
        const val PREFS_NAME = "editor_drafts"
        const val MAX_PERSISTED_DRAFTS = 30
        val storeLock = Any()
        fun replyKey(uid: Int, threadId: Int): String = "u$uid:reply:$threadId"
        fun newThreadKey(uid: Int, forumId: Int): String = "u$uid:newthread:$forumId"
    }
}

internal fun encodeReplyDraft(draft: PersistedReplyDraft): String = JSONObject().apply {
    put("text", draft.text)
    put("previews", JSONObject().apply { draft.previews.forEach { (aid, url) -> put(aid.toString(), url) } })
    put("quotePostId", draft.quotePostId)
    put("quotePostNumber", draft.quotePostNumber)
    put("quoteAuthorName", draft.quoteAuthorName)
    put("quoteIsOriginalPost", draft.quoteIsOriginalPost)
    put("updatedAt", draft.updatedAtMillis)
}.toString()

internal fun decodeReplyDraft(raw: String): PersistedReplyDraft? = runCatching {
    val obj = JSONObject(raw)
    val previewsObj = obj.optJSONObject("previews")
    val previews = buildMap {
        if (previewsObj != null) {
            val keys = previewsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val aid = key.toIntOrNull() ?: continue
                val url = previewsObj.optString(key, "").takeIf(String::isNotBlank) ?: continue
                put(aid, url)
            }
        }
    }
    PersistedReplyDraft(
        text = obj.optString("text", ""),
        previews = previews,
        quotePostId = obj.optInt("quotePostId", 0),
        quotePostNumber = obj.optInt("quotePostNumber", 0),
        quoteAuthorName = obj.optString("quoteAuthorName", ""),
        quoteIsOriginalPost = obj.optBoolean("quoteIsOriginalPost", false),
        updatedAtMillis = obj.optLong("updatedAt", 0L),
    ).takeUnless { it.isEmpty }
}.getOrNull()

internal fun encodeNewThreadDraft(draft: PersistedNewThreadDraft): String = JSONObject().apply {
    put("subject", draft.subject)
    if (draft.typeId != null) put("typeId", draft.typeId)
    put("text", draft.text)
    put("previews", JSONObject().apply { draft.previews.forEach { (aid, url) -> put(aid.toString(), url) } })
    put("updatedAt", draft.updatedAtMillis)
}.toString()

internal fun decodeNewThreadDraft(raw: String): PersistedNewThreadDraft? = runCatching {
    val obj = JSONObject(raw)
    val previewsObj = obj.optJSONObject("previews")
    val previews = buildMap {
        if (previewsObj != null) {
            val keys = previewsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val aid = key.toIntOrNull() ?: continue
                val url = previewsObj.optString(key, "").takeIf(String::isNotBlank) ?: continue
                put(aid, url)
            }
        }
    }
    PersistedNewThreadDraft(
        subject = obj.optString("subject", ""),
        typeId = if (obj.has("typeId") && !obj.isNull("typeId")) obj.optInt("typeId").takeIf { it > 0 } else null,
        text = obj.optString("text", ""),
        previews = previews,
        updatedAtMillis = obj.optLong("updatedAt", 0L),
    ).takeUnless { it.isEmpty }
}.getOrNull()

internal fun selectKeysToEvict(
    entries: List<Pair<String, Long>>,
    maxEntries: Int,
): List<String> {
    if (entries.size <= maxEntries) return emptyList()
    return entries.sortedBy { it.second }
        .take(entries.size - maxEntries)
        .map { it.first }
}

private fun extractUpdatedAt(raw: String): Long =
    runCatching { JSONObject(raw).optLong("updatedAt", 0L) }.getOrDefault(0L)
