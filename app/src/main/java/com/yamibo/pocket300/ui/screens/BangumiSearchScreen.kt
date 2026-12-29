package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiApi
import com.yamibo.pocket300.api.BangumiSubjectSearchItem
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.Loading
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val BANGUMI_SEARCH_RESULT_KEY = "bangumi_search_selected_binding"

private val searchKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)

private enum class BangumiSearchSubjectFilter(val label: Int, val types: List<Int>) {
    BOOK(R.string.bangumi_filter_book, listOf(1)),
    ANIME(R.string.bangumi_filter_anime, listOf(2)),
    ALL(R.string.bangumi_filter_all, emptyList()),
}

internal fun bangumiSearchDisplayTags(
    item: BangumiSubjectSearchItem,
    maxCount: Int = 6,
): List<String> = item.prioritizedTags(maxCount)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BangumiSearchScreen(
    api: BangumiApi,
    initialKeyword: String,
    onBack: () -> Unit,
    onSelected: (BangumiSubjectBinding) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var keyword by rememberSaveable { mutableStateOf(initialKeyword.trim()) }
    var filter by rememberSaveable { mutableStateOf(BangumiSearchSubjectFilter.BOOK) }
    var results by remember { mutableStateOf<List<BangumiSubjectSearchItem>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var searchGeneration by remember { mutableIntStateOf(0) }
    val busy = searching || selecting

    fun runSearch(targetKeyword: String = keyword, targetFilter: BangumiSearchSubjectFilter = filter) {
        val trimmed = targetKeyword.trim()
        if (selecting || trimmed.isEmpty()) return
        val generation = ++searchGeneration
        searching = true
        error = null
        scope.launch {
            try {
                val loaded = api.searchSubjects(trimmed, types = targetFilter.types)
                if (generation == searchGeneration) {
                    results = loaded
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                if (generation == searchGeneration) {
                    error = R.string.bangumi_search_failed
                }
            } finally {
                if (generation == searchGeneration) {
                    searching = false
                }
            }
        }
    }

    fun select(item: BangumiSubjectSearchItem) {
        if (selecting) return
        selecting = true
        error = null
        scope.launch {
            try {
                val detail = api.getSubjectDetail(item.id)
                onSelected(detail.toBinding(previous = null))
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = R.string.bangumi_detail_failed
                selecting = false
            }
        }
    }

    val latestSelect by rememberUpdatedState(::select)
    val onSelectResult = remember(focusManager) {
        { item: BangumiSubjectSearchItem ->
            focusManager.clearFocus()
            latestSelect(item)
        }
    }

    LaunchedEffect(Unit) {
        if (keyword.isNotBlank()) {
            runSearch()
        } else {
            focusRequester.requestFocus()
        }
    }

    Scaffold(
        topBar = {
            Column(Modifier.fillMaxWidth()) {
                BangumiSearchTopBar(
                    query = keyword,
                    enabled = !selecting,
                    canSearch = !selecting && keyword.isNotBlank(),
                    focusRequester = focusRequester,
                    onBack = onBack,
                    onQueryChange = {
                        keyword = it
                        error = null
                    },
                    onClear = {
                        keyword = ""
                        results = null
                        error = null
                        searchGeneration++
                        searching = false
                    },
                    onSearch = {
                        focusManager.clearFocus()
                        runSearch()
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PocketSpacing.screen, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BangumiSearchSubjectFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        enabled = !selecting,
                        onClick = {
                            if (filter != option) {
                                filter = option
                                error = null
                                if (keyword.isNotBlank()) {
                                    focusManager.clearFocus()
                                    runSearch(targetFilter = option)
                                } else {
                                    results = null
                                }
                            }
                        },
                        label = { Text(stringResource(option.label)) },
                    )
                }
            }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            error?.let { messageRes ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PocketSpacing.screen, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(messageRes),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (messageRes == R.string.bangumi_search_failed && keyword.isNotBlank()) {
                            TextButton(enabled = !busy, onClick = { runSearch() }) {
                                Text(stringResource(R.string.bangumi_retry))
                            }
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    searching && results == null -> Loading()
                    results == null -> EmptyState(
                        title = stringResource(R.string.bangumi_search_title),
                        message = stringResource(R.string.bangumi_search_prompt),
                        icon = Icons.Rounded.Search,
                    )
                    results.orEmpty().isEmpty() -> EmptyState(
                        title = stringResource(R.string.bangumi_no_results),
                        message = stringResource(R.string.bangumi_search_prompt),
                        icon = Icons.Rounded.Search,
                    )
                    else -> BangumiSearchResultsList(
                        results = results.orEmpty(),
                        enabled = !selecting,
                        onSelect = onSelectResult,
                    )
                }
            }
        }
    }
}

@Composable
private fun BangumiSearchResultsList(
    results: List<BangumiSubjectSearchItem>,
    enabled: Boolean,
    onSelect: (BangumiSubjectSearchItem) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PocketSpacing.screen, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(PocketSpacing.itemGap),
    ) {
        items(results, key = { it.id }, contentType = { "subject" }) { item ->
            BangumiSearchResultCard(
                item = item,
                enabled = enabled,
                onClick = { onSelect(item) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BangumiSearchTopBar(
    query: String,
    enabled: Boolean,
    canSearch: Boolean,
    focusRequester: FocusRequester,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val baseStyle = MaterialTheme.typography.bodyMedium
    val textStyle = remember(baseStyle, colors.onSurface) { baseStyle.copy(color = colors.onSurface) }
    val cursorBrush = remember(colors.primary) { SolidColor(colors.primary) }
    val searchLabel = stringResource(R.string.bangumi_import_search_subjects)
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
            }
        },
        title = {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = searchLabel },
                enabled = enabled,
                singleLine = true,
                textStyle = textStyle,
                cursorBrush = cursorBrush,
                keyboardOptions = searchKeyboardOptions,
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                decorationBox = { innerTextField ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .background(colors.surfaceContainerHigh, CircleShape)
                            .padding(start = 14.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurfaceVariant,
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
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
                        if (query.isNotEmpty()) {
                            IconButton(onClick = onClear, enabled = enabled) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.bangumi_import_clear_search),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                },
            )
        },
        actions = {
            TextButton(onClick = onSearch, enabled = canSearch) {
                Text(stringResource(R.string.bangumi_search))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BangumiSearchResultCard(
    item: BangumiSubjectSearchItem,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tags = bangumiSearchDisplayTags(item)
    val platformTag = remember(item.platform) { item.platform?.trim()?.takeIf(String::isNotEmpty) }
    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BangumiSubjectRow(item.coverUrl, item.nameCn, item.name) {
                val resources = LocalResources.current
                val metadata = remember(item.score, item.date, LocalConfiguration.current) {
                    buildList {
                        item.score?.let { add(resources.getString(R.string.bangumi_score, it)) }
                        item.date?.let { add(resources.getString(R.string.bangumi_release_date, it)) }
                    }.joinToString(resources.getString(R.string.bangumi_import_metadata_separator))
                }
                if (metadata.isNotEmpty()) BangumiSubjectMetadata(metadata)
                if (tags.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val colors = MaterialTheme.colorScheme
                        val tagShape = MaterialTheme.shapes.small
                        tags.forEach { tag ->
                            val isPlatform = tag == platformTag
                            Text(
                                text = tag,
                                modifier = Modifier
                                    .background(
                                        if (isPlatform) colors.secondaryContainer else colors.surfaceContainerHigh,
                                        tagShape,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                color = if (isPlatform) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isPlatform) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
