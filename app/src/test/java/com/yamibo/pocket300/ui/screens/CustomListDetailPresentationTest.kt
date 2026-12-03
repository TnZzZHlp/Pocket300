package com.yamibo.pocket300.ui.screens

import org.junit.Assert.assertEquals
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
}
