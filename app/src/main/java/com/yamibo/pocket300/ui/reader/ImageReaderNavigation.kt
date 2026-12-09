package com.yamibo.pocket300.ui.reader

import kotlin.math.roundToInt

private const val NAVIGATION_ZONE_FRACTION = 1f / 3f

internal class ImageReaderPageRequest(val page: Int)

internal fun imageReaderPageKey(index: Int, url: String): String = "$index-$url"

internal enum class ImageReaderTapAction {
    PREVIOUS,
    TOGGLE_CONTROLS,
    NEXT,
    NONE,
}

internal fun imageReaderTapAction(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    mode: ImageReaderMode,
    tapNavigation: Boolean,
): ImageReaderTapAction {
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f ||
        x !in 0f..width || y !in 0f..height
    ) {
        return ImageReaderTapAction.NONE
    }
    if (!tapNavigation) return ImageReaderTapAction.TOGGLE_CONTROLS

    return when (mode) {
        ImageReaderMode.LEFT_TO_RIGHT -> horizontalTapAction(x, width, reverse = false)
        ImageReaderMode.RIGHT_TO_LEFT -> horizontalTapAction(x, width, reverse = true)
        ImageReaderMode.VERTICAL,
        ImageReaderMode.WEBTOON,
        -> verticalTapAction(x, y, width, height)
    }
}

private fun horizontalTapAction(
    x: Float,
    width: Float,
    reverse: Boolean,
): ImageReaderTapAction {
    val leftAction = if (reverse) ImageReaderTapAction.NEXT else ImageReaderTapAction.PREVIOUS
    val rightAction = if (reverse) ImageReaderTapAction.PREVIOUS else ImageReaderTapAction.NEXT
    return when {
        x <= width * NAVIGATION_ZONE_FRACTION -> leftAction
        x >= width * (1f - NAVIGATION_ZONE_FRACTION) -> rightAction
        else -> ImageReaderTapAction.TOGGLE_CONTROLS
    }
}

private fun verticalTapAction(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
): ImageReaderTapAction = when {
    y <= height * NAVIGATION_ZONE_FRACTION -> ImageReaderTapAction.PREVIOUS
    y >= height * (1f - NAVIGATION_ZONE_FRACTION) -> ImageReaderTapAction.NEXT
    x <= width * NAVIGATION_ZONE_FRACTION -> ImageReaderTapAction.PREVIOUS
    x >= width * (1f - NAVIGATION_ZONE_FRACTION) -> ImageReaderTapAction.NEXT
    else -> ImageReaderTapAction.TOGGLE_CONTROLS
}

internal fun imageReaderPageAfterAction(
    currentIndex: Int,
    pageCount: Int,
    action: ImageReaderTapAction,
): Int {
    if (pageCount <= 0) return 0
    val currentPage = currentIndex.coerceIn(0, pageCount - 1)
    return when (action) {
        ImageReaderTapAction.PREVIOUS -> (currentPage - 1).coerceAtLeast(0)
        ImageReaderTapAction.NEXT -> (currentPage + 1).coerceAtMost(pageCount - 1)
        ImageReaderTapAction.TOGGLE_CONTROLS,
        ImageReaderTapAction.NONE,
        -> currentPage
    }
}

/** Previous/next target page; with [spreads] it moves a whole spread and lands on its first page. */
internal fun imageReaderNavigationTarget(
    page: Int,
    pageCount: Int,
    action: ImageReaderTapAction,
    spreads: Boolean,
): Int {
    if (!spreads) return imageReaderPageAfterAction(page, pageCount, action)
    if (pageCount <= 0) return 0
    val spread = imageSpreadForPage(page, pageCount)
    val target = when (action) {
        ImageReaderTapAction.PREVIOUS -> (spread - 1).coerceAtLeast(0)
        ImageReaderTapAction.NEXT -> (spread + 1).coerceAtMost(imageSpreadCount(pageCount) - 1)
        ImageReaderTapAction.TOGGLE_CONTROLS,
        ImageReaderTapAction.NONE,
        -> spread
    }
    return imageSpreadPages(target, pageCount).first
}

internal fun imageReaderCanNavigate(
    page: Int,
    pageCount: Int,
    action: ImageReaderTapAction,
    spreads: Boolean,
): Boolean {
    if (pageCount <= 0) return false
    val (position, lastPosition) = if (spreads) {
        imageSpreadForPage(page, pageCount) to imageSpreadCount(pageCount) - 1
    } else {
        page.coerceIn(0, pageCount - 1) to pageCount - 1
    }
    return when (action) {
        ImageReaderTapAction.PREVIOUS -> position > 0
        ImageReaderTapAction.NEXT -> position < lastPosition
        ImageReaderTapAction.TOGGLE_CONTROLS,
        ImageReaderTapAction.NONE,
        -> false
    }
}

internal enum class PagedImageNextTapOutcome {
    ADVANCE_PAGE,
    LOAD_NEXT,
    SHOW_BOUNDARY,
    NONE,
}

internal fun resolvePagedImageNextTapOutcome(
    atFinalPage: Boolean,
    hasNextFloor: Boolean,
    switchingFloor: Boolean,
    floorNavigationReady: Boolean,
    hasLoadNextFloor: Boolean,
): PagedImageNextTapOutcome = when {
    !atFinalPage -> PagedImageNextTapOutcome.ADVANCE_PAGE
    switchingFloor -> PagedImageNextTapOutcome.NONE
    hasNextFloor && hasLoadNextFloor -> PagedImageNextTapOutcome.LOAD_NEXT
    !hasNextFloor && floorNavigationReady -> PagedImageNextTapOutcome.SHOW_BOUNDARY
    else -> PagedImageNextTapOutcome.NONE
}

internal fun imageReaderPageFromSlider(value: Float, pageCount: Int): Int =
    if (pageCount <= 0) 0 else value.roundToInt().coerceIn(0, pageCount - 1)

internal fun imageReaderAtFinalPage(page: Int, pageCount: Int): Boolean =
    pageCount > 0 && page == pageCount - 1
