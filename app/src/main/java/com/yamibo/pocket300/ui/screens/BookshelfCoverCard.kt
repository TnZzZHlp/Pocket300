package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.AutoStories
import com.yamibo.pocket300.ui.icons.Autorenew
import com.yamibo.pocket300.ui.icons.DoneAll
import com.yamibo.pocket300.ui.icons.Download
import com.yamibo.pocket300.ui.icons.Forum
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboThreadSearchType
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.BookshelfCoverThumbnailWidth
import com.yamibo.pocket300.ui.BookshelfDisplaySettings
import com.yamibo.pocket300.ui.BookshelfLayoutMode
import com.yamibo.pocket300.ui.rememberBookshelfCoverRequest

private val CoverTitleScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.35f to Color.Black.copy(alpha = 0.72f),
    1f to Color.Black.copy(alpha = 0.86f),
)
private val BadgeShape = RoundedCornerShape(6.dp)

@Composable
internal fun BookshelfCover(
    list: CustomThreadList,
    modifier: Modifier = Modifier,
    thumbnailWidth: Dp = BookshelfCoverThumbnailWidth,
    placeholderIcon: Painter? = null,
    clip: Boolean = true,
) {
    BookshelfCover(
        list.id,
        list.bookshelfTitle(),
        list.bangumi?.coverUrl,
        modifier,
        persistCover = true,
        thumbnailWidth = thumbnailWidth,
        placeholderIcon = placeholderIcon,
        clip = clip,
    )
}

@Composable
internal fun BookshelfCover(
    id: Long,
    title: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    persistCover: Boolean = false,
    thumbnailWidth: Dp? = null,
    placeholderIcon: Painter? = null,
    clip: Boolean = true,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (Math.floorMod(id, 3L)) {
        0L -> colors.primaryContainer to colors.onPrimaryContainer
        1L -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    val url = coverUrl?.takeIf(String::isNotBlank)
    var loadFailed by remember(coverUrl) { mutableStateOf(false) }
    val clipModifier = if (clip) Modifier.clip(MaterialTheme.shapes.medium) else Modifier
    Box(modifier.aspectRatio(2f / 3f).then(clipModifier).background(background)) {
        if (url == null || loadFailed) {
            val initial = remember(title) {
                val trimmed = title.trimStart()
                if (trimmed.isEmpty()) "" else trimmed.take(Character.charCount(trimmed.codePointAt(0)))
            }
            Column(
                modifier = Modifier.align(Alignment.Center).padding(bottom = 16.dp).clearAndSetSemantics {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (initial.isNotEmpty()) {
                    Text(initial, color = foreground, style = MaterialTheme.typography.headlineSmall)
                }
                Icon(
                    placeholderIcon ?: rememberVectorPainter(Icons.Rounded.AutoStories),
                    null,
                    Modifier.size(16.dp),
                    tint = foreground,
                )
            }
        }
        if (url != null) {
            AsyncImage(
                model = rememberBookshelfCoverRequest(url, persist = persistCover, thumbnailWidth = thumbnailWidth),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                onError = { loadFailed = true },
                onSuccess = { loadFailed = false },
            )
        }
        overlay()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookshelfCoverCard(
    list: CustomThreadList,
    settings: BookshelfDisplaySettings,
    unreadCount: Int,
    downloadedCount: Int,
    placeholderIcon: Painter,
    refreshing: Boolean,
    refreshEnabled: Boolean,
    onOpen: () -> Unit,
    onRefresh: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onMarkAllRead: (() -> Unit)?,
    coverThumbnailWidth: Dp,
    coverModifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val hasActions = onRefresh != null || onEdit != null || onDownload != null || onMarkAllRead != null
    val title = list.bookshelfTitle()
    val unread = if (settings.showUnreadBadge) unreadCount else 0
    val downloaded = if (settings.showDownloadedBadge) downloadedCount else 0
    val moreActions = stringResource(R.string.custom_list_more_actions)

    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).combinedClickable(
            role = Role.Button,
            onClick = onOpen,
            onLongClickLabel = moreActions,
            onLongClick = if (hasActions) ({ menuOpen = true }) else null,
        ),
    ) {
        if (settings.layoutMode == BookshelfLayoutMode.LIST) {
            val keywords = remember(list.keywords) { list.keywords.joinToString(" · ") }
            val nowMillis = remember(list.lastSyncedAt) { System.currentTimeMillis() }
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(68.dp).then(coverModifier).clip(MaterialTheme.shapes.medium)) {
                    BookshelfCover(list, Modifier.fillMaxWidth(), coverThumbnailWidth, placeholderIcon, clip = false)
                    if (refreshing) SyncIndicator(Modifier.align(Alignment.TopEnd).padding(4.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(
                            R.string.custom_list_search_summary,
                            stringResource(list.searchType.labelResource()),
                            keywords,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        bookshelfSyncTimeText(list.lastSyncedAt, nowMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BookshelfBadges(downloaded, unread)
                    if (list.searchForumId != null || list.autoRefreshIntervalHours > 0 || list.autoDownloadNewThreads) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            list.searchForumId?.let { forumId ->
                                ListRuleTag(
                                    Icons.Rounded.Forum,
                                    list.searchForumName?.takeIf(String::isNotBlank)
                                        ?: stringResource(R.string.custom_list_search_scope_forum_fallback, forumId),
                                )
                            }
                            if (list.autoRefreshIntervalHours > 0) {
                                ListRuleTag(
                                    Icons.Rounded.Autorenew,
                                    stringResource(
                                        R.string.custom_list_badge_auto_refresh,
                                        list.autoRefreshIntervalHours,
                                    ),
                                )
                            }
                            if (list.autoDownloadNewThreads) {
                                ListRuleTag(
                                    Icons.Rounded.Download,
                                    stringResource(R.string.custom_list_badge_auto_download),
                                )
                            }
                        }
                    }
                }
                if (hasActions) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, moreActions)
                    }
                }
            }
        } else {
            val compact = settings.layoutMode == BookshelfLayoutMode.COMPACT_GRID
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().then(coverModifier).clip(MaterialTheme.shapes.medium)) {
                    BookshelfCover(list, Modifier.fillMaxWidth(), coverThumbnailWidth, placeholderIcon, clip = false)
                    if (compact) {
                        Text(
                            title,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(CoverTitleScrimBrush)
                                .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.weight(1f)) { BookshelfBadges(downloaded, unread) }
                        if (refreshing) SyncIndicator()
                    }
                }
                if (!compact) {
                    Text(
                        title,
                        modifier = Modifier.padding(horizontal = 4.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (menuOpen && hasActions) {
            DropdownMenu(expanded = true, onDismissRequest = { menuOpen = false }) {
                val dismiss = { menuOpen = false }
                BookshelfMenuAction(
                    R.string.custom_list_refresh_single,
                    Icons.Rounded.Refresh,
                    onRefresh,
                    dismiss,
                    refreshEnabled,
                )
                BookshelfMenuAction(R.string.bookshelf_download, Icons.Rounded.Download, onDownload, dismiss)
                BookshelfMenuAction(R.string.custom_list_edit, Icons.Rounded.Edit, onEdit, dismiss)
                BookshelfMenuAction(R.string.custom_list_mark_all_read, Icons.Rounded.DoneAll, onMarkAllRead, dismiss)
            }
        }
    }
}

@Composable
private fun BookshelfMenuAction(
    label: Int,
    icon: ImageVector,
    action: (() -> Unit)?,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    if (action == null) return
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        onClick = {
            onDismiss()
            action()
        },
    )
}

@Composable
private fun ListRuleTag(icon: ImageVector, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun BookshelfBadges(downloaded: Int, unread: Int) {
    if (downloaded == 0 && unread == 0) return
    val colors = MaterialTheme.colorScheme
    Row(Modifier.clip(BadgeShape)) {
        if (downloaded > 0) {
            CountBadge(
                downloaded,
                R.string.bookshelf_downloaded_count,
                colors.tertiaryContainer,
                colors.onTertiaryContainer,
            )
        }
        if (unread > 0) {
            CountBadge(unread, R.string.custom_list_filter_unread_count, colors.primary, colors.onPrimary)
        }
    }
}

@Composable
private fun CountBadge(count: Int, label: Int, background: Color, foreground: Color) {
    val description = stringResource(label, count)
    Text(
        count.toString(),
        modifier = Modifier.background(background).padding(horizontal = 5.dp, vertical = 2.dp)
            .clearAndSetSemantics { contentDescription = description },
        color = foreground,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
    )
}

@Composable
private fun SyncIndicator(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.custom_list_sync_starting)
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
        CircularProgressIndicator(
            modifier = Modifier.padding(3.dp).size(14.dp).semantics { contentDescription = description },
            strokeWidth = 2.dp,
        )
    }
}

@Composable
internal fun bookshelfSyncTimeText(lastSyncedAt: Long?, nowMillis: Long): String =
    when (val badge = resolveSyncTimeBadge(lastSyncedAt, nowMillis)) {
        SyncTimeBadge.Never -> stringResource(R.string.custom_list_sync_never)
        SyncTimeBadge.JustNow -> stringResource(R.string.custom_list_sync_just_now)
        is SyncTimeBadge.MinutesAgo -> stringResource(R.string.custom_list_sync_minutes_ago, badge.minutes)
        is SyncTimeBadge.HoursAgo -> stringResource(R.string.custom_list_sync_hours_ago, badge.hours)
        is SyncTimeBadge.DaysAgo -> stringResource(R.string.custom_list_sync_days_ago, badge.days)
    }

private fun YamiboThreadSearchType.labelResource() = when (this) {
    YamiboThreadSearchType.KEYWORD -> R.string.custom_list_search_keyword
    YamiboThreadSearchType.TITLE -> R.string.custom_list_search_title
    YamiboThreadSearchType.USER_ID -> R.string.custom_list_search_user_id
}
