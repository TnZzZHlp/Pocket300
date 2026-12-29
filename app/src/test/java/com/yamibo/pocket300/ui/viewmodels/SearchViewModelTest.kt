package com.yamibo.pocket300.ui.viewmodels

import com.yamibo.pocket300.api.YamiboSearchAuthor
import com.yamibo.pocket300.api.YamiboSearchForum
import com.yamibo.pocket300.api.YamiboSearchThread
import com.yamibo.pocket300.api.YamiboThreadSearchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchViewModelTest {
    @Test
    fun mergesSearchPagesInOrderKeepingFirstThreadForEachId() {
        val first = YamiboSearchThread(
            author = YamiboSearchAuthor(null, 1, "Author"),
            createdAtText = "2026-01-01",
            excerpt = null,
            forum = YamiboSearchForum(1, "Forum", ""),
            id = 3,
            imageUrls = emptyList(),
            replyCount = 1,
            subject = "First",
            viewCount = 10,
            webUrl = "",
        )
        val second = first.copy(id = 1, subject = "Second")
        val third = first.copy(id = 2, subject = "Third")
        val existing = listOf(first, second, first.copy(subject = "Duplicate"))
        val incoming = listOf(second.copy(subject = "Overlap"), third, third.copy(subject = "Duplicate"))

        assertEquals(listOf(first, second, third), mergeSearchThreadPages(existing, incoming))
    }

    @Test
    fun rejectsBlankSearchQueries() {
        assertEquals(
            SearchQueryError.EMPTY,
            validateSearchQuery("   ", YamiboThreadSearchType.TITLE),
        )
    }

    @Test
    fun rejectsInvalidUserIds() {
        assertEquals(
            SearchQueryError.INVALID_USER_ID,
            validateSearchQuery("0", YamiboThreadSearchType.USER_ID),
        )
        assertEquals(
            SearchQueryError.INVALID_USER_ID,
            validateSearchQuery("not-a-number", YamiboThreadSearchType.USER_ID),
        )
    }

    @Test
    fun acceptsTextAndPositiveUserIdQueries() {
        assertNull(validateSearchQuery("  百合  ", YamiboThreadSearchType.KEYWORD))
        assertNull(validateSearchQuery("300", YamiboThreadSearchType.USER_ID))
    }
}
