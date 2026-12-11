package com.yamibo.pocket300.ui.reader

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagedImageNextPullTest {
    @Test
    fun pullsOnlyAlongTheForwardAxisForEachReadingDirection() {
        val cases = listOf(
            Triple(PagedImageNextPullDirection.LEFT, Offset(-80f, 40f), Offset(-80f, 0f)),
            Triple(PagedImageNextPullDirection.RIGHT, Offset(80f, 40f), Offset(80f, 0f)),
            Triple(PagedImageNextPullDirection.UP, Offset(40f, -80f), Offset(0f, -80f)),
        )
        for ((direction, available, expectedConsumed) in cases) {
            val pull = PagedImageNextPull(direction, thresholdPx = 64f, maxPullPx = 112f)
            val (state, consumed) = pull.onPostScroll(initial, available, isUserInput = true, canTrigger = true)
            assertEquals(direction.name, expectedConsumed, consumed)
            assertEquals(40f, state.pullDistancePx, 0f)
            assertEquals(initial to Offset.Zero, pull.onPostScroll(initial, -available, true, true))
        }
    }

    @Test
    fun appliesLinearResistanceUpToTheTriggerThreshold() {
        val (partial, _) = leftPull.onPostScroll(initial, Offset(-126f, 0f), true, true)
        assertEquals(63f, partial.pullDistancePx, 0f)
        assertFalse(partial.readyToTrigger)

        val (ready, _) = leftPull.onPostScroll(partial, Offset(-2f, 0f), true, true)
        assertEquals(64f, ready.pullDistancePx, 0f)
        assertTrue(ready.readyToTrigger)
    }

    @Test
    fun increasesResistanceOnSuccessiveDragsPastThreshold() {
        val (armed, _) = leftPull.onPostScroll(initial, Offset(-128f, 0f), true, true)
        val drag = Offset(-48f, 0f)
        val (first, _) = leftPull.onPostScroll(armed, drag, true, true)
        val (second, _) = leftPull.onPostScroll(first, drag, true, true)
        val (extreme, _) = leftPull.onPostScroll(second, Offset(-Float.MAX_VALUE, 0f), true, true)

        assertTrue(first.pullDistancePx > 64f)
        assertTrue(second.pullDistancePx > first.pullDistancePx)
        assertTrue(second.pullDistancePx - first.pullDistancePx < first.pullDistancePx - 64f)
        assertTrue(second.pullDistancePx < 112f)
        assertTrue(extreme.pullDistancePx <= 112f)
    }

    @Test
    fun reverseDragKeepsArmedAboveThresholdAndDisarmsBelowThreshold() {
        val ready = PagedImageNextPullState(pullDistancePx = 72f, readyToTrigger = true)
        val (stillReady, consumedSmall) = leftPull.onPreScroll(ready, Offset(4f, 6f), isUserInput = true)
        assertEquals(68f, stillReady.pullDistancePx, 0f)
        assertTrue(stillReady.readyToTrigger)
        assertEquals(Offset(4f, 0f), consumedSmall)

        val (disarmed, consumedThreshold) = leftPull.onPreScroll(stillReady, Offset(10f, 0f), isUserInput = true)
        assertEquals(58f, disarmed.pullDistancePx, 0f)
        assertFalse(disarmed.readyToTrigger)
        assertEquals(Offset(10f, 0f), consumedThreshold)

        val (reset, remainderConsumed) = leftPull.onPreScroll(disarmed, Offset(100f, 0f), isUserInput = true)
        assertEquals(initial, reset)
        assertEquals(Offset(58f, 0f), remainderConsumed)
    }

    @Test
    fun flingMomentumNeitherBuildsNorRetractsPull() {
        val (partial, _) = leftPull.onPostScroll(initial, Offset(-80f, 0f), true, true)
        assertEquals(
            partial to Offset.Zero,
            leftPull.onPostScroll(partial, Offset(-200f, 0f), isUserInput = false, canTrigger = true),
        )
        assertEquals(
            partial to Offset.Zero,
            leftPull.onPreScroll(partial, Offset(200f, 0f), isUserInput = false),
        )
    }

    @Test
    fun readOnlyBoundaryStillPullsWithoutArming() {
        val (state, consumed) = leftPull.onPostScroll(
            initial, Offset(-128f, 0f), isUserInput = true, canTrigger = false,
        )
        assertEquals(64f, state.pullDistancePx, 0f)
        assertEquals(Offset(-128f, 0f), consumed)
        assertFalse(state.readyToTrigger)
        assertFalse(leftPull.shouldTriggerOnRelease(state, canTrigger = false))
    }

    @Test
    fun releaseRequiresAnArmedPullAndAnAvailableTarget() {
        val (ready, _) = leftPull.onPostScroll(initial, Offset(-128f, 0f), true, true)
        assertTrue(leftPull.shouldTriggerOnRelease(ready, canTrigger = true))
        assertFalse(leftPull.shouldTriggerOnRelease(ready, canTrigger = false))
        assertFalse(leftPull.shouldTriggerOnRelease(initial, canTrigger = true))
    }

    private val initial = PagedImageNextPullState()
    private val leftPull = PagedImageNextPull(PagedImageNextPullDirection.LEFT, thresholdPx = 64f, maxPullPx = 112f)
}
