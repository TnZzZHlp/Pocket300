package com.yamibo.pocket300.ui

import com.yamibo.pocket300.data.ReadingHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun detectsThreadScrollEngagementOnlyAfterThresholdOrTwoItems() {
        val baseline = ListScrollPosition(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 100)

        assertFalse(
            hasThreadScrollEngagement(
                baseline = baseline,
                current = ListScrollPosition(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 579),
                thresholdPx = 480,
            ),
        )
        assertFalse(
            hasThreadScrollEngagement(
                baseline = baseline,
                current = ListScrollPosition(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 120),
                thresholdPx = 480,
            ),
        )
        assertTrue(
            hasThreadScrollEngagement(
                baseline = baseline,
                current = ListScrollPosition(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 580),
                thresholdPx = 480,
            ),
        )
        assertTrue(
            hasThreadScrollEngagement(
                baseline = baseline,
                current = ListScrollPosition(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 480),
                thresholdPx = 480,
            ),
        )
        assertTrue(
            hasThreadScrollEngagement(
                baseline = baseline,
                current = ListScrollPosition(firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 0),
                thresholdPx = 480,
            ),
        )
    }

    @Test
    fun detectsReaderScrollEngagementInEitherDirectionAtThreshold() {
        assertFalse(hasReaderScrollEngagement(baselineOffsetPx = 500, currentOffsetPx = 799, thresholdPx = 300))
        assertTrue(hasReaderScrollEngagement(baselineOffsetPx = 500, currentOffsetPx = 800, thresholdPx = 300))
        assertTrue(hasReaderScrollEngagement(baselineOffsetPx = 500, currentOffsetPx = 200, thresholdPx = 300))
    }

    @Test
    fun detectsReaderImagePageEngagementOnlyWhenPageChangesFromInitial() {
        assertFalse(hasReaderImagePageEngagement(initialPage = 0, currentPage = 0))
        assertFalse(hasReaderImagePageEngagement(initialPage = 2, currentPage = -1))
        assertTrue(hasReaderImagePageEngagement(initialPage = 0, currentPage = 1))
        assertTrue(hasReaderImagePageEngagement(initialPage = 3, currentPage = 2))
    }

    @Test
    fun engagementStateCommitsAfterDwellAndDeduplicatesSameFloor() {
        val initial = ReadingEngagementState()
        assertFalse(initial.canCommitFloor(floor = 1, expectedEpoch = initial.writeEpoch, isForeground = true))

        val engaged = initial.onDwellElapsed()
        assertTrue(engaged.canCommitFloor(floor = 1, expectedEpoch = engaged.writeEpoch, isForeground = true))
        assertFalse(engaged.canCommitFloor(floor = 1, expectedEpoch = engaged.writeEpoch, isForeground = false))

        val committed = engaged.markCommitted(1)
        assertFalse(committed.canCommitFloor(floor = 1, expectedEpoch = committed.writeEpoch, isForeground = true))
        assertTrue(committed.canCommitFloor(floor = 2, expectedEpoch = committed.writeEpoch, isForeground = true))
    }

    @Test
    fun engagementStateProtectsExistingHigherFloorDuringPassiveDwell() {
        val initial = ReadingEngagementState()

        val afterDwell = initial.onDwellElapsed()
        assertTrue(afterDwell.engaged)
        assertFalse(
            afterDwell.canCommitFloor(
                floor = 1,
                expectedEpoch = afterDwell.writeEpoch,
                isForeground = true,
                existingLastReadFloor = 12,
            ),
        )
        assertTrue(
            afterDwell.canCommitFloor(
                floor = 12,
                expectedEpoch = afterDwell.writeEpoch,
                isForeground = true,
                existingLastReadFloor = 12,
            ),
        )

        val afterScroll = afterDwell.onUserScrollEngaged()
        assertTrue(
            afterScroll.canCommitFloor(
                floor = 2,
                expectedEpoch = afterScroll.writeEpoch,
                isForeground = true,
                existingLastReadFloor = 12,
            ),
        )

        val afterAction = initial.onExplicitInteraction()
        assertTrue(
            afterAction.canCommitFloor(
                floor = 3,
                expectedEpoch = afterAction.writeEpoch,
                isForeground = true,
                existingLastReadFloor = 12,
            ),
        )
    }

    @Test
    fun manualMarkUnreadInvalidatesPendingWritesAndBlocksAutoTracking() {
        val engaged = ReadingEngagementState().onUserScrollEngaged()
        val pendingEpoch = engaged.writeEpoch
        assertTrue(engaged.canCommitFloor(floor = 3, expectedEpoch = pendingEpoch, isForeground = true))

        val unread = engaged.onManualMarkUnread()
        assertFalse(unread.canCommitFloor(floor = 3, expectedEpoch = pendingEpoch, isForeground = true))
        assertFalse(unread.onDwellElapsed().engaged)
        assertFalse(unread.onUserScrollEngaged().engaged)
        assertFalse(unread.onExplicitInteraction().engaged)

        val reMarkedRead = unread.onManualMarkRead(floor = 3)
        assertFalse(reMarkedRead.canCommitFloor(floor = 3, expectedEpoch = reMarkedRead.writeEpoch, isForeground = true))
        assertTrue(reMarkedRead.canCommitFloor(floor = 4, expectedEpoch = reMarkedRead.writeEpoch, isForeground = true))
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
