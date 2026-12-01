package com.yamibo.pocket300.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomListDetailTopBarTest {
    @Test
    fun keepsTopBarTransparentDuringInitialLoadingToAvoidOpeningFlash() {
        assertTrue(
            shouldUseTransparentBookshelfDetailTopBar(
                loading = true,
                hasList = false,
                selectionMode = false,
                hasTopBanner = false,
                isHeaderVisible = true,
            ),
        )
    }

    @Test
    fun usesOpaqueTopBarWhenNotFoundOrScrolledOrBannerVisible() {
        assertFalse(
            shouldUseTransparentBookshelfDetailTopBar(
                loading = false,
                hasList = false,
                selectionMode = false,
                hasTopBanner = false,
                isHeaderVisible = true,
            ),
        )
        assertFalse(
            shouldUseTransparentBookshelfDetailTopBar(
                loading = false,
                hasList = true,
                selectionMode = false,
                hasTopBanner = false,
                isHeaderVisible = false,
            ),
        )
        assertFalse(
            shouldUseTransparentBookshelfDetailTopBar(
                loading = false,
                hasList = true,
                selectionMode = true,
                hasTopBanner = false,
                isHeaderVisible = true,
            ),
        )
        assertFalse(
            shouldUseTransparentBookshelfDetailTopBar(
                loading = false,
                hasList = true,
                selectionMode = false,
                hasTopBanner = true,
                isHeaderVisible = true,
            ),
        )
    }
}
