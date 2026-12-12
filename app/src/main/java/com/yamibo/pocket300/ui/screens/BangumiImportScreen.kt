package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.BangumiCollectionImporter
import com.yamibo.pocket300.data.BangumiImportCandidate
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.components.LocalSearchMatcher
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

@Composable
internal fun BangumiImportScreen(
    session: BangumiSession,
    importer: BangumiCollectionImporter,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onImported: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val account by session.account.collectAsState()
    var myCollections by rememberSaveable { mutableStateOf(false) }
    var subjectType by rememberSaveable { mutableStateOf<Int?>(1) }
    var collectionType by rememberSaveable { mutableStateOf<Int?>(3) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var searchDraft by rememberSaveable { mutableStateOf("") }
    var searchKeyword by rememberSaveable { mutableStateOf("") }
    var collectionQuery by rememberSaveable { mutableStateOf("") }
    var includeAliases by rememberSaveable { mutableStateOf(false) }
    val collectionAccountId = if (myCollections) account?.user?.userId else null
    val needsSignIn = myCollections && collectionAccountId == null
    var selected by remember(myCollections, collectionAccountId) {
        mutableStateOf<Map<Int, BangumiImportCandidate>>(emptyMap())
    }
    var boundIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var progress by remember { mutableStateOf<BangumiImportProgress?>(null) }
    val importing = progress != null

    val pagination = remember(importer, myCollections, collectionAccountId, subjectType, collectionType, searchKeyword) {
        BangumiImportPagination()
    }
    LaunchedEffect(importer, pagination, pagination.request) {
        if (needsSignIn) return@LaunchedEffect
        val offset = pagination.request.offset
        when (val result = load {
            if (offset == 0) {
                boundIds = importer.loadBoundSubjectIds()
                selected = selected - boundIds
            }
            if (myCollections) {
                importer.loadMyCollections(subjectType, collectionType, offset = offset)
            } else {
                importer.browseAllSubjects(searchKeyword, subjectType, offset = offset)
            }
        }) {
            is LoadState.Ready -> {
                val page = result.value
                pagination.entries = (pagination.entries + page.data).distinctBy { it.subjectId }
                pagination.nextOffset = page.nextOffset?.takeIf { it > offset }
            }
            is LoadState.Failed -> pagination.failed = true
            LoadState.Loading -> Unit
        }
        pagination.loading = false
    }

    val entries = pagination.entries
    val visible = remember(entries, myCollections, collectionQuery) {
        if (myCollections && collectionQuery.isNotBlank()) {
            val matcher = LocalSearchMatcher(collectionQuery)
            entries.filter { matcher.matches(it.nameCn, it.name) }
        } else {
            entries
        }
    }
    val selectable = remember(visible, boundIds) { visible.filterNot { it.subjectId in boundIds } }
    val currentSelection = selected
    val allVisibleSelected = remember(selectable, currentSelection) {
        selectable.isNotEmpty() && selectable.all { it.subjectId in currentSelection }
    }

    fun importSelected() {
        if (progress != null || selected.isEmpty()) return
        val batch = selected.values.toList()
        val useAliases = includeAliases
        focusManager.clearFocus()
        progress = BangumiImportProgress(0, batch.size)
        scope.launch {
            try {
                val result = importer.importCandidates(batch, useAliases) { completed, total ->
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
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            BangumiImportTopBar(
                query = if (myCollections) collectionQuery else searchDraft,
                myCollections = myCollections,
                grid = grid,
                enabled = !importing,
                searchEnabled = !importing && !needsSignIn,
                canClear = if (myCollections) collectionQuery.isNotEmpty()
                    else searchDraft.isNotEmpty() || searchKeyword.isNotEmpty(),
                onBack = onBack,
                onQueryChange = { if (myCollections) collectionQuery = it else searchDraft = it },
                onSearch = { if (!myCollections) searchKeyword = searchDraft.trim() },
                onClear = {
                    if (myCollections) {
                        collectionQuery = ""
                    } else {
                        searchDraft = ""
                        searchKeyword = ""
                    }
                },
                onToggleLayout = { grid = !grid },
            )
        },
        bottomBar = {
            val reducedMotion = rememberReducedMotion()
            AnimatedVisibility(
                visible = selected.isNotEmpty() || importing,
                enter = if (reducedMotion) {
                    fadeIn(PocketMotion.enterTween())
                } else {
                    slideInVertically(PocketMotion.offsetEnterTween(), initialOffsetY = { it }) +
                        fadeIn(PocketMotion.enterTween())
                },
                exit = if (reducedMotion) {
                    fadeOut(PocketMotion.exitTween())
                } else {
                    slideOutVertically(PocketMotion.offsetExitTween(), targetOffsetY = { it }) +
                        fadeOut(PocketMotion.exitTween())
                },
            ) {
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
                    onClearSelection = { selected = emptyMap() },
                    progress = progress,
                    onImport = ::importSelected,
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            BangumiImportFilters(
                myCollections = myCollections,
                subjectType = subjectType,
                collectionType = collectionType,
                enabled = !importing,
                onMyCollectionsChange = {
                    focusManager.clearFocus()
                    myCollections = it
                },
                onSubjectTypeChange = { subjectType = it },
                onCollectionTypeChange = { collectionType = it },
            )
            if (needsSignIn) {
                BangumiImportSignIn(onOpenSettings)
            } else {
                key(pagination) {
                    BangumiImportResults(
                        visible = visible,
                        pagination = pagination,
                        localQuery = collectionQuery.takeIf { myCollections },
                        grid = grid,
                        boundIds = boundIds,
                        selectedIds = selected.keys,
                        enabled = !importing,
                        onSelectedChange = { item, checked ->
                            selected = if (checked) selected + (item.subjectId to item)
                                else selected - item.subjectId
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BangumiImportResults(
    visible: List<BangumiImportCandidate>,
    pagination: BangumiImportPagination,
    localQuery: String?,
    grid: Boolean,
    boundIds: Set<Int>,
    selectedIds: Set<Int>,
    enabled: Boolean,
    onSelectedChange: (BangumiImportCandidate, Boolean) -> Unit,
) {
    val gridState = rememberLazyGridState()
    LaunchedEffect(localQuery) {
        if (localQuery != null) gridState.requestScrollToItem(0)
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (grid) 3 else 1),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(visible, key = { it.subjectId }) { item ->
            val bound = item.subjectId in boundIds
            val checked = item.subjectId in selectedIds && !bound
            val onToggle: (Boolean) -> Unit = { onSelectedChange(item, it) }
            if (grid) {
                BangumiImportCoverCard(item, bound, checked, enabled, onToggle)
            } else {
                BangumiImportRow(item, bound, checked, enabled, onToggle)
            }
        }
        val next = pagination.nextOffset
        if (pagination.loading || pagination.failed || visible.isEmpty() || next != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                BangumiImportPageFooter(
                    loading = pagination.loading,
                    failed = pagination.failed,
                    empty = visible.isEmpty(),
                    hasNextPage = next != null,
                    enabled = enabled,
                    onRetry = pagination::retry,
                    onLoadMore = { next?.let(pagination::load) },
                )
            }
        }
    }
}

private data class BangumiImportPageRequest(val offset: Int, val attempt: Int = 0)

private class BangumiImportPagination {
    var request by mutableStateOf(BangumiImportPageRequest(0))
        private set
    var entries by mutableStateOf<List<BangumiImportCandidate>>(emptyList())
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
