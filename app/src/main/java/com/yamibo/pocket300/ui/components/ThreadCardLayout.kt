package com.yamibo.pocket300.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.Comment
import com.yamibo.pocket300.ui.icons.Link
import com.yamibo.pocket300.ui.icons.OpenInNew
import com.yamibo.pocket300.ui.icons.PushPin
import com.yamibo.pocket300.ui.icons.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.ui.LocalReadingHistory
import com.yamibo.pocket300.ui.copyLinkToClipboard
import com.yamibo.pocket300.ui.lastReadFloor
import com.yamibo.pocket300.ui.openInExternalBrowser
import com.yamibo.pocket300.ui.rememberThreadAuthor
import com.yamibo.pocket300.ui.theme.ThreadFeedTitleStyle

@Composable
internal fun threadCardColors(selected: Boolean = false, sticky: Boolean = false) = CardDefaults.cardColors(
    containerColor = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        sticky -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    },
)

@Composable
internal fun threadCardBorder(selected: Boolean = false): BorderStroke? =
    if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null

@Composable
internal fun ThreadCardSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: CardColors = threadCardColors(),
    browserUrl: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (browserUrl == null) {
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = RectangleShape,
            colors = colors,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        return
    }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuExpanded = true
                    },
                ),
            shape = RectangleShape,
            colors = colors,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_in_browser)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    openInExternalBrowser(context, browserUrl)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_copy_link)) },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    copyLinkToClipboard(context, browserUrl)
                },
            )
        }
    }
}

@Composable
internal fun ThreadCardContent(
    threadId: Int,
    subject: String,
    dateText: String,
    modifier: Modifier = Modifier,
    author: YamiboPostAuthor? = null,
    category: String? = null,
    isSticky: Boolean = false,
    replyCount: Int? = null,
    viewCount: Int? = null,
    supporting: String? = null,
    readingFloor: Int? = lastReadFloor(threadId, LocalReadingHistory.current),
    resolveMissingAuthor: Boolean = false,
    headerTrailing: (@Composable () -> Unit)? = null,
    footerTrailing: (@Composable () -> Unit)? = null,
) {
    val resolvedAuthor = rememberThreadAuthor(threadId, author, resolveMissingAuthor)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PostAuthorAvatar(
                author = resolvedAuthor ?: YamiboPostAuthor(null, null, ""),
                size = 22.dp,
                useInitials = false,
            )
            ThreadCardMetadata(
                modifier = Modifier.weight(1f),
                horizontalSpacing = 6.dp,
                verticalSpacing = 2.dp,
            ) {
                resolvedAuthor?.name?.takeIf(String::isNotBlank)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (dateText.isNotBlank()) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (isSticky) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = stringResource(R.string.thread_card_sticky),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            category?.takeIf(String::isNotBlank)?.let {
                Text(
                    text = it,
                    modifier = Modifier
                        .widthIn(max = 120.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            headerTrailing?.invoke()
        }
        ThreadCardTitle(
            subject = subject,
            threadId = threadId,
            maxLines = 2,
            textStyle = ThreadFeedTitleStyle,
            showDownloadedIndicator = false,
        )
        supporting?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadCardMetadata(
                modifier = Modifier.weight(1f),
                horizontalSpacing = 12.dp,
                verticalSpacing = 6.dp,
            ) {
                replyCount?.let {
                    ThreadMetric(Icons.AutoMirrored.Rounded.Comment, it, stringResource(R.string.thread_card_replies, it))
                }
                viewCount?.let {
                    ThreadMetric(Icons.Rounded.Visibility, it, stringResource(R.string.thread_card_views, it))
                }
                ThreadDownloadedIndicator(threadId)
                readingFloor?.let { LastReadPosition(it) }
            }
            footerTrailing?.invoke()
        }
    }
}

@Composable
private fun ThreadMetric(icon: ImageVector, count: Int, description: String) {
    Row(
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = description }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
