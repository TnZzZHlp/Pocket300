package com.yamibo.pocket300.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListFooterTest {
    @Test
    fun showsLoadingStateWhileNextPageIsLoading() {
        assertEquals(
            ListFooterState.LOADING,
            listFooterState(isLoadingMore = true, hasNextPage = true),
        )
        assertEquals(
            ListFooterState.LOADING,
            listFooterState(isLoadingMore = true, hasNextPage = true, hasError = true),
        )
    }

    @Test
    fun showsErrorStateWhenLoadMoreFails() {
        assertEquals(
            ListFooterState.ERROR,
            listFooterState(isLoadingMore = false, hasNextPage = true, hasError = true),
        )
    }

    @Test
    fun showsLoadMoreActionOrEndStateWhenIdle() {
        assertEquals(
            ListFooterState.LOAD_MORE,
            listFooterState(isLoadingMore = false, hasNextPage = true),
        )
        assertEquals(
            ListFooterState.END,
            listFooterState(isLoadingMore = false, hasNextPage = false),
        )
    }

    @Test
    fun prefetchesNextPageBeforeReachingLastItem() {
        assertTrue(
            shouldAutoLoadNextPage(
                isScrollInProgress = true,
                lastScrolledForward = true,
                lastVisibleIndex = 15,
                totalItemsCount = 20,
                prefetchDistance = 4,
            ),
        )
        assertFalse(
            shouldAutoLoadNextPage(
                isScrollInProgress = true,
                lastScrolledForward = true,
                lastVisibleIndex = 14,
                totalItemsCount = 20,
                prefetchDistance = 4,
            ),
        )
    }

    @Test
    fun doesNotPrefetchWhenIdleOrScrollingBackward() {
        assertFalse(
            shouldAutoLoadNextPage(
                isScrollInProgress = false,
                lastScrolledForward = true,
                lastVisibleIndex = 19,
                totalItemsCount = 20,
            ),
        )
        assertFalse(
            shouldAutoLoadNextPage(
                isScrollInProgress = true,
                lastScrolledForward = false,
                lastVisibleIndex = 19,
                totalItemsCount = 20,
            ),
        )
        assertFalse(
            shouldAutoLoadNextPage(
                isScrollInProgress = true,
                lastScrolledForward = true,
                lastVisibleIndex = 0,
                totalItemsCount = 0,
            ),
        )
    }
}
