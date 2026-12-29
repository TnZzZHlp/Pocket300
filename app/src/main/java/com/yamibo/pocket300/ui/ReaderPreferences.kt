package com.yamibo.pocket300.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.edit
import com.yamibo.pocket300.data.DebouncedReaderWrite
import com.yamibo.pocket300.logging.AppLogger
import java.util.IdentityHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal enum class ReaderTone { SYSTEM, PAPER, MINT, NIGHT, OLED }
internal enum class ReaderMode { TEXT, IMAGES }

internal enum class ReaderFont(
    val fileName: String?,
    val downloadUrls: List<String>,
) {
    SYSTEM_SERIF(fileName = null, downloadUrls = emptyList()),
    SYSTEM_SANS(fileName = null, downloadUrls = emptyList()),
    LXGW_WENKAI(
        fileName = "lxgw_wenkai_regular.ttf",
        downloadUrls = listOf(
            "https://cdn.jsdelivr.net/gh/lxgw/LxgwWenKai@v1.520/fonts/TTF/LXGWWenKai-Regular.ttf",
            "https://github.com/lxgw/LxgwWenKai/releases/latest/download/LXGWWenKai-Regular.ttf",
        ),
    ),
    SOURCE_HAN_SERIF(
        fileName = "source_han_serif_sc_regular.otf",
        downloadUrls = listOf(
            "https://github.com/adobe-fonts/source-han-serif/raw/release/OTF/SimplifiedChinese/SourceHanSerifSC-Regular.otf",
            "https://github.com/notofonts/noto-cjk/raw/main/Serif/OTF/SimplifiedChinese/NotoSerifCJKsc-Regular.otf",
        ),
    ),
    SOURCE_HAN_SANS(
        fileName = "source_han_sans_sc_regular.otf",
        downloadUrls = listOf(
            "https://cdn.jsdelivr.net/gh/adobe-fonts/source-han-sans@release/OTF/SimplifiedChinese/SourceHanSansSC-Regular.otf",
            "https://github.com/adobe-fonts/source-han-sans/raw/release/OTF/SimplifiedChinese/SourceHanSansSC-Regular.otf",
        ),
    ),
    ;

    val isDownloadable: Boolean get() = fileName != null
}

internal enum class ReaderFontWeight(val composeWeight: FontWeight) {
    LIGHT(FontWeight.Light),
    REGULAR(FontWeight.Normal),
    MEDIUM(FontWeight.Medium),
    SEMIBOLD(FontWeight.SemiBold),
}

internal enum class ReaderContentWidth(
    val maxWidthDp: Int,
    val horizontalPaddingDp: Float,
) {
    NARROW(maxWidthDp = 580, horizontalPaddingDp = 30f),
    COMFORTABLE(maxWidthDp = 720, horizontalPaddingDp = 22f),
    WIDE(maxWidthDp = 860, horizontalPaddingDp = 16f),
    FULL(maxWidthDp = 1200, horizontalPaddingDp = 12f),
}

internal data class ReaderPreferences(
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.65f,
    val tone: ReaderTone = ReaderTone.SYSTEM,
    val font: ReaderFont = ReaderFont.SYSTEM_SANS,
    val fontWeight: ReaderFontWeight = ReaderFontWeight.REGULAR,
    val contentWidth: ReaderContentWidth = ReaderContentWidth.COMFORTABLE,
    val horizontalPaddingDp: Float = 22f,
    val paragraphSpacingDp: Float = 16f,
    val tapNavigation: Boolean = false,
    val keepScreenOn: Boolean = false,
    val opOnly: Boolean = true,
) {
    fun normalized() = copy(
        fontSizeSp = fontSizeSp.coerceInOrDefault(14f, 26f, 18f),
        lineHeightMultiplier = lineHeightMultiplier.coerceInOrDefault(1.35f, 2.2f, 1.65f),
        horizontalPaddingDp = horizontalPaddingDp.coerceInOrDefault(12f, 36f, 22f),
        paragraphSpacingDp = paragraphSpacingDp.coerceInOrDefault(4f, 32f, 16f),
    )
}

private fun Float.coerceInOrDefault(min: Float, max: Float, default: Float): Float =
    if (isFinite()) coerceIn(min, max) else default

internal class ReaderPreferencesStore(context: Context) {
    private val preferences = context.getSharedPreferences("reader_preferences", Context.MODE_PRIVATE)

    private val cache = synchronized(caches) { caches.getOrPut(preferences) { Cache() } }

    fun load(): ReaderPreferences = synchronized(cache) {
        cache.value ?: readPreferences().also { cache.value = it }
    }

    private fun readPreferences() = ReaderPreferences(
        fontSizeSp = preferences.getFloat("font_size_sp", 18f),
        lineHeightMultiplier = preferences.getFloat("line_height_multiplier", 1.65f),
        horizontalPaddingDp = preferences.getFloat("horizontal_padding_dp", 22f),
        paragraphSpacingDp = preferences.getFloat("paragraph_spacing_dp", 16f),
        tapNavigation = preferences.getBoolean("tap_navigation", false),
        keepScreenOn = preferences.getBoolean("keep_screen_on", false),
        opOnly = preferences.getBoolean("op_only_v2", true),
        tone = enumPreference("tone", ReaderTone.SYSTEM),
        font = enumPreference("font", ReaderFont.SYSTEM_SANS),
        fontWeight = enumPreference("font_weight", ReaderFontWeight.REGULAR),
        contentWidth = enumPreference("content_width", ReaderContentWidth.COMFORTABLE),
    ).normalized()

    fun save(value: ReaderPreferences) {
        val normalized = value.normalized()
        synchronized(cache) {
            cache.value = normalized
            cache.writer.schedule { persist(normalized) }
            _revision.update { it + 1L }
        }
    }

    private fun persist(value: ReaderPreferences) {
        preferences.edit {
            putFloat("font_size_sp", value.fontSizeSp)
            putFloat("line_height_multiplier", value.lineHeightMultiplier)
            putString("tone", value.tone.name)
            putString("font", value.font.name)
            putString("font_weight", value.fontWeight.name)
            putString("content_width", value.contentWidth.name)
            putFloat("horizontal_padding_dp", value.horizontalPaddingDp)
            putFloat("paragraph_spacing_dp", value.paragraphSpacingDp)
            putBoolean("tap_navigation", value.tapNavigation)
            putBoolean("keep_screen_on", value.keepScreenOn)
            putBoolean("op_only_v2", value.opOnly)
        }
    }

    /**
     * Atomically resets only the font field to [ReaderFont.SYSTEM_SANS] if the latest font
     * is in [deletedFonts], preserving all other concurrently modified reader settings.
     */
    fun resetFontIfIn(deletedFonts: Set<ReaderFont>): Boolean {
        if (deletedFonts.isEmpty()) return false
        return synchronized(cache) {
            val current = load()
            if (current.font !in deletedFonts) return@synchronized false
            save(current.copy(font = ReaderFont.SYSTEM_SANS))
            true
        }
    }

    fun loadMode(): ReaderMode = synchronized(cache) {
        cache.mode ?: enumPreference("mode", ReaderMode.TEXT).also { cache.mode = it }
    }

    fun saveMode(value: ReaderMode) {
        synchronized(cache) {
            cache.mode = value
            cache.modeWriter.schedule { preferences.edit { putString("mode", value.name) } }
        }
    }

    private inline fun <reified T : Enum<T>> enumPreference(key: String, fallback: T): T = runCatching {
        enumValueOf<T>(preferences.getString(key, fallback.name).orEmpty())
    }.getOrElse { error ->
        AppLogger.warn(TAG, error) { "Invalid saved $key value; using ${fallback.name}" }
        fallback
    }

    private class Cache {
        var value: ReaderPreferences? = null
        var mode: ReaderMode? = null
        val writer = DebouncedReaderWrite()
        val modeWriter = DebouncedReaderWrite()
    }

    internal companion object {
        private const val TAG = "Preferences"
        private val caches = IdentityHashMap<SharedPreferences, Cache>()
        private val _revision = MutableStateFlow(0L)
        val revision: StateFlow<Long> = _revision.asStateFlow()
    }
}
