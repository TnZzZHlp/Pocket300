package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.yamibo.pocket300.ui.components.parseLocalSearchTerms
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val DEFAULT_DOWNLOAD_TIME_PATTERN = "yyyy-MM-dd HH:mm"
private const val MAX_CACHED_DOWNLOAD_TIME_PATTERNS = 16

@Volatile
private var defaultDownloadTimeFormatter = DateTimeFormatter.ofPattern(DEFAULT_DOWNLOAD_TIME_PATTERN)
private val customDownloadTimeFormatters = ConcurrentHashMap<String, DateTimeFormatter>()
private val defaultDownloadSizeUnits = arrayOf("KB", "MB", "GB", "TB")
private val downloadRecencyOrder = Comparator<DownloadListItem> { first, second ->
    val byTime = second.downloadedAt.compareTo(first.downloadedAt)
    if (byTime != 0) byTime else first.key.threadId.compareTo(second.key.threadId)
}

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun DownloadsScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBack: () -> Unit,
    onOpen: (DownloadedThread) -> Unit,
) {
    val context = LocalContext.current
    val customListDatabase = remember(context) { CustomListDatabase.getInstance(context) }
    val repository = remember(context.applicationContext) {
        ThreadDownloadManager.getInstance(context.applicationContext)
    }
    val statuses by repository.statuses.collectAsState()
    val queueState by repository.queueState.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val deleteFailedMessage = stringResource(R.string.downloads_delete_failed)
    val retryFailedMessage = stringResource(R.string.downloads_retry_failed)
    var initialized by remember(repository) { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<DownloadListItem?>(null) }
    var deleteAllPending by remember { mutableStateOf(false) }

    fun closeSearch() {
        searchActive = false
        searchQuery = ""
    }

    BackHandler(enabled = searchActive, onBack = ::closeSearch)

    LaunchedEffect(repository) {
        repository.awaitInitialized()
        initialized = true
    }

    val allItems = remember(statuses, queueState) {
        statuses.values.map { status ->
            status.toDownloadListItem(
                queuePosition = queueState.queuedPosition(status.key),
                queuePaused = queueState.isPaused && status.phase == ThreadDownloadPhase.QUEUED,
            )
        }
    }
    val downloadsByKey = remember(statuses) {
        statuses.values.mapNotNull(ThreadDownloadStatus::completed)
            .associateBy(DownloadedThread::key)
    }
    val queueOrder = remember(queueState.activeKey, queueState.queuedKeys) { queueState.orderedKeys }
    val visibleItems = remember(allItems, queueOrder, searchQuery) {
        filterAndSortDownloads(allItems, searchQuery, queueOrder)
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
            if (queueOrder.isNotEmpty()) {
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
                onClick = { deleteAllPending = true },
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
                    !initialized -> Loading()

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
                                        formatDownloadSize(totalBytes),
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
                                ) { item ->
                                    val completed = item.phase == ThreadDownloadPhase.COMPLETED
                                    val cardModifier = if (completed) {
                                        with(sharedTransitionScope) {
                                            Modifier.sharedBounds(
                                                rememberSharedContentState(
                                                    threadSharedContentKey(item.key.threadId),
                                                ),
                                                animatedVisibilityScope,
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                    DownloadCard(
                                        item = item,
                                        modifier = cardModifier,
                                        onOpen = {
                                            downloadsByKey[item.key]?.let(onOpen)
                                        },
                                        onDelete = { pendingDelete = item },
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

    pendingDelete?.let { item ->
        val isCompleted = item.phase == ThreadDownloadPhase.COMPLETED
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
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
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.downloads_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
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

    if (deleteAllPending) {
        AlertDialog(
            onDismissRequest = { deleteAllPending = false },
            title = { Text(stringResource(R.string.downloads_delete_all_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.downloads_delete_all_message,
                        allItems.size,
                    ),
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteAllPending = false }) {
                    Text(stringResource(R.string.downloads_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteAllPending = false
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

@Composable
private fun DownloadCard(
    item: DownloadListItem,
    modifier: Modifier,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onPrioritize: (() -> Unit)?,
    onRetry: () -> Unit,
) {
    val timePattern = stringResource(R.string.downloads_time_pattern)
    val byteFormat = stringResource(R.string.downloads_size_bytes_format)
    val sizeValueFormat = stringResource(R.string.downloads_size_value_format)
    val sizeUnits = stringArrayResource(R.array.downloads_size_units)
    val eventTime = remember(item.downloadedAt, timePattern) {
        formatDownloadTime(item.downloadedAt, pattern = timePattern)
    }
    val completed = item.phase == ThreadDownloadPhase.COMPLETED
    val openDescription = stringResource(R.string.downloads_open_item, item.subject)
    val actionModifier = if (completed) {
        Modifier
            .clickable(onClick = onOpen)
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
                ThreadExternalLinkMenuButton(url = threadWebUrl(item.key.threadId))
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
                    text = formatDownloadSize(
                        sizeBytes = item.sizeBytes,
                        byteFormat = byteFormat,
                        valueFormat = sizeValueFormat,
                        units = sizeUnits,
                    ),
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

internal fun filterAndSortDownloads(
    downloads: List<DownloadListItem>,
    query: String,
    queueOrder: List<ThreadDownloadKey> = emptyList(),
): List<DownloadListItem> {
    val terms = parseLocalSearchTerms(query)
    val items = if (terms.all(String::isEmpty)) {
        ArrayList(downloads)
    } else {
        downloads.filterTo(ArrayList<DownloadListItem>()) { item ->
            for (index in terms.indices) {
                val term = terms[index]
                if (!item.subject.contains(term, ignoreCase = true) &&
                    !item.author.contains(term, ignoreCase = true)
                ) return@filterTo false
            }
            true
        }
    }
    if (items.size < 2) return items

    if (queueOrder.isEmpty()) {
        items.sortWith(downloadRecencyOrder)
    } else {
        val queueIndexes = HashMap<ThreadDownloadKey, Int>(queueOrder.size)
        queueOrder.forEachIndexed { index, key -> queueIndexes[key] = index }
        items.sortWith { first, second ->
            val firstIndex = queueIndexes[first.key] ?: Int.MAX_VALUE
            val secondIndex = queueIndexes[second.key] ?: Int.MAX_VALUE
            val byQueue = firstIndex.compareTo(secondIndex)
            if (byQueue != 0) byQueue else downloadRecencyOrder.compare(first, second)
        }
    }
    return items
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
    if (safeSize < 1_024) return byteFormat.format(locale, safeSize)
    var value = safeSize.toDouble()
    var unitIndex = -1
    do {
        value /= 1_024
        unitIndex++
    } while (value >= 1_024 && unitIndex < units.lastIndex)
    return valueFormat.format(locale, value, units[unitIndex])
}

internal fun formatDownloadTime(
    downloadedAt: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    pattern: String = DEFAULT_DOWNLOAD_TIME_PATTERN,
): String = Instant.ofEpochMilli(downloadedAt)
    .atZone(zoneId)
    .format(downloadTimeFormatter(pattern))

private fun downloadTimeFormatter(pattern: String): DateTimeFormatter {
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    if (pattern == DEFAULT_DOWNLOAD_TIME_PATTERN) {
        val formatter = defaultDownloadTimeFormatter
        if (formatter.locale == locale) return formatter
        return formatter.withLocale(locale).also { defaultDownloadTimeFormatter = it }
    }

    customDownloadTimeFormatters[pattern]?.let { formatter ->
        if (formatter.locale == locale) return formatter
        return formatter.withLocale(locale).also { customDownloadTimeFormatters[pattern] = it }
    }
    val formatter = DateTimeFormatter.ofPattern(pattern, locale)
    synchronized(customDownloadTimeFormatters) {
        if (customDownloadTimeFormatters.size < MAX_CACHED_DOWNLOAD_TIME_PATTERNS) {
            customDownloadTimeFormatters.putIfAbsent(pattern, formatter)
        }
    }
    return formatter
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
