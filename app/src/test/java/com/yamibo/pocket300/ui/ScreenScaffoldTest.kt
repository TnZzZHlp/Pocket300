package com.yamibo.pocket300.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenScaffoldTest {
    @Test
    fun hidesOverlappedTopBarDividerAtCollapseThreshold() {
        assertFalse(
            shouldShowScreenTopBarDivider(
                transparentTopBar = false,
                overlappedFraction = 1f,
                collapsedFraction = 0.99f,
            ),
        )
    }

    @Test
    fun showsOverlappedTopBarDividerBelowCollapseThreshold() {
        assertTrue(
            shouldShowScreenTopBarDivider(
                transparentTopBar = false,
                overlappedFraction = 1f,
                collapsedFraction = 0.98f,
            ),
        )
    }

    @Test
    fun hidesRefreshingIndicatorWhenScreenProvidesItsOwnProgress() {
        assertEquals(
            PullRefreshIndicatorMode.HIDDEN,
            pullRefreshIndicatorMode(isRefreshing = true, showRefreshSpinner = false),
        )
    }

    @Test
    fun keepsDragFeedbackWhenRefreshingSpinnerIsDisabled() {
        assertEquals(
            PullRefreshIndicatorMode.DRAG,
            pullRefreshIndicatorMode(isRefreshing = false, showRefreshSpinner = false),
        )
    }

    @Test
    fun transparentTopBarPreservesBaseRgbChannelsToAvoidBlackFlash() {
        val base = Color(0xFFF5F1EA)

        val transparent = screenTopBarContainerColor(baseColor = base, transparent = true)

        assertEquals(0f, transparent.alpha, 0.0001f)
        assertEquals(base.red, transparent.red, 0.0001f)
        assertEquals(base.green, transparent.green, 0.0001f)
        assertEquals(base.blue, transparent.blue, 0.0001f)
    }

    @Test
    fun lerpFromTransparentToOpaqueDoesNotDarkenRgb() {
        val base = Color(0xFFF5F1EA)
        val transparent = screenTopBarContainerColor(baseColor = base, transparent = true)
        val opaque = screenTopBarContainerColor(baseColor = base, transparent = false)

        val midpoint = lerp(transparent, opaque, 0.5f)

        assertEquals(0.5f, midpoint.alpha, 0.01f)
        assertEquals(base.red, midpoint.red, 0.01f)
        assertEquals(base.green, midpoint.green, 0.01f)
        assertEquals(base.blue, midpoint.blue, 0.01f)
    }

    @Test
    fun opaqueTopBarReturnsBaseColorUnchanged() {
        val base = Color(0xFFFAF8F3)

        assertEquals(base, screenTopBarContainerColor(baseColor = base, transparent = false))
    }
}
