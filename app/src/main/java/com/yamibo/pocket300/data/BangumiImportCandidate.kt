package com.yamibo.pocket300.data

import androidx.compose.runtime.Immutable
import com.yamibo.pocket300.api.BangumiCollectionItem
import com.yamibo.pocket300.api.BangumiSubjectSearchItem

@Immutable
internal data class BangumiImportPage(
    val data: List<BangumiImportCandidate>,
    val nextOffset: Int?,
)

@Immutable
internal data class BangumiImportCandidate(
    val subjectId: Int,
    val subjectType: Int,
    val name: String,
    val nameCn: String,
    val summary: String,
    val coverUrl: String?,
    val score: Double?,
    val rank: Int?,
    val totalEps: Int,
    val totalVolumes: Int,
    val date: String?,
    val collectionType: Int? = null,
    val epStatus: Int? = null,
    val volStatus: Int? = null,
    val userRate: Int? = null,
    val tags: List<String> = emptyList(),
    val aliases: List<String> = emptyList(),
)

internal fun BangumiSubjectSearchItem.toImportCandidate() = BangumiImportCandidate(
    subjectId = id,
    subjectType = type,
    name = name,
    nameCn = nameCn,
    summary = summary,
    coverUrl = coverUrl,
    score = score,
    rank = rank,
    totalEps = totalEps,
    totalVolumes = totalVolumes,
    date = date,
    tags = tags,
    aliases = aliases,
)

internal fun BangumiCollectionItem.toImportCandidate() = BangumiImportCandidate(
    subjectId = subjectId,
    subjectType = subject.type,
    name = subject.name,
    nameCn = subject.nameCn,
    summary = subject.shortSummary,
    coverUrl = subject.coverUrl,
    score = subject.score,
    rank = subject.rank,
    totalEps = subject.totalEps,
    totalVolumes = subject.totalVolumes,
    date = subject.date,
    collectionType = collectionType,
    epStatus = epStatus,
    volStatus = volStatus,
    userRate = rate,
)
