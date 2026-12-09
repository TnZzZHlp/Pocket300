package com.yamibo.pocket300.ui.reader

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

/** Max width of the image column in webtoon mode and fit-width scale on wide windows. */
internal val ImageReaderMaxContentWidth: Dp = 840.dp

private val ImageSpreadMinWidth = 600.dp

/**
 * Two-page spreads are shown for horizontally paged, fit-to-screen reading in a wide landscape
 * window. Fit-width pages and vertical modes keep one page per screen.
 */
internal fun shouldUseImageSpreads(
    mode: ImageReaderMode,
    scaleType: ImageReaderScaleType,
    width: Dp,
    height: Dp,
): Boolean {
    if (mode != ImageReaderMode.LEFT_TO_RIGHT && mode != ImageReaderMode.RIGHT_TO_LEFT) return false
    if (scaleType != ImageReaderScaleType.FIT_SCREEN) return false
    if (!width.isSpecified || !height.isSpecified) return false
    return width >= ImageSpreadMinWidth && width > height
}

/** Webtoon mode scrolls horizontally, page after page fitted to the height, in a wide landscape window. */
internal fun shouldUseHorizontalWebtoon(mode: ImageReaderMode, width: Dp, height: Dp): Boolean {
    if (mode != ImageReaderMode.WEBTOON) return false
    if (!width.isSpecified || !height.isSpecified) return false
    return width >= ImageSpreadMinWidth && width > height
}

/** The mode whose tap zones and arrow directions apply; horizontal webtoon reads like its direction. */
internal fun imageReaderNavigationMode(
    mode: ImageReaderMode,
    horizontalWebtoon: Boolean,
    direction: ImageReaderScrollDirection,
): ImageReaderMode {
    if (!horizontalWebtoon || mode != ImageReaderMode.WEBTOON) return mode
    return when (direction) {
        ImageReaderScrollDirection.LEFT_TO_RIGHT -> ImageReaderMode.LEFT_TO_RIGHT
        ImageReaderScrollDirection.RIGHT_TO_LEFT -> ImageReaderMode.RIGHT_TO_LEFT
    }
}

/** The cover is shown alone, then pages are paired (1, 2), (3, 4), …; a trailing odd page is alone. */
internal fun imageSpreadCount(pageCount: Int): Int =
    if (pageCount <= 0) 0 else 1 + pageCount / 2

internal fun imageSpreadForPage(page: Int, pageCount: Int): Int {
    if (pageCount <= 0) return 0
    val clamped = page.coerceIn(0, pageCount - 1)
    return if (clamped == 0) 0 else (clamped + 1) / 2
}

internal fun imageSpreadPages(spread: Int, pageCount: Int): IntRange {
    if (pageCount <= 0) return IntRange.EMPTY
    val clamped = spread.coerceIn(0, imageSpreadCount(pageCount) - 1)
    if (clamped == 0) return 0..0
    return (2 * clamped - 1)..minOf(2 * clamped, pageCount - 1)
}

/** Left-to-right on-screen order of a spread's pages: right-to-left books put the first page on the right. */
internal fun imageSpreadDisplayOrder(pages: IntRange, mode: ImageReaderMode): List<Int> =
    if (mode == ImageReaderMode.RIGHT_TO_LEFT) pages.reversed().toList() else pages.toList()
