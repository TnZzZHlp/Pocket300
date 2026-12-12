package com.yamibo.pocket300.api

import com.yamibo.pocket300.json.JsonCursor
import com.yamibo.pocket300.json.JsonFields

private val PAGE = JsonFields("total", "limit", "offset", "data")
private val SUBJECT = JsonFields(
    "id", "type", "name", "name_cn", "summary", "images", "rating", "score", "rank", "total_episodes",
    "eps", "volumes", "tags", "infobox", "date", "platform", "meta_tags",
)
private val IMAGES = JsonFields("large", "common", "medium", "grid")
private val RATING = JsonFields("score", "rank", "total")
private val TAG = JsonFields("name", "count")
private val INFO = JsonFields("key", "value")
private val ALIAS = JsonFields("v")
private const val TAG_LIMIT = 12

internal fun JsonCursor.readSearchPage(): BangumiSubjectSearchPage {
    var total = -1
    var limit = 0
    var offset = 0
    var entriesRead = 0
    val items = ArrayList<BangumiSubjectSearchItem>()
    readObject(PAGE, required = 0) {
        when (it) {
            "total" -> total = optInt(-1)
            "limit" -> limit = optInt()
            "offset" -> offset = optInt().coerceAtLeast(0)
            "data" -> entriesRead = optionalArray {
                if (peek() == '{') readSubject()?.let(items::add) else skipValue()
            }
        }
    }
    return BangumiSubjectSearchPage(
        total = if (total >= 0) total else (offset.toLong() + entriesRead).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        limit = if (limit > 0) limit else entriesRead,
        offset = offset,
        data = items,
        entriesRead = entriesRead,
    )
}

private inline fun JsonCursor.optionalArray(read: () -> Unit): Int {
    if (peek() == '[') return readArray(allowHoles = true, read = read)
    skipValue()
    return 0
}

internal fun JsonCursor.readSubject(): BangumiSubjectSearchItem? {
    var id = 0
    var type = 0
    var name = ""
    var nameCn = ""
    var summary = ""
    var date: String? = null
    var platform: String? = null
    var cover: String? = null
    var score = Double.NaN
    var rank = 0
    var hasRating = false
    var ratingScore = Double.NaN
    var ratingRank = 0
    var episodes = 0
    var eps = 0
    var volumes = 0
    var tags = emptyList<String>()
    var aliases = emptyList<String>()
    var metaTags = emptyList<String>()
    readObject(SUBJECT, required = 0) { key ->
        when (key) {
            "id" -> id = optInt()
            "type" -> type = optInt()
            "name" -> name = text().orEmpty()
            "name_cn" -> nameCn = text().orEmpty()
            "summary" -> summary = text().orEmpty()
            "date" -> date = text()
            "platform" -> platform = text()
            "images" -> cover = readCover()
            "score" -> if (hasRating) skipValue() else score = double(optional = true)
            "rank" -> rank = optInt()
            "rating" -> if (peek() == '{') {
                hasRating = true
                readObject(RATING, required = 0) {
                    when (it) {
                        "score" -> ratingScore = double(optional = true)
                        "rank" -> ratingRank = optInt()
                        else -> skipValue()
                    }
                }
            } else skipValue()
            "total_episodes" -> episodes = optInt()
            "eps" -> eps = optInt()
            "volumes" -> volumes = optInt()
            "tags" -> tags = readTags()
            "meta_tags" -> metaTags = readMetaTags()
            "infobox" -> aliases = readAliases()
        }
    }
    if (id <= 0) return null
    return BangumiSubjectSearchItem(
        id = id,
        type = type,
        name = name,
        nameCn = nameCn,
        summary = summary,
        coverUrl = cover,
        score = (if (hasRating) ratingScore else score).takeIf { it > 0.0 && it <= 10.0 },
        rank = (if (ratingRank > 0) ratingRank else rank).takeIf { it > 0 },
        totalEps = if (episodes > 0) episodes else eps.coerceAtLeast(0),
        totalVolumes = volumes.coerceAtLeast(0),
        tags = tags,
        aliases = aliases,
        date = date,
        platform = platform,
        metaTags = metaTags,
    )
}

private fun JsonCursor.readCover(): String? {
    if (peek() != '{') {
        skipValue()
        return null
    }
    var url: String? = null
    var priority = Int.MAX_VALUE
    readObject(IMAGES, required = 0) {
        val index = when (it) {
            "large" -> 0
            "common" -> 1
            "medium" -> 2
            else -> 3
        }
        if (index < priority) {
            text()?.let { value ->
                url = value
                priority = index
            }
        } else skipValue()
    }
    return url
}

private fun JsonCursor.readTags(): List<String> {
    val names = ArrayList<String>(TAG_LIMIT)
    val counts = IntArray(TAG_LIMIT)
    optionalArray {
        if (peek() != '{') {
            skipValue()
            return@optionalArray
        }
        var name: String? = null
        var count = 0
        readObject(TAG, required = 0) {
            if (it == "name") name = text() else count = optInt()
        }
        val value = name ?: return@optionalArray
        insertTag(names, counts, value, count)
    }
    return names
}

private fun insertTag(names: ArrayList<String>, counts: IntArray, value: String, count: Int) {
    var index = names.size
    if (index == TAG_LIMIT) {
        if (count <= counts[index - 1]) return
        names.removeAt(--index)
    }
    while (index > 0 && counts[index - 1] < count) {
        counts[index] = counts[index - 1]
        index--
    }
    counts[index] = count
    names.add(index, value)
}

private fun JsonCursor.readMetaTags(): List<String> {
    val tags = ArrayList<String>(4)
    optionalArray { text()?.let(tags::add) }
    return tags.uniqueValues()
}

private fun JsonCursor.readAliases(): List<String> {
    val aliases = ArrayList<String>(4)
    optionalArray {
        if (peek() != '{') {
            skipValue()
            return@optionalArray
        }
        val start = aliases.size
        var key: String? = null
        readObject(INFO, required = 0) {
            when (it) {
                "key" -> key = text()
                "value" -> when {
                    key != null && key != "中文名" && key != "别名" -> skipValue()
                    peek() == '[' -> readArray(allowHoles = true) {
                        if (peek() == '{') {
                            readObject(ALIAS, required = 0) { text()?.let(aliases::add) }
                        } else skipValue()
                    }
                    else -> text()?.let(aliases::add)
                }
            }
        }
        if (key != "中文名" && key != "别名") {
            while (aliases.size > start) aliases.removeAt(aliases.lastIndex)
        }
    }
    return aliases.uniqueValues()
}

private fun ArrayList<String>.uniqueValues(): List<String> {
    if (size > 12) return distinct()
    var index = 1
    while (index < size) {
        if (indexOf(this[index]) < index) removeAt(index) else index++
    }
    return this
}
