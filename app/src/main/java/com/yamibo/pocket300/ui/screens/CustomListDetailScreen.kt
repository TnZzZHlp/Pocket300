package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.Block
import androidx.compose.material.icons.rounded.Close
import com.yamibo.pocket300.ui.icons.DoneAll
import com.yamibo.pocket300.ui.icons.Download
import com.yamibo.pocket300.ui.icons.MarkAsUnread
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import com.yamibo.pocket300.ui.icons.SelectAll
import com.yamibo.pocket300.ui.icons.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.GetForumThreadsInput
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.data.BangumiTrackingRepository
import com.yamibo.pocket300.data.CustomListAutoDownloadCoordinator
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.CustomListRefreshEvents
import com.yamibo.pocket300.data.CustomListRefreshMode
import com.yamibo.pocket300.data.CustomListRepository
import com.yamibo.pocket300.data.CustomListSyncProgress
import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.data.download.ThreadDownloadRequest
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.ContentFadeInDurationMillis
import com.yamibo.pocket300.ui.ContentFadeOutDurationMillis
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LocalReadingHistory
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.LocalSearchField
import com.yamibo.pocket300.ui.components.ThreadCardContent
import com.yamibo.pocket300.ui.components.ThreadListLoadingSkeleton
import com.yamibo.pocket300.ui.components.threadCardBorder
import com.yamibo.pocket300.ui.components.threadCardColors
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun shouldUseTransparentBookshelfDetailTopBar(
    loading: Boolean,
    hasList: Boolean,
    selectionMode: Boolean,
    hasTopBanner: Boolean,
    isHeaderVisible: Boolean,
): Boolean = (loading || hasList) && !selectionMode && !hasTopBanner && isHeaderVisible

private enum class CustomListDetailPagePhase { LOADING, NOT_FOUND, READY }

private data class CustomListDisplayQueryKey(
    val threadsVersion: Long,
    val readThreadIds: Set<Int>,
    val readFilter: ThreadReadFilter,
    val publicationOrder: ThreadPublicationOrder,
    val today: LocalDate,
    val query: String,
)

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun CustomListDetailScreen(
    listId: Long,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    initialList: CustomThreadList? = null,
    canSyncAndEdit: Boolean = true,
    openDownloadDialog: Boolean = false,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenSettings: () -> Unit,
    onThread: (CustomListThread) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val database = remember(context) { CustomListDatabase.getInstance(context) }
    val historyDatabase = remember(context) { ReadingHistoryDatabase.getInstance(context) }
    val downloadRepository = remember(context) {
        ThreadDownloadManager.getInstance(context.applicationContext)
    }
    val autoDownloadCoordinator = remember(database, downloadRepository) {
        CustomListAutoDownloadCoordinator(
            database = database,
            downloadRepository = downloadRepository,
            loadThreadDetails = { threadId ->
                api.posts.getThreadPosts(GetThreadPostsInput(threadId)).thread
            },
        )
    }
    val repository = remember(database, autoDownloadCoordinator) {
        CustomListRepository(
            database = database,
            searchApi = api.search,
            loadSubforumIds = { forumId ->
                api.threads.getForumThreads(GetForumThreadsInput(forumId = forumId, page = 1, pageSize = 1))
                    .subforums.map { it.id }
            },
            onNewThreadsForAutoDownload = autoDownloadCoordinator::enqueueNewThreads,
        )
    }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val entranceFinished by rememberBookshelfEntranceFinished(listId, sharedTransitionScope, animatedVisibilityScope)
    val histories = LocalReadingHistory.current
    val readThreadIds = histories.keys
    val syncFailedMessage = stringResource(R.string.custom_list_sync_failed)
    val bulkActionFailedMessage = stringResource(R.string.custom_list_bulk_action_failed)
    var list by remember(listId) { mutableStateOf(initialList?.takeIf { it.id == listId }) }
    var loading by remember(listId) { mutableStateOf(list == null) }
    var displaySnapshot by remember(listId) { mutableStateOf(CustomListThreadsDisplaySnapshot()) }
    var threadsVersion by remember(listId) { mutableLongStateOf(0L) }
    var displayQueryKey by remember(listId) { mutableStateOf<CustomListDisplayQueryKey?>(null) }
    val hasThreads by remember(listId) { derivedStateOf { displaySnapshot.threads.isNotEmpty() } }
    val threadsPhase by remember(listId) {
        derivedStateOf { customListDetailThreadsPhase(entranceFinished, displaySnapshot.loaded) }
    }
    var hasShownThreadsContent by rememberSaveable(listId) { mutableStateOf(false) }
    var syncing by remember(listId) { mutableStateOf(false) }
    val syncProgress = remember(listId) { mutableStateOf<CustomListSyncProgress?>(null) }
    var error by remember(listId) { mutableStateOf<String?>(null) }
    var pendingExcludeThread by remember(listId) { mutableStateOf<CustomListThread?>(null) }
    var refreshMenuExpanded by remember(listId) { mutableStateOf(false) }
    var downloadDialogOpen by rememberSaveable(listId) {
        mutableStateOf(openDownloadDialog && canSyncAndEdit)
    }
    var bangumiSheetOpen by rememberSaveable(listId) { mutableStateOf(false) }
    var selectionMode by remember(listId) { mutableStateOf(false) }
    var selectedThreadIds by remember(listId) { mutableStateOf(emptySet<Int>()) }
    var selectionActionsMenuExpanded by remember(listId) { mutableStateOf(false) }
    var applyingSelectionAction by remember(listId) { mutableStateOf(false) }
    var downloadRepositoryReady by remember(downloadRepository) {
        mutableStateOf(downloadRepository.isInitialized)
    }
    val bulkDownloadProgress = remember(listId) {
        mutableStateOf<CustomListBulkDownloadProgress?>(null)
    }
    var readFilter by rememberSaveable(listId) { mutableStateOf(ThreadReadFilter.UNREAD) }
    var publicationOrder by rememberSaveable(listId) {
        mutableStateOf(ThreadPublicationOrder.NEWEST_FIRST)
    }
    var searchActive by rememberSaveable(listId) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(listId) { mutableStateOf("") }
    val displayQuery = if (searchActive) searchQuery else ""
    val today = remember { LocalDate.now() }
    val latestReadThreadIds by rememberUpdatedState(readThreadIds)
    val latestReadFilter by rememberUpdatedState(readFilter)
    val latestPublicationOrder by rememberUpdatedState(publicationOrder)
    val latestDisplayQuery by rememberUpdatedState(displayQuery)
    LaunchedEffect(listId) {
        snapshotFlow {
            if (!displaySnapshot.loaded) null else CustomListDisplayQueryKey(
                threadsVersion = threadsVersion,
                readThreadIds = latestReadThreadIds,
                readFilter = latestReadFilter,
                publicationOrder = latestPublicationOrder,
                today = today,
                query = latestDisplayQuery,
            )
        }.collectLatest { queryKey ->
            if (queryKey == null || displayQueryKey == queryKey) return@collectLatest
            val sourceThreads = displaySnapshot.threads
            val updated = withContext(Dispatchers.Default) {
                buildCustomListThreadsDisplaySnapshot(
                    threads = sourceThreads,
                    readThreadIds = queryKey.readThreadIds,
                    readFilter = queryKey.readFilter,
                    publicationOrder = queryKey.publicationOrder,
                    today = queryKey.today,
                    query = queryKey.query,
                )
            }
            displaySnapshot = updated
            displayQueryKey = queryKey
        }
    }
    val displayedThreadIds by remember(listId) {
        derivedStateOf {
            if (selectionMode || selectedThreadIds.isNotEmpty()) {
                displaySnapshot.displayedThreads.map(CustomListThread::threadId)
            } else {
                emptyList()
            }
        }
    }
    val selectedThreads by remember(listId) {
        derivedStateOf {
            if (selectedThreadIds.isEmpty()) emptyList()
            else selectedCustomListThreadsInDisplayOrder(displaySnapshot.displayedThreads, selectedThreadIds)
        }
    }

    suspend fun loadLocal(): CustomThreadList? = withContext(Dispatchers.IO) {
        val loaded = database.getList(listId)
        if (loaded == null) {
            withContext(Dispatchers.Main) {
                val nextVersion = threadsVersion + 1L
                list = null
                loading = false
                threadsVersion = nextVersion
                displaySnapshot = CustomListThreadsDisplaySnapshot(loaded = true)
                displayQueryKey = null
            }
            return@withContext null
        }
        withContext(Dispatchers.Main) {
            if (list == null) {
                list = loaded
                loading = false
            }
        }
        val loadedThreads = database.getThreads(listId)
        val snapshotReadThreadIds = latestReadThreadIds
        val snapshotReadFilter = latestReadFilter
        val snapshotPublicationOrder = latestPublicationOrder
        val snapshotQuery = latestDisplayQuery
        val snapshot = withContext(Dispatchers.Default) {
            buildCustomListThreadsDisplaySnapshot(
                threads = loadedThreads,
                readThreadIds = snapshotReadThreadIds,
                readFilter = snapshotReadFilter,
                publicationOrder = snapshotPublicationOrder,
                today = today,
                query = snapshotQuery,
            )
        }
        withContext(Dispatchers.Main) {
            val nextVersion = threadsVersion + 1L
            list = loaded
            loading = false
            threadsVersion = nextVersion
            displaySnapshot = snapshot
            displayQueryKey = CustomListDisplayQueryKey(
                threadsVersion = nextVersion,
                readThreadIds = snapshotReadThreadIds,
                readFilter = snapshotReadFilter,
                publicationOrder = snapshotPublicationOrder,
                today = today,
                query = snapshotQuery,
            )
        }
        loaded
    }

    val binding = list?.bangumi
    val bangumiSession = remember(context) {
        (context.applicationContext as Pocket300Application).bangumiSession
    }
    val bangumiAccount by bangumiSession.account.collectAsState()
    val trackingRepository = remember(bangumiSession, database) {
        BangumiTrackingRepository(bangumiSession, database)
    }

    LaunchedEffect(list?.id, binding?.subjectId, binding?.collectionSyncedAt, bangumiAccount?.user?.userId) {
        val currentBinding = binding ?: return@LaunchedEffect
        val userId = bangumiAccount?.user?.userId ?: return@LaunchedEffect
        if (currentBinding.collectionSyncedAt != null) return@LaunchedEffect
        try {
            trackingRepository.load(userId, listId, currentBinding.subjectId)
            loadLocal()
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            AppLogger.warn(TAG, failure) {
                "Could not auto-sync Bangumi collection for subject ${currentBinding.subjectId}"
            }
        }
    }

    if (bangumiSheetOpen && binding != null) {
        BangumiTrackingSheet(
            listId = listId,
            binding = binding,
            session = bangumiSession,
            repository = trackingRepository,
            onCollectionChanged = { loadLocal() },
            onOpenSettings = {
                bangumiSheetOpen = false
                onOpenSettings()
            },
            onDismiss = { bangumiSheetOpen = false },
        )
    }

    suspend fun performSync(
        target: CustomThreadList,
        mode: CustomListRefreshMode = CustomListRefreshMode.REGULAR,
    ) {
        error = null
        syncProgress.value = null
        runCatching {
            repository.refresh(target, mode) { syncProgress.value = it }
        }.onFailure { failure ->
            if (failure is CancellationException) throw failure
            AppLogger.warn(TAG, failure) {
                "Custom list $listId refresh failed; mode=$mode"
            }
            error = failure.message ?: syncFailedMessage
        }
        loadLocal()
        syncing = false
        syncProgress.value = null
    }

    suspend fun sync(
        target: CustomThreadList,
        mode: CustomListRefreshMode = CustomListRefreshMode.REGULAR,
    ) {
        if (syncing) return
        syncing = true
        performSync(target, mode)
    }

    fun exitSelectionMode() {
        selectionMode = false
        selectedThreadIds = emptySet()
        selectionActionsMenuExpanded = false
    }

    fun toggleSelection(threadId: Int) {
        selectedThreadIds = toggleThreadSelection(selectedThreadIds, threadId)
    }

    fun startSelection(threadId: Int) {
        selectionMode = true
        selectedThreadIds = selectedThreadIds + threadId
    }

    fun markSelectedReadState(read: Boolean) {
        val targets = selectedThreads.filter { (it.threadId in histories) != read }
        if (targets.isEmpty() || applyingSelectionAction) return
        applyingSelectionAction = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (read) historyDatabase.markRead(targets)
                    else historyDatabase.markUnread(targets.map(CustomListThread::threadId))
                }
                exitSelectionMode()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                AppLogger.error(TAG, failure) {
                    "Could not set read state ($read) for ${targets.size} selected custom-list threads"
                }
                error = failure.message ?: bulkActionFailedMessage
            } finally {
                applyingSelectionAction = false
            }
        }
    }

    fun excludeSelected() {
        val targetIds = selectedThreads.map(CustomListThread::threadId)
        if (targetIds.isEmpty() || applyingSelectionAction) return
        applyingSelectionAction = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { database.excludeThreads(listId, targetIds) }
                loadLocal()
                exitSelectionMode()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                AppLogger.error(TAG, failure) {
                    "Could not exclude ${targetIds.size} selected threads from custom list $listId"
                }
                error = failure.message ?: bulkActionFailedMessage
            } finally {
                applyingSelectionAction = false
            }
        }
    }

    fun downloadThreads(targets: List<CustomListThread>, fromSelection: Boolean = false) {
        if (
            targets.isEmpty() ||
            applyingSelectionAction ||
            !downloadRepositoryReady
        ) {
            return
        }
        applyingSelectionAction = true
        bulkDownloadProgress.value = CustomListBulkDownloadProgress(0, targets.size)
        error = null
        scope.launch {
            try {
                downloadRepository.awaitInitialized()
                val result = enqueueCustomListThreadDownloads(
                    threads = targets,
                    actionFor = { threadId ->
                        val status = downloadRepository.statuses.value[ThreadDownloadKey(threadId)]
                        customListBulkDownloadAction(
                            phase = status?.phase,
                            hasCompletedDownload = status?.completed != null,
                        )
                    },
                    retry = { threadId ->
                        downloadRepository.retry(ThreadDownloadKey(threadId))
                    },
                    enqueueIfMissing = { thread ->
                        downloadRepository.enqueueIfMissing(
                            ThreadDownloadRequest.create(thread),
                        )
                    },
                    onProgress = { completedCount, totalCount ->
                        bulkDownloadProgress.value = CustomListBulkDownloadProgress(
                            completedCount,
                            totalCount,
                        )
                    },
                    onFailure = { threadId, failure ->
                        AppLogger.warn(TAG, failure) {
                            "Could not prepare custom-list thread $threadId for download"
                        }
                    },
                )
                val message = when {
                    result.failedCount > 0 -> resources.getString(
                        R.string.custom_list_download_selected_partial,
                        result.queuedCount,
                        result.skippedCount,
                        result.failedCount,
                    )
                    result.skippedCount > 0 -> resources.getString(
                        R.string.custom_list_download_selected_queued_with_skipped,
                        result.queuedCount,
                        result.skippedCount,
                    )
                    else -> resources.getString(
                        R.string.custom_list_download_selected_queued,
                        result.queuedCount,
                    )
                }
                Toast.makeText(
                    context,
                    message,
                    if (result.failedCount > 0) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
                ).show()
                if (result.failedCount == 0) {
                    if (fromSelection) exitSelectionMode()
                } else {
                    if (fromSelection) selectedThreadIds = result.failedThreadIds
                    error = message
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLogger.error(TAG, failure) {
                    "Could not prepare ${targets.size} selected custom-list downloads"
                }
                error = failure.message ?: bulkActionFailedMessage
            } finally {
                bulkDownloadProgress.value = null
                applyingSelectionAction = false
            }
        }
    }

    BackHandler(enabled = selectionMode) {
        if (!applyingSelectionAction) exitSelectionMode()
    }

    LaunchedEffect(canSyncAndEdit) {
        if (!canSyncAndEdit) {
            refreshMenuExpanded = false
            downloadDialogOpen = false
            pendingExcludeThread = null
            if (selectionMode && !applyingSelectionAction) exitSelectionMode()
        }
    }

    LaunchedEffect(listId) {
        val loaded = loadLocal()
        if (canSyncAndEdit && loaded != null && loaded.lastSyncedAt == null) sync(loaded)
    }

    LaunchedEffect(downloadRepository) {
        if (downloadRepositoryReady) return@LaunchedEffect
        try {
            downloadRepository.awaitInitialized()
            downloadRepositoryReady = true
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            AppLogger.error(TAG, failure) {
                "Could not initialize downloads for custom list $listId"
            }
            error = failure.message ?: bulkActionFailedMessage
        }
    }

    LaunchedEffect(listId) {
        CustomListRefreshEvents.refreshedListIds
            .filter { it == listId }
            .collect { loadLocal() }
    }

    LaunchedEffect(listId) {
        snapshotFlow { displayedThreadIds }.collect { threadIds ->
            if (selectedThreadIds.isNotEmpty()) {
                selectedThreadIds = selectedThreadIds.intersect(threadIds.toSet())
            }
        }
    }

    BackHandler(enabled = searchActive && !selectionMode) {
        searchActive = false
        searchQuery = ""
    }

    val hasTopBanner by remember(listId) {
        derivedStateOf {
            entranceFinished &&
                (syncing || error != null || searchActive || (!selectionMode && bulkDownloadProgress.value != null))
        }
    }
    val isHeaderVisible by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 120
        }
    }
    val useTransparentTopBar = shouldUseTransparentBookshelfDetailTopBar(
        loading = loading,
        hasList = list != null,
        selectionMode = selectionMode,
        hasTopBanner = hasTopBanner,
        isHeaderVisible = isHeaderVisible,
    )

    val currentList = list
    val lastReadyList = remember(listId) { arrayOfNulls<CustomThreadList>(1) }
    if (currentList != null) {
        lastReadyList[0] = currentList
    }
    val pagePhase = when {
        loading || (!entranceFinished && currentList == null) -> CustomListDetailPagePhase.LOADING
        currentList == null -> CustomListDetailPagePhase.NOT_FOUND
        else -> CustomListDetailPagePhase.READY
    }

    ScreenScaffold(
        title = if (selectionMode) {
            stringResource(R.string.custom_list_selected_count, selectedThreadIds.size)
        } else {
            list?.bookshelfTitle() ?: stringResource(R.string.list_title)
        },
        onBack = when {
            selectionMode && applyingSelectionAction -> null
            selectionMode -> ::exitSelectionMode
            else -> onBack
        },
        onRefresh = if (selectionMode || applyingSelectionAction || !canSyncAndEdit) null else list?.let { target ->
            {
                if (!syncing) {
                    syncing = true
                    scope.launch { performSync(target) }
                }
            }
        },
        isRefreshing = syncing,
        showRefreshSpinner = false,
        onTopBarDoubleClick = { scope.launch { listState.animateScrollToItem(0) } },
        transparentTopBar = useTransparentTopBar,
        actions = {
            if (selectionMode && canSyncAndEdit) {
                val downloadStatuses by downloadRepository.statuses.collectAsState()
                val allDisplayedThreadsSelected = displayedThreadIds.isNotEmpty() &&
                    selectedThreadIds.containsAll(displayedThreadIds)
                val hasDownloadableSelectedThread = selectedThreads.any { thread ->
                    val status = downloadStatuses[ThreadDownloadKey(thread.threadId)]
                    customListBulkDownloadAction(
                        phase = status?.phase,
                        hasCompletedDownload = status?.completed != null,
                    ) != CustomListBulkDownloadAction.SKIP
                }
                IconButton(
                    enabled = displayedThreadIds.isNotEmpty() && !applyingSelectionAction,
                    onClick = {
                        selectedThreadIds = toggleAllDisplayedThreads(
                            selectedThreadIds,
                            displayedThreadIds,
                        )
                    },
                ) {
                    Icon(
                        Icons.Rounded.SelectAll,
                        contentDescription = stringResource(
                            if (allDisplayedThreadsSelected) {
                                R.string.custom_list_clear_selection
                            } else {
                                R.string.custom_list_select_all
                            },
                        ),
                    )
                }
                IconButton(
                    enabled = downloadRepositoryReady &&
                        hasDownloadableSelectedThread &&
                        !applyingSelectionAction,
                    onClick = { downloadThreads(selectedThreads, fromSelection = true) },
                ) {
                    val currentProgress = bulkDownloadProgress.value
                    if (currentProgress == null) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = stringResource(
                                R.string.custom_list_download_selected,
                            ),
                        )
                    } else {
                        val description = stringResource(
                            R.string.custom_list_download_preparing_progress,
                            currentProgress.completedCount,
                            currentProgress.totalCount,
                        )
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(20.dp)
                                .semantics { contentDescription = description },
                            strokeWidth = 2.dp,
                        )
                    }
                }
                Box {
                    IconButton(
                        enabled = selectedThreads.isNotEmpty() && !applyingSelectionAction,
                        onClick = { selectionActionsMenuExpanded = true },
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(
                                R.string.custom_list_more_actions,
                            ),
                        )
                    }
                    DropdownMenu(
                        expanded = selectionActionsMenuExpanded,
                        onDismissRequest = { selectionActionsMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.custom_list_mark_selected_read))
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.DoneAll, contentDescription = null)
                            },
                            enabled = selectedThreads.any { it.threadId !in histories },
                            onClick = {
                                selectionActionsMenuExpanded = false
                                markSelectedReadState(read = true)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.custom_list_mark_selected_unread)) },
                            leadingIcon = { Icon(Icons.Rounded.MarkAsUnread, contentDescription = null) },
                            enabled = selectedThreads.any { it.threadId in histories },
                            onClick = {
                                selectionActionsMenuExpanded = false
                                markSelectedReadState(read = false)
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.custom_list_exclude_selected))
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Block, contentDescription = null)
                            },
                            onClick = {
                                selectionActionsMenuExpanded = false
                                excludeSelected()
                            },
                        )
                    }
                }
            } else {
                if (entranceFinished && hasThreads) {
                    IconButton(
                        onClick = {
                            if (searchActive) {
                                searchActive = false
                                searchQuery = ""
                            } else {
                                searchActive = true
                            }
                        },
                    ) {
                        Icon(
                            if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(
                                if (searchActive) R.string.search_clear else R.string.custom_list_search_threads,
                            ),
                        )
                    }
                }
                if (canSyncAndEdit) {
                    Box {
                        IconButton(
                            enabled = list != null && !applyingSelectionAction,
                            onClick = { refreshMenuExpanded = true },
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.custom_list_more_actions),
                            )
                        }
                        DropdownMenu(
                            expanded = refreshMenuExpanded,
                            onDismissRequest = { refreshMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.custom_list_select_threads)) },
                                enabled = entranceFinished && displaySnapshot.displayedThreads.isNotEmpty(),
                                onClick = {
                                    refreshMenuExpanded = false
                                    selectionMode = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.custom_list_full_refresh)) },
                                enabled = !syncing,
                                onClick = {
                                    refreshMenuExpanded = false
                                    scope.launch {
                                        sync(
                                            list ?: return@launch,
                                            CustomListRefreshMode.FULL,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = pagePhase,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(tween(ContentFadeInDurationMillis)) togetherWith fadeOut(tween(ContentFadeOutDurationMillis))
            },
            label = "bookshelf-detail",
        ) { targetPagePhase ->
            when (targetPagePhase) {
                CustomListDetailPagePhase.LOADING -> Box(Modifier.fillMaxSize().padding(padding)) {
                    ThreadListLoadingSkeleton(showFilters = true, animate = entranceFinished)
                }
                CustomListDetailPagePhase.NOT_FOUND -> EmptyState(
                    stringResource(R.string.custom_list_not_found),
                    stringResource(R.string.custom_list_not_found_message),
                    Modifier.padding(padding),
                )
                CustomListDetailPagePhase.READY -> {
            val target = currentList ?: lastReadyList[0] ?: return@AnimatedContent
            val phase = threadsPhase
            val previousPhase = remember(listId) { arrayOfNulls<CustomListDetailThreadsPhase>(1) }
            val fadeInSnapshot = remember(listId, phase) {
                if (shouldFadeInCustomListDetailThreads(previousPhase[0], phase, hasShownThreadsContent)) {
                    displaySnapshot
                } else {
                    null
                }
            }
            SideEffect {
                previousPhase[0] = phase
                if (phase == CustomListDetailThreadsPhase.CONTENT) hasShownThreadsContent = true
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (hasTopBanner) padding.calculateTopPadding() else 0.dp,
                        bottom = padding.calculateBottomPadding(),
                    )
            ) {
                if (entranceFinished && syncing) {
                    CustomListSyncBanner(syncProgress)
                }
                (if (entranceFinished) error else null)?.let { message ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (canSyncAndEdit && !syncing) {
                                list?.let { target ->
                                    TextButton(onClick = { scope.launch { sync(target) } }) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                            IconButton(onClick = { error = null }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_dismiss),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                if (entranceFinished && searchActive) {
                    LocalSearchField(
                        query = searchQuery,
                        label = stringResource(R.string.custom_list_search_threads_hint),
                        onQueryChange = { searchQuery = it },
                    )
                }
                if (entranceFinished && !selectionMode) {
                    CustomListBulkDownloadBanner(bulkDownloadProgress)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    item(key = "bookshelf-header") {
                        BookshelfDetailHeader(
                            list = target,
                            showBackground = entranceFinished,
                            topPadding = if (hasTopBanner) 0.dp else padding.calculateTopPadding(),
                            coverSharedModifier = with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    rememberSharedContentState("custom-list-cover-${target.id}"),
                                    animatedVisibilityScope,
                                )
                            },
                        )
                    }
                    item(key = "bookshelf-actions") {
                        BookshelfDetailActions(
                            bangumi = target.bangumi,
                            canModify = canSyncAndEdit && !selectionMode && !applyingSelectionAction,
                            canRefresh = canSyncAndEdit && !selectionMode && !syncing && !applyingSelectionAction,
                            canDownload = entranceFinished && canSyncAndEdit && !selectionMode &&
                                downloadRepositoryReady && hasThreads && !applyingSelectionAction,
                            onRefresh = { scope.launch { sync(target) } },
                            onDownload = { downloadDialogOpen = true },
                            onEdit = onEdit,
                            onTrackBangumi = { bangumiSheetOpen = true },
                        )
                    }
                    target.bangumi
                        ?.takeIf { it.summary.isNotBlank() || it.tags.isNotEmpty() }
                        ?.let { bangumi ->
                            item(key = "bookshelf-summary") { BookshelfBangumiSummary(bangumi) }
                        }
                    val fadeOutSpec = tween<Float>(ContentFadeOutDurationMillis)
                    if (phase != CustomListDetailThreadsPhase.CONTENT) {
                        item(key = "bookshelf-threads-loading") {
                            Box(
                                Modifier.animateItem(fadeInSpec = null, fadeOutSpec = fadeOutSpec, placementSpec = null)
                                    .fillMaxWidth()
                                    .height(420.dp),
                            ) {
                                ThreadListLoadingSkeleton(
                                    showFilters = true,
                                    animate = phase == CustomListDetailThreadsPhase.LOADING,
                                )
                            }
                        }
                    } else {
                        val snapshot = displaySnapshot
                        val displayedThreads = snapshot.displayedThreads
                        val fadeInSpec = if (snapshot === fadeInSnapshot) tween<Float>(ContentFadeInDurationMillis) else null
                        if (snapshot.threads.isNotEmpty()) {
                            stickyHeader(key = "bookshelf-thread-controls") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = fadeInSpec,
                                        fadeOutSpec = fadeOutSpec,
                                        placementSpec = null,
                                    ).fillMaxWidth(),
                                ) {
                                    CustomListDisplayControls(
                                        readFilter = readFilter,
                                        onReadFilterChange = { readFilter = it },
                                        publicationOrder = publicationOrder,
                                        onPublicationOrderChange = { publicationOrder = it },
                                        counts = snapshot.counts,
                                    )
                                }
                            }
                        }
                        if (displayedThreads.isEmpty() && !syncing) {
                            item(key = "bookshelf-empty") {
                                val (title, message) = when {
                                    snapshot.threads.isEmpty() ->
                                        R.string.custom_list_no_threads to R.string.custom_list_no_threads_message
                                    searchActive && searchQuery.isNotBlank() ->
                                        R.string.custom_list_search_empty_title to R.string.custom_list_search_empty_message
                                    else -> R.string.custom_list_filter_empty_title to R.string.custom_list_filter_empty_message
                                }
                                EmptyState(
                                    stringResource(title),
                                    stringResource(message),
                                    Modifier.animateItem(
                                        fadeInSpec = fadeInSpec,
                                        fadeOutSpec = fadeOutSpec,
                                        placementSpec = null,
                                    ),
                                )
                            }
                        }
                        items(displayedThreads, key = CustomListThread::threadId) { thread ->
                            CustomListThreadCard(
                                thread = thread,
                                onClick = onThread,
                                selectionMode = selectionMode,
                                canModify = canSyncAndEdit,
                                selected = thread.threadId in selectedThreadIds,
                                onToggleSelection = { toggleSelection(thread.threadId) },
                                onStartSelection = { startSelection(thread.threadId) },
                                interactionEnabled = !applyingSelectionAction,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = fadeInSpec,
                                    fadeOutSpec = fadeOutSpec,
                                    placementSpec = null,
                                ).then(with(sharedTransitionScope) {
                                    Modifier.sharedBounds(
                                        rememberSharedContentState("thread-${thread.threadId}"),
                                        animatedVisibilityScope,
                                    )
                                }),
                                onExclude = { pendingExcludeThread = thread },
                            )
                        }
                    }
                }
            }
                }
            }
        }
        if (downloadDialogOpen && entranceFinished && canSyncAndEdit && !loading && list != null &&
            displaySnapshot.loaded
        ) {
            val threads = displaySnapshot.threads
            val unreadThreads = remember(threads, readThreadIds) {
                threads.filter { it.threadId !in readThreadIds }
            }
            BookshelfDownloadDialog(
                unreadCount = unreadThreads.size,
                totalCount = threads.size,
                enabled = downloadRepositoryReady && !applyingSelectionAction,
                onDownloadUnread = {
                    downloadDialogOpen = false
                    downloadThreads(unreadThreads)
                },
                onDownloadAll = {
                    downloadDialogOpen = false
                    downloadThreads(threads)
                },
                onDismiss = { downloadDialogOpen = false },
            )
        }
        pendingExcludeThread?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingExcludeThread = null },
                title = { Text(stringResource(R.string.custom_list_exclude_confirm_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.custom_list_exclude_confirm_message,
                            target.subject,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val targetId = target.threadId
                            pendingExcludeThread = null
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    database.excludeThread(listId, targetId)
                                }
                                val remaining = displaySnapshot.threads.filterNot { it.threadId == targetId }
                                val snapshotReadThreadIds = latestReadThreadIds
                                val snapshotReadFilter = latestReadFilter
                                val snapshotPublicationOrder = latestPublicationOrder
                                val snapshotQuery = latestDisplayQuery
                                val updated = withContext(Dispatchers.Default) {
                                    buildCustomListThreadsDisplaySnapshot(
                                        threads = remaining,
                                        readThreadIds = snapshotReadThreadIds,
                                        readFilter = snapshotReadFilter,
                                        publicationOrder = snapshotPublicationOrder,
                                        today = today,
                                        query = snapshotQuery,
                                    )
                                }
                                val nextVersion = threadsVersion + 1L
                                threadsVersion = nextVersion
                                displaySnapshot = updated
                                displayQueryKey = CustomListDisplayQueryKey(
                                    threadsVersion = nextVersion,
                                    readThreadIds = snapshotReadThreadIds,
                                    readFilter = snapshotReadFilter,
                                    publicationOrder = snapshotPublicationOrder,
                                    today = today,
                                    query = snapshotQuery,
                                )
                                selectedThreadIds = selectedThreadIds - targetId
                                list = list?.copy(
                                    threadCount = (list?.threadCount ?: 1)
                                        .minus(1).coerceAtLeast(0),
                                    excludedCount = (list?.excludedCount ?: 0) + 1,
                                )
                            }
                        },
                    ) {
                        Text(
                            stringResource(R.string.custom_list_exclude_confirm_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingExcludeThread = null }) {
                        Text(stringResource(R.string.custom_list_cancel))
                    }
                },
            )
        }
    }
}

private const val TAG = "CustomListScreen"

@Composable
private fun CustomListDisplayControls(
    readFilter: ThreadReadFilter,
    onReadFilterChange: (ThreadReadFilter) -> Unit,
    publicationOrder: ThreadPublicationOrder,
    onPublicationOrderChange: (ThreadPublicationOrder) -> Unit,
    counts: CustomListFilterCounts,
) {
    var orderMenuExpanded by remember { mutableStateOf(false) }
    val readFilterLabel = stringResource(R.string.custom_list_read_filter)
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = readFilterLabel },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(listOf(ThreadReadFilter.UNREAD, ThreadReadFilter.READ, ThreadReadFilter.ALL)) { filter ->
                    FilterChip(
                        selected = readFilter == filter,
                        onClick = { onReadFilterChange(filter) },
                        label = {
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
                            Text(labelText)
                        },
                    )
                }
            }
            Box {
                TextButton(onClick = { orderMenuExpanded = true }) {
                    Icon(
                        Icons.Rounded.SwapVert,
                        contentDescription = stringResource(R.string.custom_list_publication_order),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(
                            if (publicationOrder == ThreadPublicationOrder.NEWEST_FIRST) {
                                R.string.custom_list_newest_first
                            } else {
                                R.string.custom_list_oldest_first
                            },
                        ),
                    )
                }
                DropdownMenu(
                    expanded = orderMenuExpanded,
                    onDismissRequest = { orderMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.custom_list_newest_first)) },
                        onClick = {
                            orderMenuExpanded = false
                            onPublicationOrderChange(ThreadPublicationOrder.NEWEST_FIRST)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.custom_list_oldest_first)) },
                        onClick = {
                            orderMenuExpanded = false
                            onPublicationOrderChange(ThreadPublicationOrder.OLDEST_FIRST)
                        },
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
private fun CustomListThreadCard(
    thread: CustomListThread,
    onClick: (CustomListThread) -> Unit,
    onExclude: () -> Unit,
    selectionMode: Boolean,
    canModify: Boolean,
    selected: Boolean,
    interactionEnabled: Boolean,
    onToggleSelection: () -> Unit,
    onStartSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = interactionEnabled,
                onClick = {
                    if (selectionMode) onToggleSelection() else onClick(thread)
                },
                onLongClick = if (selectionMode || canModify) {
                    { if (selectionMode) onToggleSelection() else onStartSelection() }
                } else {
                    null
                },
            ),
        colors = threadCardColors(selected),
        border = threadCardBorder(selected),
        shape = RectangleShape,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    enabled = interactionEnabled,
                    onCheckedChange = { onToggleSelection() },
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                )
            }
            ThreadCardContent(
                modifier = Modifier
                    .weight(1f)
                    .padding(
                        start = if (selectionMode) 8.dp else 16.dp,
                        end = 16.dp,
                        top = 14.dp,
                        bottom = 14.dp,
                    ),
                threadId = thread.threadId,
                subject = thread.subject,
                category = thread.forumName,
                author = YamiboPostAuthor(thread.authorAvatarUrl, thread.authorId, thread.authorName),
                dateText = thread.createdAtText,
                replyCount = thread.replyCount,
                viewCount = thread.viewCount,
                resolveMissingAuthor = true,
                headerTrailing = if (selectionMode || !canModify) {
                    null
                } else {
                    {
                        IconButton(
                            onClick = onExclude,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Block,
                                contentDescription = stringResource(R.string.custom_list_exclude_thread),
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

internal data class CustomListFilterCounts(
    val unread: Int,
    val read: Int,
    val all: Int,
)

internal fun customListFilterCounts(
    threads: List<CustomListThread>,
    readThreadIds: Set<Int>,
): CustomListFilterCounts {
    val allCount = threads.size
    val readCount = when {
        readThreadIds.isEmpty() -> 0
        threads is RandomAccess -> {
            var count = 0
            for (index in 0 until allCount) {
                if (threads[index].threadId in readThreadIds) count++
            }
            count
        }
        else -> threads.count { it.threadId in readThreadIds }
    }
    return CustomListFilterCounts(
        unread = allCount - readCount,
        read = readCount,
        all = allCount,
    )
}
