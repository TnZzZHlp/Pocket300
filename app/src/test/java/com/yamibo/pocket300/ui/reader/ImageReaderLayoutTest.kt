package com.yamibo.pocket300.ui.reader

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageReaderLayoutTest {
    @Test
    fun limitsWideContentTo840Dp() {
        assertEquals(840.dp, ImageReaderMaxContentWidth)
    }

    @Test
    fun usesSpreadsForLandscapeLeftToRightFitScreen() {
        assertTrue(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_SCREEN, 1280.dp, 720.dp),
        )
    }

    @Test
    fun usesSpreadsAtTheMinimumLandscapeWidthForRightToLeft() {
        assertTrue(
            shouldUseImageSpreads(ImageReaderMode.RIGHT_TO_LEFT, ImageReaderScaleType.FIT_SCREEN, 600.dp, 599.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsWhenWindowIsTooNarrow() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_SCREEN, 599.dp, 300.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsForSquareWindow() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_SCREEN, 800.dp, 800.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsForPortraitTablet() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_SCREEN, 800.dp, 1280.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsForFitWidthScale() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_WIDTH, 1280.dp, 720.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsForVerticalMode() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.VERTICAL, ImageReaderScaleType.FIT_SCREEN, 1280.dp, 720.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsForWebtoonMode() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.WEBTOON, ImageReaderScaleType.FIT_SCREEN, 1280.dp, 720.dp),
        )
    }

    @Test
    fun doesNotUseSpreadsWhenWindowSizeIsUnspecified() {
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_SCREEN, Dp.Unspecified, 720.dp),
        )
        assertFalse(
            shouldUseImageSpreads(ImageReaderMode.LEFT_TO_RIGHT, ImageReaderScaleType.FIT_SCREEN, 1280.dp, Dp.Unspecified),
        )
        assertFalse(
            shouldUseImageSpreads(
                ImageReaderMode.LEFT_TO_RIGHT,
                ImageReaderScaleType.FIT_SCREEN,
                Dp.Unspecified,
                Dp.Unspecified,
            ),
        )
    }

    @Test
    fun hasNoSpreadsWithoutPages() {
        assertEquals(0, imageSpreadCount(0))
        assertEquals(0, imageSpreadCount(-3))
    }

    @Test
    fun showsCoverAloneThenPairsRemainingPages() {
        assertEquals(1, imageSpreadCount(1))
        assertEquals(2, imageSpreadCount(2))
        assertEquals(2, imageSpreadCount(3))
        assertEquals(3, imageSpreadCount(4))
        assertEquals(3, imageSpreadCount(5))
        assertEquals(11, imageSpreadCount(20))
    }

    @Test
    fun findsSpreadContainingEachPage() {
        assertEquals(0, imageSpreadForPage(0, pageCount = 5))
        assertEquals(1, imageSpreadForPage(1, pageCount = 5))
        assertEquals(1, imageSpreadForPage(2, pageCount = 5))
        assertEquals(2, imageSpreadForPage(3, pageCount = 5))
        assertEquals(2, imageSpreadForPage(4, pageCount = 5))
    }

    @Test
    fun clampsOutOfRangePageWhenFindingSpread() {
        assertEquals(2, imageSpreadForPage(99, pageCount = 5))
        assertEquals(0, imageSpreadForPage(-1, pageCount = 5))
    }

    @Test
    fun findsFirstSpreadWithoutPages() {
        assertEquals(0, imageSpreadForPage(3, pageCount = 0))
        assertEquals(0, imageSpreadForPage(3, pageCount = -1))
    }

    @Test
    fun showsCoverAloneInFirstSpread() {
        assertEquals(0..0, imageSpreadPages(0, pageCount = 5))
    }

    @Test
    fun pairsPagesAfterTheCover() {
        assertEquals(1..2, imageSpreadPages(1, pageCount = 5))
        assertEquals(3..4, imageSpreadPages(2, pageCount = 5))
    }

    @Test
    fun clampsOutOfRangeSpreadWhenListingPages() {
        assertEquals(3..4, imageSpreadPages(7, pageCount = 5))
        assertEquals(0..0, imageSpreadPages(-2, pageCount = 5))
    }

    @Test
    fun showsTrailingOddPageAlone() {
        assertEquals(3..3, imageSpreadPages(2, pageCount = 4))
    }

    @Test
    fun showsSinglePageAloneInOnlySpread() {
        assertEquals(0..0, imageSpreadPages(0, pageCount = 1))
    }

    @Test
    fun hasNoSpreadPagesWithoutPages() {
        assertEquals(IntRange.EMPTY, imageSpreadPages(0, pageCount = 0))
        assertTrue(imageSpreadPages(1, pageCount = -2).isEmpty())
    }

    @Test
    fun everyPageBelongsToTheSpreadFoundForIt() {
        for (pageCount in 1..6) {
            for (page in 0 until pageCount) {
                val spread = imageSpreadForPage(page, pageCount)
                assertTrue(
                    "page $page of $pageCount not in spread $spread",
                    page in imageSpreadPages(spread, pageCount),
                )
            }
        }
    }

    @Test
    fun spreadsCoverEveryPageExactlyOnce() {
        for (pageCount in 1..6) {
            val pages = (0 until imageSpreadCount(pageCount)).flatMap { spread ->
                imageSpreadPages(spread, pageCount).toList()
            }
            assertEquals("pageCount $pageCount", (0 until pageCount).toList(), pages)
        }
    }

    @Test
    fun displaysLeftToRightSpreadInAscendingOrder() {
        assertEquals(listOf(1, 2), imageSpreadDisplayOrder(1..2, ImageReaderMode.LEFT_TO_RIGHT))
    }

    @Test
    fun displaysRightToLeftSpreadWithFirstPageOnTheRight() {
        assertEquals(listOf(2, 1), imageSpreadDisplayOrder(1..2, ImageReaderMode.RIGHT_TO_LEFT))
    }

    @Test
    fun displaysSinglePageSpreadUnchangedInRightToLeft() {
        assertEquals(listOf(0), imageSpreadDisplayOrder(0..0, ImageReaderMode.RIGHT_TO_LEFT))
    }

    @Test
    fun displaysNothingForEmptySpread() {
        assertEquals(emptyList<Int>(), imageSpreadDisplayOrder(IntRange.EMPTY, ImageReaderMode.LEFT_TO_RIGHT))
    }

    @Test
    fun defaultsWebtoonLandscapeDirectionToRightToLeft() {
        assertEquals(ImageReaderScrollDirection.RIGHT_TO_LEFT, ImageReaderPreferences().webtoonLandscapeDirection)
    }

    @Test
    fun usesHorizontalWebtoonInLandscapeWindow() {
        assertTrue(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, 1280.dp, 720.dp))
    }

    @Test
    fun usesHorizontalWebtoonAtTheMinimumLandscapeWidth() {
        assertTrue(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, 600.dp, 599.dp))
    }

    @Test
    fun doesNotUseHorizontalWebtoonWhenWindowIsTooNarrow() {
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, 599.dp, 300.dp))
    }

    @Test
    fun doesNotUseHorizontalWebtoonForSquareWindow() {
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, 800.dp, 800.dp))
    }

    @Test
    fun doesNotUseHorizontalWebtoonForPortraitTablet() {
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, 800.dp, 1280.dp))
    }

    @Test
    fun doesNotUseHorizontalWebtoonWhenWindowSizeIsUnspecified() {
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, Dp.Unspecified, 720.dp))
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, 1280.dp, Dp.Unspecified))
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.WEBTOON, Dp.Unspecified, Dp.Unspecified))
    }

    @Test
    fun doesNotUseHorizontalWebtoonForPagedModes() {
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.LEFT_TO_RIGHT, 1280.dp, 720.dp))
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.RIGHT_TO_LEFT, 1280.dp, 720.dp))
    }

    @Test
    fun doesNotUseHorizontalWebtoonForVerticalMode() {
        assertFalse(shouldUseHorizontalWebtoon(ImageReaderMode.VERTICAL, 1280.dp, 720.dp))
    }

    @Test
    fun navigatesHorizontalWebtoonLeftToRightWhenDirectionIsLeftToRight() {
        assertEquals(
            ImageReaderMode.LEFT_TO_RIGHT,
            imageReaderNavigationMode(ImageReaderMode.WEBTOON, true, ImageReaderScrollDirection.LEFT_TO_RIGHT),
        )
    }

    @Test
    fun navigatesHorizontalWebtoonRightToLeftWhenDirectionIsRightToLeft() {
        assertEquals(
            ImageReaderMode.RIGHT_TO_LEFT,
            imageReaderNavigationMode(ImageReaderMode.WEBTOON, true, ImageReaderScrollDirection.RIGHT_TO_LEFT),
        )
    }

    @Test
    fun keepsWebtoonNavigationWhenNotHorizontal() {
        assertEquals(
            ImageReaderMode.WEBTOON,
            imageReaderNavigationMode(ImageReaderMode.WEBTOON, false, ImageReaderScrollDirection.LEFT_TO_RIGHT),
        )
        assertEquals(
            ImageReaderMode.WEBTOON,
            imageReaderNavigationMode(ImageReaderMode.WEBTOON, false, ImageReaderScrollDirection.RIGHT_TO_LEFT),
        )
    }

    @Test
    fun keepsNonWebtoonModeEvenWhenHorizontalWebtoonFlagIsSet() {
        assertEquals(
            ImageReaderMode.RIGHT_TO_LEFT,
            imageReaderNavigationMode(ImageReaderMode.RIGHT_TO_LEFT, true, ImageReaderScrollDirection.LEFT_TO_RIGHT),
        )
        assertEquals(
            ImageReaderMode.LEFT_TO_RIGHT,
            imageReaderNavigationMode(ImageReaderMode.LEFT_TO_RIGHT, true, ImageReaderScrollDirection.RIGHT_TO_LEFT),
        )
        assertEquals(
            ImageReaderMode.VERTICAL,
            imageReaderNavigationMode(ImageReaderMode.VERTICAL, true, ImageReaderScrollDirection.RIGHT_TO_LEFT),
        )
    }

    @Test
    fun resolvesNavigationModeForEveryModeFlagAndDirection() {
        for (mode in ImageReaderMode.entries) {
            for (horizontalWebtoon in listOf(false, true)) {
                for (direction in ImageReaderScrollDirection.entries) {
                    val expected = when {
                        mode != ImageReaderMode.WEBTOON || !horizontalWebtoon -> mode
                        direction == ImageReaderScrollDirection.LEFT_TO_RIGHT -> ImageReaderMode.LEFT_TO_RIGHT
                        else -> ImageReaderMode.RIGHT_TO_LEFT
                    }
                    assertEquals(
                        "mode $mode, horizontalWebtoon $horizontalWebtoon, direction $direction",
                        expected,
                        imageReaderNavigationMode(mode, horizontalWebtoon, direction),
                    )
                }
            }
        }
    }
}
