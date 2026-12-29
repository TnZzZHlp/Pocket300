package com.yamibo.pocket300.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import com.yamibo.pocket300.ui.icons.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.logging.APP_LOG_CAPACITY
import com.yamibo.pocket300.logging.AppLogEntry
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.logging.LogLevel
import com.yamibo.pocket300.logging.logSearchMask
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.components.LocalSearchField
import com.yamibo.pocket300.ui.components.LocalSearchMatcher
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_SHARED_LOG_CHARS = 64 * 1024

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val entries by AppLogger.entries.collectAsState()
    var selectedLevel by rememberSaveable { mutableStateOf<LogLevel?>(null) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showClearConfirmation by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val filteredEntries = remember(entries, selectedLevel, searchQuery) {
        filterLogEntries(entries, selectedLevel, searchQuery)
    }

    fun closeSearch() {
        searchActive = false
        searchQuery = ""
    }

    BackHandler(enabled = searchActive, onBack = ::closeSearch)

    LaunchedEffect(listState) {
        snapshotFlow { searchQuery to selectedLevel }.drop(1).collect {
            listState.scrollToItem(0)
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.logs_title),
        onBack = onBack,
        onSearch = if (searchActive) null else {
            { searchActive = true }
        },
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        actions = {
            if (searchActive) {
                IconButton(onClick = ::closeSearch) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.search_close),
                    )
                }
            } else {
                IconButton(
                    onClick = { coroutineScope.launch { shareLogs(context, entries) } },
                    enabled = entries.isNotEmpty(),
                ) {
                    Icon(Icons.Rounded.Share, stringResource(R.string.logs_share))
                }
                IconButton(
                    onClick = { showClearConfirmation = true },
                    enabled = entries.isNotEmpty(),
                ) {
                    Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.logs_clear))
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(),
            ) {
                val reducedMotion = rememberReducedMotion()
                AnimatedVisibility(
                    visible = searchActive,
                    enter = PocketMotion.searchBarEnter(reducedMotion),
                    exit = PocketMotion.searchBarExit(reducedMotion),
                ) {
                    LocalSearchField(
                        query = searchQuery,
                        label = stringResource(R.string.logs_search_label),
                        onQueryChange = { searchQuery = it },
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LogLevelFilterChip(
                        label = stringResource(R.string.logs_level_all),
                        selected = selectedLevel == null,
                        onClick = { selectedLevel = null },
                    )
                    LogLevel.entries.forEach { level ->
                        LogLevelFilterChip(
                            label = stringResource(level.labelResource),
                            selected = selectedLevel == level,
                            onClick = { selectedLevel = level },
                        )
                    }
                }
                Text(
                    text = stringResource(
                        R.string.logs_retention_description,
                        APP_LOG_CAPACITY,
                        filteredEntries.size,
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                if (filteredEntries.isEmpty()) {
                    EmptyState(
                        title = stringResource(
                            if (entries.isEmpty()) R.string.logs_empty_title
                            else R.string.logs_filter_empty_title,
                        ),
                        message = stringResource(
                            if (entries.isEmpty()) R.string.logs_empty_message
                            else R.string.logs_filter_empty_message,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            filteredEntries,
                            key = AppLogEntry::id,
                            contentType = { if (it.stackTrace.isNullOrBlank()) 0 else 1 },
                        ) { entry ->
                            LogEntryCard(entry)
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text(stringResource(R.string.logs_clear_confirmation_title)) },
            text = { Text(stringResource(R.string.logs_clear_confirmation_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        AppLogger.clear()
                        showClearConfirmation = false
                    },
                ) {
                    Text(stringResource(R.string.logs_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text(stringResource(R.string.logs_cancel))
                }
            },
        )
    }
}

internal fun filterLogEntries(
    entries: List<AppLogEntry>,
    selectedLevel: LogLevel?,
    query: String,
): List<AppLogEntry> {
    val matcher = LocalSearchMatcher(query)
    if (matcher.size == 0) {
        return if (selectedLevel == null) entries.asReversed()
        else entries.asReversed().filter { it.level == selectedLevel }
    }

    val masks = LongArray(matcher.size) { matcher.term(it).logSearchMask() }
    val required = masks.fold(0L) { a, b -> a or b }
    val lastStackTraces = arrayOfNulls<String>(matcher.size)
    val lastStackMatches = BooleanArray(matcher.size)
    val filtered = ArrayList<AppLogEntry>(minOf(entries.size, 128))
    val iterator = entries.listIterator(entries.size)
    entryLoop@ while (iterator.hasPrevious()) {
        val entry = iterator.previous()
        if (selectedLevel != null && entry.level != selectedLevel) continue
        val available = entry.searchMask()
        val stackTrace = entry.stackTrace
        if (stackTrace == null) {
            if (available and required != required) continue
        } else if (entry.fullSearchMask() and required != required) {
            continue
        }
        for (index in matcher.size - 1 downTo 0) {
            if (available and masks[index] == masks[index] &&
                (matcher.contains(entry.message, index) || matcher.contains(entry.component, index))
            ) continue

            if (stackTrace == null) continue@entryLoop
            if (stackTrace !== lastStackTraces[index]) {
                lastStackTraces[index] = stackTrace
                lastStackMatches[index] = matcher.contains(stackTrace, index)
            }
            if (!lastStackMatches[index]) continue@entryLoop
        }
        filtered.add(entry)
    }
    return filtered
}

@Composable
private fun LogLevelFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun LogEntryCard(entry: AppLogEntry) {
    val clipboard = LocalClipboard.current
    val copyLabel = stringResource(R.string.logs_copy_entry)
    val scope = rememberCoroutineScope()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClickLabel = copyLabel) {
                    scope.launch {
                        val text = withContext(Dispatchers.IO) { formatLogEntry(entry, MAX_SHARED_LOG_CHARS) }
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(copyLabel, text)))
                    }
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = entry.level.color.copy(alpha = 0.14f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = entry.level.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = entry.level.color,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = "[${entry.component}]",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = remember(entry.id) { formatLogTimestamp(entry.timestampMillis) },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
            )
            if (!entry.stackTrace.isNullOrBlank()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
                Text(
                    text = entry.stackTrace,
                    modifier = Modifier.clickable { expanded = !expanded },
                    maxLines = if (expanded) Int.MAX_VALUE else 6,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private suspend fun shareLogs(context: Context, entries: List<AppLogEntry>) {
    val content = withContext(Dispatchers.IO) { formatSharedLogs(entries) }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.logs_share_subject))
        putExtra(Intent.EXTRA_TEXT, content)
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.logs_share)),
    )
}

internal fun formatSharedLogs(entries: List<AppLogEntry>): String {
    val lines = ArrayDeque<String>()
    var remaining = MAX_SHARED_LOG_CHARS
    for (index in entries.indices.reversed()) {
        val line = formatLogEntry(entries[index], MAX_SHARED_LOG_CHARS)
        if (line.length > remaining) break
        lines.addFirst(line)
        remaining -= line.length + 2
        if (remaining <= 0) break
    }
    return lines.joinToString("\n\n")
}

internal fun formatLogEntry(entry: AppLogEntry, limit: Int = Int.MAX_VALUE): String = buildString {
    fun appendBounded(value: String) {
        val end = minOf(value.length, limit - length)
        if (end > 0) append(value, 0, end)
    }
    appendBounded(formatLogTimestamp(entry.timestampMillis))
    appendBounded(" ")
    appendBounded(entry.level.name)
    appendBounded(" [")
    appendBounded(entry.component)
    appendBounded("] ")
    appendBounded(entry.message)
    entry.stackTrace?.let {
        appendBounded("\n")
        appendBounded(it)
    }
    if (lastOrNull()?.isHighSurrogate() == true) setLength(length - 1)
}

private val LogLevel.labelResource: Int
    get() = when (this) {
        LogLevel.VERBOSE -> R.string.logs_level_verbose
        LogLevel.DEBUG -> R.string.logs_level_debug
        LogLevel.INFO -> R.string.logs_level_info
        LogLevel.WARN -> R.string.logs_level_warn
        LogLevel.ERROR -> R.string.logs_level_error
    }

private val LogLevel.color: Color
    @Composable get() = when (this) {
        LogLevel.VERBOSE -> MaterialTheme.colorScheme.onSurfaceVariant
        LogLevel.DEBUG -> MaterialTheme.colorScheme.secondary
        LogLevel.INFO -> MaterialTheme.colorScheme.primary
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
    }
