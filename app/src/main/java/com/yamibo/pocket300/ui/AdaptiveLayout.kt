package com.yamibo.pocket300.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import kotlin.math.floor

internal enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED }

internal enum class AppNavigationLayout { BOTTOM_BAR, NAVIGATION_RAIL }

private val MediumWidthBreakpoint = 600.dp
private val ExpandedWidthBreakpoint = 840.dp

/** Max width of a centered list/card column on wide screens. */
internal val ListMaxContentWidth: Dp = 840.dp

/** The phone width that the bookshelf's preferred column count is tuned for. */
internal val BookshelfReferenceWidth: Dp = 400.dp

/** Width reserved at the start of top-level tab screens for the navigation rail; 0 elsewhere. */
internal val LocalNavigationRailPadding = compositionLocalOf { 0.dp }

internal fun windowWidthClassFor(width: Dp): WindowWidthClass = when {
    !width.isSpecified || width < MediumWidthBreakpoint -> WindowWidthClass.COMPACT
    width < ExpandedWidthBreakpoint -> WindowWidthClass.MEDIUM
    else -> WindowWidthClass.EXPANDED
}

internal fun appNavigationLayoutFor(widthClass: WindowWidthClass): AppNavigationLayout =
    if (widthClass == WindowWidthClass.COMPACT) {
        AppNavigationLayout.BOTTOM_BAR
    } else {
        AppNavigationLayout.NAVIGATION_RAIL
    }

internal fun centeredContentInset(
    containerWidth: Dp,
    maxContentWidth: Dp = ListMaxContentWidth,
): Dp {
    if (!containerWidth.isSpecified || containerWidth == Dp.Infinity || containerWidth <= maxContentWidth) {
        return 0.dp
    }
    return (containerWidth - maxContentWidth) / 2
}

internal fun PaddingValues.plusHorizontal(inset: Dp): PaddingValues {
    if (inset == 0.dp) return this
    val base = this
    return object : PaddingValues {
        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
            base.calculateLeftPadding(layoutDirection) + inset

        override fun calculateTopPadding(): Dp = base.calculateTopPadding()

        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
            base.calculateRightPadding(layoutDirection) + inset

        override fun calculateBottomPadding(): Dp = base.calculateBottomPadding()
    }
}

internal fun adaptiveBookshelfColumns(preferredColumns: Int, containerWidth: Dp): Int {
    val preferred = preferredColumns.coerceAtLeast(1)
    if (!containerWidth.isSpecified || containerWidth < MediumWidthBreakpoint) return preferred
    val scaled = floor(containerWidth.value * preferred / BookshelfReferenceWidth.value).toInt()
    return maxOf(preferred, scaled)
}

/**
 * Horizontal inset (per side) that keeps a full-width list's content column at most
 * [maxContentWidth] wide and centered. The list itself keeps spanning, and scrolling across,
 * the whole screen. Screen lists fill the window minus the navigation rail on tab screens.
 */
@Composable
internal fun centeredListInset(maxContentWidth: Dp = ListMaxContentWidth): Dp {
    val windowWidth = LocalWindowInfo.current.containerDpSize.width
    val railPadding = LocalNavigationRailPadding.current
    return centeredContentInset(windowWidth - railPadding, maxContentWidth)
}
