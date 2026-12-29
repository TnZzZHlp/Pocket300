package com.yamibo.pocket300.api

import androidx.compose.runtime.Immutable

@Immutable
data class BangumiSubjectSearchPage(
    val total: Int,
    val limit: Int,
    val offset: Int,
    val data: List<BangumiSubjectSearchItem>,
    private val entriesRead: Int = data.size,
) {
    val nextOffset: Int?
        get() = (offset.toLong() + entriesRead)
            .takeIf { entriesRead > 0 && it < total }
            ?.toInt()
}

@Immutable
data class BangumiSubjectSearchItem(
    val id: Int,
    val type: Int,
    val name: String,
    val nameCn: String,
    val summary: String,
    val coverUrl: String?,
    val score: Double?,
    val rank: Int?,
    val totalEps: Int,
    val totalVolumes: Int,
    val tags: List<String>,
    val aliases: List<String>,
    val date: String?,
    val platform: String? = null,
    val metaTags: List<String> = emptyList(),
) {
    @Volatile
    private var tagPreview: TagPreview? = null

    internal fun prioritizedTags(limit: Int): List<String> {
        require(limit >= 0) { "Requested element count $limit is less than zero." }
        if (limit == 0) return emptyList()
        tagPreview?.let { if (it.limit == limit) return it.tags }
        val result = buildList(minOf(limit, 12)) {
            fun addTag(raw: String) {
                val tag = raw.trim()
                if (tag.isNotEmpty() && !contains(tag)) add(tag)
            }
            platform?.let(::addTag)
            for (tag in metaTags) {
                if (size == limit) break
                addTag(tag)
            }
            for (tag in tags) {
                if (size == limit) break
                addTag(tag)
            }
        }
        tagPreview = TagPreview(limit, result)
        return result
    }

    private class TagPreview(val limit: Int, val tags: List<String>)
}

@Immutable
data class BangumiSubjectDetail(
    val id: Int,
    val type: Int,
    val name: String,
    val nameCn: String,
    val summary: String,
    val coverUrl: String?,
    val score: Double?,
    val rank: Int?,
    val totalEps: Int,
    val totalVolumes: Int,
    val tags: List<String>,
    val aliases: List<String>,
)
