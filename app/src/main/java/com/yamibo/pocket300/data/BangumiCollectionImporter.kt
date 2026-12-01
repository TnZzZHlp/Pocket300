package com.yamibo.pocket300.data

import com.yamibo.pocket300.api.BangumiApi
import com.yamibo.pocket300.api.BangumiSubjectDetail
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class BangumiImportResult(
    val importedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
)

internal class BangumiCollectionImporter(
    private val session: BangumiSession,
    private val database: CustomListDatabase,
    private val api: BangumiApi = BangumiApi(),
    private val loadForumIndex: suspend () -> YamiboForumIndex? = { null },
) {
    suspend fun browseAllSubjects(
        keyword: String,
        subjectType: Int?,
        limit: Int = 24,
        offset: Int = 0,
    ): BangumiImportPage {
        val page = api.browseSubjects(keyword, listOfNotNull(subjectType), limit = limit, offset = offset)
        return BangumiImportPage(page.data.map { it.toImportCandidate() }, page.nextOffset)
    }

    suspend fun loadMyCollections(
        subjectType: Int?,
        collectionType: Int?,
        limit: Int = 30,
        offset: Int = 0,
    ): BangumiImportPage {
        val userId = session.account.value?.user?.userId ?: throw IOException("No active Bangumi account")
        val page = session.withAccount(userId) { account ->
            listUserCollections(
                username = account.user.username,
                subjectType = subjectType,
                collectionType = collectionType,
                limit = limit,
                offset = offset,
                accessToken = account.accessToken,
            )
        }
        return BangumiImportPage(page.data.map { it.toImportCandidate() }, page.nextOffset)
    }

    suspend fun loadBoundSubjectIds(): Set<Int> =
        withContext(Dispatchers.IO) { database.getBoundBangumiSubjectIds() }

    suspend fun importCandidates(
        items: List<BangumiImportCandidate>,
        includeAliases: Boolean,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): BangumiImportResult {
        var imported = 0
        var skipped = 0
        var failed = 0
        val forumIndex = try {
            loadForumIndex()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.warn("BangumiCollectionImporter", error) { "Could not load Yamibo forums for default scope" }
            null
        }
        onProgress(0, items.size)
        items.forEachIndexed { index, item ->
            try {
                if (withContext(Dispatchers.IO) { database.hasBangumiSubject(item.subjectId) }) {
                    skipped++
                } else {
                    importItem(item, includeAliases, forumIndex)
                    imported++
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: BangumiSubjectAlreadyBoundException) {
                skipped++
            } catch (error: Exception) {
                AppLogger.warn("BangumiCollectionImporter", error) { "Could not import subject ${item.subjectId}" }
                failed++
            }
            onProgress(index + 1, items.size)
        }
        return BangumiImportResult(imported, skipped, failed)
    }

    private suspend fun importItem(
        item: BangumiImportCandidate,
        includeAliases: Boolean,
        forumIndex: YamiboForumIndex?,
    ) {
        val detail = try {
            api.getSubjectDetail(item.subjectId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.warn("BangumiCollectionImporter", error) { "Could not load detail for subject ${item.subjectId}" }
            null
        }
        val now = System.currentTimeMillis()
        val binding = item.toImportedBinding(detail, now)
        val name = binding.nameCn.ifBlank { binding.name }
        require(name.isNotBlank()) { "Missing Bangumi subject name" }
        val keywords = buildImportedKeywords(binding.nameCn, binding.name, binding.aliases, includeAliases)
        val defaultForum = forumIndex?.let { index ->
            resolveBangumiDefaultForumTarget(binding.tags)?.let { target ->
                findDefaultForumForTarget(index, target)
            }
        }
        withContext(Dispatchers.IO) {
            database.saveList(
                listId = null,
                name = name,
                keywords = keywords,
                searchType = YamiboThreadSearchType.TITLE,
                autoRefreshIntervalHours = DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
                autoDownloadNewThreads = DEFAULT_CUSTOM_LIST_AUTO_DOWNLOAD_NEW_THREADS,
                autoDeleteAfterImageReading = DEFAULT_CUSTOM_LIST_AUTO_DELETE_AFTER_IMAGE_READING,
                bangumi = binding,
                searchForumId = defaultForum?.id,
                searchForumName = defaultForum?.name,
                now = now,
                requireUnboundBangumiSubject = true,
            )
        }
    }
}

private fun BangumiImportCandidate.toImportedBinding(
    detail: BangumiSubjectDetail?,
    now: Long,
) = BangumiSubjectBinding(
    subjectId = subjectId,
    subjectType = detail?.type?.takeIf { it > 0 } ?: subjectType,
    name = detail?.name?.takeIf(String::isNotBlank) ?: name,
    nameCn = detail?.nameCn?.takeIf(String::isNotBlank) ?: nameCn,
    coverUrl = detail?.coverUrl ?: coverUrl,
    summary = detail?.summary?.takeIf(String::isNotBlank) ?: summary,
    score = detail?.score ?: score,
    rank = detail?.rank ?: rank,
    totalEps = detail?.totalEps?.takeIf { it > 0 } ?: totalEps,
    totalVolumes = detail?.totalVolumes?.takeIf { it > 0 } ?: totalVolumes,
    tags = detail?.tags?.takeIf { it.isNotEmpty() } ?: tags,
    aliases = detail?.aliases?.takeIf { it.isNotEmpty() } ?: aliases,
    collectionType = collectionType,
    epStatus = epStatus,
    volStatus = volStatus,
    userRate = userRate,
    metadataUpdatedAt = now,
    collectionSyncedAt = now.takeIf {
        collectionType != null || epStatus != null || volStatus != null || userRate != null
    },
)

internal fun buildImportedKeywords(
    nameCn: String,
    name: String,
    aliases: List<String>,
    includeAliases: Boolean,
): List<String> {
    val primaryName = nameCn.ifBlank { name }
    val keywords = if (includeAliases) listOf(primaryName, name) + aliases else listOf(primaryName)
    return normalizeCustomListKeywords(keywords.joinToString("\n"))
}
