package com.yamibo.pocket300.ui.screens

import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.yamibo.pocket300.ui.icons.MenuBook
import com.yamibo.pocket300.ui.icons.Download
import com.yamibo.pocket300.ui.icons.DownloadDone
import com.yamibo.pocket300.ui.icons.Image
import com.yamibo.pocket300.ui.icons.OfflinePin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.api.YamiboPost
import com.yamibo.pocket300.api.YamiboThreadDetails
import com.yamibo.pocket300.api.YamiboThreadPostsPage
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.ReaderProgressStore
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.DownloadedThread
import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.data.download.ThreadDownloadPhase
import com.yamibo.pocket300.data.download.ThreadDownloadRequest
import com.yamibo.pocket300.ui.EmptyState
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.PostLinkTarget
import com.yamibo.pocket300.ui.ReaderMode
import com.yamibo.pocket300.ui.ReaderPreferences
import com.yamibo.pocket300.ui.ReaderPreferencesStore
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.load
import com.yamibo.pocket300.ui.normalizePostImageUrl
import com.yamibo.pocket300.ui.postImageUrls
import com.yamibo.pocket300.ui.reader.ImageReader
import com.yamibo.pocket300.ui.reader.ImageReaderBottomBar
import com.yamibo.pocket300.ui.reader.ImageReaderChrome
import com.yamibo.pocket300.ui.reader.ImageReaderPageRequest
import com.yamibo.pocket300.ui.reader.ImageReaderPreferences
import com.yamibo.pocket300.ui.reader.ImageReaderPreferencesStore
import com.yamibo.pocket300.ui.reader.ImageReaderSettingsSheet
import com.yamibo.pocket300.ui.resolvePostImageSource
import com.yamibo.pocket300.ui.resolvePostLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ReaderContentSource { NETWORK, DOWNLOAD }

internal data class ReaderContent(
    val thread: YamiboThreadDetails,
    val post: YamiboPost,
    val localImageUrls: Map<String, String> = emptyMap(),
    val source: ReaderContentSource = ReaderContentSource.NETWORK,
    val initialMode: ReaderMode? = null,
    val initialImageUrl: String? = null,
)

internal fun resolveInitialReaderImageIndex(
    readerImages: List<String>,
    clickedUrl: String?,
    localImageUrls: Map<String, String>,
    allowRemoteImages: Boolean = true,
    fallbackIndex: Int = 0,
): Int {
    if (readerImages.isEmpty()) return 0
    val fallback = fallbackIndex.coerceIn(readerImages.indices)
    if (clickedUrl.isNullOrBlank()) return fallback
    val resolved = resolvePostImageSource(clickedUrl, localImageUrls, allowRemoteImages)
        ?: normalizePostImageUrl(clickedUrl)
    return readerImages.indexOf(resolved).takeIf { it >= 0 }
        ?: readerImages.indexOf(normalizePostImageUrl(clickedUrl)).takeIf { it >= 0 }
        ?: fallback
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderScreen(
    threadId: Int,
    postId: Int,
    initialPage: Int,
    initialContent: ReaderContent?,
    offlineOnly: Boolean,
    initialPostIndex: Int = 0,
    initialFloor: Int = 0,
    initialMode: ReaderMode? = null,
    onBack: () -> Unit,
    onForum: (Int) -> Unit,
    onThread: (PostLinkTarget.Thread) -> Unit,
) {
    val context = LocalContext.current
    val customListDatabase = remember(context) { CustomListDatabase.getInstance(context) }
    val historyDatabase = remember(context) { ReadingHistoryDatabase.getInstance(context) }
    val downloadRepository = remember(context) { ThreadDownloadManager.getInstance(context) }
    val downloadStatuses by downloadRepository.statuses.collectAsState()
    val downloadKey = remember(threadId) { ThreadDownloadKey(threadId) }
    val downloadStatus = downloadStatuses[downloadKey]
    val preferencesStore = remember(context) { ReaderPreferencesStore(context) }
    val imagePreferencesStore = remember(context) { ImageReaderPreferencesStore(context) }
    val progressStore = remember(context) { ReaderProgressStore(context) }
    var preferences by remember { mutableStateOf(preferencesStore.load()) }
    var imagePreferences by remember { mutableStateOf(imagePreferencesStore.load()) }
    var activePostId by remember(threadId, postId) { mutableIntStateOf(postId) }
    var activePage by remember(threadId, postId, initialPage) {
        mutableIntStateOf(initialPage.coerceAtLeast(1))
    }
    val openingContent = initialContent?.takeIf {
        it.thread.id == threadId && postId > 0 && it.post.id == postId
    }
    var activeInitialContent by remember(threadId, postId, openingContent) {
        mutableStateOf(openingContent)
    }
    var cachedPage by remember(threadId) { mutableStateOf<YamiboThreadPostsPage?>(null) }
    var switchingFloor by remember(threadId) { mutableStateOf(false) }
    var reload by remember(threadId, postId, initialFloor, initialPostIndex) { mutableIntStateOf(0) }
    var lastHandledReload by remember(threadId, postId, initialFloor, initialPostIndex) { mutableIntStateOf(-1) }
    val reusableContent = activeInitialContent?.takeUnless {
        activePostId <= 0 || needsReaderContentLoad(it.thread.id, it.post.id, threadId, activePostId)
    }
    var state: LoadState<ReaderContent> by remember(
        threadId,
        activePostId,
        initialFloor,
        initialPostIndex,
        offlineOnly,
    ) {
        mutableStateOf(reusableContent?.let { LoadState.Ready(it) } ?: LoadState.Loading)
    }
    val readyContent = (state as? LoadState.Ready)?.value
    val resolvedPostId = readyContent?.post?.id ?: activePostId
    var completedDownload by remember(threadId) {
        mutableStateOf<DownloadedThread?>(null)
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var settingsVisible by remember { mutableStateOf(false) }
    var imageSettingsVisible by remember { mutableStateOf(false) }
    var floorContentsVisible by remember { mutableStateOf(false) }
    var deleteDownloadVisible by remember { mutableStateOf(false) }
    var autoDeleteAttempted by remember(threadId) { mutableStateOf(false) }
    var imageReadingCompleted by remember(threadId, resolvedPostId) { mutableStateOf(false) }
    var readerMode by remember(threadId, postId, initialFloor, initialPostIndex, initialMode) {
        mutableStateOf(openingContent?.initialMode ?: initialMode ?: preferencesStore.loadMode())
    }
    var selectedImageIndex by remember(threadId, resolvedPostId) { mutableStateOf<Int?>(null) }
    var imagePageRequest by remember(threadId, resolvedPostId) { mutableStateOf<ImageReaderPageRequest?>(null) }
    val savedImageIndex = remember(threadId, resolvedPostId) {
        if (resolvedPostId > 0) progressStore.load(threadId, resolvedPostId).imageIndex else 0
    }
    val scrollState = key(threadId, resolvedPostId) { rememberScrollState() }
    val coroutineScope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val view = LocalView.current
    val window = LocalActivity.current?.window
    val insetsController = remember(window, view) { window?.let { WindowCompat.getInsetsController(it, view) } }
    val postNotFoundMessage = stringResource(R.string.reader_post_not_found)
    val offlineUnavailableMessage = stringResource(R.string.downloads_content_unavailable_message)
    val offlineUnavailableTitle = stringResource(R.string.downloads_content_unavailable)
    val downloadStartedMessage = stringResource(R.string.reader_download_started)
    val downloadFailedMessage = stringResource(R.string.reader_download_failed)
    val deleteFailedMessage = stringResource(R.string.downloads_delete_failed)
    val autoDeleteSucceededMessage = stringResource(R.string.reader_download_auto_deleted)

    DisposableEffect(window, preferences.keepScreenOn) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val added = window != null && preferences.keepScreenOn && window.attributes.flags and flag == 0
        if (added) window.addFlags(flag)
        onDispose { if (added) window.clearFlags(flag) }
    }

    LaunchedEffect(insetsController, controlsVisible) {
        val controller = insetsController ?: return@LaunchedEffect
        if (controlsVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(insetsController) {
        val previousBehavior = insetsController?.systemBarsBehavior
        onDispose {
            if (previousBehavior != null) {
                insetsController.systemBarsBehavior = previousBehavior
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(threadId) {
        when (load { downloadRepository.awaitInitialized() }) {
            is LoadState.Ready -> downloadRepository.statuses
                .map { statuses -> statuses[downloadKey]?.completed }
                .distinctUntilChanged()
                .collectLatest { completedDownload = it }

            is LoadState.Failed, LoadState.Loading -> Unit
        }
    }
    LaunchedEffect(threadId, activePostId, initialFloor, initialPostIndex, openingContent, offlineOnly, reload) {
        loadReaderContentLocalFirst(
            threadId = threadId,
            postId = activePostId,
            initialContent = reusableContent,
            offlineOnly = offlineOnly,
            offlineUnavailableMessage = offlineUnavailableMessage,
            loadDownloaded = {
                downloadRepository.awaitInitialized()
                downloadRepository.statuses.value[downloadKey]?.completed
                    .also { completedDownload = it }
                    ?.toReaderContentByTarget(
                        postId = activePostId,
                        targetFloor = initialFloor,
                        targetPostIndex = initialPostIndex,
                    )
            },
            loadNetwork = {
                val pageInMemory = if (activePostId > 0) {
                    cachedPage?.takeIf {
                        reload == lastHandledReload && it.pagination.page == activePage
                    }
                } else {
                    null
                }
                val cachedPost = pageInMemory?.posts?.firstOrNull { it.id == activePostId }
                if (pageInMemory != null && cachedPost != null) {
                    ReaderContent(thread = pageInMemory.thread, post = cachedPost)
                } else {
                    val forceRefresh = reload != lastHandledReload
                    val (page, post) = resolveNetworkReaderTarget(
                        postId = activePostId,
                        activePage = activePage,
                        targetFloor = initialFloor,
                        targetPostIndex = initialPostIndex,
                        loadPage = { pageNum ->
                            api.posts.getThreadPosts(
                                GetThreadPostsInput(threadId, pageNum),
                                forceRefresh = forceRefresh,
                            )
                        },
                        findPostPage = { targetId -> api.posts.findPostPage(threadId, targetId) },
                        postNotFoundMessage = postNotFoundMessage,
                    )
                    lastHandledReload = reload
                    cachedPage = page
                    activePage = page.pagination.page
                    ReaderContent(thread = page.thread, post = post)
                }
            },
            onState = { state = it },
        )
    }
    LaunchedEffect(completedDownload, readyContent) {
        val current = readyContent ?: return@LaunchedEffect
        val downloaded = completedDownload?.toReaderContentByTarget(
            postId = current.post.id,
            targetFloor = initialFloor,
            targetPostIndex = initialPostIndex,
        )
        val reconciled = reconcileReaderDownloadedContent(
            current = current,
            downloaded = downloaded,
            offlineOnly = offlineOnly,
            offlineUnavailableMessage = offlineUnavailableMessage,
        )
        if (reconciled != state) state = reconciled
    }
    LaunchedEffect(readyContent?.thread?.id, readyContent?.post?.id) {
        val current = readyContent ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            historyDatabase.record(current.thread, current.post.number)
        }
    }
    val attachments = readyContent?.post?.attachments
    val readerAttachmentUrls = remember(attachments) {
        attachments?.mapNotNull { if (it.isImage) it.url else null }.orEmpty()
    }
    val readerHtml = readyContent?.post?.html
    val remoteImageUrls = remember(readerHtml, readerAttachmentUrls) {
        if (readerHtml == null) emptyList() else postImageUrls(readerHtml, readerAttachmentUrls)
    }
    val localImageUrls = readyContent?.localImageUrls.orEmpty()
    val allowRemoteImages = readyContent?.source != ReaderContentSource.DOWNLOAD
    val readerImages = remember(remoteImageUrls, localImageUrls, allowRemoteImages) {
        resolveReaderImageUrls(remoteImageUrls, localImageUrls, allowRemoteImages)
    }
    val readerImageCount = readerImages.size
    LaunchedEffect(readerMode, readerImageCount) {
        if (readerMode != ReaderMode.IMAGES || readerImageCount == 0) {
            imageReadingCompleted = false
        }
    }
    LaunchedEffect(
        threadId,
        completedDownload,
        imageReadingCompleted,
        autoDeleteAttempted,
    ) {
        if (!imageReadingCompleted || completedDownload == null || autoDeleteAttempted) {
            return@LaunchedEffect
        }
        val shouldDelete = withContext(Dispatchers.IO) {
            customListDatabase.shouldDeleteAutoDownloadedThreadAfterImageReading(threadId)
        }
        if (!shouldDelete) return@LaunchedEffect

        autoDeleteAttempted = true
        try {
            downloadRepository.delete(downloadKey)
            withContext(Dispatchers.IO) {
                customListDatabase.clearAutoDownloadRecord(threadId)
            }
            Toast.makeText(context, autoDeleteSucceededMessage, Toast.LENGTH_SHORT).show()
            onBack()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            autoDeleteAttempted = false
            Toast.makeText(context, deleteFailedMessage, Toast.LENGTH_SHORT).show()
        }
    }

    val downloadedPosts = if (readyContent?.source == ReaderContentSource.DOWNLOAD) {
        completedDownload?.snapshot?.posts ?: remember(readyContent.post) { listOf(readyContent.post) }
    } else {
        null
    }
    val navigationPage = remember(cachedPage, activePage, resolvedPostId) {
        cachedPage?.takeIf { page ->
            page.pagination.page == activePage && page.posts.any { it.id == resolvedPostId }
        }
    }
    val navigationPosts = downloadedPosts ?: navigationPage?.posts.orEmpty()
    val originalPosterId = readyContent?.thread?.author?.id
    val authorFilter = originalPosterId.takeIf { preferences.opOnly }
    val navigationPageNumber = if (downloadedPosts != null) 1 else activePage
    val navigationHasNextPage = downloadedPosts == null && navigationPage?.pagination?.hasNextPage == true
    val (previousFloorTarget, nextFloorTarget) = remember(
        navigationPosts, resolvedPostId, navigationPageNumber, navigationHasNextPage, authorFilter,
    ) {
        fun resolveFloor(forward: Boolean) = resolveAdjacentReaderFloor(
            posts = navigationPosts,
            currentPostId = resolvedPostId,
            currentPage = navigationPageNumber,
            hasNextPage = navigationHasNextPage,
            forward = forward,
            originalPosterId = authorFilter,
        )
        resolveFloor(forward = false) to resolveFloor(forward = true)
    }

    suspend fun fetchFloorPage(page: Int) = api.posts.getThreadPosts(GetThreadPostsInput(threadId, page))

    fun openFloor(post: YamiboPost, page: YamiboThreadPostsPage?) {
        val current = readyContent ?: return
        if (post.id == resolvedPostId) return
        if (page != null) {
            cachedPage = page
            lastHandledReload = reload
        }
        activePage = page?.pagination?.page ?: 1
        activeInitialContent = current.copy(
            post = post,
            thread = page?.thread ?: current.thread,
            initialMode = null,
            initialImageUrl = null,
        )
        activePostId = post.id
    }

    fun navigateToFloor(target: AdjacentFloorTarget) {
        if (switchingFloor) return
        when (target) {
            is AdjacentFloorTarget.PostInMemory -> openFloor(target.post, navigationPage.takeIf { downloadedPosts == null })
            is AdjacentFloorTarget.PageBoundary -> {
                switchingFloor = true
                coroutineScope.launch {
                    try {
                        val adjacent = findAdjacentReaderFloor(target, authorFilter, ::fetchFloorPage)
                        if (adjacent == null) {
                            Toast.makeText(context, postNotFoundMessage, Toast.LENGTH_SHORT).show()
                        } else {
                            val (page, post) = adjacent
                            openFloor(post, page)
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Toast.makeText(
                            context,
                            error.message?.takeIf(String::isNotBlank) ?: postNotFoundMessage,
                            Toast.LENGTH_SHORT,
                        ).show()
                    } finally {
                        switchingFloor = false
                    }
                }
            }
        }
    }

    val nextFloorNumber = (nextFloorTarget as? AdjacentFloorTarget.PostInMemory)?.post?.number
    val floorNavigationReady = navigationPosts.isNotEmpty()
    val onLoadNextFloor: (() -> Unit)? = nextFloorTarget?.let { target -> { navigateToFloor(target) } }
    val effectiveImageMode = readerMode == ReaderMode.IMAGES && readerImages.isNotEmpty()
    val imageIndex = if (readerImages.isEmpty()) 0 else {
        selectedImageIndex?.coerceIn(0, readerImages.lastIndex) ?: run {
            val clickedUrl = openingContent?.initialImageUrl.takeIf { activePostId == postId }
            remember(readerImages, clickedUrl, localImageUrls, allowRemoteImages, savedImageIndex) {
                resolveInitialReaderImageIndex(readerImages, clickedUrl, localImageUrls, allowRemoteImages, savedImageIndex)
            }
        }
    }
    val updatePreferences: (ReaderPreferences) -> Unit = {
        preferences = it
        preferencesStore.save(it)
    }
    val updateImagePreferences: (ImageReaderPreferences) -> Unit = {
        if (imagePreferences.mode != it.mode) imagePageRequest = null
        imagePreferences = it
        imagePreferencesStore.save(it)
    }
    ReaderTheme(preferences.tone) {
        if (floorContentsVisible && readyContent != null) {
            ImageReaderChrome(imagePreferences.background.takeIf { effectiveImageMode }) {
                ReaderFloorContents(
                    currentPost = readyContent.post,
                    originalPosterId = originalPosterId,
                    opOnly = preferences.opOnly,
                    onOpOnlyChange = { updatePreferences(preferences.copy(opOnly = it)) },
                    initialPage = activePage,
                    cachedPage = navigationPage,
                    downloadedPosts = downloadedPosts,
                    loadPage = ::fetchFloorPage,
                    onSelect = { post, page ->
                        floorContentsVisible = false
                        openFloor(post, page)
                    },
                    onDismiss = { floorContentsVisible = false },
                )
            }
        }
        if (settingsVisible) {
            ModalBottomSheet(onDismissRequest = { settingsVisible = false }) {
                ReaderSettingsSheet(preferences, updatePreferences)
            }
        }
        if (imageSettingsVisible) {
            ImageReaderChrome(imagePreferences.background) {
                ModalBottomSheet(onDismissRequest = { imageSettingsVisible = false }) {
                    ImageReaderSettingsSheet(
                        preferences = imagePreferences,
                        keepScreenOn = preferences.keepScreenOn,
                        onKeepScreenOnChange = { updatePreferences(preferences.copy(keepScreenOn = it)) },
                        onChange = updateImagePreferences,
                    )
                }
            }
        }
        if (deleteDownloadVisible) {
            AlertDialog(
                onDismissRequest = { deleteDownloadVisible = false },
                title = { Text(stringResource(R.string.reader_download_delete_title)) },
                text = { Text(stringResource(R.string.reader_download_delete_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            deleteDownloadVisible = false
                            coroutineScope.launch {
                                try {
                                    downloadRepository.delete(downloadKey)
                                    withContext(Dispatchers.IO) {
                                        customListDatabase.clearAutoDownloadRecord(threadId)
                                    }
                                    val current = (state as? LoadState.Ready)?.value
                                    if (
                                        offlineOnly ||
                                        current?.source == ReaderContentSource.DOWNLOAD
                                    ) {
                                        onBack()
                                    } else if (current != null) {
                                        state = LoadState.Ready(
                                            current.copy(localImageUrls = emptyMap()),
                                        )
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        deleteFailedMessage,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.downloads_confirm_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteDownloadVisible = false }) {
                        Text(stringResource(R.string.downloads_cancel))
                    }
                },
            )
        }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (offlineOnly && state is LoadState.Failed) {
                EmptyState(
                    title = offlineUnavailableTitle,
                    message = (state as LoadState.Failed).message,
                )
            } else {
                LoadContent(
                    state,
                    PaddingValues(),
                    onRetry = if (offlineOnly) null else ({ reload++ }),
                ) { content ->
                    key(content.post.id) {
                        if (effectiveImageMode) {
                            ImageReader(
                                images = readerImages,
                                threadId = threadId,
                                currentPage = imageIndex,
                                pageRequest = imagePageRequest,
                                preferences = imagePreferences,
                                controlsVisible = controlsVisible,
                                onCurrentPageChange = {
                                    selectedImageIndex = it
                                    progressStore.saveImage(threadId, content.post.id, it)
                                },
                                onToggleControls = { controlsVisible = !controlsVisible },
                                onImageReadingComplete = { imageReadingCompleted = true },
                                hasNextFloor = nextFloorTarget != null,
                                nextFloorNumber = nextFloorNumber,
                                switchingFloor = switchingFloor,
                                floorNavigationReady = floorNavigationReady,
                                onLoadNextFloor = onLoadNextFloor,
                            )
                        } else {
                            ReaderTextContent(
                                content = content,
                                preferences = preferences,
                                scrollState = scrollState,
                                progressStore = progressStore,
                                attachmentUrls = readerAttachmentUrls,
                                onLink = { url ->
                                    when (val target = resolvePostLink(url)) {
                                        is PostLinkTarget.Forum -> onForum(target.id)
                                        is PostLinkTarget.Thread -> onThread(target)
                                        is PostLinkTarget.External -> uriHandler.openUri(target.url)
                                    }
                                },
                                onImageClick = if (readerImages.isNotEmpty()) {
                                    { clickedUrl ->
                                        selectedImageIndex = resolveInitialReaderImageIndex(
                                            readerImages = readerImages,
                                            clickedUrl = clickedUrl,
                                            localImageUrls = content.localImageUrls,
                                            allowRemoteImages = content.source != ReaderContentSource.DOWNLOAD,
                                        )
                                        imagePageRequest = null
                                        readerMode = ReaderMode.IMAGES
                                    }
                                } else {
                                    null
                                },
                                onToggleControls = { controlsVisible = !controlsVisible },
                                hasNextFloor = nextFloorTarget != null,
                                nextFloorNumber = nextFloorNumber,
                                switchingFloor = switchingFloor,
                                floorNavigationReady = floorNavigationReady,
                                onLoadNextFloor = onLoadNextFloor,
                            )
                        }
                    }
                }
            }
            if (!effectiveImageMode && readyContent != null) {
                AnimatedVisibility(
                    visible = !controlsVisible,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    ReaderCompactStatus(readyContent.post.number, scrollState)
                }
            }
            ImageReaderChrome(imagePreferences.background.takeIf { effectiveImageMode }) {
                val colors = MaterialTheme.colorScheme
                ReaderSystemBarAppearance(
                    controller = insetsController,
                    lightStatusBar = colors.background.luminance() > 0.5f,
                    lightNavigationBar = colors.surface.luminance() > 0.5f,
                )
                AnimatedVisibility(
                    visible = controlsVisible,
                    modifier = Modifier.align(Alignment.TopCenter),
                    enter = fadeIn(tween(220)) + expandVertically(
                        animationSpec = tween(260),
                        expandFrom = Alignment.Top,
                    ),
                    exit = fadeOut(tween(180)) + shrinkVertically(
                        animationSpec = tween(260),
                        shrinkTowards = Alignment.Top,
                    ),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        TopAppBar(
                            modifier = Modifier.pointerInput(scrollState, effectiveImageMode) {
                                detectTapGestures(onDoubleTap = {
                                    if (!effectiveImageMode) coroutineScope.launch { scrollState.animateScrollTo(0) }
                                })
                            },
                            title = {
                                val content = (state as? LoadState.Ready)?.value
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (content?.source == ReaderContentSource.DOWNLOAD) {
                                        Icon(
                                            Icons.Rounded.OfflinePin,
                                            contentDescription = stringResource(R.string.reader_offline),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Text(
                                        content?.thread?.subject
                                            ?: stringResource(R.string.reader_default_title),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
                            navigationIcon = {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.reader_back))
                                }
                            },
                            actions = {
                                val content = (state as? LoadState.Ready)?.value
                                val downloadProgressDescription = downloadStatus
                                    ?.takeIf {
                                        it.phase == ThreadDownloadPhase.QUEUED ||
                                            it.phase == ThreadDownloadPhase.FETCHING_PAGES ||
                                            it.phase == ThreadDownloadPhase.DOWNLOADING_IMAGES
                                    }
                                    ?.let {
                                        when (it.phase) {
                                            ThreadDownloadPhase.FETCHING_PAGES -> stringResource(
                                                R.string.thread_download_pages_progress,
                                                it.progress.completedPages,
                                                it.progress.totalPages,
                                            )
                                            ThreadDownloadPhase.DOWNLOADING_IMAGES ->
                                                if (it.progress.totalImages > 0) {
                                                    stringResource(
                                                        R.string.reader_download_progress,
                                                        it.progress.completedImages,
                                                        it.progress.totalImages,
                                                    )
                                                } else {
                                                    stringResource(R.string.reader_download_saving)
                                                }
                                            else -> stringResource(R.string.reader_download_saving)
                                        }
                                    }
                                if (content != null) {
                                    when (downloadStatus?.phase) {
                                        ThreadDownloadPhase.QUEUED,
                                        ThreadDownloadPhase.FETCHING_PAGES,
                                        ThreadDownloadPhase.DOWNLOADING_IMAGES,
                                        -> IconButton(onClick = {}, enabled = false) {
                                            CircularProgressIndicator(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .semantics {
                                                        contentDescription =
                                                            requireNotNull(downloadProgressDescription)
                                                    },
                                                strokeWidth = 2.dp,
                                            )
                                        }

                                        ThreadDownloadPhase.COMPLETED -> IconButton(
                                            onClick = { deleteDownloadVisible = true },
                                        ) {
                                            Icon(
                                                Icons.Rounded.DownloadDone,
                                                stringResource(R.string.reader_remove_download),
                                            )
                                        }

                                        ThreadDownloadPhase.FAILED,
                                        null,
                                        -> IconButton(
                                            onClick = {
                                                coroutineScope.launch {
                                                    try {
                                                        val queued = if (
                                                            downloadStatus?.phase ==
                                                            ThreadDownloadPhase.FAILED
                                                        ) {
                                                            downloadRepository.retry(downloadKey)
                                                        } else {
                                                            false
                                                        }
                                                        if (!queued) {
                                                            downloadRepository.enqueue(
                                                                ThreadDownloadRequest.create(
                                                                    thread = content.thread,
                                                                ),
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
                                                stringResource(R.string.reader_download_post),
                                            )
                                        }
                                    }
                                }
                                val effectiveMode = if (readerImages.isNotEmpty()) readerMode else ReaderMode.TEXT
                                if (readerImages.isNotEmpty()) {
                                    IconButton(onClick = {
                                        val updatedMode = if (effectiveMode == ReaderMode.TEXT) {
                                            ReaderMode.IMAGES
                                        } else {
                                            ReaderMode.TEXT
                                        }
                                        imagePageRequest = null
                                        readerMode = updatedMode
                                        preferencesStore.saveMode(updatedMode)
                                    }) {
                                        if (effectiveMode == ReaderMode.TEXT) {
                                            Icon(Icons.Rounded.Image, stringResource(R.string.reader_image_mode))
                                        } else {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.MenuBook,
                                                stringResource(R.string.reader_text_mode),
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (effectiveMode == ReaderMode.TEXT) {
                                            settingsVisible = true
                                        } else {
                                            imageSettingsVisible = true
                                        }
                                    },
                                ) {
                                    Icon(Icons.Rounded.Settings, stringResource(R.string.reader_settings))
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = controlsVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn(tween(220)) + expandVertically(tween(260), expandFrom = Alignment.Bottom),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(260), shrinkTowards = Alignment.Bottom),
                ) {
                    Surface(
                        color = colors.surface,
                        contentColor = colors.onSurface,
                        tonalElevation = if (effectiveImageMode && imagePreferences.background.isDark) 0.dp else 3.dp,
                        modifier = Modifier.pointerInput(Unit) { detectTapGestures {} },
                    ) {
                        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                            if (effectiveImageMode) {
                                ImageReaderBottomBar(
                                    currentPage = imageIndex,
                                    pageCount = readerImageCount,
                                    preferences = imagePreferences,
                                    onCurrentPageChange = { page ->
                                        selectedImageIndex = page
                                        imagePageRequest = ImageReaderPageRequest(page)
                                    },
                                    onOpenSettings = { imageSettingsVisible = true },
                                    onScaleTypeChange = { scaleType ->
                                        updateImagePreferences(imagePreferences.copy(scaleType = scaleType))
                                    },
                                )
                            } else {
                                ReaderTextProgressSlider(scrollState, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                            }
                            ReaderFloorBar(
                                switchingFloor = switchingFloor,
                                onPrevious = previousFloorTarget?.let { target -> { navigateToFloor(target) } },
                                onNext = nextFloorTarget?.let { target -> { navigateToFloor(target) } },
                                onContents = if (readyContent == null) null else ({ floorContentsVisible = true }),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderSystemBarAppearance(
    controller: WindowInsetsControllerCompat?,
    lightStatusBar: Boolean,
    lightNavigationBar: Boolean,
) {
    DisposableEffect(controller, lightStatusBar, lightNavigationBar) {
        val previousStatus = controller?.isAppearanceLightStatusBars
        val previousNavigation = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = lightStatusBar
        controller?.isAppearanceLightNavigationBars = lightNavigationBar
        onDispose {
            if (previousStatus != null) controller.isAppearanceLightStatusBars = previousStatus
            if (previousNavigation != null) controller.isAppearanceLightNavigationBars = previousNavigation
        }
    }
}

internal fun needsReaderContentLoad(
    cachedThreadId: Int?,
    cachedPostId: Int?,
    threadId: Int,
    postId: Int,
): Boolean = cachedThreadId != threadId || cachedPostId != postId

internal suspend fun loadReaderContentLocalFirst(
    threadId: Int,
    postId: Int,
    initialContent: ReaderContent?,
    offlineOnly: Boolean,
    offlineUnavailableMessage: String,
    loadDownloaded: suspend () -> ReaderContent?,
    loadNetwork: suspend () -> ReaderContent,
    onState: (LoadState<ReaderContent>) -> Unit,
) {
    val downloaded = when (val result = load { loadDownloaded() }) {
        is LoadState.Ready -> result.value
        is LoadState.Failed, LoadState.Loading -> null
    }
    if (offlineOnly) {
        onState(
            downloaded
                ?.let { LoadState.Ready(it) }
                ?: LoadState.Failed(offlineUnavailableMessage),
        )
        return
    }

    val reusable = initialContent?.takeUnless {
        needsReaderContentLoad(it.thread.id, it.post.id, threadId, postId) ||
            (it.source == ReaderContentSource.DOWNLOAD && downloaded == null)
    }
    val preferred = downloaded ?: reusable?.withDownloadedImages(downloaded)
    onState(preferred?.let { LoadState.Ready(it) } ?: LoadState.Loading)

    when (val refreshed = load { loadNetwork().withDownloadedImages(downloaded) }) {
        is LoadState.Ready -> onState(refreshed)
        is LoadState.Failed -> if (preferred == null) onState(refreshed)
        LoadState.Loading -> Unit
    }
}

internal fun reconcileReaderDownloadedContent(
    current: ReaderContent,
    downloaded: ReaderContent?,
    offlineOnly: Boolean,
    offlineUnavailableMessage: String,
): LoadState<ReaderContent> = when {
    downloaded != null && current.source == ReaderContentSource.DOWNLOAD ->
        LoadState.Ready(downloaded)

    current.source == ReaderContentSource.DOWNLOAD && offlineOnly ->
        LoadState.Failed(offlineUnavailableMessage)

    current.source == ReaderContentSource.DOWNLOAD ->
        LoadState.Ready(
            current.copy(
                localImageUrls = emptyMap(),
                source = ReaderContentSource.NETWORK,
            ),
        )

    else -> LoadState.Ready(current.withDownloadedImages(downloaded))
}

private fun ReaderContent.withDownloadedImages(downloaded: ReaderContent?): ReaderContent {
    return copy(localImageUrls = downloaded?.localImageUrls.orEmpty())
}

internal fun resolveReaderImageUrls(
    remoteImageUrls: List<String>,
    localImageUrls: Map<String, String>,
    allowRemoteImages: Boolean = true,
): List<String> {
    if (remoteImageUrls.isEmpty()) return emptyList()
    val resolvedUrls = ArrayList<String>(remoteImageUrls.size)
    if (allowRemoteImages && localImageUrls.isEmpty()) {
        remoteImageUrls.forEachReaderImageUrl { url -> resolvedUrls.add(normalizePostImageUrl(url)) }
    } else {
        remoteImageUrls.forEachReaderImageUrl { url ->
            val resolved = resolvePostImageSource(url, localImageUrls, allowRemoteImages)
            if (resolved != null) resolvedUrls.add(resolved)
        }
    }
    return resolvedUrls
}

private inline fun List<String>.forEachReaderImageUrl(action: (String) -> Unit) {
    if (this is RandomAccess) {
        for (index in indices) action(this[index])
    } else {
        for (url in this) action(url)
    }
}

internal fun DownloadedThread.toReaderContent(postId: Int): ReaderContent? =
    findPost(postId)?.let { post ->
        ReaderContent(
            thread = snapshot.thread,
            post = post,
            localImageUrls = localImageUris,
            source = ReaderContentSource.DOWNLOAD,
        )
    }

internal fun DownloadedThread.toReaderContentByTarget(
    postId: Int,
    targetFloor: Int = 0,
    targetPostIndex: Int = 0,
): ReaderContent? {
    val post = when {
        postId > 0 -> findPost(postId)
        targetFloor > 0 -> selectPostForFloor(snapshot.posts, targetFloor)
        targetPostIndex > 0 -> snapshot.posts.getOrNull(targetPostIndex - 1) ?: snapshot.posts.lastOrNull()
        else -> snapshot.posts.firstOrNull()
    } ?: return null
    return ReaderContent(
        thread = snapshot.thread,
        post = post,
        localImageUrls = localImageUris,
        source = ReaderContentSource.DOWNLOAD,
    )
}

internal fun selectPostForFloor(posts: List<YamiboPost>, targetFloor: Int): YamiboPost? {
    if (posts.isEmpty()) return null
    return posts.firstOrNull { it.number == targetFloor }
        ?: posts.lastOrNull { it.number <= targetFloor }
        ?: posts.firstOrNull()
}

private const val MAX_FLOOR_SEARCH_STEPS = 5

internal suspend fun resolveNetworkReaderTarget(
    postId: Int,
    activePage: Int,
    targetFloor: Int,
    targetPostIndex: Int,
    loadPage: suspend (Int) -> YamiboThreadPostsPage,
    findPostPage: suspend (Int) -> Int?,
    postNotFoundMessage: String,
): Pair<YamiboThreadPostsPage, YamiboPost> {
    if (postId > 0) {
        var page = loadPage(activePage.coerceAtLeast(1))
        var post = page.posts.firstOrNull { it.id == postId }
        if (post == null) {
            val resolvedPage = findPostPage(postId) ?: error(postNotFoundMessage)
            page = loadPage(resolvedPage)
            post = page.posts.firstOrNull { it.id == postId }
        }
        return page to (post ?: error(postNotFoundMessage))
    }

    val firstPage = loadPage(1)
    if (firstPage.posts.isEmpty()) error(postNotFoundMessage)
    val pageSize = firstPage.pagination.pageSize.coerceAtLeast(1)
    val totalPages = firstPage.pagination.totalPages.coerceAtLeast(1)

    if (targetFloor > 0) {
        val lastFloorOnFirst = firstPage.posts.last().number
        if (targetFloor <= lastFloorOnFirst || totalPages <= 1) {
            val post = selectPostForFloor(firstPage.posts, targetFloor) ?: error(postNotFoundMessage)
            return firstPage to post
        }
        var pageNum = (((targetFloor - 1) / pageSize) + 1).coerceIn(1, totalPages)
        var page = if (pageNum == 1) firstPage else loadPage(pageNum)
        var steps = 0
        while (steps < MAX_FLOOR_SEARCH_STEPS && page.posts.isNotEmpty()) {
            val firstFloor = page.posts.first().number
            val lastFloor = page.posts.last().number
            if (targetFloor in firstFloor..lastFloor) break
            val nextPageNum = when {
                targetFloor < firstFloor && pageNum > 1 -> pageNum - 1
                targetFloor > lastFloor && pageNum < totalPages -> pageNum + 1
                else -> break
            }
            pageNum = nextPageNum
            page = if (pageNum == 1) firstPage else loadPage(pageNum)
            steps++
        }
        val post = selectPostForFloor(page.posts, targetFloor) ?: error(postNotFoundMessage)
        return page to post
    }

    val index = targetPostIndex.coerceAtLeast(1)
    if (index <= firstPage.posts.size || !firstPage.pagination.hasNextPage || totalPages <= 1) {
        val post = firstPage.posts.getOrNull(index - 1) ?: firstPage.posts.last()
        return firstPage to post
    }
    val targetPage = (((index - 1) / pageSize) + 1).coerceIn(1, totalPages)
    val page = if (targetPage == 1) firstPage else loadPage(targetPage)
    if (page.posts.isEmpty()) error(postNotFoundMessage)
    val offset = (index - 1) - (targetPage - 1) * pageSize
    val post = page.posts.getOrNull(offset) ?: page.posts.last()
    return page to post
}
