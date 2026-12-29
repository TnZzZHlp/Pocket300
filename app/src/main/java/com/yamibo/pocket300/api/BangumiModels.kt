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
)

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
