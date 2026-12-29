package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.collection.IntIntMap
import androidx.collection.MutableIntIntMap
import androidx.collection.emptyIntIntMap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import com.yamibo.pocket300.ui.icons.DeleteSweep
import com.yamibo.pocket300.ui.icons.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import com.yamibo.pocket300.ui.icons.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.download.DownloadedThread
import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadPhase
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.data.download.ThreadDownloadStatus
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.Loading
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ThreadExternalLinkMenuButton
import com.yamibo.pocket300.ui.threadWebUrl
import com.yamibo.pocket300.ui.components.LocalSearchField
import com.yamibo.pocket300.ui.components.LocalSearchMatcher
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val DOWNLOAD_STATUS_SAMPLE_MS = 150L
private val defaultDownloadSizeUnits = arrayOf("KB", "MB", "GB", "TB")
private val downloadRecencyOrder = Comparator<DownloadListItem> { first, second ->
    val byTime = second.downloadedAt.compareTo(first.downloadedAt)
    if (byTime != 0) byTime else first.key.threadId.compareTo(second.key.threadId)
}

@Immutable
internal data class DownloadListItem(
    val key: ThreadDownloadKey,
    val subject: String,
    val author: String,
    val postCount: Int,
    val imageCount: Int,
    val completedPages: Int,
    val totalPages: Int,
    val completedImages: Int,
    val sizeBytes: Long,
    val downloadedAt: Long,
    val phase: ThreadDownloadPhase,
    val queuePosition: Int? = null,
    val queuePaused: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class, FlowPreview::class)
@Composable
internal fun DownloadsScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBack: () -> Unit,
    onOpen: (DownloadedThread) -> Unit,
) {
    val context = LocalContext.current
    val repository = remember(context.applicationContext) {
        ThreadDownloadManager.getInstance(context.applicationContext)
    }
    val downloads by repository.downloads.collectAsState()
    val downloadsByKey = remember(downloads) { downloads.associateBy(DownloadedThread::key) }
    val latestDownloads by rememberUpdatedState(downloadsByKey)
    val latestOnOpen by rememberUpdatedState(onOpen)
    val onOpenKey: (ThreadDownloadKey) -> Unit = remember {
        { key -> latestDownloads[key]?.let(latestOnOpen) }
    }
    var statuses by remember(repository) {
        mutableStateOf<Map<ThreadDownloadKey, ThreadDownloadStatus>?>(null)
    }
    val queueState by repository.queueState.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val retryFailedMessage = stringResource(R.string.downloads_retry_failed)
    val timePattern = stringResource(R.string.downloads_time_pattern)
    val byteFormat = stringResource(R.string.downloads_size_bytes_format)
    val sizeValueFormat = stringResource(R.string.downloads_size_value_format)
    val sizeUnits = stringArrayResource(R.array.downloads_size_units)
    val formatSize = remember(byteFormat, sizeValueFormat, sizeUnits.asList()) {
        { bytes: Long -> formatDownloadSize(bytes, byteFormat, sizeValueFormat, sizeUnits) }
    }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val pendingDelete = remember { mutableStateOf<DownloadListItem?>(null) }
    val deleteAllPending = remember { mutableStateOf(false) }

    fun closeSearch() {
        searchActive = false
        searchQuery = ""
    }

    BackHandler(enabled = searchActive, onBack = ::closeSearch)

    LaunchedEffect(repository) {
        repository.awaitInitialized()
        statuses = repository.statuses.value
        repository.statuses.sample(DOWNLOAD_STATUS_SAMPLE_MS).collect { statuses = it }
    }

    val queuedPositions = remember(queueState.queuedKeys, queueState.activeKey) {
        buildQueuedPositions(queueState.queuedKeys, queueState.activeKey)
    }
    val allItems = remember(statuses, queuedPositions, queueState.isPaused) {
        statuses.orEmpty().values.map { status ->
            status.toDownloadListItem(
                queuePosition = queuedPositions.getOrDefault(status.key.threadId, 0).takeIf { it > 0 },
                queuePaused = queueState.isPaused && status.phase == ThreadDownloadPhase.QUEUED,
            )
        }
    }
    val visibleItems = remember(allItems, queuedPositions, searchQuery) {
        filterAndSortDownloads(allItems, searchQuery, queuedPositions)
    }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotBlank() && visibleItems.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.downloads_title),
        onBack = if (searchActive) ::closeSearch else onBack,
        onSearch = if (!searchActive && allItems.isNotEmpty()) {
            { searchActive = true }
        } else {
            null
        },
        onTopBarDoubleClick = {
            coroutineScope.launch {
                if (visibleItems.isNotEmpty()) listState.animateScrollToItem(0)
            }
        },
        actions = {
            if (searchActive) {
                IconButton(onClick = ::closeSearch) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.downloads_cancel),
                    )
                }
            }
            if (queuedPositions.isNotEmpty()) {
                IconButton(
                    onClick = {
                        coroutineScope.launch {
                            if (queueState.isPaused) {
                                repository.resumeDownloads()
                            } else {
                                repository.pauseDownloads()
                            }
                        }
                    },
                ) {
                    Icon(
                        if (queueState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = stringResource(
                            if (queueState.isPaused) {
                                R.string.downloads_resume
                            } else {
                                R.string.downloads_pause
                            },
                        ),
                    )
                }
            }
            IconButton(
                enabled = allItems.isNotEmpty(),
                onClick = { deleteAllPending.value = true },
            ) {
                Icon(
                    Icons.Rounded.DeleteSweep,
                    contentDescription = stringResource(R.string.downloads_delete_all),
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val reducedMotion = rememberReducedMotion()
            AnimatedVisibility(
                visible = searchActive,
                enter = PocketMotion.searchBarEnter(reducedMotion),
                exit = PocketMotion.searchBarExit(reducedMotion),
            ) {
                LocalSearchField(
                    query = searchQuery,
                    label = stringResource(R.string.downloads_search_label),
                    onQueryChange = { searchQuery = it },
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    statuses == null -> Loading()

                    allItems.isEmpty() -> {
                        EmptyState(
                            stringResource(R.string.downloads_empty_title),
                            stringResource(R.string.downloads_empty_message),
                        )
                    }

                    visibleItems.isEmpty() -> {
                        EmptyState(
                            stringResource(R.string.downloads_search_empty_title),
                            stringResource(
                                R.string.downloads_search_empty_message,
                                searchQuery.trim(),
                            ),
                        )
                    }

                    else -> {
                        val totalBytes = remember(visibleItems) { totalDownloadedBytes(visibleItems) }
                        Column(Modifier.fillMaxSize()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    stringResource(
                                        R.string.downloads_summary_strip,
                                        visibleItems.size,
                                        remember(totalBytes, formatSize) { formatSize(totalBytes) },
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(
                                    items = visibleItems,
                                    key = { it.key.threadId },
                                    contentType = { it.phase },
                                ) { item ->
                                    DownloadCard(
                                        item = item,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        timePattern = timePattern,
                                        formatSize = formatSize,
                                        onOpenKey = onOpenKey,
                                        onDelete = { pendingDelete.value = item },
                                        onPrioritize = if (
                                            item.phase == ThreadDownloadPhase.QUEUED &&
                                            item.queuePosition != null &&
                                            item.queuePosition > 1
                                        ) {
                                            {
                                                coroutineScope.launch {
                                                    repository.prioritize(item.key)
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                        onRetry = {
                                            coroutineScope.launch {
                                                try {
                                                    if (!repository.retry(item.key)) {
                                                        Toast.makeText(
                                                            context,
                                                            retryFailedMessage,
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }
                                                } catch (error: CancellationException) {
                                                    throw error
                                                } catch (_: Exception) {
                                                    Toast.makeText(
                                                        context,
                                                        retryFailedMessage,
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            }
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

    DownloadDeleteDialogs(
        pendingDelete = pendingDelete,
        deleteAllPending = deleteAllPending,
        itemCount = allItems.size,
        repository = repository,
        closeSearch = ::closeSearch,
    )
}

@Composable
private fun DownloadDeleteDialogs(
    pendingDelete: MutableState<DownloadListItem?>,
    deleteAllPending: MutableState<Boolean>,
    itemCount: Int,
    repository: ThreadDownloadManager,
    closeSearch: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val customListDatabase = remember(context) { CustomListDatabase.getInstance(context) }
    val deleteFailedMessage = stringResource(R.string.downloads_delete_failed)
    pendingDelete.value?.let { item ->
        val isCompleted = item.phase == ThreadDownloadPhase.COMPLETED
        AlertDialog(
            onDismissRequest = { pendingDelete.value = null },
            title = {
                Text(
                    stringResource(
                        if (isCompleted) {
                            R.string.downloads_delete_title
                        } else {
                            R.string.downloads_remove_task_title
                        },
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (isCompleted) {
                            R.string.downloads_delete_message
                        } else {
                            R.string.downloads_remove_task_message
                        },
                    ),
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete.value = null }) {
                    Text(stringResource(R.string.downloads_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete.value = null
                        coroutineScope.launch {
                            try {
                                repository.delete(item.key)
                                withContext(Dispatchers.IO) {
                                    customListDatabase.clearAutoDownloadRecord(item.key.threadId)
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    deleteFailedMessage,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (isCompleted) {
                                R.string.downloads_confirm_delete
                            } else {
                                R.string.downloads_confirm_remove
                            },
                        ),
                    )
                }
            },
        )
    }

    if (deleteAllPending.value) {
        AlertDialog(
            onDismissRequest = { deleteAllPending.value = false },
            title = { Text(stringResource(R.string.downloads_delete_all_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.downloads_delete_all_message,
                        itemCount,
                    ),
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteAllPending.value = false }) {
                    Text(stringResource(R.string.downloads_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteAllPending.value = false
                        closeSearch()
                        coroutineScope.launch {
                            try {
                                repository.deleteAll()
                                withContext(Dispatchers.IO) {
                                    customListDatabase.clearAutoDownloadRecords()
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    deleteFailedMessage,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.downloads_confirm_delete))
                }
            },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DownloadCard(
    item: DownloadListItem,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    timePattern: String,
    formatSize: (Long) -> String,
    onOpenKey: (ThreadDownloadKey) -> Unit,
    onDelete: () -> Unit,
    onPrioritize: (() -> Unit)?,
    onRetry: () -> Unit,
) {
    val eventTime = remember(item.downloadedAt, timePattern) {
        formatDownloadTime(item.downloadedAt, pattern = timePattern)
    }
    val completed = item.phase == ThreadDownloadPhase.COMPLETED
    val modifier = if (completed) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState(threadSharedContentKey(item.key.threadId)),
                animatedVisibilityScope,
            )
        }
    } else {
        Modifier
    }
    val actionModifier = if (completed) {
        val openDescription = stringResource(R.string.downloads_open_item, item.subject)
        Modifier
            .clickable { onOpenKey(item.key) }
            .semantics { contentDescription = openDescription }
    } else {
        Modifier
    }

    Card(
        modifier = modifier.fillMaxWidth().then(actionModifier),
        shape = MaterialTheme.shapes.medium,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.subject,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                ThreadExternalLinkMenuButton(urlProvider = { threadWebUrl(item.key.threadId) })
                if (item.phase == ThreadDownloadPhase.FAILED) {
                    IconButton(onClick = onRetry) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.downloads_retry),
                        )
                    }
                }
                onPrioritize?.let { prioritize ->
                    IconButton(onClick = prioritize) {
                        Icon(
                            Icons.Rounded.VerticalAlignTop,
                            contentDescription = stringResource(R.string.downloads_prioritize),
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = stringResource(
                            if (completed) {
                                R.string.downloads_delete
                            } else {
                                R.string.downloads_cancel_download
                            },
                        ),
                    )
                }
            }
            Text(
                text = stringResource(
                    R.string.downloads_item_metadata,
                    item.author,
                    item.postCount,
                    item.imageCount,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = downloadStatusText(item),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = if (item.phase == ThreadDownloadPhase.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            when (item.phase) {
                ThreadDownloadPhase.FETCHING_PAGES -> {
                    if (item.totalPages > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (item.completedPages.toFloat() / item.totalPages.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
                    }
                }
                ThreadDownloadPhase.DOWNLOADING_IMAGES -> {
                    if (item.imageCount > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (item.completedImages.toFloat() / item.imageCount.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
                    }
                }
                else -> Unit
            }
            if (completed) {
                Text(
                    text = remember(item.sizeBytes, formatSize) { formatSize(item.sizeBytes) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(
                    if (completed) {
                        R.string.downloads_saved_at
                    } else {
                        R.string.downloads_requested_at
                    },
                    eventTime,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun downloadStatusText(item: DownloadListItem): String = when (item.phase) {
    ThreadDownloadPhase.QUEUED -> when {
        item.queuePaused -> stringResource(R.string.downloads_status_paused)
        item.queuePosition != null -> stringResource(
            R.string.downloads_status_queued_position,
            item.queuePosition,
        )
        else -> stringResource(R.string.downloads_status_queued)
    }
    ThreadDownloadPhase.FETCHING_PAGES -> {
        if (item.totalPages > 0) {
            stringResource(
                R.string.downloads_status_fetching_pages_progress,
                item.completedPages,
                item.totalPages,
            )
        } else {
            stringResource(R.string.downloads_status_fetching_pages)
        }
    }
    ThreadDownloadPhase.DOWNLOADING_IMAGES -> {
        if (item.imageCount > 0) {
            stringResource(
                R.string.downloads_status_downloading_images,
                item.completedImages,
                item.imageCount,
            )
        } else {
            stringResource(R.string.downloads_status_saving)
        }
    }
    ThreadDownloadPhase.FAILED -> stringResource(R.string.downloads_status_failed)
    ThreadDownloadPhase.COMPLETED -> stringResource(R.string.downloads_status_completed)
}

internal fun totalDownloadedBytes(items: List<DownloadListItem>): Long =
    items.sumOf { it.sizeBytes.coerceAtLeast(0L) }

internal fun buildQueuedPositions(
    queuedKeys: List<ThreadDownloadKey>,
    activeKey: ThreadDownloadKey? = null,
): IntIntMap {
    val positions = MutableIntIntMap(queuedKeys.size + 1)
    activeKey?.let { positions[it.threadId] = 0 }
    for (key in queuedKeys) {
        if (key.threadId !in positions) positions[key.threadId] = positions.size + if (activeKey == null) 1 else 0
    }
    return positions
}

internal fun filterAndSortDownloads(
    downloads: List<DownloadListItem>,
    query: String,
    queueOrder: List<ThreadDownloadKey> = emptyList(),
): List<DownloadListItem> = filterAndSortDownloads(
    downloads,
    query,
    if (queueOrder.isEmpty()) emptyIntIntMap() else buildQueuedPositions(queueOrder),
)

private fun filterAndSortDownloads(
    downloads: List<DownloadListItem>,
    query: String,
    queueIndexes: IntIntMap,
): List<DownloadListItem> {
    val matcher = LocalSearchMatcher(query)
    val items = ArrayList<DownloadListItem>(downloads.size)
    val queued = if (queueIndexes.isEmpty()) null else arrayOfNulls<DownloadListItem>(queueIndexes.size + 1)
    var queuedCount = 0
    for (item in downloads) {
        if (matcher.size != 0 && !matcher.matches(item.subject, item.author)) continue
        if (queued != null) {
            val position = queueIndexes.getOrDefault(item.key.threadId, -1)
            if (position >= 0) {
                if (queued[position] == null) queuedCount++
                queued[position] = item
                continue
            }
        }
        items.add(item)
    }
    if (items.size > 1) items.sortWith(downloadRecencyOrder)
    if (queued == null || queuedCount == 0) return items
    val result = ArrayList<DownloadListItem>(queuedCount + items.size)
    for (item in queued) if (item != null) result.add(item)
    result.addAll(items)
    return result
}

internal fun formatDownloadSize(
    sizeBytes: Long,
    byteFormat: String = "%d B",
    valueFormat: String = "%.1f %s",
    units: Array<String> = defaultDownloadSizeUnits,
    locale: Locale = Locale.ROOT,
): String {
    require(units.isNotEmpty()) { "At least one download size unit is required" }
    val safeSize = sizeBytes.coerceAtLeast(0)
    if (safeSize < 1_024) {
        if (locale == Locale.ROOT && (byteFormat == "%d B" || byteFormat == "%1\$d B")) {
            return "$safeSize B"
        }
        return byteFormat.format(locale, safeSize)
    }
    var divisor = 1_024L
    var unitIndex = 0
    while (safeSize / divisor >= 1_024 && unitIndex < units.lastIndex) {
        divisor *= 1_024
        unitIndex++
    }
    val unit = units[unitIndex]
    if (locale != Locale.ROOT || (valueFormat != "%.1f %s" && valueFormat != "%1\$.1f %2\$s")) {
        return valueFormat.format(locale, safeSize.toDouble() / divisor, unit)
    }
    val fraction = ((safeSize % divisor) * 5 + divisor / 4) / (divisor / 2)
    val tenths = (safeSize / divisor) * 10 + fraction
    return "${tenths / 10}.${tenths % 10} $unit"
}

internal fun threadSharedContentKey(threadId: Int): String = "thread-$threadId"

private fun ThreadDownloadStatus.toDownloadListItem(
    queuePosition: Int?,
    queuePaused: Boolean,
) = DownloadListItem(
    key = key,
    subject = thread.subject,
    author = thread.author.name,
    postCount = completed?.snapshot?.posts?.size ?: (thread.replyCount + 1).coerceAtLeast(1),
    imageCount = progress.totalImages,
    completedPages = progress.completedPages,
    totalPages = progress.totalPages,
    completedImages = progress.completedImages,
    sizeBytes = completed?.sizeBytes ?: progress.downloadedBytes,
    downloadedAt = completed?.manifest?.completedAt ?: request?.requestedAt ?: 0L,
    phase = phase,
    queuePosition = queuePosition,
    queuePaused = queuePaused,
)
