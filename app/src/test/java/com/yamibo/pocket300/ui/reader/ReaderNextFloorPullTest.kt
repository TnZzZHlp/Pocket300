package com.yamibo.pocket300.ui.reader

import androidx.compose.ui.geometry.Offset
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
    fun requiresPullDistancePastThresholdBeforeTriggeringOnRelease() {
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
            availableDeltaY = -60f,
            isUserInput = true,
            enabled = true,
            thresholdPx = 64f,
            maxPullPx = 112f,
            resistance = 0.5f,
        )
        state = ready
        assertEquals(70f, state.pullDistancePx, 0.01f)
        assertTrue(state.readyToTrigger)
        assertTrue(shouldTriggerReaderNextFloorOnRelease(state, enabled = true))
        assertFalse(shouldTriggerReaderNextFloorOnRelease(state, enabled = false))
    }

    @Test
    fun clampsPullDistanceAndCancelsWhenUserDragsBackDown() {
        val (clamped, _) = updateReaderNextFloorPullOnPostScroll(
            state = ReaderNextFloorPullState(),
            availableDeltaY = -500f,
            isUserInput = true,
            enabled = true,
            thresholdPx = 64f,
            maxPullPx = 112f,
            resistance = 0.5f,
        )
        assertEquals(112f, clamped.pullDistancePx, 0.01f)
        assertTrue(clamped.readyToTrigger)

        val (pulledBack, consumedBack) = updateReaderNextFloorPullOnPreScroll(
            state = clamped,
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

    @Test
    fun usesVerticalDeltaForForwardVerticalList() {
        assertEquals(-12f, readerNextFloorPullAxisDelta(Offset(5f, -12f), horizontal = false, reverse = false), 0.001f)
    }

    @Test
    fun negatesVerticalDeltaForReversedVerticalList() {
        assertEquals(12f, readerNextFloorPullAxisDelta(Offset(5f, -12f), horizontal = false, reverse = true), 0.001f)
    }

    @Test
    fun usesHorizontalDeltaForLeftToRightRowSoDraggingLeftPastTheEndPulls() {
        assertEquals(-30f, readerNextFloorPullAxisDelta(Offset(-30f, 7f), horizontal = true, reverse = false), 0.001f)
    }

    @Test
    fun negatesHorizontalDeltaForRightToLeftRowSoDraggingRightPastTheEndPulls() {
        assertEquals(-30f, readerNextFloorPullAxisDelta(Offset(30f, 7f), horizontal = true, reverse = true), 0.001f)
    }

    @Test
    fun ignoresHorizontalComponentForVerticalList() {
        assertEquals(0f, readerNextFloorPullAxisDelta(Offset(40f, 0f), horizontal = false, reverse = false), 0.001f)
        assertEquals(0f, readerNextFloorPullAxisDelta(Offset(40f, 0f), horizontal = false, reverse = true), 0.001f)
    }

    @Test
    fun ignoresVerticalComponentForHorizontalRow() {
        assertEquals(0f, readerNextFloorPullAxisDelta(Offset(0f, -40f), horizontal = true, reverse = false), 0.001f)
        assertEquals(0f, readerNextFloorPullAxisDelta(Offset(0f, -40f), horizontal = true, reverse = true), 0.001f)
    }

    @Test
    fun mapsConsumedAmountToVerticalOffsetForForwardVerticalList() {
        assertEquals(Offset(0f, -12f), readerNextFloorPullAxisOffset(-12f, horizontal = false, reverse = false))
    }

    @Test
    fun mapsConsumedAmountToNegatedVerticalOffsetForReversedVerticalList() {
        assertEquals(Offset(0f, -12f), readerNextFloorPullAxisOffset(12f, horizontal = false, reverse = true))
    }

    @Test
    fun mapsConsumedAmountToHorizontalOffsetForLeftToRightRow() {
        assertEquals(Offset(-30f, 0f), readerNextFloorPullAxisOffset(-30f, horizontal = true, reverse = false))
    }

    @Test
    fun mapsConsumedAmountToNegatedHorizontalOffsetForRightToLeftRow() {
        assertEquals(Offset(30f, 0f), readerNextFloorPullAxisOffset(-30f, horizontal = true, reverse = true))
    }

    @Test
    fun mapsZeroConsumedAmountToZeroOffset() {
        assertEquals(Offset.Zero, readerNextFloorPullAxisOffset(0f, horizontal = false, reverse = false))
        assertEquals(Offset.Zero, readerNextFloorPullAxisOffset(0f, horizontal = false, reverse = true))
        assertEquals(Offset.Zero, readerNextFloorPullAxisOffset(0f, horizontal = true, reverse = false))
        assertEquals(Offset.Zero, readerNextFloorPullAxisOffset(0f, horizontal = true, reverse = true))
    }

    @Test
    fun axisOffsetInvertsAxisDeltaForOnAxisOffsets() {
        val cases = listOf(
            Triple(Offset(0f, -12f), false, false),
            Triple(Offset(0f, -12f), false, true),
            Triple(Offset(0f, 12f), false, false),
            Triple(Offset(0f, 12f), false, true),
            Triple(Offset(-30f, 0f), true, false),
            Triple(Offset(-30f, 0f), true, true),
            Triple(Offset(30f, 0f), true, false),
            Triple(Offset(30f, 0f), true, true),
        )
        for ((offset, horizontal, reverse) in cases) {
            assertEquals(
                "offset $offset, horizontal $horizontal, reverse $reverse",
                offset,
                readerNextFloorPullAxisOffset(
                    readerNextFloorPullAxisDelta(offset, horizontal, reverse),
                    horizontal,
                    reverse,
                ),
            )
        }
    }

    @Test
    fun keepsFooterArrowPointingDownForVerticalList() {
        assertEquals(0f, nextFloorFooterArrowRotation(horizontal = false, reverse = false), 0.001f)
        assertEquals(0f, nextFloorFooterArrowRotation(horizontal = false, reverse = true), 0.001f)
    }

    @Test
    fun rotatesFooterArrowToPointRightForLeftToRightRow() {
        assertEquals(-90f, nextFloorFooterArrowRotation(horizontal = true, reverse = false), 0.001f)
    }

    @Test
    fun rotatesFooterArrowToPointLeftForRightToLeftRow() {
        assertEquals(90f, nextFloorFooterArrowRotation(horizontal = true, reverse = true), 0.001f)
    }
}
