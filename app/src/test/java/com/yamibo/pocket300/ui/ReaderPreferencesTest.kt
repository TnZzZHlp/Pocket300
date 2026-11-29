package com.yamibo.pocket300.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderPreferencesTest {
    @Test
    fun clampsTypographyToSupportedRangesAndKeepsReadingOptions() {
        val preferences = ReaderPreferences(
            fontSizeSp = 40f,
            lineHeightMultiplier = 1f,
            tone = ReaderTone.OLED,
            horizontalPaddingDp = 2f,
            paragraphSpacingDp = 50f,
            tapNavigation = true,
            keepScreenOn = true,
            opOnly = true,
        )

        assertEquals(
            preferences.copy(
                fontSizeSp = 26f,
                lineHeightMultiplier = 1.35f,
                horizontalPaddingDp = 12f,
                paragraphSpacingDp = 32f,
            ),
            preferences.normalized(),
        )
    }

    @Test
    fun replacesNonFiniteLayoutValuesWithDefaults() {
        assertEquals(
            ReaderPreferences(),
            ReaderPreferences(horizontalPaddingDp = Float.NaN, paragraphSpacingDp = Float.POSITIVE_INFINITY).normalized(),
        )
    }
}
