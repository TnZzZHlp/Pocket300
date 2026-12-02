package com.yamibo.pocket300.ui.screens

import android.text.Html
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.ChevronLeft
import com.yamibo.pocket300.ui.icons.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboThreadPostsPage
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.decodePostHtmlEntities
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.sanitizePostHtml
import kotlin.math.roundToInt

private val floorPreviewWhitespace = Regex("[\\s\\uFFFC]+")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderFloorContents(
    currentPost: YamiboPost,
    originalPosterId: Int?,
    opOnly: Boolean,
    onOpOnlyChange: (Boolean) -> Unit,
    initialPage: Int,
    cachedPage: YamiboThreadPostsPage?,
    downloadedPosts: List<YamiboPost>?,
    loadPage: suspend (Int) -> YamiboThreadPostsPage,
    onSelect: (YamiboPost, YamiboThreadPostsPage?) -> Unit,
    onDismiss: () -> Unit,
) {
    var pageNumber by remember { mutableIntStateOf(initialPage) }
    var totalPages by remember { mutableIntStateOf(cachedPage?.pagination?.totalPages ?: 1) }
    var retry by remember { mutableIntStateOf(0) }
    val reusablePage = cachedPage?.takeIf { it.pagination.page == pageNumber }
    var pageState: LoadState<YamiboThreadPostsPage> by remember(pageNumber, reusablePage, retry) {
        mutableStateOf(reusablePage?.let { LoadState.Ready(it) } ?: LoadState.Loading)
    }
    LaunchedEffect(pageNumber, reusablePage, retry, downloadedPosts != null) {
        if (downloadedPosts == null && reusablePage == null) {
            pageState = load { loadPage(pageNumber) }
            (pageState as? LoadState.Ready)?.value?.let { totalPages = it.pagination.totalPages }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.reader_floor_contents), style = MaterialTheme.typography.titleLarge)
            Row(
                modifier = Modifier.fillMaxWidth().toggleable(
                    value = opOnly && originalPosterId != null,
                    enabled = originalPosterId != null,
                    role = Role.Switch,
                    onValueChange = onOpOnlyChange,
                ).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.reader_original_poster_only))
                Switch(opOnly && originalPosterId != null, onCheckedChange = null, enabled = originalPosterId != null)
            }
            if (downloadedPosts == null && totalPages > 1) {
                FloorContentsPagination(pageNumber, totalPages, onPageChange = { pageNumber = it })
            }

            val loadedPage = (pageState as? LoadState.Ready)?.value
            val posts = downloadedPosts ?: loadedPage?.posts
            if (posts != null) {
                val authorFilter = originalPosterId.takeIf { opOnly }
                val visiblePosts = if (authorFilter == null) posts else remember(posts, authorFilter) {
                    posts.filter { it.matchesReaderAuthor(authorFilter) }
                }
                if (visiblePosts.isEmpty()) {
                    Text(stringResource(R.string.reader_floor_contents_empty), Modifier.padding(vertical = 24.dp))
                } else {
                    key(pageNumber, authorFilter) {
                        val initialIndex = remember(visiblePosts, currentPost.id) {
                            visiblePosts.indexOfFirst { it.id == currentPost.id }.coerceAtLeast(0)
                        }
                        val list = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), state = list) {
                            items(visiblePosts, key = { it.id }) { post ->
                                FloorContentsEntry(post, selected = post.id == currentPost.id) {
                                    onSelect(post, loadedPage.takeIf { downloadedPosts == null })
                                }
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    when (pageState) {
                        LoadState.Loading -> CircularProgressIndicator()
                        is LoadState.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.reader_floor_contents_load_failed))
                            TextButton(onClick = { retry++ }) { Text(stringResource(R.string.action_retry)) }
                        }
                        is LoadState.Ready -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun FloorContentsPagination(page: Int, totalPages: Int, onPageChange: (Int) -> Unit) {
    var sliderPage by remember(page) { mutableFloatStateOf(page.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPageChange(page - 1) }, enabled = page > 1) {
            Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.reader_floor_contents_previous_page))
        }
        Slider(
            modifier = Modifier.weight(1f),
            value = sliderPage,
            onValueChange = { sliderPage = it },
            valueRange = 1f..totalPages.toFloat(),
            onValueChangeFinished = { onPageChange(sliderPage.roundToInt()) },
        )
        Text(
            stringResource(R.string.reader_floor_contents_page, sliderPage.roundToInt(), totalPages),
            modifier = Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.labelMedium,
        )
        IconButton(onClick = { onPageChange(page + 1) }, enabled = page < totalPages) {
            Icon(Icons.Rounded.ChevronRight, stringResource(R.string.reader_floor_contents_next_page))
        }
    }
}

@Composable
private fun FloorContentsEntry(post: YamiboPost, selected: Boolean, onSelect: () -> Unit) {
    val preview = remember(post.html) {
        decodePostHtmlEntities(
            Html.fromHtml(sanitizePostHtml(post.html.take(4000)), Html.FROM_HTML_MODE_COMPACT).toString(),
        ).replace(floorPreviewWhitespace, " ").trim().take(120)
    }
    Surface(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.reader_floor_contents_entry, post.number, post.author.name),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                preview.ifBlank { stringResource(R.string.reader_floor_contents_no_preview) },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
