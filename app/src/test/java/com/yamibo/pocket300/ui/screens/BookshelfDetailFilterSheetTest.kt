package com.yamibo.pocket300.ui.screens

import androidx.compose.runtime.saveable.SaverScope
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
    fun commitsOnlyTheLatestValidPostIndexOnceEvenOnDismiss() {
        val draft = QuickReaderPostIndexDraft(1)
        val changes = mutableListOf<Int>()
        draft.text = "2"
        draft.text = "23"
        draft.commit { changes += it }
        draft.commit { changes += it }
        for (text in listOf("", "0", "-3", "1a", "2147483648", " 023 ")) {
            draft.text = text
            draft.commit { changes += it }
        }

        assertEquals(listOf(23), changes)
    }

    @Test
    fun preservesNewerInputWhenLastCommitArrivesAndAcceptsExternalChanges() {
        val draft = QuickReaderPostIndexDraft(1)
        draft.text = "4"
        draft.commit { assertEquals(4, it) }
        draft.text = "42"
        draft.sync(4)
        assertEquals("42", draft.text)

        draft.sync(3)
        assertEquals("3", draft.text)
        draft.commit { error("External updates must not trigger a second write") }
    }

    @Test
    fun restoresUncommittedPostIndexAfterStateRecreation() {
        val draft = QuickReaderPostIndexDraft(2)
        draft.text = " 21 "
        val saved = with(QuickReaderPostIndexDraft.Saver) { SaverScope { true }.save(draft) }
        val restored = requireNotNull(QuickReaderPostIndexDraft.Saver.restore(requireNotNull(saved)))
        restored.sync(2)

        assertEquals(" 21 ", restored.text)
        val changes = mutableListOf<Int>()
        restored.commit { changes += it }
        assertEquals(listOf(21), changes)
    }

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
