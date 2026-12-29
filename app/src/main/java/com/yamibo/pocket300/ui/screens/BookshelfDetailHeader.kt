package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.ui.BookshelfCoverThumbnailWidth
import com.yamibo.pocket300.ui.ContentFadeInDurationMillis
import com.yamibo.pocket300.ui.icons.AutoStories
import com.yamibo.pocket300.ui.icons.ExpandMore
import com.yamibo.pocket300.ui.rememberBookshelfCoverRequest
import com.yamibo.pocket300.ui.theme.PocketMotion

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookshelfDetailHeader(
    list: CustomThreadList,
    showBackground: Boolean,
    topPadding: Dp = 0.dp,
    coverSharedModifier: Modifier = Modifier,
) {
    val bangumi = list.bangumi
    val coverUrl = bangumi?.coverUrl?.takeIf(String::isNotBlank)
    val title = list.bookshelfTitle()
    val subtitles = remember(bangumi?.nameCn, bangumi?.name, title) {
        listOfNotNull(bangumi?.nameCn, bangumi?.name)
            .filter { it.isNotBlank() && it != title }
            .distinct()
            .joinToString(" · ")
    }
    val nowMillis = remember(list.lastSyncedAt) { System.currentTimeMillis() }
    val colors = MaterialTheme.colorScheme
    var previewOpen by rememberSaveable(list.id, coverUrl) { mutableStateOf(false) }
    val backgroundAlphaState = animateFloatAsState(
        targetValue = if (showBackground) 1f else 0f,
        animationSpec = tween(ContentFadeInDurationMillis),
        label = "bookshelf-background-alpha",
    )
    val showBackdrop by remember(showBackground) {
        derivedStateOf { showBackground || backgroundAlphaState.value > 0f }
    }
    Box(Modifier.fillMaxWidth()) {
        if (coverUrl != null && showBackdrop) {
            val gradient = remember(colors.surface) {
                Brush.verticalGradient(listOf(Color.Transparent, colors.surface))
            }
            AsyncImage(
                model = rememberBookshelfCoverRequest(coverUrl, thumbnailWidth = BookshelfCoverThumbnailWidth),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = 0.18f * backgroundAlphaState.value },
            )
            Box(Modifier.matchParentSize().background(gradient))
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = topPadding + 8.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val previewLabel = stringResource(R.string.bookshelf_preview_cover)
            val coverModifier = Modifier.width(BookshelfCoverThumbnailWidth).then(coverSharedModifier)
            BookshelfCover(
                list,
                modifier = if (coverUrl == null) coverModifier else coverModifier
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button, onClick = { previewOpen = true })
                    .semantics { contentDescription = previewLabel },
                placeholderIcon = rememberVectorPainter(Icons.Rounded.AutoStories),
                clip = coverUrl == null,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitles.isNotEmpty()) {
                    Text(
                        subtitles,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (bangumi != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val score = bangumi.score
                        val rank = bangumi.rank
                        if (score != null || rank != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (score != null) {
                                    Icon(Icons.Rounded.Star, null, Modifier.size(16.dp), tint = colors.primary)
                                    Text(
                                        stringResource(R.string.bookshelf_score, score),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                if (rank != null) {
                                    val label = if (score == null) R.string.bookshelf_rank else R.string.bookshelf_rank_with_score
                                    Text(
                                        stringResource(label, rank),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                        if (bangumi.totalEps > 0) {
                            Text(
                                stringResource(R.string.bangumi_episodes, bangumi.totalEps),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        if (bangumi.totalVolumes > 0) {
                            Text(
                                stringResource(R.string.bangumi_volumes, bangumi.totalVolumes),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Text(
                    bookshelfSyncTimeText(list.lastSyncedAt, nowMillis),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    if (previewOpen && coverUrl != null) {
        Dialog(
            onDismissRequest = { previewOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .clickable { previewOpen = false }
                    .padding(16.dp),
            ) {
                AsyncImage(
                    model = rememberBookshelfCoverRequest(coverUrl),
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize().align(Alignment.Center),
                    contentScale = ContentScale.Fit,
                )
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = colors.surfaceContainer,
                ) {
                    IconButton(onClick = { previewOpen = false }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.action_dismiss))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookshelfBangumiSummary(bangumi: BangumiSubjectBinding) {
    var expanded by rememberSaveable(bangumi.subjectId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val hasSummary = bangumi.summary.isNotBlank()
    val hasTags = bangumi.tags.isNotEmpty()
    val toggleLabel = stringResource(
        if (expanded) R.string.bookshelf_collapse_summary else R.string.bookshelf_expand_summary,
    )
    val chevronRotation = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = PocketMotion.enterTween(),
        label = "bookshelfSummaryChevron",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = PocketMotion.sizeEnterTween())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (hasSummary) {
            var overflows by remember(bangumi.summary) { mutableStateOf(false) }
            val canExpand = overflows || hasTags || expanded
            val summaryModifier = if (canExpand) {
                Modifier.clickable(role = Role.Button, onClickLabel = toggleLabel) { expanded = !expanded }
            } else {
                Modifier
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 20.dp).then(summaryModifier)) {
                Text(
                    bangumi.summary,
                    modifier = Modifier.fillMaxWidth().padding(end = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
                )
                if (canExpand) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(20.dp)
                            .graphicsLayer { rotationZ = chevronRotation.value },
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        } else if (hasTags) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 28.dp)
                    .clickable(role = Role.Button, onClickLabel = toggleLabel) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.bookshelf_tags_accordion, bangumi.tags.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = chevronRotation.value },
                    tint = colors.onSurfaceVariant,
                )
            }
        }
        if (hasTags) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(PocketMotion.enterTween()),
                exit = fadeOut(PocketMotion.exitTween()),
            ) {
                FlowRow(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    bangumi.tags.forEach { tag ->
                        Text(
                            tag,
                            modifier = Modifier
                                .background(colors.secondaryContainer, MaterialTheme.shapes.small)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            color = colors.onSecondaryContainer,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}
