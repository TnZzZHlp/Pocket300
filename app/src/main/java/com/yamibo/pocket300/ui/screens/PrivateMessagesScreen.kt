package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.SendPrivateMessageInput
import com.yamibo.pocket300.api.YamiboPmConversation
import com.yamibo.pocket300.api.YamiboPmMessage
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class PmListContent(
    val conversations: List<YamiboPmConversation>,
    val page: Int,
    val hasNextPage: Boolean,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivateMessagesScreen(
    onConversation: (YamiboPmConversation) -> Unit,
    onBack: () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<LoadState<PmListContent>>(LoadState.Loading) }
    var isRefreshing by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    var requestGeneration by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(reload) {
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
        val result = load { api.privateMessages.getConversations(page = 1) }
        if (generation != requestGeneration) return@LaunchedEffect
        isRefreshing = false
        when (result) {
            is LoadState.Ready -> {
                state = LoadState.Ready(
                    PmListContent(
                        conversations = result.value.conversations.distinctBy { it.peerUid },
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
        val generation = requestGeneration
        state = LoadState.Ready(current.copy(isLoadingMore = true, loadMoreError = null))
        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            when (val fetched = load { api.privateMessages.getConversations(page = nextPage) }) {
                is LoadState.Ready -> {
                    if (generation != requestGeneration) return@launch
                    val latest = (state as? LoadState.Ready)?.value ?: return@launch
                    val pageResult = fetched.value
                    val existingPeers = latest.conversations.mapTo(mutableSetOf()) { it.peerUid }
                    val appended = pageResult.conversations.filter { existingPeers.add(it.peerUid) }
                    state = LoadState.Ready(
                        PmListContent(
                            conversations = latest.conversations + appended,
                            page = pageResult.page,
                            hasNextPage = pageResult.hasNextPage,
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
        title = stringResource(R.string.pm_title),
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
        ) { content ->
            if (content.conversations.isEmpty() && !content.hasNextPage) {
                ScrollableEmptyState(
                    title = stringResource(R.string.pm_empty_title),
                    message = stringResource(R.string.pm_empty_message),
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
                            vertical = 10.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(content.conversations, key = { it.peerUid }) { conversation ->
                            PmConversationCard(
                                conversation = conversation,
                                onClick = { onConversation(conversation) },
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

@Composable
private fun PmConversationCard(
    conversation: YamiboPmConversation,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PostAuthorAvatar(
                author = YamiboPostAuthor(
                    avatarUrl = conversation.peerAvatarUrl,
                    id = conversation.peerUid,
                    name = conversation.peerName,
                ),
                size = 42.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = conversation.peerName,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (conversation.isUnread) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (conversation.isUnread) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                        )
                    }
                    if (conversation.lastDatelineText.isNotBlank()) {
                        Text(
                            text = conversation.lastDatelineText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (conversation.lastMessage.isNotBlank()) {
                    Text(
                        text = conversation.lastMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private data class PmChatContent(
    val messages: List<YamiboPmMessage>,
    val loadedPage: Int,
    val hasOlderMessages: Boolean,
    val isLoadingOlder: Boolean = false,
    val loadOlderError: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivateMessageChatScreen(
    peerUid: Int,
    peerName: String,
    onBack: () -> Unit,
) {
    val resources = LocalResources.current
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<LoadState<PmChatContent>>(LoadState.Loading) }
    var isRefreshing by remember { mutableStateOf(false) }
    var draft by rememberSaveable(peerUid) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var requestGeneration by remember { mutableLongStateOf(0L) }
    var loadOlderJob by remember { mutableStateOf<Job?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val displayTitle = peerName.ifBlank { stringResource(R.string.user_profile_uid, peerUid) }

    LaunchedEffect(peerUid, reload) {
        loadOlderJob?.cancel()
        val generation = ++requestGeneration
        val currentReady = state as? LoadState.Ready
        if (currentReady != null) {
            if (currentReady.value.isLoadingOlder) {
                state = LoadState.Ready(currentReady.value.copy(isLoadingOlder = false))
            }
            isRefreshing = true
        } else {
            state = LoadState.Loading
        }
        val result = load { api.privateMessages.getMessages(peerUid = peerUid, page = null) }
        if (generation != requestGeneration) return@LaunchedEffect
        isRefreshing = false
        when (result) {
            is LoadState.Ready -> {
                state = LoadState.Ready(
                    PmChatContent(
                        messages = result.value.messages.distinctBy { it.pmid },
                        loadedPage = result.value.page,
                        hasOlderMessages = result.value.hasOlderMessages,
                    ),
                )
            }
            is LoadState.Failed -> {
                if (currentReady == null) {
                    state = result
                } else {
                    scope.launch { snackbarHostState.showSnackbar(result.message) }
                }
            }
            LoadState.Loading -> Unit
        }
    }

    fun loadOlder() {
        val current = (state as? LoadState.Ready)?.value ?: return
        if (isRefreshing || !current.hasOlderMessages || current.isLoadingOlder || current.loadedPage <= 1) return
        val olderPage = current.loadedPage - 1
        val generation = requestGeneration
        state = LoadState.Ready(current.copy(isLoadingOlder = true, loadOlderError = null))
        loadOlderJob?.cancel()
        loadOlderJob = scope.launch {
            when (val fetched = load { api.privateMessages.getMessages(peerUid = peerUid, page = olderPage) }) {
                is LoadState.Ready -> {
                    if (generation != requestGeneration) return@launch
                    val latest = (state as? LoadState.Ready)?.value ?: return@launch
                    val older = fetched.value
                    val existingIds = latest.messages.mapTo(mutableSetOf()) { it.pmid }
                    val prepended = older.messages.filter { existingIds.add(it.pmid) }
                    state = LoadState.Ready(
                        PmChatContent(
                            messages = prepended + latest.messages,
                            loadedPage = older.page,
                            hasOlderMessages = older.hasOlderMessages,
                            isLoadingOlder = false,
                            loadOlderError = null,
                        ),
                    )
                }
                is LoadState.Failed -> {
                    if (generation == requestGeneration) {
                        val latest = (state as? LoadState.Ready)?.value
                        if (latest != null) {
                            state = LoadState.Ready(
                                latest.copy(
                                    isLoadingOlder = false,
                                    loadOlderError = fetched.message,
                                ),
                            )
                        }
                    }
                }
                LoadState.Loading -> Unit
            }
        }
    }

    fun sendCurrentDraft() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        sending = true
        scope.launch {
            val errorMessage = try {
                api.privateMessages.sendMessage(
                    SendPrivateMessageInput(toUid = peerUid, message = text),
                )
                draft = ""
                reload++
                null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                resources.getString(
                    R.string.pm_chat_send_failed,
                    error.message ?: error::class.java.simpleName,
                )
            } finally {
                sending = false
            }
            if (errorMessage != null) {
                snackbarHostState.showSnackbar(errorMessage)
            }
        }
    }

    ScreenScaffold(
        title = displayTitle,
        onBack = onBack,
        onRefresh = { reload++ },
        isRefreshing = isRefreshing,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f)) {
                    LoadContent(
                        state = state,
                        padding = PaddingValues(0.dp),
                        onRetry = { reload++ },
                        failureMessage = (state as? LoadState.Failed)?.message.orEmpty(),
                    ) { content ->
                        if (content.messages.isEmpty()) {
                            ScrollableEmptyState(
                                title = displayTitle,
                                message = stringResource(R.string.pm_chat_empty),
                            )
                        } else {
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
                                        vertical = 12.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (content.hasOlderMessages) {
                                        item(key = "load-older") {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                when {
                                                    content.isLoadingOlder -> {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(20.dp),
                                                            strokeWidth = 2.dp,
                                                        )
                                                    }
                                                    !content.loadOlderError.isNullOrBlank() -> {
                                                        Text(
                                                            text = content.loadOlderError,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.error,
                                                        )
                                                        TextButton(
                                                            onClick = ::loadOlder,
                                                            enabled = !isRefreshing,
                                                        ) {
                                                            Text(stringResource(R.string.action_retry))
                                                        }
                                                    }
                                                    else -> {
                                                        TextButton(
                                                            onClick = ::loadOlder,
                                                            enabled = !isRefreshing,
                                                        ) {
                                                            Text(stringResource(R.string.pm_chat_load_older))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    items(content.messages, key = { it.pmid }) { msg ->
                                        PmMessageBubble(message = msg)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(stringResource(R.string.pm_chat_input_hint)) },
                            enabled = !sending,
                            maxLines = 4,
                        )
                        IconButton(
                            onClick = ::sendCurrentDraft,
                            enabled = draft.isNotBlank() && !sending,
                        ) {
                            if (sending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.pm_chat_send),
                                    tint = if (draft.isNotBlank()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Composable
private fun PmMessageBubble(message: YamiboPmMessage) {
    val alignment = if (message.isFromSelf) Alignment.End else Alignment.Start
    val containerColor = if (message.isFromSelf) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (message.isFromSelf) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Text(
                text = message.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (message.datelineText.isNotBlank()) {
            Text(
                text = message.datelineText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
