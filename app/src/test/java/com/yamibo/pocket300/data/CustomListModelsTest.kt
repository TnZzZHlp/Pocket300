package com.yamibo.pocket300.data

import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboThreadSearchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomListModelsTest {
    @Test
    fun parsesStoredSearchTypesAndFallsBackToTitle() {
        assertEquals(YamiboThreadSearchType.KEYWORD, parseCustomListSearchType("keyword"))
        assertEquals(YamiboThreadSearchType.USER_ID, parseCustomListSearchType("user_id"))
        assertEquals(YamiboThreadSearchType.TITLE, parseCustomListSearchType("unknown"))
    }

    @Test
    fun parsesStoredQuickReaderModesAndFallsBackToAuto() {
        assertEquals(CustomListQuickReaderMode.AUTO, parseCustomListQuickReaderMode("auto"))
        assertEquals(CustomListQuickReaderMode.TEXT, parseCustomListQuickReaderMode("text"))
        assertEquals(CustomListQuickReaderMode.IMAGES, parseCustomListQuickReaderMode("images"))
        assertEquals(CustomListQuickReaderMode.IMAGES, parseCustomListQuickReaderMode("IMAGES"))
        assertEquals(CustomListQuickReaderMode.AUTO, parseCustomListQuickReaderMode(null))
        assertEquals(CustomListQuickReaderMode.AUTO, parseCustomListQuickReaderMode("unknown"))
    }

    @Test
    fun resolvesQuickReaderModeInOrderOfExplicitChoiceBangumiForumAndNavigation() {
        val list = CustomThreadList(
            id = 1L,
            name = "Book",
            keywords = emptyList(),
            searchType = YamiboThreadSearchType.TITLE,
            createdAt = 0L,
            updatedAt = 0L,
            lastSyncedAt = null,
            threadCount = 0,
            excludedCount = 0,
            searchForumName = "文學區",
            quickReaderNavigation = CustomListQuickReaderNavigation.THREAD,
        )
        val manga = BangumiSubjectBinding(
            subjectId = 1,
            subjectType = 1,
            name = "Manga",
            nameCn = "",
            coverUrl = null,
            summary = "",
            score = null,
            rank = null,
            totalEps = 0,
            totalVolumes = 0,
            tags = listOf("漫畫"),
            aliases = emptyList(),
            metadataUpdatedAt = 0L,
        )
        assertEquals(
            CustomListQuickReaderMode.TEXT,
            resolveEffectiveQuickReaderMode(
                list.copy(bangumi = manga, quickReaderMode = CustomListQuickReaderMode.TEXT),
            ),
        )
        assertEquals(
            CustomListQuickReaderMode.IMAGES,
            resolveEffectiveQuickReaderMode(list.copy(bangumi = manga)),
        )
        assertEquals(
            CustomListQuickReaderMode.TEXT,
            resolveEffectiveQuickReaderMode(
                list.copy(bangumi = manga.copy(tags = listOf("小说")), searchForumName = "贴图区"),
            ),
        )
        assertEquals(CustomListQuickReaderMode.TEXT, resolveEffectiveQuickReaderMode(list))
        assertEquals(
            CustomListQuickReaderMode.IMAGES,
            resolveEffectiveQuickReaderMode(
                list.copy(searchForumName = "貼圖區", quickReaderNavigation = CustomListQuickReaderNavigation.FLOOR),
            ),
        )
        assertEquals(
            CustomListQuickReaderMode.IMAGES,
            resolveEffectiveQuickReaderMode(list.copy(searchForumName = null)),
        )
        assertEquals(
            CustomListQuickReaderMode.TEXT,
            resolveEffectiveQuickReaderMode(
                list.copy(searchForumName = "讨论区", quickReaderNavigation = CustomListQuickReaderNavigation.AUTO),
            ),
        )
    }

    @Test
    fun parsesSavedQuickReaderNavigationOrFallsBackToAuto() {
        assertEquals(CustomListQuickReaderNavigation.THREAD, parseCustomListQuickReaderNavigation("thread"))
        assertEquals(CustomListQuickReaderNavigation.FLOOR, parseCustomListQuickReaderNavigation("FLOOR"))
        listOf("auto", null, "", "  ", "unknown").forEach {
            assertEquals(CustomListQuickReaderNavigation.AUTO, parseCustomListQuickReaderNavigation(it))
        }
    }

    @Test
    fun resolvesQuickReaderNavigationInOrderOfExplicitChoiceBangumiForumAndView() {
        val list = CustomThreadList(
            id = 1L,
            name = "Book",
            keywords = emptyList(),
            searchType = YamiboThreadSearchType.TITLE,
            createdAt = 0L,
            updatedAt = 0L,
            lastSyncedAt = null,
            threadCount = 0,
            excludedCount = 0,
            searchForumName = "文學區",
            quickReaderMode = CustomListQuickReaderMode.IMAGES,
        )
        val manga = BangumiSubjectBinding(
            subjectId = 1,
            subjectType = 1,
            name = "Manga",
            nameCn = "",
            coverUrl = null,
            summary = "",
            score = null,
            rank = null,
            totalEps = 0,
            totalVolumes = 0,
            tags = listOf("漫畫"),
            aliases = emptyList(),
            metadataUpdatedAt = 0L,
        )
        assertEquals(
            CustomListQuickReaderNavigation.FLOOR,
            resolveEffectiveQuickReaderNavigation(
                list.copy(bangumi = manga, quickReaderNavigation = CustomListQuickReaderNavigation.FLOOR),
            ),
        )
        assertEquals(
            CustomListQuickReaderNavigation.THREAD,
            resolveEffectiveQuickReaderNavigation(list.copy(bangumi = manga)),
        )
        assertEquals(
            CustomListQuickReaderNavigation.FLOOR,
            resolveEffectiveQuickReaderNavigation(
                list.copy(bangumi = manga.copy(tags = listOf("小说")), searchForumName = "贴图区"),
            ),
        )
        assertEquals(CustomListQuickReaderNavigation.FLOOR, resolveEffectiveQuickReaderNavigation(list))
        assertEquals(
            CustomListQuickReaderNavigation.THREAD,
            resolveEffectiveQuickReaderNavigation(
                list.copy(searchForumName = "貼圖區", quickReaderMode = CustomListQuickReaderMode.TEXT),
            ),
        )
        assertEquals(
            CustomListQuickReaderNavigation.THREAD,
            resolveEffectiveQuickReaderNavigation(list.copy(searchForumName = null)),
        )
        assertEquals(
            CustomListQuickReaderNavigation.FLOOR,
            resolveEffectiveQuickReaderNavigation(
                list.copy(searchForumName = "讨论区", quickReaderMode = CustomListQuickReaderMode.TEXT),
            ),
        )
    }

    @Test
    fun splitsKeywordsUsingLineBreaks() {
        assertEquals(
            listOf("百合", "轻小说", "漫画", "动画"),
            normalizeCustomListKeywords(" 百合\n轻小说\r\n漫画\r动画 "),
        )
    }

    @Test
    fun removesBlankAndCaseInsensitiveDuplicateKeywords() {
        assertEquals(
            listOf("Yuri", "百合"),
            normalizeCustomListKeywords("Yuri\nyuri\n\n百合\n"),
        )
    }

    @Test
    fun keepsCommasAndSemicolonsInsideOneKeyword() {
        assertEquals(
            listOf("百合，轻小说; 漫画；动画, Yuri"),
            normalizeCustomListKeywords("百合，轻小说; 漫画；动画, Yuri"),
        )
    }

    @Test
    fun keepsSpacesInsideOneKeyword() {
        assertEquals(
            listOf("girls love", "百合 漫画"),
            normalizeCustomListKeywords("girls love\n百合 漫画"),
        )
    }

    @Test
    fun autoDownloadsOnlyNewThreadsAfterTheInitialSync() {
        val list = CustomThreadList(
            id = 1,
            name = "Test",
            keywords = listOf("keyword"),
            searchType = YamiboThreadSearchType.TITLE,
            createdAt = 0,
            updatedAt = 0,
            lastSyncedAt = null,
            threadCount = 0,
            excludedCount = 0,
            autoDownloadNewThreads = true,
        )

        assertFalse(list.shouldAutoDownloadAddedThreads(addedThreadCount = 1))
        assertFalse(list.copy(lastSyncedAt = 1).shouldAutoDownloadAddedThreads(addedThreadCount = 0))
        assertTrue(list.copy(lastSyncedAt = 1).shouldAutoDownloadAddedThreads(addedThreadCount = 1))
        assertFalse(
            list.copy(lastSyncedAt = 1, autoDownloadNewThreads = false)
                .shouldAutoDownloadAddedThreads(addedThreadCount = 1),
        )
    }

    @Test
    fun resolvesDefaultForumTargetFromBangumiTags() {
        assertEquals(
            BangumiDefaultForumTarget.MANGA,
            resolveBangumiDefaultForumTarget(listOf("百合", "漫画", "校园")),
        )
        assertEquals(
            BangumiDefaultForumTarget.NOVEL,
            resolveBangumiDefaultForumTarget(listOf("百合", "轻小说")),
        )
        assertEquals(
            BangumiDefaultForumTarget.MANGA,
            resolveBangumiDefaultForumTarget(listOf("漫畫", "輕小說")),
        )
        assertEquals(
            BangumiDefaultForumTarget.NOVEL,
            resolveBangumiDefaultForumTarget(listOf("小说", "漫画")),
        )
        assertNull(resolveBangumiDefaultForumTarget(listOf("百合", "动画")))
    }

    @Test
    fun matchesDefaultForumInForumIndexWithSimplifiedAndTraditionalNames() {
        val index = YamiboForumIndex(
            categories = listOf(
                YamiboForumCategory(
                    id = 1,
                    name = "討論區",
                    forums = listOf(
                        YamiboForum(5, "動漫區", 0, 0, 0, ""),
                        YamiboForum(30, "貼圖區", 0, 0, 0, ""),
                        YamiboForum(49, "文學區", 0, 0, 0, ""),
                    ),
                ),
            ),
        )

        assertEquals(30, findDefaultForumForTarget(index, BangumiDefaultForumTarget.MANGA)?.id)
        assertEquals(49, findDefaultForumForTarget(index, BangumiDefaultForumTarget.NOVEL)?.id)
    }
}
