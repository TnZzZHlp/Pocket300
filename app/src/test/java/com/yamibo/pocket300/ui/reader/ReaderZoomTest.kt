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
}
