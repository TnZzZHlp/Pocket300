package com.yamibo.pocket300.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorDraftStoreTest {
    @Test
    fun encodesAndDecodesReplyDraftRoundTrip() {
        val original = PersistedReplyDraft(
            text = "写了一半的回复",
            previews = mapOf(12 to "https://example.com/12.jpg"),
            quotePostId = 999,
            quotePostNumber = 5,
            quoteAuthorName = "Alice",
            quoteIsOriginalPost = false,
            updatedAtMillis = 123456L,
        )
        val decoded = requireNotNull(decodeReplyDraft(encodeReplyDraft(original)))
        assertEquals(original, decoded)
    }

    @Test
    fun encodesAndDecodesNewThreadDraftRoundTrip() {
        val original = PersistedNewThreadDraft(
            subject = "草稿标题",
            typeId = 7,
            text = "草稿正文",
            previews = mapOf(88 to "https://example.com/88.png"),
            updatedAtMillis = 654321L,
        )
        val decoded = requireNotNull(decodeNewThreadDraft(encodeNewThreadDraft(original)))
        assertEquals(original, decoded)
        assertNull(decodeNewThreadDraft("{}"))
    }

    @Test
    fun selectKeysToEvictDropsOldestEntriesFirst() {
        val evicted = selectKeysToEvict(
            entries = listOf("a" to 300L, "b" to 100L, "c" to 200L, "d" to 400L),
            maxEntries = 2,
        )
        assertEquals(listOf("b", "c"), evicted)
    }
}
