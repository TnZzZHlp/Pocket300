package com.yamibo.pocket300.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.BOOKSHELF_GRID_COLUMNS
import com.yamibo.pocket300.ui.BookshelfDisplaySettings
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.BookshelfLayoutMode
import com.yamibo.pocket300.ui.CustomListOverviewSort

private enum class BookshelfDisplayTab(@param:StringRes val label: Int) {
    FILTER(R.string.bookshelf_tab_filter),
    SORT(R.string.bookshelf_tab_sort),
    DISPLAY(R.string.bookshelf_tab_display),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfDisplaySheet(
    settings: BookshelfDisplaySettings,
    onChange: (BookshelfDisplaySettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(BookshelfDisplayTab.FILTER) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            BookshelfDisplayTab.entries.forEach { option ->
                Tab(selected = tab == option, onClick = { tab = option }, text = { Text(stringResource(option.label)) })
            }
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 24.dp),
        ) {
            when (tab) {
                BookshelfDisplayTab.FILTER -> RadioOptions(
                    BookshelfFilter.entries,
                    settings.filter,
                    BookshelfFilter::labelResource,
                ) { onChange(settings.copy(filter = it)) }
                BookshelfDisplayTab.SORT -> RadioOptions(
                    CustomListOverviewSort.entries,
                    settings.sort,
                    CustomListOverviewSort::labelResource,
                ) { onChange(settings.copy(sort = it)) }
                BookshelfDisplayTab.DISPLAY -> {
                    RadioOptions(BookshelfLayoutMode.entries, settings.layoutMode, BookshelfLayoutMode::labelResource) {
                        onChange(settings.copy(layoutMode = it))
                    }
                    if (settings.layoutMode != BookshelfLayoutMode.LIST) {
                        Text(
                            stringResource(R.string.bookshelf_grid_columns),
                            modifier = Modifier.padding(start = 24.dp, top = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(
                            Modifier.padding(horizontal = 24.dp).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BOOKSHELF_GRID_COLUMNS.forEach { columns ->
                                FilterChip(
                                    selected = settings.gridColumns == columns,
                                    onClick = { onChange(settings.copy(gridColumns = columns)) },
                                    label = { Text(columns.toString()) },
                                )
                            }
                        }
                    }
                    BadgeSwitch(R.string.bookshelf_show_unread_badge, settings.showUnreadBadge) {
                        onChange(settings.copy(showUnreadBadge = it))
                    }
                    BadgeSwitch(R.string.bookshelf_show_downloaded_badge, settings.showDownloadedBadge) {
                        onChange(settings.copy(showDownloadedBadge = it))
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> RadioOptions(options: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) {
    Column(Modifier.selectableGroup()) {
        options.forEach { option ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                RadioButton(option == selected, onClick = null)
                Text(stringResource(label(option)), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun BadgeSwitch(@StringRes label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null)
    }
}

private fun BookshelfLayoutMode.labelResource() = when (this) {
    BookshelfLayoutMode.COMPACT_GRID -> R.string.bookshelf_compact_grid
    BookshelfLayoutMode.COMFORTABLE_GRID -> R.string.bookshelf_comfortable_grid
    BookshelfLayoutMode.LIST -> R.string.bookshelf_list_view
}

private fun BookshelfFilter.labelResource() = when (this) {
    BookshelfFilter.ALL -> R.string.custom_list_read_all
    BookshelfFilter.UNREAD -> R.string.bookshelf_filter_unread
    BookshelfFilter.DOWNLOADED -> R.string.bookshelf_filter_downloaded
    BookshelfFilter.BANGUMI_BOUND -> R.string.bookshelf_filter_bound
    BookshelfFilter.BANGUMI_UNBOUND -> R.string.bookshelf_filter_unbound
}

private fun CustomListOverviewSort.labelResource() = when (this) {
    CustomListOverviewSort.DEFAULT -> R.string.custom_list_sort_default
    CustomListOverviewSort.UNREAD_DESC -> R.string.custom_list_sort_unread
    CustomListOverviewSort.RECENT_SYNC -> R.string.custom_list_sort_recent_sync
    CustomListOverviewSort.NAME_ASC -> R.string.custom_list_sort_name
    CustomListOverviewSort.SCORE_DESC -> R.string.bookshelf_sort_score
}
