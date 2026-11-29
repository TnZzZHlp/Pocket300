package com.yamibo.pocket300.ui

import android.content.Context
import androidx.core.content.edit
import com.yamibo.pocket300.logging.AppLogger

internal enum class ReaderTone { SYSTEM, PAPER, MINT, NIGHT, OLED }
internal enum class ReaderMode { TEXT, IMAGES }

internal data class ReaderPreferences(
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.65f,
    val tone: ReaderTone = ReaderTone.SYSTEM,
    val horizontalPaddingDp: Float = 22f,
    val paragraphSpacingDp: Float = 16f,
    val tapNavigation: Boolean = false,
    val keepScreenOn: Boolean = false,
    val opOnly: Boolean = false,
) {
    fun normalized() = copy(
        fontSizeSp = fontSizeSp.coerceInOrDefault(14f..26f, 18f),
        lineHeightMultiplier = lineHeightMultiplier.coerceInOrDefault(1.35f..2f, 1.65f),
        horizontalPaddingDp = horizontalPaddingDp.coerceInOrDefault(12f..36f, 22f),
        paragraphSpacingDp = paragraphSpacingDp.coerceInOrDefault(4f..32f, 16f),
    )
}

private fun Float.coerceInOrDefault(range: ClosedFloatingPointRange<Float>, default: Float): Float =
    if (isFinite()) coerceIn(range) else default

internal class ReaderPreferencesStore(context: Context) {
    private val preferences = context.getSharedPreferences("reader_preferences", Context.MODE_PRIVATE)

    fun load() = ReaderPreferences(
        fontSizeSp = preferences.getFloat("font_size_sp", 18f),
        lineHeightMultiplier = preferences.getFloat("line_height_multiplier", 1.65f),
        horizontalPaddingDp = preferences.getFloat("horizontal_padding_dp", 22f),
        paragraphSpacingDp = preferences.getFloat("paragraph_spacing_dp", 16f),
        tapNavigation = preferences.getBoolean("tap_navigation", false),
        keepScreenOn = preferences.getBoolean("keep_screen_on", false),
        opOnly = preferences.getBoolean("op_only", false),
        tone = runCatching {
            ReaderTone.valueOf(preferences.getString("tone", ReaderTone.SYSTEM.name).orEmpty())
        }.getOrElse { error ->
            AppLogger.warn(TAG, error) { "Invalid saved reader tone; using the system tone" }
            ReaderTone.SYSTEM
        },
    ).normalized()

    fun save(value: ReaderPreferences) {
        preferences.edit {
            putFloat("font_size_sp", value.fontSizeSp)
            putFloat("line_height_multiplier", value.lineHeightMultiplier)
            putString("tone", value.tone.name)
            putFloat("horizontal_padding_dp", value.horizontalPaddingDp)
            putFloat("paragraph_spacing_dp", value.paragraphSpacingDp)
            putBoolean("tap_navigation", value.tapNavigation)
            putBoolean("keep_screen_on", value.keepScreenOn)
            putBoolean("op_only", value.opOnly)
        }
    }

    fun loadMode(): ReaderMode = runCatching {
        ReaderMode.valueOf(preferences.getString("mode", ReaderMode.TEXT.name).orEmpty())
    }.getOrElse { error ->
        AppLogger.warn(TAG, error) { "Invalid saved reader mode; using text mode" }
        ReaderMode.TEXT
    }

    fun saveMode(value: ReaderMode) {
        preferences.edit { putString("mode", value.name) }
    }

    private companion object {
        const val TAG = "Preferences"
    }
}
