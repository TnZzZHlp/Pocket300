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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.LocalDensity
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
import com.yamibo.pocket300.ui.centeredContentInset
import com.yamibo.pocket300.ui.rememberPostImageRequest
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
    spreads: Boolean = false,
    horizontalWebtoon: Boolean = false,
) {
    if (images.isEmpty()) return

    val page = currentPage.coerceIn(images.indices)
    val retryState = remember(preferences.mode, images, threadId) { ImageCascadeRetryState() }
    val webtoonReverse = preferences.webtoonLandscapeDirection == ImageReaderScrollDirection.RIGHT_TO_LEFT
    CompositionLocalProvider(LocalContentColor provides preferences.background.contentColor) {
        Box(modifier.fillMaxSize().background(preferences.background.color)) {
            key(preferences.mode, spreads, horizontalWebtoon, webtoonReverse) {
                if (preferences.mode == ImageReaderMode.WEBTOON && horizontalWebtoon) {
                    HorizontalWebtoonImageReader(
                        images = images,
                        threadId = threadId,
                        retryState = retryState,
                        currentPage = page,
                        pageRequest = pageRequest,
                        tapNavigation = preferences.tapNavigation,
                        reverse = webtoonReverse,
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
                } else if (preferences.mode == ImageReaderMode.WEBTOON) {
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
                        spreads = spreads,
                    )
                }
            }

            AnimatedVisibility(
                visible = !controlsVisible && preferences.showPageNumber,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                enter = fadeIn(),
                exit = fadeOut(),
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
    spreads: Boolean,
) {
    // With spreads every pager item is a spread of one or two pages; otherwise items are pages.
    val itemCount = if (spreads) imageSpreadCount(images.size) else images.size
    fun itemForPage(page: Int) = if (spreads) imageSpreadForPage(page, images.size) else page
    fun pagesOfItem(item: Int) = if (spreads) imageSpreadPages(item, images.size) else item..item
    val pager = rememberPagerState(initialPage = itemForPage(currentPage)) { itemCount }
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
    fun atUnzoomedFinalPage() = imageReaderAtFinalPage(pager.currentPage, itemCount) &&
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
        snapshotFlow { pager.settledPage }.collect { reportPage(pagesOfItem(it).first) }
    }
    LaunchedEffect(pageRequest, images.size) {
        pageRequest?.let { pager.scrollToPage(itemForPage(it.page.coerceIn(images.indices))) }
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
                    pager.animateScrollToPage(imageReaderPageAfterAction(page, itemCount, action))
                }
                ImageReaderTapAction.NEXT -> {
                    val atFinalPage = imageReaderAtFinalPage(page, itemCount)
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
        if (spreads) {
            SpreadReaderImages(
                images = images,
                pages = imageSpreadDisplayOrder(pagesOfItem(page), preferences.mode),
                threadId = threadId,
                retryState = retryState,
                mode = preferences.mode,
                tapNavigation = preferences.tapNavigation,
                zoom = zoom,
                onTapAction = onTapAction,
                notifyWhenLoaded = isCurrentPage && imageReaderAtFinalPage(page, itemCount),
                onLoaded = onImageReadingComplete,
            )
            return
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
                    key = { item -> pagesOfItem(item).joinToString("|") { imageReaderPageKey(it, images[it]) } },
                    modifier = Modifier.fillMaxSize(),
                ) { Page(it) }
            }

            if (atUnzoomedFinalPage() && (switchingFloor || pullController.state.pullDistancePx > 0f)) {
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
                PagedImageNextEdgeIndicator(
                    direction, pullController.state, hasNextFloor, switchingFloor, labels,
                    modifier = position.padding(12.dp),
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

/**
 * One or two pages side by side, fitted to the screen and meeting at the gutter. The spread
 * zooms and pans as a single unit, like one wide page.
 */
@Composable
private fun SpreadReaderImages(
    images: List<String>,
    pages: List<Int>,
    threadId: Int,
    retryState: ImageCascadeRetryState,
    mode: ImageReaderMode,
    tapNavigation: Boolean,
    zoom: ReaderZoom,
    onTapAction: (ImageReaderTapAction) -> Unit,
    notifyWhenLoaded: Boolean,
    onLoaded: () -> Unit,
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val gestures = Modifier.readerZoomGestures(zoom, mode, tapNavigation, onTapAction) { centroid, scale, pan ->
        zoom.transformFitScreen(viewport, Size.Unspecified, centroid, scale, pan)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }.clipToBounds().then(gestures)) {
        Row(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
        ) {
            pages.forEachIndexed { index, page ->
                val alignment = when {
                    pages.size == 1 -> Alignment.Center
                    index == 0 -> Alignment.CenterEnd
                    else -> Alignment.CenterStart
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = alignment) {
                    ReaderPageImage(
                        imageUrl = images[page],
                        threadId = threadId,
                        page = page,
                        retryState = retryState,
                        contentDescription = stringResource(R.string.reader_image_description, page + 1, images.size),
                        contentScale = ContentScale.Fit,
                        alignment = alignment,
                        modifier = Modifier.fillMaxSize(),
                        notifyWhenLoaded = notifyWhenLoaded && page == images.lastIndex,
                        onLoaded = onLoaded,
                    )
                }
            }
        }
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
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val viewportHeight = constraints.maxHeight
        val viewportHeightDp = maxHeight
        val inset = centeredContentInset(maxWidth, ImageReaderMaxContentWidth)
        val contentWidthPx = constraints.maxWidth - with(LocalDensity.current) { (inset * 2).toPx() }
        val gestures = Modifier.readerZoomGestures(zoom, mode, tapNavigation, onTapAction, fitWidth = true) { centroid, scale, pan ->
            zoom.transformFitWidth(list, centroid, scale, pan, contentWidthPx)
        }
        LazyColumn(
            Modifier.fillMaxSize().then(gestures),
            state = list,
            contentPadding = PaddingValues(horizontal = inset),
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
                    placeholderMinHeight = viewportHeightDp,
                    notifyWhenLoaded = notifyWhenLoaded,
                    onLoaded = onLoaded,
                )
            }
        }
    }
}

/**
 * Reports the page a continuous webtoon list is showing and scrolls to requested pages. Returns
 * the visible page, or -1 before the first layout.
 */
@Composable
private fun trackWebtoonVisiblePage(
    list: LazyListState,
    imageCount: Int,
    currentPage: Int,
    pageRequest: ImageReaderPageRequest?,
    onCurrentPageChange: (Int) -> Unit,
): Int {
    val reportPage by rememberUpdatedState(onCurrentPageChange)
    var selectedPage by remember { mutableIntStateOf(currentPage) }
    var visiblePage by remember { mutableIntStateOf(-1) }
    LaunchedEffect(list, imageCount) {
        snapshotFlow {
            val scrolling = list.isScrollInProgress
            val layout = list.layoutInfo
            val page = when {
                !scrolling && layout.visibleItemsInfo.any { it.index == selectedPage } -> selectedPage
                !list.canScrollForward && list.canScrollBackward ->
                    layout.visibleItemsInfo.lastOrNull { it.index in 0 until imageCount }?.index ?: -1
                else -> mostVisibleItemIndex(layout, imageCount)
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
    LaunchedEffect(pageRequest, imageCount) {
        pageRequest?.let {
            val page = it.page.coerceIn(0, imageCount - 1)
            list.scrollToItem(page)
            selectedPage = page
        }
    }
    return visiblePage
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
    val currentLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    val pullController = rememberReaderNextFloorPullController(
        enabled = hasNextFloor && !switchingFloor && onLoadNextFloor != null,
        onLoadNextFloor = { currentLoadNextFloor?.invoke() },
    )
    val visiblePage = trackWebtoonVisiblePage(list, images.size, currentPage, pageRequest, onCurrentPageChange)

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val inset = centeredContentInset(maxWidth, ImageReaderMaxContentWidth)
        val contentWidthPx = constraints.maxWidth - with(LocalDensity.current) { (inset * 2).toPx() }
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
        ) { centroid, scale, pan -> zoom.transformFitWidth(list, centroid, scale, pan, contentWidthPx) }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(gestures)
                .nestedScroll(pullController.nestedScrollConnection),
            state = list,
            contentPadding = PaddingValues(horizontal = inset),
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

/**
 * Webtoon in a wide landscape window: pages fitted to the height and laid side by side, scrolled
 * freely along [reverse] reading order. Zooming magnifies the whole view and pauses scrolling.
 */
@Composable
private fun HorizontalWebtoonImageReader(
    images: List<String>,
    threadId: Int,
    retryState: ImageCascadeRetryState,
    currentPage: Int,
    pageRequest: ImageReaderPageRequest?,
    tapNavigation: Boolean,
    reverse: Boolean,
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
    val currentLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    val pullController = rememberReaderNextFloorPullController(
        enabled = hasNextFloor && !switchingFloor && onLoadNextFloor != null,
        onLoadNextFloor = { currentLoadNextFloor?.invoke() },
        horizontal = true,
        reverse = reverse,
    )
    val visiblePage = trackWebtoonVisiblePage(list, images.size, currentPage, pageRequest, onCurrentPageChange)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val gestures = Modifier.readerZoomGestures(
        zoom,
        if (reverse) ImageReaderMode.RIGHT_TO_LEFT else ImageReaderMode.LEFT_TO_RIGHT,
        tapNavigation,
        onTapAction = { action ->
            when (action) {
                ImageReaderTapAction.PREVIOUS, ImageReaderTapAction.NEXT -> scope.launch {
                    val direction = if (action == ImageReaderTapAction.NEXT) 1f else -1f
                    list.animateScrollBy(list.layoutInfo.viewportSize.width * 0.8f * direction)
                }
                ImageReaderTapAction.TOGGLE_CONTROLS -> onToggleControls()
                ImageReaderTapAction.NONE -> Unit
            }
        },
    ) { centroid, scale, pan -> zoom.transformFitScreen(viewport, Size.Unspecified, centroid, scale, pan) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            Modifier.fillMaxSize().onSizeChanged { viewport = it }.clipToBounds().then(gestures),
        ) {
            val pageHeight = maxHeight
            LazyRow(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    }
                    .nestedScroll(pullController.nestedScrollConnection),
                state = list,
                reverseLayout = reverse,
                userScrollEnabled = !zoom.isZoomed,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(count = images.size, key = { imageReaderPageKey(it, images[it]) }) { page ->
                    ReaderPageImage(
                        imageUrl = images[page],
                        threadId = threadId,
                        page = page,
                        retryState = retryState,
                        contentDescription = stringResource(R.string.reader_image_description, page + 1, images.size),
                        contentScale = ContentScale.FillHeight,
                        modifier = Modifier.fillMaxHeight().widthIn(min = 96.dp),
                        placeholderModifier = Modifier.fillMaxHeight().width(pageHeight * 0.7f),
                        notifyWhenLoaded = page == visiblePage && imageReaderAtFinalPage(page, images.size),
                        onLoaded = onImageReadingComplete,
                    )
                }
                if (floorNavigationReady || switchingFloor) {
                    item(key = "next_floor_footer") {
                        Box(Modifier.fillMaxHeight().width(280.dp), contentAlignment = Alignment.Center) {
                            ReaderNextFloorFooter(
                                hasNextFloor = hasNextFloor,
                                nextFloorNumber = nextFloorNumber,
                                switchingFloor = switchingFloor,
                                pullState = pullController.pullState,
                                onLoadNextFloor = onLoadNextFloor,
                                labels = nextFooterLabels,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                                arrowBaseRotation = nextFloorFooterArrowRotation(horizontal = true, reverse = reverse),
                            )
                        }
                    }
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
    alignment: Alignment = Alignment.Center,
    imageModifier: Modifier = Modifier,
    placeholderMinHeight: Dp = 0.dp,
    placeholderModifier: Modifier? = null,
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
            alignment = alignment,
            modifier = modifier,
            imageModifier = imageModifier,
            placeholderMinHeight = placeholderMinHeight,
            placeholderModifier = placeholderModifier,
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
    alignment: Alignment,
    modifier: Modifier,
    imageModifier: Modifier,
    placeholderMinHeight: Dp,
    placeholderModifier: Modifier?,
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
    val placeholder = placeholderModifier ?: Modifier.fillMaxWidth().height(maxOf(160.dp, placeholderMinHeight))
    key(retryCount) {
        SubcomposeAsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alignment = alignment,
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
