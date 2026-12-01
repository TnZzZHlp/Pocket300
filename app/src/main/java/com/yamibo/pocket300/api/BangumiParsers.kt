package com.yamibo.pocket300.api

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal fun parseBangumiSubjectSearch(json: String): List<BangumiSubjectSearchItem> =
    parseBangumiSubjectSearchPage(json).data

internal fun parseBangumiSubjectSearchPage(json: String): BangumiSubjectSearchPage {
    val body = JSONObject(json)
    val entries = body.optJSONArray("data")
    val entriesRead = entries?.length() ?: 0
    val offset = body.nonNegativeInt("offset") ?: 0
    val data = entries.objects().mapNotNull { subject ->
        val id = subject.positiveInt("id") ?: return@mapNotNull null
        BangumiSubjectSearchItem(
            id = id,
            type = subject.optInt("type"),
            name = subject.text("name").orEmpty(),
            nameCn = subject.text("name_cn").orEmpty(),
            summary = subject.text("summary").orEmpty(),
            coverUrl = subject.coverUrl(),
            score = subject.score(),
            rank = subject.rank(),
            totalEps = subject.totalEps(),
            totalVolumes = subject.totalVolumes(),
            tags = subject.tags(),
            aliases = subject.aliases(),
            date = subject.text("date"),
            platform = subject.text("platform"),
            metaTags = subject.metaTags(),
        )
    }.toList()
    val endOffset = (offset.toLong() + entriesRead).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return BangumiSubjectSearchPage(
        total = body.nonNegativeInt("total") ?: endOffset,
        limit = body.positiveInt("limit") ?: entriesRead,
        offset = offset,
        data = data,
        entriesRead = entriesRead,
    )
}

internal fun parseBangumiSubjectDetail(json: String): BangumiSubjectDetail {
    val subject = JSONObject(json)
    return BangumiSubjectDetail(
        id = subject.positiveInt("id") ?: throw JSONException("Missing or invalid Bangumi subject ID"),
        type = subject.optInt("type"),
        name = subject.text("name").orEmpty(),
        nameCn = subject.text("name_cn").orEmpty(),
        summary = subject.text("summary").orEmpty(),
        coverUrl = subject.coverUrl(),
        score = subject.score(),
        rank = subject.rank(),
        totalEps = subject.totalEps(),
        totalVolumes = subject.totalVolumes(),
        tags = subject.tags(),
        aliases = subject.aliases(),
    )
}

internal fun JSONObject.totalEps(): Int = positiveInt("total_episodes") ?: positiveInt("eps") ?: 0

internal fun JSONObject.totalVolumes(): Int = positiveInt("volumes") ?: 0

private fun JSONObject.tags(): List<String> = optJSONArray("tags").objects()
    .mapNotNull { tag -> tag.text("name")?.let { it to tag.optInt("count") } }
    .sortedByDescending { it.second }
    .map { it.first }
    .take(12)
    .toList()

private fun JSONObject.metaTags(): List<String> {
    val array = optJSONArray("meta_tags") ?: return emptyList()
    return (0 until array.length())
        .mapNotNull { index -> (array.opt(index) as? String)?.trim()?.takeIf(String::isNotEmpty) }
        .distinct()
}

private fun JSONObject.aliases(): List<String> = optJSONArray("infobox").objects()
    .filter { entry ->
        val key = entry.text("key")
        key == "中文名" || key == "别名"
    }
    .flatMap {
        when (val value = it.opt("value")) {
            is String -> sequenceOf(value.trim()).filter(String::isNotEmpty)
            is JSONArray -> value.objects().mapNotNull { entry -> entry.text("v") }
            else -> emptySequence()
        }
    }
    .distinct()
    .toList()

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
