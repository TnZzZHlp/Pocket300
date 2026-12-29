package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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

@Immutable
private data class NotificationsContent(
    val items: List<YamiboNotification>,
    val page: Int,
    val hasNextPage: Boolean,
    val ownerScope: String,
    val requestScope: String,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
)

private fun isNotificationContentOwnedByScope(
    ownerScope: String,
    requestScope: String,
    currentScope: String,
): Boolean = ownerScope == currentScope ||
    (currentScope.startsWith("auth_") && requestScope == currentScope)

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
    val authScopeKey by api.auth.authScopeKey.collectAsState()
    var lastAuthScopeKey by remember { mutableStateOf(authScopeKey) }
    val context = LocalContext.current
    val authMismatchMessage = stringResource(R.string.auth_state_changed_reload)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(authScopeKey) {
        if (authScopeKey == lastAuthScopeKey) return@LaunchedEffect
        val currentOwnerScope = (state as? LoadState.Ready)?.value?.ownerScope
        val isVerifiedColdStartResolution =
            lastAuthScopeKey.startsWith("auth_") &&
                authScopeKey.startsWith("uid_") &&
                currentOwnerScope == authScopeKey
        lastAuthScopeKey = authScopeKey
        if (!isVerifiedColdStartResolution) {
            loadMoreJob?.cancel()
            loadMoreJob = null
            requestGeneration++
            isRefreshing = false
            state = LoadState.Loading
            reload++
        }
    }

    LaunchedEffect(category, reload) {
        loadMoreJob?.cancel()
        val generation = ++requestGeneration
        val requestScope = api.auth.authScopeKey.value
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
        val currentScope = api.auth.authScopeKey.value
        val requestAccepted = requestScope == currentScope ||
            (requestScope.startsWith("auth_") && currentScope.startsWith("uid_"))
        if (generation != requestGeneration || !requestAccepted) {
            return@LaunchedEffect
        }
        isRefreshing = false
        when (result) {
            is LoadState.Ready -> {
                val resolvedOwnerScope = result.value.ownerUid?.let { "uid_$it" }
                val scopeAccepted = resolvedOwnerScope != null && (
                    currentScope == resolvedOwnerScope ||
                        (currentScope.startsWith("auth_") && resolvedOwnerScope.startsWith("uid_"))
                    )
                if (!scopeAccepted) {
                    if (currentReady == null) {
                        state = LoadState.Failed(authMismatchMessage)
                    } else {
                        Toast.makeText(context, authMismatchMessage, Toast.LENGTH_SHORT).show()
                    }
                    return@LaunchedEffect
                }
                state = LoadState.Ready(
                    NotificationsContent(
                        items = result.value.items.distinctBy { it.id },
                        page = result.value.page,
                        hasNextPage = result.value.hasNextPage,
                        ownerScope = resolvedOwnerScope,
                        requestScope = requestScope,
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
        val requestScope = api.auth.authScopeKey.value
        val canPaginateFromScope = isNotificationContentOwnedByScope(
            ownerScope = current.ownerScope,
            requestScope = current.requestScope,
            currentScope = requestScope,
        )
        if (!canPaginateFromScope) return
        state = LoadState.Ready(current.copy(isLoadingMore = true, loadMoreError = null))
        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            val fetched = load {
                api.notifications.getNotifications(
                    page = nextPage,
                    category = expectedCategory,
                )
            }
            val currentScope = api.auth.authScopeKey.value
            val latest = (state as? LoadState.Ready)?.value ?: return@launch
            val currentScopeValid = isNotificationContentOwnedByScope(
                ownerScope = latest.ownerScope,
                requestScope = latest.requestScope,
                currentScope = currentScope,
            )
            if (generation != requestGeneration || category != expectedCategory || !currentScopeValid) {
                return@launch
            }
            when (fetched) {
                is LoadState.Ready -> {
                    val responseOwnerScope = fetched.value.ownerUid?.let { "uid_$it" }
                    if (responseOwnerScope != null && responseOwnerScope != latest.ownerScope) {
                        state = LoadState.Ready(
                            latest.copy(
                                isLoadingMore = false,
                                loadMoreError = authMismatchMessage,
                            ),
                        )
                        return@launch
                    }
                    val pageResult = fetched.value
                    val existingIds = latest.items.mapTo(mutableSetOf()) { it.id }
                    val appended = pageResult.items.filter { existingIds.add(it.id) }
                    state = LoadState.Ready(
                        NotificationsContent(
                            items = latest.items + appended,
                            page = pageResult.page,
                            hasNextPage = pageResult.hasNextPage,
                            ownerScope = responseOwnerScope ?: latest.ownerScope,
                            requestScope = latest.requestScope,
                            isLoadingMore = false,
                            loadMoreError = null,
                        ),
                    )
                }
                is LoadState.Failed -> {
                    state = LoadState.Ready(
                        latest.copy(
                            isLoadingMore = false,
                            loadMoreError = fetched.message,
                        ),
                    )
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
                items(
                    items = YamiboNotificationCategory.entries,
                    key = { it.name },
                    contentType = { "category" },
                ) { entry ->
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
                val readyContent = (state as? LoadState.Ready)?.value
                val contentMatchesScope = readyContent != null && isNotificationContentOwnedByScope(
                    ownerScope = readyContent.ownerScope,
                    requestScope = readyContent.requestScope,
                    currentScope = authScopeKey,
                )
                val visibleState = if (state is LoadState.Ready && !contentMatchesScope) {
                    LoadState.Loading
                } else {
                    state
                }
                val accountEpoch = rememberInboxAccountEpoch(
                    authScopeKey = authScopeKey,
                    visibleOwner = if (contentMatchesScope) readyContent.ownerScope else null,
                )
                key(accountEpoch) {
                    LoadContent(
                        state = visibleState,
                        padding = PaddingValues(0.dp),
                        onRetry = { reload++ },
                        failureMessage = (visibleState as? LoadState.Failed)?.message.orEmpty(),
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
                                items(
                                    items = content.items,
                                    key = { it.id },
                                    contentType = { if (it.author != null) "user-notif" else "sys-notif" },
                                ) { notification ->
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
    val content: @Composable ColumnScope.() -> Unit = {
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
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = pocketCardColors(),
            border = pocketCardBorder(),
            content = content,
        )
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = pocketCardColors(),
            border = pocketCardBorder(),
            content = content,
        )
    }
}

private fun notificationCategoryLabel(category: YamiboNotificationCategory): Int = when (category) {
    YamiboNotificationCategory.ALL -> R.string.notifications_filter_all
    YamiboNotificationCategory.POST -> R.string.notifications_filter_post
    YamiboNotificationCategory.SYSTEM -> R.string.notifications_filter_system
}
