package com.yamibo.pocket300.data

import com.yamibo.pocket300.api.BangumiApi
import com.yamibo.pocket300.api.BangumiCollectionItem
import com.yamibo.pocket300.api.BangumiCollectionPage
import com.yamibo.pocket300.api.BangumiSubjectDetail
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
) {
    suspend fun loadCollections(
        subjectType: Int?,
        collectionType: Int?,
        limit: Int = 30,
        offset: Int = 0,
    ): BangumiCollectionPage {
        val userId = session.account.value?.user?.userId ?: throw IOException("No active Bangumi account")
        return session.withAccount(userId) { account ->
            listUserCollections(
                username = account.user.username,
                subjectType = subjectType,
                collectionType = collectionType,
                limit = limit,
                offset = offset,
                accessToken = account.accessToken,
            )
        }
    }

    suspend fun loadBoundSubjectIds(): Set<Int> =
        withContext(Dispatchers.IO) { database.getBoundBangumiSubjectIds() }

    suspend fun importSelected(
        items: List<BangumiCollectionItem>,
        includeAliases: Boolean,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): BangumiImportResult {
        var imported = 0
        var skipped = 0
        var failed = 0
        onProgress(0, items.size)
        items.forEachIndexed { index, item ->
            try {
                if (withContext(Dispatchers.IO) { database.hasBangumiSubject(item.subjectId) }) {
                    skipped++
                } else {
                    importItem(item, includeAliases)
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

    private suspend fun importItem(item: BangumiCollectionItem, includeAliases: Boolean) {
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
                now = now,
                requireUnboundBangumiSubject = true,
            )
        }
    }
}

private fun BangumiCollectionItem.toImportedBinding(
    detail: BangumiSubjectDetail?,
    now: Long,
) = BangumiSubjectBinding(
    subjectId = subjectId,
    subjectType = detail?.type?.takeIf { it > 0 } ?: subject.type,
    name = detail?.name?.takeIf(String::isNotBlank) ?: subject.name,
    nameCn = detail?.nameCn?.takeIf(String::isNotBlank) ?: subject.nameCn,
    coverUrl = detail?.coverUrl ?: subject.coverUrl,
    summary = detail?.summary?.takeIf(String::isNotBlank) ?: subject.shortSummary,
    score = detail?.score ?: subject.score,
    rank = detail?.rank ?: subject.rank,
    totalEps = detail?.totalEps?.takeIf { it > 0 } ?: subject.totalEps,
    totalVolumes = detail?.totalVolumes?.takeIf { it > 0 } ?: subject.totalVolumes,
    tags = detail?.tags.orEmpty(),
    aliases = detail?.aliases.orEmpty(),
    collectionType = collectionType,
    epStatus = epStatus,
    volStatus = volStatus,
    userRate = rate,
    metadataUpdatedAt = now,
    collectionSyncedAt = now,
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
