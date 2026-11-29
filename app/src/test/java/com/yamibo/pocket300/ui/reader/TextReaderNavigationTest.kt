package com.yamibo.pocket300.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class TextReaderNavigationTest {
    @Test
    fun scrollsAtEdgesAndTogglesInTheCenter() {
        assertEquals(TextReaderTapAction.SCROLL_UP, tap(50f, 10f))
        assertEquals(TextReaderTapAction.SCROLL_UP, tap(10f, 100f))
        assertEquals(TextReaderTapAction.TOGGLE_CONTROLS, tap(50f, 100f))
        assertEquals(TextReaderTapAction.SCROLL_DOWN, tap(90f, 100f))
        assertEquals(TextReaderTapAction.SCROLL_DOWN, tap(50f, 190f))
    }

    @Test
    fun disabledTapNavigationTogglesControlsAtTheEdges() {
        assertEquals(TextReaderTapAction.TOGGLE_CONTROLS, tap(90f, 190f, enabled = false))
    }

    @Test
    fun ignoresTapsOutsideTheViewport() {
        assertEquals(TextReaderTapAction.NONE, tap(120f, 100f))
    }

    private fun tap(x: Float, y: Float, enabled: Boolean = true) = textReaderTapAction(x, y, 100f, 200f, enabled)
}
