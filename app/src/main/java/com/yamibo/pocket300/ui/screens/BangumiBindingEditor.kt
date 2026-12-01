package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiApi
import com.yamibo.pocket300.api.BangumiSubjectDetail
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BangumiBindingEditor(
    listName: String,
    api: BangumiApi,
    binding: BangumiSubjectBinding?,
    enabled: Boolean,
    refreshing: Boolean,
    refreshFailed: Boolean,
    onBindingChange: (BangumiSubjectBinding?) -> Unit,
    onRefresh: (BangumiSubjectBinding) -> Unit,
    onImportAliases: (BangumiSubjectBinding) -> Unit,
) {
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val canEdit = enabled && !refreshing

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.bangumi_binding_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (binding == null) {
                Text(stringResource(R.string.bangumi_binding_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(enabled = canEdit, onClick = { showSearch = true }) {
                    Text(stringResource(R.string.bangumi_bind))
                }
            } else {
                BangumiSubjectRow(binding.coverUrl, binding.nameCn, binding.name) {
                    binding.score?.let { BangumiSubjectMetadata(stringResource(R.string.bangumi_score, it)) }
                    if (binding.totalEps > 0) {
                        BangumiSubjectMetadata(stringResource(R.string.bangumi_episodes, binding.totalEps))
                    }
                    if (binding.totalVolumes > 0) {
                        BangumiSubjectMetadata(stringResource(R.string.bangumi_volumes, binding.totalVolumes))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = canEdit, onClick = { showSearch = true }) {
                        Text(stringResource(R.string.bangumi_rebind))
                    }
                    TextButton(enabled = canEdit, onClick = { onBindingChange(null) }) {
                        Text(stringResource(R.string.bangumi_unbind))
                    }
                    TextButton(enabled = canEdit, onClick = { onRefresh(binding) }) {
                        Text(stringResource(R.string.bangumi_refresh))
                    }
                    TextButton(enabled = canEdit, onClick = { onImportAliases(binding) }) {
                        Text(stringResource(R.string.bangumi_import_aliases))
                    }
                }
                if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (refreshFailed) {
                    Text(
                        stringResource(R.string.bangumi_refresh_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    if (showSearch) {
        BangumiSearchDialog(
            api = api,
            initialKeyword = listName,
            onDismiss = { showSearch = false },
            onSelected = { detail ->
                onBindingChange(detail.toBinding(binding))
                showSearch = false
            },
        )
    }
}

@Composable
internal fun BangumiSubjectRow(
    coverUrl: String?,
    nameCn: String,
    name: String,
    modifier: Modifier = Modifier,
    metadata: @Composable () -> Unit,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AsyncImage(
            model = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 48.dp, height = 72.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                nameCn.ifBlank { name }.ifBlank { stringResource(R.string.bangumi_untitled) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (nameCn.isNotBlank() && name.isNotBlank() && name != nameCn) {
                BangumiSubjectMetadata(name)
            }
            metadata()
        }
    }
}

@Composable
internal fun BangumiSubjectMetadata(value: String) {
    Text(
        value,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

internal fun BangumiSubjectDetail.toBinding(previous: BangumiSubjectBinding?): BangumiSubjectBinding {
    val tracking = previous?.takeIf { it.subjectId == id }
    return BangumiSubjectBinding(
        subjectId = id,
        subjectType = type,
        name = name,
        nameCn = nameCn,
        coverUrl = coverUrl,
        summary = summary,
        score = score,
        rank = rank,
        totalEps = totalEps,
        totalVolumes = totalVolumes,
        tags = tags,
        aliases = aliases,
        collectionType = tracking?.collectionType,
        epStatus = tracking?.epStatus,
        volStatus = tracking?.volStatus,
        userRate = tracking?.userRate,
        metadataUpdatedAt = System.currentTimeMillis(),
        collectionSyncedAt = tracking?.collectionSyncedAt,
    )
}
