package com.yamibo.pocket300.ui.viewmodels

import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboPostComment
import com.yamibo.pocket300.api.YamiboPostRatingForm
import com.yamibo.pocket300.api.YamiboPostRatingOption
import com.yamibo.pocket300.data.download.testPage as downloadTestPage
import com.yamibo.pocket300.data.download.testThread as downloadTestThread
import com.yamibo.pocket300.ui.LoadState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadViewModelTest {
    @Test
    fun doesNotReloadSameRequestAfterReturningFromReader() {
        val tracker = ThreadPostsRequestTracker()
        val input = GetThreadPostsInput(threadId = 1000, page = 2, authorId = 42)

        assertTrue(tracker.shouldLoad(input))
        assertFalse(tracker.shouldLoad(input))

        tracker.invalidate()
        assertTrue(tracker.shouldLoad(input))
    }

    @Test
    fun replacesOnlyTargetPostCommentsWithoutChangingPostOrder() {
        val posts = listOf(testPost(9), testPost(10))
        val comment = YamiboPostComment(
            author = testAuthor,
            message = "新点评",
        )

        val updated = replacePostComments(posts, postId = 10, comments = listOf(comment))

        assertEquals(listOf(9, 10), updated.map { it.id })
        assertSame(posts[0], updated[0])
        assertEquals(listOf(comment), updated[1].comments)
        assertEquals(posts[1].html, updated[1].html)
    }

    @Test
    fun keepsOriginalPostsWhenCommentTargetIsNotLoaded() {
        val posts = listOf(testPost(9))

        assertSame(posts, replacePostComments(posts, postId = 10, comments = emptyList()))
    }

    @Test
    fun replacesOnlyTargetPostWithoutChangingPostOrder() {
        val posts = listOf(testPost(9), testPost(10), testPost(11))
        val updatedPost = posts[1].copy(ratingCount = 2)

        val updated = replacePost(posts, updatedPost)

        assertEquals(listOf(9, 10, 11), updated.map { it.id })
        assertSame(posts[0], updated[0])
        assertSame(updatedPost, updated[1])
        assertSame(posts[2], updated[2])
    }

    @Test
    fun keepsOriginalPostsWhenPostTargetIsNotLoaded() {
        val posts = listOf(testPost(9))

        assertSame(posts, replacePost(posts, testPost(10)))
    }

    @Test
    fun exposesSubmittedRatingWhenMobilePostCountIsStale() {
        val updated = withSubmittedPostRating(
            post = testPost(9),
            ratingsCount = 3,
        )

        assertEquals(3, updated.ratingCount)
    }

    @Test
    fun exposesAtLeastOneRatingWhenRatingDetailsAreTemporarilyStale() {
        val updated = withSubmittedPostRating(
            post = testPost(9),
            ratingsCount = 0,
        )

        assertEquals(1, updated.ratingCount)
    }

    @Test
    fun keepsHigherMobileRatingCountAfterSubmission() {
        val post = testPost(9).copy(ratingCount = 4)

        assertSame(
            post,
            withSubmittedPostRating(post = post, ratingsCount = 3),
        )
    }

    @Test
    fun overlaysDeferredPostUpdatesWhenTheirPageLoads() {
        val posts = listOf(testPost(9), testPost(10), testPost(11))
        val updatedNine = posts[0].copy(ratingCount = 2)
        val updatedEleven = posts[2].copy(ratingCount = 4)

        val updated = replacePosts(posts, listOf(updatedNine, updatedEleven))

        assertSame(updatedNine, updated[0])
        assertSame(posts[1], updated[1])
        assertSame(updatedEleven, updated[2])
    }

    @Test
    fun consumesUnchangedPendingPostsWithoutCopyingTheList() {
        val posts = listOf(testPost(9))
        val pending = mutableMapOf(9 to posts.single().copy(), 10 to testPost(10))

        assertSame(posts, applyPendingPostUpdates(posts, pending))
        assertEquals(setOf(10), pending.keys)
        assertSame(posts, applyPendingPostUpdates(posts, pending))
        assertEquals(setOf(10), pending.keys)
    }

    @Test
    fun appliesPendingUpdateToEveryOccurrenceOfThePost() {
        val posts = listOf(testPost(9), testPost(10), testPost(9))
        val replacement = posts.first().copy(ratingCount = 2)
        val pending = mutableMapOf(9 to replacement)

        val updated = applyPendingPostUpdates(posts, pending)

        assertSame(replacement, updated.first())
        assertSame(replacement, updated.last())
        assertTrue(pending.isEmpty())
    }

    @Test
    fun returnsFalseWhenUpdatingPostBeforeContentLoads() {
        assertFalse(ThreadViewModel().updatePost(testPost(9)))
    }

    @Test
    fun keepsUpdatedPostWhenNextPageContainsStaleCopy() {
        val original = testPost(9)
        val updatedPost = original.copy(ratingCount = 2)
        val updated = replacePost(
            posts = listOf(original),
            post = updatedPost,
        )

        val merged = mergeThreadPosts(
            existing = updated,
            loaded = listOf(original, testPost(10)),
            page = 2,
        )

        assertEquals(listOf(9, 10), merged.map { it.id })
        assertSame(updatedPost, merged.first())
    }

    @Test
    fun keepsRefreshedCommentsWhenNextPageFinishesLoading() {
        val comment = YamiboPostComment(
            author = testAuthor,
            message = "新点评",
        )
        val refreshed = replacePostComments(
            posts = listOf(testPost(9)),
            postId = 9,
            comments = listOf(comment),
        )

        val merged = mergeThreadPosts(
            existing = refreshed,
            loaded = listOf(testPost(9), testPost(10)),
            page = 2,
        )

        assertEquals(listOf(9, 10), merged.map { it.id })
        assertEquals(listOf(comment), merged.first().comments)
    }

    @Test
    fun keepsEditsMadeDuringBackgroundPageMerge() = runBlocking {
        val existing = (9..106).map(::testPost)
        val rated = existing.first().copy(ratingCount = 2)
        val comment = YamiboPostComment(author = testAuthor, message = "新点评")
        val edited = replacePostComments(replacePost(existing, rated), 10, listOf(comment))
        val caller = Thread.currentThread()
        var current = existing

        val merged = mergeLoadedThreadPosts(
            loaded = listOf(testPost(9), testPost(107)),
            page = 2,
            replaceExisting = false,
        ) {
            assertSame(caller, Thread.currentThread())
            current.also { current = edited }
        }

        assertSame(rated, merged.first())
        assertSame(edited[1], merged[1])
        assertEquals(107, merged.last().id)
        assertEquals(99, merged.size)
    }

    @Test
    fun backgroundRefreshPreservesOnlyEditsMadeDuringMerge() = runBlocking {
        val existing = (9..106).map(::testPost)
        val edited = existing.first().copy(ratingCount = 2)
        val refreshed = testPost(10).copy(ratingCount = 4)
        var current = existing

        val merged = mergeLoadedThreadPosts(
            loaded = listOf(refreshed, testPost(9)),
            page = 1,
            replaceExisting = false,
        ) {
            current.also { current = replacePost(existing, edited) }
        }

        assertEquals(listOf(refreshed, edited), merged)
    }

    @Test
    fun appendsOnlyMissingIdsWhenPageOverlapsGapsInExistingPosts() {
        val existing = listOf(testPost(9), testPost(11), testPost(13))
        val loaded = listOf(testPost(10), testPost(11), testPost(12), testPost(14))
        val merged = mergeThreadPosts(existing, loaded, page = 2)

        assertEquals(listOf(9, 11, 13, 10, 12, 14), merged.map { it.id })
        assertSame(existing[1], merged[1])
    }

    @Test
    fun replacesExistingPostsWhenJumpingDirectlyToLaterPage() {
        val merged = mergeThreadPosts(
            existing = listOf(testPost(9), testPost(10)),
            loaded = listOf(testPost(21), testPost(22)),
            page = 3,
            replaceExisting = true,
        )

        assertEquals(listOf(21, 22), merged.map { it.id })
    }

    @Test
    fun keepsSuccessfulContentWhenLoadingALaterPageFails() {
        val previous = threadContent()
        val failure = LoadState.Failed("network unavailable")

        val state = retainThreadContentAfterLoadFailure(
            previous = previous.copy(isLoadingMore = true),
            failure = failure,
            page = 2,
            refreshing = false,
        )

        val content = (state as LoadState.Ready).value
        assertEquals(previous, content)
        assertFalse(content.isLoadingMore)
    }

    @Test
    fun keepsSuccessfulContentWhenManualRefreshFails() {
        val previous = threadContent()

        val state = retainThreadContentAfterLoadFailure(
            previous = previous,
            failure = LoadState.Failed("network unavailable"),
            page = 1,
            refreshing = true,
        )

        assertEquals(previous, (state as LoadState.Ready).value)
    }

    @Test
    fun exposesInitialNetworkFailureWhenThereIsNoPreviousContent() {
        val failure = LoadState.Failed("network unavailable")

        val state = retainThreadContentAfterLoadFailure(
            previous = null,
            failure = failure,
            page = 1,
            refreshing = false,
        )

        assertSame(failure, state)
    }

    @Test
    fun initializesRatingDraftFromLoadedServerForm() {
        val state = createPostRatingDialogState(testPost(9))
        val form = ratingForm(sendReasonPmByDefault = true, sendReasonPmLocked = true)

        val loaded = withPostRatingFormResult(state, LoadState.Ready(form))

        assertSame(form, (loaded.formState as LoadState.Ready).value)
        assertEquals(mapOf(1 to 0), loaded.scores)
        assertTrue(loaded.sendReasonPm)
        assertEquals("", loaded.reason)
    }

    @Test
    fun keepsRatingDraftWhenFormIsReloaded() {
        val initial = withPostRatingFormResult(
            createPostRatingDialogState(testPost(9)),
            LoadState.Ready(ratingForm()),
        )
        val drafted = withPostRatingReason(
            withPostRatingScore(initial, creditId = 1, score = 2),
            "感谢分享",
        ).let { withPostRatingSendReasonPm(it, true) }

        val reloaded = withPostRatingFormResult(
            drafted,
            LoadState.Ready(ratingForm()),
        )

        assertEquals(mapOf(1 to 2), reloaded.scores)
        assertEquals("感谢分享", reloaded.reason)
        assertTrue(reloaded.sendReasonPm)
    }

    @Test
    fun resetsRatingDraftScoreThatIsNoLongerAllowedAfterFormReload() {
        val initial = withPostRatingFormResult(
            createPostRatingDialogState(testPost(9)),
            LoadState.Ready(ratingForm()),
        )
        val drafted = withPostRatingScore(initial, creditId = 1, score = 2)
        val restrictedForm = ratingForm().copy(
            options = listOf(
                ratingForm().options.single().copy(remainingToday = 1),
            ),
        )

        val reloaded = withPostRatingFormResult(
            drafted,
            LoadState.Ready(restrictedForm),
        )

        assertEquals(mapOf(1 to 0), reloaded.scores)
        assertFalse(canSubmitPostRating(reloaded))
    }

    @Test
    fun ignoresInvalidOrLockedRatingDraftChanges() {
        val loaded = withPostRatingFormResult(
            createPostRatingDialogState(testPost(9)),
            LoadState.Ready(
                ratingForm(sendReasonPmByDefault = true, sendReasonPmLocked = true),
            ),
        )

        assertSame(loaded, withPostRatingScore(loaded, creditId = 1, score = 4))
        assertSame(loaded, withPostRatingSendReasonPm(loaded, false))
        assertSame(loaded, withPostRatingReason(loaded, "x".repeat(41)))
        assertSame(loaded, withPostRatingReason(loaded, "中".repeat(21)))
    }

    @Test
    fun allowsRatingSubmissionOnlyWithAnAllowedNonZeroScore() {
        val loaded = withPostRatingFormResult(
            createPostRatingDialogState(testPost(9)),
            LoadState.Ready(ratingForm()),
        )

        assertFalse(canSubmitPostRating(loaded))
        val selected = withPostRatingScore(loaded, creditId = 1, score = -2)
        assertTrue(canSubmitPostRating(selected))
        assertFalse(canSubmitPostRating(selected.copy(submitting = true)))
    }

    @Test
    fun rejectsRatingSubmissionWhenAnySelectedScoreIsInvalid() {
        val secondOption = ratingForm().options.single().copy(
            creditId = 2,
            creditName = "贡献",
        )
        val form = ratingForm().copy(
            options = ratingForm().options + secondOption,
        )
        val loaded = withPostRatingFormResult(
            createPostRatingDialogState(testPost(9)),
            LoadState.Ready(form),
        ).copy(scores = mapOf(1 to 1, 2 to 3))

        assertFalse(canSubmitPostRating(loaded))
    }

    private fun ratingForm(
        sendReasonPmByDefault: Boolean = false,
        sendReasonPmLocked: Boolean = false,
    ) = YamiboPostRatingForm(
        threadId = 1000,
        postId = 9,
        formHash = "hash",
        referer = "https://bbs.yamibo.com/thread-1000-1-1.html",
        options = listOf(
            YamiboPostRatingOption(
                creditId = 1,
                creditName = "百合币",
                minScore = -3,
                maxScore = 3,
                remainingToday = 2,
            ),
        ),
        reasonSuggestions = listOf("感谢分享"),
        sendReasonPmByDefault = sendReasonPmByDefault,
        sendReasonPmLocked = sendReasonPmLocked,
    )

    private fun testPost(id: Int) = YamiboPost(
        attachments = emptyList(),
        author = testAuthor,
        comments = emptyList(),
        createdAtText = "刚刚",
        html = "<p>正文 $id</p>",
        hasAttachment = false,
        id = id,
        isOriginalPost = id == 9,
        number = id - 8,
        position = id - 8,
        ratingCount = 0,
        threadId = 1000,
    )

    private fun threadContent(): ThreadContent {
        val posts = listOf(testPost(9))
        val thread = downloadTestThread(replyCount = 0)
        return ThreadContent(
            page = downloadTestPage(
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

    private companion object {
        val testAuthor = YamiboPostAuthor(
            avatarUrl = null,
            id = 42,
            name = "alice",
        )
    }
}
