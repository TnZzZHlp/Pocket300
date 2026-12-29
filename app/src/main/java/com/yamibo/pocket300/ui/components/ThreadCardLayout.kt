package com.yamibo.pocket300.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.yamibo.pocket300.ui.copyLinkToClipboard
import com.yamibo.pocket300.ui.openInExternalBrowser
import com.yamibo.pocket300.ui.rememberThreadAuthor
import com.yamibo.pocket300.ui.rememberThreadLastReadFloor
import com.yamibo.pocket300.ui.theme.ThreadFeedTitleStyle

private val EmptyAuthor = YamiboPostAuthor(null, null, "")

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
    browserUrlProvider: (() -> String)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hasMenu = browserUrl != null || browserUrlProvider != null
    var menuExpanded by remember(hasMenu) { mutableStateOf(false) }
    val background = modifier.fillMaxWidth().background(colors.containerColor)
    val cardModifier = if (hasMenu) {
        val haptic = LocalHapticFeedback.current
        background.combinedClickable(
            onClick = onClick,
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                menuExpanded = true
            },
        )
    } else {
        background.clickable(onClick = onClick)
    }
    Column(modifier = cardModifier) {
        val currentContentColor = LocalContentColor.current
        if (colors.contentColor != currentContentColor) {
            CompositionLocalProvider(LocalContentColor provides colors.contentColor) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (menuExpanded) {
            val context = LocalContext.current
            val resolveUrl = browserUrlProvider ?: { requireNotNull(browserUrl) }
            DropdownMenu(
                expanded = true,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_open_in_browser)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        openInExternalBrowser(context, resolveUrl())
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_copy_link)) },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        copyLinkToClipboard(context, resolveUrl())
                    },
                )
            }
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
    readingFloor: Int? = rememberThreadLastReadFloor(threadId),
    resolveMissingAuthor: Boolean = false,
    resolvedAuthor: YamiboPostAuthor? = rememberThreadAuthor(threadId, author, resolveMissingAuthor),
    headerTrailing: (@Composable () -> Unit)? = null,
    footerTrailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PostAuthorAvatar(
                author = resolvedAuthor ?: EmptyAuthor,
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
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.thread_card_sticky),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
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
