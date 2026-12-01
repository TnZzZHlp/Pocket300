package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiApi
import com.yamibo.pocket300.api.BangumiSubjectDetail
import com.yamibo.pocket300.api.BangumiSubjectSearchItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class SubjectFilter(val label: Int, val types: List<Int>) {
    BOOK(R.string.bangumi_filter_book, listOf(1)),
    ANIME(R.string.bangumi_filter_anime, listOf(2)),
    ALL(R.string.bangumi_filter_all, emptyList()),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BangumiSearchDialog(
    api: BangumiApi,
    initialKeyword: String,
    onDismiss: () -> Unit,
    onSelected: (BangumiSubjectDetail) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var keyword by rememberSaveable { mutableStateOf(initialKeyword.trim()) }
    var filter by rememberSaveable { mutableStateOf(SubjectFilter.BOOK) }
    var results by remember { mutableStateOf<List<BangumiSubjectSearchItem>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun search() {
        if (busy || keyword.isBlank()) return
        busy = true
        error = null
        results = null
        scope.launch {
            try {
                results = api.searchSubjects(keyword, types = filter.types)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = R.string.bangumi_search_failed
            } finally {
                busy = false
            }
        }
    }

    fun select(item: BangumiSubjectSearchItem) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                onSelected(api.getSubjectDetail(item.id))
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = R.string.bangumi_detail_failed
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bangumi_search_title)) },
        text = {
            val focusManager = LocalFocusManager.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = {
                        keyword = it
                        results = null
                        error = null
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.bangumi_search_keyword)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        search()
                    }),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SubjectFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            enabled = !busy,
                            onClick = {
                                if (filter != option) {
                                    filter = option
                                    results = null
                                    error = null
                                }
                            },
                            label = { Text(stringResource(option.label)) },
                        )
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                results?.let { subjects ->
                    if (subjects.isEmpty()) {
                        Text(stringResource(R.string.bangumi_no_results))
                    } else {
                        LazyColumn(Modifier.heightIn(max = 280.dp)) {
                            items(subjects) { item ->
                                BangumiSubjectRow(
                                    item.coverUrl, item.nameCn, item.name,
                                    modifier = Modifier.clickable(enabled = !busy) {
                                        focusManager.clearFocus()
                                        select(item)
                                    }.padding(vertical = 6.dp),
                                ) {
                                    item.score?.let {
                                        BangumiSubjectMetadata(stringResource(R.string.bangumi_score, it))
                                    }
                                    item.date?.let {
                                        BangumiSubjectMetadata(stringResource(R.string.bangumi_release_date, it))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val focusManager = LocalFocusManager.current
            TextButton(enabled = !busy && keyword.isNotBlank(), onClick = {
                focusManager.clearFocus()
                search()
            }) {
                Text(stringResource(R.string.bangumi_search))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.custom_list_cancel)) }
        },
    )
}
