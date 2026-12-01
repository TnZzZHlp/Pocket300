package com.yamibo.pocket300.ui

import android.content.Context

internal class BookshelfPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("bookshelf_display", Context.MODE_PRIVATE)

    fun load(): BookshelfDisplaySettings {
        val defaults = BookshelfDisplaySettings()
        return BookshelfDisplaySettings(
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
        )
    }

    fun save(settings: BookshelfDisplaySettings) {
        preferences.edit()
            .putString("layout_mode", settings.layoutMode.name)
            .putInt("grid_columns", settings.gridColumns)
            .putBoolean("show_unread_badge", settings.showUnreadBadge)
            .putBoolean("show_downloaded_badge", settings.showDownloadedBadge)
            .putString("filter", settings.filter.name)
            .putString("sort", settings.sort.name)
            .apply()
    }

    private inline fun <reified T : Enum<T>> readEnum(key: String, fallback: T): T {
        val name = preferences.getString(key, null)
        return enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }
}
