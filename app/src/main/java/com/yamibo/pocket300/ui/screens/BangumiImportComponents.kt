package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiCollectionItem

private val collectionFilters = listOf(
    3 to R.string.bookshelf_bangumi_in_progress,
    1 to R.string.bookshelf_bangumi_wish,
    2 to R.string.bookshelf_bangumi_completed,
    4 to R.string.bookshelf_bangumi_on_hold,
    5 to R.string.bookshelf_bangumi_dropped,
    null to R.string.bangumi_filter_all,
)

private val subjectFilters = listOf(
    1 to R.string.bangumi_import_book,
    2 to R.string.bangumi_filter_anime,
    null to R.string.bangumi_filter_all,
)

@Composable
internal fun BangumiImportFilters(
    subjectType: Int?,
    collectionType: Int?,
    enabled: Boolean,
    onSubjectTypeChange: (Int?) -> Unit,
    onCollectionTypeChange: (Int?) -> Unit,
) {
    BangumiImportFilterRow(collectionFilters, collectionType, enabled, onCollectionTypeChange)
    BangumiImportFilterRow(subjectFilters, subjectType, enabled, onSubjectTypeChange)
}

@Composable
private fun BangumiImportFilterRow(
    options: List<Pair<Int?, Int>>,
    selected: Int?,
    enabled: Boolean,
    onSelect: (Int?) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                enabled = enabled,
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
internal fun BangumiImportRow(
    item: BangumiCollectionItem,
    bound: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onSelectedChange: (Boolean) -> Unit,
) {
    val subject = item.subject
    val name = subject.nameCn.ifBlank { subject.name }
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = onSelectedChange)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = subject.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 48.dp, height = 72.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Column(Modifier.weight(1f)) {
            Text(
                name.ifBlank { stringResource(R.string.bangumi_untitled) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subject.name.isNotBlank() && subject.name != name) BangumiSubjectMetadata(subject.name)
            subject.score?.let { BangumiSubjectMetadata(stringResource(R.string.bangumi_score, it)) }
            item.epStatus?.let {
                val label = if (subject.type == 1) R.string.bangumi_import_read_episodes
                    else R.string.bangumi_import_watched_episodes
                BangumiSubjectMetadata(stringResource(label, it))
            }
            if (subject.type == 1) {
                item.volStatus?.let { BangumiSubjectMetadata(stringResource(R.string.bangumi_import_read_volumes, it)) }
            }
            if (bound) BangumiSubjectMetadata(stringResource(R.string.bangumi_import_already_bound))
        }
        Checkbox(checked = selected, enabled = enabled, onCheckedChange = null)
    }
}

internal data class BangumiImportProgress(val completed: Int, val total: Int)

@Composable
internal fun BangumiImportActions(
    includeAliases: Boolean,
    onIncludeAliasesChange: (Boolean) -> Unit,
    selectedCount: Int,
    canSelectVisible: Boolean,
    allVisibleSelected: Boolean,
    onSelectVisible: () -> Unit,
    progress: BangumiImportProgress?,
    onImport: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (progress != null) {
                Text(stringResource(R.string.bangumi_import_progress, progress.completed, progress.total))
                LinearProgressIndicator(
                    progress = { progress.completed.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().toggleable(
                        includeAliases, role = Role.Checkbox, onValueChange = onIncludeAliasesChange,
                    ).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = includeAliases, onCheckedChange = null)
                    Text(stringResource(R.string.bangumi_import_include_aliases))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onSelectVisible, enabled = canSelectVisible) {
                        Text(stringResource(
                            if (allVisibleSelected) R.string.bangumi_import_clear_visible
                            else R.string.bangumi_import_select_visible,
                        ))
                    }
                    Button(onImport, enabled = selectedCount > 0) {
                        Text(stringResource(R.string.bangumi_import_selected, selectedCount))
                    }
                }
            }
        }
    }
}
