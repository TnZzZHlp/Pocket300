package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GetUserRepliesInput
import com.yamibo.pocket300.api.YamiboUserReply
import com.yamibo.pocket300.api.userReplyDedupKey
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.AutoLoadNextPage
import com.yamibo.pocket300.ui.components.ListFooter
import com.yamibo.pocket300.ui.components.ThreadCardSurface
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.PocketSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class MyRepliesContent(
    val replies: List<YamiboUserReply>,
    val page: Int,
    val hasNextPage: Boolean,
    val isLoadingMore: Boolean = false,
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
                        replies = result.value.replies,
                        page = result.value.pagination.page,
                        hasNextPage = result.value.pagination.hasNextPage,
                    ),
                )
            }
            is LoadState.Failed -> {
                if (currentReady == null) {
                    state = result
                }
            }
            LoadState.Loading -> Unit
        }
    }

    fun loadMore() {
        val current = (state as? LoadState.Ready)?.value ?: return
        if (!current.hasNextPage || current.isLoadingMore) return
        val nextPage = current.page + 1
        val generation = requestGeneration
        state = LoadState.Ready(current.copy(isLoadingMore = true))
        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            try {
                val pageResult = api.threads.getUserReplies(
                    GetUserRepliesInput(uid = uid, page = nextPage),
                )
                if (generation != requestGeneration) return@launch
                val latest = (state as? LoadState.Ready)?.value ?: return@launch
                val existingKeys = latest.replies.mapTo(mutableSetOf(), ::userReplyDedupKey)
                val appended = pageResult.replies.filter { userReplyDedupKey(it) !in existingKeys }
                state = LoadState.Ready(
                    MyRepliesContent(
                        replies = latest.replies + appended,
                        page = pageResult.pagination.page,
                        hasNextPage = pageResult.pagination.hasNextPage,
                        isLoadingMore = false,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation == requestGeneration) {
                    val latest = (state as? LoadState.Ready)?.value
                    if (latest != null) {
                        state = LoadState.Ready(latest.copy(isLoadingMore = false))
                    }
                }
            }
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.profile_my_replies),
        onBack = onBack,
        onRefresh = { reload++ },
        isRefreshing = isRefreshing,
    ) { padding ->
        LoadContent(
            state = state,
            padding = padding,
            onRetry = { reload++ },
        ) { content ->
            if (content.replies.isEmpty() && !content.hasNextPage) {
                EmptyState(
                    title = stringResource(R.string.profile_my_replies),
                    message = stringResource(R.string.my_replies_empty),
                )
            } else {
                AutoLoadNextPage(
                    listState = listState,
                    hasNextPage = content.hasNextPage && !content.isLoadingMore,
                    onLoadMore = ::loadMore,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp),
                        contentPadding = PaddingValues(
                            horizontal = PocketSpacing.screen,
                            vertical = 10.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = content.replies,
                            key = ::userReplyDedupKey,
                        ) { reply ->
                            MyReplyCard(
                                reply = reply,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                onClick = { onReply(reply) },
                            )
                        }
                        item(key = "footer") {
                            ListFooter(
                                hasNextPage = content.hasNextPage,
                                isLoadingMore = content.isLoadingMore,
                                onLoadMore = ::loadMore,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MyReplyCard(
    reply: YamiboUserReply,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    ThreadCardSurface(
        onClick = onClick,
        browserUrl = reply.webUrl,
        modifier = with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState("thread-${reply.threadId}"),
                animatedVisibilityScope,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = reply.subject,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!reply.replyExcerpt.isNullOrBlank()) {
                Text(
                    text = reply.replyExcerpt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!reply.forumName.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = reply.forumName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (reply.createdAtText.isNotBlank()) {
                    Text(
                        text = reply.createdAtText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
