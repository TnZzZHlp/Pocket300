package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.CustomListQuickReaderNavigation
import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.CustomThreadList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderBookNavigationTest {
    private val list = CustomThreadList(
        id = 1L,
        name = "Book",
        keywords = emptyList(),
        searchType = YamiboThreadSearchType.TITLE,
        createdAt = 0L,
        updatedAt = 0L,
        lastSyncedAt = null,
        threadCount = 3,
        excludedCount = 0,
        quickReaderNavigation = CustomListQuickReaderNavigation.THREAD,
    )
    private val chapter = CustomListThread(
        listId = list.id,
        threadId = 42,
        forumId = 1,
        forumName = "",
        subject = "Chapter",
        authorName = "",
        createdAtText = "2024-01-01",
        excerpt = null,
        replyCount = 0,
        viewCount = 0,
        webUrl = "",
    )

    @Test
    fun duplicateIdsResolveToFirstOccurrenceInPublicationOrder() {
        val middle = chapter.copy(threadId = 7, createdAtText = "2024-01-02")
        val duplicate = chapter.copy(createdAtText = "2024-01-03")
        val queue = ReaderBookQueue(list, listOf(duplicate, middle, chapter))

        assertEquals(ReaderBookThreadNavigation(0, null, middle), queue.navigationFor(chapter.threadId))
        assertEquals(ReaderBookThreadNavigation(1, chapter, duplicate), queue.navigationFor(middle.threadId))
        assertNull(queue.navigationFor(99))
    }

    @Test
    fun distinguishesMissingThreadsFromIndexZeroInSmallQueues() {
        assertNull(ReaderBookQueue(list, emptyList()).navigationFor(chapter.threadId))
        val queue = ReaderBookQueue(list, listOf(chapter))
        assertEquals(ReaderBookThreadNavigation(0, null, null), queue.navigationFor(chapter.threadId))
        assertNull(queue.navigationFor(0))
    }
}
