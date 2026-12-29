package com.yamibo.pocket300.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.yamibo.pocket300.ui.icons.EditNote
import com.yamibo.pocket300.ui.icons.ExpandMore
import com.yamibo.pocket300.ui.icons.Forum
import com.yamibo.pocket300.ui.icons.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.CreateThreadInput
import com.yamibo.pocket300.api.ForumPostPermission
import com.yamibo.pocket300.api.GetForumThreadsInput
import com.yamibo.pocket300.api.YamiboForumChild
import com.yamibo.pocket300.api.YamiboForumThreadSort
import com.yamibo.pocket300.api.YamiboForumThreadsPage
import com.yamibo.pocket300.api.YamiboThread
import com.yamibo.pocket300.api.YamiboThreadType
import com.yamibo.pocket300.data.EditorDraftStore
import com.yamibo.pocket300.data.PersistedNewThreadDraft
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.AutoLoadNextPage
import com.yamibo.pocket300.ui.components.ListFooter
import com.yamibo.pocket300.ui.components.ThreadCard
import com.yamibo.pocket300.ui.components.ThreadListLoadingSkeleton
import com.yamibo.pocket300.ui.editor.VisualReplyDraft
import com.yamibo.pocket300.ui.editor.VisualReplyEditor
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.theme.PocketMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Immutable
private data class ForumContent(
    val page: YamiboForumThreadsPage,
    val threads: List<YamiboThread>,
    val isLoadingMore: Boolean = false,
)


private data class ForumSnapshot(
    val content: ForumContent,
    val pageNumber: Int,
    val selectedTypeId: Int?,
    val sort: YamiboForumThreadSort,
)

private val forumSnapshots = mutableMapOf<Int, ForumSnapshot>()

internal fun clearForumSnapshots() {
    forumSnapshots.clear()
}

internal const val STICKY_THREADS_INITIAL_EXPANDED = false

internal fun isStickyThread(stickyLevel: Int): Boolean = stickyLevel > 0

internal fun shouldShowForumTypeFilterBar(threadTypes: List<YamiboThreadType>): Boolean =
    threadTypes.isNotEmpty()


@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
)
@Composable
internal fun ForumScreen(
    forumId: Int,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    authStateVersion: Int = 0,
    onBack: () -> Unit,
    onForum: (Int) -> Unit,
    onSearch: (() -> Unit)?,
    onThread: (YamiboThread) -> Unit,
    onNewThreadCreated: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val isAuthenticated by api.auth.isAuthenticated.collectAsState()
    val authScopeKey by api.auth.authScopeKey.collectAsState()
    val cachedSnapshot = remember(forumId) { forumSnapshots[forumId] }
    var reload by remember { mutableStateOf(0) }
    var lastHandledAuthVersion by rememberSaveable(forumId) { mutableIntStateOf(authStateVersion) }
    var pageNumber by rememberSaveable(forumId) { mutableStateOf(cachedSnapshot?.pageNumber ?: 1) }
    var selectedTypeId by rememberSaveable(forumId) { mutableStateOf(cachedSnapshot?.selectedTypeId) }
    var sort by rememberSaveable(forumId) {
        mutableStateOf(cachedSnapshot?.sort ?: YamiboForumThreadSort.LATEST_REPLY)
    }
    var state: LoadState<ForumContent> by remember(forumId) {
        mutableStateOf(cachedSnapshot?.content?.let { LoadState.Ready(it) } ?: LoadState.Loading)
    }
    var restoreCachedPage by remember(forumId) { mutableStateOf(cachedSnapshot != null) }
    var refreshingThreads by remember { mutableStateOf(false) }
    var threadLoadError by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var stickyThreadsExpanded by rememberSaveable(forumId) {
        mutableStateOf(STICKY_THREADS_INITIAL_EXPANDED)
    }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val latestAuthStateVersion by rememberUpdatedState(authStateVersion)
    var newThreadVisible by rememberSaveable(forumId) { mutableStateOf(false) }
    val draftStore = remember(context) { EditorDraftStore(context) }
    var currentSessionUid by remember { mutableStateOf<Int?>(null) }
    var sessionUidFailed by remember { mutableStateOf(false) }
    var newThreadSubject by rememberSaveable(forumId) { mutableStateOf("") }
    var newThreadTypeId by rememberSaveable(forumId) { mutableStateOf<Int?>(null) }
    val newThreadDraft = rememberSaveable(forumId, saver = VisualReplyDraft.Saver) { VisualReplyDraft() }
    var draftOwnerUid by rememberSaveable(forumId) { mutableIntStateOf(0) }
    var newThreadSubmitting by remember { mutableStateOf(false) }
    var newThreadSubmitJob by remember { mutableStateOf<Job?>(null) }
    var permissionReload by remember { mutableIntStateOf(0) }
    var postPermissionState by remember(forumId, isAuthenticated, authStateVersion) {
        mutableStateOf<LoadState<ForumPostPermission>>(LoadState.Loading)
    }

    fun persistAndClearDraftForCurrentOwner() {
        val ownerUid = draftOwnerUid
        if (ownerUid > 0) {
            draftStore.saveNewThreadDraft(
                uid = ownerUid,
                forumId = forumId,
                draft = PersistedNewThreadDraft(
                    subject = newThreadSubject,
                    typeId = newThreadTypeId,
                    text = newThreadDraft.text,
                    previews = newThreadDraft.previews,
                ),
            )
        }
        newThreadSubject = ""
        newThreadTypeId = null
        newThreadDraft.text = ""
        newThreadDraft.previews = emptyMap()
        draftOwnerUid = 0
    }

    LaunchedEffect(authStateVersion) {
        if (authStateVersion != lastHandledAuthVersion) {
            lastHandledAuthVersion = authStateVersion
            forumSnapshots.remove(forumId)
            restoreCachedPage = false
            state = LoadState.Loading
            threadLoadError = null
            loadMoreError = null
            newThreadSubmitJob?.cancel()
            newThreadSubmitJob = null
            newThreadSubmitting = false
            persistAndClearDraftForCurrentOwner()
            newThreadVisible = false
            currentSessionUid = null
            postPermissionState = LoadState.Loading
            pageNumber = 1
            reload++
        }
    }
    LaunchedEffect(forumId, reload, pageNumber, selectedTypeId, sort) {
        if (restoreCachedPage && reload == 0) {
            restoreCachedPage = false
            return@LaunchedEffect
        }
        val previous = (state as? LoadState.Ready)?.value
        refreshingThreads = pageNumber == 1 && previous != null
        if (pageNumber == 1) {
            threadLoadError = null
        }
        loadMoreError = null
        if (pageNumber == 1 && previous == null) {
            state = LoadState.Loading
        } else if (pageNumber > 1 && previous != null) {
            state = LoadState.Ready(previous.copy(isLoadingMore = true))
        }
        when (val result = load {
            api.threads.getForumThreads(
                GetForumThreadsInput(
                    forumId,
                    pageNumber,
                    typeId = selectedTypeId,
                    sort = sort,
                )
            )
        }) {
            is LoadState.Ready -> {
                val content = ForumContent(
                    result.value,
                    if (pageNumber == 1) result.value.threads
                    else (previous?.threads.orEmpty() + result.value.threads).distinctBy { it.id },
                )
                state = LoadState.Ready(content)
                forumSnapshots[forumId] = ForumSnapshot(content, pageNumber, selectedTypeId, sort)
            }

            is LoadState.Failed -> if (previous == null) {
                state = result
            } else {
                state = LoadState.Ready(previous.copy(isLoadingMore = false))
                if (pageNumber > 1) {
                    loadMoreError = result.message
                } else {
                    threadLoadError = result.message
                }
            }

            LoadState.Loading -> Unit
        }
        refreshingThreads = false
    }
    val readyPage = (state as? LoadState.Ready)?.value?.page

    LaunchedEffect(isAuthenticated, authStateVersion, authScopeKey, permissionReload) {
        sessionUidFailed = false
        val nextUid = if (isAuthenticated) {
            authScopeKey.removePrefix("uid_").takeIf { authScopeKey.startsWith("uid_") }?.toIntOrNull()
                ?: try {
                    api.auth.getCurrentSession()?.uid
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    sessionUidFailed = true
                    null
                }
        } else {
            null
        }
        if (draftOwnerUid > 0 && draftOwnerUid != (nextUid ?: 0)) {
            newThreadSubmitJob?.cancel()
            newThreadSubmitJob = null
            newThreadSubmitting = false
            persistAndClearDraftForCurrentOwner()
            newThreadVisible = false
            postPermissionState = LoadState.Loading
        }
        currentSessionUid = nextUid
        if (nextUid != null && nextUid > 0 && draftOwnerUid != nextUid) {
            draftOwnerUid = nextUid
            if (newThreadSubject.isBlank() && newThreadDraft.text.isBlank() && newThreadDraft.previews.isEmpty()) {
                draftStore.loadNewThreadDraft(nextUid, forumId)?.let { persisted ->
                    newThreadSubject = persisted.subject
                    newThreadTypeId = persisted.typeId
                    newThreadDraft.text = persisted.text
                    newThreadDraft.previews = persisted.previews
                }
            }
        }
    }

    LaunchedEffect(newThreadVisible, forumId, isAuthenticated, authStateVersion, permissionReload) {
        if (newThreadVisible && isAuthenticated) {
            postPermissionState = LoadState.Loading
            postPermissionState = load { api.posts.checkNewThreadPermission(forumId) }
        }
    }

    ScreenScaffold(
        modifier = with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState("forum-$forumId"),
                animatedVisibilityScope
            )
        },
        title = readyPage?.forum?.name ?: stringResource(R.string.forum_title),
        onBack = onBack,
        onSearch = onSearch,
        onRefresh = { refreshingThreads = true; pageNumber = 1; reload++ },
        isRefreshing = refreshingThreads,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        collapseTopBarOnScroll = true,
        showTopBarDividerOnOverlap = !shouldShowForumTypeFilterBar(readyPage?.threadTypes.orEmpty()),
        actions = {
            ForumSortAction(sort = sort, onSort = {
                sort = it
                pageNumber = 1
            })
        },
        floatingActionButton = {
            if (isAuthenticated && readyPage != null && !newThreadVisible) {
                ExtendedFloatingActionButton(
                    onClick = { newThreadVisible = true },
                    icon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
                    text = { Text(stringResource(R.string.forum_new_thread_action)) },
                )
            }
        },
    ) { padding ->
        LoadContent(
            state,
            padding,
            onRetry = { reload++ },
            loading = { ThreadListLoadingSkeleton(showFilters = true, compactFilters = true) },
        ) { content ->
            val page = content.page
            val (stickyThreads, regularThreads) = remember(content.threads) {
                content.threads.partition { isStickyThread(it.stickyLevel) }
            }
            val contentAlpha = animateFloatAsState(
                targetValue = if (refreshingThreads) 0.6f else 1f,
                animationSpec = PocketMotion.enterTween(),
                label = "forum-refresh-alpha",
            )
            AutoLoadNextPage(
                listState = listState,
                hasNextPage = page.pagination.hasNextPage && !content.isLoadingMore && loadMoreError == null,
                onLoadMore = { pageNumber = page.pagination.page + 1 },
            )
            ForumThreadList(state = listState, isRefreshing = refreshingThreads) {
                if (page.subforums.isNotEmpty()) {
                    item(key = "subforums") {
                        ForumSubforums(subforums = page.subforums, onForum = onForum)
                    }
                }
                if (shouldShowForumTypeFilterBar(page.threadTypes)) {
                    stickyHeader(key = "thread-filters") {
                        ForumTypeFilterBar(
                            threadTypes = page.threadTypes,
                            selectedTypeId = selectedTypeId,
                            onSelectType = {
                                selectedTypeId = it
                                pageNumber = 1
                            },
                        )
                    }
                }
                threadLoadError?.let { message ->
                    item(key = "thread-load-error") {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { refreshingThreads = true; pageNumber = 1; reload++ }) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }
                }
                if (stickyThreads.isNotEmpty()) {
                    item(key = "sticky-threads", contentType = "sticky-threads") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                onClick = { stickyThreadsExpanded = !stickyThreadsExpanded },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RectangleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(
                                            stringResource(R.string.forum_sticky_threads, stickyThreads.size),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                    val stickyChevronRotation = animateFloatAsState(
                                        targetValue = if (stickyThreadsExpanded) 180f else 0f,
                                        animationSpec = PocketMotion.enterTween(),
                                        label = "stickyChevronRotation",
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        modifier = Modifier.graphicsLayer { rotationZ = stickyChevronRotation.value },
                                        contentDescription = stringResource(
                                            if (stickyThreadsExpanded) {
                                                R.string.forum_collapse_sticky_threads
                                            } else {
                                                R.string.forum_expand_sticky_threads
                                            }
                                        ),
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            AnimatedVisibility(
                                visible = stickyThreadsExpanded,
                                enter = expandVertically(PocketMotion.sizeEnterTween(), expandFrom = Alignment.Top) +
                                    fadeIn(PocketMotion.enterTween()),
                                exit = shrinkVertically(PocketMotion.sizeExitTween(), shrinkTowards = Alignment.Top) +
                                    fadeOut(PocketMotion.exitTween()),
                            ) {
                                Column(Modifier.graphicsLayer { alpha = contentAlpha.value }) {
                                    stickyThreads.forEach { thread ->
                                        ForumThreadCard(
                                            thread = thread,
                                            isSticky = true,
                                            onThread = onThread,
                                            sharedTransitionScope = sharedTransitionScope,
                                            animatedVisibilityScope = animatedVisibilityScope,
                                        )
                                    }
                                    HorizontalDivider(
                                        thickness = 2.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                if (
                    stickyThreads.isEmpty() &&
                    regularThreads.isEmpty() &&
                    !refreshingThreads &&
                    threadLoadError == null
                ) {
                    item(key = "empty-threads") {
                        EmptyState(
                            title = stringResource(R.string.forum_empty_threads_title),
                            message = stringResource(R.string.forum_empty_threads_message),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                        )
                    }
                }
                items(regularThreads, key = { it.id }, contentType = { "thread" }) { thread ->
                    ForumThreadCard(
                        thread = thread,
                        isSticky = false,
                        modifier = Modifier.graphicsLayer { alpha = contentAlpha.value },
                        onThread = onThread,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
                if (stickyThreads.isNotEmpty() || regularThreads.isNotEmpty()) {
                    item {
                        ListFooter(
                            hasNextPage = page.pagination.hasNextPage,
                            isLoadingMore = content.isLoadingMore,
                            errorMessage = loadMoreError,
                            onLoadMore = {
                                val nextPage = page.pagination.page + 1
                                loadMoreError = null
                                if (pageNumber == nextPage) {
                                    reload++
                                } else {
                                    pageNumber = nextPage
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    if (isAuthenticated && newThreadVisible && readyPage != null) {
        val threadTypes = readyPage.threadTypes
        val perm = (postPermissionState as? LoadState.Ready)?.value
        val canPost = perm?.canPost == true
        val typeRequired = perm?.requireThreadType == true
        val effectiveTypeId = newThreadTypeId?.takeIf { id -> threadTypes.any { it.id == id } }
        val hasValidType = !typeRequired || effectiveTypeId != null
        val activeDraftUid = draftOwnerUid.takeIf { it > 0 }
        val uidConfirmed = activeDraftUid != null &&
            currentSessionUid == activeDraftUid &&
            (authScopeKey == "uid_$activeDraftUid" || authScopeKey.startsWith("auth_"))
        if (!uidConfirmed) {
            AlertDialog(
                onDismissRequest = { newThreadVisible = false },
                title = { Text(stringResource(R.string.forum_new_thread_title)) },
                text = {
                    if (sessionUidFailed) {
                        Text(stringResource(R.string.profile_auth_status_unavailable))
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    if (sessionUidFailed) {
                        TextButton(onClick = { permissionReload++ }) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { newThreadVisible = false }) {
                        Text(stringResource(R.string.custom_list_cancel))
                    }
                },
            )
        } else key(activeDraftUid) {
        val canSubmitNewThread = canPost && newThreadSubject.trim().isNotEmpty() && hasValidType
        VisualReplyEditor(
            posts = api.posts,
            threadId = 0,
            forumId = forumId,
            subject = readyPage.forum.name.ifBlank { stringResource(R.string.forum_new_thread_title) },
            draft = newThreadDraft,
            submitting = newThreadSubmitting,
            threadClosed = false,
            editorEnabled = canPost,
            submitEnabledExtra = canSubmitNewThread,
            headerContent = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (val permState = postPermissionState) {
                        LoadState.Loading -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is LoadState.Failed -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = permState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { permissionReload++ }) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }
                        is LoadState.Ready -> {
                            if (!permState.value.canPost && !permState.value.reason.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = permState.value.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newThreadSubject,
                        onValueChange = { if (it.length <= 80) newThreadSubject = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.forum_new_thread_subject_label)) },
                        placeholder = { Text(stringResource(R.string.forum_new_thread_subject_hint)) },
                        singleLine = true,
                        enabled = !newThreadSubmitting && canPost,
                    )
                    if (threadTypes.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                if (typeRequired) R.string.forum_new_thread_type_required
                                else R.string.forum_new_thread_type_optional,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (typeRequired && !hasValidType) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(threadTypes, key = { it.id }) { type ->
                                FilterChip(
                                    selected = newThreadTypeId == type.id,
                                    onClick = {
                                        newThreadTypeId = if (newThreadTypeId == type.id && !typeRequired) null else type.id
                                    },
                                    enabled = !newThreadSubmitting && canPost,
                                    label = { Text(type.name) },
                                )
                            }
                        }
                    }
                }
            },
            onDismiss = {
                val ownerUid = draftOwnerUid.takeIf { it > 0 } ?: currentSessionUid
                ownerUid?.let { uid ->
                    draftStore.saveNewThreadDraft(
                        uid = uid,
                        forumId = forumId,
                        draft = PersistedNewThreadDraft(
                            subject = newThreadSubject,
                            typeId = newThreadTypeId,
                            text = newThreadDraft.text,
                            previews = newThreadDraft.previews,
                        ),
                    )
                }
                newThreadVisible = false
            },
            onSubmit = { text, attachmentIds ->
                val subject = newThreadSubject.trim()
                val message = text.trim()
                val submitUid = draftOwnerUid.takeIf { it > 0 } ?: currentSessionUid
                if (!newThreadSubmitting && canSubmitNewThread && submitUid != null && subject.isNotEmpty() && message.isNotEmpty()) {
                    val submitAuthVersion = latestAuthStateVersion
                    newThreadSubmitting = true
                    newThreadSubmitJob = coroutineScope.launch {
                        val currentJob = coroutineContext[Job]
                        try {
                            val result = load {
                                api.posts.createThread(
                                    CreateThreadInput(
                                        forumId = forumId,
                                        subject = subject,
                                        message = message,
                                        typeId = effectiveTypeId,
                                        attachmentIds = attachmentIds,
                                        expectedAuthorUid = submitUid,
                                    ),
                                )
                            }
                            val currentScope = api.auth.authScopeKey.value
                            val scopeMatchesSubmitter = currentScope == "uid_$submitUid"
                            if (submitAuthVersion != latestAuthStateVersion || !scopeMatchesSubmitter) {
                                return@launch
                            }
                            when (result) {
                                is LoadState.Ready -> {
                                    newThreadSubject = ""
                                    newThreadTypeId = null
                                    newThreadDraft.clear()
                                    draftStore.clearNewThreadDraft(submitUid, forumId)
                                    newThreadVisible = false
                                    forumSnapshots.remove(forumId)
                                    pageNumber = 1
                                    reload++
                                    Toast.makeText(
                                        context,
                                        resources.getString(
                                            if (result.value.pendingModeration) {
                                                R.string.forum_new_thread_pending_moderation
                                            } else {
                                                R.string.forum_new_thread_submitted
                                            },
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    val createdTid = result.value.threadId
                                    if (createdTid != null && !result.value.pendingModeration) {
                                        onNewThreadCreated(createdTid)
                                    }
                                }
                                is LoadState.Failed -> {
                                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                }
                                LoadState.Loading -> Unit
                            }
                        } finally {
                            if (newThreadSubmitJob === currentJob) {
                                newThreadSubmitting = false
                                newThreadSubmitJob = null
                            }
                        }
                    }
                }
            },
        )
        }
    }
}

@Composable
private fun ForumThreadList(
    state: LazyListState,
    isRefreshing: Boolean,
    content: LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(bottom = 16.dp),
            content = content,
        )
        AnimatedVisibility(
            visible = isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(PocketMotion.enterTween(PocketMotion.DurationFast)),
            exit = fadeOut(PocketMotion.exitTween(PocketMotion.DurationFast)),
        ) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ForumSubforums(subforums: List<YamiboForumChild>, onForum: (Int) -> Unit) {
    Column {
        Text(
            text = stringResource(R.string.forum_subforums),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 12.dp),
        )
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(subforums, key = { it.id }) { subforum ->
                    AssistChip(
                        onClick = { onForum(subforum.id) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(stringResource(R.string.forum_subforum_summary, subforum.name, subforum.threadCount))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ForumTypeFilterBar(
    threadTypes: List<YamiboThreadType>,
    selectedTypeId: Int?,
    onSelectType: (Int?) -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "all-types") {
                ForumTypeTag(
                    label = stringResource(R.string.forum_filter_all),
                    selected = selectedTypeId == null,
                    onClick = { onSelectType(null) },
                )
            }
            items(threadTypes, key = { it.id }) { type ->
                ForumTypeTag(
                    label = type.name,
                    selected = selectedTypeId == type.id,
                    onClick = { onSelectType(type.id) },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
private fun ForumTypeTag(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.secondaryContainer else colors.surfaceContainer)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 28.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun ForumSortAction(sort: YamiboForumThreadSort, onSort: (YamiboForumThreadSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = PaddingValues(horizontal = 8.dp),
        ) {
            Text(stringResource(forumSortLabel(sort)), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = stringResource(R.string.forum_sort),
                modifier = Modifier.size(16.dp),
            )
        }
        ForumSortMenu(
            expanded = expanded,
            sort = sort,
            onDismiss = { expanded = false },
            onSort = {
                onSort(it)
                expanded = false
            },
        )
    }
}

private fun forumSortLabel(sort: YamiboForumThreadSort): Int = when (sort) {
    YamiboForumThreadSort.LATEST_REPLY -> R.string.forum_sort_latest_reply
    YamiboForumThreadSort.POPULAR -> R.string.forum_sort_popular
    YamiboForumThreadSort.DIGEST -> R.string.forum_sort_digest
    YamiboForumThreadSort.NEWEST -> R.string.forum_sort_newest
}

@Composable
private fun ForumSortMenu(
    expanded: Boolean,
    sort: YamiboForumThreadSort,
    onDismiss: () -> Unit,
    onSort: (YamiboForumThreadSort) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.forum_sort),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        YamiboForumThreadSort.entries.forEach { option ->
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(forumSortLabel(option))
                    )
                },
                onClick = { onSort(option) },
                trailingIcon = {
                    if (sort == option) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ForumThreadCard(
    thread: YamiboThread,
    isSticky: Boolean,
    onThread: (YamiboThread) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    ThreadCard(
        thread = thread,
        isSticky = isSticky,
        onClick = onThread,
        modifier = modifier.then(
            with(sharedTransitionScope) {
                Modifier.sharedBounds(
                    rememberSharedContentState("thread-${thread.id}"),
                    animatedVisibilityScope,
                )
            },
        ),
    )
}
