package com.yamibo.pocket300.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import com.yamibo.pocket300.ui.icons.AutoStories
import com.yamibo.pocket300.ui.icons.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GetForumThreadsInput
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.data.CustomListAutoDownloadCoordinator
import com.yamibo.pocket300.data.CustomListAutoRefreshScheduler
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.CustomListRefreshEvents
import com.yamibo.pocket300.data.CustomListRepository
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.ui.BookshelfCoverThumbnailWidth
import com.yamibo.pocket300.ui.BookshelfFilter
import com.yamibo.pocket300.ui.BookshelfLayoutMode
import com.yamibo.pocket300.ui.BookshelfPreferences
import com.yamibo.pocket300.ui.CustomListOverviewSort
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.rememberDownloadedThreadIds
import com.yamibo.pocket300.ui.rememberReadingHistoryEntries
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ScrollableEmptyState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.CustomListOverviewLoadingSkeleton
import com.yamibo.pocket300.ui.components.LocalSearchField
import com.yamibo.pocket300.ui.components.LocalSearchMatcher
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.tabContentPadding
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
internal data class BulkRefreshProgress(val index: Int, val total: Int, val list: CustomThreadList)

internal fun shouldShowBookshelfPullRefreshIndicator(
    refreshingLists: Boolean,
    bulkRefreshProgress: BulkRefreshProgress?,
): Boolean = refreshingLists && bulkRefreshProgress == null

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ListScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    scrollToTopTrigger: Int = 0,
    canModifyAndSync: Boolean = true,
    onCreate: () -> Unit,
    onImportBangumi: () -> Unit,
    onEdit: (Long) -> Unit,
    onDownload: (CustomThreadList) -> Unit,
    onOpen: (CustomThreadList) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val database = remember(context) { CustomListDatabase.getInstance(context) }
    val coverCache = (context.applicationContext as? Pocket300Application)?.bookshelfCoverCache
    val historyDatabase = remember(context) { ReadingHistoryDatabase.getInstance(context) }
    val downloadManager = remember(context) { ThreadDownloadManager.getInstance(context.applicationContext) }
    val repository = remember(database, downloadManager) {
        val autoDownload = CustomListAutoDownloadCoordinator(database, downloadManager) { threadId ->
            api.posts.getThreadPosts(GetThreadPostsInput(threadId)).thread
        }
        CustomListRepository(
            database = database,
            searchApi = api.search,
            loadSubforumIds = { forumId ->
                api.threads.getForumThreads(GetForumThreadsInput(forumId = forumId, page = 1, pageSize = 1))
                    .subforums.map { it.id }
            },
            onNewThreadsForAutoDownload = autoDownload::enqueueNewThreads,
        )
    }
    val refreshScheduler = remember(database, repository) {
        CustomListAutoRefreshScheduler(
            loadLists = { withContext(Dispatchers.IO) { database.getLists() } },
            refresh = { list -> repository.refresh(list) },
        )
    }
    val preferences = remember(context) { BookshelfPreferences(context) }
    var settings by remember(preferences) { mutableStateOf(preferences.load()) }
    var displaySheetOpen by rememberSaveable { mutableStateOf(false) }
    var createMenuOpen by remember { mutableStateOf(false) }
    val listCount by database.listCount.collectAsState()
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val readThreadIds = rememberReadingHistoryEntries().keys
    val activeRefreshListId by CustomListRefreshEvents.activeListId.collectAsState()
    val downloadedThreadIds = rememberDownloadedThreadIds()
    var reload by remember { mutableIntStateOf(0) }
    var refreshingLists by remember { mutableStateOf(false) }
    var bulkRefreshProgress by remember { mutableStateOf<BulkRefreshProgress?>(null) }
    var refreshingSingleListId by remember { mutableStateOf<Long?>(null) }
    var refreshErrorMessage by remember { mutableStateOf<String?>(null) }
    var state: LoadState<List<CustomListOverviewItem>> by remember { mutableStateOf(LoadState.Loading) }

    suspend fun loadOverview(): List<CustomListOverviewItem> = withContext(Dispatchers.IO) {
        val threadIdsByList = database.getThreadIdsByList()
        val lists = database.getLists()
        coverCache?.maintainSavedCovers(
            activeUrls = database::getActiveBangumiCoverUrls,
            prefetchUrls = lists.mapNotNull { it.bangumi?.coverUrl },
        )
        lists.map { list -> CustomListOverviewItem(list, threadIdsByList[list.id].orEmpty()) }
    }

    fun refreshAll() {
        val lists = (state as? LoadState.Ready)?.value.orEmpty().map { it.list }
        if (!canModifyAndSync || refreshingLists || refreshingSingleListId != null || lists.isEmpty()) return
        refreshingLists = true
        bulkRefreshProgress = BulkRefreshProgress(1, lists.size, lists.first())
        refreshErrorMessage = null
        scope.launch {
            try {
                val failed = refreshScheduler.refreshAllLists(lists) { index, total, list ->
                    bulkRefreshProgress = BulkRefreshProgress(index, total, list)
                }
                if (failed.isNotEmpty()) {
                    refreshErrorMessage = resources.getString(
                        R.string.custom_list_refresh_all_partial_failure,
                        failed.size,
                        failed.joinToString("、") { it.bookshelfTitle() },
                    )
                }
                state = load { loadOverview() }
            } finally {
                refreshingLists = false
                bulkRefreshProgress = null
            }
        }
    }

    fun refreshSingle(list: CustomThreadList) {
        if (!canModifyAndSync || refreshingLists || refreshingSingleListId != null ||
            CustomListRefreshEvents.activeListId.value == list.id
        ) return
        refreshingSingleListId = list.id
        refreshErrorMessage = null
        scope.launch {
            try {
                repository.refresh(list)
                state = load { loadOverview() }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                refreshErrorMessage = error.message ?: resources.getString(R.string.custom_list_sync_failed)
            } finally {
                refreshingSingleListId = null
            }
        }
    }

    fun closeSearch() {
        searchActive = false
        searchQuery = ""
        gridState.requestScrollToItem(0)
    }

    BackHandler(enabled = searchActive, onBack = ::closeSearch)
    LaunchedEffect(reload, listCount) { state = load { loadOverview() } }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) gridState.animateScrollToItem(0)
    }
    LaunchedEffect(Unit) {
        CustomListRefreshEvents.refreshedListIds.collect {
            if (!refreshingLists && refreshingSingleListId == null) reload++
        }
    }

    val canRefresh = !refreshingLists && refreshingSingleListId == null
    val hasLists = (state as? LoadState.Ready)?.value.orEmpty().isNotEmpty()
    ScreenScaffold(
        title = stringResource(R.string.list_title),
        onRefresh = if (canModifyAndSync) ::refreshAll else null,
        isRefreshing = shouldShowBookshelfPullRefreshIndicator(refreshingLists, bulkRefreshProgress),
        onTopBarDoubleClick = { scope.launch { gridState.animateScrollToItem(0) } },
        actions = {
            IconButton(onClick = { if (searchActive) closeSearch() else searchActive = true }) {
                Icon(
                    if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                    stringResource(if (searchActive) R.string.bookshelf_close_search else R.string.bookshelf_search),
                )
            }
            IconButton(onClick = { displaySheetOpen = true }) {
                Icon(Icons.Rounded.Tune, stringResource(R.string.bookshelf_display_options))
            }
            if (canModifyAndSync) {
                IconButton(onClick = ::refreshAll, enabled = canRefresh && hasLists) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.bookshelf_refresh_all))
                }
            }
            Box {
                IconButton(onClick = { createMenuOpen = true }) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.custom_list_create))
                }
                DropdownMenu(expanded = createMenuOpen, onDismissRequest = { createMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bangumi_import_manual_create)) },
                        enabled = canModifyAndSync,
                        onClick = {
                            createMenuOpen = false
                            onCreate()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bangumi_import_entry)) },
                        onClick = {
                            createMenuOpen = false
                            onImportBangumi()
                        },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(tabContentPadding(padding))) {
            val reducedMotion = rememberReducedMotion()
            AnimatedVisibility(
                visible = searchActive,
                enter = PocketMotion.searchBarEnter(reducedMotion),
                exit = PocketMotion.searchBarExit(reducedMotion),
            ) {
                LocalSearchField(
                    query = searchQuery,
                    label = stringResource(R.string.bookshelf_search),
                    onQueryChange = {
                        searchQuery = it
                        gridState.requestScrollToItem(0)
                    },
                )
            }
            BulkRefreshStatus(bulkRefreshProgress)
            refreshErrorMessage?.let { message ->
                BookshelfRefreshError(message, onDismiss = { refreshErrorMessage = null })
            }
            LoadContent(
                state = state,
                padding = PaddingValues(),
                onRetry = { reload++ },
                failureMessage = (state as? LoadState.Failed)?.message.orEmpty(),
                loading = { CustomListOverviewLoadingSkeleton() },
                fadeContentChange = { !animatedVisibilityScope.transition.isRunning },
            ) { lists ->
                val filter = settings.filter
                val sort = settings.sort
                val filterReadIds = if (filter == BookshelfFilter.UNREAD) readThreadIds else emptySet()
                val filterDownloadIds = if (filter == BookshelfFilter.DOWNLOADED) downloadedThreadIds else emptySet()
                val unreadCounts = if (sort == CustomListOverviewSort.UNREAD_DESC) {
                    remember(lists, readThreadIds) { BookshelfUnreadCounts(readThreadIds) }
                } else null
                val matching = remember(lists, filterReadIds, filterDownloadIds, filter, searchQuery, unreadCounts) {
                    val filtered = filterBookshelfItems(lists, filterReadIds, filterDownloadIds, filter, unreadCounts)
                    val matcher = LocalSearchMatcher(searchQuery)
                    if (matcher.size == 0) filtered else filtered.filter { item ->
                        val list = item.list
                        val title = list.bookshelfTitle()
                        (0 until matcher.size).all { index ->
                            matcher.contains(list.name, index) ||
                                (title !== list.name && matcher.contains(title, index)) ||
                                matcher.contains(list.bangumi?.name.orEmpty(), index) ||
                                list.keywords.any { matcher.contains(it, index) }
                        }
                    }
                }
                val visibleLists = remember(matching, unreadCounts, sort) {
                    sortCustomListOverviewItems(matching, readThreadIds, sort, unreadCounts)
                }
                if (visibleLists.isEmpty()) {
                    val resetFilters = searchQuery.isNotBlank() || settings.filter != BookshelfFilter.ALL
                    val noMatches = lists.isNotEmpty()
                    ScrollableEmptyState(
                        title = stringResource(
                            if (noMatches) R.string.bookshelf_no_matches else R.string.custom_list_empty_title,
                        ),
                        message = if (noMatches) "" else stringResource(R.string.custom_list_empty_message),
                        onRetry = when {
                            noMatches && resetFilters -> ({
                                closeSearch()
                                settings = settings.copy(filter = BookshelfFilter.ALL)
                                preferences.save(settings)
                            })
                            !noMatches && canModifyAndSync -> onCreate
                            else -> null
                        },
                        actionLabel = stringResource(
                            if (noMatches) R.string.bookshelf_reset_filters else R.string.custom_list_create,
                        ),
                        secondaryAction = {
                            if (!noMatches) {
                                TextButton(onClick = onImportBangumi) {
                                    Text(stringResource(R.string.bangumi_import_entry))
                                }
                            }
                        },
                    )
                } else {
                    val isList = settings.layoutMode == BookshelfLayoutMode.LIST
                    val columns = if (isList) 1 else settings.gridColumns
                    val gridPadding = 12.dp
                    val columnSpacing = 8.dp
                    val coverThumbnailWidth = if (isList) BookshelfCoverThumbnailWidth else {
                        val gridWidth = LocalWindowInfo.current.containerDpSize.width
                        val availableWidth = gridWidth - gridPadding * 2 - columnSpacing * (columns - 1)
                        maxOf(BookshelfCoverThumbnailWidth, availableWidth / columns)
                    }
                    val placeholderIcon = rememberVectorPainter(Icons.Rounded.AutoStories)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        contentPadding = PaddingValues(horizontal = gridPadding, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(columnSpacing),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(visibleLists, key = { it.list.id }) { item ->
                            val list = item.list
                            val unreadCount = unreadCounts?.count(item) ?: remember(item.threadIds, readThreadIds) {
                                unreadCustomListThreadCount(item.threadIds, readThreadIds)
                            }
                            val downloadedCount = if (settings.showDownloadedBadge && downloadedThreadIds.isNotEmpty()) {
                                remember(item.threadIds, downloadedThreadIds) {
                                    item.threadIds.count { it in downloadedThreadIds }
                                }
                            } else 0
                            BookshelfCoverCard(
                                list = list,
                                settings = settings,
                                unreadCount = unreadCount,
                                downloadedCount = downloadedCount,
                                placeholderIcon = placeholderIcon,
                                refreshing = list.id == activeRefreshListId,
                                refreshEnabled = canRefresh && list.id != activeRefreshListId,
                                coverThumbnailWidth = coverThumbnailWidth,
                                coverModifier = with(sharedTransitionScope) {
                                    Modifier.sharedElement(
                                        rememberSharedContentState("custom-list-cover-${list.id}"),
                                        animatedVisibilityScope,
                                    )
                                },
                                onOpen = { onOpen(list) },
                                onRefresh = if (canModifyAndSync) ({ refreshSingle(list) }) else null,
                                onEdit = if (canModifyAndSync) ({ onEdit(list.id) }) else null,
                                onDownload = if (canModifyAndSync && item.threadIds.isNotEmpty()) {
                                    { onDownload(list) }
                                } else null,
                                onMarkAllRead = if (unreadCount > 0) {
                                    {
                                        scope.launch(Dispatchers.IO) {
                                            val unread = database.getThreads(list.id)
                                                .filter { it.threadId !in readThreadIds }
                                            historyDatabase.markRead(unread)
                                        }
                                    }
                                } else null,
                            )
                        }
                    }
                }
            }
        }
    }
    if (displaySheetOpen) {
        BookshelfDisplaySheet(settings, onChange = { updated ->
            if (updated.filter != settings.filter || updated.sort != settings.sort ||
                updated.layoutMode != settings.layoutMode
            ) {
                gridState.requestScrollToItem(0)
            }
            settings = updated
            preferences.save(updated)
        }, onDismiss = { displaySheetOpen = false })
    }
}

@Composable
private fun BulkRefreshStatus(progress: BulkRefreshProgress?) {
    if (progress == null) return
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(
                        R.string.custom_list_refresh_all_progress,
                        progress.index,
                        progress.total,
                        progress.list.bookshelfTitle(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun BookshelfRefreshError(message: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, stringResource(R.string.action_dismiss), modifier = Modifier.size(18.dp))
            }
        }
    }
}
