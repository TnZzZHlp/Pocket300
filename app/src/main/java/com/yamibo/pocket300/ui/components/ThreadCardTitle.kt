package com.yamibo.pocket300.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.DownloadDone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.rememberIsThreadDownloaded
import com.yamibo.pocket300.ui.rememberIsThreadRead
import com.yamibo.pocket300.ui.theme.threadTitleColor

@Composable
internal fun ThreadCardTitle(
    subject: String,
    threadId: Int,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium,
    showDownloadedIndicator: Boolean = true,
) {
    val color = threadTitleColor(MaterialTheme.colorScheme, rememberIsThreadRead(threadId))
    if (!showDownloadedIndicator) {
        Text(
            subject,
            modifier = modifier.fillMaxWidth(),
            style = textStyle,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            subject,
            modifier = Modifier.weight(1f),
            style = textStyle,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        ThreadDownloadedIndicator(threadId)
    }
}

@Composable
internal fun ThreadDownloadedIndicator(threadId: Int) {
    if (!rememberIsThreadDownloaded(threadId)) return

    val description = stringResource(R.string.thread_downloaded)
    Row(
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = description }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.DownloadDone,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.thread_card_downloaded),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
