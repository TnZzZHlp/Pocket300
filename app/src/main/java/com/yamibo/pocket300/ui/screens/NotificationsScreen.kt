package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboNotification
import com.yamibo.pocket300.api.YamiboNotificationCategory
import com.yamibo.pocket300.api.YamiboNotificationTarget
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ScrollableEmptyState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.AutoLoadNextPage
import com.yamibo.pocket300.ui.components.ListFooter
import com.yamibo.pocket300.ui.components.PostAuthorAvatar
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class NotificationsContent(
    val items: List<YamiboNotification>,
    val page: Int,
    val hasNextPage: Boolean,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsScreen(
    onOpenTarget: (YamiboNotificationTarget) -> Unit,
    onAuthor: (YamiboPostAuthor) -> Unit,
    onBack: () -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(YamiboNotificationCategory.ALL) }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<LoadState<NotificationsContent>>(LoadState.Loading) }
    var isRefreshing by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    var requestGeneration by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(category, reload) {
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
            api.notifications.getNotifications(page = 1, category = category)
        }
        if (generation != requestGeneration) return@LaunchedEffect
        isRefreshing = false
        when (result) {
            is LoadState.Ready -> {
                state = LoadState.Ready(
                    NotificationsContent(
                        items = result.value.items.distinctBy { it.id },
                        page = result.value.page,
                        hasNextPage = result.value.hasNextPage,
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
        val expectedCategory = category
        val generation = requestGeneration
        state = LoadState.Ready(current.copy(isLoadingMore = true, loadMoreError = null))
        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            when (
                val fetched = load {
                    api.notifications.getNotifications(
                        page = nextPage,
                        category = expectedCategory,
                    )
                }
            ) {
                is LoadState.Ready -> {
                    if (generation != requestGeneration || category != expectedCategory) return@launch
                    val latest = (state as? LoadState.Ready)?.value ?: return@launch
                    val pageResult = fetched.value
                    val existingIds = latest.items.mapTo(mutableSetOf()) { it.id }
                    val appended = pageResult.items.filter { existingIds.add(it.id) }
                    state = LoadState.Ready(
                        NotificationsContent(
                            items = latest.items + appended,
                            page = pageResult.page,
                            hasNextPage = pageResult.hasNextPage,
                            isLoadingMore = false,
                            loadMoreError = null,
                        ),
                    )
                }
                is LoadState.Failed -> {
                    if (generation == requestGeneration && category == expectedCategory) {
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
        title = stringResource(R.string.notifications_title),
        onBack = onBack,
        onRefresh = { reload++ },
        isRefreshing = isRefreshing,
        onTopBarDoubleClick = { scope.launch { listState.animateScrollToItem(0) } },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = PocketSpacing.screen, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(YamiboNotificationCategory.entries) { entry ->
                    FilterChip(
                        selected = category == entry,
                        onClick = {
                            if (category != entry) {
                                listState.requestScrollToItem(0)
                                category = entry
                                state = LoadState.Loading
                            }
                        },
                        label = { Text(stringResource(notificationCategoryLabel(entry))) },
                    )
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                LoadContent(
                    state = state,
                    padding = PaddingValues(0.dp),
                    onRetry = { reload++ },
                    failureMessage = (state as? LoadState.Failed)?.message.orEmpty(),
                ) { content ->
                    if (content.items.isEmpty() && !content.hasNextPage) {
                        ScrollableEmptyState(
                            title = stringResource(R.string.notifications_empty_title),
                            message = stringResource(R.string.notifications_empty_message),
                        )
                    } else {
                        AutoLoadNextPage(
                            listState = listState,
                            hasNextPage = content.hasNextPage && !content.isLoadingMore && !isRefreshing && content.loadMoreError == null,
                            onLoadMore = ::loadMore,
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .widthIn(max = 720.dp)
                                    .fillMaxSize(),
                                contentPadding = PaddingValues(
                                    horizontal = PocketSpacing.screen,
                                    vertical = 8.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(content.items, key = { it.id }) { notification ->
                                    NotificationCard(
                                        notification = notification,
                                        onClick = notification.target?.let { target ->
                                            { onOpenTarget(target) }
                                        },
                                        onAuthor = notification.author?.let { author ->
                                            { onAuthor(author) }
                                        },
                                    )
                                }
                                item(key = "footer") {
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
        }
    }
}

@Composable
private fun NotificationCard(
    notification: YamiboNotification,
    onClick: (() -> Unit)?,
    onAuthor: (() -> Unit)?,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
            ),
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val author = notification.author
            if (author != null) {
                Box(
                    modifier = Modifier.then(
                        if (onAuthor != null) Modifier.clickable(onClick = onAuthor) else Modifier,
                    ),
                ) {
                    PostAuthorAvatar(author = author, size = 36.dp)
                }
            } else {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = author?.name ?: stringResource(R.string.notifications_system_sender),
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (notification.isUnread) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (notification.isUnread) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                        )
                    }
                    if (notification.datelineText.isNotBlank()) {
                        Text(
                            text = notification.datelineText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = notification.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (notification.target != null) {
                    Text(
                        text = stringResource(R.string.notifications_open_thread_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

private fun notificationCategoryLabel(category: YamiboNotificationCategory): Int = when (category) {
    YamiboNotificationCategory.ALL -> R.string.notifications_filter_all
    YamiboNotificationCategory.POST -> R.string.notifications_filter_post
    YamiboNotificationCategory.SYSTEM -> R.string.notifications_filter_system
}
