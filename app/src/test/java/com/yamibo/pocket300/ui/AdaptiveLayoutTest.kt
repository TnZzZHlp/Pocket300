package com.yamibo.pocket300.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveLayoutTest {
    // region windowWidthClassFor

    @Test
    fun classifiesPhoneWidthAsCompact() {
        assertEquals(WindowWidthClass.COMPACT, windowWidthClassFor(411.dp))
    }

    @Test
    fun classifiesWidthJustBelowMediumBreakpointAsCompact() {
        assertEquals(WindowWidthClass.COMPACT, windowWidthClassFor(599.9.dp))
    }

    @Test
    fun classifiesExactMediumBreakpointAsMedium() {
        assertEquals(WindowWidthClass.MEDIUM, windowWidthClassFor(600.dp))
    }

    @Test
    fun classifiesWidthBetweenBreakpointsAsMedium() {
        assertEquals(WindowWidthClass.MEDIUM, windowWidthClassFor(720.dp))
    }

    @Test
    fun classifiesWidthJustBelowExpandedBreakpointAsMedium() {
        assertEquals(WindowWidthClass.MEDIUM, windowWidthClassFor(839.9.dp))
    }

    @Test
    fun classifiesExactExpandedBreakpointAsExpanded() {
        assertEquals(WindowWidthClass.EXPANDED, windowWidthClassFor(840.dp))
    }

    @Test
    fun classifiesTabletLandscapeWidthAsExpanded() {
        assertEquals(WindowWidthClass.EXPANDED, windowWidthClassFor(1280.dp))
    }

    @Test
    fun treatsUnspecifiedWidthAsCompact() {
        assertEquals(WindowWidthClass.COMPACT, windowWidthClassFor(Dp.Unspecified))
    }

    @Test
    fun treatsZeroWidthAsCompact() {
        assertEquals(WindowWidthClass.COMPACT, windowWidthClassFor(0.dp))
    }

    @Test
    fun treatsNegativeWidthAsCompact() {
        assertEquals(WindowWidthClass.COMPACT, windowWidthClassFor((-100).dp))
    }

    // endregion

    // region appNavigationLayoutFor

    @Test
    fun usesBottomBarOnCompactWidth() {
        assertEquals(
            AppNavigationLayout.BOTTOM_BAR,
            appNavigationLayoutFor(WindowWidthClass.COMPACT),
        )
    }

    @Test
    fun usesNavigationRailOnMediumWidth() {
        assertEquals(
            AppNavigationLayout.NAVIGATION_RAIL,
            appNavigationLayoutFor(WindowWidthClass.MEDIUM),
        )
    }

    @Test
    fun usesNavigationRailOnExpandedWidth() {
        assertEquals(
            AppNavigationLayout.NAVIGATION_RAIL,
            appNavigationLayoutFor(WindowWidthClass.EXPANDED),
        )
    }

    // endregion

    // region centeredContentInset

    @Test
    fun listMaxContentWidthIs840Dp() {
        assertEquals(840.dp, ListMaxContentWidth)
    }

    @Test
    fun centersContentWhenContainerIsWiderThanMaxWidth() {
        assertEquals(80f, centeredContentInset(1000.dp, 840.dp).value, 0.001f)
    }

    @Test
    fun usesListMaxContentWidthByDefault() {
        assertEquals(80f, centeredContentInset(1000.dp).value, 0.001f)
    }

    @Test
    fun addsNoInsetWhenContainerEqualsMaxWidth() {
        assertEquals(0f, centeredContentInset(840.dp, 840.dp).value, 0.001f)
    }

    @Test
    fun addsNoInsetWhenContainerIsNarrowerThanMaxWidth() {
        assertEquals(0f, centeredContentInset(400.dp).value, 0.001f)
    }

    @Test
    fun honorsCustomMaxContentWidth() {
        assertEquals(420f, centeredContentInset(1440.dp, 600.dp).value, 0.001f)
    }

    @Test
    fun addsNoInsetForUnspecifiedContainerWidth() {
        assertEquals(0f, centeredContentInset(Dp.Unspecified).value, 0.001f)
    }

    // endregion

    // region plusHorizontal

    @Test
    fun addsInsetToBothHorizontalSidesInLtr() {
        val padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp).plusHorizontal(100.dp)

        assertEquals(116.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(116.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
    }

    @Test
    fun addsInsetToBothHorizontalSidesInRtl() {
        val padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp).plusHorizontal(100.dp)

        assertEquals(116.dp, padding.calculateLeftPadding(LayoutDirection.Rtl))
        assertEquals(116.dp, padding.calculateRightPadding(LayoutDirection.Rtl))
    }

    @Test
    fun preservesAsymmetricHorizontalPaddingInLtr() {
        val padding = PaddingValues(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 24.dp)
            .plusHorizontal(100.dp)

        assertEquals(104.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(112.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
    }

    @Test
    fun preservesAsymmetricHorizontalPaddingInRtl() {
        val padding = PaddingValues(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 24.dp)
            .plusHorizontal(100.dp)

        assertEquals(112.dp, padding.calculateLeftPadding(LayoutDirection.Rtl))
        assertEquals(104.dp, padding.calculateRightPadding(LayoutDirection.Rtl))
    }

    @Test
    fun leavesVerticalPaddingUnchangedWhenAddingHorizontalInset() {
        val padding = PaddingValues(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 24.dp)
            .plusHorizontal(100.dp)

        assertEquals(8.dp, padding.calculateTopPadding())
        assertEquals(24.dp, padding.calculateBottomPadding())
    }

    @Test
    fun zeroInsetLeavesPaddingUnchanged() {
        val original = PaddingValues(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 24.dp)
        val padding = original.plusHorizontal(0.dp)

        for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            assertEquals(
                original.calculateLeftPadding(direction),
                padding.calculateLeftPadding(direction),
            )
            assertEquals(
                original.calculateRightPadding(direction),
                padding.calculateRightPadding(direction),
            )
        }
        assertEquals(8.dp, padding.calculateTopPadding())
        assertEquals(24.dp, padding.calculateBottomPadding())
    }

    @Test
    fun composesWithBottomBarPadding() {
        val padding = PaddingValues(bottom = 24.dp)
            .withBottomBarPadding(80.dp)
            .plusHorizontal(50.dp)

        assertEquals(80.dp, padding.calculateBottomPadding())
        assertEquals(50.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(50.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
    }

    // endregion

    // region adaptiveBookshelfColumns

    @Test
    fun bookshelfReferenceWidthIs400Dp() {
        assertEquals(400.dp, BookshelfReferenceWidth)
    }

    @Test
    fun keepsPreferredColumnsOnPhoneWidth() {
        assertEquals(3, adaptiveBookshelfColumns(preferredColumns = 3, containerWidth = 411.dp))
    }

    @Test
    fun keepsPreferredColumnsJustBelowMediumBreakpoint() {
        assertEquals(3, adaptiveBookshelfColumns(preferredColumns = 3, containerWidth = 599.dp))
    }

    @Test
    fun addsColumnsAtMediumBreakpoint() {
        assertEquals(4, adaptiveBookshelfColumns(preferredColumns = 3, containerWidth = 600.dp))
    }

    @Test
    fun scalesColumnsProportionallyOnWideScreen() {
        assertEquals(9, adaptiveBookshelfColumns(preferredColumns = 3, containerWidth = 1200.dp))
    }

    @Test
    fun floorsScaledColumnCount() {
        assertEquals(7, adaptiveBookshelfColumns(preferredColumns = 4, containerWidth = 700.dp))
    }

    @Test
    fun scalesSingleColumnPreferenceOnExpandedWidth() {
        assertEquals(2, adaptiveBookshelfColumns(preferredColumns = 1, containerWidth = 840.dp))
        assertEquals(3, adaptiveBookshelfColumns(preferredColumns = 1, containerWidth = 1280.dp))
    }

    @Test
    fun neverReturnsFewerThanPreferredColumnsOnWideScreen() {
        // floor(600 * 1 / 400) = 1, which must not drop below the preference.
        assertEquals(1, adaptiveBookshelfColumns(preferredColumns = 1, containerWidth = 600.dp))
    }

    @Test
    fun coercesZeroPreferredColumnsToOne() {
        assertEquals(1, adaptiveBookshelfColumns(preferredColumns = 0, containerWidth = 300.dp))
    }

    @Test
    fun coercesNegativePreferredColumnsToOneBeforeScaling() {
        assertEquals(2, adaptiveBookshelfColumns(preferredColumns = -2, containerWidth = 800.dp))
    }

    @Test
    fun keepsPreferredColumnsForUnspecifiedWidth() {
        assertEquals(3, adaptiveBookshelfColumns(preferredColumns = 3, containerWidth = Dp.Unspecified))
    }

    @Test
    fun keepsPreferredColumnsForNegativeWidth() {
        assertEquals(3, adaptiveBookshelfColumns(preferredColumns = 3, containerWidth = (-50).dp))
    }

    // endregion
}
