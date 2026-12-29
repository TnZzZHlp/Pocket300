package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GetUserThreadsInput
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboProfileField
import com.yamibo.pocket300.api.YamiboUserProfile
import com.yamibo.pocket300.api.YamiboUserThread
import com.yamibo.pocket300.api.YamiboUserThreadsPage
import com.yamibo.pocket300.api.yamiboAvatarUrl
import com.yamibo.pocket300.data.normalizedThreadAuthor
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ScrollableEmptyState
import com.yamibo.pocket300.ui.ThreadExternalLinkMenuButton
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.AutoLoadNextPage
import com.yamibo.pocket300.ui.components.ListFooter
import com.yamibo.pocket300.ui.components.PostAuthorAvatar
import com.yamibo.pocket300.ui.components.SectionLabel
import com.yamibo.pocket300.ui.components.ThreadCardContent
import com.yamibo.pocket300.ui.components.ThreadCardSurface
import com.yamibo.pocket300.ui.icons.OpenInNew
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.openInExternalBrowser
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.threadWebUrl
import com.yamibo.pocket300.ui.userProfileWebUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val ProfileSheetHintShape = RoundedCornerShape(12.dp)
private val ProfileHighlightShape = RoundedCornerShape(14.dp)
private val ProfileCardShape = RoundedCornerShape(18.dp)
private val ProfileHeroShape = RoundedCornerShape(24.dp)

internal class UserProfileCacheStore(
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val maxEntries: Int = MAX_ENTRIES,
) {
    private data class ProfileEntry(val profile: YamiboUserProfile, val savedAtMillis: Long)

    private val entries = object : LinkedHashMap<Int, ProfileEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ProfileEntry>): Boolean =
            size > maxEntries
    }
    private var activeScopeKey: Int = 0

    @Synchronized
    fun currentScope(): Int = activeScopeKey

    @Synchronized
    fun setScope(scopeKey: Int) {
        if (activeScopeKey != scopeKey) {
            activeScopeKey = scopeKey
            entries.clear()
        }
    }

    @Synchronized
    fun get(uid: Int): YamiboUserProfile? = entries[uid]?.profile

    @Synchronized
    fun isFresh(uid: Int): Boolean {
        val entry = entries[uid] ?: return false
        return clockMillis() - entry.savedAtMillis < ttlMillis
    }

    @Synchronized
    fun put(uid: Int, profile: YamiboUserProfile, expectedScopeKey: Int = activeScopeKey) {
        if (activeScopeKey != expectedScopeKey) return
        entries[uid] = ProfileEntry(profile, clockMillis())
    }

    @Synchronized
    fun remove(uid: Int, expectedScopeKey: Int = activeScopeKey) {
        if (activeScopeKey != expectedScopeKey) return
        entries.remove(uid)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 120_000L
        const val MAX_ENTRIES = 64
    }
}

internal val SharedUserProfileCache = UserProfileCacheStore()

internal class UserThreadsCacheStore(
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val ttlMillis: Long = UserProfileCacheStore.DEFAULT_TTL_MILLIS,
    private val maxEntries: Int = UserProfileCacheStore.MAX_ENTRIES,
) {
    private data class ThreadsEntry(val page: YamiboUserThreadsPage, val savedAtMillis: Long)

    private val entries = object : LinkedHashMap<Int, ThreadsEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ThreadsEntry>): Boolean =
            size > maxEntries
    }
    private var activeScopeKey: Int = 0

    @Synchronized
    fun currentScope(): Int = activeScopeKey

    @Synchronized
    fun setScope(scopeKey: Int) {
        if (activeScopeKey != scopeKey) {
            activeScopeKey = scopeKey
            entries.clear()
        }
    }

    @Synchronized
    fun get(uid: Int): YamiboUserThreadsPage? = entries[uid]?.page

    @Synchronized
    fun isFresh(uid: Int): Boolean {
        val entry = entries[uid] ?: return false
        return clockMillis() - entry.savedAtMillis < ttlMillis
    }

    @Synchronized
    fun put(uid: Int, page: YamiboUserThreadsPage, expectedScopeKey: Int = activeScopeKey) {
        if (activeScopeKey != expectedScopeKey) return
        entries[uid] = ThreadsEntry(page, clockMillis())
    }

    @Synchronized
    fun remove(uid: Int, expectedScopeKey: Int = activeScopeKey) {
        if (activeScopeKey != expectedScopeKey) return
        entries.remove(uid)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

internal val SharedUserThreadsCache = UserThreadsCacheStore()

internal fun mergeUserThreadPages(
    existing: List<YamiboUserThread>,
    incoming: List<YamiboUserThread>,
): List<YamiboUserThread> {
    if (existing.isEmpty()) return incoming.distinctBy(YamiboUserThread::id)
    val seen = existing.mapTo(mutableSetOf()) { it.id }
    return buildList(existing.size + incoming.size) {
        addAll(existing)
        incoming.forEach { thread ->
            if (seen.add(thread.id)) add(thread)
        }
    }
}

private suspend fun loadUserThreadsFirstPage(uid: Int): LoadState<YamiboUserThreadsPage> {
    val requestScope = SharedUserThreadsCache.currentScope()
    val result = load { api.threads.getUserThreads(GetUserThreadsInput(uid = uid, page = 1)) }
    when (result) {
        is LoadState.Ready -> SharedUserThreadsCache.put(uid, result.value, requestScope)
        is LoadState.Failed -> SharedUserThreadsCache.remove(uid, requestScope)
        LoadState.Loading -> Unit
    }
    return result
}

private suspend fun loadOtherUserProfile(uid: Int): LoadState<YamiboUserProfile> {
    val requestScope = SharedUserProfileCache.currentScope()
    val result = load { api.auth.getUserProfile(uid, isSelf = false) }
    when (result) {
        is LoadState.Ready -> SharedUserProfileCache.put(uid, result.value, requestScope)
        is LoadState.Failed -> SharedUserProfileCache.remove(uid, requestScope)
        LoadState.Loading -> Unit
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserProfileBottomSheet(
    author: YamiboPostAuthor,
    offlineOnly: Boolean = false,
    onDismiss: () -> Unit,
    onOpenFullProfile: (YamiboPostAuthor) -> Unit,
) {
    val uid = author.id?.takeIf { it > 0 } ?: return
    val context = LocalContext.current
    val isAuthenticated by api.auth.isAuthenticated.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var reload by remember(uid, isAuthenticated) { mutableIntStateOf(0) }
    var state by remember(uid, offlineOnly, isAuthenticated) {
        mutableStateOf<LoadState<YamiboUserProfile>>(
            SharedUserProfileCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading,
        )
    }

    LaunchedEffect(uid, offlineOnly, isAuthenticated, reload) {
        if (offlineOnly) return@LaunchedEffect
        if (reload == 0 && SharedUserProfileCache.isFresh(uid)) return@LaunchedEffect
        if (state !is LoadState.Ready) state = LoadState.Loading
        val fetched = loadOtherUserProfile(uid)
        state = if (fetched is LoadState.Failed && ("登录" in fetched.message || "权限" in fetched.message)) {
            fetched
        } else {
            mergeProfileRefresh(state, fetched)
        }
    }

    val loaded = (state as? LoadState.Ready)?.value
    val partitioned = remember(loaded?.fields) {
        partitionProfileFields(loaded?.fields.orEmpty())
    }
    val displayAuthor = remember(author, loaded) {
        YamiboPostAuthor(
            avatarUrl = loaded?.avatarUrl?.takeIf(String::isNotBlank) ?: author.avatarUrl ?: yamiboAvatarUrl(uid),
            id = uid,
            name = loaded?.displayName?.takeIf(String::isNotBlank) ?: author.name,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UserProfileHeaderRow(
                author = displayAuthor,
                uid = uid,
                userGroup = partitioned.userGroup,
                avatarSize = 56.dp,
                allowRemoteImage = !offlineOnly,
            )

            when {
                offlineOnly -> {
                    Surface(
                        shape = ProfileSheetHintShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Text(
                            text = stringResource(R.string.user_profile_offline_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                }

                state is LoadState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    }
                }

                state is LoadState.Failed -> {
                    val failure = state as LoadState.Failed
                    Surface(
                        shape = ProfileSheetHintShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = failure.message.ifBlank { stringResource(R.string.user_profile_unavailable) },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { reload++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }

                state is LoadState.Ready -> {
                    if (partitioned.highlights.isNotEmpty()) {
                        UserProfileHighlightsRow(
                            highlights = partitioned.highlights,
                            highlightModifier = Modifier.background(
                                MaterialTheme.colorScheme.surfaceContainerLow,
                                ProfileHighlightShape,
                            ),
                        )
                    }
                    val previewDetails = remember(partitioned.details) { partitioned.details.take(4) }
                    if (previewDetails.isNotEmpty()) {
                        UserProfileFieldsCard(previewDetails)
                    } else if (partitioned.highlights.isEmpty()) {
                        Text(
                            text = stringResource(R.string.user_profile_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (openInExternalBrowser(context, loaded?.profileUrl ?: userProfileWebUrl(uid))) {
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.action_open_in_browser),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = {
                        onDismiss()
                        onOpenFullProfile(displayAuthor)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(R.string.user_profile_open_full),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun UserProfileScreen(
    uid: Int,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    initialName: String = "",
    initialAvatarUrl: String = "",
    offlineOnly: Boolean = false,
    onBack: () -> Unit,
    onThread: (YamiboUserThread) -> Unit,
    onSendMessage: ((YamiboPostAuthor) -> Unit)? = null,
) {
    val context = LocalContext.current
    val isAuthenticated by api.auth.isAuthenticated.collectAsState()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var reload by remember(uid, isAuthenticated) { mutableIntStateOf(0) }
    var threadsReload by remember(uid, isAuthenticated) { mutableIntStateOf(0) }
    var threadsGeneration by remember(uid, isAuthenticated) { mutableIntStateOf(0) }
    var loadMoreJob by remember(uid, isAuthenticated) { mutableStateOf<Job?>(null) }
    var isRefreshing by remember(uid, isAuthenticated) { mutableStateOf(false) }
    var state by remember(uid, offlineOnly, isAuthenticated) {
        mutableStateOf<LoadState<YamiboUserProfile>>(
            SharedUserProfileCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading,
        )
    }
    var threadsState by remember(uid, offlineOnly, isAuthenticated) {
        mutableStateOf<LoadState<YamiboUserThreadsPage>>(
            SharedUserThreadsCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading,
        )
    }
    var isLoadingMoreThreads by remember(uid, isAuthenticated) { mutableStateOf(false) }
    var loadMoreError by remember(uid, isAuthenticated) { mutableStateOf<String?>(null) }

    LaunchedEffect(uid, offlineOnly, isAuthenticated, reload) {
        if (offlineOnly) {
            isRefreshing = false
            return@LaunchedEffect
        }
        val forceRefresh = reload > 0
        if (!forceRefresh && SharedUserProfileCache.isFresh(uid)) {
            isRefreshing = false
            return@LaunchedEffect
        }
        if (state !is LoadState.Ready) state = LoadState.Loading
        try {
            val fetched = loadOtherUserProfile(uid)
            state = if (fetched is LoadState.Failed && ("登录" in fetched.message || "权限" in fetched.message)) {
                fetched
            } else {
                mergeProfileRefresh(state, fetched)
            }
        } finally {
            isRefreshing = false
        }
    }

    LaunchedEffect(uid, offlineOnly, isAuthenticated, reload, threadsReload) {
        if (offlineOnly) return@LaunchedEffect
        val forceRefresh = reload > 0 || threadsReload > 0
        if (!forceRefresh && SharedUserThreadsCache.isFresh(uid)) return@LaunchedEffect
        loadMoreJob?.cancel()
        loadMoreJob = null
        isLoadingMoreThreads = false
        threadsGeneration++
        if (threadsState !is LoadState.Ready) threadsState = LoadState.Loading
        loadMoreError = null
        val fetched = loadUserThreadsFirstPage(uid)
        threadsState = if (fetched is LoadState.Failed && ("登录" in fetched.message || "权限" in fetched.message)) {
            fetched
        } else {
            mergeProfileRefresh(threadsState, fetched)
        }
    }

    fun loadNextThreadsPage() {
        val current = (threadsState as? LoadState.Ready)?.value ?: return
        if (offlineOnly || isLoadingMoreThreads || !current.pagination.hasNextPage) return
        val generation = threadsGeneration
        val requestScope = SharedUserThreadsCache.currentScope()
        isLoadingMoreThreads = true
        loadMoreError = null
        val nextPage = current.pagination.page + 1
        loadMoreJob = coroutineScope.launch {
            try {
                when (val fetched = load { api.threads.getUserThreads(GetUserThreadsInput(uid = uid, page = nextPage)) }) {
                    is LoadState.Ready -> {
                        if (generation == threadsGeneration && requestScope == SharedUserThreadsCache.currentScope()) {
                            val latest = (threadsState as? LoadState.Ready)?.value ?: current
                            val mergedThreads = mergeUserThreadPages(latest.threads, fetched.value.threads)
                            val hasMore = fetched.value.pagination.hasNextPage && mergedThreads.size > latest.threads.size
                            val merged = latest.copy(
                                threads = mergedThreads,
                                pagination = fetched.value.pagination.copy(hasNextPage = hasMore),
                            )
                            SharedUserThreadsCache.put(uid, merged, requestScope)
                            threadsState = LoadState.Ready(merged)
                        }
                    }
                    is LoadState.Failed -> {
                        if (generation == threadsGeneration) {
                            loadMoreError = fetched.message
                        }
                    }
                    LoadState.Loading -> Unit
                }
            } finally {
                if (generation == threadsGeneration) {
                    isLoadingMoreThreads = false
                }
            }
        }
    }

    val loaded = (state as? LoadState.Ready)?.value
    val partitioned = remember(loaded?.fields) {
        partitionProfileFields(loaded?.fields.orEmpty())
    }
    val displayName = loaded?.displayName?.takeIf(String::isNotBlank)
        ?: initialName.takeIf(String::isNotBlank)
        ?: stringResource(R.string.user_profile_uid, uid)
    val displayAuthor = remember(uid, displayName, initialAvatarUrl, loaded?.avatarUrl) {
        YamiboPostAuthor(
            avatarUrl = loaded?.avatarUrl?.takeIf(String::isNotBlank)
                ?: initialAvatarUrl.takeIf(String::isNotBlank)
                ?: yamiboAvatarUrl(uid),
            id = uid,
            name = displayName,
        )
    }
    val threadAuthor = remember(displayAuthor) { normalizedThreadAuthor(displayAuthor) }
    val profileWebUrl = loaded?.profileUrl?.takeIf(String::isNotBlank) ?: userProfileWebUrl(uid)
    val readyThreadsPage = (threadsState as? LoadState.Ready)?.value

    if (!offlineOnly && readyThreadsPage != null) {
        AutoLoadNextPage(
            listState = listState,
            hasNextPage = readyThreadsPage.pagination.hasNextPage && !isLoadingMoreThreads && loadMoreError == null,
            onLoadMore = ::loadNextThreadsPage,
        )
    }

    ScreenScaffold(
        title = displayName,
        onBack = onBack,
        onRefresh = if (offlineOnly) {
            null
        } else {
            {
                isRefreshing = true
                reload++
            }
        },
        isRefreshing = !offlineOnly && isRefreshing,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        actions = {
            if (isAuthenticated && !offlineOnly && onSendMessage != null) {
                ProfileSendPmAction(uid) { onSendMessage(displayAuthor) }
            }
            ThreadExternalLinkMenuButton(url = profileWebUrl)
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "profile-hero", contentType = "profile-hero") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 720.dp),
                    shape = ProfileHeroShape,
                    colors = pocketCardColors(),
                    border = pocketCardBorder(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        UserProfileHeaderRow(
                            author = displayAuthor,
                            uid = uid,
                            userGroup = partitioned.userGroup,
                            avatarSize = 64.dp,
                            allowRemoteImage = !offlineOnly,
                        )
                        if (partitioned.highlights.isNotEmpty()) {
                            UserProfileHighlightsRow(partitioned.highlights)
                        }
                        OutlinedButton(
                            onClick = { openInExternalBrowser(context, profileWebUrl) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.user_profile_open_in_browser))
                        }
                    }
                }
            }

            if (offlineOnly) {
                item(key = "profile-offline", contentType = "profile-offline") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .widthIn(max = 720.dp),
                        shape = ProfileHighlightShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Text(
                            text = stringResource(R.string.user_profile_offline_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                when (val current = state) {
                    LoadState.Loading -> item(key = "profile-loading", contentType = "profile-loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    is LoadState.Failed -> item(key = "profile-error", contentType = "profile-error") {
                        EmptyState(
                            title = stringResource(R.string.user_profile_unavailable),
                            message = current.message,
                            onRetry = {
                                state = LoadState.Loading
                                reload++
                            },
                        )
                    }

                    is LoadState.Ready -> {
                        if (partitioned.details.isNotEmpty()) {
                            item(key = "profile-details", contentType = "profile-details") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .widthIn(max = 720.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SectionLabel(stringResource(R.string.user_profile_details_heading))
                                    UserProfileFieldsCard(partitioned.details)
                                }
                            }
                        } else if (partitioned.highlights.isEmpty()) {
                            item(key = "profile-empty", contentType = "profile-empty") {
                                EmptyState(
                                    title = stringResource(R.string.user_profile_empty),
                                    message = "",
                                )
                            }
                        }
                    }
                }

                item(key = "user-threads-heading", contentType = "user-threads-heading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .widthIn(max = 720.dp),
                    ) {
                        SectionLabel(stringResource(R.string.user_profile_threads_heading))
                    }
                }

                when (val currentThreads = threadsState) {
                    LoadState.Loading -> item(key = "user-threads-loading", contentType = "user-threads-loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        }
                    }

                    is LoadState.Failed -> item(key = "user-threads-error", contentType = "user-threads-error") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .widthIn(max = 720.dp),
                            shape = ProfileCardShape,
                            colors = pocketCardColors(),
                            border = pocketCardBorder(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = currentThreads.message.ifBlank {
                                        stringResource(R.string.user_profile_threads_unavailable)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        threadsState = LoadState.Loading
                                        threadsReload++
                                    },
                                ) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }

                    is LoadState.Ready -> {
                        val threads = currentThreads.value.threads
                        if (threads.isEmpty()) {
                            item(key = "user-threads-empty", contentType = "user-threads-empty") {
                                Text(
                                    text = stringResource(R.string.user_profile_threads_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        } else {
                            items(threads, key = { it.id }, contentType = { "thread" }) { thread ->
                                UserThreadCard(
                                    thread = thread,
                                    author = threadAuthor,
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    onClick = { onThread(thread) },
                                )
                            }
                            item(key = "user-threads-footer", contentType = "user-threads-footer") {
                                ListFooter(
                                    hasNextPage = currentThreads.value.pagination.hasNextPage,
                                    isLoadingMore = isLoadingMoreThreads,
                                    onLoadMore = ::loadNextThreadsPage,
                                    errorMessage = loadMoreError,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "profile-bottom-spacer", contentType = "profile-bottom-spacer") { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ProfileSendPmAction(uid: Int, onClick: () -> Unit) {
    val authScopeKey by api.auth.authScopeKey.collectAsState()
    val currentSessionUid = remember(authScopeKey) {
        authScopeKey.takeIf { it.startsWith("uid_") }?.removePrefix("uid_")?.toIntOrNull()
    }
    if (currentSessionUid == uid) return
    IconButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Rounded.Email,
            contentDescription = stringResource(R.string.user_profile_send_pm),
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun UserThreadsScreen(
    uid: Int,
    title: String,
    authorName: String,
    authorAvatarUrl: String,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBack: () -> Unit,
    onThread: (YamiboUserThread) -> Unit,
) {
    val isAuthenticated by api.auth.isAuthenticated.collectAsState()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var reload by remember(uid, isAuthenticated) { mutableIntStateOf(0) }
    var generation by remember(uid, isAuthenticated) { mutableIntStateOf(0) }
    var loadMoreJob by remember(uid, isAuthenticated) { mutableStateOf<Job?>(null) }
    var isRefreshing by remember(uid, isAuthenticated) { mutableStateOf(false) }
    var state by remember(uid, isAuthenticated) {
        mutableStateOf<LoadState<YamiboUserThreadsPage>>(
            SharedUserThreadsCache.get(uid)?.let { LoadState.Ready(it) } ?: LoadState.Loading,
        )
    }
    var isLoadingMore by remember(uid, isAuthenticated) { mutableStateOf(false) }
    var loadMoreError by remember(uid, isAuthenticated) { mutableStateOf<String?>(null) }

    LaunchedEffect(uid, isAuthenticated, reload) {
        val forceRefresh = reload > 0
        if (!forceRefresh && SharedUserThreadsCache.isFresh(uid)) {
            isRefreshing = false
            return@LaunchedEffect
        }
        loadMoreJob?.cancel()
        loadMoreJob = null
        isLoadingMore = false
        generation++
        if (state !is LoadState.Ready) state = LoadState.Loading
        loadMoreError = null
        try {
            val fetched = loadUserThreadsFirstPage(uid)
            state = if (fetched is LoadState.Failed && ("登录" in fetched.message || "权限" in fetched.message)) {
                fetched
            } else {
                mergeProfileRefresh(state, fetched)
            }
        } finally {
            isRefreshing = false
        }
    }

    fun loadNextPage() {
        val current = (state as? LoadState.Ready)?.value ?: return
        if (isLoadingMore || !current.pagination.hasNextPage) return
        val activeGen = generation
        val requestScope = SharedUserThreadsCache.currentScope()
        isLoadingMore = true
        loadMoreError = null
        val nextPage = current.pagination.page + 1
        loadMoreJob = coroutineScope.launch {
            try {
                when (val fetched = load { api.threads.getUserThreads(GetUserThreadsInput(uid = uid, page = nextPage)) }) {
                    is LoadState.Ready -> {
                        if (activeGen == generation && requestScope == SharedUserThreadsCache.currentScope()) {
                            val latest = (state as? LoadState.Ready)?.value ?: current
                            val mergedThreads = mergeUserThreadPages(latest.threads, fetched.value.threads)
                            val hasMore = fetched.value.pagination.hasNextPage && mergedThreads.size > latest.threads.size
                            val merged = latest.copy(
                                threads = mergedThreads,
                                pagination = fetched.value.pagination.copy(hasNextPage = hasMore),
                            )
                            SharedUserThreadsCache.put(uid, merged, requestScope)
                            state = LoadState.Ready(merged)
                        }
                    }
                    is LoadState.Failed -> {
                        if (activeGen == generation) loadMoreError = fetched.message
                    }
                    LoadState.Loading -> Unit
                }
            } finally {
                if (activeGen == generation) isLoadingMore = false
            }
        }
    }

    val readyPage = (state as? LoadState.Ready)?.value
    val author = remember(uid, authorName, authorAvatarUrl) {
        normalizedThreadAuthor(YamiboPostAuthor(avatarUrl = authorAvatarUrl, id = uid, name = authorName))
    }

    if (readyPage != null) {
        AutoLoadNextPage(
            listState = listState,
            hasNextPage = readyPage.pagination.hasNextPage && !isLoadingMore && loadMoreError == null,
            onLoadMore = ::loadNextPage,
        )
    }

    ScreenScaffold(
        title = title,
        onBack = onBack,
        onRefresh = {
            isRefreshing = true
            reload++
        },
        isRefreshing = isRefreshing,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
    ) { padding ->
        when (val current = state) {
            LoadState.Loading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            is LoadState.Failed -> ScrollableEmptyState(
                title = stringResource(R.string.user_profile_threads_unavailable),
                message = current.message,
                modifier = Modifier.padding(padding),
                onRetry = {
                    state = LoadState.Loading
                    reload++
                },
            )

            is LoadState.Ready -> if (current.value.threads.isEmpty()) {
                ScrollableEmptyState(
                    title = stringResource(R.string.my_threads_empty),
                    message = "",
                    modifier = Modifier.padding(padding),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(current.value.threads, key = { it.id }, contentType = { "thread" }) { thread ->
                        UserThreadCard(
                            thread = thread,
                            author = author,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onClick = { onThread(thread) },
                        )
                    }
                    item(key = "my-threads-footer", contentType = "my-threads-footer") {
                        ListFooter(
                            hasNextPage = current.value.pagination.hasNextPage,
                            isLoadingMore = isLoadingMore,
                            onLoadMore = ::loadNextPage,
                            errorMessage = loadMoreError,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun UserThreadCard(
    thread: YamiboUserThread,
    author: YamiboPostAuthor,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    ThreadCardSurface(
        onClick = onClick,
        browserUrlProvider = { threadWebUrl(thread.id, webUrl = thread.webUrl) },
        modifier = with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState("thread-${thread.id}"),
                animatedVisibilityScope,
            )
        },
    ) {
        ThreadCardContent(
            threadId = thread.id,
            subject = thread.subject,
            category = thread.forumName,
            resolvedAuthor = author,
            dateText = thread.createdAtText,
            replyCount = thread.replyCount,
            viewCount = thread.viewCount,
        )
    }
}

@Composable
private fun UserProfileHeaderRow(
    author: YamiboPostAuthor,
    uid: Int,
    userGroup: String?,
    avatarSize: androidx.compose.ui.unit.Dp,
    allowRemoteImage: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PostAuthorAvatar(
            author = author,
            size = avatarSize,
            allowRemoteImage = allowRemoteImage,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = author.name.ifBlank { stringResource(R.string.user_profile_uid, uid) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                userGroup?.let { group ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = group,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.user_profile_uid, uid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun UserProfileHighlightsRow(
    highlights: List<YamiboProfileField>,
    highlightModifier: Modifier = Modifier,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        highlights.forEach { field ->
            Column(
                modifier = highlightModifier.weight(1f).padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = field.value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = field.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun UserProfileFieldsCard(fields: List<YamiboProfileField>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ProfileCardShape,
        colors = pocketCardColors(),
        border = pocketCardBorder(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            fields.forEachIndexed { index, field ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(min = 72.dp, max = 112.dp),
                    )
                    Text(
                        text = field.value,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
