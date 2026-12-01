package com.yamibo.pocket300.api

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
)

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
