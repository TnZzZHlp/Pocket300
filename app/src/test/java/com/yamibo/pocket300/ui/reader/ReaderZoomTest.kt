package com.yamibo.pocket300.ui.reader

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderZoomTest {
    @Test
    fun isZoomedOnlyInvalidatesWhenCrossingMinimumScale() {
        val zoom = ReaderZoom()
        fun pinch(factor: Float) = zoom.transformFitScreen(
            IntSize(400, 600), Size.Unspecified, Offset.Zero, factor, Offset.Zero,
        )

        assertFalse(zoom.isZoomed)
        pinch(2f)
        val observer = SnapshotStateObserver { it() }
        var invalidations = 0
        observer.start()
        try {
            observer.observeReads(zoom, { invalidations++ }) { assertTrue(zoom.isZoomed) }
            Snapshot.withMutableSnapshot { pinch(0.75f) }
            assertEquals(0, invalidations)
            Snapshot.withMutableSnapshot { pinch(0.5f) }
            assertEquals(1, invalidations)
            assertFalse(zoom.isZoomed)
        } finally {
            observer.stop()
        }
    }

    @Test
    fun clampsPanningToTheZoomedImageRatherThanTheLetterboxedViewport() {
        val viewport = Size(400f, 600f)
        val image = Size(100f, 600f)

        assertEquals(Offset(0f, -300f), clampReaderZoomOffset(Offset(900f, -900f), 2f, viewport, image))
        assertEquals(Offset(50f, 0f), clampReaderZoomOffset(Offset(900f, 0f), 5f, viewport, image))
    }
}
