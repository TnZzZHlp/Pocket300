package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.BangumiSubjectBinding

@Composable
internal fun BookshelfDetailActions(
    bangumi: BangumiSubjectBinding?,
    canModify: Boolean,
    canRefresh: Boolean,
    canDownload: Boolean,
    onRefresh: () -> Unit,
    onDownload: () -> Unit,
    onEdit: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val browserError = stringResource(R.string.bookshelf_open_bangumi_failed)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        BookshelfAction(
            Modifier.weight(1f),
            Icons.Rounded.Refresh,
            R.string.bookshelf_update,
            enabled = canRefresh,
            onClick = onRefresh,
        )
        BookshelfAction(
            Modifier.weight(1f),
            Icons.Rounded.Public,
            R.string.bookshelf_bangumi,
            enabled = bangumi != null || canModify,
            subtitle = bangumiStatus(bangumi),
            onClick = {
                if (bangumi == null) {
                    onEdit()
                } else {
                    try {
                        uriHandler.openUri("https://bgm.tv/subject/${bangumi.subjectId}")
                    } catch (_: IllegalArgumentException) {
                        Toast.makeText(context, browserError, Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
        BookshelfAction(
            Modifier.weight(1f),
            Icons.Rounded.Download,
            R.string.bookshelf_download,
            enabled = canDownload,
            onClick = onDownload,
        )
        BookshelfAction(
            Modifier.weight(1f),
            Icons.Rounded.Edit,
            R.string.bookshelf_edit,
            enabled = canModify,
            onClick = onEdit,
        )
    }
}

@Composable
private fun BookshelfAction(
    modifier: Modifier,
    icon: ImageVector,
    @StringRes label: Int,
    enabled: Boolean,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val color = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
    Column(
        modifier.heightIn(min = 72.dp).clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Text(
            stringResource(label),
            color = color,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun bangumiStatus(bangumi: BangumiSubjectBinding?): String {
    if (bangumi == null) return stringResource(R.string.bookshelf_bangumi_unbound)
    val status = when (bangumi.collectionType) {
        1 -> R.string.bookshelf_bangumi_wish
        2 -> R.string.bookshelf_bangumi_completed
        3 -> R.string.bookshelf_bangumi_in_progress
        4 -> R.string.bookshelf_bangumi_on_hold
        5 -> R.string.bookshelf_bangumi_dropped
        else -> null
    }
    return when {
        status != null -> stringResource(status)
        bangumi.score != null -> stringResource(R.string.bangumi_score, bangumi.score)
        else -> stringResource(R.string.bookshelf_bangumi_bound)
    }
}

@Composable
internal fun BookshelfDownloadDialog(
    unreadCount: Int,
    totalCount: Int,
    enabled: Boolean,
    onDownloadUnread: () -> Unit,
    onDownloadAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookshelf_download_title)) },
        text = {
            Column {
                TextButton(enabled = enabled && unreadCount > 0, onClick = onDownloadUnread) {
                    Text(stringResource(R.string.bookshelf_download_unread, unreadCount))
                }
                TextButton(enabled = enabled && totalCount > 0, onClick = onDownloadAll) {
                    Text(stringResource(R.string.bookshelf_download_all, totalCount))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.custom_list_cancel)) }
        },
    )
}
