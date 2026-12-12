package com.yamibo.pocket300.api

import com.yamibo.pocket300.json.JsonCursor
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal fun parseBangumiSubjectSearch(json: String): List<BangumiSubjectSearchItem> =
    parseBangumiSubjectSearchPage(json).data

internal fun parseBangumiSubjectSearchPage(json: String): BangumiSubjectSearchPage =
    JsonCursor(json).readSearchPage()

internal fun parseBangumiSubjectDetail(json: String): BangumiSubjectDetail {
    val subject = JsonCursor(json).readSubject() ?: throw JSONException("Missing or invalid Bangumi subject ID")
    return BangumiSubjectDetail(
        id = subject.id,
        type = subject.type,
        name = subject.name,
        nameCn = subject.nameCn,
        summary = subject.summary,
        coverUrl = subject.coverUrl,
        score = subject.score,
        rank = subject.rank,
        totalEps = subject.totalEps,
        totalVolumes = subject.totalVolumes,
        tags = subject.tags,
        aliases = subject.aliases,
    )
}

internal fun JSONObject.totalEps(): Int = positiveInt("total_episodes") ?: positiveInt("eps") ?: 0

internal fun JSONObject.totalVolumes(): Int = positiveInt("volumes") ?: 0

internal fun JSONArray?.objects(): Sequence<JSONObject> =
    if (this == null) emptySequence() else (0 until length()).asSequence().mapNotNull(::optJSONObject)

internal fun JSONObject.text(key: String): String? =
    (opt(key) as? String)?.trim()?.takeIf(String::isNotEmpty)

internal fun JSONObject.nonNegativeInt(key: String): Int? = optInt(key, -1).takeIf { it >= 0 }

internal fun JSONObject.positiveInt(key: String): Int? = optInt(key).takeIf { it > 0 }

internal fun JSONObject.coverUrl(): String? = optJSONObject("images")?.let { images ->
    listOf("large", "common", "medium", "grid").firstNotNullOfOrNull { images.text(it) }
}

internal fun JSONObject.score(): Double? =
    (optJSONObject("rating")?.optDouble("score") ?: optDouble("score"))
        .takeIf { it.isFinite() && it > 0.0 && it <= 10.0 }

internal fun JSONObject.rank(): Int? =
    optJSONObject("rating")?.positiveInt("rank") ?: positiveInt("rank")
