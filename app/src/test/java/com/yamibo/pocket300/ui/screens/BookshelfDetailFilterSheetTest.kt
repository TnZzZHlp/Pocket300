package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.CustomListQuickReaderMode
import com.yamibo.pocket300.data.CustomListQuickReaderNavigation
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.ReaderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfDetailFilterSheetTest {
    @Test
    fun detectsNonDefaultFilterAndSortState() {
        assertFalse(
            hasNonDefaultBookshelfDetailFilterOrSort(
                readFilter = ThreadReadFilter.UNREAD,
                publicationOrder = ThreadPublicationOrder.NEWEST_FIRST,
            ),
        )
        assertTrue(
            hasNonDefaultBookshelfDetailFilterOrSort(
                readFilter = ThreadReadFilter.ALL,
                publicationOrder = ThreadPublicationOrder.NEWEST_FIRST,
            ),
        )
        assertTrue(
            hasNonDefaultBookshelfDetailFilterOrSort(
                readFilter = ThreadReadFilter.UNREAD,
                publicationOrder = ThreadPublicationOrder.OLDEST_FIRST,
            ),
        )
    }

    @Test
    fun resumesLastReadFloorWhenEnabledAndHistoryExists() {
        val list = sampleList(
            quickReaderPostIndex = 2,
            quickReaderMode = CustomListQuickReaderMode.TEXT,
            quickReaderResumeLastFloor = true,
        )

        val target = resolveQuickReaderTarget(list = list, lastReadFloor = 15)

        assertEquals(QuickReaderTarget(targetFloor = 15, targetPostIndex = 0, mode = ReaderMode.TEXT), target)
    }

    @Test
    fun fallsBackToConfiguredPostIndexWhenNoHistoryOrResumeDisabled() {
        val resumeEnabledList = sampleList(
            quickReaderPostIndex = 2,
            quickReaderMode = CustomListQuickReaderMode.IMAGES,
            quickReaderResumeLastFloor = true,
        )
        assertEquals(
            QuickReaderTarget(targetFloor = 0, targetPostIndex = 2, mode = ReaderMode.IMAGES),
            resolveQuickReaderTarget(list = resumeEnabledList, lastReadFloor = null),
        )

        val resumeDisabledList = resumeEnabledList.copy(quickReaderResumeLastFloor = false)
        assertEquals(
            QuickReaderTarget(targetFloor = 0, targetPostIndex = 2, mode = ReaderMode.IMAGES),
            resolveQuickReaderTarget(list = resumeDisabledList, lastReadFloor = 15),
        )
    }

    @Test
    fun selectingThreadNavigationDoesNotOverrideTheConfiguredStartingPostOrView() {
        val list = sampleList(
            quickReaderPostIndex = 3,
            quickReaderMode = CustomListQuickReaderMode.TEXT,
            quickReaderResumeLastFloor = true,
        ).copy(quickReaderNavigation = CustomListQuickReaderNavigation.THREAD)

        assertEquals(
            QuickReaderTarget(targetFloor = 0, targetPostIndex = 3, mode = ReaderMode.TEXT),
            resolveQuickReaderTarget(list = list, lastReadFloor = 0),
        )
    }

    @Test
    fun autoQuickReaderModeFollowsBookshelfMetadata() {
        val mangaList = sampleList(
            quickReaderPostIndex = 1,
            quickReaderMode = CustomListQuickReaderMode.AUTO,
            quickReaderResumeLastFloor = false,
        ).copy(searchForumName = "贴图区")
        assertEquals(
            QuickReaderTarget(targetFloor = 0, targetPostIndex = 1, mode = ReaderMode.IMAGES),
            resolveQuickReaderTarget(list = mangaList, lastReadFloor = null),
        )

        val novelList = mangaList.copy(searchForumName = "文学区")
        assertEquals(
            QuickReaderTarget(targetFloor = 0, targetPostIndex = 1, mode = ReaderMode.TEXT),
            resolveQuickReaderTarget(list = novelList, lastReadFloor = null),
        )
    }

    private fun sampleList(
        quickReaderPostIndex: Int,
        quickReaderMode: CustomListQuickReaderMode,
        quickReaderResumeLastFloor: Boolean,
    ) = CustomThreadList(
        id = 1L,
        name = "Test Book",
        keywords = listOf("keyword"),
        searchType = YamiboThreadSearchType.TITLE,
        createdAt = 0L,
        updatedAt = 0L,
        lastSyncedAt = null,
        threadCount = 0,
        excludedCount = 0,
        quickReaderPostIndex = quickReaderPostIndex,
        quickReaderMode = quickReaderMode,
        quickReaderResumeLastFloor = quickReaderResumeLastFloor,
    )
}
