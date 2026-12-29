package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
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

@Immutable
private data class PmListContent(
    val conversations: List<YamiboPmConversation>,
    val page: Int,
    val hasNextPage: Boolean,
    val ownerScope: String,
    val requestScope: String,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
)

private fun isPmContentOwnedByScope(
    ownerScope: String,
    requestScope: String,
    currentScope: String,
): Boolean = ownerScope == currentScope ||
    (currentScope.startsWith("auth_") && requestScope == currentScope)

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

    LaunchedEffect(reload) {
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
        val result = load { api.privateMessages.getConversations(page = 1) }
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
                    PmListContent(
                        conversations = result.value.conversations.distinctBy { it.peerUid },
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
        val generation = requestGeneration
        val requestScope = api.auth.authScopeKey.value
        val canPaginateFromScope = isPmContentOwnedByScope(
            ownerScope = current.ownerScope,
            requestScope = current.requestScope,
            currentScope = requestScope,
        )
        if (!canPaginateFromScope) return
        state = LoadState.Ready(current.copy(isLoadingMore = true, loadMoreError = null))
        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            val fetched = load { api.privateMessages.getConversations(page = nextPage) }
            val currentScope = api.auth.authScopeKey.value
            val latest = (state as? LoadState.Ready)?.value ?: return@launch
            val currentScopeValid = isPmContentOwnedByScope(
                ownerScope = latest.ownerScope,
                requestScope = latest.requestScope,
                currentScope = currentScope,
            )
            if (generation != requestGeneration || !currentScopeValid) return@launch
            when (fetched) {
                is LoadState.Ready -> {
                    val responseOwnerScope = fetched.value.ownerUid?.let { "uid_$it" }
                    if (responseOwnerScope == null || responseOwnerScope != latest.ownerScope) {
                        state = LoadState.Ready(
                            latest.copy(
                                isLoadingMore = false,
                                loadMoreError = authMismatchMessage,
                            ),
                        )
                        return@launch
                    }
                    val pageResult = fetched.value
                    val existingPeers = latest.conversations.mapTo(mutableSetOf()) { it.peerUid }
                    val appended = pageResult.conversations.filter { existingPeers.add(it.peerUid) }
                    state = LoadState.Ready(
                        PmListContent(
                            conversations = latest.conversations + appended,
                            page = pageResult.page,
                            hasNextPage = pageResult.hasNextPage,
                            ownerScope = responseOwnerScope,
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
        title = stringResource(R.string.pm_title),
        onBack = onBack,
        onRefresh = { reload++ },
        isRefreshing = isRefreshing,
        onTopBarDoubleClick = { scope.launch { listState.animateScrollToItem(0) } },
    ) { padding ->
        val readyContent = (state as? LoadState.Ready)?.value
        val contentMatchesScope = readyContent != null && isPmContentOwnedByScope(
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
                padding = padding,
                onRetry = { reload++ },
                failureMessage = (visibleState as? LoadState.Failed)?.message.orEmpty(),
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
                        items(
                            items = content.conversations,
                            key = { it.peerUid },
                            contentType = { "conversation" },
                        ) { conversation ->
                            PmConversationCard(
                                conversation = conversation,
                                onClick = { onConversation(conversation) },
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

@Composable
private fun PmConversationCard(
    conversation: YamiboPmConversation,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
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
            val author = remember(conversation.peerUid, conversation.peerName, conversation.peerAvatarUrl) {
                YamiboPostAuthor(
                    avatarUrl = conversation.peerAvatarUrl,
                    id = conversation.peerUid,
                    name = conversation.peerName,
                )
            }
            PostAuthorAvatar(author = author, size = 42.dp)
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

@Immutable
private data class PmChatContent(
    val messages: List<YamiboPmMessage>,
    val loadedPage: Int,
    val hasOlderMessages: Boolean,
    val ownerScope: String,
    val requestScope: String,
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
    val authScopeKey by api.auth.authScopeKey.collectAsState()
    var lastAuthScopeKey by remember { mutableStateOf(authScopeKey) }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<LoadState<PmChatContent>>(LoadState.Loading) }
    var isRefreshing by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sessionRetry by remember { mutableIntStateOf(0) }
    var sessionConfirming by remember { mutableStateOf(false) }
    var sessionConfirmFailed by remember { mutableStateOf(false) }
    var requestGeneration by remember { mutableLongStateOf(0L) }
    var loadOlderJob by remember { mutableStateOf<Job?>(null) }
    var sendJob by remember { mutableStateOf<Job?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val displayTitle = peerName.ifBlank { stringResource(R.string.user_profile_uid, peerUid) }
    val currentSenderUid = authScopeKey.removePrefix("uid_").takeIf { authScopeKey.startsWith("uid_") }?.toIntOrNull()
        ?: api.auth.currentCachedUid
    val isAuthPending = authScopeKey.startsWith("auth_") && currentSenderUid == null

    LaunchedEffect(authScopeKey, currentSenderUid, sessionRetry) {
        if (!isAuthPending) {
            sessionConfirming = false
            sessionConfirmFailed = false
            return@LaunchedEffect
        }
        sessionConfirming = true
        sessionConfirmFailed = false
        try {
            val session = api.auth.getCurrentSession(forceRefresh = sessionRetry > 0)
            if (session == null && api.auth.authScopeKey.value.startsWith("auth_")) {
                sessionConfirmFailed = true
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            sessionConfirmFailed = true
        } finally {
            sessionConfirming = false
        }
    }

    LaunchedEffect(authScopeKey) {
        if (authScopeKey == lastAuthScopeKey) return@LaunchedEffect
        val currentOwnerScope = (state as? LoadState.Ready)?.value?.ownerScope
        val isVerifiedColdStartResolution =
            lastAuthScopeKey.startsWith("auth_") &&
                authScopeKey.startsWith("uid_") &&
                currentOwnerScope == authScopeKey
        lastAuthScopeKey = authScopeKey
        if (!isVerifiedColdStartResolution) {
            loadOlderJob?.cancel()
            loadOlderJob = null
            sendJob?.cancel()
            sendJob = null
            sending = false
            requestGeneration++
            isRefreshing = false
            state = LoadState.Loading
            reload++
        }
    }

    LaunchedEffect(peerUid, reload) {
        loadOlderJob?.cancel()
        val generation = ++requestGeneration
        val requestScope = api.auth.authScopeKey.value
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
                    val mismatchMessage = resources.getString(R.string.auth_state_changed_reload)
                    if (currentReady == null) {
                        state = LoadState.Failed(mismatchMessage)
                    } else {
                        scope.launch { snackbarHostState.showSnackbar(mismatchMessage) }
                    }
                    return@LaunchedEffect
                }
                state = LoadState.Ready(
                    PmChatContent(
                        messages = result.value.messages.distinctBy { it.pmid },
                        loadedPage = result.value.page,
                        hasOlderMessages = result.value.hasOlderMessages,
                        ownerScope = resolvedOwnerScope,
                        requestScope = requestScope,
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
        val requestScope = api.auth.authScopeKey.value
        val canPaginateFromScope = isPmContentOwnedByScope(
            ownerScope = current.ownerScope,
            requestScope = current.requestScope,
            currentScope = requestScope,
        )
        if (!canPaginateFromScope) return
        state = LoadState.Ready(current.copy(isLoadingOlder = true, loadOlderError = null))
        loadOlderJob?.cancel()
        loadOlderJob = scope.launch {
            val fetched = load { api.privateMessages.getMessages(peerUid = peerUid, page = olderPage) }
            val currentScope = api.auth.authScopeKey.value
            val latest = (state as? LoadState.Ready)?.value ?: return@launch
            val currentScopeValid = isPmContentOwnedByScope(
                ownerScope = latest.ownerScope,
                requestScope = latest.requestScope,
                currentScope = currentScope,
            )
            if (generation != requestGeneration || !currentScopeValid) return@launch
            when (fetched) {
                is LoadState.Ready -> {
                    val responseOwnerScope = fetched.value.ownerUid?.let { "uid_$it" }
                    if (responseOwnerScope == null || responseOwnerScope != latest.ownerScope) {
                        state = LoadState.Ready(
                            latest.copy(
                                isLoadingOlder = false,
                                loadOlderError = resources.getString(R.string.auth_state_changed_reload),
                            ),
                        )
                        return@launch
                    }
                    val older = fetched.value
                    val existingIds = latest.messages.mapTo(mutableSetOf()) { it.pmid }
                    val prepended = older.messages.filter { existingIds.add(it.pmid) }
                    state = LoadState.Ready(
                        PmChatContent(
                            messages = prepended + latest.messages,
                            loadedPage = older.page,
                            hasOlderMessages = older.hasOlderMessages,
                            ownerScope = responseOwnerScope,
                            requestScope = latest.requestScope,
                            isLoadingOlder = false,
                            loadOlderError = null,
                        ),
                    )
                }
                is LoadState.Failed -> {
                    state = LoadState.Ready(
                        latest.copy(
                            isLoadingOlder = false,
                            loadOlderError = fetched.message,
                        ),
                    )
                }
                LoadState.Loading -> Unit
            }
        }
    }

    fun sendDraft(text: String, onSent: () -> Unit) {
        val senderUid = currentSenderUid ?: return
        if (sending || senderUid == peerUid || text.isEmpty()) return
        val submitScope = api.auth.authScopeKey.value
        sending = true
        sendJob = scope.launch {
            val currentJob = coroutineContext[Job]
            val errorMessage = try {
                api.privateMessages.sendMessage(
                    SendPrivateMessageInput(
                        toUid = peerUid,
                        message = text,
                        expectedSenderUid = senderUid,
                    ),
                )
                val latestScope = api.auth.authScopeKey.value
                if (latestScope == submitScope || latestScope == "uid_$senderUid") {
                    onSent()
                    reload++
                }
                null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                resources.getString(
                    R.string.pm_chat_send_failed,
                    error.message ?: error::class.java.simpleName,
                )
            } finally {
                if (sendJob === currentJob) {
                    sending = false
                    sendJob = null
                }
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
                    val readyContent = (state as? LoadState.Ready)?.value
                    val contentMatchesScope = readyContent != null && isPmContentOwnedByScope(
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
                                        item(key = "load-older", contentType = "load-older") {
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
                                    items(
                                        items = content.messages,
                                        key = { it.pmid },
                                        contentType = { "message" },
                                    ) { msg ->
                                        PmMessageBubble(message = msg)
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                if (isAuthPending && sessionConfirmFailed) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.pm_chat_session_confirm_failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { sessionRetry++ },
                                enabled = !sessionConfirming,
                            ) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }

                PmChatComposerBar(
                    peerUid = peerUid,
                    authScopeKey = authScopeKey,
                    currentSenderUid = currentSenderUid,
                    isAuthPending = isAuthPending,
                    sending = sending,
                    onSend = ::sendDraft,
                )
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
private fun PmChatComposerBar(
    peerUid: Int,
    authScopeKey: String,
    currentSenderUid: Int?,
    isAuthPending: Boolean,
    sending: Boolean,
    onSend: (String, () -> Unit) -> Unit,
) {
    var draft by rememberSaveable(peerUid) { mutableStateOf("") }
    var draftOwnerScope by rememberSaveable(peerUid) { mutableStateOf("") }
    var draftOwnerPeerUid by rememberSaveable(peerUid) { mutableIntStateOf(0) }
    var lastAuthScopeKey by remember { mutableStateOf(authScopeKey) }
    val confirmedScope = currentSenderUid?.let { "uid_$it" }
    val draftMatchesCurrentOwner = draft.isEmpty() || (
        draftOwnerPeerUid == peerUid &&
            confirmedScope != null &&
            draftOwnerScope == confirmedScope
        )
    val canEditDraft = !sending && currentSenderUid != null && currentSenderUid != peerUid
    val canSendDraft = draft.isNotBlank() && canEditDraft && draftMatchesCurrentOwner

    fun clearDraft() {
        draft = ""
        draftOwnerScope = ""
        draftOwnerPeerUid = 0
    }

    LaunchedEffect(authScopeKey, peerUid, currentSenderUid) {
        if (!draftMatchesCurrentOwner && (!isAuthPending || authScopeKey != lastAuthScopeKey)) {
            clearDraft()
        }
        lastAuthScopeKey = authScopeKey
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
                value = if (draftMatchesCurrentOwner) draft else "",
                onValueChange = {
                    val owner = confirmedScope ?: return@OutlinedTextField
                    draft = it
                    draftOwnerScope = owner
                    draftOwnerPeerUid = peerUid
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.pm_chat_input_hint)) },
                enabled = canEditDraft,
                maxLines = 4,
            )
            IconButton(
                onClick = { if (canSendDraft) onSend(draft.trim(), ::clearDraft) },
                enabled = canSendDraft,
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
                        tint = if (canSendDraft) {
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
