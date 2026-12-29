package com.yamibo.pocket300.ui.screens

import androidx.collection.LruCache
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
import com.yamibo.pocket300.html.readEntity
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.load
import kotlin.math.roundToInt

private const val FLOOR_PREVIEW_LENGTH = 120
private const val FLOOR_PREVIEW_HTML_LIMIT = 4000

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
    val previews = remember(currentPost.threadId) { LruCache<Int, String>(256) }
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
                            items(visiblePosts, key = { it.id }, contentType = { "floor" }) { post ->
                                val preview = previews[post.id] ?: floorContentsPreview(post.html).also {
                                    previews.put(post.id, it)
                                }
                                FloorContentsEntry(post, preview, selected = post.id == currentPost.id) {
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

internal fun floorContentsPreview(html: String): String {
    val limit = minOf(html.length, FLOOR_PREVIEW_HTML_LIMIT)
    val preview = StringBuilder(FLOOR_PREVIEW_LENGTH)
    var cursor = 0
    while (cursor < limit && preview.length < FLOOR_PREVIEW_LENGTH) {
        var code = html.codePointAt(cursor)
        cursor += Character.charCount(code)
        if (cursor > limit) break
        if (code == '<'.code && cursor < limit) {
            if (html.startsWith("!--", cursor)) {
                cursor = html.skipPreviewBlock(cursor + 3, limit, "-->")
                continue
            }
            val first = html[cursor]
            if (first.isLetter() || first == '/' || first == '!' || first == '?') {
                val closing = first == '/'
                if (closing) cursor++
                val start = cursor
                while (cursor < limit && html[cursor].isLetterOrDigit()) cursor++
                val length = cursor - start
                fun tag(name: String) = length == name.length && html.startsWith(name, start, ignoreCase = true)
                cursor = html.skipPreviewTag(cursor, limit)
                when {
                    !closing && tag("script") -> cursor = html.skipPreviewBlock(cursor, limit, "</script>")
                    !closing && tag("style") -> cursor = html.skipPreviewBlock(cursor, limit, "</style>")
                    !closing && tag("noscript") -> cursor = html.skipPreviewBlock(cursor, limit, "</noscript>")
                    tag("br") || tag("img") || tag("p") || tag("div") || tag("blockquote") ||
                        tag("ul") || tag("ol") || tag("li") ||
                        (length == 2 && html[start].equals('h', ignoreCase = true) && html[start + 1] in '1'..'6') ->
                        preview.appendPreviewSpace()
                }
                continue
            }
        } else if (code == '&'.code) {
            for (pass in 1..3) {
                val entity = readEntity(html, cursor, limit, post = true)
                if (entity.code < 0) break
                cursor = entity.end
                code = entity.code
                if (code != '&'.code) break
            }
        }
        if (code == 0xfffc || Character.isWhitespace(code) || Character.isSpaceChar(code)) {
            preview.appendPreviewSpace()
        } else {
            if (preview.length + Character.charCount(code) > FLOOR_PREVIEW_LENGTH) break
            preview.appendCodePoint(code)
        }
    }
    if (preview.lastOrNull() == ' ') preview.setLength(preview.length - 1)
    return preview.toString()
}

private fun StringBuilder.appendPreviewSpace() {
    if (isNotEmpty() && last() != ' ') append(' ')
}

private fun String.skipPreviewTag(start: Int, limit: Int): Int {
    var quote = '\u0000'
    for (i in start until limit) {
        val c = this[i]
        when {
            quote != '\u0000' -> if (c == quote) quote = '\u0000'
            c == '\'' || c == '"' -> quote = c
            c == '>' -> return i + 1
        }
    }
    return limit
}

private fun String.skipPreviewBlock(start: Int, limit: Int, closing: String): Int {
    for (i in start..limit - closing.length) {
        if (this[i] == closing[0] && startsWith(closing, i, ignoreCase = true)) return i + closing.length
    }
    return limit
}

@Composable
private fun FloorContentsEntry(post: YamiboPost, preview: String, selected: Boolean, onSelect: () -> Unit) {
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
