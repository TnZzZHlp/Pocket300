package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GetForumThreadsInput
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumChild
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.load

@Composable
internal fun CustomListForumPickerDialog(
    selectedForumId: Int?,
    cachedForumIndex: YamiboForumIndex?,
    onForumIndexLoaded: (YamiboForumIndex) -> Unit,
    onSelect: (forumId: Int?, forumName: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var forumIndexState by remember(cachedForumIndex) {
        mutableStateOf<LoadState<YamiboForumIndex>>(
            cachedForumIndex?.let { LoadState.Ready(it) } ?: LoadState.Loading,
        )
    }
    var reloadToken by remember { mutableIntStateOf(0) }
    var activeParent by remember { mutableStateOf<YamiboForum?>(null) }
    var subforumsState by remember { mutableStateOf<LoadState<List<YamiboForumChild>>>(LoadState.Loading) }
    var subforumReloadToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadToken) {
        if (forumIndexState is LoadState.Ready && reloadToken == 0) return@LaunchedEffect
        forumIndexState = LoadState.Loading
        val loaded = load { api.forums.getForumIndex() }
        forumIndexState = loaded
        if (loaded is LoadState.Ready) {
            onForumIndexLoaded(loaded.value)
        }
    }

    LaunchedEffect(activeParent?.id, subforumReloadToken) {
        val parent = activeParent ?: return@LaunchedEffect
        subforumsState = LoadState.Loading
        subforumsState = load {
            api.threads.getForumThreads(GetForumThreadsInput(forumId = parent.id, page = 1, pageSize = 1)).subforums
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val parent = activeParent
            Text(parent?.name ?: stringResource(R.string.custom_list_forum_picker_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val parent = activeParent
                if (parent != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeParent = null }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.custom_list_forum_picker_back),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ForumPickerRow(
                        title = stringResource(R.string.custom_list_forum_picker_whole_forum, parent.name),
                        selected = selectedForumId == parent.id,
                        onClick = { onSelect(parent.id, parent.name) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    when (val state = subforumsState) {
                        LoadState.Loading -> Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                        is LoadState.Failed -> Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                stringResource(R.string.custom_list_forum_picker_subforum_load_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { subforumReloadToken++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                        is LoadState.Ready -> {
                            if (state.value.isEmpty()) {
                                Text(
                                    stringResource(R.string.custom_list_forum_picker_no_subforums),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp),
                                )
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                    items(state.value, key = { it.id }, contentType = { "subforum" }) { subforum ->
                                        ForumPickerRow(
                                            title = subforum.name,
                                            selected = selectedForumId == subforum.id,
                                            onClick = { onSelect(subforum.id, subforum.name) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    when (val state = forumIndexState) {
                        LoadState.Loading -> Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                stringResource(R.string.custom_list_forum_picker_loading),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is LoadState.Failed -> Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                stringResource(R.string.custom_list_forum_picker_load_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { reloadToken++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                        is LoadState.Ready -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            item(key = "site", contentType = "site") {
                                ForumPickerRow(
                                    title = stringResource(R.string.custom_list_search_scope_site),
                                    selected = selectedForumId == null,
                                    onClick = { onSelect(null, null) },
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                            }
                            state.value.categories.forEach { category ->
                                if (category.forums.isNotEmpty()) {
                                    item(key = "cat-${category.id}", contentType = "category") {
                                        Text(
                                            category.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                                        )
                                    }
                                    items(
                                        category.forums,
                                        key = { "forum-${it.id}" },
                                        contentType = { "forum" },
                                    ) { forum ->
                                        ForumPickerRow(
                                            title = forum.name,
                                            selected = selectedForumId == forum.id,
                                            onClick = { onSelect(forum.id, forum.name) },
                                            trailingAction = {
                                                TextButton(onClick = { activeParent = forum }) {
                                                    Text(stringResource(R.string.custom_list_forum_picker_subforums))
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.custom_list_cancel))
            }
        },
    )
}

@Composable
private fun ForumPickerRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        trailingAction?.invoke()
    }
}
