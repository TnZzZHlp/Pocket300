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
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.BangumiCollectionImporter
import com.yamibo.pocket300.data.BangumiImportCandidate
import com.yamibo.pocket300.data.BangumiSession
import com.yamibo.pocket300.ui.BookshelfCoverThumbnailWidth
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.components.LocalSearchMatcher
import com.yamibo.pocket300.ui.icons.AutoStories
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var searchKeyword by rememberSaveable { mutableStateOf("") }
    var collectionQuery by rememberSaveable { mutableStateOf("") }
    var includeAliases by rememberSaveable { mutableStateOf(false) }
    val collectionAccountId = if (myCollections) account?.user?.userId else null
    val needsSignIn = myCollections && collectionAccountId == null
    val selected = remember(myCollections, collectionAccountId) { BangumiImportSelection() }
    var boundIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val progress = remember { mutableStateOf<BangumiImportProgress?>(null) }
    val importing by remember { derivedStateOf { progress.value != null } }

    val pagination = remember(importer, myCollections, collectionAccountId, subjectType, collectionType, searchKeyword) {
        BangumiImportPagination()
    }
    LaunchedEffect(importer, pagination, pagination.request) {
        if (needsSignIn) return@LaunchedEffect
        val offset = pagination.request.offset
        when (val result = load {
            if (offset == 0) {
                boundIds = importer.loadBoundSubjectIds()
                selected.removeBound(boundIds)
            }
            if (myCollections) {
                importer.loadMyCollections(subjectType, collectionType, offset = offset)
            } else {
                importer.browseAllSubjects(searchKeyword, subjectType, offset = offset)
            }
        }) {
            is LoadState.Ready -> {
                val page = result.value
                pagination.append(page.data)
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
    val allVisibleSelected by remember(selectable, selected) {
        derivedStateOf {
            selectable.isNotEmpty() && selected.count >= selectable.size && selectable.all { it.subjectId in selected }
        }
    }

    fun importSelected() {
        if (importing || selected.count == 0) return
        val batch = selected.batch()
        val useAliases = includeAliases
        focusManager.clearFocus()
        progress.value = BangumiImportProgress(0, batch.size)
        scope.launch {
            try {
                val result = importer.importCandidates(batch, useAliases) { completed, total ->
                    progress.value = BangumiImportProgress(completed, total)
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
                progress.value = null
            }
        }
    }

    BackHandler(enabled = importing) {}
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            BangumiImportTopBar(
                searchKeyword = searchKeyword,
                collectionQuery = collectionQuery,
                debounceCollections = entries.size >= 100,
                myCollections = myCollections,
                grid = grid,
                enabled = !importing,
                searchEnabled = !importing && !needsSignIn,
                onBack = onBack,
                onCollectionQueryChange = { collectionQuery = it },
                onSearch = { searchKeyword = it },
                onToggleLayout = { grid = !grid },
            )
        },
        bottomBar = {
            val reducedMotion = rememberReducedMotion()
            AnimatedVisibility(
                visible = selected.count > 0 || importing,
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
                    selectedCount = selected.count,
                    canSelectVisible = selectable.isNotEmpty(),
                    allVisibleSelected = allVisibleSelected,
                    onSelectVisible = {
                        val checked = !allVisibleSelected
                        selectable.forEach { selected.setSelected(it, checked) }
                    },
                    onClearSelection = selected::clear,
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
                        selected = selected,
                        enabled = !importing,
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
    selected: BangumiImportSelection,
    enabled: Boolean,
) {
    val gridState = rememberLazyGridState()
    LaunchedEffect(localQuery) {
        if (localQuery != null) gridState.requestScrollToItem(0)
    }
    val placeholderIcon = rememberVectorPainter(Icons.Rounded.AutoStories)
    val columns = if (grid) 3 else 1
    val gridPadding = 12.dp
    val spacing = 8.dp
    val thumbnailWidth = if (grid) {
        val availableWidth = LocalWindowInfo.current.containerDpSize.width - gridPadding * 2 - spacing * (columns - 1)
        maxOf(BookshelfCoverThumbnailWidth, availableWidth / columns)
    } else {
        52.dp
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(gridPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        items(visible, key = { it.subjectId }, contentType = { grid }) { item ->
            val bound = item.subjectId in boundIds
            val checked by remember(selected, item.subjectId, bound) { selected.checkedState(item.subjectId, bound) }
            val onToggle: (Boolean) -> Unit = { selected.setSelected(item, it) }
            if (grid) {
                BangumiImportCoverCard(item, bound, checked, enabled, placeholderIcon, thumbnailWidth, onToggle)
            } else {
                BangumiImportRow(item, bound, checked, enabled, placeholderIcon, thumbnailWidth, onToggle)
            }
        }
        val next = pagination.nextOffset
        if (pagination.loading || pagination.failed || visible.isEmpty() || next != null) {
            item(key = "footer", contentType = "footer", span = { GridItemSpan(maxLineSpan) }) {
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

internal class BangumiImportSelection {
    private val selected = mutableStateMapOf<Int, BangumiImportCandidate>()
    private val order = linkedSetOf<Int>()

    val count by derivedStateOf { selected.size }

    fun checkedState(subjectId: Int, bound: Boolean) = derivedStateOf { !bound && subjectId in selected }

    operator fun contains(subjectId: Int): Boolean = subjectId in selected

    fun setSelected(item: BangumiImportCandidate, checked: Boolean) {
        if (checked) {
            selected[item.subjectId] = item
            order.add(item.subjectId)
        } else {
            selected.remove(item.subjectId)
            order.remove(item.subjectId)
        }
    }

    fun removeBound(boundIds: Set<Int>) {
        order.removeAll(boundIds)
        selected.keys.removeAll(boundIds)
    }

    fun clear() {
        selected.clear()
        order.clear()
    }

    fun batch(): List<BangumiImportCandidate> = order.map { selected.getValue(it) }
}

private data class BangumiImportPageRequest(val offset: Int, val attempt: Int = 0)

private class BangumiImportPagination {
    var request by mutableStateOf(BangumiImportPageRequest(0))
        private set
    private val subjectIds = HashSet<Int>()
    var entries by mutableStateOf<List<BangumiImportCandidate>>(emptyList())
        private set
    var nextOffset by mutableStateOf<Int?>(null)
    var loading by mutableStateOf(true)
    var failed by mutableStateOf(false)

    suspend fun append(page: List<BangumiImportCandidate>) {
        val previous = entries
        entries = withContext(Dispatchers.Default) {
            val added = page.filter { subjectIds.add(it.subjectId) }
            if (added.isEmpty()) previous else previous + added
        }
    }

    fun retry() = requestPage(request.copy(attempt = request.attempt + 1))

    fun load(offset: Int) = requestPage(BangumiImportPageRequest(offset))

    private fun requestPage(next: BangumiImportPageRequest) {
        if (loading) return
        failed = false
        loading = true
        request = next
    }
}
