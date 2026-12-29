package com.yamibo.pocket300.data

import androidx.compose.runtime.Immutable
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.logging.AppLogger

const val DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS = 24
const val DEFAULT_CUSTOM_LIST_AUTO_DOWNLOAD_NEW_THREADS = false
const val DEFAULT_CUSTOM_LIST_AUTO_DELETE_AFTER_IMAGE_READING = false
const val DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX = 1
const val DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR = true

enum class CustomListQuickReaderMode { AUTO, TEXT, IMAGES }

enum class CustomListQuickReaderNavigation { AUTO, THREAD, FLOOR }

@Immutable
data class CustomThreadList(
    val id: Long,
    val name: String,
    val keywords: List<String>,
    val searchType: YamiboThreadSearchType,
    val createdAt: Long,
    val updatedAt: Long,
    val lastSyncedAt: Long?,
    val threadCount: Int,
    val excludedCount: Int,
    val autoRefreshIntervalHours: Int = DEFAULT_CUSTOM_LIST_AUTO_REFRESH_INTERVAL_HOURS,
    val autoDownloadNewThreads: Boolean = DEFAULT_CUSTOM_LIST_AUTO_DOWNLOAD_NEW_THREADS,
    val autoDeleteAfterImageReading: Boolean =
        DEFAULT_CUSTOM_LIST_AUTO_DELETE_AFTER_IMAGE_READING,
    val bangumi: BangumiSubjectBinding? = null,
    val searchForumId: Int? = null,
    val searchForumName: String? = null,
    val quickReaderPostIndex: Int = DEFAULT_CUSTOM_LIST_QUICK_READER_POST_INDEX,
    val quickReaderMode: CustomListQuickReaderMode = CustomListQuickReaderMode.AUTO,
    val quickReaderResumeLastFloor: Boolean = DEFAULT_CUSTOM_LIST_QUICK_READER_RESUME_LAST_FLOOR,
    val quickReaderNavigation: CustomListQuickReaderNavigation = CustomListQuickReaderNavigation.AUTO,
)

@Immutable
data class BangumiSubjectBinding(
    val subjectId: Int,
    val subjectType: Int,
    val name: String,
    val nameCn: String,
    val coverUrl: String?,
    val summary: String,
    val score: Double?,
    val rank: Int?,
    val totalEps: Int,
    val totalVolumes: Int,
    val tags: List<String>,
    val aliases: List<String>,
    val collectionType: Int? = null,
    val epStatus: Int? = null,
    val volStatus: Int? = null,
    val userRate: Int? = null,
    val metadataUpdatedAt: Long,
    val collectionSyncedAt: Long? = null,
) : java.io.Serializable

/**
 * The first sync establishes the list's baseline. Automatically downloading every historical
 * result when a list is created would be surprising, so only later additions are eligible.
 */
internal fun CustomThreadList.shouldAutoDownloadAddedThreads(addedThreadCount: Int): Boolean =
    autoDownloadNewThreads && lastSyncedAt != null && addedThreadCount > 0

@Immutable
data class CustomListThread(
    val listId: Long,
    val threadId: Int,
    val forumId: Int,
    val forumName: String,
    val subject: String,
    val authorName: String,
    val createdAtText: String,
    val excerpt: String?,
    val replyCount: Int,
    val viewCount: Int,
    val webUrl: String,
    val authorId: Int? = null,
    val authorAvatarUrl: String? = null,
) {
    @Volatile
    internal var publicationRank: ItemRank? = null

    @Volatile
    internal var publicationDay: PublicationDay? = null

    @Volatile
    internal var lastMatchingQuery: String? = null
}

internal class PublicationDay(val epochDay: Long, val relativeTo: Long = Long.MIN_VALUE)

internal fun parseCustomListSearchType(value: String): YamiboThreadSearchType =
    runCatching { YamiboThreadSearchType.valueOf(value.uppercase()) }
        .getOrElse { error ->
            AppLogger.warn("CustomListDatabase", error) {
                "Invalid saved custom list search type; using title search"
            }
            YamiboThreadSearchType.TITLE
        }

internal fun parseCustomListQuickReaderMode(value: String?): CustomListQuickReaderMode {
    if (value.isNullOrBlank()) return CustomListQuickReaderMode.AUTO
    return runCatching { CustomListQuickReaderMode.valueOf(value.uppercase()) }
        .getOrElse { error ->
            AppLogger.warn("CustomListDatabase", error) {
                "Invalid saved custom list quick reader mode; using auto mode"
            }
            CustomListQuickReaderMode.AUTO
        }
}

internal fun parseCustomListQuickReaderNavigation(value: String?): CustomListQuickReaderNavigation =
    CustomListQuickReaderNavigation.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
        ?: CustomListQuickReaderNavigation.AUTO

internal fun resolveEffectiveQuickReaderMode(list: CustomThreadList): CustomListQuickReaderMode =
    resolveEffectiveQuickReaderMode(
        mode = list.quickReaderMode,
        bangumiTags = list.bangumi?.tags,
        searchForumName = list.searchForumName,
        navigation = list.quickReaderNavigation,
    )

internal fun resolveEffectiveQuickReaderMode(
    mode: CustomListQuickReaderMode,
    bangumiTags: List<String>?,
    searchForumName: String?,
    navigation: CustomListQuickReaderNavigation = CustomListQuickReaderNavigation.AUTO,
): CustomListQuickReaderMode {
    if (mode != CustomListQuickReaderMode.AUTO) return mode
    when (bangumiTags?.let(::resolveBangumiDefaultForumTarget)) {
        BangumiDefaultForumTarget.MANGA -> return CustomListQuickReaderMode.IMAGES
        BangumiDefaultForumTarget.NOVEL -> return CustomListQuickReaderMode.TEXT
        null -> Unit
    }
    if (!searchForumName.isNullOrBlank()) {
        if (searchForumName.contains("贴图") || searchForumName.contains("貼圖")) {
            return CustomListQuickReaderMode.IMAGES
        }
        if (searchForumName.contains("文学") || searchForumName.contains("文學")) {
            return CustomListQuickReaderMode.TEXT
        }
    }
    return when (navigation) {
        CustomListQuickReaderNavigation.THREAD -> CustomListQuickReaderMode.IMAGES
        CustomListQuickReaderNavigation.FLOOR,
        CustomListQuickReaderNavigation.AUTO,
        -> CustomListQuickReaderMode.TEXT
    }
}

internal fun resolveEffectiveQuickReaderNavigation(list: CustomThreadList): CustomListQuickReaderNavigation =
    resolveEffectiveQuickReaderNavigation(
        navigation = list.quickReaderNavigation,
        bangumiTags = list.bangumi?.tags,
        searchForumName = list.searchForumName,
        mode = list.quickReaderMode,
    )

internal fun resolveEffectiveQuickReaderNavigation(
    navigation: CustomListQuickReaderNavigation,
    bangumiTags: List<String>?,
    searchForumName: String?,
    mode: CustomListQuickReaderMode,
): CustomListQuickReaderNavigation {
    if (navigation != CustomListQuickReaderNavigation.AUTO) return navigation
    when (bangumiTags?.let(::resolveBangumiDefaultForumTarget)) {
        BangumiDefaultForumTarget.MANGA -> return CustomListQuickReaderNavigation.THREAD
        BangumiDefaultForumTarget.NOVEL -> return CustomListQuickReaderNavigation.FLOOR
        null -> Unit
    }
    if (!searchForumName.isNullOrBlank()) {
        if (searchForumName.contains("贴图") || searchForumName.contains("貼圖")) {
            return CustomListQuickReaderNavigation.THREAD
        }
        if (searchForumName.contains("文学") || searchForumName.contains("文學")) {
            return CustomListQuickReaderNavigation.FLOOR
        }
    }
    return when (mode) {
        CustomListQuickReaderMode.IMAGES -> CustomListQuickReaderNavigation.THREAD
        CustomListQuickReaderMode.TEXT,
        CustomListQuickReaderMode.AUTO,
        -> CustomListQuickReaderNavigation.FLOOR
    }
}

internal fun normalizeCustomListKeywords(value: String): List<String> = value
    .lineSequence()
    .map(String::trim)
    .filter(String::isNotEmpty)
    .distinctBy(String::lowercase)
    .toList()

internal enum class BangumiDefaultForumTarget { MANGA, NOVEL }

internal fun resolveBangumiDefaultForumTarget(tags: List<String>): BangumiDefaultForumTarget? {
    val mangaIndex = tags.indexOfFirst { it.contains("漫画") || it.contains("漫畫") }
    val novelIndex = tags.indexOfFirst { it.contains("小说") || it.contains("小說") }
    return when {
        mangaIndex >= 0 && novelIndex < 0 -> BangumiDefaultForumTarget.MANGA
        novelIndex >= 0 && mangaIndex < 0 -> BangumiDefaultForumTarget.NOVEL
        mangaIndex >= 0 -> if (mangaIndex <= novelIndex) {
            BangumiDefaultForumTarget.MANGA
        } else {
            BangumiDefaultForumTarget.NOVEL
        }
        else -> null
    }
}

internal fun findDefaultForumForTarget(
    forumIndex: YamiboForumIndex,
    target: BangumiDefaultForumTarget,
): YamiboForum? {
    val keywords = when (target) {
        BangumiDefaultForumTarget.MANGA -> listOf("贴图", "貼圖")
        BangumiDefaultForumTarget.NOVEL -> listOf("文学", "文學")
    }
    return forumIndex.categories
        .asSequence()
        .flatMap { it.forums.asSequence() }
        .firstOrNull { forum -> keywords.any { keyword -> forum.name.contains(keyword) } }
}

