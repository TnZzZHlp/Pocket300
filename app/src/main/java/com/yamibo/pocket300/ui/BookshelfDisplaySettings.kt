package com.yamibo.pocket300.ui

internal enum class BookshelfLayoutMode {
    COMPACT_GRID,
    COMFORTABLE_GRID,
    LIST,
}

internal enum class BookshelfFilter {
    ALL,
    UNREAD,
    DOWNLOADED,
    BANGUMI_BOUND,
    BANGUMI_UNBOUND,
}

internal enum class CustomListOverviewSort {
    DEFAULT,
    UNREAD_DESC,
    RECENT_SYNC,
    NAME_ASC,
    SCORE_DESC,
}

internal val BOOKSHELF_GRID_COLUMNS = 2..4

internal data class BookshelfDisplaySettings(
    val layoutMode: BookshelfLayoutMode = BookshelfLayoutMode.COMPACT_GRID,
    val gridColumns: Int = 3,
    val showUnreadBadge: Boolean = true,
    val showDownloadedBadge: Boolean = true,
    val filter: BookshelfFilter = BookshelfFilter.ALL,
    val sort: CustomListOverviewSort = CustomListOverviewSort.DEFAULT,
)
