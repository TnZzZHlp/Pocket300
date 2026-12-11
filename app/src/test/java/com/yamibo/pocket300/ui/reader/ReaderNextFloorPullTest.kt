package com.yamibo.pocket300.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderNextFloorPullTest {
    @Test
    fun ignoresFlingMomentumAndDisabledStateWhenPullingAtBottom() {
        val initial = ReaderNextFloorPullState()

        val (afterFling, flingConsumed) = updateReaderNextFloorPullOnPostScroll(
            state = initial,
            availableDeltaY = -120f,
            isUserInput = false,
            enabled = true,
            thresholdPx = 64f,
            maxPullPx = 112f,
        )
        assertEquals(0f, afterFling.pullDistancePx, 0f)
        assertFalse(afterFling.readyToTrigger)
        assertEquals(0f, flingConsumed, 0f)

        val (afterDisabled, disabledConsumed) = updateReaderNextFloorPullOnPostScroll(
            state = initial,
            availableDeltaY = -120f,
            isUserInput = true,
            enabled = false,
            thresholdPx = 64f,
            maxPullPx = 112f,
        )
        assertEquals(0f, afterDisabled.pullDistancePx, 0f)
        assertFalse(afterDisabled.readyToTrigger)
        assertEquals(0f, disabledConsumed, 0f)
    }

    @Test
    fun requiresReachingThresholdBeforeTriggeringOnRelease() {
        var state = ReaderNextFloorPullState()

        val (partial, consumed1) = updateReaderNextFloorPullOnPostScroll(
            state = state,
            availableDeltaY = -80f,
            isUserInput = true,
            enabled = true,
            thresholdPx = 64f,
            maxPullPx = 112f,
            resistance = 0.5f,
        )
        state = partial
        assertEquals(40f, state.pullDistancePx, 0.01f)
        assertEquals(-80f, consumed1, 0f)
        assertFalse(state.readyToTrigger)
        assertFalse(shouldTriggerReaderNextFloorOnRelease(state, enabled = true))

        val (ready, _) = updateReaderNextFloorPullOnPostScroll(
            state = state,
            availableDeltaY = -48f,
            isUserInput = true,
            enabled = true,
            thresholdPx = 64f,
            maxPullPx = 112f,
            resistance = 0.5f,
        )
        state = ready
        assertEquals(64f, state.pullDistancePx, 0f)
        assertTrue(state.readyToTrigger)
        assertTrue(shouldTriggerReaderNextFloorOnRelease(state, enabled = true))
        assertFalse(shouldTriggerReaderNextFloorOnRelease(state, enabled = false))
    }

    @Test
    fun increasesResistanceOnSuccessiveDragsPastThreshold() {
        fun drag(state: ReaderNextFloorPullState, deltaY: Float) = updateReaderNextFloorPullOnPostScroll(
            state = state,
            availableDeltaY = deltaY,
            isUserInput = true,
            enabled = true,
            thresholdPx = 64f,
            maxPullPx = 112f,
        ).first

        val first = drag(ReaderNextFloorPullState(), -176f)
        val second = drag(first, -48f)
        val extreme = drag(second, -Float.MAX_VALUE)

        assertTrue(first.pullDistancePx > 64f)
        assertTrue(second.pullDistancePx > first.pullDistancePx)
        assertTrue(second.pullDistancePx - first.pullDistancePx < first.pullDistancePx - 64f)
        assertTrue(second.pullDistancePx < 112f)
        assertTrue(extreme.pullDistancePx <= 112f)
    }

    @Test
    fun cancelsWhenUserDragsBackDown() {
        val (pulledBack, consumedBack) = updateReaderNextFloorPullOnPreScroll(
            state = ReaderNextFloorPullState(pullDistancePx = 112f, readyToTrigger = true),
            availableDeltaY = 60f,
            thresholdPx = 64f,
        )
        assertEquals(52f, pulledBack.pullDistancePx, 0.01f)
        assertEquals(60f, consumedBack, 0.01f)
        assertFalse(pulledBack.readyToTrigger)

        val (releasedAll, consumedRemainder) = updateReaderNextFloorPullOnPreScroll(
            state = pulledBack,
            availableDeltaY = 100f,
            thresholdPx = 64f,
        )
        assertEquals(0f, releasedAll.pullDistancePx, 0.01f)
        assertEquals(52f, consumedRemainder, 0.01f)
        assertFalse(releasedAll.readyToTrigger)
    }
}
