package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.ReaderProgressStore
import com.yamibo.pocket300.ui.PostHtml
import com.yamibo.pocket300.ui.ReaderPreferences
import com.yamibo.pocket300.ui.rememberReaderFontFamily
import com.yamibo.pocket300.ui.components.PostAuthorAvatar
import com.yamibo.pocket300.ui.reader.ReaderNextFloorFooter
import com.yamibo.pocket300.ui.reader.ReaderNextFooterLabels
import com.yamibo.pocket300.ui.reader.TextReaderTapAction
import com.yamibo.pocket300.ui.reader.rememberReaderNextFloorPullController
import com.yamibo.pocket300.ui.reader.textReaderTapAction
import com.yamibo.pocket300.ui.theme.PocketMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderTextContent(
    content: ReaderContent,
    preferences: ReaderPreferences,
    scrollState: ScrollState,
    progressStore: ReaderProgressStore,
    attachmentUrls: List<String>,
    onLink: (String) -> Unit,
    onImageClick: ((String) -> Unit)?,
    onToggleControls: () -> Unit,
    onAuthorClick: (() -> Unit)? = null,
    hasNextFloor: Boolean = false,
    nextFloorNumber: Int? = null,
    switchingFloor: Boolean = false,
    floorNavigationReady: Boolean = false,
    onLoadNextFloor: (() -> Unit)? = null,
    nextFooterLabels: ReaderNextFooterLabels? = null,
) {
    PersistTextPosition(progressStore, content.thread.id, content.post.id, scrollState)
    val scope = rememberCoroutineScope()
    val toggleControls by rememberUpdatedState(onToggleControls)
    val currentLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    val currentHasNextFloor by rememberUpdatedState(hasNextFloor)
    val currentSwitchingFloor by rememberUpdatedState(switchingFloor)
    val pullController = rememberReaderNextFloorPullController(
        enabled = hasNextFloor && !switchingFloor && onLoadNextFloor != null,
        onLoadNextFloor = { currentLoadNextFloor?.invoke() },
    )
    val animatedPullDistance = animateFloatAsState(
        targetValue = pullController.pullState.pullDistancePx,
        animationSpec = PocketMotion.floatPullSpring(),
        label = "readerNextFloorPullOffset",
    )
    val bars = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
    val readerFontFamily = rememberReaderFontFamily(preferences.font, preferences.fontWeight)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(scrollState, preferences.tapNavigation) {
                awaitEachGesture {
                    awaitFirstDown()
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                        ?: return@awaitEachGesture
                    when (textReaderTapAction(up.position.x, up.position.y, size.width.toFloat(), size.height.toFloat(), preferences.tapNavigation)) {
                        TextReaderTapAction.SCROLL_UP -> scope.launch { scrollState.animateScrollBy(-size.height * 0.85f) }
                        TextReaderTapAction.SCROLL_DOWN -> {
                            if (!scrollState.canScrollForward && currentHasNextFloor && !currentSwitchingFloor) {
                                currentLoadNextFloor?.invoke()
                            } else {
                                scope.launch { scrollState.animateScrollBy(size.height * 0.85f) }
                            }
                        }
                        TextReaderTapAction.TOGGLE_CONTROLS -> toggleControls()
                        TextReaderTapAction.NONE -> Unit
                    }
                }
            }
            .nestedScroll(pullController.nestedScrollConnection)
            .verticalScroll(scrollState)
            .padding(top = bars.calculateTopPadding() + 64.dp, bottom = bars.calculateBottomPadding() + 112.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = preferences.contentWidth.maxWidthDp.dp)
                .fillMaxWidth()
                .graphicsLayer { translationY = -(animatedPullDistance.value * 0.35f) }
                .padding(horizontal = preferences.contentWidth.horizontalPaddingDp.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                content.thread.subject,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = readerFontFamily,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PostAuthorAvatar(
                    author = content.post.author,
                    size = 36.dp,
                    allowRemoteImage = content.source != ReaderContentSource.DOWNLOAD,
                    onClick = onAuthorClick,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            content.post.author.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (
                            shouldShowOriginalPosterBadge(
                                content.post,
                                content.thread.author.id,
                            )
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.thread_author_badge_op),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(
                                        horizontal = 6.dp,
                                        vertical = 2.dp,
                                    ),
                                )
                            }
                        }
                    }
                    Text(
                        content.post.createdAtText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        if (content.post.isOriginalPost) {
                            stringResource(R.string.reader_original_post)
                        } else {
                            stringResource(R.string.reader_floor, content.post.number)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(
                            horizontal = 10.dp,
                            vertical = 4.dp,
                        ),
                    )
                }
            }
            HorizontalDivider()
            SelectionContainer {
                val bodyStyle = MaterialTheme.typography.bodyLarge
                val readerTextStyle = remember(bodyStyle, preferences, readerFontFamily) {
                    bodyStyle.copy(
                        fontSize = preferences.fontSizeSp.sp,
                        lineHeight = (preferences.fontSizeSp * preferences.lineHeightMultiplier).sp,
                        fontFamily = readerFontFamily,
                        fontWeight = preferences.fontWeight.composeWeight,
                    )
                }
                PostHtml(
                    html = content.post.html,
                    threadId = content.post.threadId,
                    attachmentUrls = attachmentUrls,
                    onLink = onLink,
                    textStyle = readerTextStyle,
                    localImageUrls = content.localImageUrls,
                    allowRemoteImages = content.source != ReaderContentSource.DOWNLOAD,
                    onImageClick = onImageClick,
                    paragraphSpacing = preferences.paragraphSpacingDp.dp,
                    selectable = false,
                )
            }
            if (floorNavigationReady || switchingFloor) {
                ReaderNextFloorFooter(
                    hasNextFloor = hasNextFloor,
                    nextFloorNumber = nextFloorNumber,
                    switchingFloor = switchingFloor,
                    pullState = pullController.pullState,
                    onLoadNextFloor = onLoadNextFloor,
                    labels = nextFooterLabels,
                )
            }
        }
    }
}

internal val ScrollState.readerFraction: Float
    get() = if (maxValue in 1 until Int.MAX_VALUE) (value.toFloat() / maxValue).coerceIn(0f, 1f) else 0f

@Composable
private fun PersistTextPosition(store: ReaderProgressStore, threadId: Int, postId: Int, scroll: ScrollState) {
    var restored by remember(scroll, threadId, postId) { mutableStateOf(false) }
    LaunchedEffect(scroll, store, threadId, postId) {
        val saved = store.load(threadId, postId).textFraction
        val extent = snapshotFlow { scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
        scroll.scrollTo((extent * saved).roundToInt())
        restored = true
        snapshotFlow { scroll.readerFraction.takeUnless { scroll.isScrollInProgress } }.collectLatest { fraction ->
            if (fraction != null) {
                delay(250)
                store.saveText(threadId, postId, fraction)
            }
        }
    }
    DisposableEffect(scroll, store, threadId, postId) {
        onDispose {
            if (restored && scroll.maxValue in 1 until Int.MAX_VALUE) {
                store.saveText(threadId, postId, scroll.readerFraction)
            }
        }
    }
}
