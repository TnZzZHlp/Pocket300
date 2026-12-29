package com.yamibo.pocket300.ui.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboSmiley
import com.yamibo.pocket300.ui.rememberPostImageRequest

@Composable
internal fun ReplySmileyPanel(
    threadId: Int,
    groups: List<List<YamiboSmiley>>?,
    failed: Boolean,
    onRetry: () -> Unit,
    onPick: (YamiboSmiley) -> Unit,
) {
    var group by rememberSaveable { mutableIntStateOf(0) }
    HorizontalDivider()
    if (!groups.isNullOrEmpty()) {
        val selected = group.coerceIn(groups.indices)
        val gridState = rememberLazyGridState()
        val smileySizePx = with(LocalDensity.current) { 30.dp.roundToPx() }
        LaunchedEffect(selected) { gridState.scrollToItem(0) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            groups.indices.forEach { index ->
                Tab(
                    selected = index == selected,
                    onClick = { group = index },
                    text = { Text(stringResource(R.string.reply_editor_smiley_group, index + 1)) },
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 48.dp),
            state = gridState,
            modifier = Modifier.fillMaxWidth().height(144.dp),
        ) {
            items(groups[selected], key = { it.code }, contentType = { "smiley" }) { smiley ->
                IconButton(onClick = { onPick(smiley) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    AsyncImage(
                        model = rememberPostImageRequest(smiley.imageUrl, threadId, sizePx = smileySizePx),
                        contentDescription = stringResource(R.string.reply_editor_smiley_item, smiley.code),
                        modifier = Modifier.size(30.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    } else {
        Box(Modifier.fillMaxWidth().height(100.dp).padding(8.dp), contentAlignment = Alignment.Center) {
            when {
                failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(stringResource(R.string.reply_editor_smileys_failed))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
                groups == null -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else -> Text(stringResource(R.string.reply_editor_smileys_empty))
            }
        }
    }
}
