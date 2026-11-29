package com.yamibo.pocket300.ui

import com.yamibo.pocket300.data.ReadingHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingHistoryUiTest {
    @Test
    fun findsLastReadFloorForThreadWithReadingHistory() {
        val histories = mapOf(12 to historyEntry(threadId = 12, lastReadFloor = 8))

        assertEquals(8, lastReadFloor(12, histories))
    }

    @Test
    fun omitsLastReadFloorForThreadWithoutReadingHistory() {
        assertNull(lastReadFloor(13, mapOf(12 to historyEntry(threadId = 12, lastReadFloor = 8))))
    }

    @Test
    fun addsLastReadFloorToRouteWithoutArguments() {
        assertEquals("thread/12?floor=8", routeWithLastReadFloor("thread/12", 8))
    }

    @Test
    fun appendsLastReadFloorToExistingArguments() {
        assertEquals(
            "thread/12?favoriteId=3&floor=8",
            routeWithLastReadFloor("thread/12?favoriteId=3", 8),
        )
    }

    @Test
    fun coercesInvalidFloorToFirstFloor() {
        assertEquals("thread/12?floor=1", routeWithLastReadFloor("thread/12", 0))
    }

    @Test
    fun promptsResumeOnlyWhenOpenedFromTopPastMinimumFloor() {
        assertNull(resolveResumePromptFloor(initialFloor = 0, initialPostId = 0, lastReadFloor = null))
        assertNull(resolveResumePromptFloor(initialFloor = 0, initialPostId = 0, lastReadFloor = 3))
        assertEquals(4, resolveResumePromptFloor(initialFloor = 0, initialPostId = 0, lastReadFloor = 4))
        assertNull(resolveResumePromptFloor(initialFloor = 8, initialPostId = 0, lastReadFloor = 8))
        assertNull(resolveResumePromptFloor(initialFloor = 0, initialPostId = 99, lastReadFloor = 8))
    }

    @Test
    fun resolvesDirectNavigationRouteWithoutBlockingUnlessAutoResumeRequested() {
        assertEquals("thread/12", resolveThreadNavigationRoute("thread/12", lastReadFloor = 12, autoResume = false))
        assertEquals("thread/12", resolveThreadNavigationRoute("thread/12", lastReadFloor = 3, autoResume = true))
        assertEquals(
            "thread/12?floor=12",
            resolveThreadNavigationRoute("thread/12", lastReadFloor = 12, autoResume = true),
        )
    }

    private fun historyEntry(
        threadId: Int,
        lastReadFloor: Int,
    ) = ReadingHistoryEntry(
        threadId = threadId,
        forumId = 300,
        subject = "主题",
        authorName = "作者",
        lastPostAtText = "刚刚",
        lastReadFloor = lastReadFloor,
        readAt = 0,
    )
}
