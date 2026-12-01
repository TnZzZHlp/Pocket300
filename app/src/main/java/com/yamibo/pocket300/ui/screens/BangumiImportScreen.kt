package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiCollectionItem
import com.yamibo.pocket300.data.BangumiCollectionImporter
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.Loading
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ScrollableEmptyState
import com.yamibo.pocket300.ui.components.LocalSearchField
import com.yamibo.pocket300.ui.components.matchesLocalSearch
import com.yamibo.pocket300.ui.load
import kotlinx.coroutines.launch

@Composable
internal fun BangumiImportScreen(
    session: BangumiSession,
    importer: BangumiCollectionImporter,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onImported: () -> Unit,
) {
    val account by session.account.collectAsState()
    val userId = account?.user?.userId
    if (userId == null) {
        ScreenScaffold(title = stringResource(R.string.bangumi_import_title), onBack = onBack) { padding ->
            ScrollableEmptyState(
                modifier = Modifier.padding(padding),
                title = stringResource(R.string.bangumi_import_sign_in_required),
                message = "",
                onRetry = onOpenSettings,
                actionLabel = stringResource(R.string.bangumi_import_open_settings),
            )
        }
    } else {
        key(userId) {
            BangumiImportContent(importer, onBack, onOpenSettings, onImported)
        }
    }
}

@Composable
private fun BangumiImportContent(
    importer: BangumiCollectionImporter,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onImported: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var subjectType by rememberSaveable { mutableStateOf<Int?>(1) }
    var collectionType by rememberSaveable { mutableStateOf<Int?>(3) }
    var query by rememberSaveable { mutableStateOf("") }
    var includeAliases by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Map<Int, BangumiCollectionItem>>(emptyMap()) }
    var boundIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var progress by remember { mutableStateOf<BangumiImportProgress?>(null) }
    val importing = progress != null

    val pagination = remember(subjectType, collectionType) { BangumiImportPagination() }
    LaunchedEffect(pagination, pagination.request) {
        val request = pagination.request
        when (val result = load {
            if (request.offset == 0) {
                boundIds = importer.loadBoundSubjectIds()
                selected = selected - boundIds
            }
            importer.loadCollections(subjectType, collectionType, offset = request.offset)
        }) {
            is LoadState.Ready -> {
                val page = result.value
                pagination.entries = (pagination.entries + page.data).distinctBy { it.subjectId }
                pagination.nextOffset = page.nextOffset?.takeIf { it > request.offset }
            }
            is LoadState.Failed -> pagination.failed = true
            LoadState.Loading -> Unit
        }
        pagination.loading = false
    }

    val visible = remember(pagination.entries, query) {
        pagination.entries.filter { matchesLocalSearch(query, it.subject.nameCn, it.subject.name) }
    }
    val selectable = remember(visible, boundIds) { visible.filterNot { it.subjectId in boundIds } }
    val allVisibleSelected = selectable.isNotEmpty() && selectable.all { it.subjectId in selected }

    fun importSelected() {
        if (progress != null || selected.isEmpty()) return
        val batch = selected.values.toList()
        val useAliases = includeAliases
        progress = BangumiImportProgress(0, batch.size)
        scope.launch {
            try {
                val result = importer.importSelected(batch, useAliases) { completed, total ->
                    progress = BangumiImportProgress(completed, total)
                }
                val message = if (result.skippedCount == 0 && result.failedCount == 0) {
                    resources.getString(R.string.bangumi_import_success, result.importedCount)
                } else {
                    resources.getString(
                        R.string.bangumi_import_result,
                        result.importedCount, result.skippedCount, result.failedCount,
                    )
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                if (result.importedCount > 0 || result.failedCount == 0) onImported()
            } finally {
                progress = null
            }
        }
    }

    BackHandler(enabled = importing) {}
    ScreenScaffold(
        title = stringResource(R.string.bangumi_import_title),
        onBack = if (importing) null else onBack,
        onSettings = if (!importing && pagination.failed) onOpenSettings else null,
        bottomBar = {
            BangumiImportActions(
                includeAliases = includeAliases,
                onIncludeAliasesChange = { includeAliases = it },
                selectedCount = selected.size,
                canSelectVisible = selectable.isNotEmpty(),
                allVisibleSelected = allVisibleSelected,
                onSelectVisible = {
                    val visibleItems = selectable.associateBy { it.subjectId }
                    selected = if (allVisibleSelected) selected - visibleItems.keys else selected + visibleItems
                },
                progress = progress,
                onImport = ::importSelected,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            BangumiImportFilters(
                subjectType = subjectType,
                collectionType = collectionType,
                enabled = !importing,
                onSubjectTypeChange = { subjectType = it },
                onCollectionTypeChange = { collectionType = it },
            )
            LocalSearchField(
                query = query,
                label = stringResource(R.string.bangumi_search_keyword),
                onQueryChange = { query = it },
                autoFocus = false,
            )
            key(pagination) {
                LazyColumn(Modifier.weight(1f)) {
                    items(visible, key = { it.subjectId }) { item ->
                        val bound = item.subjectId in boundIds
                        BangumiImportRow(
                            item = item,
                            bound = bound,
                            selected = item.subjectId in selected,
                            enabled = !importing && !bound,
                            onSelectedChange = { checked ->
                                selected = if (checked) {
                                    selected + (item.subjectId to item)
                                } else {
                                    selected - item.subjectId
                                }
                            },
                        )
                    }
                    item {
                        Box(
                            Modifier.fillMaxWidth().padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                pagination.loading -> Loading(Modifier.padding(12.dp))
                                pagination.failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(stringResource(R.string.bangumi_import_load_failed))
                                    TextButton(onClick = pagination::retry, enabled = !importing) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (visible.isEmpty()) Text(stringResource(R.string.bangumi_no_results))
                                    pagination.nextOffset?.let { next ->
                                        TextButton(
                                            onClick = { pagination.load(next) },
                                            enabled = !importing,
                                        ) {
                                            Text(stringResource(R.string.bangumi_import_load_more))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class BangumiImportPageRequest(val offset: Int, val attempt: Int = 0)

private class BangumiImportPagination {
    var request by mutableStateOf(BangumiImportPageRequest(0))
        private set
    var entries by mutableStateOf<List<BangumiCollectionItem>>(emptyList())
    var nextOffset by mutableStateOf<Int?>(null)
    var loading by mutableStateOf(true)
    var failed by mutableStateOf(false)

    fun retry() = requestPage(request.copy(attempt = request.attempt + 1))

    fun load(offset: Int) = requestPage(BangumiImportPageRequest(offset))

    private fun requestPage(next: BangumiImportPageRequest) {
        if (loading) return
        failed = false
        loading = true
        request = next
    }
}
