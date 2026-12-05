package com.yamibo.pocket300.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.CustomListQuickReaderMode
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.ReaderMode

internal data class QuickReaderTarget(
    val targetFloor: Int,
    val targetPostIndex: Int,
    val mode: ReaderMode,
)

internal fun resolveQuickReaderTarget(
    list: CustomThreadList,
    lastReadFloor: Int?,
): QuickReaderTarget {
    val mode = when (list.quickReaderMode) {
        CustomListQuickReaderMode.TEXT -> ReaderMode.TEXT
        CustomListQuickReaderMode.IMAGES -> ReaderMode.IMAGES
    }
    val resumeFloor = lastReadFloor?.takeIf { list.quickReaderResumeLastFloor && it > 0 }
    return if (resumeFloor != null) {
        QuickReaderTarget(targetFloor = resumeFloor, targetPostIndex = 0, mode = mode)
    } else {
        QuickReaderTarget(
            targetFloor = 0,
            targetPostIndex = list.quickReaderPostIndex.coerceAtLeast(1),
            mode = mode,
        )
    }
}

internal fun hasNonDefaultBookshelfDetailFilterOrSort(
    readFilter: ThreadReadFilter,
    publicationOrder: ThreadPublicationOrder,
): Boolean = readFilter != ThreadReadFilter.UNREAD || publicationOrder != ThreadPublicationOrder.NEWEST_FIRST

private enum class BookshelfDetailSheetTab(@param:StringRes val label: Int) {
    FILTER(R.string.bookshelf_tab_filter),
    SORT(R.string.bookshelf_tab_sort),
    READER(R.string.bookshelf_detail_tab_reader),
}

private val QUICK_READER_POST_INDEX_PRESETS = listOf(1, 2, 3)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BookshelfDetailFilterSheet(
    readFilter: ThreadReadFilter,
    onReadFilterChange: (ThreadReadFilter) -> Unit,
    publicationOrder: ThreadPublicationOrder,
    onPublicationOrderChange: (ThreadPublicationOrder) -> Unit,
    counts: CustomListFilterCounts,
    quickReaderPostIndex: Int,
    quickReaderMode: CustomListQuickReaderMode,
    quickReaderResumeLastFloor: Boolean,
    onQuickReaderSettingsChange: (postIndex: Int, mode: CustomListQuickReaderMode, resumeLastFloor: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(BookshelfDetailSheetTab.FILTER) }
    var postIndexText by remember { mutableStateOf(quickReaderPostIndex.toString()) }
    LaunchedEffect(quickReaderPostIndex) {
        if (postIndexText.trim().toIntOrNull() != quickReaderPostIndex) {
            postIndexText = quickReaderPostIndex.toString()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            BookshelfDetailSheetTab.entries.forEach { option ->
                Tab(
                    selected = tab == option,
                    onClick = { tab = option },
                    text = { Text(stringResource(option.label)) },
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 24.dp),
        ) {
            when (tab) {
                BookshelfDetailSheetTab.FILTER -> {
                    val options = listOf(
                        ThreadReadFilter.UNREAD,
                        ThreadReadFilter.READ,
                        ThreadReadFilter.ALL,
                    )
                    Column(Modifier.selectableGroup()) {
                        options.forEach { filter ->
                            val labelText = when (filter) {
                                ThreadReadFilter.UNREAD -> if (counts.all > 0) {
                                    stringResource(R.string.custom_list_filter_unread_count, counts.unread)
                                } else {
                                    stringResource(R.string.custom_list_unread_only)
                                }
                                ThreadReadFilter.READ -> if (counts.all > 0) {
                                    stringResource(R.string.custom_list_filter_read_count, counts.read)
                                } else {
                                    stringResource(R.string.custom_list_read_only)
                                }
                                ThreadReadFilter.ALL -> if (counts.all > 0) {
                                    stringResource(R.string.custom_list_filter_all_count, counts.all)
                                } else {
                                    stringResource(R.string.custom_list_read_all)
                                }
                            }
                            SheetRadioRow(
                                label = labelText,
                                selected = readFilter == filter,
                                onClick = { onReadFilterChange(filter) },
                            )
                        }
                    }
                }
                BookshelfDetailSheetTab.SORT -> {
                    val options = listOf(
                        ThreadPublicationOrder.NEWEST_FIRST to R.string.custom_list_newest_first,
                        ThreadPublicationOrder.OLDEST_FIRST to R.string.custom_list_oldest_first,
                    )
                    Column(Modifier.selectableGroup()) {
                        options.forEach { (order, labelRes) ->
                            SheetRadioRow(
                                label = stringResource(labelRes),
                                selected = publicationOrder == order,
                                onClick = { onPublicationOrderChange(order) },
                            )
                        }
                    }
                }
                BookshelfDetailSheetTab.READER -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.bookshelf_quick_reader_mode),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = quickReaderMode == CustomListQuickReaderMode.TEXT,
                                onClick = {
                                    onQuickReaderSettingsChange(
                                        quickReaderPostIndex,
                                        CustomListQuickReaderMode.TEXT,
                                        quickReaderResumeLastFloor,
                                    )
                                },
                                label = { Text(stringResource(R.string.bookshelf_quick_reader_mode_text)) },
                            )
                            FilterChip(
                                selected = quickReaderMode == CustomListQuickReaderMode.IMAGES,
                                onClick = {
                                    onQuickReaderSettingsChange(
                                        quickReaderPostIndex,
                                        CustomListQuickReaderMode.IMAGES,
                                        quickReaderResumeLastFloor,
                                    )
                                },
                                label = { Text(stringResource(R.string.bookshelf_quick_reader_mode_images)) },
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Text(
                            stringResource(R.string.bookshelf_quick_reader_post_index),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            QUICK_READER_POST_INDEX_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = quickReaderPostIndex == preset,
                                    onClick = {
                                        postIndexText = preset.toString()
                                        onQuickReaderSettingsChange(
                                            preset,
                                            quickReaderMode,
                                            quickReaderResumeLastFloor,
                                        )
                                    },
                                    label = {
                                        Text(stringResource(R.string.bookshelf_quick_reader_post_index_preset, preset))
                                    },
                                )
                            }
                        }
                        val parsedPostIndex = postIndexText.trim().toIntOrNull()
                        val isInvalid = postIndexText.isNotBlank() && (parsedPostIndex == null || parsedPostIndex <= 0)
                        OutlinedTextField(
                            value = postIndexText,
                            onValueChange = { raw ->
                                postIndexText = raw
                                val valid = raw.trim().toIntOrNull()?.takeIf { it > 0 }
                                if (valid != null && valid != quickReaderPostIndex) {
                                    onQuickReaderSettingsChange(
                                        valid,
                                        quickReaderMode,
                                        quickReaderResumeLastFloor,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.bookshelf_quick_reader_post_index)) },
                            isError = isInvalid,
                            supportingText = {
                                Text(
                                    stringResource(
                                        if (isInvalid) R.string.bookshelf_quick_reader_post_index_invalid
                                        else R.string.bookshelf_quick_reader_post_index_hint,
                                    ),
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .toggleable(
                                    value = quickReaderResumeLastFloor,
                                    role = Role.Switch,
                                    onValueChange = { checked ->
                                        onQuickReaderSettingsChange(
                                            quickReaderPostIndex,
                                            quickReaderMode,
                                            checked,
                                        )
                                    },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    stringResource(R.string.bookshelf_quick_reader_resume_last_floor),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    stringResource(R.string.bookshelf_quick_reader_resume_last_floor_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = quickReaderResumeLastFloor, onCheckedChange = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
