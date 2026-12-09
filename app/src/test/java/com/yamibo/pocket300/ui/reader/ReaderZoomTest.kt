package com.yamibo.pocket300.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderZoomTest {
    @Test
    fun clampsPanningToTheZoomedImageRatherThanTheLetterboxedViewport() {
        val viewport = Size(400f, 600f)
        val image = Size(100f, 600f)

        assertEquals(Offset(0f, -300f), clampReaderZoomOffset(Offset(900f, -900f), 2f, viewport, image))
        assertEquals(Offset(50f, 0f), clampReaderZoomOffset(Offset(900f, 0f), 5f, viewport, image))
    }

    @Test
    fun fitWidthPanLimitMatchesFullWidthFormulaWhenColumnFillsViewport() {
        assertEquals(500f, fitWidthZoomPanLimit(1000f, 1000f, 2f), 0.001f)
    }

    @Test
    fun fitWidthPanLimitIsZeroAtUnitScale() {
        assertEquals(0f, fitWidthZoomPanLimit(1000f, 1000f, 1f), 0.001f)
    }

    @Test
    fun fitWidthPanLimitAllowsOnlyOverflowOfNarrowColumn() {
        assertEquals(100f, fitWidthZoomPanLimit(1000f, 600f, 2f), 0.001f)
        assertEquals(1000f, fitWidthZoomPanLimit(1000f, 600f, 5f), 0.001f)
    }

    @Test
    fun fitWidthPanLimitIsZeroWhileZoomedColumnIsNarrowerThanViewport() {
        assertEquals(0f, fitWidthZoomPanLimit(1000f, 600f, 1.5f), 0.001f)
    }
}
