package com.yamibo.pocket300.ui

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCascadeRetryStateTest {
    @Test
    fun changesOnlyInvalidateObserversOfTheAffectedImage() {
        val state = ImageCascadeRetryState()
        val observer = SnapshotStateObserver { it() }
        val invalidated = mutableSetOf<Int>()
        observer.start()
        try {
            for (index in 1..2) {
                observer.observeReads(index, { invalidated.add(it) }) {
                    state.retryCount(index)
                    state.isFailed(index)
                }
            }
            Snapshot.withMutableSnapshot { state.markFailed(2) }
            assertEquals(setOf(2), invalidated)

            invalidated.clear()
            Snapshot.withMutableSnapshot { state.retryFrom(2) }
            assertEquals(setOf(2), invalidated)
        } finally {
            observer.stop()
        }
    }

    @Test
    fun retriesClickedImageAndLaterFailuresInOrder() {
        val state = ImageCascadeRetryState()
        listOf(5, 1, 3, 2).forEach(state::markFailed)

        assertEquals(listOf(2, 3, 5), state.retryFrom(2))
        assertEquals(0, state.retryCount(1))
        assertTrue(state.isFailed(1))
        for (index in listOf(2, 3, 5)) {
            assertEquals(1, state.retryCount(index))
            assertFalse(state.isFailed(index))
        }
    }

    @Test
    fun skipsLaterImagesThatAreNotCurrentlyFailed() {
        val state = ImageCascadeRetryState()
        state.markFailed(2)
        state.markLoaded(2)
        state.markFailed(3)
        state.markLoading(3)

        assertEquals(listOf(0), state.retryFrom(0))
        assertEquals(listOf(0, 0, 0), (1..3).map(state::retryCount))
    }

    @Test
    fun canRetryImagesThatFailAgain() {
        val state = ImageCascadeRetryState()
        state.markFailed(2)
        assertEquals(listOf(2), state.retryFrom(2))
        state.markFailed(2)
        assertEquals(listOf(2), state.retryFrom(2))
        state.markFailed(2)
        state.markFailed(1)

        assertEquals(listOf(1, 2), state.retryFrom(1))
        assertEquals(3, state.retryCount(2))
    }

    @Test
    fun excludesClearedImagesFromLaterCascades() {
        val state = ImageCascadeRetryState()
        state.markFailed(3)
        state.retryFrom(3)
        state.markFailed(3)
        state.clear(3)

        assertEquals(listOf(1), state.retryFrom(1))
        assertEquals(1, state.retryCount(3))
        assertFalse(state.isFailed(3))
    }
}
