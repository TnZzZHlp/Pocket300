package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GetUserRepliesInput
import com.yamibo.pocket300.api.YamiboUserReply
import com.yamibo.pocket300.api.userReplyDedupKey
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.rememberIsThreadDownloaded
import com.yamibo.pocket300.ui.rememberThreadLastReadFloor
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ScrollableEmptyState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.AutoLoadNextPage
import com.yamibo.pocket300.ui.components.LastReadPosition
import com.yamibo.pocket300.ui.components.ListFooter
import com.yamibo.pocket300.ui.components.ThreadCardMetadata
import com.yamibo.pocket300.ui.components.ThreadCardSurface
import com.yamibo.pocket300.ui.components.ThreadCardTitle
import com.yamibo.pocket300.ui.components.ThreadDownloadedIndicator
import com.yamibo.pocket300.ui.components.ThreadListLoadingSkeleton
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.ThreadFeedTitleStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Immutable
internal data class MyReplyItem(val reply: YamiboUserReply) {
    val dedupKey = userReplyDedupKey(reply)
}

internal fun mergeMyReplyPages(
    existing: List<MyReplyItem>,
    incoming: List<YamiboUserReply>,
): List<MyReplyItem> = buildList(existing.size + incoming.size) {
    val seen = existing.mapTo(HashSet(existing.size + incoming.size)) { it.dedupKey }
    addAll(existing)
    for (reply in incoming) {
        val item = MyReplyItem(reply)
        if (seen.add(item.dedupKey)) add(item)
    }
}

@Immutable
private data class MyRepliesContent(
    val replies: List<MyReplyItem>,
    val page: Int,
    val hasNextPage: Boolean,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun MyRepliesScreen(
    uid: Int,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onReply: (YamiboUserReply) -> Unit,
    onBack: () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<LoadState<MyRepliesContent>>(LoadState.Loading) }
    var isRefreshing by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    var requestGeneration by remember { mutableLongStateOf(0L) }
    var activeTransitionReplyKey by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(uid, reload) {
        loadMoreJob?.cancel()
        val generation = ++requestGeneration
        val currentReady = state as? LoadState.Ready
        if (currentReady != null) {
            if (currentReady.value.isLoadingMore) {
                state = LoadState.Ready(currentReady.value.copy(isLoadingMore = false))
            }
            isRefreshing = true
        } else {
            state = LoadState.Loading
        }
        val result = load {
            api.threads.getUserReplies(GetUserRepliesInput(uid = uid, page = 1))
        }
        if (generation != requestGeneration) return@LaunchedEffect
        isRefreshing = false
        when (result) {
            is LoadState.Ready -> {
                state = LoadState.Ready(
                    MyRepliesContent(
                        replies = mergeMyReplyPages(emptyList(), result.value.replies),
                        page = result.value.pagination.page,
                        hasNextPage = result.value.pagination.hasNextPage,
                    ),
                )
            }
            is LoadState.Failed -> {
                if (currentReady == null) {
                    state = result
                } else {
                    Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                }
            }
            LoadState.Loading -> Unit
        }
    }

    fun loadMore() {
        val current = (state as? LoadState.Ready)?.value ?: return
        if (isRefreshing || !current.hasNextPage || current.isLoadingMore) return
        val nextPage = current.page + 1
        val generation = requestGeneration
        state = LoadState.Ready(current.copy(isLoadingMore = true, loadMoreError = null))
        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            when (
                val fetched = load {
                    api.threads.getUserReplies(
                        GetUserRepliesInput(uid = uid, page = nextPage),
                    )
                }
            ) {
                is LoadState.Ready -> {
                    if (generation != requestGeneration) return@launch
                    val latest = (state as? LoadState.Ready)?.value ?: return@launch
                    val pageResult = fetched.value
                    state = LoadState.Ready(
                        MyRepliesContent(
                            replies = mergeMyReplyPages(latest.replies, pageResult.replies),
                            page = pageResult.pagination.page,
                            hasNextPage = pageResult.pagination.hasNextPage,
                            isLoadingMore = false,
                            loadMoreError = null,
                        ),
                    )
                }
                is LoadState.Failed -> {
                    if (generation == requestGeneration) {
                        val latest = (state as? LoadState.Ready)?.value
                        if (latest != null) {
                            state = LoadState.Ready(
                                latest.copy(
                                    isLoadingMore = false,
                                    loadMoreError = fetched.message,
                                ),
                            )
                        }
                    }
                }
                LoadState.Loading -> Unit
            }
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.profile_my_replies),
        onBack = onBack,
        onRefresh = { reload++ },
        isRefreshing = isRefreshing,
        onTopBarDoubleClick = { scope.launch { listState.animateScrollToItem(0) } },
    ) { padding ->
        LoadContent(
            state = state,
            padding = padding,
            onRetry = { reload++ },
            failureMessage = (state as? LoadState.Failed)?.message.orEmpty(),
            loading = { ThreadListLoadingSkeleton() },
        ) { content ->
            if (content.replies.isEmpty() && !content.hasNextPage) {
                ScrollableEmptyState(
                    title = stringResource(R.string.profile_my_replies),
                    message = stringResource(R.string.my_replies_empty),
                )
            } else {
                val sharedTransitionKeys = remember(content.replies, activeTransitionReplyKey) {
                    sharedTransitionReplyAnchorKeys(content.replies, activeTransitionReplyKey)
                }
                AutoLoadNextPage(
                    listState = listState,
                    hasNextPage = content.hasNextPage && !content.isLoadingMore && !isRefreshing && content.loadMoreError == null,
                    onLoadMore = ::loadMore,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    items(
                        items = content.replies,
                        key = { it.dedupKey },
                        contentType = { "my-reply" },
                    ) { item ->
                        val replyKey = item.dedupKey
                        MyReplyCard(
                            reply = item.reply,
                            participateInSharedTransition = replyKey in sharedTransitionKeys,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onClick = {
                                if (replyKey !in sharedTransitionKeys) activeTransitionReplyKey = replyKey
                                onReply(item.reply)
                            },
                        )
                    }
                    item(key = "footer", contentType = "footer") {
                        ListFooter(
                            hasNextPage = content.hasNextPage,
                            isLoadingMore = content.isLoadingMore,
                            onLoadMore = ::loadMore,
                            errorMessage = content.loadMoreError,
                        )
                    }
                }
            }
        }
    }
}

internal fun sharedTransitionReplyAnchorKeys(
    replies: List<MyReplyItem>,
    activeReplyKey: String?,
): Set<String> {
    val anchorByThreadId = HashMap<Int, String>(replies.size)
    for (item in replies) {
        val threadId = item.reply.threadId
        if (item.dedupKey == activeReplyKey) {
            anchorByThreadId[threadId] = item.dedupKey
        } else {
            anchorByThreadId.putIfAbsent(threadId, item.dedupKey)
        }
    }
    return anchorByThreadId.values.toHashSet()
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MyReplyCard(
    reply: YamiboUserReply,
    participateInSharedTransition: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    ThreadCardSurface(
        onClick = onClick,
        browserUrl = reply.webUrl,
        modifier = if (participateInSharedTransition) {
            with(sharedTransitionScope) {
                Modifier.sharedBounds(
                    rememberSharedContentState("thread-${reply.threadId}"),
                    animatedVisibilityScope,
                )
            }
        } else {
            Modifier
        },
    ) {
        if (reply.createdAtText.isNotBlank() || !reply.forumName.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (reply.createdAtText.isNotBlank()) {
                    Text(
                        text = reply.createdAtText,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                reply.forumName?.takeIf(String::isNotBlank)?.let { forumName ->
                    Text(
                        text = forumName,
                        modifier = Modifier
                            .widthIn(max = 140.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                MaterialTheme.shapes.extraSmall,
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        ThreadCardTitle(
            subject = reply.subject,
            threadId = reply.threadId,
            maxLines = 2,
            textStyle = ThreadFeedTitleStyle,
            showDownloadedIndicator = false,
        )
        reply.replyExcerpt?.takeIf(String::isNotBlank)?.let { excerpt ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = excerpt,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val readingFloor = rememberThreadLastReadFloor(reply.threadId)
        val showDownloaded = rememberIsThreadDownloaded(reply.threadId)
        if (showDownloaded || readingFloor != null) {
            ThreadCardMetadata(
                modifier = Modifier.fillMaxWidth(),
                horizontalSpacing = 12.dp,
                verticalSpacing = 6.dp,
            ) {
                if (showDownloaded) ThreadDownloadedIndicator(reply.threadId)
                readingFloor?.let { LastReadPosition(it) }
            }
        }
    }
}
