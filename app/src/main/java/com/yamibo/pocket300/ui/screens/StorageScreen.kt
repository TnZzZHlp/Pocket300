package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.AppStorageUsage
import com.yamibo.pocket300.data.DownloadedFontStorageItem
import com.yamibo.pocket300.data.StorageCacheManager
import com.yamibo.pocket300.data.StorageClearResult
import com.yamibo.pocket300.data.formatStorageBytes
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.ReaderFont
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.icons.CollectionsBookmark
import com.yamibo.pocket300.ui.icons.DeleteSweep
import com.yamibo.pocket300.ui.icons.DownloadForOffline
import com.yamibo.pocket300.ui.icons.FormatSize
import com.yamibo.pocket300.ui.icons.Image
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class StorageBucket {
    IMAGE_CACHE,
    BOOKSHELF_COVERS,
    READER_FONTS,
    OFFLINE_DOWNLOADS,
}

internal data class StorageSegment(
    val bucket: StorageBucket,
    val bytes: Long,
    val fraction: Float,
)

internal fun storageUsageSegments(usage: AppStorageUsage): List<StorageSegment> {
    val total = usage.totalBytes
    if (total <= 0L) return emptyList()
    val raw = listOf(
        StorageBucket.IMAGE_CACHE to usage.imageAndTempCacheBytes,
        StorageBucket.BOOKSHELF_COVERS to usage.bookshelfCoverBytes,
        StorageBucket.READER_FONTS to usage.readerFontsBytes,
        StorageBucket.OFFLINE_DOWNLOADS to usage.offlineDownloadsBytes,
    ).filter { it.second > 0L }
    if (raw.isEmpty()) return emptyList()
    return raw.map { (bucket, bytes) ->
        StorageSegment(
            bucket = bucket,
            bytes = bytes,
            fraction = (bytes.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f),
        )
    }
}

private sealed interface StorageConfirmDialog {
    data object ClearAllFonts : StorageConfirmDialog
    data class DeleteFont(val item: DownloadedFontStorageItem) : StorageConfirmDialog
    data object ClearOfflineDownloads : StorageConfirmDialog
}

private enum class StorageBusyAction {
    SAFE_CACHES,
    IMAGE_CACHE,
    BOOKSHELF_COVERS,
    READER_FONTS,
    OFFLINE_DOWNLOADS,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun StorageScreen(
    onOpenDownloads: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val manager = remember(context) { StorageCacheManager.fromContext(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var usage by remember { mutableStateOf<AppStorageUsage?>(null) }
    var isRefreshing by remember { mutableStateOf(true) }
    var busyAction by remember { mutableStateOf<StorageBusyAction?>(null) }
    var confirmDialog by remember { mutableStateOf<StorageConfirmDialog?>(null) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    var usageGeneration by remember { mutableLongStateOf(0L) }

    fun refreshUsage() {
        if (busyAction != null) return
        refreshJob?.cancel()
        val generation = ++usageGeneration
        refreshJob = scope.launch {
            isRefreshing = true
            try {
                val measured = manager.measureUsage()
                if (generation == usageGeneration) {
                    usage = measured
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.warn("StorageScreen", error) { "Failed to measure storage usage" }
                if (generation == usageGeneration) {
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.storage_measure_failed_message),
                    )
                }
            } finally {
                if (generation == usageGeneration) {
                    isRefreshing = false
                }
            }
        }
    }

    fun runClearAction(action: StorageBusyAction, block: suspend () -> StorageClearResult) {
        if (busyAction != null) return
        refreshJob?.cancel()
        val generation = ++usageGeneration
        scope.launch {
            busyAction = action
            val feedbackMessage: String? = try {
                // Keep confirmed disk cleanup running to completion even if the user leaves the screen.
                val result = withContext(NonCancellable) { block() }
                if (generation == usageGeneration) {
                    usage = result.usage
                }
                when {
                    result.partialFailure -> resources.getString(
                        R.string.storage_cleared_partial_message,
                        formatStorageBytes(result.freedBytes),
                    )
                    result.freedBytes > 0L -> resources.getString(
                        R.string.storage_cleared_message,
                        formatStorageBytes(result.freedBytes),
                    )
                    else -> resources.getString(R.string.storage_cleared_nothing_message)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.warn("StorageScreen", error) { "Failed to clear storage for $action" }
                resources.getString(R.string.storage_clear_failed_message)
            } finally {
                busyAction = null
            }
            if (feedbackMessage != null) {
                snackbarHostState.showSnackbar(feedbackMessage)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, manager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && busyAction == null) {
                refreshUsage()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            refreshJob?.cancel()
        }
    }

    val currentUsage = usage

    ScreenScaffold(
        title = stringResource(R.string.storage_title),
        onBack = onBack,
        onRefresh = { if (busyAction == null) refreshUsage() },
        isRefreshing = isRefreshing && currentUsage != null,
        actions = {
            IconButton(
                onClick = { if (busyAction == null) refreshUsage() },
                enabled = !isRefreshing && busyAction == null,
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.storage_action_refresh),
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PocketSpacing.screen, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StorageOverviewCard(
                        usage = currentUsage,
                        isRefreshing = isRefreshing,
                        busyAction = busyAction,
                        onClearSafeCaches = {
                            runClearAction(StorageBusyAction.SAFE_CACHES) {
                                manager.clearAllSafeCaches()
                            }
                        },
                    )

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = pocketCardColors(),
                        border = pocketCardBorder(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.storage_section_caches),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(
                                    start = 18.dp,
                                    top = 16.dp,
                                    end = 18.dp,
                                    bottom = 4.dp,
                                ),
                            )
                            StorageBucketRow(
                                icon = Icons.Rounded.Image,
                                iconTint = MaterialTheme.colorScheme.primary,
                                title = stringResource(R.string.storage_bucket_image_cache),
                                description = stringResource(R.string.storage_bucket_image_cache_desc),
                                sizeText = currentUsage?.let { formatStorageBytes(it.imageAndTempCacheBytes) },
                                actionLabel = stringResource(R.string.storage_action_clear),
                                actionEnabled = (currentUsage?.imageAndTempCacheBytes ?: 0L) > 0L && busyAction == null,
                                isBusy = busyAction == StorageBusyAction.IMAGE_CACHE,
                                onAction = {
                                    runClearAction(StorageBusyAction.IMAGE_CACHE) {
                                        manager.clearImageAndTempCache()
                                    }
                                },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            StorageBucketRow(
                                icon = Icons.Rounded.CollectionsBookmark,
                                iconTint = MaterialTheme.colorScheme.secondary,
                                title = stringResource(R.string.storage_bucket_bookshelf_covers),
                                description = stringResource(R.string.storage_bucket_bookshelf_covers_desc),
                                sizeText = currentUsage?.let { formatStorageBytes(it.bookshelfCoverBytes) },
                                actionLabel = stringResource(R.string.storage_action_clear),
                                actionEnabled = (currentUsage?.bookshelfCoverBytes ?: 0L) > 0L && busyAction == null,
                                isBusy = busyAction == StorageBusyAction.BOOKSHELF_COVERS,
                                onAction = {
                                    runClearAction(StorageBusyAction.BOOKSHELF_COVERS) {
                                        manager.clearBookshelfCovers()
                                    }
                                },
                            )
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = pocketCardColors(),
                        border = pocketCardBorder(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.storage_section_downloads),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(
                                    start = 18.dp,
                                    top = 16.dp,
                                    end = 18.dp,
                                    bottom = 4.dp,
                                ),
                            )
                            val fontCount = currentUsage?.downloadedFonts?.size ?: 0
                            StorageBucketRow(
                                icon = Icons.Rounded.FormatSize,
                                iconTint = MaterialTheme.colorScheme.tertiary,
                                title = stringResource(R.string.storage_bucket_reader_fonts),
                                description = if (fontCount > 0) {
                                    stringResource(R.string.storage_bucket_reader_fonts_desc, fontCount)
                                } else {
                                    stringResource(R.string.storage_bucket_reader_fonts_empty)
                                },
                                sizeText = currentUsage?.let { formatStorageBytes(it.readerFontsBytes) },
                                actionLabel = stringResource(R.string.storage_action_clear_all),
                                actionEnabled = (currentUsage?.readerFontsBytes ?: 0L) > 0L && busyAction == null,
                                isBusy = busyAction == StorageBusyAction.READER_FONTS,
                                onAction = { confirmDialog = StorageConfirmDialog.ClearAllFonts },
                            )
                            currentUsage?.downloadedFonts.orEmpty().forEach { fontItem ->
                                DownloadedFontItemRow(
                                    item = fontItem,
                                    enabled = busyAction == null,
                                    onDelete = { confirmDialog = StorageConfirmDialog.DeleteFont(fontItem) },
                                )
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            val offlineCount = currentUsage?.offlineThreadCount ?: 0
                            StorageOfflineBucketRow(
                                offlineCount = offlineCount,
                                sizeText = currentUsage?.let { formatStorageBytes(it.offlineDownloadsBytes) },
                                manageEnabled = busyAction != StorageBusyAction.OFFLINE_DOWNLOADS,
                                clearEnabled = ((currentUsage?.offlineDownloadsBytes ?: 0L) > 0L || offlineCount > 0) &&
                                    busyAction == null,
                                isBusy = busyAction == StorageBusyAction.OFFLINE_DOWNLOADS,
                                onManage = onOpenDownloads,
                                onClear = { confirmDialog = StorageConfirmDialog.ClearOfflineDownloads },
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = PocketSpacing.screen, vertical = 12.dp),
            )
        }
    }

    when (val dialog = confirmDialog) {
        StorageConfirmDialog.ClearAllFonts -> {
            val fontCount = currentUsage?.downloadedFonts?.size ?: 0
            val fontBytes = formatStorageBytes(currentUsage?.readerFontsBytes ?: 0L)
            AlertDialog(
                onDismissRequest = { confirmDialog = null },
                title = { Text(stringResource(R.string.storage_confirm_clear_fonts_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.storage_confirm_clear_fonts_message,
                            fontCount,
                            fontBytes,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDialog = null
                            runClearAction(StorageBusyAction.READER_FONTS) {
                                manager.clearDownloadedFonts()
                            }
                        },
                    ) {
                        Text(
                            stringResource(R.string.storage_action_clear_all),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDialog = null }) {
                        Text(stringResource(R.string.storage_confirm_cancel))
                    }
                },
            )
        }

        is StorageConfirmDialog.DeleteFont -> {
            val fontName = stringResource(readerFontLabelResource(dialog.item.font))
            AlertDialog(
                onDismissRequest = { confirmDialog = null },
                title = { Text(stringResource(R.string.storage_confirm_delete_font_title, fontName)) },
                text = {
                    Text(
                        stringResource(
                            R.string.storage_confirm_delete_font_message,
                            formatStorageBytes(dialog.item.sizeBytes),
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDialog = null
                            runClearAction(StorageBusyAction.READER_FONTS) {
                                manager.deleteReaderFont(dialog.item.font)
                            }
                        },
                    ) {
                        Text(
                            stringResource(R.string.storage_action_clear),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDialog = null }) {
                        Text(stringResource(R.string.storage_confirm_cancel))
                    }
                },
            )
        }

        StorageConfirmDialog.ClearOfflineDownloads -> {
            val count = currentUsage?.offlineThreadCount ?: 0
            val sizeText = formatStorageBytes(currentUsage?.offlineDownloadsBytes ?: 0L)
            AlertDialog(
                onDismissRequest = { confirmDialog = null },
                title = { Text(stringResource(R.string.storage_confirm_clear_offline_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.storage_confirm_clear_offline_message,
                            count,
                            sizeText,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDialog = null
                            runClearAction(StorageBusyAction.OFFLINE_DOWNLOADS) {
                                manager.clearOfflineDownloads()
                            }
                        },
                    ) {
                        Text(
                            stringResource(R.string.storage_action_clear_all),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDialog = null }) {
                        Text(stringResource(R.string.storage_confirm_cancel))
                    }
                },
            )
        }

        null -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageOverviewCard(
    usage: AppStorageUsage?,
    isRefreshing: Boolean,
    busyAction: StorageBusyAction?,
    onClearSafeCaches: () -> Unit,
) {
    val segments = remember(usage) { usage?.let(::storageUsageSegments).orEmpty() }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.storage_overview_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = when {
                            usage != null -> formatStorageBytes(usage.totalBytes)
                            isRefreshing -> stringResource(R.string.storage_overview_measuring)
                            else -> formatStorageBytes(0L)
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(32.dp),
                )
            }

            if (segments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    segments.forEach { segment ->
                        Box(
                            modifier = Modifier
                                .weight(segment.fraction.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .background(storageBucketColor(segment.bucket)),
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    segments.forEach { segment ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(storageBucketColor(segment.bucket)),
                            )
                            Text(
                                text = "${stringResource(storageBucketLabel(segment.bucket))} ${formatStorageBytes(segment.bytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (usage != null && !isRefreshing) {
                Text(
                    text = stringResource(R.string.storage_overview_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = onClearSafeCaches,
                enabled = (usage?.safeCacheBytes ?: 0L) > 0L && busyAction == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busyAction == StorageBusyAction.SAFE_CACHES) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.storage_clear_safe_caches))
            }

            Text(
                text = stringResource(R.string.storage_clear_safe_caches_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StorageBucketRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    sizeText: String?,
    actionLabel: String,
    actionEnabled: Boolean,
    isBusy: Boolean,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sizeText != null) {
                    Text(
                        text = sizeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .size(18.dp),
                strokeWidth = 2.dp,
            )
        } else {
            TextButton(onClick = onAction, enabled = actionEnabled) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun DownloadedFontItemRow(
    item: DownloadedFontStorageItem,
    enabled: Boolean,
    onDelete: () -> Unit,
) {
    val fontName = stringResource(readerFontLabelResource(item.font))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp, end = 12.dp, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fontName,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = formatStorageBytes(item.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete, enabled = enabled) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.storage_action_delete_font, fontName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (enabled) 1f else 0.38f,
                ),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun StorageOfflineBucketRow(
    offlineCount: Int,
    sizeText: String?,
    manageEnabled: Boolean,
    clearEnabled: Boolean,
    isBusy: Boolean,
    onManage: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.DownloadForOffline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(24.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.storage_bucket_offline_downloads),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (sizeText != null) {
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    text = if (offlineCount > 0) {
                        stringResource(R.string.storage_bucket_offline_downloads_desc, offlineCount)
                    } else {
                        stringResource(R.string.storage_bucket_offline_downloads_empty)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onManage, enabled = manageEnabled) {
                Text(stringResource(R.string.storage_action_manage))
            }
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                TextButton(onClick = onClear, enabled = clearEnabled) {
                    Text(
                        text = stringResource(R.string.storage_action_clear_all),
                        color = if (clearEnabled) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun storageBucketColor(bucket: StorageBucket): Color = when (bucket) {
    StorageBucket.IMAGE_CACHE -> MaterialTheme.colorScheme.primary
    StorageBucket.BOOKSHELF_COVERS -> MaterialTheme.colorScheme.secondary
    StorageBucket.READER_FONTS -> MaterialTheme.colorScheme.tertiary
    StorageBucket.OFFLINE_DOWNLOADS -> MaterialTheme.colorScheme.outline
}

private fun storageBucketLabel(bucket: StorageBucket): Int = when (bucket) {
    StorageBucket.IMAGE_CACHE -> R.string.storage_bucket_image_cache
    StorageBucket.BOOKSHELF_COVERS -> R.string.storage_bucket_bookshelf_covers
    StorageBucket.READER_FONTS -> R.string.storage_bucket_reader_fonts
    StorageBucket.OFFLINE_DOWNLOADS -> R.string.storage_bucket_offline_downloads
}

private fun readerFontLabelResource(font: ReaderFont): Int = when (font) {
    ReaderFont.SYSTEM_SERIF -> R.string.reader_font_system_serif
    ReaderFont.SYSTEM_SANS -> R.string.reader_font_system_sans
    ReaderFont.LXGW_WENKAI -> R.string.reader_font_lxgw_wenkai
    ReaderFont.SOURCE_HAN_SERIF -> R.string.reader_font_source_han_serif
    ReaderFont.SOURCE_HAN_SANS -> R.string.reader_font_source_han_sans
}
