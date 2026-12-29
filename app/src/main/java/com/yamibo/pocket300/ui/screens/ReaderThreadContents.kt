package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.CustomListThread

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderThreadContents(
    threads: List<CustomListThread>,
    currentIndex: Int,
    canShowFloors: Boolean,
    onShowFloors: () -> Unit,
    onSelect: (CustomListThread) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentThreadId = threads[currentIndex].threadId
    val list = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.reader_thread_contents),
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(onClick = onShowFloors, enabled = canShowFloors) {
                    Text(stringResource(R.string.reader_view_thread_floors))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                state = list,
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(threads, key = { it.threadId }, contentType = { "thread" }) { thread ->
                    Surface(
                        selected = thread.threadId == currentThreadId,
                        onClick = { onSelect(thread) },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (thread.threadId == currentThreadId) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            thread.subject,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
