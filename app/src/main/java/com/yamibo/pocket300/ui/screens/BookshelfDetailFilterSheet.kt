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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.CustomListQuickReaderMode
import com.yamibo.pocket300.data.CustomListQuickReaderNavigation
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.resolveEffectiveQuickReaderMode
import com.yamibo.pocket300.data.resolveEffectiveQuickReaderNavigation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal fun hasNonDefaultBookshelfDetailFilterOrSort(
    readFilter: ThreadReadFilter,
    publicationOrder: ThreadPublicationOrder,
): Boolean = readFilter != ThreadReadFilter.UNREAD || publicationOrder != ThreadPublicationOrder.NEWEST_FIRST

private enum class BookshelfDetailSheetTab(@param:StringRes val label: Int) {
    FILTER(R.string.bookshelf_tab_filter),
    SORT(R.string.bookshelf_tab_sort),
    READER(R.string.bookshelf_detail_tab_reader),
}

internal val QUICK_READER_POST_INDEX_PRESETS = listOf(1, 2, 3)
private val readFilterOptions = listOf(ThreadReadFilter.UNREAD, ThreadReadFilter.READ, ThreadReadFilter.ALL)
private val publicationOrderOptions = listOf(
    ThreadPublicationOrder.NEWEST_FIRST to R.string.custom_list_newest_first,
    ThreadPublicationOrder.OLDEST_FIRST to R.string.custom_list_oldest_first,
)
private val postIndexKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)

internal class QuickReaderPostIndexDraft(initialIndex: Int) {
    var text by mutableStateOf(initialIndex.toString())
    private var committedIndex = initialIndex

    val validIndex: Int? get() = text.trim().toIntOrNull()?.takeIf { it > 0 }

    fun sync(index: Int) {
        if (index == committedIndex) return
        committedIndex = index
        text = index.toString()
    }

    fun commit(onChange: (Int) -> Unit) {
        val index = validIndex ?: return
        if (index == committedIndex) return
        committedIndex = index
        onChange(index)
    }

    companion object {
        val Saver = listSaver<QuickReaderPostIndexDraft, Any>(
            save = { listOf(it.committedIndex, it.text) },
            restore = { saved -> QuickReaderPostIndexDraft(saved[0] as Int).apply { text = saved[1] as String } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BookshelfDetailFilterSheet(
    readFilter: ThreadReadFilter,
    onReadFilterChange: (ThreadReadFilter) -> Unit,
    publicationOrder: ThreadPublicationOrder,
    onPublicationOrderChange: (ThreadPublicationOrder) -> Unit,
    counts: CustomListFilterCounts,
    list: CustomThreadList,
    onQuickReaderSettingsChange: (CustomThreadList) -> Unit,
    onDismiss: () -> Unit,
) {
    val quickReaderPostIndex = list.quickReaderPostIndex
    val quickReaderMode = list.quickReaderMode
    val quickReaderResumeLastFloor = list.quickReaderResumeLastFloor

    fun updateQuickReader(
        postIndex: Int = quickReaderPostIndex,
        mode: CustomListQuickReaderMode = quickReaderMode,
        resumeLastFloor: Boolean = quickReaderResumeLastFloor,
        navigation: CustomListQuickReaderNavigation = list.quickReaderNavigation,
    ) {
        onQuickReaderSettingsChange(
            list.copy(
                quickReaderPostIndex = postIndex,
                quickReaderMode = mode,
                quickReaderResumeLastFloor = resumeLastFloor,
                quickReaderNavigation = navigation,
            ),
        )
    }

    var tab by rememberSaveable { mutableStateOf(BookshelfDetailSheetTab.FILTER) }
    val postIndexDraft = rememberSaveable(list.id, saver = QuickReaderPostIndexDraft.Saver) {
        QuickReaderPostIndexDraft(quickReaderPostIndex)
    }
    val commitPostIndex by rememberUpdatedState {
        postIndexDraft.commit { updateQuickReader(postIndex = it) }
    }
    LaunchedEffect(quickReaderPostIndex) {
        postIndexDraft.sync(quickReaderPostIndex)
    }
    LaunchedEffect(postIndexDraft) {
        snapshotFlow { postIndexDraft.text }.collectLatest { text ->
            delay(300)
            if (text == postIndexDraft.text) commitPostIndex()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            commitPostIndex()
            onDismiss()
        },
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
                    Column(Modifier.selectableGroup()) {
                        readFilterOptions.forEach { filter ->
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
                    Column(Modifier.selectableGroup()) {
                        publicationOrderOptions.forEach { (order, labelRes) ->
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
                        val navigation = list.quickReaderNavigation
                        val tags = list.bangumi?.tags
                        val effectiveMode = remember(quickReaderMode, navigation, tags, list.searchForumName) {
                            resolveEffectiveQuickReaderMode(list)
                        }
                        val effectiveNavigation = remember(quickReaderMode, navigation, tags, list.searchForumName) {
                            resolveEffectiveQuickReaderNavigation(list)
                        }
                        QuickReaderModePicker(
                            mode = quickReaderMode,
                            effectiveMode = effectiveMode,
                            onModeChange = { updateQuickReader(mode = it) },
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        QuickReaderNavigationPicker(
                            navigation = navigation,
                            effectiveNavigation = effectiveNavigation,
                            onNavigationChange = { updateQuickReader(navigation = it) },
                        )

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
                                        postIndexDraft.text = preset.toString()
                                        commitPostIndex()
                                    },
                                    label = {
                                        Text(stringResource(R.string.bookshelf_quick_reader_post_index_preset, preset))
                                    },
                                )
                            }
                        }
                        QuickReaderPostIndexField(postIndexDraft)

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .toggleable(
                                    value = quickReaderResumeLastFloor,
                                    role = Role.Switch,
                                    onValueChange = { updateQuickReader(resumeLastFloor = it) },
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
private fun QuickReaderPostIndexField(draft: QuickReaderPostIndexDraft) {
    val isInvalid = draft.text.isNotBlank() && draft.validIndex == null
    OutlinedTextField(
        value = draft.text,
        onValueChange = { draft.text = it },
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
        keyboardOptions = postIndexKeyboardOptions,
        singleLine = true,
    )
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
