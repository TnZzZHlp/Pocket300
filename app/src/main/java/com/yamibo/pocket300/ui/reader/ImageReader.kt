package com.yamibo.pocket300.ui.reader

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.yamibo.pocket300.ui.icons.BrokenImage
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.Disposable
import coil.size.Dimension
import coil.size.Scale
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.ImageCascadeRetryState
import com.yamibo.pocket300.ui.postImageRequestBuilder
import com.yamibo.pocket300.ui.rememberPostImageRequest
import com.yamibo.pocket300.ui.theme.PocketMotion
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Stable
internal class ImageReaderSelection(initialPage: Int) {
    var index by mutableIntStateOf(initialPage)

    fun initialPage(pageCount: Int): Int = Snapshot.withoutReadObservation { index.coerceIn(0, pageCount - 1) }
}

@Composable
internal fun ImageReader(
    images: List<String>,
    threadId: Int,
    selection: ImageReaderSelection,
    pageRequest: ImageReaderPageRequest?,
    preferences: ImageReaderPreferences,
    controlsVisible: Boolean,
    onCurrentPageChange: (Int) -> Unit,
    onToggleControls: () -> Unit,
    modifier: Modifier = Modifier,
    onImageReadingComplete: () -> Unit = {},
    hasNextFloor: Boolean = false,
    nextFloorNumber: Int? = null,
    switchingFloor: Boolean = false,
    floorNavigationReady: Boolean = false,
    onLoadNextFloor: (() -> Unit)? = null,
    nextFooterLabels: ReaderNextFooterLabels? = null,
    nextThreadTitle: String? = null,
    controlsBottomInset: Dp = 0.dp,
) {
    if (images.isEmpty()) return

    val retryState = remember(preferences.mode, images, threadId) { ImageCascadeRetryState() }
    CompositionLocalProvider(LocalContentColor provides preferences.background.contentColor) {
        Box(modifier.fillMaxSize().background(preferences.background.color)) {
            key(preferences.mode) {
                val page = remember(selection) { selection.initialPage(images.size) }
                if (preferences.mode == ImageReaderMode.WEBTOON) {
                    WebtoonImageReader(
                        images = images,
                        threadId = threadId,
                        retryState = retryState,
                        currentPage = page,
                        pageRequest = pageRequest,
                        tapNavigation = preferences.tapNavigation,
                        onCurrentPageChange = onCurrentPageChange,
                        onToggleControls = onToggleControls,
                        onImageReadingComplete = onImageReadingComplete,
                        hasNextFloor = hasNextFloor,
                        nextFloorNumber = nextFloorNumber,
                        switchingFloor = switchingFloor,
                        floorNavigationReady = floorNavigationReady,
                        onLoadNextFloor = onLoadNextFloor,
                        nextFooterLabels = nextFooterLabels,
                    )
                } else {
                    PagedImageReader(
                        images, threadId, retryState, page, pageRequest, preferences,
                        onCurrentPageChange, onToggleControls, onImageReadingComplete,
                        hasNextFloor = hasNextFloor,
                        switchingFloor = switchingFloor,
                        floorNavigationReady = floorNavigationReady,
                        onLoadNextFloor = onLoadNextFloor,
                        nextFloorNumber = nextFloorNumber,
                        nextFooterLabels = nextFooterLabels,
                        nextThreadTitle = nextThreadTitle,
                        controlsBottomInset = controlsBottomInset,
                        showCompactProgress = !controlsVisible && preferences.showPageNumber,
                    )
                }
            }

            AnimatedVisibility(
                visible = !controlsVisible && preferences.showPageNumber,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                enter = fadeIn(PocketMotion.enterTween(PocketMotion.DurationFast)),
                exit = fadeOut(PocketMotion.exitTween(PocketMotion.DurationFast)),
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.68f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.reader_image_compact_progress,
                            selection.index.coerceIn(images.indices) + 1,
                            images.size,
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun PagedImageReader(
    images: List<String>,
    threadId: Int,
    retryState: ImageCascadeRetryState,
    currentPage: Int,
    pageRequest: ImageReaderPageRequest?,
    preferences: ImageReaderPreferences,
    onCurrentPageChange: (Int) -> Unit,
    onToggleControls: () -> Unit,
    onImageReadingComplete: () -> Unit,
    hasNextFloor: Boolean,
    switchingFloor: Boolean,
    floorNavigationReady: Boolean,
    onLoadNextFloor: (() -> Unit)?,
    nextFloorNumber: Int?,
    nextFooterLabels: ReaderNextFooterLabels?,
    nextThreadTitle: String?,
    controlsBottomInset: Dp,
    showCompactProgress: Boolean,
) {
    val pager = rememberPagerState(initialPage = currentPage) { images.size }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val reportPage by rememberUpdatedState(onCurrentPageChange)
    var zoomedPage by remember(preferences.scaleType) { mutableIntStateOf(-1) }
    val direction = when (preferences.mode) {
        ImageReaderMode.LEFT_TO_RIGHT -> PagedImageNextPullDirection.LEFT
        ImageReaderMode.RIGHT_TO_LEFT -> PagedImageNextPullDirection.RIGHT
        ImageReaderMode.VERTICAL -> PagedImageNextPullDirection.UP
        ImageReaderMode.WEBTOON -> error("Expected a paged image reader mode")
    }
    val labels = pagedImageNextFooterLabels(direction, nextFooterLabels, nextThreadTitle, nextFloorNumber)
    val vertical = direction == PagedImageNextPullDirection.UP
    val finalPageList = if (vertical && preferences.scaleType == ImageReaderScaleType.FIT_WIDTH) {
        key(threadId, images.lastIndex, images.last()) { rememberLazyListState() }
    } else null
    fun atUnzoomedFinalPage() = imageReaderAtFinalPage(pager.currentPage, images.size) &&
        zoomedPage != pager.currentPage

    val pullController = key(threadId, preferences.scaleType, images.lastIndex, images.last()) {
        rememberPagedImageNextPullController(
            direction = direction,
            canPull = {
                floorNavigationReady && !switchingFloor && atUnzoomedFinalPage() &&
                    !pager.canScrollForward && (!vertical || finalPageList?.canScrollForward != true)
            },
            canTrigger = hasNextFloor && !switchingFloor && onLoadNextFloor != null,
            onLoadNextFloor = onLoadNextFloor,
        )
    }

    val prefetch = remember(images, preferences.scaleType, threadId) { mutableMapOf<Int, Disposable>() }
    DisposableEffect(images, preferences.scaleType, threadId) {
        onDispose {
            prefetch.values.forEach { it.dispose() }
            prefetch.clear()
        }
    }
    LaunchedEffect(pager, images, preferences.scaleType, threadId) {
        val viewport = snapshotFlow { pager.layoutInfo.viewportSize }.first { it.width > 0 && it.height > 0 }
        val fitWidth = preferences.scaleType == ImageReaderScaleType.FIT_WIDTH
        val height = if (fitWidth) Dimension.Undefined else Dimension.Pixels(viewport.height)
        snapshotFlow { pager.currentPage }.distinctUntilChanged().collect { current ->
            val upcoming = (current + 1)..minOf(current + 2, images.lastIndex)
            prefetch.entries.removeAll { (page, request) ->
                if (page in upcoming) false else {
                    request.dispose()
                    true
                }
            }
            for (page in upcoming) {
                prefetch.getOrPut(page) {
                    val request = postImageRequestBuilder(context, images[page], threadId)
                        .size(Dimension.Pixels(viewport.width), height)
                        .scale(if (fitWidth) Scale.FILL else Scale.FIT)
                        .build()
                    context.imageLoader.enqueue(request)
                }
            }
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { reportPage(it) }
    }
    LaunchedEffect(pageRequest, images.size) {
        pageRequest?.let { pager.scrollToPage(it.page.coerceIn(images.indices)) }
    }

    @Composable
    fun Page(page: Int) {
        val isCurrentPage by remember(page, pager) { derivedStateOf { page == pager.currentPage } }
        val zoom = remember(preferences.scaleType) { ReaderZoom() }
        LaunchedEffect(isCurrentPage, zoom.isZoomed) {
            if (isCurrentPage) zoomedPage = if (zoom.isZoomed) page else -1
        }
        val onTapAction: (ImageReaderTapAction) -> Unit = tap@{ action ->
            when (action) {
                ImageReaderTapAction.TOGGLE_CONTROLS -> onToggleControls()
                ImageReaderTapAction.PREVIOUS -> scope.launch {
                    pager.animateScrollToPage(imageReaderPageAfterAction(page, images.size, action))
                }
                ImageReaderTapAction.NEXT -> {
                    val atFinalPage = imageReaderAtFinalPage(page, images.size)
                    if (atFinalPage && page != pager.currentPage) return@tap

                    val outcome = resolvePagedImageNextTapOutcome(
                        atFinalPage = atFinalPage,
                        hasNextFloor = hasNextFloor,
                        switchingFloor = switchingFloor,
                        floorNavigationReady = floorNavigationReady,
                        hasLoadNextFloor = onLoadNextFloor != null,
                    )
                    when (outcome) {
                        PagedImageNextTapOutcome.ADVANCE_PAGE -> scope.launch {
                            pager.animateScrollToPage(page + 1)
                        }
                        PagedImageNextTapOutcome.LOAD_NEXT -> onLoadNextFloor?.invoke()
                        PagedImageNextTapOutcome.SHOW_BOUNDARY ->
                            Toast.makeText(context, labels.last, Toast.LENGTH_SHORT).show()
                        PagedImageNextTapOutcome.NONE -> Unit
                    }
                }
                ImageReaderTapAction.NONE -> Unit
            }
        }
        val description = stringResource(R.string.reader_image_description, page + 1, images.size)
        val notifyWhenLoaded = isCurrentPage && imageReaderAtFinalPage(page, images.size)
        if (preferences.scaleType == ImageReaderScaleType.FIT_SCREEN) {
            ZoomableReaderImage(
                images[page], threadId, page, retryState, description, preferences.mode,
                preferences.tapNavigation, zoom, onTapAction, notifyWhenLoaded, onImageReadingComplete,
            )
        } else {
            val list = finalPageList.takeIf { page == images.lastIndex } ?: rememberLazyListState()
            FitWidthReaderImage(
                images[page], threadId, page, retryState, description, preferences.mode,
                preferences.tapNavigation, list, zoom, onTapAction, notifyWhenLoaded, onImageReadingComplete,
            )
        }
    }

    val pagerScrollEnabled by remember(pager) { derivedStateOf { zoomedPage != pager.currentPage } }
    val isAtUnzoomedFinalPage by remember(pager, images.size) { derivedStateOf { atUnzoomedFinalPage() } }
    val layoutDirection = if (vertical) LocalLayoutDirection.current else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        Box(Modifier.fillMaxSize().nestedScroll(pullController)) {
            if (vertical) {
                VerticalPager(
                    state = pager,
                    userScrollEnabled = pagerScrollEnabled,
                    beyondViewportPageCount = 1,
                    key = { imageReaderPageKey(it, images[it]) },
                    modifier = Modifier.fillMaxSize(),
                ) { Page(it) }
            } else {
                HorizontalPager(
                    state = pager,
                    reverseLayout = direction == PagedImageNextPullDirection.RIGHT,
                    userScrollEnabled = pagerScrollEnabled,
                    beyondViewportPageCount = 1,
                    key = { imageReaderPageKey(it, images[it]) },
                    modifier = Modifier.fillMaxSize(),
                ) { Page(it) }
            }

            val position = when (direction) {
                PagedImageNextPullDirection.LEFT -> Modifier.align(Alignment.CenterEnd).navigationBarsPadding()
                PagedImageNextPullDirection.RIGHT -> Modifier.align(Alignment.CenterStart).navigationBarsPadding()
                PagedImageNextPullDirection.UP -> {
                    val systemInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val progressInset = if (showCompactProgress) 56.dp else 0.dp
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = maxOf(controlsBottomInset, systemInset, progressInset))
                }
            }
            AnimatedVisibility(
                visible = isAtUnzoomedFinalPage && (switchingFloor || pullController.isPulling),
                enter = fadeIn(PocketMotion.enterTween(PocketMotion.DurationFast)),
                exit = fadeOut(PocketMotion.exitTween(PocketMotion.DurationExit)),
                modifier = position.padding(12.dp),
            ) {
                PagedImageNextEdgeIndicator(
                    direction, pullController, hasNextFloor, switchingFloor, labels,
                )
            }
        }
    }
}

private class ReaderImageDimensions {
    var viewport = IntSize.Zero
    var imageSize = Size.Unspecified
}

@Composable
private fun ZoomableReaderImage(
    imageUrl: String,
    threadId: Int,
    page: Int,
    retryState: ImageCascadeRetryState,
    contentDescription: String,
    mode: ImageReaderMode,
    tapNavigation: Boolean,
    zoom: ReaderZoom,
    onTapAction: (ImageReaderTapAction) -> Unit,
    notifyWhenLoaded: Boolean,
    onLoaded: () -> Unit,
) {
    val dimensions = remember { ReaderImageDimensions() }
    remember(imageUrl) { dimensions.imageSize = Size.Unspecified }
    val gestures = Modifier.readerZoomGestures(zoom, mode, tapNavigation, onTapAction) { centroid, scale, pan ->
        zoom.transformFitScreen(dimensions.viewport, dimensions.imageSize, centroid, scale, pan)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { dimensions.viewport = it }.clipToBounds().then(gestures)) {
        ReaderPageImage(
            imageUrl = imageUrl,
            threadId = threadId,
            page = page,
            retryState = retryState,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            imageModifier = Modifier.graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
            notifyWhenLoaded = notifyWhenLoaded,
            onLoaded = onLoaded,
            onImageSize = { dimensions.imageSize = it },
        )
    }
}

@Composable
private fun FitWidthReaderImage(
    imageUrl: String,
    threadId: Int,
    page: Int,
    retryState: ImageCascadeRetryState,
    contentDescription: String,
    mode: ImageReaderMode,
    tapNavigation: Boolean,
    list: LazyListState,
    zoom: ReaderZoom,
    onTapAction: (ImageReaderTapAction) -> Unit,
    notifyWhenLoaded: Boolean,
    onLoaded: () -> Unit,
) {
    val gestures = Modifier.readerZoomGestures(zoom, mode, tapNavigation, onTapAction, fitWidth = true) { centroid, scale, pan ->
        zoom.transformFitWidth(list, centroid, scale, pan)
    }
    var viewportHeight by remember { mutableIntStateOf(0) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().onSizeChanged { viewportHeight = it.height }.clipToBounds().then(gestures),
        state = list,
    ) {
        item {
            ReaderPageImage(
                imageUrl = imageUrl,
                threadId = threadId,
                page = page,
                retryState = retryState,
                contentDescription = contentDescription,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth(),
                imageModifier = Modifier.fitWidthReaderZoom(zoom, viewportHeight),
                placeholderMinHeight = with(LocalDensity.current) { viewportHeight.toDp() },
                notifyWhenLoaded = notifyWhenLoaded,
                onLoaded = onLoaded,
            )
        }
    }
}

@Composable
private fun WebtoonImageReader(
    images: List<String>,
    threadId: Int,
    retryState: ImageCascadeRetryState,
    currentPage: Int,
    pageRequest: ImageReaderPageRequest?,
    tapNavigation: Boolean,
    onCurrentPageChange: (Int) -> Unit,
    onToggleControls: () -> Unit,
    onImageReadingComplete: () -> Unit,
    hasNextFloor: Boolean,
    nextFloorNumber: Int?,
    switchingFloor: Boolean,
    floorNavigationReady: Boolean,
    onLoadNextFloor: (() -> Unit)?,
    nextFooterLabels: ReaderNextFooterLabels?,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = currentPage)
    val zoom = remember { ReaderZoom() }
    val scope = rememberCoroutineScope()
    val reportPage by rememberUpdatedState(onCurrentPageChange)
    val currentLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    val pullController = rememberReaderNextFloorPullController(
        enabled = hasNextFloor && !switchingFloor && onLoadNextFloor != null,
        onLoadNextFloor = { currentLoadNextFloor?.invoke() },
    )
    var selectedPage by remember { mutableIntStateOf(currentPage) }

    var visiblePage by remember { mutableIntStateOf(-1) }
    LaunchedEffect(list, images.size) {
        snapshotFlow {
            val scrolling = list.isScrollInProgress
            val layout = list.layoutInfo
            val page = when {
                !scrolling && layout.visibleItemsInfo.any { it.index == selectedPage } -> selectedPage
                !list.canScrollForward && list.canScrollBackward ->
                    layout.visibleItemsInfo.lastOrNull { it.index in images.indices }?.index ?: -1
                else -> mostVisibleItemIndex(layout, images.size)
            }
            (page shl 1) or (if (scrolling) 1 else 0)
        }.distinctUntilChanged().collect { packed ->
            val page = packed shr 1
            if (packed and 1 != 0) selectedPage = -1
            if (page >= 0 && page != visiblePage) {
                visiblePage = page
                reportPage(page)
            }
        }
    }
    LaunchedEffect(pageRequest, images.size) {
        pageRequest?.let {
            val page = it.page.coerceIn(images.indices)
            list.scrollToItem(page)
            selectedPage = page
        }
    }

    val gestures = Modifier.readerZoomGestures(
        zoom, ImageReaderMode.WEBTOON, tapNavigation,
        onTapAction = { action ->
            when (action) {
                ImageReaderTapAction.PREVIOUS, ImageReaderTapAction.NEXT -> scope.launch {
                    val direction = if (action == ImageReaderTapAction.NEXT) 1f else -1f
                    list.animateScrollBy(list.layoutInfo.viewportSize.height * 0.8f * direction)
                }
                ImageReaderTapAction.TOGGLE_CONTROLS -> onToggleControls()
                ImageReaderTapAction.NONE -> Unit
            }
        },
        fitWidth = true,
    ) { centroid, scale, pan -> zoom.transformFitWidth(list, centroid, scale, pan) }
    Box(Modifier.fillMaxSize().clipToBounds().then(gestures)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(pullController),
            state = list,
        ) {
            items(
                count = images.size,
                key = { imageReaderPageKey(it, images[it]) },
                contentType = { "webtoon-image" },
            ) { page ->
                ReaderPageImage(
                    imageUrl = images[page],
                    threadId = threadId,
                    page = page,
                    retryState = retryState,
                    contentDescription = stringResource(R.string.reader_image_description, page + 1, images.size),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    imageModifier = Modifier.fitWidthReaderZoom(zoom),
                    notifyWhenLoaded = imageReaderAtFinalPage(page, images.size) && page == visiblePage,
                    onLoaded = onImageReadingComplete,
                )
            }
            if (floorNavigationReady || switchingFloor) {
                item(key = "next_floor_footer", contentType = "next-floor-footer") {
                    ReaderNextFloorFooter(
                        hasNextFloor = hasNextFloor,
                        nextFloorNumber = nextFloorNumber,
                        switchingFloor = switchingFloor,
                        readyToTrigger = pullController.readyToTrigger,
                        onLoadNextFloor = onLoadNextFloor,
                        labels = nextFooterLabels,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderPageImage(
    imageUrl: String,
    threadId: Int,
    page: Int,
    retryState: ImageCascadeRetryState,
    contentDescription: String,
    contentScale: ContentScale,
    modifier: Modifier,
    imageModifier: Modifier = Modifier,
    placeholderMinHeight: Dp = 0.dp,
    notifyWhenLoaded: Boolean,
    onLoaded: () -> Unit,
    onImageSize: (Size) -> Unit = {},
) {
    key(retryState) {
        DisposableEffect(page, imageUrl) {
            onDispose { retryState.clear(page) }
        }
        ReaderImage(
            imageUrl = imageUrl,
            threadId = threadId,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
            imageModifier = imageModifier,
            placeholderMinHeight = placeholderMinHeight,
            retryCount = retryState.retryCount(page),
            onLoadStart = { retryState.markLoading(page) },
            onLoadSuccess = { retryState.markLoaded(page) },
            onLoadError = { retryState.markFailed(page) },
            onRetry = { retryState.retryFrom(page) },
            notifyWhenLoaded = notifyWhenLoaded,
            onLoaded = onLoaded,
            onImageSize = onImageSize,
        )
    }
}

private enum class ReaderImageState { LOADING, ERROR, LOADED }

private class ReaderImageLoadNotification {
    var notified = false
}

@Composable
private fun ReaderImage(
    imageUrl: String,
    threadId: Int,
    contentDescription: String,
    contentScale: ContentScale,
    modifier: Modifier,
    imageModifier: Modifier,
    placeholderMinHeight: Dp,
    retryCount: Int,
    onLoadStart: () -> Unit,
    onLoadSuccess: () -> Unit,
    onLoadError: () -> Unit,
    onRetry: () -> Unit,
    notifyWhenLoaded: Boolean,
    onLoaded: () -> Unit,
    onImageSize: (Size) -> Unit,
) {
    val contentColor = LocalContentColor.current
    val request = rememberPostImageRequest(imageUrl, threadId, retryCount)
    val currentNotifyWhenLoaded by rememberUpdatedState(notifyWhenLoaded)
    val currentOnLoaded by rememberUpdatedState(onLoaded)
    key(request, retryCount) {
        var state by remember { mutableStateOf(ReaderImageState.LOADING) }
        val completion = remember { ReaderImageLoadNotification() }
        if (notifyWhenLoaded && state == ReaderImageState.LOADED && !completion.notified) {
            SideEffect {
                if (!completion.notified) {
                    completion.notified = true
                    currentOnLoaded()
                }
            }
        }
        Box(modifier, contentAlignment = Alignment.Center, propagateMinConstraints = true) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = imageModifier.fillMaxWidth(),
                onLoading = {
                    state = ReaderImageState.LOADING
                    onLoadStart()
                },
                onSuccess = { success ->
                    onLoadSuccess()
                    onImageSize(success.painter.intrinsicSize)
                    state = ReaderImageState.LOADED
                    if (currentNotifyWhenLoaded && !completion.notified) {
                        completion.notified = true
                        currentOnLoaded()
                    }
                },
                onError = {
                    state = ReaderImageState.ERROR
                    onLoadError()
                },
            )
            if (state == ReaderImageState.LOADING || state == ReaderImageState.ERROR) {
                Box(
                    Modifier.fillMaxWidth().height(maxOf(160.dp, placeholderMinHeight)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state == ReaderImageState.LOADING) {
                        CircularProgressIndicator(color = contentColor)
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.BrokenImage, contentDescription = null)
                            Text(stringResource(R.string.reader_image_load_error), style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = onRetry,
                                colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                            ) { Text(stringResource(R.string.action_retry)) }
                        }
                    }
                }
            }
        }
    }
}

private fun mostVisibleItemIndex(layout: LazyListLayoutInfo, imageCount: Int): Int {
    val items = layout.visibleItemsInfo
    var bestIndex = -1
    var bestHeight = -1
    for (i in items.indices) {
        val item = items[i]
        if (item.index !in 0 until imageCount) continue
        val visibleStart = maxOf(item.offset, layout.viewportStartOffset)
        val visibleEnd = minOf(item.offset + item.size, layout.viewportEndOffset)
        val height = (visibleEnd - visibleStart).coerceAtLeast(0)
        if (height > bestHeight) {
            bestHeight = height
            bestIndex = item.index
        }
    }
    return bestIndex
}
