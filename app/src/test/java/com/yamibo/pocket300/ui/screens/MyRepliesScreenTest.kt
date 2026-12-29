package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboUserReply
import com.yamibo.pocket300.api.userReplyDedupKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class MyRepliesScreenTest {

    private fun reply(threadId: Int, postId: Int) = YamiboUserReply(
        threadId = threadId,
        postId = postId,
        subject = "Thread $threadId",
        forumName = "文学区",
        replyExcerpt = "Reply $postId",
        createdAtText = "2026-12-15 10:00",
        webUrl = "https://bbs.yamibo.com/forum.php?mod=redirect&goto=findpost&ptid=$threadId&pid=$postId",
    )

    @Test
    fun reusesKeyedRepliesAndDeduplicatesMissingPostIdsAcrossPages() {
        val first = reply(threadId = 100, postId = 1).copy(postId = null)
        val second = first.copy(replyExcerpt = "Different reply")
        val existing = mergeMyReplyPages(emptyList(), listOf(first, first))
        val merged = mergeMyReplyPages(existing, listOf(first, second, second))

        assertSame(existing.single(), merged.first())
        assertEquals(listOf(first, second), merged.map { it.reply })
        assertEquals(listOf(first, second).map(::userReplyDedupKey), merged.map { it.dedupKey })
        assertEquals(
            setOf(userReplyDedupKey(second)),
            sharedTransitionReplyAnchorKeys(merged, activeReplyKey = userReplyDedupKey(second)),
        )
    }

    @Test
    fun selectsFirstReplyPerThreadWhenNoActiveSelection() {
        val r1 = reply(threadId = 100, postId = 1)
        val r2 = reply(threadId = 100, postId = 2)
        val r3 = reply(threadId = 200, postId = 3)

        val anchors = sharedTransitionReplyAnchorKeys(
            replies = listOf(r1, r2, r3).map(::MyReplyItem),
            activeReplyKey = null,
        )

        assertEquals(
            setOf(userReplyDedupKey(r1), userReplyDedupKey(r3)),
            anchors,
        )
    }

    @Test
    fun promotesClickedReplyAsUniqueAnchorForItsThread() {
        val r1 = reply(threadId = 100, postId = 1)
        val r2 = reply(threadId = 100, postId = 2)
        val r3 = reply(threadId = 200, postId = 3)

        val anchors = sharedTransitionReplyAnchorKeys(
            replies = listOf(r1, r2, r3).map(::MyReplyItem),
            activeReplyKey = userReplyDedupKey(r2),
        )

        assertEquals(
            setOf(userReplyDedupKey(r2), userReplyDedupKey(r3)),
            anchors,
        )
    }

    @Test
    fun fallsBackToFirstReplyWhenActiveKeyIsNotInList() {
        val r1 = reply(threadId = 100, postId = 1)
        val r2 = reply(threadId = 100, postId = 2)

        val anchors = sharedTransitionReplyAnchorKeys(
            replies = listOf(r1, r2).map(::MyReplyItem),
            activeReplyKey = "100:999",
        )

        assertEquals(setOf(userReplyDedupKey(r1)), anchors)
    }
}
