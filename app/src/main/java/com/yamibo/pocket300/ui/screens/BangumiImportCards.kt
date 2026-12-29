package com.yamibo.pocket300.ui.screens

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.BangumiImportCandidate

private val CoverTitleScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.4f to Color.Black.copy(alpha = 0.72f),
    1f to Color.Black.copy(alpha = 0.86f),
)
private val BadgeShape = RoundedCornerShape(6.dp)

@Composable
internal fun BangumiImportCoverCard(
    item: BangumiImportCandidate,
    bound: Boolean,
    selected: Boolean,
    enabled: Boolean,
    placeholderIcon: Painter,
    thumbnailWidth: Dp,
    onSelectedChange: (Boolean) -> Unit,
) {
    val title = item.displayTitle()
    val shape = MaterialTheme.shapes.medium
    val colors = MaterialTheme.colorScheme
    val border = if (selected && !bound) Modifier.border(2.5.dp, colors.primary, shape) else Modifier
    Box(
        Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)
            .background(if (bound) Color.Black else colors.surface)
            .then(border)
            .toggleable(selected, enabled = enabled && !bound, role = Role.Checkbox, onValueChange = onSelectedChange),
    ) {
        BookshelfCover(
            id = item.subjectId.toLong(),
            title = title,
            coverUrl = item.coverUrl,
            modifier = Modifier.matchParentSize(),
            thumbnailWidth = thumbnailWidth,
            placeholderIcon = placeholderIcon,
            clip = false,
        ) {
            Text(
                title,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(CoverTitleScrimBrush)
                    .padding(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val badgeModifier = Modifier.align(Alignment.TopStart).padding(5.dp)
        if (bound) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.58f)))
            BangumiImportBadge(
                stringResource(R.string.bangumi_import_already_bound), colors.primary, colors.onPrimary, badgeModifier,
            )
        } else {
            item.score?.let {
                BangumiImportBadge(
                    stringResource(R.string.bangumi_import_score, it), Color.Black.copy(alpha = 0.66f),
                    Color.White, badgeModifier,
                )
            }
            if (selected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp)
                        .background(colors.onPrimary, CircleShape),
                )
            }
        }
    }
}

@Composable
internal fun BangumiImportRow(
    item: BangumiImportCandidate,
    bound: Boolean,
    selected: Boolean,
    enabled: Boolean,
    placeholderIcon: Painter,
    thumbnailWidth: Dp,
    onSelectedChange: (Boolean) -> Unit,
) {
    val title = item.displayTitle()
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().alpha(if (bound) 0.55f else 1f),
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .toggleable(selected, enabled = enabled && !bound, role = Role.Checkbox, onValueChange = onSelectedChange)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BookshelfCover(
                item.subjectId.toLong(), title, item.coverUrl, Modifier.width(thumbnailWidth),
                thumbnailWidth = thumbnailWidth,
                placeholderIcon = placeholderIcon,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.name.isNotBlank() && item.name != title) {
                    BangumiImportSecondaryText(item.name)
                }
                val resources = LocalResources.current
                val metadata = remember(item, resources, LocalConfiguration.current) { item.importMetadata(resources) }
                if (metadata.isNotEmpty()) BangumiImportSecondaryText(metadata)
            }
            if (bound) {
                BangumiImportBadge(
                    stringResource(R.string.bangumi_import_already_bound),
                    colors.secondaryContainer, colors.onSecondaryContainer, shape = CircleShape,
                )
            } else {
                Checkbox(checked = selected, enabled = enabled, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun BangumiImportSecondaryText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BangumiImportBadge(
    label: String,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    shape: Shape = BadgeShape,
) {
    Text(
        label,
        modifier = modifier.background(background, shape).padding(horizontal = 6.dp, vertical = 3.dp),
        color = foreground,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BangumiImportCandidate.displayTitle(): String =
    nameCn.ifBlank { name }.ifBlank { stringResource(R.string.bangumi_untitled) }

private fun BangumiImportCandidate.importMetadata(resources: Resources): String {
    val statusLabel = bangumiCollectionStatusLabel(collectionType)
    val progress = epStatus?.takeIf { it > 0 }?.let {
        resources.getString(
            if (subjectType == 1) R.string.bangumi_import_read_episodes else R.string.bangumi_import_watched_episodes,
            it,
        )
    }
    val volumeProgress = volStatus?.takeIf { it > 0 }?.let {
        resources.getString(R.string.bangumi_import_read_volumes, it)
    }
    val parts = if (statusLabel != null || progress != null || volumeProgress != null) {
        listOfNotNull(statusLabel?.let { resources.getString(it) }, progress, volumeProgress)
    } else {
        listOfNotNull(
            score?.let { resources.getString(R.string.bangumi_import_score, it) },
            totalEps.takeIf { it > 0 }?.let {
                val label = if (subjectType == 1) R.string.bangumi_import_episodes
                    else R.string.bangumi_import_anime_episodes
                resources.getString(label, it)
            },
            totalVolumes.takeIf { it > 0 }?.let { resources.getString(R.string.bangumi_import_volumes, it) },
        )
    }
    return parts.joinToString(resources.getString(R.string.bangumi_import_metadata_separator))
}
