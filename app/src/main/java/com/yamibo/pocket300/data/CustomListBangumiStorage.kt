package com.yamibo.pocket300.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.getDoubleOrNull
import androidx.core.database.getIntOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import org.json.JSONArray

internal const val BANGUMI_TABLE = "custom_list_bangumi"

internal fun SQLiteDatabase.createBangumiTable() = execSQL(
    """
    CREATE TABLE $BANGUMI_TABLE (
        list_id INTEGER PRIMARY KEY,
        subject_id INTEGER NOT NULL,
        subject_type INTEGER NOT NULL,
        name TEXT NOT NULL,
        name_cn TEXT NOT NULL,
        cover_url TEXT,
        summary TEXT,
        score REAL,
        rank INTEGER,
        total_eps INTEGER NOT NULL DEFAULT 0,
        total_volumes INTEGER NOT NULL DEFAULT 0,
        tags_json TEXT NOT NULL DEFAULT '[]',
        aliases_json TEXT NOT NULL DEFAULT '[]',
        collection_type INTEGER,
        ep_status INTEGER,
        vol_status INTEGER,
        user_rate INTEGER,
        metadata_updated_at INTEGER NOT NULL,
        collection_synced_at INTEGER,
        FOREIGN KEY (list_id) REFERENCES custom_lists(id) ON DELETE CASCADE
    )
    """.trimIndent(),
)

internal fun BangumiSubjectBinding.toContentValues(listId: Long) = bangumiCollectionValues(
    collectionType, epStatus, volStatus, userRate, collectionSyncedAt,
).apply {
    put("list_id", listId)
    put("subject_id", subjectId)
    put("subject_type", subjectType)
    put("name", name)
    put("name_cn", nameCn)
    put("cover_url", coverUrl)
    put("summary", summary)
    put("score", score)
    put("rank", rank)
    put("total_eps", totalEps)
    put("total_volumes", totalVolumes)
    put("tags_json", JSONArray(tags).toString())
    put("aliases_json", JSONArray(aliases).toString())
    put("metadata_updated_at", metadataUpdatedAt)
}

internal fun bangumiCollectionValues(
    collectionType: Int?,
    epStatus: Int?,
    volStatus: Int?,
    userRate: Int?,
    collectionSyncedAt: Long?,
) = ContentValues().apply {
    put("collection_type", collectionType)
    put("ep_status", epStatus)
    put("vol_status", volStatus)
    put("user_rate", userRate)
    put("collection_synced_at", collectionSyncedAt)
}

internal fun Cursor.toBangumiBinding(): BangumiSubjectBinding? {
    val subjectId = getIntOrNull(getColumnIndexOrThrow("subject_id")) ?: return null
    return BangumiSubjectBinding(
        subjectId = subjectId,
        subjectType = getInt(getColumnIndexOrThrow("subject_type")),
        name = getString(getColumnIndexOrThrow("bangumi_name")),
        nameCn = getString(getColumnIndexOrThrow("name_cn")),
        coverUrl = getStringOrNull(getColumnIndexOrThrow("cover_url")),
        summary = getStringOrNull(getColumnIndexOrThrow("summary")).orEmpty(),
        score = getDoubleOrNull(getColumnIndexOrThrow("score")),
        rank = getIntOrNull(getColumnIndexOrThrow("rank")),
        totalEps = getInt(getColumnIndexOrThrow("total_eps")),
        totalVolumes = getInt(getColumnIndexOrThrow("total_volumes")),
        tags = getStringList("tags_json"),
        aliases = getStringList("aliases_json"),
        collectionType = getIntOrNull(getColumnIndexOrThrow("collection_type")),
        epStatus = getIntOrNull(getColumnIndexOrThrow("ep_status")),
        volStatus = getIntOrNull(getColumnIndexOrThrow("vol_status")),
        userRate = getIntOrNull(getColumnIndexOrThrow("user_rate")),
        metadataUpdatedAt = getLong(getColumnIndexOrThrow("metadata_updated_at")),
        collectionSyncedAt = getLongOrNull(getColumnIndexOrThrow("collection_synced_at")),
    )
}

private fun Cursor.getStringList(column: String): List<String> {
    val json = JSONArray(getString(getColumnIndexOrThrow(column)))
    return List(json.length()) { json.getString(it) }
}
