package com.yamibo.pocket300.ui.reader

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.ImageCascadeRetryState
import com.yamibo.pocket300.ui.rememberPostImageRequest
import com.yamibo.pocket300.ui.theme.PocketMotion
import kotlinx.coroutines.launch

@Composable
internal fun ImageReader(
    images: List<String>,
    threadId: Int,
    currentPage: Int,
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

    val page = currentPage.coerceIn(images.indices)
    val retryState = remember(preferences.mode, images, threadId) { ImageCascadeRetryState() }
    CompositionLocalProvider(LocalContentColor provides preferences.background.contentColor) {
        Box(modifier.fillMaxSize().background(preferences.background.color)) {
            key(preferences.mode) {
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
                        text = stringResource(R.string.reader_image_compact_progress, page + 1, images.size),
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

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { reportPage(it) }
    }
    LaunchedEffect(pageRequest, images.size) {
        pageRequest?.let { pager.scrollToPage(it.page.coerceIn(images.indices)) }
    }

    @Composable
    fun Page(page: Int) {
        val isCurrentPage = page == pager.currentPage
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

    val layoutDirection = if (vertical) LocalLayoutDirection.current else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        Box(Modifier.fillMaxSize().nestedScroll(pullController.nestedScrollConnection)) {
            if (vertical) {
                VerticalPager(
                    state = pager,
                    userScrollEnabled = zoomedPage != pager.currentPage,
                    beyondViewportPageCount = 2,
                    key = { imageReaderPageKey(it, images[it]) },
                    modifier = Modifier.fillMaxSize(),
                ) { Page(it) }
            } else {
                HorizontalPager(
                    state = pager,
                    reverseLayout = direction == PagedImageNextPullDirection.RIGHT,
                    userScrollEnabled = zoomedPage != pager.currentPage,
                    beyondViewportPageCount = 2,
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
                visible = atUnzoomedFinalPage() && (switchingFloor || pullController.state.pullDistancePx > 0f),
                enter = fadeIn(PocketMotion.enterTween(PocketMotion.DurationFast)),
                exit = fadeOut(PocketMotion.exitTween(PocketMotion.DurationExit)),
                modifier = position.padding(12.dp),
            ) {
                PagedImageNextEdgeIndicator(
                    direction, pullController.state, hasNextFloor, switchingFloor, labels,
                )
            }
        }
    }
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
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(imageUrl) { mutableStateOf(Size.Unspecified) }
    val gestures = Modifier.readerZoomGestures(zoom, mode, tapNavigation, onTapAction) { centroid, scale, pan ->
        zoom.transformFitScreen(viewport, imageSize, centroid, scale, pan)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }.clipToBounds().then(gestures)) {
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
            onImageSize = { imageSize = it },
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
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().then(gestures)) {
        val viewportHeight = constraints.maxHeight
        val viewportHeightDp = maxHeight
        LazyColumn(Modifier.fillMaxSize(), state = list) {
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
                    placeholderMinHeight = viewportHeightDp,
                    notifyWhenLoaded = notifyWhenLoaded,
                    onLoaded = onLoaded,
                )
            }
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
            scrolling to page
        }.collect { (scrolling, page) ->
            if (scrolling) selectedPage = -1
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
                .nestedScroll(pullController.nestedScrollConnection),
            state = list,
        ) {
            items(count = images.size, key = { imageReaderPageKey(it, images[it]) }) { page ->
                ReaderPageImage(
                    imageUrl = images[page],
                    threadId = threadId,
                    page = page,
                    retryState = retryState,
                    contentDescription = stringResource(R.string.reader_image_description, page + 1, images.size),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    imageModifier = Modifier.fitWidthReaderZoom(zoom),
                    notifyWhenLoaded = page == visiblePage && imageReaderAtFinalPage(page, images.size),
                    onLoaded = onImageReadingComplete,
                )
            }
            if (floorNavigationReady || switchingFloor) {
                item(key = "next_floor_footer") {
                    ReaderNextFloorFooter(
                        hasNextFloor = hasNextFloor,
                        nextFloorNumber = nextFloorNumber,
                        switchingFloor = switchingFloor,
                        pullState = pullController.pullState,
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
    val placeholder = Modifier.fillMaxWidth().height(maxOf(160.dp, placeholderMinHeight))
    key(retryCount) {
        SubcomposeAsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
            onLoading = { onLoadStart() },
            onSuccess = { onLoadSuccess() },
            onError = { onLoadError() },
            loading = {
                Box(placeholder, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = contentColor)
                }
            },
            error = {
                Box(placeholder, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.BrokenImage, contentDescription = null)
                        Text(stringResource(R.string.reader_image_load_error), style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = onRetry,
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                        ) { Text(stringResource(R.string.action_retry)) }
                    }
                }
            },
            success = { success ->
                val size = success.painter.intrinsicSize
                LaunchedEffect(size, notifyWhenLoaded) {
                    onImageSize(size)
                    if (notifyWhenLoaded) onLoaded()
                }
                SubcomposeAsyncImageContent(modifier = imageModifier)
            },
        )
    }
}

private fun mostVisibleItemIndex(layout: LazyListLayoutInfo, imageCount: Int): Int =
    layout.visibleItemsInfo
        .filter { it.index in 0 until imageCount }
        .maxByOrNull { item ->
            val visibleStart = maxOf(item.offset, layout.viewportStartOffset)
            val visibleEnd = minOf(item.offset + item.size, layout.viewportEndOffset)
            (visibleEnd - visibleStart).coerceAtLeast(0)
        }?.index ?: -1
