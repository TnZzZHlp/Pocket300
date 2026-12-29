package com.yamibo.pocket300.ui.screens

import androidx.compose.foundation.clickable

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.collection.IntSet
import androidx.collection.MutableIntObjectMap
import androidx.collection.MutableIntSet
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.data.AttachmentDownloader
import com.yamibo.pocket300.data.EditorDraftStore
import com.yamibo.pocket300.data.PersistedReplyDraft
import com.yamibo.pocket300.ui.icons.EditNote
import com.yamibo.pocket300.ui.icons.FormatQuote
import com.yamibo.pocket300.ui.icons.Comment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import com.yamibo.pocket300.ui.icons.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import com.yamibo.pocket300.ui.icons.AttachFile
import androidx.compose.material.icons.rounded.Check
import com.yamibo.pocket300.ui.icons.Download
import com.yamibo.pocket300.ui.icons.DownloadDone
import com.yamibo.pocket300.ui.icons.DoneAll
import androidx.compose.material.icons.rounded.Favorite
import com.yamibo.pocket300.ui.icons.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import com.yamibo.pocket300.ui.icons.MonetizationOn
import com.yamibo.pocket300.ui.icons.OfflinePin
import com.yamibo.pocket300.ui.icons.PersonOutline
import com.yamibo.pocket300.ui.icons.Remove
import com.yamibo.pocket300.ui.icons.RemoveDone
import androidx.compose.material.icons.rounded.Star
import com.yamibo.pocket300.ui.icons.SwapVert
import com.yamibo.pocket300.ui.icons.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.CommentOnPostInput
import com.yamibo.pocket300.api.EditPostInput
import com.yamibo.pocket300.api.EditablePostForm
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.api.VoteInPollInput
import com.yamibo.pocket300.api.POST_COMMENT_MAX_LENGTH
import com.yamibo.pocket300.api.POST_RATING_REASON_MAX_LENGTH
import com.yamibo.pocket300.api.ReplyToThreadInput
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboPostAttachment
import com.yamibo.pocket300.api.YamiboPostAuthor
import com.yamibo.pocket300.api.YamiboPostRatingForm
import com.yamibo.pocket300.api.YamiboPostRatingOption
import com.yamibo.pocket300.api.postRatingReasonLength
import com.yamibo.pocket300.api.YamiboThreadPostsPage
import com.yamibo.pocket300.api.YamiboThreadPostsPagination
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.DownloadedThread
import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadPhase
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.data.download.ThreadDownloadRequest
import com.yamibo.pocket300.ui.hasIncreasingPostIds
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.ListScrollPosition
import com.yamibo.pocket300.ui.rememberReadingHistoryEntries
import com.yamibo.pocket300.ui.READING_HISTORY_RECORD_DEBOUNCE_MS
import com.yamibo.pocket300.ui.RESUME_PROMPT_MIN_FLOOR
import com.yamibo.pocket300.ui.ReadingEngagementState
import com.yamibo.pocket300.ui.THREAD_READ_ENGAGEMENT_DWELL_MS
import com.yamibo.pocket300.ui.THREAD_READ_ENGAGEMENT_SCROLL_DP
import com.yamibo.pocket300.ui.hasThreadScrollEngagement
import com.yamibo.pocket300.ui.resolveResumePromptFloor
import com.yamibo.pocket300.ui.PostHtml
import com.yamibo.pocket300.ui.PostRichContent
import com.yamibo.pocket300.ui.PostLinkTarget
import com.yamibo.pocket300.ui.ReaderMode
import com.yamibo.pocket300.ui.ReaderContentWidth
import com.yamibo.pocket300.ui.ReaderFont
import com.yamibo.pocket300.ui.ReaderFontDownloadState
import com.yamibo.pocket300.ui.ReaderFontManager
import com.yamibo.pocket300.ui.ReaderFontWeight
import com.yamibo.pocket300.ui.ReaderPreferences
import com.yamibo.pocket300.ui.ReaderTone
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.ThreadExternalLinkMenuButton
import com.yamibo.pocket300.ui.threadWebUrl
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.components.AutoLoadNextPage
import com.yamibo.pocket300.ui.components.ListFooter
import com.yamibo.pocket300.ui.components.PostAuthorAvatar
import com.yamibo.pocket300.ui.components.ThreadLoadingSkeleton
import com.yamibo.pocket300.ui.editor.VisualReplyDraft
import com.yamibo.pocket300.ui.editor.VisualReplyEditor
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.plainText
import com.yamibo.pocket300.ui.resolvePostLink
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.ThreadTypography
import com.yamibo.pocket300.ui.theme.readerColorScheme
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import com.yamibo.pocket300.ui.theme.rememberThreadTypography
import com.yamibo.pocket300.ui.viewmodels.PostRatingResult
import com.yamibo.pocket300.ui.viewmodels.ThreadContent
import com.yamibo.pocket300.ui.viewmodels.ThreadViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.NumberFormat
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun ThreadScreen(
    threadId: Int,
    initialFloor: Int,
    initialPostId: Int,
    initialPage: Int,
    initialFavoriteId: Int,
    offlineOnly: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    isAuthenticated: Boolean = true,
    onBack: () -> Unit,
    onForum: (Int) -> Unit,
    onRatings: (Int, Int) -> Unit,
    onReader: (ReaderContent, Int) -> Unit,
    onThread: (PostLinkTarget.Thread) -> Unit,
    onUserProfile: (YamiboPostAuthor) -> Unit = {},
) {
    val authActionsEnabled = shouldShowAuthenticatedThreadActions(offlineOnly, isAuthenticated)
    var inspectedAuthor by remember { mutableStateOf<YamiboPostAuthor?>(null) }
    val viewModel: ThreadViewModel = viewModel()
    val context = LocalContext.current
    val downloadRepository = remember(context) { ThreadDownloadManager.getInstance(context) }
    val downloadStatuses by downloadRepository.statuses.collectAsState()
    val downloadKey = remember(threadId) { ThreadDownloadKey(threadId) }
    val downloadStatus = downloadStatuses[downloadKey]
    val historyDatabase = remember(context) { ReadingHistoryDatabase.getInstance(context) }
    val readingHistory = rememberReadingHistoryEntries()
    var reload by remember { mutableIntStateOf(0) }
    var pageNumber by rememberSaveable(threadId, initialPostId, initialPage) {
        mutableIntStateOf(if (initialPostId > 0) initialPage.coerceAtLeast(1) else 1)
    }
    var targetFloor by rememberSaveable(threadId, initialFloor) { mutableIntStateOf(initialFloor) }
    var targetPostId by rememberSaveable(
        threadId,
        initialPostId
    ) { mutableIntStateOf(initialPostId) }
    val listState = rememberLazyListState()
    val threadTypography = rememberThreadTypography()
    var restoredFloor by rememberSaveable(threadId, initialFloor, initialPostId) {
        mutableStateOf(initialFloor <= 0 && initialPostId <= 0)
    }
    var favoriteId by remember(threadId, initialFavoriteId) {
        mutableStateOf(initialFavoriteId.takeIf { it > 0 })
    }
    var isFavorited by remember(
        threadId,
        initialFavoriteId
    ) { mutableStateOf(initialFavoriteId > 0) }
    var favoriteBusy by remember(threadId) { mutableStateOf(false) }
    var pollSubmitting by remember(threadId) { mutableStateOf(false) }
    val replyDraft = rememberSaveable(threadId, saver = VisualReplyDraft.Saver) { VisualReplyDraft() }
    var replySubmitting by remember(threadId) { mutableStateOf(false) }
    var replyEditorVisible by rememberSaveable(threadId) { mutableStateOf(false) }
    val draftStore = remember(context) { EditorDraftStore(context) }
    var restoredDraftUid by rememberSaveable(threadId) { mutableIntStateOf(0) }
    var currentSessionUid by remember { mutableStateOf<Int?>(null) }
    var editPostForm by remember { mutableStateOf<EditablePostForm?>(null) }
    var editPostLoading by remember { mutableStateOf(false) }
    var editPostSubject by remember { mutableStateOf("") }
    var editPostDraft by remember { mutableStateOf(VisualReplyDraft()) }
    var editPostSubmitting by remember { mutableStateOf(false) }
    val editSubmittedMessage = stringResource(R.string.thread_edit_submitted)
    var replyQuotePostId by rememberSaveable(threadId) { mutableIntStateOf(0) }
    var replyQuotePostNumber by rememberSaveable(threadId) { mutableIntStateOf(0) }
    var replyQuoteAuthorName by rememberSaveable(threadId) { mutableStateOf("") }
    var replyQuoteIsOriginalPost by rememberSaveable(threadId) { mutableStateOf(false) }

    LaunchedEffect(isAuthenticated) {
        currentSessionUid = if (isAuthenticated) {
            runCatching { api.auth.getCurrentSession()?.uid }.getOrNull()
        } else {
            editPostForm = null
            editPostLoading = false
            null
        }
    }
    LaunchedEffect(threadId, currentSessionUid) {
        val uid = currentSessionUid ?: return@LaunchedEffect
        if (restoredDraftUid != uid) {
            restoredDraftUid = uid
            if (replyDraft.text.isBlank() && replyDraft.previews.isEmpty()) {
                draftStore.loadReplyDraft(uid, threadId)?.let { persisted ->
                    replyDraft.text = persisted.text
                    replyDraft.previews = persisted.previews
                    replyQuotePostId = persisted.quotePostId
                    replyQuotePostNumber = persisted.quotePostNumber
                    replyQuoteAuthorName = persisted.quoteAuthorName
                    replyQuoteIsOriginalPost = persisted.quoteIsOriginalPost
                }
            }
        }
    }
    var commentTargetPostId by rememberSaveable(threadId) { mutableIntStateOf(0) }
    var commentTargetPostNumber by rememberSaveable(threadId) { mutableIntStateOf(0) }
    var commentTargetAuthorName by rememberSaveable(threadId) { mutableStateOf("") }
    var commentTargetIsOriginalPost by rememberSaveable(threadId) { mutableStateOf(false) }
    val commentDrafts = rememberSaveable(threadId, saver = PostCommentDrafts.Saver) {
        PostCommentDrafts()
    }
    var commentSubmitting by remember(threadId) { mutableStateOf(false) }
    var originalPosterOnly by rememberSaveable(threadId) { mutableStateOf(false) }
    var trackReadingProgress by rememberSaveable(threadId) { mutableStateOf(true) }
    var lastVisibleFloor by rememberSaveable(threadId) {
        mutableIntStateOf(initialFloor.coerceAtLeast(1))
    }
    val resumeCandidateFloor = rememberSaveable(threadId, initialFloor, initialPostId) {
        resolveResumePromptFloor(
            initialFloor = initialFloor,
            initialPostId = initialPostId,
            lastReadFloor = readingHistory[threadId]?.lastReadFloor,
        ) ?: 0
    }
    var resumePromptDismissed by rememberSaveable(threadId, initialFloor, initialPostId) {
        mutableStateOf(false)
    }
    val resumePromptActive = resumeCandidateFloor >= RESUME_PROMPT_MIN_FLOOR && !resumePromptDismissed
    var engagementState by remember(threadId) {
        mutableStateOf(ReadingEngagementState(trackingEnabled = trackReadingProgress))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val density = LocalDensity.current
    val readScrollThresholdPx = remember(density) {
        with(density) { THREAD_READ_ENGAGEMENT_SCROLL_DP.dp.roundToPx() }
    }
    fun markReadEngaged() {
        engagementState = engagementState.onExplicitInteraction()
    }
    var jumpDialogVisible by rememberSaveable(threadId) { mutableStateOf(false) }
    var highlightedPostId by remember { mutableIntStateOf(0) }
    var highlightNextJump by rememberSaveable(threadId, initialFloor, initialPostId) {
        mutableStateOf(initialFloor > 1 || initialPostId > 0)
    }
    val replyFabScrollState = rememberReplyFabScrollState(listState)
    val fabExpanded = replyFabScrollState.expanded
    val showThreadTitle by remember(listState) {
        derivedStateOf(structuralEqualityPolicy()) {
            shouldShowThreadTitle(listState.firstVisibleItemIndex)
        }
    }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(authActionsEnabled) {
        if (!authActionsEnabled) {
            replyEditorVisible = false
            if (!commentSubmitting) {
                commentTargetPostId = 0
                commentTargetPostNumber = 0
                commentTargetAuthorName = ""
                commentTargetIsOriginalPost = false
            }
            viewModel.dismissPostRating()
        }
    }
    var localProbeCompleted by remember(threadId, offlineOnly) {
        mutableStateOf(false)
    }
    var networkRefreshReady by remember(threadId, offlineOnly) {
        mutableStateOf(false)
    }
    var localDownload by remember(threadId, offlineOnly) {
        mutableStateOf<DownloadedThread?>(null)
    }
    val offlineUnavailableMessage = stringResource(R.string.downloads_content_unavailable_message)
    LaunchedEffect(threadId, offlineOnly) {
        localProbeCompleted = false
        networkRefreshReady = false
        probeLocalFirstThread(
            offlineOnly = offlineOnly,
            loadLocal = {
                downloadRepository.awaitInitialized()
                downloadRepository.statuses.value[downloadKey]?.completed
            },
            onLocalResolved = {
                localDownload = it
                localProbeCompleted = true
            },
            startNetwork = { networkRefreshReady = true },
        )
        downloadRepository.statuses
            .map { statuses -> statuses[downloadKey]?.completed }
            .distinctUntilChanged()
            .collectLatest { localDownload = it }
    }
    val localContent = remember(localDownload, originalPosterOnly) {
        localDownload?.toThreadContent(
            authorId = localDownload
                ?.snapshot
                ?.thread
                ?.author
                ?.id
                ?.takeIf { originalPosterOnly },
        )
    }
    val localState: LoadState<ThreadContent> =
        remember(localProbeCompleted, localContent, offlineUnavailableMessage) {
            when {
                !localProbeCompleted -> LoadState.Loading
                localContent != null -> LoadState.Ready(localContent)
                else -> LoadState.Failed(offlineUnavailableMessage)
            }
        }
    LaunchedEffect(
        threadId,
        reload,
        pageNumber,
        originalPosterOnly,
        targetFloor,
        targetPostId,
        offlineOnly,
        networkRefreshReady,
    ) {
        if (offlineOnly || !networkRefreshReady) return@LaunchedEffect
        val previous = (viewModel.state as? LoadState.Ready)?.value
        val originalPosterId = previous
            ?.page
            ?.thread
            ?.author
            ?.id
            ?: localDownload?.snapshot?.thread?.author?.id
        val requestedPage = downloadedTargetPage(
            downloaded = localDownload,
            targetFloor = targetFloor,
            targetPostId = targetPostId,
            fallbackPage = pageNumber,
        )
        viewModel.loadPosts(
            GetThreadPostsInput(
                threadId = threadId,
                page = requestedPage,
                authorId = originalPosterId.takeIf { originalPosterOnly },
            ),
        )
    }
    var entranceFinished by rememberSaveable(threadId) { mutableStateOf(false) }
    val visibilityTransition = animatedVisibilityScope.transition
    LaunchedEffect(threadId, visibilityTransition, sharedTransitionScope) {
        if (!entranceFinished) {
            snapshotFlow {
                visibilityTransition.currentState == EnterExitState.Visible &&
                    visibilityTransition.targetState == EnterExitState.Visible &&
                    !visibilityTransition.isRunning &&
                    !sharedTransitionScope.isTransitionActive
            }.first { it }
            entranceFinished = true
        }
    }
    val networkState = viewModel.state
    val resolvedState = remember(offlineOnly, localState, networkState) {
        resolveThreadDisplayState(offlineOnly, localState, networkState)
    }
    val state = if (!entranceFinished && resolvedState is LoadState.Ready) {
        LoadState.Loading
    } else {
        resolvedState
    }
    val loadedContent = (state as? LoadState.Ready)?.value
    val loadedThread = loadedContent?.page?.thread
    val maxFloor = remember(loadedContent) { loadedContent?.let(::maxFloorOf) ?: 1 }
    val isRead = threadId in readingHistory
    val currentDisplayPage by remember(loadedContent, listState) {
        derivedStateOf(structuralEqualityPolicy()) {
            val content = loadedContent ?: return@derivedStateOf 1
            val pageSize = content.page.pagination.pageSize.coerceAtLeast(1)
            val totalPages = content.page.pagination.totalPages.coerceAtLeast(1)
            val visiblePostIds = visibleThreadPostIds(listState)
            val firstVisiblePost = if (visiblePostIds.isEmpty()) null else {
                content.posts.firstOrNull { it.id in visiblePostIds }
            }
            if (firstVisiblePost != null) {
                (((firstVisiblePost.position - 1).coerceAtLeast(0) / pageSize) + 1).coerceIn(1, totalPages)
            } else {
                content.page.pagination.page.coerceIn(1, totalPages)
            }
        }
    }
    val markedReadMessage = stringResource(R.string.thread_marked_read)
    val markedUnreadMessage = stringResource(R.string.thread_marked_unread)
    val favoritedMessage = stringResource(R.string.thread_favorited_toast)
    val unfavoritedMessage = stringResource(R.string.thread_unfavorited_toast)
    val favoriteMissingErrorMessage = stringResource(R.string.thread_favorite_missing_error)
    val pollSubmittedMessage = stringResource(R.string.thread_poll_submitted)
    val replySubmittedMessage = stringResource(R.string.thread_reply_submitted)
    val replyPendingModerationMessage =
        stringResource(R.string.thread_reply_pending_moderation)
    val commentSubmittedMessage = stringResource(R.string.thread_comment_submitted)
    val commentSubmittedRefreshFailedMessage =
        stringResource(R.string.thread_comment_submitted_refresh_failed)
    val ratingSubmittedMessage = stringResource(R.string.thread_rating_submitted)
    val ratingSubmittedRefreshFailedMessage =
        stringResource(R.string.thread_rating_submitted_refresh_failed)
    val downloadStartedMessage = stringResource(R.string.reader_download_started)
    val downloadFailedMessage = stringResource(R.string.reader_download_failed)
    val postRatingResult = viewModel.postRatingResult
    LaunchedEffect(postRatingResult) {
        when (val result = postRatingResult ?: return@LaunchedEffect) {
            is PostRatingResult.Submitted ->
                Toast.makeText(
                    context,
                    if (result.refreshSucceeded) {
                        ratingSubmittedMessage
                    } else {
                        ratingSubmittedRefreshFailedMessage
                    },
                    if (result.refreshSucceeded) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
                ).show()

            is PostRatingResult.Failed ->
                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
        }
        viewModel.consumePostRatingResult()
    }
    LaunchedEffect(loadedContent, targetFloor, targetPostId, restoredFloor) {
        val content = loadedContent ?: return@LaunchedEffect
        if (restoredFloor) return@LaunchedEffect
        val headerCount = 1 + if (content.page.poll == null) 0 else 1
        fun markLandedPost(postIndex: Int) {
            if (highlightNextJump) {
                highlightedPostId = content.posts[postIndex].id
                highlightNextJump = false
            }
        }
        if (targetPostId > 0) {
            val postIndex = content.posts.indexOfFirst { it.id == targetPostId }
            if (postIndex >= 0) {
                listState.scrollToItem(headerCount + postIndex)
                markLandedPost(postIndex)
                restoredFloor = true
            } else if (offlineOnly) {
                highlightNextJump = false
                restoredFloor = true
            } else {
                when (val resolved = load { api.posts.findPostPage(threadId, targetPostId) }) {
                    is LoadState.Ready -> {
                        val resolvedPage = resolved.value
                        if (resolvedPage != null && resolvedPage != pageNumber) {
                            viewModel.preparePageJump()
                            pageNumber = resolvedPage
                        } else {
                            highlightNextJump = false
                            restoredFloor = true
                        }
                    }

                    is LoadState.Failed -> {
                        highlightNextJump = false
                        restoredFloor = true
                    }
                    LoadState.Loading -> Unit
                }
            }
        } else if (targetFloor > 0) {
            val exactIndex = content.posts.indexOfFirst { it.number == targetFloor }
            if (exactIndex >= 0) {
                listState.scrollToItem(headerCount + exactIndex)
                markLandedPost(exactIndex)
                restoredFloor = true
            } else {
                val expectedPage = targetPageForFloor(
                    floor = targetFloor,
                    pageSize = content.page.pagination.pageSize,
                    totalPages = content.page.pagination.totalPages,
                )
                if (!offlineOnly && content.page.pagination.page != expectedPage && pageNumber != expectedPage) {
                    viewModel.preparePageJump()
                    pageNumber = expectedPage
                } else {
                    val fallbackIndex = resolveFloorScrollIndex(content.posts, targetFloor)
                    if (fallbackIndex != null) {
                        listState.scrollToItem(headerCount + fallbackIndex)
                        markLandedPost(fallbackIndex)
                    } else {
                        highlightNextJump = false
                    }
                    restoredFloor = true
                }
            }
        } else {
            highlightNextJump = false
            restoredFloor = true
        }
    }
    LaunchedEffect(highlightedPostId) {
        if (highlightedPostId > 0) {
            delay(1600.milliseconds)
            highlightedPostId = 0
        }
    }
    LaunchedEffect(loadedContent != null, resumePromptActive) {
        if (loadedContent != null && resumePromptActive) {
            delay(5000.milliseconds)
            resumePromptDismissed = true
        }
    }
    LaunchedEffect(jumpDialogVisible) {
        if (jumpDialogVisible) resumePromptDismissed = true
    }
    LaunchedEffect(
        lifecycleOwner,
        loadedThread?.id,
        engagementState.trackingEnabled,
        engagementState.engaged,
        restoredFloor,
        resumePromptActive,
    ) {
        if (
            loadedThread == null ||
            !engagementState.trackingEnabled ||
            engagementState.engaged ||
            !restoredFloor ||
            resumePromptActive
        ) {
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(THREAD_READ_ENGAGEMENT_DWELL_MS)
            engagementState = engagementState.onDwellElapsed()
        }
    }
    LaunchedEffect(
        listState,
        loadedContent != null,
        engagementState.trackingEnabled,
        engagementState.engaged,
        restoredFloor,
        readScrollThresholdPx,
    ) {
        if (
            loadedContent == null ||
            !engagementState.trackingEnabled ||
            engagementState.engaged ||
            !restoredFloor
        ) {
            return@LaunchedEffect
        }
        var scrollBaseline: ListScrollPosition? = null
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }.collect { (scrolling, index, offset) ->
            if (!scrolling) return@collect
            val current = ListScrollPosition(index, offset)
            val baseline = scrollBaseline ?: current.also { scrollBaseline = it }
            if (hasThreadScrollEngagement(baseline, current, readScrollThresholdPx)) {
                resumePromptDismissed = true
                engagementState = engagementState.onUserScrollEngaged()
            }
        }
    }
    LaunchedEffect(
        listState,
        loadedContent,
        restoredFloor,
        resumePromptActive,
        isForeground,
        engagementState.trackingEnabled,
        engagementState.engaged,
        engagementState.allowProgressDowngrade,
        engagementState.writeEpoch,
    ) {
        val content = loadedContent ?: return@LaunchedEffect
        if (!restoredFloor) return@LaunchedEffect
        val expectedEpoch = engagementState.writeEpoch
        snapshotFlow {
            val visiblePostIds = visibleThreadPostIds(listState)
            if (visiblePostIds.isEmpty()) return@snapshotFlow null
            var found = false
            var highestFloor = Int.MIN_VALUE
            for (post in content.posts) {
                if (post.id in visiblePostIds) {
                    highestFloor = maxOf(highestFloor, post.number)
                    found = true
                }
            }
            if (found) highestFloor else null
        }
            .distinctUntilChanged()
            .collectLatest { floor ->
                val thread = loadedThread ?: return@collectLatest
                floor ?: return@collectLatest
                lastVisibleFloor = floor
                val existingFloor = historyDatabase.entries.value[threadId]?.lastReadFloor
                if (
                    !engagementState.canCommitFloor(
                        floor = floor,
                        expectedEpoch = expectedEpoch,
                        isForeground = isForeground,
                        existingLastReadFloor = existingFloor,
                        restoredFloor = restoredFloor,
                        resumePromptActive = resumePromptActive,
                    )
                ) {
                    return@collectLatest
                }
                if (engagementState.lastCommittedFloor != null) {
                    delay(READING_HISTORY_RECORD_DEBOUNCE_MS)
                }
                val stillForeground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                val latestExistingFloor = historyDatabase.entries.value[threadId]?.lastReadFloor
                if (
                    engagementState.canCommitFloor(
                        floor = floor,
                        expectedEpoch = expectedEpoch,
                        isForeground = stillForeground,
                        existingLastReadFloor = latestExistingFloor,
                        restoredFloor = restoredFloor,
                        resumePromptActive = resumePromptActive,
                    )
                ) {
                    historyDatabase.record(thread, floor)
                    engagementState = engagementState.markCommitted(floor)
                }
            }
    }
    val showVisualReplyEditor = authActionsEnabled && replyEditorVisible
    if (!showVisualReplyEditor) ScreenScaffold(
        modifier = with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState(threadSharedContentKey(threadId)),
                animatedVisibilityScope
            )
        },
        title = loadedThread?.subject.takeIf { showThreadTitle }.orEmpty(),
        onBack = onBack,
        onRefresh = if (offlineOnly) {
            null
        } else {
            { viewModel.refresh(); pageNumber = 1; reload++ }
        },
        isRefreshing = !offlineOnly && viewModel.isRefreshing,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        actions = {
            loadedContent?.let { content ->
                val progress = resolveThreadProgressDisplay(
                    currentDisplayPage = currentDisplayPage,
                    totalPages = content.page.pagination.totalPages.coerceAtLeast(1),
                    currentFloor = lastVisibleFloor,
                    maxFloor = maxFloor,
                )
                if (progress != null) {
                    Surface(
                        onClick = { jumpDialogVisible = true },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (progress.isPageMode) R.string.thread_page_indicator
                                    else R.string.thread_floor_indicator,
                                    progress.current,
                                    progress.total,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Icon(
                                Icons.Rounded.UnfoldMore,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            loadedThread?.let { thread ->
                if (offlineOnly) {
                    Icon(
                        Icons.Rounded.OfflinePin,
                        contentDescription = stringResource(R.string.reader_offline),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                } else {
                    when (downloadStatus?.phase) {
                        null,
                        ThreadDownloadPhase.FAILED,
                        -> IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    try {
                                        val queued = if (
                                            downloadStatus?.phase == ThreadDownloadPhase.FAILED
                                        ) {
                                            downloadRepository.retry(downloadKey)
                                        } else {
                                            false
                                        }
                                        if (!queued) {
                                            downloadRepository.enqueue(
                                                ThreadDownloadRequest.create(thread),
                                            )
                                        }
                                        Toast.makeText(
                                            context,
                                            downloadStartedMessage,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (_: Exception) {
                                        Toast.makeText(
                                            context,
                                            downloadFailedMessage,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = stringResource(
                                    if (downloadStatus?.phase == ThreadDownloadPhase.FAILED) {
                                        R.string.thread_download_retry
                                    } else {
                                        R.string.thread_download_thread
                                    },
                                ),
                            )
                        }

                        ThreadDownloadPhase.QUEUED,
                        ThreadDownloadPhase.FETCHING_PAGES,
                        ThreadDownloadPhase.DOWNLOADING_IMAGES,
                        -> {
                            val progress = downloadStatus.progress
                            val description = if (
                                downloadStatus.phase == ThreadDownloadPhase.FETCHING_PAGES
                            ) {
                                stringResource(
                                    R.string.thread_download_pages_progress,
                                    progress.completedPages,
                                    progress.totalPages,
                                )
                            } else {
                                stringResource(
                                    R.string.thread_download_images_progress,
                                    progress.completedImages,
                                    progress.totalImages,
                                )
                            }
                            IconButton(
                                onClick = {},
                                enabled = false,
                                modifier = Modifier.semantics {
                                    contentDescription = description
                                },
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        }

                        ThreadDownloadPhase.COMPLETED -> IconButton(
                            onClick = {},
                            enabled = false,
                        ) {
                            Icon(
                                Icons.Rounded.DownloadDone,
                                contentDescription = stringResource(R.string.thread_downloaded),
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        if (isRead) {
                            trackReadingProgress = false
                            engagementState = engagementState.onManualMarkUnread()
                            historyDatabase.remove(threadId)
                            Toast.makeText(context, markedUnreadMessage, Toast.LENGTH_SHORT).show()
                        } else {
                            trackReadingProgress = true
                            engagementState = engagementState.onManualMarkRead(lastVisibleFloor)
                            historyDatabase.record(thread, lastVisibleFloor)
                            Toast.makeText(context, markedReadMessage, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (isRead) Icons.Rounded.RemoveDone else Icons.Rounded.DoneAll,
                        contentDescription = stringResource(
                            if (isRead) R.string.thread_mark_unread else R.string.thread_mark_read,
                        ),
                    )
                }
            }
            ThreadExternalLinkMenuButton(
                url = threadWebUrl(
                    threadId = threadId,
                    page = currentDisplayPage,
                    webUrl = loadedThread?.webUrl,
                ),
                shareTitle = loadedThread?.subject,
            )
        },
        floatingActionButton = {
            loadedContent?.takeIf { authActionsEnabled }?.let {
                ThreadReplyButton(
                    expanded = fabExpanded,
                    onClick = {
                        markReadEngaged()
                        if (replyDraft.text.isBlank() && replyDraft.previews.isEmpty()) {
                            replyQuotePostId = 0
                            replyQuotePostNumber = 0
                            replyQuoteAuthorName = ""
                            replyQuoteIsOriginalPost = false
                        }
                        replyEditorVisible = true
                    },
                )
            }
        },
    ) { padding ->
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.fillMaxSize()) {
            LoadContent(
                state,
                padding,
                onRetry = if (offlineOnly) null else ({ viewModel.refresh(); reload++ }),
                failureMessage = if (offlineOnly) offlineUnavailableMessage else "",
                loading = { ThreadLoadingSkeleton(animate = entranceFinished) },
            ) { content ->
                val page = content.page
                if (!offlineOnly) {
                    AutoLoadNextPage(
                        listState = listState,
                        hasNextPage = page.pagination.hasNextPage && !content.isLoadingMore,
                        onLoadMore = { pageNumber = page.pagination.page + 1 },
                    )
                }
                LazyColumn(
                state = listState,
                modifier = Modifier.nestedScroll(replyFabScrollState.nestedScrollConnection),
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = navBarBottom + if (authActionsEnabled) 88.dp else 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                item {
                    ThreadHero(
                        page = page,
                        canJump = page.pagination.totalPages > 1 || content.posts.size > 5,
                        isFavorited = isFavorited,
                        favoriteBusy = favoriteBusy,
                        originalPosterOnly = originalPosterOnly,
                        offlineOnly = offlineOnly,
                        showFavoriteAction = authActionsEnabled,
                        typography = threadTypography,
                        onForum = { onForum(page.thread.forumId) },
                        onJump = { jumpDialogVisible = true },
                        onAuthorClick = { author -> if ((author.id ?: 0) > 0) inspectedAuthor = author },
                        onFavorite = {
                            if (!favoriteBusy) {
                                markReadEngaged()
                                favoriteBusy = true
                                coroutineScope.launch {
                                    val wasFavorited = isFavorited
                                    val currentFavoriteId = favoriteId
                                    val result = if (wasFavorited) {
                                        load {
                                            val id = currentFavoriteId
                                                ?: api.favorites.getFavoriteThreads()
                                                    .firstOrNull { it.threadId == threadId }
                                                    ?.favoriteId
                                                ?: error(favoriteMissingErrorMessage)
                                            api.favorites.removeThread(id)
                                        }
                                    } else {
                                        load { api.favorites.addThread(threadId) }
                                    }
                                    when (result) {
                                        is LoadState.Ready -> {
                                            isFavorited = !wasFavorited
                                            if (wasFavorited) favoriteId = null
                                            Toast.makeText(
                                                context,
                                                if (wasFavorited) unfavoritedMessage else favoritedMessage,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }

                                        is LoadState.Failed -> Toast.makeText(
                                            context,
                                            result.message,
                                            Toast.LENGTH_SHORT,
                                        ).show()

                                        LoadState.Loading -> Unit
                                    }
                                    favoriteBusy = false
                                }
                            }
                        },
                        onOriginalPosterOnlyChange = { selected ->
                            originalPosterOnly = selected
                            pageNumber = 1
                            targetFloor = 0
                            targetPostId = 0
                            restoredFloor = true
                        },
                    )
                }
                page.poll?.let { poll ->
                    item(key = "poll", contentType = "poll") {
                        val displayedPoll = remember(poll, authActionsEnabled) {
                            if (authActionsEnabled || !poll.canVote) poll else poll.copy(canVote = false)
                        }
                        PollCard(
                            poll = displayedPoll,
                            submitting = pollSubmitting,
                            typography = threadTypography,
                            modifier = Modifier.padding(horizontal = PocketSpacing.screen, vertical = 6.dp),
                            onVote = { optionIds ->
                                if (!pollSubmitting) {
                                    markReadEngaged()
                                    pollSubmitting = true
                                    coroutineScope.launch {
                                        when (
                                            val result = load {
                                                api.posts.voteInPoll(
                                                    VoteInPollInput(
                                                        forumId = page.thread.forumId,
                                                        optionIds = optionIds.sorted(),
                                                        threadId = threadId,
                                                    ),
                                                )
                                            }
                                        ) {
                                            is LoadState.Ready -> {
                                                Toast.makeText(
                                                    context,
                                                    pollSubmittedMessage,
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                pollSubmitting = false
                                                viewModel.refresh()
                                                pageNumber = 1
                                                reload++
                                            }

                                            is LoadState.Failed -> {
                                                Toast.makeText(
                                                    context,
                                                    result.message,
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                pollSubmitting = false
                                            }

                                            LoadState.Loading -> pollSubmitting = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                items(content.posts, key = { it.id }, contentType = { "post" }) { post ->
                    fun openPostReader(mode: ReaderMode? = null, initialImageUrl: String? = null) {
                        val postPage = ((post.position - 1) / page.pagination.pageSize.coerceAtLeast(1)) + 1
                        onReader(
                            ReaderContent(
                                thread = page.thread,
                                post = post,
                                localImageUrls = localDownload?.localImageUris.orEmpty(),
                                source = if (offlineOnly) {
                                    ReaderContentSource.DOWNLOAD
                                } else {
                                    ReaderContentSource.NETWORK
                                },
                                initialMode = mode,
                                initialImageUrl = initialImageUrl,
                            ),
                            postPage.coerceAtLeast(1),
                        )
                    }
                    val canEditPost = authActionsEnabled &&
                        currentSessionUid != null &&
                        post.author.id == currentSessionUid &&
                        !page.thread.isClosed
                    PostCard(
                        post = post,
                        threadAuthorId = page.thread.author.id,
                        typography = threadTypography,
                        highlighted = post.id == highlightedPostId,
                        onForum = onForum,
                        onAuthorClick = { author -> if ((author.id ?: 0) > 0) inspectedAuthor = author },
                        onRatings = { onRatings(post.threadId, post.id) },
                        networkActionsEnabled = authActionsEnabled,
                        showEdit = canEditPost,
                        editEnabled = canEditPost &&
                            !editPostLoading &&
                            !editPostSubmitting,
                        onEdit = {
                            markReadEngaged()
                            if (editPostLoading) return@PostCard
                            editPostLoading = true
                            coroutineScope.launch {
                                val loadedForm = load {
                                    api.posts.getEditablePostForm(
                                        forumId = page.thread.forumId,
                                        threadId = threadId,
                                        postId = post.id,
                                        isOriginalPost = post.isOriginalPost,
                                    )
                                }
                                editPostLoading = false
                                when (loadedForm) {
                                    is LoadState.Ready -> {
                                        if (authActionsEnabled) {
                                            replyEditorVisible = false
                                            editPostForm = loadedForm.value
                                            editPostSubject = loadedForm.value.subject
                                            editPostDraft = VisualReplyDraft(initialText = loadedForm.value.message)
                                        }
                                    }
                                    is LoadState.Failed -> {
                                        Toast.makeText(context, loadedForm.message, Toast.LENGTH_LONG).show()
                                    }
                                    LoadState.Loading -> Unit
                                }
                            }
                        },
                        replyEnabled = authActionsEnabled &&
                            !page.thread.isClosed &&
                            !replySubmitting,
                        onQuoteReply = {
                            markReadEngaged()
                            replyQuotePostId = post.id
                            replyQuotePostNumber = post.number
                            replyQuoteAuthorName = post.author.name
                            replyQuoteIsOriginalPost = post.isOriginalPost
                            replyEditorVisible = true
                        },
                        commentEnabled = authActionsEnabled &&
                            page.canComment &&
                            !page.thread.isClosed &&
                            !commentSubmitting,
                        onComment = {
                            markReadEngaged()
                            commentTargetPostId = post.id
                            commentTargetPostNumber = post.number
                            commentTargetAuthorName = post.author.name
                            commentTargetIsOriginalPost = post.isOriginalPost
                        },
                        onRate = {
                            markReadEngaged()
                            viewModel.openPostRating(post)
                        },
                        onReader = { openPostReader() },
                        onImageClick = { clickedUrl ->
                            openPostReader(mode = ReaderMode.IMAGES, initialImageUrl = clickedUrl)
                        },
                        onThread = { target ->
                            if (target.id == threadId) {
                                originalPosterOnly = false
                                if (target.postId != null) {
                                    targetFloor = 0
                                    targetPostId = target.postId
                                    highlightNextJump = true
                                    restoredFloor = false
                                    val nextPage = target.page?.coerceAtLeast(1) ?: 1
                                    if (nextPage != pageNumber) {
                                        viewModel.preparePageJump()
                                        pageNumber = nextPage
                                    }
                                } else {
                                    targetFloor = 0
                                    targetPostId = 0
                                    highlightNextJump = false
                                    restoredFloor = true
                                    coroutineScope.launch { listState.animateScrollToItem(0) }
                                }
                            } else {
                                onThread(target)
                            }
                        },
                        localImageUrls = localDownload?.localImageUris.orEmpty(),
                        allowRemoteImages = !offlineOnly,
                    )
                }
                item {
                    ListFooter(
                        hasNextPage = !offlineOnly && page.pagination.hasNextPage,
                        isLoadingMore = content.isLoadingMore,
                        onLoadMore = {
                            if (!offlineOnly) pageNumber = page.pagination.page + 1
                        },
                    )
                }
            }
            }
            val reducedMotion = rememberReducedMotion()
            AnimatedVisibility(
                visible = loadedContent != null && resumePromptActive,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 16.dp, bottom = navBarBottom + 16.dp),
                enter = if (reducedMotion) {
                    fadeIn(PocketMotion.enterTween())
                } else {
                    fadeIn(PocketMotion.enterTween()) + slideInVertically(PocketMotion.offsetEnterTween()) { it / 2 }
                },
                exit = if (reducedMotion) {
                    fadeOut(PocketMotion.exitTween())
                } else {
                    fadeOut(PocketMotion.exitTween()) + slideOutVertically(PocketMotion.offsetExitTween()) { it / 2 }
                },
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.thread_resume_banner_message, resumeCandidateFloor),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(
                            onClick = {
                                val content = loadedContent ?: return@TextButton
                                val pagination = content.page.pagination
                                val totalPages = pagination.totalPages.coerceAtLeast(1)
                                resumePromptDismissed = true
                                markReadEngaged()
                                targetPostId = 0
                                targetFloor = resumeCandidateFloor
                                highlightNextJump = true
                                restoredFloor = false
                                val expectedPage = targetPageForFloor(
                                    floor = resumeCandidateFloor,
                                    pageSize = pagination.pageSize,
                                    totalPages = totalPages,
                                )
                                if (!offlineOnly &&
                                    content.posts.none { it.number == resumeCandidateFloor } &&
                                    expectedPage != pagination.page &&
                                    expectedPage == pageNumber
                                ) {
                                    viewModel.preparePageJump()
                                    reload++
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.thread_jump_to_last_read),
                                color = MaterialTheme.colorScheme.inversePrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
    if (jumpDialogVisible && loadedContent != null) {
        val pagination = loadedContent.page.pagination
        val totalPages = pagination.totalPages.coerceAtLeast(1)
        ThreadJumpDialog(
            currentPage = currentDisplayPage,
            totalPages = totalPages,
            currentFloor = lastVisibleFloor.coerceIn(1, maxFloor),
            maxFloor = maxFloor,
            allowPageJump = !offlineOnly && totalPages > 1,
            onDismiss = { jumpDialogVisible = false },
            onJumpToPage = { targetPage ->
                jumpDialogVisible = false
                markReadEngaged()
                val headerCount = 1 + if (loadedContent.page.poll == null) 0 else 1
                val pageSize = pagination.pageSize.coerceAtLeast(1)
                val loadedPostIndex = loadedContent.posts.indexOfFirst {
                    (((it.position - 1).coerceAtLeast(0) / pageSize) + 1) == targetPage
                }
                if (loadedPostIndex >= 0) {
                    coroutineScope.launch {
                        listState.scrollToItem(if (targetPage == 1) 0 else headerCount + loadedPostIndex)
                    }
                } else {
                    targetFloor = 0
                    targetPostId = 0
                    restoredFloor = true
                    viewModel.preparePageJump()
                    if (pageNumber == targetPage) reload++ else pageNumber = targetPage
                    coroutineScope.launch { listState.scrollToItem(0) }
                }
            },
            onJumpToFloor = { chosenFloor ->
                jumpDialogVisible = false
                markReadEngaged()
                targetPostId = 0
                targetFloor = chosenFloor
                highlightNextJump = true
                restoredFloor = false
                val expectedPage = targetPageForFloor(
                    floor = chosenFloor,
                    pageSize = pagination.pageSize,
                    totalPages = totalPages,
                )
                if (!offlineOnly &&
                    loadedContent.posts.none { it.number == chosenFloor } &&
                    expectedPage != pagination.page &&
                    expectedPage == pageNumber
                ) {
                    viewModel.preparePageJump()
                    reload++
                }
            },
        )
    }
    inspectedAuthor?.let { author ->
        UserProfileBottomSheet(
            author = author,
            offlineOnly = offlineOnly,
            onDismiss = { inspectedAuthor = null },
            onOpenFullProfile = onUserProfile,
        )
    }
    if (showVisualReplyEditor) {
        val quoteBannerText = if (replyQuotePostId > 0) {
            if (replyQuoteIsOriginalPost) {
                stringResource(R.string.thread_reply_quote_banner_original, replyQuoteAuthorName)
            } else {
                stringResource(R.string.thread_reply_quote_banner, replyQuotePostNumber, replyQuoteAuthorName)
            }
        } else {
            null
        }
        VisualReplyEditor(
            posts = api.posts,
            threadId = threadId,
            forumId = loadedThread?.forumId ?: 0,
            subject = loadedThread?.subject.orEmpty(),
            draft = replyDraft,
            submitting = replySubmitting,
            threadClosed = loadedThread?.isClosed == true,
            quoteBanner = quoteBannerText,
            onClearQuote = {
                replyQuotePostId = 0
                replyQuotePostNumber = 0
                replyQuoteAuthorName = ""
                replyQuoteIsOriginalPost = false
            },
            onDismiss = {
                currentSessionUid?.let { uid ->
                    draftStore.saveReplyDraft(
                        uid = uid,
                        threadId = threadId,
                        draft = PersistedReplyDraft(
                            text = replyDraft.text,
                            previews = replyDraft.previews,
                            quotePostId = replyQuotePostId,
                            quotePostNumber = replyQuotePostNumber,
                            quoteAuthorName = replyQuoteAuthorName,
                            quoteIsOriginalPost = replyQuoteIsOriginalPost,
                        ),
                    )
                }
                replyEditorVisible = false
            },
            onSubmit = { text, attachmentIds ->
                val content = loadedContent
                val message = text.trim()
                if (
                    content != null && canSubmitThreadReply(
                        draft = message,
                        submitting = replySubmitting,
                        threadClosed = content.page.thread.isClosed,
                    )
                ) {
                    replySubmitting = true
                    val submittedQuotePostId = replyQuotePostId.takeIf { it > 0 }
                    coroutineScope.launch {
                        val result = load {
                            api.posts.replyToThread(
                                ReplyToThreadInput(
                                    forumId = content.page.thread.forumId,
                                    threadId = threadId,
                                    message = message,
                                    attachmentIds = attachmentIds,
                                    quotePostId = submittedQuotePostId,
                                ),
                            )
                        }
                        when (result) {
                            is LoadState.Ready -> {
                                replyDraft.clear()
                                currentSessionUid?.let { uid -> draftStore.clearReplyDraft(uid, threadId) }
                                replyQuotePostId = 0
                                replyQuotePostNumber = 0
                                replyQuoteAuthorName = ""
                                replyQuoteIsOriginalPost = false
                                replyEditorVisible = false
                                originalPosterOnly = false
                                targetFloor = 0
                                if (result.value.pendingModeration) {
                                    targetPostId = 0
                                    restoredFloor = true
                                } else {
                                    targetPostId = result.value.postId
                                    restoredFloor = false
                                    pageNumber = pageForNewReply(
                                        totalPosts = content.page.pagination.totalPosts,
                                        pageSize = content.page.pagination.pageSize,
                                    )
                                }
                                viewModel.invalidate()
                                reload++
                                Toast.makeText(
                                    context,
                                    if (result.value.pendingModeration) {
                                        replyPendingModerationMessage
                                    } else {
                                        replySubmittedMessage
                                    },
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }

                            is LoadState.Failed -> Toast.makeText(
                                context,
                                result.message,
                                Toast.LENGTH_LONG,
                            ).show()

                            LoadState.Loading -> Unit
                        }
                        replySubmitting = false
                    }
                }
            },
        )
    }
    val editingForm = editPostForm
    if (authActionsEnabled && editingForm != null) {
        val editSubjectValid = !editingForm.isOriginalPost || editPostSubject.trim().isNotEmpty()
        VisualReplyEditor(
            posts = api.posts,
            threadId = threadId,
            forumId = editingForm.forumId,
            subject = stringResource(R.string.thread_edit_title),
            draft = editPostDraft,
            submitting = editPostSubmitting,
            threadClosed = false,
            submitEnabledExtra = editSubjectValid,
            headerContent = if (editingForm.isOriginalPost) {
                {
                    OutlinedTextField(
                        value = editPostSubject,
                        onValueChange = { if (it.length <= 80) editPostSubject = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        label = { Text(stringResource(R.string.forum_new_thread_subject_label)) },
                        singleLine = true,
                        enabled = !editPostSubmitting,
                    )
                }
            } else {
                null
            },
            onDismiss = { if (!editPostSubmitting) editPostForm = null },
            onSubmit = { text, attachmentIds ->
                val message = text.trim()
                val subject = editPostSubject.trim()
                if (!editPostSubmitting && editSubjectValid && message.isNotEmpty()) {
                    editPostSubmitting = true
                    coroutineScope.launch {
                        val result = load {
                            api.posts.editPost(
                                EditPostInput(
                                    forumId = editingForm.forumId,
                                    threadId = threadId,
                                    postId = editingForm.postId,
                                    formHash = editingForm.formHash,
                                    postTime = editingForm.postTime,
                                    isOriginalPost = editingForm.isOriginalPost,
                                    subject = subject,
                                    message = message,
                                    typeId = editingForm.typeId,
                                    attachmentIds = attachmentIds,
                                ),
                            )
                        }
                        when (result) {
                            is LoadState.Ready -> {
                                editPostForm = null
                                viewModel.invalidate()
                                reload++
                                Toast.makeText(
                                    context,
                                    editSubmittedMessage,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            is LoadState.Failed -> {
                                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                            }
                            LoadState.Loading -> Unit
                        }
                        editPostSubmitting = false
                    }
                }
            },
        )
    }
    if (authActionsEnabled && commentTargetPostId > 0) {
        ReplyComposerSheet(
            title = stringResource(R.string.thread_comment_title),
            target = if (commentTargetIsOriginalPost) {
                stringResource(R.string.thread_comment_target_original, commentTargetAuthorName)
            } else {
                stringResource(
                    R.string.thread_comment_target_floor,
                    commentTargetAuthorName,
                    commentTargetPostNumber,
                )
            },
            hint = stringResource(R.string.thread_comment_hint),
            submitLabel = stringResource(R.string.thread_comment_submit),
            submittingLabel = stringResource(R.string.thread_comment_submitting),
            draft = commentDrafts[commentTargetPostId],
            submitting = commentSubmitting,
            threadClosed = loadedThread?.isClosed == true,
            maxLength = POST_COMMENT_MAX_LENGTH,
            onDraftChange = { proposed -> commentDrafts.update(commentTargetPostId, proposed) },
            onDismiss = {
                if (!commentSubmitting) {
                    commentTargetPostId = 0
                    commentTargetPostNumber = 0
                    commentTargetAuthorName = ""
                    commentTargetIsOriginalPost = false
                }
            },
            onSubmit = {
                val draft = commentDrafts[commentTargetPostId]
                if (canSubmitThreadReply(draft, commentSubmitting, loadedThread?.isClosed == true)) {
                    val message = draft.trim()
                    val forumId = loadedThread?.forumId
                    if (forumId != null) {
                        val postId = commentTargetPostId
                        commentSubmitting = true
                        coroutineScope.launch {
                            val result = load {
                                api.posts.commentOnPost(
                                    CommentOnPostInput(
                                        forumId = forumId,
                                        threadId = threadId,
                                        postId = postId,
                                        message = message,
                                    ),
                                )
                            }
                            when (result) {
                                is LoadState.Ready -> {
                                    commentTargetPostId = 0
                                    commentTargetPostNumber = 0
                                    commentTargetAuthorName = ""
                                    commentTargetIsOriginalPost = false
                                    commentDrafts.clear(postId)
                                    val refreshed = load {
                                        api.posts.getPostComments(threadId, postId)
                                    }
                                    val refreshSucceeded =
                                        refreshed is LoadState.Ready &&
                                            viewModel.updatePostComments(
                                                postId,
                                                refreshed.value,
                                            )
                                    Toast.makeText(
                                        context,
                                        if (refreshSucceeded) {
                                            commentSubmittedMessage
                                        } else {
                                            commentSubmittedRefreshFailedMessage
                                        },
                                        if (refreshSucceeded) Toast.LENGTH_SHORT
                                        else Toast.LENGTH_LONG,
                                    ).show()
                                }

                                is LoadState.Failed -> Toast.makeText(
                                    context,
                                    result.message,
                                    Toast.LENGTH_LONG,
                                ).show()

                                LoadState.Loading -> Unit
                            }
                            commentSubmitting = false
                        }
                    }
                }
            },
        )
    }
    viewModel.postRatingDialogState?.takeIf { authActionsEnabled }?.let { ratingState ->
        PostRatingDialog(
            authorName = ratingState.target.authorName,
            formState = ratingState.formState,
            isOriginalPost = ratingState.target.isOriginalPost,
            postNumber = ratingState.target.postNumber,
            reason = ratingState.reason,
            scores = ratingState.scores,
            sendReasonPm = ratingState.sendReasonPm,
            submitting = ratingState.submitting,
            onScoreChange = viewModel::updatePostRatingScore,
            onReasonChange = viewModel::updatePostRatingReason,
            onSendReasonPmChange = viewModel::updatePostRatingSendReasonPm,
            onRetry = viewModel::retryPostRatingForm,
            onDismiss = viewModel::dismissPostRating,
            onSubmit = viewModel::submitPostRating,
        )
    }
}

internal data class ThreadProgressDisplay(
    val current: Int,
    val total: Int,
    val isPageMode: Boolean,
)

internal fun resolveThreadProgressDisplay(
    currentDisplayPage: Int,
    totalPages: Int,
    currentFloor: Int,
    maxFloor: Int,
): ThreadProgressDisplay? = when {
    totalPages > 1 -> ThreadProgressDisplay(
        current = currentDisplayPage.coerceIn(1, totalPages),
        total = totalPages,
        isPageMode = true,
    )
    maxFloor > 1 -> ThreadProgressDisplay(
        current = currentFloor.coerceIn(1, maxFloor),
        total = maxFloor,
        isPageMode = false,
    )
    else -> null
}

internal fun nonImagePostAttachments(
    attachments: List<YamiboPostAttachment>,
): List<YamiboPostAttachment> = attachments.filter { !it.isImage && it.url.isNotBlank() }

private fun maxFloorOf(content: ThreadContent): Int = maxOf(
    content.page.thread.replyCount + 1,
    content.page.pagination.totalPosts,
    content.posts.maxOfOrNull { it.number } ?: 1,
)

private fun visibleThreadPostIds(listState: LazyListState): IntSet {
    val visibleItems = listState.layoutInfo.visibleItemsInfo
    val postIds = MutableIntSet(visibleItems.size)
    for (item in visibleItems) {
        val postId = item.key as? Int ?: continue
        postIds.add(postId)
    }
    return postIds
}

private val REPLY_FAB_TOP_EXPAND_THRESHOLD = 24.dp
private val REPLY_FAB_EXPAND_SCROLL_UP_THRESHOLD = 120.dp
private val REPLY_FAB_COLLAPSE_SCROLL_DOWN_THRESHOLD = 16.dp

private data class ReplyFabScrollState(
    val expanded: Boolean,
    val nestedScrollConnection: NestedScrollConnection,
)

internal data class FabScrollExpansionState(
    val expanded: Boolean = true,
    val accumulatedScrollUpPx: Float = 0f,
    val accumulatedScrollDownPx: Float = 0f,
)

internal fun updateFabScrollExpansion(
    state: FabScrollExpansionState,
    consumedDeltaY: Float,
    atTop: Boolean,
    expandScrollUpThresholdPx: Float,
    collapseScrollDownThresholdPx: Float,
): FabScrollExpansionState = when {
    atTop -> FabScrollExpansionState(expanded = true)
    consumedDeltaY < 0f -> {
        val down = state.accumulatedScrollDownPx + (-consumedDeltaY)
        if (state.expanded && down >= collapseScrollDownThresholdPx) {
            FabScrollExpansionState(expanded = false)
        } else {
            state.copy(
                accumulatedScrollUpPx = 0f,
                accumulatedScrollDownPx = if (state.expanded) down else 0f,
            )
        }
    }
    consumedDeltaY > 0f -> {
        val up = state.accumulatedScrollUpPx + consumedDeltaY
        if (!state.expanded && up >= expandScrollUpThresholdPx) {
            FabScrollExpansionState(expanded = true)
        } else {
            state.copy(
                accumulatedScrollUpPx = if (!state.expanded) up else 0f,
                accumulatedScrollDownPx = 0f,
            )
        }
    }
    else -> state
}

@Composable
private fun rememberReplyFabScrollState(listState: LazyListState): ReplyFabScrollState {
    val density = LocalDensity.current
    val topExpandThresholdPx = with(density) { REPLY_FAB_TOP_EXPAND_THRESHOLD.toPx() }
    val expandScrollUpThresholdPx = with(density) { REPLY_FAB_EXPAND_SCROLL_UP_THRESHOLD.toPx() }
    val collapseScrollDownThresholdPx = with(density) { REPLY_FAB_COLLAPSE_SCROLL_DOWN_THRESHOLD.toPx() }
    var scrollState by remember(listState) { mutableStateOf(FabScrollExpansionState()) }

    LaunchedEffect(listState, topExpandThresholdPx) {
        snapshotFlow {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset < topExpandThresholdPx
        }.collect { atTop ->
            if (atTop) {
                scrollState = FabScrollExpansionState(expanded = true)
            }
        }
    }

    val nestedScrollConnection = remember(
        listState,
        topExpandThresholdPx,
        expandScrollUpThresholdPx,
        collapseScrollDownThresholdPx,
    ) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    val atTop = listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset < topExpandThresholdPx
                    scrollState = updateFabScrollExpansion(
                        state = scrollState,
                        consumedDeltaY = consumed.y,
                        atTop = atTop,
                        expandScrollUpThresholdPx = expandScrollUpThresholdPx,
                        collapseScrollDownThresholdPx = collapseScrollDownThresholdPx,
                    )
                }
                return Offset.Zero
            }
        }
    }

    val expanded by remember(listState) {
        derivedStateOf(structuralEqualityPolicy()) { scrollState.expanded }
    }
    return remember(expanded, nestedScrollConnection) {
        ReplyFabScrollState(expanded, nestedScrollConnection)
    }
}

internal fun shouldShowThreadTitle(firstVisibleItemIndex: Int): Boolean =
    firstVisibleItemIndex > 0

internal fun shouldShowAuthenticatedThreadActions(
    offlineOnly: Boolean,
    isAuthenticated: Boolean,
): Boolean = !offlineOnly && isAuthenticated

internal fun shouldShowRatingsSummary(ratingCount: Int): Boolean =
    ratingCount > 0

internal fun shouldShowOriginalPosterBadge(post: YamiboPost, threadAuthorId: Int?): Boolean =
    !post.isOriginalPost && threadAuthorId != null && post.author.id == threadAuthorId

internal fun targetPageForFloor(floor: Int, pageSize: Int, totalPages: Int): Int =
    (((floor.coerceAtLeast(1) - 1) / pageSize.coerceAtLeast(1)) + 1)
        .coerceIn(1, totalPages.coerceAtLeast(1))

internal fun resolveFloorScrollIndex(posts: List<YamiboPost>, targetFloor: Int): Int? =
    posts.indexOfFirst { it.number == targetFloor }.takeIf { it >= 0 }
        ?: posts.indexOfFirst { it.number >= targetFloor }.takeIf { it >= 0 }
        ?: posts.lastIndex.takeIf { it >= 0 }

internal fun parseJumpTarget(input: String, maxAllowed: Int): Int? =
    if (maxAllowed < 1) null else input.trim().toIntOrNull()?.takeIf { it in 1..maxAllowed }

private enum class ThreadJumpMode { PAGE, FLOOR }

@Composable
private fun ThreadJumpDialog(
    currentPage: Int,
    totalPages: Int,
    currentFloor: Int,
    maxFloor: Int,
    allowPageJump: Boolean,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onJumpToFloor: (Int) -> Unit,
) {
    var mode by remember(allowPageJump) {
        mutableStateOf(if (allowPageJump) ThreadJumpMode.PAGE else ThreadJumpMode.FLOOR)
    }
    var input by remember(mode, currentPage, currentFloor) {
        mutableStateOf(
            (if (mode == ThreadJumpMode.PAGE) currentPage else currentFloor).toString(),
        )
    }
    val maxAllowed = if (mode == ThreadJumpMode.PAGE) totalPages.coerceAtLeast(1) else maxFloor.coerceAtLeast(1)
    val parsedTarget = parseJumpTarget(input, maxAllowed)
    val hasError = input.isNotBlank() && parsedTarget == null

    fun confirmJump() {
        val target = parsedTarget ?: return
        if (mode == ThreadJumpMode.PAGE) onJumpToPage(target) else onJumpToFloor(target)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.thread_jump_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (allowPageJump) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = mode == ThreadJumpMode.PAGE,
                            onClick = { mode = ThreadJumpMode.PAGE },
                            label = { Text(stringResource(R.string.thread_jump_mode_page)) },
                        )
                        FilterChip(
                            selected = mode == ThreadJumpMode.FLOOR,
                            onClick = { mode = ThreadJumpMode.FLOOR },
                            label = { Text(stringResource(R.string.thread_jump_mode_floor)) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (mode == ThreadJumpMode.PAGE) onJumpToPage(1) else onJumpToFloor(1)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            stringResource(
                                if (mode == ThreadJumpMode.PAGE) {
                                    R.string.thread_jump_first_page
                                } else {
                                    R.string.thread_jump_first_floor
                                },
                            ),
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (mode == ThreadJumpMode.PAGE) {
                                onJumpToPage(maxAllowed)
                            } else {
                                onJumpToFloor(maxAllowed)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            stringResource(
                                if (mode == ThreadJumpMode.PAGE) {
                                    R.string.thread_jump_last_page
                                } else {
                                    R.string.thread_jump_last_floor
                                },
                            ),
                        )
                    }
                }
                if (maxAllowed > 1) {
                    val sliderValue = (
                        parsedTarget
                            ?: if (mode == ThreadJumpMode.PAGE) currentPage else currentFloor
                        ).coerceIn(1, maxAllowed)
                    Slider(
                        value = sliderValue.toFloat(),
                        onValueChange = { value ->
                            input = value.roundToInt().coerceIn(1, maxAllowed).toString()
                        },
                        valueRange = 1f..maxAllowed.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { proposed ->
                        if (proposed.length <= 6 && proposed.all(Char::isDigit)) {
                            input = proposed
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            stringResource(
                                if (mode == ThreadJumpMode.PAGE) {
                                    R.string.thread_jump_page_label
                                } else {
                                    R.string.thread_jump_floor_label
                                },
                            ),
                        )
                    },
                    isError = hasError,
                    supportingText = {
                        Text(
                            when {
                                hasError && mode == ThreadJumpMode.PAGE -> stringResource(
                                    R.string.thread_jump_invalid_page,
                                    maxAllowed,
                                )
                                hasError -> stringResource(
                                    R.string.thread_jump_invalid_floor,
                                    maxAllowed,
                                )
                                mode == ThreadJumpMode.PAGE -> stringResource(
                                    R.string.thread_jump_page_range,
                                    maxAllowed,
                                    currentPage,
                                )
                                else -> stringResource(
                                    R.string.thread_jump_floor_range,
                                    maxAllowed,
                                )
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { confirmJump() }),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = ::confirmJump, enabled = parsedTarget != null) {
                Text(stringResource(R.string.thread_jump_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.thread_reply_cancel))
            }
        },
    )
}

internal fun postRatingScoreChoices(option: YamiboPostRatingOption): List<Int> {
    if (option.remainingToday <= 0) return emptyList()
    val minimum = maxOf(option.minScore, -option.remainingToday)
    val maximum = minOf(option.maxScore, option.remainingToday)
    if (minimum > maximum) return emptyList()
    return (minimum..maximum).filter { it != 0 }
}

internal fun adjacentPostRatingScore(
    option: YamiboPostRatingOption,
    current: Int,
    direction: Int,
): Int {
    require(direction == -1 || direction == 1) { "direction must be -1 or 1" }
    val choices = (postRatingScoreChoices(option) + 0).distinct().sorted()
    val currentIndex = choices.indexOf(current).takeIf { it >= 0 }
        ?: choices.indexOf(0)
    val nextIndex = (currentIndex + direction).coerceIn(0, choices.lastIndex)
    return choices[nextIndex]
}

internal fun canSubmitPostRating(
    form: YamiboPostRatingForm,
    scores: Map<Int, Int>,
): Boolean {
    val knownCreditIds = form.options.mapTo(mutableSetOf()) { it.creditId }
    if (scores.keys.any { it !in knownCreditIds }) return false
    val selectedScores = form.options.map { option ->
        option to (scores[option.creditId] ?: 0)
    }
    return selectedScores.any { (_, score) -> score != 0 } &&
        selectedScores.all { (option, score) ->
            score == 0 || score in postRatingScoreChoices(option)
        }
}

internal fun pageForNewReply(totalPosts: Int, pageSize: Int): Int {
    require(totalPosts >= 0) { "totalPosts must not be negative" }
    require(pageSize > 0) { "pageSize must be a positive integer" }
    return totalPosts / pageSize + 1
}

internal fun canSubmitThreadReply(
    draft: String,
    submitting: Boolean,
    threadClosed: Boolean,
): Boolean = draft.isNotBlank() && !submitting && !threadClosed

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostRatingDialog(
    authorName: String,
    formState: LoadState<YamiboPostRatingForm>,
    isOriginalPost: Boolean,
    postNumber: Int,
    reason: String,
    scores: Map<Int, Int>,
    sendReasonPm: Boolean,
    submitting: Boolean,
    onScoreChange: (Int, Int) -> Unit,
    onReasonChange: (String) -> Unit,
    onSendReasonPmChange: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text(stringResource(R.string.thread_rating_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (isOriginalPost) {
                        stringResource(R.string.thread_rating_target_original, authorName)
                    } else {
                        stringResource(
                            R.string.thread_rating_target_floor,
                            authorName,
                            postNumber,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (formState) {
                    LoadState.Loading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(stringResource(R.string.thread_rating_loading))
                    }

                    is LoadState.Failed -> Text(
                        formState.message,
                        color = MaterialTheme.colorScheme.error,
                    )

                    is LoadState.Ready -> {
                        formState.value.options.forEach { option ->
                            PostRatingOptionRow(
                                option = option,
                                score = scores[option.creditId] ?: 0,
                                enabled = !submitting,
                                onScoreChange = { onScoreChange(option.creditId, it) },
                            )
                        }
                        if (formState.value.reasonSuggestions.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                formState.value.reasonSuggestions.forEach { suggestion ->
                                    FilterChip(
                                        selected = reason == suggestion,
                                        onClick = { onReasonChange(suggestion) },
                                        enabled = !submitting,
                                        label = { Text(suggestion) },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = reason,
                            onValueChange = onReasonChange,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !submitting,
                            minLines = 2,
                            maxLines = 4,
                            placeholder = {
                                Text(stringResource(R.string.thread_rating_reason_hint))
                            },
                            supportingText = {
                                Text(
                                    stringResource(
                                        R.string.thread_rating_reason_character_count,
                                        postRatingReasonLength(reason),
                                        POST_RATING_REASON_MAX_LENGTH,
                                    ),
                                )
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) {}
                                .toggleable(
                                    value = sendReasonPm,
                                    enabled = !submitting &&
                                        !formState.value.sendReasonPmLocked,
                                    role = Role.Checkbox,
                                    onValueChange = onSendReasonPmChange,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = sendReasonPm,
                                onCheckedChange = null,
                                enabled = !submitting && !formState.value.sendReasonPmLocked,
                            )
                            Text(
                                stringResource(
                                    if (formState.value.sendReasonPmLocked) {
                                        R.string.thread_rating_notify_author_locked
                                    } else {
                                        R.string.thread_rating_notify_author
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (!canSubmitPostRating(formState.value, scores)) {
                            Text(
                                stringResource(
                                    if (
                                        formState.value.options.all {
                                            postRatingScoreChoices(it).isEmpty()
                                        }
                                    ) {
                                        R.string.thread_rating_no_remaining
                                    } else {
                                        R.string.thread_rating_select_score
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (formState) {
                LoadState.Loading -> TextButton(onClick = {}, enabled = false) {
                    Text(stringResource(R.string.thread_rating_loading_short))
                }

                is LoadState.Failed -> TextButton(
                    onClick = onRetry,
                    enabled = !submitting,
                ) {
                    Text(stringResource(R.string.thread_rating_retry))
                }

                is LoadState.Ready -> TextButton(
                    onClick = onSubmit,
                    enabled = canSubmitPostRating(formState.value, scores) && !submitting,
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        stringResource(
                            if (submitting) R.string.thread_rating_submitting
                            else R.string.thread_rating_submit,
                        ),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(stringResource(R.string.thread_rating_cancel))
            }
        },
    )
}

@Composable
private fun PostRatingOptionRow(
    option: YamiboPostRatingOption,
    score: Int,
    enabled: Boolean,
    onScoreChange: (Int) -> Unit,
) {
    val lowerScore = adjacentPostRatingScore(option, score, -1)
    val higherScore = adjacentPostRatingScore(option, score, 1)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(option.creditName, style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(
                R.string.thread_rating_credit_limits,
                option.minScore,
                option.maxScore,
                option.remainingToday,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedIconButton(
                onClick = { onScoreChange(lowerScore) },
                enabled = enabled && lowerScore != score,
            ) {
                Icon(
                    Icons.Rounded.Remove,
                    contentDescription = stringResource(
                        R.string.thread_rating_decrease,
                        option.creditName,
                    ),
                )
            }
            Text(
                text = if (score > 0) "+$score" else score.toString(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            OutlinedIconButton(
                onClick = { onScoreChange(higherScore) },
                enabled = enabled && higherScore != score,
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = stringResource(
                        R.string.thread_rating_increase,
                        option.creditName,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ThreadReplyButton(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        expanded = expanded,
        icon = {
            Icon(
                Icons.AutoMirrored.Rounded.Send,
                contentDescription = stringResource(R.string.thread_reply_action),
            )
        },
        text = { Text(stringResource(R.string.thread_reply_title)) },
    )
}

@Composable
internal fun ReaderSettingsSheet(
    preferences: ReaderPreferences,
    onChange: (ReaderPreferences) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.reader_settings), style = MaterialTheme.typography.titleLarge)
        ReaderSettingsControls(preferences = preferences, onChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSettingsControls(
    preferences: ReaderPreferences,
    onChange: (ReaderPreferences) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fontManager = remember(context) { ReaderFontManager.getInstance(context) }
    val fontStates by fontManager.states.collectAsState()
    val selectedFontState = fontStates[preferences.font]
    val baseColorScheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderSettingsSectionLabel(stringResource(R.string.reader_background))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReaderTone.entries.forEach { tone ->
                    val swatchColor = readerColorScheme(tone, baseColorScheme).background
                    FilterChip(
                        selected = preferences.tone == tone,
                        onClick = { onChange(preferences.copy(tone = tone)) },
                        label = { Text(stringResource(tone.labelResource)) },
                        leadingIcon = {
                            Surface(
                                modifier = Modifier.size(16.dp),
                                shape = CircleShape,
                                color = swatchColor,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {}
                        },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderSettingsSectionLabel(stringResource(R.string.reader_font))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReaderFont.entries.forEach { font ->
                    val downloadState = fontStates[font]
                    FilterChip(
                        selected = preferences.font == font,
                        onClick = {
                            onChange(preferences.copy(font = font))
                            if (font.isDownloadable) fontManager.ensureDownloaded(font)
                        },
                        label = { Text(stringResource(font.labelResource)) },
                        trailingIcon = if (!font.isDownloadable) {
                            null
                        } else {
                            {
                                when (downloadState) {
                                    is ReaderFontDownloadState.Downloading -> CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    ReaderFontDownloadState.Downloaded -> Icon(
                                        Icons.Rounded.DownloadDone,
                                        contentDescription = stringResource(R.string.reader_font_status_downloaded),
                                        modifier = Modifier.size(16.dp),
                                    )
                                    else -> Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.reader_font_status_download),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
            when (selectedFontState) {
                is ReaderFontDownloadState.Downloading -> {
                    val fontName = stringResource(preferences.font.labelResource)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = selectedFontState.progress?.let {
                                stringResource(R.string.reader_font_downloading_percent, fontName, (it * 100).toInt())
                            } ?: stringResource(R.string.reader_font_downloading, fontName),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (selectedFontState.progress != null) {
                            LinearProgressIndicator(
                                progress = { selectedFontState.progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                is ReaderFontDownloadState.Failed -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.reader_font_download_failed, selectedFontState.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { fontManager.ensureDownloaded(preferences.font) }) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }

                else -> Unit
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderSettingsSectionLabel(stringResource(R.string.reader_font_weight))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val weights = ReaderFontWeight.entries
                weights.forEachIndexed { index, weight ->
                    SegmentedButton(
                        selected = preferences.fontWeight == weight,
                        onClick = { onChange(preferences.copy(fontWeight = weight)) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = weights.size),
                        icon = {},
                        label = {
                            Text(
                                text = stringResource(weight.labelResource),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderSettingsSectionLabel(stringResource(R.string.reader_font_size))
                Text(
                    text = stringResource(R.string.reader_font_size_value, preferences.fontSizeSp.toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedIconButton(
                    onClick = {
                        onChange(
                            preferences.copy(
                                fontSizeSp = (preferences.fontSizeSp - 1f).coerceAtLeast(14f),
                            ),
                        )
                    },
                    enabled = preferences.fontSizeSp > 14f,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.reader_font_smaller),
                        modifier = Modifier.size(18.dp),
                    )
                }
                Slider(
                    value = preferences.fontSizeSp,
                    onValueChange = {
                        onChange(preferences.copy(fontSizeSp = it.roundToInt().toFloat().coerceIn(14f, 26f)))
                    },
                    valueRange = 14f..26f,
                    steps = 11,
                    modifier = Modifier.weight(1f),
                )
                OutlinedIconButton(
                    onClick = {
                        onChange(
                            preferences.copy(
                                fontSizeSp = (preferences.fontSizeSp + 1f).coerceAtMost(26f),
                            ),
                        )
                    },
                    enabled = preferences.fontSizeSp < 26f,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.reader_font_larger),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderSettingsSectionLabel(stringResource(R.string.reader_line_height))
                Text(
                    text = stringResource(R.string.reader_line_height_value, preferences.lineHeightMultiplier),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Slider(
                value = preferences.lineHeightMultiplier,
                onValueChange = {
                    val snapped = (it * 20f).roundToInt() / 20f
                    onChange(preferences.copy(lineHeightMultiplier = snapped))
                },
                valueRange = 1.35f..2.2f,
            )
        }

        ReaderDimensionSetting(
            title = stringResource(R.string.reader_paragraph_spacing),
            value = preferences.paragraphSpacingDp,
            range = 4f..32f,
            onChange = { onChange(preferences.copy(paragraphSpacingDp = it)) },
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderSettingsSectionLabel(stringResource(R.string.reader_content_width))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val widths = ReaderContentWidth.entries
                widths.forEachIndexed { index, width ->
                    SegmentedButton(
                        selected = preferences.contentWidth == width,
                        onClick = {
                            onChange(
                                preferences.copy(
                                    contentWidth = width,
                                    horizontalPaddingDp = width.horizontalPaddingDp,
                                ),
                            )
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = widths.size),
                        icon = {},
                        label = {
                            Text(
                                text = stringResource(width.labelResource),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Column {
            ReaderSwitchSetting(
                stringResource(R.string.reader_text_tap_navigation),
                preferences.tapNavigation,
            ) { onChange(preferences.copy(tapNavigation = it)) }
            ReaderSwitchSetting(
                stringResource(R.string.reader_keep_screen_on),
                preferences.keepScreenOn,
            ) { onChange(preferences.copy(keepScreenOn = it)) }
        }
        TextButton(
            onClick = { onChange(ReaderPreferences()) },
            modifier = Modifier.align(Alignment.End),
        ) { Text(stringResource(R.string.reader_reset)) }
    }
}

@Composable
private fun ReaderSettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ReaderDimensionSetting(title: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReaderSettingsSectionLabel(title)
            Text(
                stringResource(R.string.reader_dimension_value, value.roundToInt()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = { onChange(it.roundToInt().toFloat()) },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun ReaderSwitchSetting(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

private val ReaderTone.labelResource: Int
    get() = when (this) {
        ReaderTone.SYSTEM -> R.string.reader_tone_system
        ReaderTone.PAPER -> R.string.reader_tone_paper
        ReaderTone.MINT -> R.string.reader_tone_mint
        ReaderTone.NIGHT -> R.string.reader_tone_night
        ReaderTone.OLED -> R.string.reader_tone_oled
    }

private val ReaderFont.labelResource: Int
    get() = when (this) {
        ReaderFont.SYSTEM_SERIF -> R.string.reader_font_system_serif
        ReaderFont.SYSTEM_SANS -> R.string.reader_font_system_sans
        ReaderFont.LXGW_WENKAI -> R.string.reader_font_lxgw_wenkai
        ReaderFont.SOURCE_HAN_SERIF -> R.string.reader_font_source_han_serif
        ReaderFont.SOURCE_HAN_SANS -> R.string.reader_font_source_han_sans
    }

private val ReaderFontWeight.labelResource: Int
    get() = when (this) {
        ReaderFontWeight.LIGHT -> R.string.reader_font_weight_light
        ReaderFontWeight.REGULAR -> R.string.reader_font_weight_regular
        ReaderFontWeight.MEDIUM -> R.string.reader_font_weight_medium
        ReaderFontWeight.SEMIBOLD -> R.string.reader_font_weight_semibold
    }

private val ReaderContentWidth.labelResource: Int
    get() = when (this) {
        ReaderContentWidth.NARROW -> R.string.reader_content_width_narrow
        ReaderContentWidth.COMFORTABLE -> R.string.reader_content_width_comfortable
        ReaderContentWidth.WIDE -> R.string.reader_content_width_wide
        ReaderContentWidth.FULL -> R.string.reader_content_width_full
    }

@Composable
internal fun ReaderTheme(tone: ReaderTone, content: @Composable () -> Unit) {
    val baseColors = MaterialTheme.colorScheme
    val colors = readerColorScheme(tone, baseColors)
    MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, content = content)
}

@Composable
private fun PostCard(
    post: YamiboPost,
    threadAuthorId: Int?,
    typography: ThreadTypography,
    highlighted: Boolean,
    onForum: (Int) -> Unit,
    onAuthorClick: (YamiboPostAuthor) -> Unit,
    onRatings: () -> Unit,
    networkActionsEnabled: Boolean,
    showEdit: Boolean,
    editEnabled: Boolean,
    onEdit: () -> Unit,
    replyEnabled: Boolean,
    onQuoteReply: () -> Unit,
    commentEnabled: Boolean,
    onComment: () -> Unit,
    onRate: () -> Unit,
    onReader: () -> Unit,
    onImageClick: (String) -> Unit,
    onThread: (PostLinkTarget.Thread) -> Unit,
    localImageUrls: Map<String, String>,
    allowRemoteImages: Boolean,
) {
    val uriHandler = LocalUriHandler.current
    val openLink: (String) -> Unit = { url ->
        when (val target = resolvePostLink(url)) {
            is PostLinkTarget.Forum -> onForum(target.id)
            is PostLinkTarget.Thread -> onThread(target)
            is PostLinkTarget.External -> uriHandler.openUri(target.url)
        }
    }
    val otherAttachments = remember(post.attachments) { nonImagePostAttachments(post.attachments) }
    val imageAttachmentUrls = remember(post.attachments) {
        buildList {
            for (attachment in post.attachments) {
                if (attachment.isImage) add(attachment.url)
            }
        }
    }
    val containerColor by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        label = "postHighlightColor",
    )
    Surface(color = containerColor) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Column(
                Modifier.padding(horizontal = PocketSpacing.screen, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PostAuthorAvatar(
                        author = post.author,
                        size = 36.dp,
                        allowRemoteImage = allowRemoteImages,
                        onClick = { onAuthorClick(post.author) },
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SelectionContainer(modifier = Modifier.weight(1f, fill = false)) {
                                    Text(
                                        text = post.author.name,
                                        style = typography.byline,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (shouldShowOriginalPosterBadge(post, threadAuthorId)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.thread_author_badge_op),
                                            style = typography.metadata,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (post.isOriginalPost) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (post.isOriginalPost) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ) {
                                Text(
                                    text = if (post.isOriginalPost) {
                                        stringResource(R.string.reader_original_post)
                                    } else {
                                        stringResource(R.string.reader_floor, post.number)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            PostHeaderActionIconButton(
                                icon = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = stringResource(R.string.reader_open),
                                onClick = onReader,
                            )
                            if (networkActionsEnabled) {
                                var actionsMenuExpanded by remember(post.id) { mutableStateOf(false) }
                                val moreActionsDescription = if (post.isOriginalPost) {
                                    stringResource(R.string.thread_original_post_more_actions)
                                } else {
                                    stringResource(R.string.thread_post_more_actions, post.number)
                                }
                                val commentDescription = if (post.isOriginalPost) {
                                    stringResource(R.string.thread_comment_original_post_action)
                                } else {
                                    stringResource(R.string.thread_comment_post_action, post.number)
                                }
                                val rateDescription = if (post.isOriginalPost) {
                                    stringResource(R.string.thread_rating_original_post_action)
                                } else {
                                    stringResource(R.string.thread_rating_post_action, post.number)
                                }
                                val replyDescription = if (post.isOriginalPost) {
                                    stringResource(R.string.thread_reply_quote_original_post_action)
                                } else {
                                    stringResource(R.string.thread_reply_quote_post_action, post.number)
                                }
                                Box {
                                    PostHeaderActionIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        contentDescription = moreActionsDescription,
                                        onClick = { actionsMenuExpanded = true },
                                    )
                                    DropdownMenu(
                                        expanded = actionsMenuExpanded,
                                        onDismissRequest = { actionsMenuExpanded = false },
                                    ) {
                                        if (showEdit) {
                                            val editDescription = if (post.isOriginalPost) {
                                                stringResource(R.string.thread_edit_original_post_action)
                                            } else {
                                                stringResource(R.string.thread_edit_post_action, post.number)
                                            }
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.thread_action_edit)) },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Rounded.EditNote,
                                                        contentDescription = null,
                                                    )
                                                },
                                                enabled = editEnabled,
                                                modifier = Modifier.semantics {
                                                    contentDescription = editDescription
                                                },
                                                onClick = {
                                                    actionsMenuExpanded = false
                                                    onEdit()
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.thread_action_reply)) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.FormatQuote,
                                                    contentDescription = null,
                                                )
                                            },
                                            enabled = replyEnabled,
                                            modifier = Modifier.semantics {
                                                contentDescription = replyDescription
                                            },
                                            onClick = {
                                                actionsMenuExpanded = false
                                                onQuoteReply()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.thread_action_comment)) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.Comment,
                                                    contentDescription = null,
                                                )
                                            },
                                            enabled = commentEnabled,
                                            modifier = Modifier.semantics {
                                                contentDescription = commentDescription
                                            },
                                            onClick = {
                                                actionsMenuExpanded = false
                                                onComment()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.thread_action_rate)) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Star,
                                                    contentDescription = null,
                                                )
                                            },
                                            modifier = Modifier.semantics {
                                                contentDescription = rateDescription
                                            },
                                            onClick = {
                                                actionsMenuExpanded = false
                                                onRate()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = post.createdAtText,
                            style = typography.metadata,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                PostRichContent(
                    html = post.html,
                    threadId = post.threadId,
                    attachmentUrls = imageAttachmentUrls,
                    onLink = openLink,
                    textStyle = typography.body,
                    localImageUrls = localImageUrls,
                    allowRemoteImages = allowRemoteImages,
                    onImageClick = onImageClick,
                    onUnlockReply = if (replyEnabled) onQuoteReply else null,
                )
                if (otherAttachments.isNotEmpty()) {
                    val context = LocalContext.current
                    val resources = LocalResources.current
                    val attachScope = rememberCoroutineScope()
                    var downloadingUrl by remember { mutableStateOf<String?>(null) }
                    var pendingAttachmentAction by remember { mutableStateOf<(() -> Unit)?>(null) }
                    val storagePermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission(),
                    ) { granted ->
                        val action = pendingAttachmentAction
                        pendingAttachmentAction = null
                        if (granted) {
                            action?.invoke()
                        } else {
                            Toast.makeText(
                                context,
                                resources.getString(R.string.reader_save_image_permission_denied),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        otherAttachments.forEachIndexed { index, attachment ->
                            val displayName = attachment.filename.ifBlank {
                                stringResource(R.string.thread_attachment_item, index + 1)
                            }
                            val metaParts = buildList {
                                if (attachment.sizeText.isNotBlank()) add(attachment.sizeText)
                                if (attachment.downloads > 0) {
                                    add(stringResource(R.string.thread_attachment_downloads_count, attachment.downloads))
                                }
                            }
                            val isThisDownloading = downloadingUrl == attachment.url
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = allowRemoteImages && downloadingUrl == null) {
                                            val performDownload: () -> Unit = {
                                                if (downloadingUrl == null) {
                                                    downloadingUrl = attachment.url
                                                    Toast.makeText(
                                                        context,
                                                        resources.getString(
                                                            R.string.thread_attachment_downloading,
                                                            displayName,
                                                        ),
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                    attachScope.launch {
                                                        try {
                                                            val saved = AttachmentDownloader.downloadToDownloads(
                                                                context = context,
                                                                url = attachment.url,
                                                                filename = displayName,
                                                                threadId = post.threadId,
                                                            )
                                                            Toast.makeText(
                                                                context,
                                                                resources.getString(
                                                                    R.string.thread_attachment_downloaded,
                                                                    saved.displayName,
                                                                ),
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                        } catch (error: CancellationException) {
                                                            throw error
                                                        } catch (error: Exception) {
                                                            Toast.makeText(
                                                                context,
                                                                resources.getString(
                                                                    R.string.thread_attachment_download_failed,
                                                                    error.message ?: error::class.java.simpleName,
                                                                ),
                                                                Toast.LENGTH_LONG,
                                                            ).show()
                                                        } finally {
                                                            downloadingUrl = null
                                                        }
                                                    }
                                                }
                                            }
                                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                                                ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                                ) != PackageManager.PERMISSION_GRANTED
                                            ) {
                                                pendingAttachmentAction = performDownload
                                                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                            } else {
                                                performDownload()
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (isThisDownloading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.AttachFile,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayName,
                                            style = typography.action,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (metaParts.isNotEmpty()) {
                                            Text(
                                                text = metaParts.joinToString(" · "),
                                                style = typography.supporting,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (shouldShowRatingsSummary(post.ratingCount)) {
                    val summaryContent: @Composable () -> Unit = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    stringResource(R.string.rating_count, post.ratingCount),
                                    style = typography.action,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (networkActionsEnabled) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.rating_view_all, post.ratingCount),
                                        style = typography.label,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                    if (networkActionsEnabled) {
                        Surface(
                            onClick = onRatings,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                            content = summaryContent,
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                            content = summaryContent,
                        )
                    }
                }
                if (post.comments.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.thread_comments_heading, post.comments.size),
                                style = typography.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val authorColor = MaterialTheme.colorScheme.primary
                            post.comments.forEach { comment ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PostAuthorAvatar(
                                        author = comment.author,
                                        size = 20.dp,
                                        allowRemoteImage = allowRemoteImages,
                                        onClick = { onAuthorClick(comment.author) },
                                    )
                                    val commentText = remember(comment.author.name, comment.message, authorColor) {
                                        buildAnnotatedString {
                                            withStyle(
                                                SpanStyle(fontWeight = FontWeight.SemiBold, color = authorColor),
                                            ) {
                                                append(comment.author.name)
                                                append("：")
                                            }
                                            append(plainText(comment.message))
                                        }
                                    }
                                    Text(
                                        text = commentText,
                                        style = typography.supporting,
                                        modifier = Modifier.weight(1f),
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
private fun PostHeaderActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(36.dp),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
        )
    }
}

internal suspend fun <T> probeLocalFirstThread(
    offlineOnly: Boolean,
    loadLocal: suspend () -> T?,
    onLocalResolved: (T?) -> Unit,
    startNetwork: () -> Unit,
) {
    val local = when (val result = load { loadLocal() }) {
        is LoadState.Ready -> result.value
        is LoadState.Failed, LoadState.Loading -> null
    }
    onLocalResolved(local)
    if (!offlineOnly) startNetwork()
}

internal fun downloadedTargetPage(
    downloaded: DownloadedThread?,
    targetFloor: Int,
    targetPostId: Int,
    fallbackPage: Int,
): Int {
    require(fallbackPage > 0) { "fallbackPage must be a positive integer" }
    if (downloaded == null || fallbackPage > 1) return fallbackPage
    val target = downloaded.snapshot.posts.firstOrNull { post ->
        if (targetPostId > 0) post.id == targetPostId else targetFloor > 0 && post.number == targetFloor
    } ?: return fallbackPage
    return ((target.position - 1) / downloaded.snapshot.sourcePageSize.coerceAtLeast(1)) + 1
}

internal fun resolveThreadDisplayState(
    offlineOnly: Boolean,
    localState: LoadState<ThreadContent>,
    networkState: LoadState<ThreadContent>,
): LoadState<ThreadContent> {
    if (offlineOnly || localState is LoadState.Loading) return localState
    val localContent = (localState as? LoadState.Ready)?.value
    return when (networkState) {
        is LoadState.Ready -> LoadState.Ready(
            localContent?.let { mergeLocalFirstThreadContent(it, networkState.value) }
                ?: networkState.value,
        )

        is LoadState.Failed, LoadState.Loading ->
            localContent?.let { LoadState.Ready(it) } ?: networkState
    }
}

private val threadPostOrder = Comparator<YamiboPost> { first, second ->
    val position = first.position.compareTo(second.position)
    if (position != 0) position else {
        val number = first.number.compareTo(second.number)
        if (number != 0) number else first.id.compareTo(second.id)
    }
}

internal fun mergeLocalFirstThreadContent(
    local: ThreadContent,
    network: ThreadContent,
): ThreadContent {
    val cached = local.posts
    val incoming = network.posts
    val mergedPosts = ArrayList<YamiboPost>(cached.size + incoming.size)
    if (cached.hasIncreasingPostIds() && incoming.hasIncreasingPostIds()) {
        var i = 0
        var j = 0
        while (i < cached.size && j < incoming.size) {
            val old = cached[i]
            val fresh = incoming[j]
            if (old.id < fresh.id) {
                mergedPosts.add(old)
                i++
            } else {
                mergedPosts.add(fresh)
                j++
                if (old.id == fresh.id) i++
            }
        }
        while (i < cached.size) mergedPosts.add(cached[i++])
        while (j < incoming.size) mergedPosts.add(incoming[j++])
    } else {
        val networkByLocalId = MutableIntObjectMap<YamiboPost?>(cached.size)
        for (post in cached) {
            networkByLocalId[post.id] = null
            mergedPosts.add(post)
        }
        for (post in incoming) {
            if (networkByLocalId.containsKey(post.id)) {
                networkByLocalId[post.id] = post
            } else {
                mergedPosts.add(post)
            }
        }
        for (index in cached.indices) {
            val replacement = networkByLocalId[mergedPosts[index].id]
            if (replacement != null) mergedPosts[index] = replacement
        }
    }
    for (index in 1 until mergedPosts.size) {
        if (threadPostOrder.compare(mergedPosts[index - 1], mergedPosts[index]) > 0) {
            mergedPosts.sortWith(threadPostOrder)
            break
        }
    }
    return network.copy(
        page = network.page.copy(posts = mergedPosts),
        posts = mergedPosts,
    )
}

internal fun DownloadedThread.toThreadContent(authorId: Int? = null): ThreadContent {
    val snapshot = snapshot
    val posts = snapshot.posts.filter { authorId == null || it.author.id == authorId }
    return ThreadContent(
        page = YamiboThreadPostsPage(
            canComment = false,
            pagination = YamiboThreadPostsPagination(
                hasNextPage = false,
                page = 1,
                pageSize = snapshot.sourcePageSize.coerceAtLeast(1),
                totalPages = snapshot.capturedPageCount.coerceAtLeast(1),
                totalPosts = if (authorId == null) {
                    snapshot.sourceTotalPosts.coerceAtLeast(posts.size)
                } else {
                    posts.size
                },
            ),
            poll = snapshot.poll,
            posts = posts,
            thread = snapshot.thread,
        ),
        posts = posts,
    )
}

@Composable
private fun ThreadStatusPill(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadHero(
    page: YamiboThreadPostsPage,
    canJump: Boolean,
    typography: ThreadTypography,
    isFavorited: Boolean,
    favoriteBusy: Boolean,
    originalPosterOnly: Boolean,
    offlineOnly: Boolean,
    showFavoriteAction: Boolean = !offlineOnly,
    onForum: () -> Unit,
    onJump: () -> Unit,
    onAuthorClick: (YamiboPostAuthor) -> Unit,
    onFavorite: () -> Unit,
    onOriginalPosterOnlyChange: (Boolean) -> Unit,
) {
    val thread = page.thread
    val numberFormat = remember { NumberFormat.getIntegerInstance() }
    Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.padding(horizontal = PocketSpacing.screen, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(
                        text = thread.subject,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
                if (offlineOnly) {
                    ThreadStatusPill(
                        label = stringResource(R.string.reader_offline),
                        icon = Icons.Rounded.OfflinePin,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else if (showFavoriteAction) {
                    IconButton(onClick = onFavorite, enabled = !favoriteBusy) {
                        if (favoriteBusy) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (isFavorited) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                contentDescription = stringResource(
                                    if (isFavorited) {
                                        R.string.reader_unfavorite
                                    } else {
                                        R.string.reader_favorite
                                    },
                                ),
                                tint = if (isFavorited) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PostAuthorAvatar(
                    author = thread.author,
                    size = 34.dp,
                    allowRemoteImage = !offlineOnly,
                    onClick = { onAuthorClick(thread.author) },
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SelectionContainer {
                        Text(
                            text = thread.author.name,
                            style = typography.byline,
                        )
                    }
                    Text(
                        stringResource(
                            R.string.thread_activity,
                            numberFormat.format(thread.replyCount),
                            numberFormat.format(thread.viewCount),
                            numberFormat.format(thread.heat),
                        ),
                        style = typography.metadata,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (!offlineOnly) {
                    FilterChip(
                        selected = originalPosterOnly,
                        onClick = { onOriginalPosterOnlyChange(!originalPosterOnly) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (originalPosterOnly) {
                                    Icons.Rounded.Check
                                } else {
                                    Icons.Rounded.PersonOutline
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                stringResource(R.string.thread_original_poster_only),
                                style = typography.action,
                            )
                        },
                        enabled = thread.author.id != null,
                    )
                }
                if (canJump) {
                    AssistChip(
                        onClick = onJump,
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.SwapVert,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                stringResource(R.string.thread_jump_action),
                                style = typography.action,
                            )
                        },
                    )
                }
                if (!offlineOnly && thread.forumId > 0) {
                    AssistChip(
                        onClick = onForum,
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Forum,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                stringResource(R.string.thread_open_forum),
                                style = typography.action,
                            )
                        },
                    )
                }
                if (thread.isClosed) {
                    ThreadStatusPill(
                        label = stringResource(R.string.thread_status_closed),
                        icon = Icons.Rounded.Lock,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                if (thread.price > 0) {
                    ThreadStatusPill(
                        label = stringResource(R.string.thread_status_price, thread.price),
                        icon = Icons.Rounded.MonetizationOn,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (thread.hasAttachment) {
                    ThreadStatusPill(
                        label = stringResource(R.string.thread_status_attachment),
                        icon = Icons.Rounded.AttachFile,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
