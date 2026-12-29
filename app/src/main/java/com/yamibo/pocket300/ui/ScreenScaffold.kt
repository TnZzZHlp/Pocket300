package com.yamibo.pocket300.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.yamibo.pocket300.ui.icons.ErrorOutline
import com.yamibo.pocket300.ui.icons.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.logging.AppLogger
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.PocketSpacing
import kotlinx.coroutines.CancellationException

internal const val ContentFadeInDurationMillis = PocketMotion.DurationEnter
internal const val ContentFadeOutDurationMillis = PocketMotion.DurationNavExit

internal val LocalScreenRefreshing = compositionLocalOf { false }

internal enum class PullRefreshIndicatorMode { DRAG, SPINNER, HIDDEN }

internal fun pullRefreshIndicatorMode(
    isRefreshing: Boolean,
    showRefreshSpinner: Boolean,
): PullRefreshIndicatorMode = when {
    !isRefreshing -> PullRefreshIndicatorMode.DRAG
    showRefreshSpinner -> PullRefreshIndicatorMode.SPINNER
    else -> PullRefreshIndicatorMode.HIDDEN
}

internal fun screenTopBarContainerColor(baseColor: Color, transparent: Boolean): Color =
    if (transparent) baseColor.copy(alpha = 0f) else baseColor

internal fun shouldShowScreenTopBarDivider(
    transparentTopBar: Boolean,
    overlappedFraction: Float,
    collapsedFraction: Float,
): Boolean = !transparentTopBar && overlappedFraction > 0.01f && collapsedFraction < 0.99f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    showRefreshSpinner: Boolean = true,
    onSearch: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onTopBarDoubleClick: (() -> Unit)? = null,
    transparentTopBar: () -> Boolean = { false },
    collapseTopBarOnScroll: Boolean = false,
    showTopBarDividerOnOverlap: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    titleProvider: (@Composable () -> String)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = if (collapseTopBarOnScroll) {
        TopAppBarDefaults.enterAlwaysScrollBehavior()
    } else {
        TopAppBarDefaults.pinnedScrollBehavior()
    }
    val currentTopBarDoubleClick by rememberUpdatedState(onTopBarDoubleClick)
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val transparent = transparentTopBar()
            val showTopBarDivider by remember(scrollBehavior, transparent) {
                derivedStateOf {
                    shouldShowScreenTopBarDivider(
                        transparentTopBar = transparent,
                        overlappedFraction = scrollBehavior.state.overlappedFraction,
                        collapsedFraction = scrollBehavior.state.collapsedFraction,
                    )
                }
            }
            val topBarContainerColor = screenTopBarContainerColor(
                baseColor = MaterialTheme.colorScheme.surface,
                transparent = transparent,
            )
            val topBarScrolledContainerColor = if (collapseTopBarOnScroll) {
                topBarContainerColor
            } else {
                screenTopBarContainerColor(
                    baseColor = MaterialTheme.colorScheme.surfaceContainer,
                    transparent = transparent,
                )
            }
            val topBarTitleAlpha = animateFloatAsState(
                targetValue = if (transparent) 0f else 1f,
                animationSpec = PocketMotion.enterTween(),
                label = "topBarTitleAlpha",
            )
            val topBarDividerAlpha = animateFloatAsState(
                targetValue = if (showTopBarDividerOnOverlap && showTopBarDivider) 1f else 0f,
                animationSpec = PocketMotion.enterTween(PocketMotion.DurationFast),
                label = "topBarDividerAlpha",
            )
            Column(Modifier.fillMaxWidth()) {
                TopAppBar(
                    modifier = if (onTopBarDoubleClick == null) {
                        Modifier
                    } else {
                        Modifier.pointerInput(scrollBehavior, collapseTopBarOnScroll) {
                            detectTapGestures(onDoubleTap = {
                                if (collapseTopBarOnScroll) {
                                    scrollBehavior.state.heightOffset = 0f
                                    scrollBehavior.state.contentOffset = 0f
                                }
                                currentTopBarDoubleClick?.invoke()
                            })
                        }
                    },
                    title = {
                        Text(
                            titleProvider?.invoke() ?: title,
                            modifier = Modifier.graphicsLayer { alpha = topBarTitleAlpha.value },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (onBack != null) IconButton(onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                        }
                    },
                    actions = {
                        actions()
                        if (onSearch != null) IconButton(onSearch) {
                            Icon(Icons.Rounded.Search, stringResource(R.string.search_action))
                        }
                        if (onSettings != null) {
                            IconButton(onSettings) {
                                Icon(Icons.Rounded.Settings, stringResource(R.string.settings_title))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = topBarContainerColor,
                        scrolledContainerColor = topBarScrolledContainerColor,
                    ),
                    scrollBehavior = scrollBehavior,
                )
                if (showTopBarDividerOnOverlap) {
                    HorizontalDivider(
                        modifier = Modifier.graphicsLayer { alpha = topBarDividerAlpha.value },
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        },
        bottomBar = bottomBar,
        floatingActionButton = floatingActionButton,
        content = { padding ->
            if (onRefresh == null) {
                content(padding)
            } else {
                val pullToRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        when (pullRefreshIndicatorMode(isRefreshing, showRefreshSpinner)) {
                            PullRefreshIndicatorMode.SPINNER -> Surface(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = padding.calculateTopPadding() + 40.dp)
                                    .size(40.dp),
                                shape = CircleShape,
                                color = PullToRefreshDefaults.indicatorContainerColor,
                                shadowElevation = PullToRefreshDefaults.Elevation,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = PullToRefreshDefaults.indicatorColor,
                                    )
                                }
                            }

                            PullRefreshIndicatorMode.DRAG -> PullToRefreshDefaults.Indicator(
                                state = pullToRefreshState,
                                isRefreshing = false,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = padding.calculateTopPadding()),
                            )

                            PullRefreshIndicatorMode.HIDDEN -> Unit
                        }
                    },
                ) {
                    CompositionLocalProvider(LocalScreenRefreshing provides isRefreshing) {
                        content(padding)
                    }
                }
            }
        },
    )
}

private enum class LoadContentPhase { LOADING, READY, FAILED }

private fun <T> LoadState<T>.toPhase(): LoadContentPhase = when (this) {
    LoadState.Loading -> LoadContentPhase.LOADING
    is LoadState.Ready -> LoadContentPhase.READY
    is LoadState.Failed -> LoadContentPhase.FAILED
}

@Composable
internal fun <T> LoadContent(
    state: LoadState<T>,
    padding: PaddingValues,
    onRetry: (() -> Unit)? = null,
    failureMessage: String = "",
    loading: @Composable () -> Unit = { Loading() },
    fadeContentChange: () -> Boolean = { true },
    content: @Composable (T) -> Unit,
) {
    var lastReady by remember { mutableStateOf<LoadState.Ready<T>?>(null) }
    if (state is LoadState.Ready) lastReady = state
    val latestState by rememberUpdatedState(state)

    AnimatedContent(
        targetState = state.toPhase(),
        modifier = Modifier.fillMaxSize().padding(padding),
        transitionSpec = {
            if (fadeContentChange()) {
                fadeIn(PocketMotion.enterTween(ContentFadeInDurationMillis)) togetherWith
                    fadeOut(PocketMotion.exitTween(ContentFadeOutDurationMillis))
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        label = "load-content",
    ) { phase ->
        Box(Modifier.fillMaxSize()) {
            when (phase) {
                LoadContentPhase.LOADING -> if (!LocalScreenRefreshing.current) loading()
                LoadContentPhase.FAILED -> ScrollableEmptyState(
                    title = stringResource(R.string.load_failed_title),
                    message = failureMessage,
                    icon = Icons.Rounded.ErrorOutline,
                    onRetry = onRetry,
                )
                LoadContentPhase.READY -> {
                    val ready = (latestState as? LoadState.Ready<T>) ?: lastReady
                    if (ready != null) content(ready.value)
                }
            }
        }
    }
}

@Composable
internal fun Loading(modifier: Modifier = Modifier) = Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    if (!LocalScreenRefreshing.current) CircularProgressIndicator()
}

@Composable
internal fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.Inbox,
    onRetry: (() -> Unit)? = null,
    actionLabel: String = stringResource(R.string.action_retry),
    secondaryAction: @Composable () -> Unit = {},
) = Box(
    modifier.fillMaxSize().padding(PocketSpacing.section),
    contentAlignment = Alignment.Center,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            modifier = Modifier.size(64.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (message.isNotBlank()) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        onRetry?.let {
            Button(onClick = it, modifier = Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                Text(actionLabel)
            }
        }
        secondaryAction()
    }
}

@Composable
internal fun ScrollableEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.Inbox,
    onRetry: (() -> Unit)? = null,
    actionLabel: String = stringResource(R.string.action_retry),
    secondaryAction: @Composable () -> Unit = {},
) = LazyColumn(modifier.fillMaxSize()) {
    item(key = "empty-state", contentType = "empty-state") {
        EmptyState(
            title = title,
            message = message,
            modifier = Modifier.fillParentMaxSize(),
            icon = icon,
            onRetry = onRetry,
            actionLabel = actionLabel,
            secondaryAction = secondaryAction,
        )
    }
}

internal suspend fun <T> load(block: suspend () -> T): LoadState<T> = try {
    LoadState.Ready(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    AppLogger.warn("ScreenLoad", error) { "Screen operation failed" }
    LoadState.Failed(error.message ?: "发生未知错误")
}
