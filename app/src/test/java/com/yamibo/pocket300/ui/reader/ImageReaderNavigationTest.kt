package com.yamibo.pocket300.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageReaderNavigationTest {
    @Test
    fun repeatedImageUrlsHaveDistinctPageKeys() {
        val image = "https://bbs.yamibo.com/image.jpg"
        assertEquals(2, listOf(imageReaderPageKey(0, image), imageReaderPageKey(1, image)).toSet().size)
    }

    @Test
    fun horizontalTapZonesFollowReadingDirection() {
        assertEquals(
            ImageReaderTapAction.PREVIOUS,
            tap(x = 100f, y = 500f, mode = ImageReaderMode.LEFT_TO_RIGHT),
        )
        assertEquals(
            ImageReaderTapAction.NEXT,
            tap(x = 900f, y = 500f, mode = ImageReaderMode.LEFT_TO_RIGHT),
        )
        assertEquals(
            ImageReaderTapAction.NEXT,
            tap(x = 100f, y = 500f, mode = ImageReaderMode.RIGHT_TO_LEFT),
        )
        assertEquals(
            ImageReaderTapAction.PREVIOUS,
            tap(x = 900f, y = 500f, mode = ImageReaderMode.RIGHT_TO_LEFT),
        )
    }

    @Test
    fun verticalTapZonesUseMihonStyleLNavigation() {
        assertEquals(
            ImageReaderTapAction.PREVIOUS,
            tap(x = 500f, y = 100f, mode = ImageReaderMode.VERTICAL),
        )
        assertEquals(
            ImageReaderTapAction.NEXT,
            tap(x = 500f, y = 900f, mode = ImageReaderMode.VERTICAL),
        )
        assertEquals(
            ImageReaderTapAction.PREVIOUS,
            tap(x = 100f, y = 500f, mode = ImageReaderMode.WEBTOON),
        )
        assertEquals(
            ImageReaderTapAction.NEXT,
            tap(x = 900f, y = 500f, mode = ImageReaderMode.WEBTOON),
        )
        assertEquals(
            ImageReaderTapAction.TOGGLE_CONTROLS,
            tap(x = 500f, y = 500f, mode = ImageReaderMode.VERTICAL),
        )
    }

    @Test
    fun disabledTapNavigationOnlyTogglesControls() {
        assertEquals(
            ImageReaderTapAction.TOGGLE_CONTROLS,
            imageReaderTapAction(
                x = 0f,
                y = 0f,
                width = 1000f,
                height = 1000f,
                mode = ImageReaderMode.LEFT_TO_RIGHT,
                tapNavigation = false,
            ),
        )
    }

    @Test
    fun invalidTapCoordinatesDoNothing() {
        assertEquals(
            ImageReaderTapAction.NONE,
            tap(x = -1f, y = 500f, mode = ImageReaderMode.LEFT_TO_RIGHT),
        )
        assertEquals(
            ImageReaderTapAction.NONE,
            imageReaderTapAction(
                x = 0f,
                y = 0f,
                width = 0f,
                height = 1000f,
                mode = ImageReaderMode.VERTICAL,
                tapNavigation = true,
            ),
        )
    }

    @Test
    fun pageNavigationAndSliderValuesStayWithinBounds() {
        assertEquals(
            0,
            imageReaderPageAfterAction(0, pageCount = 4, ImageReaderTapAction.PREVIOUS),
        )
        assertEquals(
            3,
            imageReaderPageAfterAction(3, pageCount = 4, ImageReaderTapAction.NEXT),
        )
        assertEquals(
            2,
            imageReaderPageAfterAction(1, pageCount = 4, ImageReaderTapAction.NEXT),
        )
        assertEquals(0, imageReaderPageFromSlider(-10f, pageCount = 4))
        assertEquals(2, imageReaderPageFromSlider(1.6f, pageCount = 4))
        assertEquals(3, imageReaderPageFromSlider(20f, pageCount = 4))
    }

    @Test
    fun identifiesOnlyTheLastAvailableImageAsTheReadingCompletionPoint() {
        assertTrue(imageReaderAtFinalPage(page = 2, pageCount = 3))
        assertFalse(imageReaderAtFinalPage(page = 1, pageCount = 3))
        assertFalse(imageReaderAtFinalPage(page = 0, pageCount = 0))
    }

    @Test
    fun nextTapBeforeFinalImageStillAdvancesPage() {
        assertEquals(
            PagedImageNextTapOutcome.ADVANCE_PAGE,
            resolvePagedImageNextTapOutcome(
                atFinalPage = false,
                hasNextFloor = true,
                switchingFloor = true,
                floorNavigationReady = true,
                hasLoadNextFloor = true,
            ),
        )
    }

    @Test
    fun nextTapAtFinalImageLoadsAnAvailableTarget() {
        assertEquals(
            PagedImageNextTapOutcome.LOAD_NEXT,
            resolvePagedImageNextTapOutcome(
                atFinalPage = true,
                hasNextFloor = true,
                switchingFloor = false,
                floorNavigationReady = true,
                hasLoadNextFloor = true,
            ),
        )
    }

    @Test
    fun nextTapAtFinalImageShowsBoundaryOnlyWhenNavigationIsReady() {
        assertEquals(PagedImageNextTapOutcome.SHOW_BOUNDARY, finalImageTap(floorNavigationReady = true))
        assertEquals(PagedImageNextTapOutcome.NONE, finalImageTap(floorNavigationReady = false))
    }

    @Test
    fun nextTapAtFinalImageDoesNothingWhileSwitchingOrWhenCallbackIsMissing() {
        assertEquals(
            PagedImageNextTapOutcome.NONE,
            finalImageTap(hasNextFloor = true, switchingFloor = true, hasLoadNextFloor = true),
        )
        assertEquals(PagedImageNextTapOutcome.NONE, finalImageTap(switchingFloor = true))
        assertEquals(PagedImageNextTapOutcome.NONE, finalImageTap(hasNextFloor = true))
    }

    @Test
    fun nonSpreadNavigationTargetMatchesSinglePageNavigation() {
        assertEquals(3, imageReaderNavigationTarget(2, pageCount = 6, ImageReaderTapAction.NEXT, spreads = false))
        assertEquals(1, imageReaderNavigationTarget(2, pageCount = 6, ImageReaderTapAction.PREVIOUS, spreads = false))
        assertEquals(5, imageReaderNavigationTarget(5, pageCount = 6, ImageReaderTapAction.NEXT, spreads = false))
        for (action in ImageReaderTapAction.entries) {
            for (page in -1..7) {
                assertEquals(
                    imageReaderPageAfterAction(page, 6, action),
                    imageReaderNavigationTarget(page, pageCount = 6, action, spreads = false),
                )
            }
        }
    }

    @Test
    fun spreadNextFromCoverMovesToFirstPair() {
        assertEquals(1, spreadTarget(0, ImageReaderTapAction.NEXT))
    }

    @Test
    fun spreadNextMovesToFirstPageOfFollowingSpread() {
        assertEquals(3, spreadTarget(1, ImageReaderTapAction.NEXT))
    }

    @Test
    fun spreadNextFromSecondPageOfSpreadDoesNotGetStuck() {
        assertEquals(3, spreadTarget(2, ImageReaderTapAction.NEXT))
    }

    @Test
    fun spreadPreviousFromFirstPairReturnsToCover() {
        assertEquals(0, spreadTarget(2, ImageReaderTapAction.PREVIOUS))
    }

    @Test
    fun spreadPreviousMovesToFirstPageOfPrecedingSpread() {
        assertEquals(1, spreadTarget(3, ImageReaderTapAction.PREVIOUS))
        assertEquals(1, spreadTarget(4, ImageReaderTapAction.PREVIOUS))
    }

    @Test
    fun spreadNavigationStaysWithinBounds() {
        assertEquals(5, spreadTarget(5, ImageReaderTapAction.NEXT))
        assertEquals(0, spreadTarget(0, ImageReaderTapAction.PREVIOUS))
    }

    @Test
    fun spreadNonNavigationActionsSnapToFirstPageOfCurrentSpread() {
        assertEquals(3, spreadTarget(4, ImageReaderTapAction.NONE))
        assertEquals(3, spreadTarget(4, ImageReaderTapAction.TOGGLE_CONTROLS))
    }

    @Test
    fun spreadNavigationTargetIsFirstPageWithoutPages() {
        assertEquals(0, imageReaderNavigationTarget(3, pageCount = 0, ImageReaderTapAction.NEXT, spreads = true))
        assertEquals(0, imageReaderNavigationTarget(3, pageCount = 0, ImageReaderTapAction.PREVIOUS, spreads = true))
    }

    @Test
    fun spreadPreviousIsEnabledOnlyAfterTheCoverSpread() {
        assertFalse(canSpreadNavigate(0, pageCount = 6, ImageReaderTapAction.PREVIOUS))
        assertTrue(canSpreadNavigate(1, pageCount = 6, ImageReaderTapAction.PREVIOUS))
        assertTrue(canSpreadNavigate(5, pageCount = 6, ImageReaderTapAction.PREVIOUS))
    }

    @Test
    fun spreadNextIsEnabledUntilTheLastSpread() {
        assertTrue(canSpreadNavigate(0, pageCount = 6, ImageReaderTapAction.NEXT))
        assertTrue(canSpreadNavigate(4, pageCount = 6, ImageReaderTapAction.NEXT))
        assertFalse(canSpreadNavigate(5, pageCount = 6, ImageReaderTapAction.NEXT))
    }

    @Test
    fun spreadNextIsDisabledOnEitherPageOfTheLastPair() {
        assertFalse(canSpreadNavigate(3, pageCount = 5, ImageReaderTapAction.NEXT))
        assertFalse(canSpreadNavigate(4, pageCount = 5, ImageReaderTapAction.NEXT))
    }

    @Test
    fun spreadNavigationIsDisabledForSinglePage() {
        assertFalse(canSpreadNavigate(0, pageCount = 1, ImageReaderTapAction.NEXT))
        assertFalse(canSpreadNavigate(0, pageCount = 1, ImageReaderTapAction.PREVIOUS))
    }

    @Test
    fun nonSpreadNavigationIsEnabledAwayFromTheEnds() {
        assertFalse(imageReaderCanNavigate(0, pageCount = 6, ImageReaderTapAction.PREVIOUS, spreads = false))
        assertFalse(imageReaderCanNavigate(5, pageCount = 6, ImageReaderTapAction.NEXT, spreads = false))
        assertTrue(imageReaderCanNavigate(3, pageCount = 6, ImageReaderTapAction.NEXT, spreads = false))
    }

    @Test
    fun nonNavigationActionsAreNeverEnabled() {
        for (spreads in listOf(false, true)) {
            assertFalse(imageReaderCanNavigate(2, pageCount = 6, ImageReaderTapAction.TOGGLE_CONTROLS, spreads))
            assertFalse(imageReaderCanNavigate(2, pageCount = 6, ImageReaderTapAction.NONE, spreads))
        }
    }

    @Test
    fun navigationIsDisabledWithoutPages() {
        for (spreads in listOf(false, true)) {
            for (action in ImageReaderTapAction.entries) {
                assertFalse(imageReaderCanNavigate(0, pageCount = 0, action, spreads))
            }
        }
    }

    private fun spreadTarget(
        page: Int,
        action: ImageReaderTapAction,
    ) = imageReaderNavigationTarget(page, pageCount = 6, action, spreads = true)

    private fun canSpreadNavigate(
        page: Int,
        pageCount: Int,
        action: ImageReaderTapAction,
    ) = imageReaderCanNavigate(page, pageCount, action, spreads = true)

    private fun finalImageTap(
        floorNavigationReady: Boolean = true,
        hasNextFloor: Boolean = false,
        switchingFloor: Boolean = false,
        hasLoadNextFloor: Boolean = false,
    ) = resolvePagedImageNextTapOutcome(
        atFinalPage = true,
        hasNextFloor = hasNextFloor,
        switchingFloor = switchingFloor,
        floorNavigationReady = floorNavigationReady,
        hasLoadNextFloor = hasLoadNextFloor,
    )

    private fun tap(
        x: Float,
        y: Float,
        mode: ImageReaderMode,
    ) = imageReaderTapAction(
        x = x,
        y = y,
        width = 1000f,
        height = 1000f,
        mode = mode,
        tapNavigation = true,
    )
}
