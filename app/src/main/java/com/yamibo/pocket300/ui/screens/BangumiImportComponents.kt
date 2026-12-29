package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import com.yamibo.pocket300.ui.icons.Deselect
import androidx.compose.material.icons.rounded.FavoriteBorder
import com.yamibo.pocket300.ui.icons.GridView
import androidx.compose.material.icons.rounded.Search
import com.yamibo.pocket300.ui.icons.SelectAll
import com.yamibo.pocket300.ui.icons.ViewAgenda
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import kotlinx.coroutines.delay

private val collectionFilters: List<Pair<Int?, Int>> = listOf(3, 1, 2, 4, 5).map {
    it to checkNotNull(bangumiCollectionStatusLabel(it))
} + (null to R.string.bangumi_filter_all)

private val subjectFilters = listOf(
    1 to R.string.bangumi_import_book,
    2 to R.string.bangumi_filter_anime,
    null to R.string.bangumi_filter_all,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BangumiImportTopBar(
    searchKeyword: String,
    collectionQuery: String,
    debounceCollections: Boolean,
    myCollections: Boolean,
    grid: Boolean,
    enabled: Boolean,
    searchEnabled: Boolean,
    onBack: () -> Unit,
    onCollectionQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onToggleLayout: () -> Unit,
) {
    var searchDraft by rememberSaveable { mutableStateOf(searchKeyword) }
    var collectionDraft by rememberSaveable { mutableStateOf(collectionQuery) }
    val query = if (myCollections) collectionDraft else searchDraft
    val canClear = query.isNotEmpty() || (!myCollections && searchKeyword.isNotEmpty())
    LaunchedEffect(collectionDraft, debounceCollections) {
        if (collectionDraft == collectionQuery) return@LaunchedEffect
        if (debounceCollections && collectionDraft.isNotBlank()) delay(120)
        onCollectionQueryChange(collectionDraft)
    }
    val focusManager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val bodyMedium = MaterialTheme.typography.bodyMedium
    val textStyle = remember(bodyMedium, colors.onSurface) { bodyMedium.copy(color = colors.onSurface) }
    val cursorBrush = remember(colors.primary) { SolidColor(colors.primary) }
    val searchLabel = stringResource(
        if (myCollections) R.string.bangumi_import_search_collections else R.string.bangumi_import_search_subjects,
    )
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack, enabled = enabled) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
            }
        },
        title = {
            BasicTextField(
                value = query,
                onValueChange = { if (myCollections) collectionDraft = it else searchDraft = it },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = searchLabel },
                enabled = searchEnabled,
                singleLine = true,
                textStyle = textStyle,
                cursorBrush = cursorBrush,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (myCollections) onCollectionQueryChange(collectionDraft) else onSearch(searchDraft.trim())
                    focusManager.clearFocus()
                }),
                decorationBox = { innerTextField ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .background(colors.surfaceContainerHigh, CircleShape).padding(start = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        Box(Modifier.weight(1f).padding(end = if (canClear) 0.dp else 12.dp)) {
                            if (query.isEmpty()) {
                                Text(
                                    searchLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                        if (canClear) {
                            IconButton(
                                onClick = {
                                    if (myCollections) {
                                        collectionDraft = ""
                                    } else {
                                        searchDraft = ""
                                        onSearch("")
                                    }
                                },
                                enabled = searchEnabled,
                            ) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.bangumi_import_clear_search))
                            }
                        }
                    }
                },
            )
        },
        actions = {
            IconButton(onClick = onToggleLayout, enabled = enabled) {
                Icon(
                    if (grid) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                    stringResource(if (grid) R.string.bangumi_import_show_list else R.string.bangumi_import_show_grid),
                )
            }
        },
    )
}

@Composable
internal fun BangumiImportFilters(
    myCollections: Boolean,
    subjectType: Int?,
    collectionType: Int?,
    enabled: Boolean,
    onMyCollectionsChange: (Boolean) -> Unit,
    onSubjectTypeChange: (Int?) -> Unit,
    onCollectionTypeChange: (Int?) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "source") {
            FilterChip(
                selected = myCollections,
                onClick = { onMyCollectionsChange(!myCollections) },
                enabled = enabled,
                label = { Text(stringResource(R.string.bangumi_import_my_collections)) },
                leadingIcon = { Icon(Icons.Rounded.FavoriteBorder, null, Modifier.size(18.dp)) },
            )
        }
        if (myCollections) {
            item(key = "status") {
                BangumiImportFilterMenu(collectionFilters, collectionType, enabled, onCollectionTypeChange)
            }
        }
        item(key = "subject") {
            BangumiImportFilterMenu(subjectFilters, subjectType, enabled, onSubjectTypeChange)
        }
    }
}

@Composable
private fun BangumiImportFilterMenu(
    options: List<Pair<Int?, Int>>,
    selected: Int?,
    enabled: Boolean,
    onSelect: (Int?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { expanded = true },
            enabled = enabled,
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(options.first { it.first == selected }.second))
                    Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp))
                }
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
internal fun BangumiImportSignIn(onOpenSettings: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.bangumi_import_sign_in_required), textAlign = TextAlign.Center)
                Button(onClick = onOpenSettings) {
                    Text(stringResource(R.string.bangumi_import_open_settings))
                }
            }
        }
    }
}

@Composable
internal fun BangumiImportPageFooter(
    loading: Boolean,
    failed: Boolean,
    empty: Boolean,
    hasNextPage: Boolean,
    enabled: Boolean,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            loading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp))
            failed -> {
                Text(stringResource(R.string.bangumi_import_load_failed))
                TextButton(onClick = onRetry, enabled = enabled) { Text(stringResource(R.string.action_retry)) }
            }
            else -> {
                if (empty) Text(stringResource(R.string.bangumi_no_results))
                if (hasNextPage) {
                    TextButton(onClick = onLoadMore, enabled = enabled) {
                        Text(stringResource(R.string.bangumi_import_load_more))
                    }
                }
            }
        }
    }
}

internal data class BangumiImportProgress(val completed: Int, val total: Int)

@Composable
internal fun BangumiImportActions(
    includeAliases: Boolean,
    onIncludeAliasesChange: (Boolean) -> Unit,
    selectedCount: Int,
    canSelectVisible: Boolean,
    allVisibleSelected: Boolean,
    onSelectVisible: () -> Unit,
    onClearSelection: () -> Unit,
    progress: State<BangumiImportProgress?>,
    onImport: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val current = progress.value
            if (current != null) {
                Text(
                    stringResource(R.string.bangumi_import_progress, current.completed, current.total),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                LinearProgressIndicator(
                    progress = { current.completed.toFloat() / current.total },
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
            } else {
                IconButton(onClick = onClearSelection, enabled = selectedCount > 0) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.bangumi_import_clear_selection))
                }
                IconButton(onClick = onSelectVisible, enabled = canSelectVisible) {
                    Icon(
                        if (allVisibleSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                        stringResource(
                            if (allVisibleSelected) R.string.bangumi_import_clear_visible
                            else R.string.bangumi_import_select_visible,
                        ),
                    )
                }
                FilterChip(
                    selected = includeAliases,
                    onClick = { onIncludeAliasesChange(!includeAliases) },
                    label = {
                        Text(stringResource(R.string.bangumi_import_include_aliases), maxLines = 1)
                    },
                )
                Spacer(Modifier.weight(1f))
                Button(onClick = onImport, enabled = selectedCount > 0) {
                    Text(stringResource(R.string.bangumi_import_selected, selectedCount), maxLines = 1)
                }
            }
        }
    }
}
