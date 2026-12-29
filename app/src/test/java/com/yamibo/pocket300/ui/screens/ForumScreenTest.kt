package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.api.YamiboThread
import com.yamibo.pocket300.api.YamiboThreadAuthor
import com.yamibo.pocket300.api.YamiboThreadType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumScreenTest {
    @Test
    fun hidesTypeFilterBarWithoutThreadTypes() {
        assertFalse(shouldShowForumTypeFilterBar(emptyList()))
    }

    @Test
    fun showsTypeFilterBarWithThreadTypes() {
        assertTrue(shouldShowForumTypeFilterBar(listOf(YamiboThreadType(id = 1, name = "Discussion"))))
    }

    @Test
    fun stickyThreadsAccordionIsCollapsedByDefault() {
        assertFalse(STICKY_THREADS_INITIAL_EXPANDED)
    }

    @Test
    fun identifiesThreadsWithPositiveStickyLevel() {
        assertFalse(isStickyThread(0))
        assertTrue(isStickyThread(1))
        assertTrue(isStickyThread(3))
    }

    @Test
    fun draftOwnerRequiresMatchingUidOrTheExactConfirmedCookieScope() {
        assertTrue(isNewThreadDraftOwnerConfirmed(17, "uid_17", "auth_old"))
        assertTrue(isNewThreadDraftOwnerConfirmed(17, "auth_old", "auth_old"))
        assertFalse(isNewThreadDraftOwnerConfirmed(17, "uid_42", "auth_old"))
        assertFalse(isNewThreadDraftOwnerConfirmed(17, "auth_new", "auth_old"))
        assertFalse(isNewThreadDraftOwnerConfirmed(17, "auth_new", null))
        assertFalse(isNewThreadDraftOwnerConfirmed(0, "auth_old", "auth_old"))
    }

    @Test
    fun mergeForumThreadsKeepsFirstOccurrenceAndPageOrderAcrossStickyAndRegularThreads() {
        val sticky = YamiboThread(YamiboThreadAuthor("author"), "", 3, 0, 1, "sticky", null)
        val regular = sticky.copy(id = 1, stickyLevel = 0, subject = "regular")
        val next = regular.copy(id = 2, subject = "next")

        val firstPage = listOf(sticky, regular)
        assertSame(firstPage, mergeForumThreads(emptyList(), firstPage))
        assertEquals(firstPage, mergeForumThreads(emptyList(), firstPage + sticky.copy(stickyLevel = 0)))

        val merged = mergeForumThreads(
            previous = firstPage,
            next = listOf(sticky.copy(stickyLevel = 0), next, regular.copy(replyCount = 9), next),
        )

        assertEquals(listOf(sticky, regular, next), merged)
    }

    @Test
    fun togglesCollapsedCategoryWithoutAffectingOtherCategories() {
        val collapsed = toggleCollapsedCategory(setOf(10), 20)
        assertEquals(setOf(10, 20), collapsed)

        val reopened = toggleCollapsedCategory(collapsed, 10)
        assertEquals(setOf(20), reopened)
    }
}
