package com.yamibo.pocket300.ui

import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPreferencesTest {
    @Test
    fun clampsTypographyToSupportedRangesAndKeepsReadingOptions() {
        val preferences = ReaderPreferences(
            fontSizeSp = 40f,
            lineHeightMultiplier = 1f,
            tone = ReaderTone.OLED,
            font = ReaderFont.LXGW_WENKAI,
            fontWeight = ReaderFontWeight.MEDIUM,
            contentWidth = ReaderContentWidth.WIDE,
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

    @Test
    fun distinguishesSystemAndDownloadableFontsWithValidUrls() {
        assertFalse(ReaderFont.SYSTEM_SERIF.isDownloadable)
        assertFalse(ReaderFont.SYSTEM_SANS.isDownloadable)
        assertTrue(ReaderFont.LXGW_WENKAI.isDownloadable)
        assertTrue(ReaderFont.SOURCE_HAN_SERIF.isDownloadable)
        assertTrue(ReaderFont.SOURCE_HAN_SANS.isDownloadable)

        ReaderFont.entries.filter { it.isDownloadable }.forEach { font ->
            assertTrue(font.downloadUrls.isNotEmpty())
            assertTrue(font.downloadUrls.all { it.startsWith("https://") })
        }

        assertEquals(FontFamily.Serif, fallbackFontFamilyFor(ReaderFont.SYSTEM_SERIF))
        assertEquals(FontFamily.Serif, fallbackFontFamilyFor(ReaderFont.LXGW_WENKAI))
        assertEquals(FontFamily.Serif, fallbackFontFamilyFor(ReaderFont.SOURCE_HAN_SERIF))
        assertEquals(FontFamily.SansSerif, fallbackFontFamilyFor(ReaderFont.SYSTEM_SANS))
        assertEquals(FontFamily.SansSerif, fallbackFontFamilyFor(ReaderFont.SOURCE_HAN_SANS))
    }
}
