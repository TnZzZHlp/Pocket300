package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboPollOption
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAttachment
import com.yamibo.pocket300.api.YamiboPostRatingForm
import com.yamibo.pocket300.api.YamiboPostRatingOption
import com.yamibo.pocket300.data.download.DownloadedThread
import com.yamibo.pocket300.data.download.ThreadDownloadManifest
import com.yamibo.pocket300.data.download.ThreadDownloadSnapshot
import com.yamibo.pocket300.data.download.testAuthor
import com.yamibo.pocket300.data.download.testPage
import com.yamibo.pocket300.data.download.testPoll
import com.yamibo.pocket300.data.download.testPost
import com.yamibo.pocket300.data.download.testThread
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.viewmodels.ThreadContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime

class ThreadScreenTest {
    @Test
    fun hidesTopBarTitleWhileThreadHeroIsVisible() {
        assertFalse(shouldShowThreadTitle(firstVisibleItemIndex = 0))
    }

    @Test
    fun showsTopBarTitleAfterThreadHeroScrollsOut() {
        assertTrue(shouldShowThreadTitle(firstVisibleItemIndex = 1))
    }

    @Test
    fun showsRatingsSummaryOnlyForRatedPost() {
        assertFalse(shouldShowRatingsSummary(ratingCount = 0))
        assertTrue(shouldShowRatingsSummary(ratingCount = 1))
        assertTrue(shouldShowRatingsSummary(ratingCount = 4))
    }

    @Test
    fun showsAuthenticatedThreadActionsOnlyWhenOnlineAndLoggedIn() {
        assertTrue(shouldShowAuthenticatedThreadActions(offlineOnly = false, isAuthenticated = true))
        assertFalse(shouldShowAuthenticatedThreadActions(offlineOnly = false, isAuthenticated = false))
        assertFalse(shouldShowAuthenticatedThreadActions(offlineOnly = true, isAuthenticated = true))
        assertFalse(shouldShowAuthenticatedThreadActions(offlineOnly = true, isAuthenticated = false))
    }

    @Test
    fun showsOriginalPosterBadgeOnlyForSubsequentRepliesByThreadAuthor() {
        val originalPost = testPost(postId = 2000, position = 1, isOriginalPost = true)
            .copy(author = testAuthor(id = 42))
        val opReply = testPost(postId = 2001, position = 2, isOriginalPost = false)
            .copy(author = testAuthor(id = 42))
        val otherReply = testPost(postId = 2002, position = 3, isOriginalPost = false)
            .copy(author = testAuthor(id = 99))

        assertFalse(shouldShowOriginalPosterBadge(originalPost, threadAuthorId = 42))
        assertTrue(shouldShowOriginalPosterBadge(opReply, threadAuthorId = 42))
        assertFalse(shouldShowOriginalPosterBadge(otherReply, threadAuthorId = 42))
        assertFalse(shouldShowOriginalPosterBadge(opReply, threadAuthorId = null))
    }

    @Test
    fun mapsFloorToPageAndClampsWithinTotalPages() {
        assertEquals(1, targetPageForFloor(floor = 1, pageSize = 20, totalPages = 5))
        assertEquals(1, targetPageForFloor(floor = 20, pageSize = 20, totalPages = 5))
        assertEquals(2, targetPageForFloor(floor = 21, pageSize = 20, totalPages = 5))
        assertEquals(5, targetPageForFloor(floor = 250, pageSize = 20, totalPages = 5))
    }

    @Test
    fun resolvesExactOrFallbackFloorScrollIndex() {
        val posts = listOf(
            testPost(postId = 1, position = 1).copy(number = 10),
            testPost(postId = 2, position = 2).copy(number = 12),
            testPost(postId = 3, position = 3).copy(number = 14),
        )

        assertEquals(1, resolveFloorScrollIndex(posts, targetFloor = 12))
        assertEquals(1, resolveFloorScrollIndex(posts, targetFloor = 11))
        assertEquals(2, resolveFloorScrollIndex(posts, targetFloor = 99))
        assertNull(resolveFloorScrollIndex(emptyList(), targetFloor = 1))
    }

    @Test
    fun parsesJumpTargetOnlyWithinPositiveBounds() {
        assertEquals(3, parseJumpTarget(" 3 ", maxAllowed = 10))
        assertNull(parseJumpTarget("", maxAllowed = 10))
        assertNull(parseJumpTarget("0", maxAllowed = 10))
        assertNull(parseJumpTarget("-2", maxAllowed = 10))
        assertNull(parseJumpTarget("11", maxAllowed = 10))
        assertNull(parseJumpTarget("abc", maxAllowed = 10))
        assertNull(parseJumpTarget("1", maxAllowed = 0))
    }

    @Test
    fun resolvesThreadProgressDisplayForPageAndFloorModes() {
        assertEquals(
            ThreadProgressDisplay(current = 2, total = 5, isPageMode = true),
            resolveThreadProgressDisplay(
                currentDisplayPage = 2,
                totalPages = 5,
                currentFloor = 12,
                maxFloor = 80,
            ),
        )
        assertEquals(
            ThreadProgressDisplay(current = 4, total = 18, isPageMode = false),
            resolveThreadProgressDisplay(
                currentDisplayPage = 1,
                totalPages = 1,
                currentFloor = 4,
                maxFloor = 18,
            ),
        )
        assertNull(
            resolveThreadProgressDisplay(
                currentDisplayPage = 1,
                totalPages = 1,
                currentFloor = 1,
                maxFloor = 1,
            ),
        )
    }

    @Test
    fun filtersNonImagePostAttachmentsWithNonBlankUrl() {
        val attachments = listOf(
            YamiboPostAttachment(isImage = true, url = "https://bbs.yamibo.com/a.jpg"),
            YamiboPostAttachment(isImage = false, url = "https://bbs.yamibo.com/file.zip"),
            YamiboPostAttachment(isImage = false, url = " "),
        )

        assertEquals(
            listOf(YamiboPostAttachment(isImage = false, url = "https://bbs.yamibo.com/file.zip")),
            nonImagePostAttachments(attachments),
        )
    }

    @Test
    fun limitsPostRatingScoresByRangeAndRemainingBalance() {
        assertEquals(
            listOf(-2, -1, 1, 2),
            postRatingScoreChoices(ratingOption(minScore = -5, maxScore = 4, remainingToday = 2)),
        )
        assertEquals(
            listOf(1, 2, 3),
            postRatingScoreChoices(ratingOption(minScore = 1, maxScore = 5, remainingToday = 3)),
        )
        assertTrue(
            postRatingScoreChoices(
                ratingOption(minScore = -3, maxScore = 3, remainingToday = 0),
            ).isEmpty(),
        )
    }

    @Test
    fun ratingScoreControlsPassThroughZeroBetweenNegativeAndPositiveValues() {
        val option = ratingOption(minScore = -2, maxScore = 2, remainingToday = 2)

        assertEquals(-1, adjacentPostRatingScore(option, current = 0, direction = -1))
        assertEquals(0, adjacentPostRatingScore(option, current = -1, direction = 1))
        assertEquals(1, adjacentPostRatingScore(option, current = 0, direction = 1))
        assertEquals(0, adjacentPostRatingScore(option, current = 1, direction = -1))
    }

    @Test
    fun ratingStepsRespectGapsLimitsAndInvalidCurrentScores() {
        val positive = ratingOption(minScore = 3, maxScore = 6, remainingToday = 4)
        val negative = ratingOption(minScore = -6, maxScore = -3, remainingToday = 4)

        assertEquals(3, adjacentPostRatingScore(positive, 0, 1))
        assertEquals(0, adjacentPostRatingScore(positive, 3, -1))
        assertEquals(4, adjacentPostRatingScore(positive, 4, 1))
        assertEquals(-3, adjacentPostRatingScore(negative, -6, -1))
        assertEquals(0, adjacentPostRatingScore(negative, -3, 1))
        assertEquals(-4, adjacentPostRatingScore(negative, -4, -1))
        assertEquals(0, adjacentPostRatingScore(negative.copy(remainingToday = 2), 0, -1))
    }

    @Test
    fun enablesRatingSubmissionOnlyForAllowedNonZeroScore() {
        val option = ratingOption(minScore = -3, maxScore = 3, remainingToday = 2)
        val form = YamiboPostRatingForm(
            threadId = 1000,
            postId = 9,
            formHash = "hash",
            referer = "https://bbs.yamibo.com/thread-1000-1-1.html",
            options = listOf(option),
            reasonSuggestions = emptyList(),
            sendReasonPmByDefault = false,
            sendReasonPmLocked = false,
        )

        assertFalse(canSubmitPostRating(form, mapOf(option.creditId to 0)))
        assertTrue(canSubmitPostRating(form, mapOf(option.creditId to -2)))
        assertFalse(canSubmitPostRating(form, mapOf(option.creditId to 3)))
    }

    @Test
    fun rejectsUnknownOrInvalidAdditionalRatingScores() {
        val option = ratingOption(minScore = -2, maxScore = 2, remainingToday = 2)
        val secondOption = option.copy(creditId = 2, creditName = "贡献")
        val form = YamiboPostRatingForm(
            threadId = 1000,
            postId = 9,
            formHash = "hash",
            referer = "https://bbs.yamibo.com/thread-1000-1-1.html",
            options = listOf(option, secondOption),
            reasonSuggestions = emptyList(),
            sendReasonPmByDefault = false,
            sendReasonPmLocked = false,
        )

        assertFalse(canSubmitPostRating(form, mapOf(option.creditId to 1, 2 to 3)))
        assertFalse(canSubmitPostRating(form, mapOf(option.creditId to 1, 99 to 1)))
        assertFalse(canSubmitPostRating(form, mapOf(option.creditId to 1, 99 to 0)))
        assertTrue(canSubmitPostRating(form, mapOf(2 to -1)))
        assertTrue(canSubmitPostRating(form, mapOf(option.creditId to 1, 2 to 0)))
    }

    @Test
    fun followsServerVisibilityForPollResults() {
        assertFalse(shouldShowPollResults(resultsHiddenUntilVote = true))
        assertTrue(shouldShowPollResults(resultsHiddenUntilVote = false))
    }

    @Test
    fun replacesSelectionForSingleChoicePoll() {
        assertEquals(
            setOf(9),
            togglePollOption(
                selectedOptionIds = setOf(7),
                optionId = 9,
                multiple = false,
                maxChoices = 1,
            ),
        )
    }

    @Test
    fun togglesMultipleChoicePollWithinLimit() {
        assertEquals(
            setOf(7, 9),
            togglePollOption(setOf(7), optionId = 9, multiple = true, maxChoices = 2),
        )
        assertEquals(
            setOf(7),
            togglePollOption(setOf(7, 9), optionId = 9, multiple = true, maxChoices = 2),
        )
        assertEquals(
            setOf(7, 9),
            togglePollOption(setOf(7, 9), optionId = 11, multiple = true, maxChoices = 2),
        )
    }

    @Test
    fun identifiesLeadingPollOptionsOnlyWhenVotesExist() {
        assertEquals(
            emptySet<Int>(),
            pollLeadingOptionIds(
                listOf(
                    YamiboPollOption(color = null, id = 1, percentage = 0.0, text = "A", voteCount = 0),
                    YamiboPollOption(color = null, id = 2, percentage = 0.0, text = "B", voteCount = 0),
                ),
            ),
        )
        assertEquals(
            setOf(2),
            pollLeadingOptionIds(
                listOf(
                    YamiboPollOption(color = null, id = 1, percentage = 25.0, text = "A", voteCount = 2),
                    YamiboPollOption(color = null, id = 2, percentage = 75.0, text = "B", voteCount = 6),
                ),
            ),
        )
        assertEquals(
            setOf(1, 3),
            pollLeadingOptionIds(
                listOf(
                    YamiboPollOption(color = null, id = 1, percentage = 40.0, text = "A", voteCount = 4),
                    YamiboPollOption(color = null, id = 2, percentage = 20.0, text = "B", voteCount = 2),
                    YamiboPollOption(color = null, id = 3, percentage = 40.0, text = "C", voteCount = 4),
                ),
            ),
        )
    }

    @Test
    fun detectsPollExpirationAndFormatsTimestampByYear() {
        val zone = ZoneOffset.UTC
        val now = ZonedDateTime.of(2026, 6, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val sameYearFuture = ZonedDateTime.of(2026, 8, 15, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
        val nextYearFuture = ZonedDateTime.of(2027, 1, 2, 18, 5, 0, 0, zone).toInstant().toEpochMilli()

        assertFalse(isPollExpired(expiresAtMillis = null, nowMillis = now))
        assertFalse(isPollExpired(expiresAtMillis = sameYearFuture, nowMillis = now))
        assertTrue(isPollExpired(expiresAtMillis = now, nowMillis = now))
        assertTrue(isPollExpired(expiresAtMillis = now - 1_000L, nowMillis = now))

        assertEquals("08-15 09:30", formatPollExpirationTime(sameYearFuture, now, zone))
        assertEquals("2027-01-02 18:05", formatPollExpirationTime(nextYearFuture, now, zone))
    }

    @Test
    fun requiresUpwardScrollThresholdBeforeExpandingReplyFab() {
        var state = FabScrollExpansionState(expanded = true)

        state = updateFabScrollExpansion(
            state = state,
            consumedDeltaY = -10f,
            atTop = false,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertTrue(state.expanded)

        state = updateFabScrollExpansion(
            state = state,
            consumedDeltaY = -10f,
            atTop = false,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertFalse(state.expanded)

        // Small upward scroll should not immediately expand the FAB
        state = updateFabScrollExpansion(
            state = state,
            consumedDeltaY = 50f,
            atTop = false,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertFalse(state.expanded)

        // Scrolling down again resets accumulated upward distance
        state = updateFabScrollExpansion(
            state = state,
            consumedDeltaY = -5f,
            atTop = false,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertFalse(state.expanded)
        assertEquals(0f, state.accumulatedScrollUpPx, 0f)

        // Deliberate upward scroll reaching the threshold expands the FAB
        state = updateFabScrollExpansion(
            state = state,
            consumedDeltaY = 70f,
            atTop = false,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertFalse(state.expanded)
        state = updateFabScrollExpansion(
            state = state,
            consumedDeltaY = 50f,
            atTop = false,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertTrue(state.expanded)
    }

    @Test
    fun expandsReplyFabImmediatelyWhenListReturnsToTop() {
        val collapsed = FabScrollExpansionState(expanded = false, accumulatedScrollUpPx = 10f)
        val atTopState = updateFabScrollExpansion(
            state = collapsed,
            consumedDeltaY = 1f,
            atTop = true,
            expandScrollUpThresholdPx = 120f,
            collapseScrollDownThresholdPx = 16f,
        )
        assertTrue(atTopState.expanded)
        assertEquals(0f, atTopState.accumulatedScrollUpPx, 0f)
    }

    @Test
    fun keepsNewReplyOnCurrentPageUntilPageBoundary() {
        assertEquals(1, pageForNewReply(totalPosts = 19, pageSize = 20))
        assertEquals(2, pageForNewReply(totalPosts = 20, pageSize = 20))
    }

    @Test
    fun enablesReplySubmissionOnlyForOpenThreadWithContent() {
        assertTrue(canSubmitThreadReply(draft = "Reply", submitting = false, threadClosed = false))
        assertFalse(canSubmitThreadReply(draft = "   ", submitting = false, threadClosed = false))
        assertFalse(canSubmitThreadReply(draft = "Reply", submitting = true, threadClosed = false))
        assertFalse(canSubmitThreadReply(draft = "Reply", submitting = false, threadClosed = true))
    }

    @Test
    fun showsDownloadedThreadWhileBackgroundRefreshIsLoading() {
        val local = threadContent(subject = "Downloaded")

        val state = resolveThreadDisplayState(
            offlineOnly = false,
            localState = LoadState.Ready(local),
            networkState = LoadState.Loading,
        )

        assertSame(local, (state as LoadState.Ready).value)
    }

    @Test
    fun keepsDownloadedThreadWhenBackgroundRefreshFails() {
        val local = threadContent(subject = "Downloaded")

        val state = resolveThreadDisplayState(
            offlineOnly = false,
            localState = LoadState.Ready(local),
            networkState = LoadState.Failed("network unavailable"),
        )

        assertSame(local, (state as LoadState.Ready).value)
    }

    @Test
    fun overlaysFreshPostsWithoutDroppingUnrefreshedDownloadedFloors() {
        val cachedFirst = testPost(postId = 2000, position = 1, html = "<p>cached</p>")
        val cachedSecond = testPost(postId = 2001, position = 2)
        val freshFirst = cachedFirst.copy(html = "<p>fresh</p>")
        val freshThird = testPost(postId = 2002, position = 3)
        val local = threadContent(
            subject = "Downloaded",
            posts = listOf(cachedFirst, cachedSecond),
        )
        val network = threadContent(
            subject = "Fresh",
            posts = listOf(freshFirst, freshThird),
        )

        val state = resolveThreadDisplayState(
            offlineOnly = false,
            localState = LoadState.Ready(local),
            networkState = LoadState.Ready(network),
        )

        val content = (state as LoadState.Ready).value
        assertEquals("Fresh", content.page.thread.subject)
        assertEquals(listOf(2000, 2001, 2002), content.posts.map { it.id })
        assertEquals("<p>fresh</p>", content.posts[0].html)
        assertSame(cachedSecond, content.posts[1])
        assertEquals(content.posts, content.page.posts)
    }

    @Test
    fun usesNetworkFailureWhenNoDownloadedThreadExists() {
        val failure = LoadState.Failed("network unavailable")

        val state = resolveThreadDisplayState(
            offlineOnly = false,
            localState = LoadState.Failed("not downloaded"),
            networkState = failure,
        )

        assertSame(failure, state)
    }

    @Test
    fun waitsForLocalProbeBeforeUsingAnAlreadyReadyNetworkState() {
        val network = LoadState.Ready(threadContent(subject = "Fresh"))

        val state = resolveThreadDisplayState(
            offlineOnly = false,
            localState = LoadState.Loading,
            networkState = network,
        )

        assertSame(LoadState.Loading, state)
    }

    @Test
    fun strictOfflineModeNeverUsesNetworkContent() {
        val local = LoadState.Ready(threadContent(subject = "Downloaded"))

        val state = resolveThreadDisplayState(
            offlineOnly = true,
            localState = local,
            networkState = LoadState.Ready(threadContent(subject = "Fresh")),
        )

        assertSame(local, state)
    }

    @Test
    fun localMissUsesSuccessfulNetworkContent() {
        val network = LoadState.Ready(threadContent(subject = "Fresh"))

        val state = resolveThreadDisplayState(
            offlineOnly = false,
            localState = LoadState.Failed("not downloaded"),
            networkState = network,
        )

        assertSame(network.value, (state as LoadState.Ready).value)
    }

    @Test
    fun strictOfflineModeReportsMissingDownload() {
        val missing = LoadState.Failed("not downloaded")

        val state = resolveThreadDisplayState(
            offlineOnly = true,
            localState = missing,
            networkState = LoadState.Ready(threadContent(subject = "Fresh")),
        )

        assertSame(missing, state)
    }

    @Test
    fun probesLocalContentBeforeStartingNetworkRefresh() = runBlocking {
        val events = mutableListOf<String>()

        probeLocalFirstThread<String>(
            offlineOnly = false,
            loadLocal = {
                events += "read-local"
                "downloaded"
            },
            onLocalResolved = { events += "emit-$it" },
            startNetwork = { events += "start-network" },
        )

        assertEquals(
            listOf("read-local", "emit-downloaded", "start-network"),
            events,
        )
    }

    @Test
    fun strictOfflineProbeNeverStartsNetworkRefresh() = runBlocking {
        var networkStarted = false

        probeLocalFirstThread<String>(
            offlineOnly = true,
            loadLocal = { null },
            onLocalResolved = {},
            startNetwork = { networkStarted = true },
        )

        assertFalse(networkStarted)
    }

    @Test
    fun downloadedThreadConversionKeepsEveryFloorPollAndPagination() {
        val thread = testThread(replyCount = 2)
        val original = testPost(postId = 2000, position = 1).copy(author = thread.author)
        val reply = testPost(postId = 2001, position = 2).copy(author = testAuthor(id = 99))
        val originalFollowUp = testPost(postId = 2002, position = 3).copy(
            author = thread.author,
            isOriginalPost = true,
        )
        val poll = testPoll()
        val downloaded = DownloadedThread(
            manifest = ThreadDownloadManifest(
                snapshot = ThreadDownloadSnapshot(
                    thread = thread,
                    poll = poll,
                    posts = listOf(original, reply, originalFollowUp),
                    capturedPageCount = 2,
                    sourcePageSize = 2,
                    sourceTotalPosts = 3,
                ),
                images = emptyList(),
                requestedAt = 1L,
                completedAt = 2L,
            ),
            directory = File("downloads"),
        )

        val content = downloaded.toThreadContent()
        val originalPosterOnly = downloaded.toThreadContent(authorId = thread.author.id)

        assertEquals(listOf(2000, 2001, 2002), content.posts.map(YamiboPost::id))
        assertSame(downloaded.snapshot.posts, content.posts)
        assertSame(poll, content.page.poll)
        assertEquals(2, content.page.pagination.totalPages)
        assertEquals(3, content.page.pagination.totalPosts)
        assertEquals(listOf(2000, 2002), originalPosterOnly.posts.map(YamiboPost::id))
        assertEquals(2, originalPosterOnly.page.pagination.totalPosts)
        assertEquals(2, downloadedTargetPage(downloaded, 3, 0, 1))
        assertEquals(1, content.displayPageAt(3))
        assertEquals(2, content.displayPageAt(4))
        assertEquals(2, originalPosterOnly.displayPageAt(3))
        assertEquals(2, content.copy(page = content.page.copy(poll = null)).displayPageAt(3))
    }

    private fun threadContent(
        subject: String,
        posts: List<YamiboPost> = listOf(
            testPost(postId = 2000, position = 1),
        ),
    ): ThreadContent {
        val thread = testThread(replyCount = posts.size - 1, subject = subject)
        return ThreadContent(
            page = testPage(
                thread = thread,
                page = 1,
                totalPages = 1,
                posts = posts,
                totalPosts = posts.size,
                hasNextPage = false,
            ),
            posts = posts,
        )
    }

    private fun ratingOption(
        minScore: Int,
        maxScore: Int,
        remainingToday: Int,
    ) = YamiboPostRatingOption(
        creditId = 1,
        creditName = "百合币",
        minScore = minScore,
        maxScore = maxScore,
        remainingToday = remainingToday,
    )
}
