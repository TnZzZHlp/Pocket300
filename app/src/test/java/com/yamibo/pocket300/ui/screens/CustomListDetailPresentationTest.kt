package com.yamibo.pocket300.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomListDetailPresentationTest {
    @Test
    fun holdsStaticPlaceholderUntilEntranceAnimationFinishesEvenWhenDataIsReady() {
        assertEquals(
            CustomListDetailThreadsPhase.STATIC_PLACEHOLDER,
            customListDetailThreadsPhase(entranceFinished = false, snapshotLoaded = false),
        )
        assertEquals(
            CustomListDetailThreadsPhase.STATIC_PLACEHOLDER,
            customListDetailThreadsPhase(entranceFinished = false, snapshotLoaded = true),
        )
    }

    @Test
    fun showsLoadingSkeletonAfterEntranceFinishesWhenSnapshotIsStillLoading() {
        assertEquals(
            CustomListDetailThreadsPhase.LOADING,
            customListDetailThreadsPhase(entranceFinished = true, snapshotLoaded = false),
        )
    }

    @Test
    fun showsContentOnceEntranceFinishesAndSnapshotIsLoaded() {
        assertEquals(
            CustomListDetailThreadsPhase.CONTENT,
            customListDetailThreadsPhase(entranceFinished = true, snapshotLoaded = true),
        )
    }

    @Test
    fun fadesInFirstContentAfterEitherPlaceholderPhase() {
        assertTrue(
            shouldFadeInCustomListDetailThreads(
                previousPhase = CustomListDetailThreadsPhase.STATIC_PLACEHOLDER,
                phase = CustomListDetailThreadsPhase.CONTENT,
                hasShownThreadsContent = false,
            ),
        )
        assertTrue(
            shouldFadeInCustomListDetailThreads(
                previousPhase = CustomListDetailThreadsPhase.LOADING,
                phase = CustomListDetailThreadsPhase.CONTENT,
                hasShownThreadsContent = false,
            ),
        )
    }

    @Test
    fun skipsFadeInWhenInitiallyShowingContent() {
        assertFalse(
            shouldFadeInCustomListDetailThreads(
                previousPhase = null,
                phase = CustomListDetailThreadsPhase.CONTENT,
                hasShownThreadsContent = false,
            ),
        )
    }

    @Test
    fun skipsFadeInWhenReloadingPreviouslyShownContentOnReturn() {
        assertFalse(
            shouldFadeInCustomListDetailThreads(
                previousPhase = CustomListDetailThreadsPhase.LOADING,
                phase = CustomListDetailThreadsPhase.CONTENT,
                hasShownThreadsContent = true,
            ),
        )
    }
}
