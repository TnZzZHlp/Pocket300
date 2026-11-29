package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.CustomListAutoRefreshScheduler
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.CustomListRefreshEvents
import com.yamibo.pocket300.data.CustomListRepository
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.LocalReadingHistory
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ScrollableEmptyState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.CustomListOverviewLoadingSkeleton
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class CustomListOverviewSort {
    DEFAULT,
    UNREAD_DESC,
    RECENT_SYNC,
    NAME_ASC,
}

internal sealed interface SyncTimeBadge {
    data object Never : SyncTimeBadge
    data object JustNow : SyncTimeBadge
    data class MinutesAgo(val minutes: Int) : SyncTimeBadge
    data class HoursAgo(val hours: Int) : SyncTimeBadge
    data class DaysAgo(val days: Int) : SyncTimeBadge
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_HOUR = 60 * MILLIS_PER_MINUTE
private const val MILLIS_PER_DAY = 24 * MILLIS_PER_HOUR

internal fun resolveSyncTimeBadge(lastSyncedAt: Long?, nowMillis: Long): SyncTimeBadge {
    if (lastSyncedAt == null || lastSyncedAt <= 0L) return SyncTimeBadge.Never
    val elapsed = (nowMillis - lastSyncedAt).coerceAtLeast(0L)
    return when {
        elapsed < MILLIS_PER_MINUTE -> SyncTimeBadge.JustNow
        elapsed < MILLIS_PER_HOUR -> SyncTimeBadge.MinutesAgo((elapsed / MILLIS_PER_MINUTE).toInt())
        elapsed < MILLIS_PER_DAY -> SyncTimeBadge.HoursAgo((elapsed / MILLIS_PER_HOUR).toInt())
        else -> SyncTimeBadge.DaysAgo((elapsed / MILLIS_PER_DAY).toInt())
    }
}

internal fun sortCustomListOverviewItems(
    items: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    sort: CustomListOverviewSort,
): List<CustomListOverviewItem> = when (sort) {
    CustomListOverviewSort.DEFAULT -> items
    CustomListOverviewSort.UNREAD_DESC -> items.sortedWith(
        compareByDescending<CustomListOverviewItem> {
            unreadCustomListThreadCount(it.threadIds, readThreadIds)
        }.thenByDescending { it.list.lastSyncedAt ?: Long.MIN_VALUE }
            .thenBy { it.list.id },
    )
    CustomListOverviewSort.RECENT_SYNC -> items.sortedWith(
        compareByDescending<CustomListOverviewItem> { it.list.lastSyncedAt ?: Long.MIN_VALUE }
            .thenByDescending { it.list.updatedAt }
            .thenBy { it.list.id },
    )
    CustomListOverviewSort.NAME_ASC -> items.sortedWith(
        compareBy<CustomListOverviewItem> { it.list.name.lowercase() }
            .thenBy { it.list.id },
    )
}

private data class BulkRefreshProgress(
    val index: Int,
    val total: Int,
    val listName: String,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ListScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    scrollToTopTrigger: Int = 0,
    canModifyAndSync: Boolean = true,
    onCreate: () -> Unit,
    onEdit: (Long) -> Unit = {},
    onOpen: (Long) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val database = remember(context) { CustomListDatabase.getInstance(context) }
    val historyDatabase = remember(context) { ReadingHistoryDatabase.getInstance(context) }
    val repository = remember(database) { CustomListRepository(database, api.search) }
    val refreshScheduler = remember(database, repository) {
        CustomListAutoRefreshScheduler(
            loadLists = { withContext(Dispatchers.IO) { database.getLists() } },
            refresh = { list -> repository.refresh(list) },
        )
    }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val readThreadIds = LocalReadingHistory.current.keys
    var reload by remember { mutableIntStateOf(0) }
    var refreshingLists by remember { mutableStateOf(false) }
    var bulkRefreshProgress by remember { mutableStateOf<BulkRefreshProgress?>(null) }
    var refreshingSingleListId by remember { mutableStateOf<Long?>(null) }
    var refreshErrorMessage by remember { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(CustomListOverviewSort.DEFAULT) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var state: LoadState<List<CustomListOverviewItem>> by remember { mutableStateOf(LoadState.Loading) }

    suspend fun loadOverview(): List<CustomListOverviewItem> = withContext(Dispatchers.IO) {
        val threadIdsByList = database.getThreadIdsByList()
        database.getLists().map { list ->
            CustomListOverviewItem(list, threadIdsByList[list.id].orEmpty())
        }
    }

    LaunchedEffect(reload) {
        state = load { loadOverview() }
    }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) listState.animateScrollToItem(0)
    }
    LaunchedEffect(Unit) {
        CustomListRefreshEvents.refreshedListIds.collect {
            if (!refreshingLists && refreshingSingleListId == null) reload++
        }
    }

    val currentLists = (state as? LoadState.Ready)?.value.orEmpty()

    ScreenScaffold(
        stringResource(R.string.list_title),
        onRefresh = if (!canModifyAndSync) null else {
            {
                val listsToRefresh = currentLists.map { it.list }
                if (!refreshingLists && refreshingSingleListId == null && listsToRefresh.isNotEmpty()) {
                    refreshingLists = true
                    refreshErrorMessage = null
                    bulkRefreshProgress = null
                    coroutineScope.launch {
                        try {
                            val failedLists = refreshScheduler.refreshAllLists(listsToRefresh) { index, total, list ->
                                bulkRefreshProgress = BulkRefreshProgress(index, total, list.name)
                            }
                            if (failedLists.isNotEmpty()) {
                                refreshErrorMessage = resources.getString(
                                    R.string.custom_list_refresh_all_partial_failure,
                                    failedLists.size,
                                    failedLists.joinToString("、") { it.name },
                                )
                            }
                            state = load { loadOverview() }
                        } finally {
                            refreshingLists = false
                            bulkRefreshProgress = null
                        }
                    }
                }
            }
        },
        isRefreshing = refreshingLists,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        actions = {
            if (currentLists.size > 1) {
                Box {
                    IconButton(onClick = { sortMenuExpanded = true }) {
                        Icon(
                            Icons.Rounded.SwapVert,
                            contentDescription = stringResource(R.string.custom_list_sort),
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        Text(
                            text = stringResource(R.string.custom_list_sort),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        CustomListOverviewSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(stringResource(option.labelResource())) },
                                onClick = {
                                    sort = option
                                    sortMenuExpanded = false
                                },
                                trailingIcon = {
                                    if (sort == option) {
                                        Icon(Icons.Rounded.Check, contentDescription = null)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            if (canModifyAndSync) {
                IconButton(onClick = onCreate) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.custom_list_create),
                    )
                }
            }
        },
    ) { padding ->
        LoadContent(
            state = state,
            padding = padding,
            onRetry = { reload++ },
            failureMessage = (state as? LoadState.Failed)?.message.orEmpty(),
            loading = { CustomListOverviewLoadingSkeleton() },
        ) { lists ->
            val sortedLists = remember(lists, readThreadIds, sort) {
                sortCustomListOverviewItems(lists, readThreadIds, sort)
            }
            CustomListOverview(
                lists = sortedLists,
                readThreadIds = readThreadIds,
                canModifyAndSync = canModifyAndSync,
                bulkRefreshProgress = bulkRefreshProgress,
                refreshingSingleListId = refreshingSingleListId,
                refreshErrorMessage = refreshErrorMessage,
                onDismissError = { refreshErrorMessage = null },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                onCreate = onCreate,
                onOpen = onOpen,
                onEdit = onEdit,
                onRefreshSingle = { list ->
                    if (!refreshingLists && refreshingSingleListId == null) {
                        refreshingSingleListId = list.id
                        refreshErrorMessage = null
                        coroutineScope.launch {
                            try {
                                repository.refresh(list)
                                state = load { loadOverview() }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                refreshErrorMessage = error.message
                                    ?: resources.getString(R.string.custom_list_sync_failed)
                            } finally {
                                refreshingSingleListId = null
                            }
                        }
                    }
                },
                onMarkAllRead = { list ->
                    coroutineScope.launch {
                        withContext(Dispatchers.IO) {
                            val unreadThreads = database.getThreads(list.id)
                                .filter { it.threadId !in readThreadIds }
                            if (unreadThreads.isNotEmpty()) {
                                historyDatabase.markRead(unreadThreads)
                            }
                        }
                    }
                },
                listState = listState,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CustomListOverview(
    lists: List<CustomListOverviewItem>,
    readThreadIds: Set<Int>,
    canModifyAndSync: Boolean,
    bulkRefreshProgress: BulkRefreshProgress?,
    refreshingSingleListId: Long?,
    refreshErrorMessage: String?,
    onDismissError: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCreate: () -> Unit,
    onOpen: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onRefreshSingle: (CustomThreadList) -> Unit,
    onMarkAllRead: (CustomThreadList) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val nowMillis = remember(lists, bulkRefreshProgress, refreshingSingleListId) {
        System.currentTimeMillis()
    }
    Column(modifier.fillMaxSize()) {
        AnimatedVisibility(visible = bulkRefreshProgress != null) {
            bulkRefreshProgress?.let { progress ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(
                                    R.string.custom_list_refresh_all_progress,
                                    progress.index,
                                    progress.total,
                                    progress.listName,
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
        }
        refreshErrorMessage?.let { message ->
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissError) {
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
        if (lists.isEmpty()) {
            ScrollableEmptyState(
                title = stringResource(R.string.custom_list_empty_title),
                message = stringResource(R.string.custom_list_empty_message),
                onRetry = if (canModifyAndSync) onCreate else null,
                actionLabel = stringResource(R.string.custom_list_create),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(lists, key = { it.list.id }) { item ->
                    val list = item.list
                    val unreadCount = unreadCustomListThreadCount(item.threadIds, readThreadIds)
                    val isRefreshingThis = refreshingSingleListId == list.id
                    val syncBadgeText = syncTimeText(resolveSyncTimeBadge(list.lastSyncedAt, nowMillis))
                    var actionsExpanded by remember(list.id) { mutableStateOf(false) }

                    Card(
                        onClick = { onOpen(list.id) },
                        modifier = with(sharedTransitionScope) {
                            Modifier
                                .fillMaxWidth()
                                .sharedBounds(
                                    rememberSharedContentState("custom-list-${list.id}"),
                                    animatedVisibilityScope,
                                )
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = pocketCardColors(),
                        border = pocketCardBorder(),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        list.name,
                                        modifier = Modifier.weight(1f, fill = false),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isRefreshingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    }
                                }
                                Text(
                                    stringResource(
                                        R.string.custom_list_search_summary,
                                        stringResource(list.searchType.labelResource()),
                                        list.keywords.joinToString(" · "),
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    stringResource(
                                        R.string.custom_list_counts,
                                        list.threadCount,
                                        list.excludedCount,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = syncBadgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (list.autoRefreshIntervalHours > 0) {
                                        ListRuleTag(
                                            icon = Icons.Rounded.Autorenew,
                                            label = stringResource(
                                                R.string.custom_list_badge_auto_refresh,
                                                list.autoRefreshIntervalHours,
                                            ),
                                        )
                                    }
                                    if (list.autoDownloadNewThreads) {
                                        ListRuleTag(
                                            icon = Icons.Rounded.Download,
                                            label = stringResource(R.string.custom_list_badge_auto_download),
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (unreadCount > 0) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (unreadCount > 0) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                ) {
                                    Column(
                                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            unreadCount.toString(),
                                            style = MaterialTheme.typography.titleLarge,
                                        )
                                        Text(
                                            stringResource(R.string.custom_list_unread_label),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                                if (canModifyAndSync || unreadCount > 0) {
                                    Box {
                                        IconButton(
                                            onClick = { actionsExpanded = true },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = stringResource(R.string.custom_list_more_actions),
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = actionsExpanded,
                                            onDismissRequest = { actionsExpanded = false },
                                        ) {
                                            if (canModifyAndSync) {
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.custom_list_refresh_single)) },
                                                    leadingIcon = {
                                                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                                                    },
                                                    enabled = !isRefreshingThis && bulkRefreshProgress == null,
                                                    onClick = {
                                                        actionsExpanded = false
                                                        onRefreshSingle(list)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.custom_list_edit)) },
                                                    leadingIcon = {
                                                        Icon(Icons.Rounded.Edit, contentDescription = null)
                                                    },
                                                    onClick = {
                                                        actionsExpanded = false
                                                        onEdit(list.id)
                                                    },
                                                )
                                            }
                                            if (unreadCount > 0) {
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.custom_list_mark_all_read)) },
                                                    leadingIcon = {
                                                        Icon(Icons.Rounded.DoneAll, contentDescription = null)
                                                    },
                                                    onClick = {
                                                        actionsExpanded = false
                                                        onMarkAllRead(list)
                                                    },
                                                )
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
}

@Composable
private fun ListRuleTag(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
) {
    Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun syncTimeText(badge: SyncTimeBadge): String = when (badge) {
    SyncTimeBadge.Never -> stringResource(R.string.custom_list_sync_never)
    SyncTimeBadge.JustNow -> stringResource(R.string.custom_list_sync_just_now)
    is SyncTimeBadge.MinutesAgo -> stringResource(R.string.custom_list_sync_minutes_ago, badge.minutes)
    is SyncTimeBadge.HoursAgo -> stringResource(R.string.custom_list_sync_hours_ago, badge.hours)
    is SyncTimeBadge.DaysAgo -> stringResource(R.string.custom_list_sync_days_ago, badge.days)
}

internal data class CustomListOverviewItem(
    val list: CustomThreadList,
    val threadIds: Set<Int>,
)

internal fun unreadCustomListThreadCount(
    threadIds: Set<Int>,
    readThreadIds: Set<Int>,
): Int = threadIds.count { it !in readThreadIds }

private fun YamiboThreadSearchType.labelResource() = when (this) {
    YamiboThreadSearchType.KEYWORD -> R.string.custom_list_search_keyword
    YamiboThreadSearchType.TITLE -> R.string.custom_list_search_title
    YamiboThreadSearchType.USER_ID -> R.string.custom_list_search_user_id
}

private fun CustomListOverviewSort.labelResource() = when (this) {
    CustomListOverviewSort.DEFAULT -> R.string.custom_list_sort_default
    CustomListOverviewSort.UNREAD_DESC -> R.string.custom_list_sort_unread
    CustomListOverviewSort.RECENT_SYNC -> R.string.custom_list_sort_recent_sync
    CustomListOverviewSort.NAME_ASC -> R.string.custom_list_sort_name
}
