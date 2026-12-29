package com.yamibo.pocket300.ui

import android.content.Context
import android.content.SharedPreferences
import java.util.IdentityHashMap
import kotlin.enums.enumEntries

internal class BookshelfPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("bookshelf_display", Context.MODE_PRIVATE)

    fun load(): BookshelfDisplaySettings = synchronized(cache) {
        cache[preferences]?.let { return it }
        val defaults = BookshelfDisplaySettings()
        BookshelfDisplaySettings(
            layoutMode = readEnum("layout_mode", defaults.layoutMode),
            gridColumns = preferences.getInt("grid_columns", defaults.gridColumns)
                .takeIf { it in BOOKSHELF_GRID_COLUMNS } ?: defaults.gridColumns,
            showUnreadBadge = preferences.getBoolean("show_unread_badge", defaults.showUnreadBadge),
            showDownloadedBadge = preferences.getBoolean(
                "show_downloaded_badge",
                defaults.showDownloadedBadge,
            ),
            filter = readEnum("filter", defaults.filter),
            sort = readEnum("sort", defaults.sort),
        ).also { cache[preferences] = it }
    }

    fun save(settings: BookshelfDisplaySettings) = synchronized(cache) {
        if (cache[preferences] == settings) return@synchronized
        preferences.edit()
            .putString("layout_mode", settings.layoutMode.name)
            .putInt("grid_columns", settings.gridColumns)
            .putBoolean("show_unread_badge", settings.showUnreadBadge)
            .putBoolean("show_downloaded_badge", settings.showDownloadedBadge)
            .putString("filter", settings.filter.name)
            .putString("sort", settings.sort.name)
            .apply()
        cache[preferences] = settings
    }

    private inline fun <reified T : Enum<T>> readEnum(key: String, fallback: T): T {
        val name = preferences.getString(key, null)
        return enumEntries<T>().firstOrNull { it.name == name } ?: fallback
    }

    private companion object {
        val cache = IdentityHashMap<SharedPreferences, BookshelfDisplaySettings>()
    }
}
