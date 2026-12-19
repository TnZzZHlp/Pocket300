package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import com.yamibo.pocket300.ui.icons.AdminPanelSettings
import com.yamibo.pocket300.ui.icons.AutoStories
import com.yamibo.pocket300.ui.icons.Celebration
import com.yamibo.pocket300.ui.icons.EditNote
import com.yamibo.pocket300.ui.icons.ExpandMore
import com.yamibo.pocket300.ui.icons.Forum
import com.yamibo.pocket300.ui.icons.Headphones
import com.yamibo.pocket300.ui.icons.LiveTv
import com.yamibo.pocket300.ui.icons.LocalCafe
import com.yamibo.pocket300.ui.icons.MenuBook
import com.yamibo.pocket300.ui.icons.Palette
import com.yamibo.pocket300.ui.icons.ShoppingBag
import com.yamibo.pocket300.ui.icons.SportsEsports
import com.yamibo.pocket300.ui.icons.Theaters
import com.yamibo.pocket300.ui.icons.Translate
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.ForumTopic
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.ui.tabContentPadding
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import com.yamibo.pocket300.ui.viewmodels.ForumIndexError
import com.yamibo.pocket300.ui.viewmodels.ForumIndexRefreshMode
import com.yamibo.pocket300.ui.viewmodels.ForumIndexViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun ForumIndexScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    scrollToTopTrigger: Int = 0,
    onForum: (YamiboForum) -> Unit,
    onSearch: (() -> Unit)?,
) {
    val applicationContext = LocalContext.current.applicationContext
    val viewModelFactory = remember(applicationContext) {
        ForumIndexViewModel.factory(context = applicationContext)
    }
    val viewModel: ForumIndexViewModel = viewModel(factory = viewModelFactory)
    val listState = remember { LazyListState() }
    val coroutineScope = rememberCoroutineScope()
    var lastHandledScrollToTopTrigger by rememberSaveable { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger != lastHandledScrollToTopTrigger) {
            lastHandledScrollToTopTrigger = scrollToTopTrigger
            listState.animateScrollToItem(0)
        }
    }
    val resolvedErrorMessage = when (val error = viewModel.loadError) {
        null -> null
        ForumIndexError.EmptyResponse -> stringResource(R.string.home_forum_empty_error)
        ForumIndexError.AuthMismatch -> stringResource(R.string.home_forum_auth_mismatch_error)
        is ForumIndexError.Message -> error.text.ifBlank { stringResource(R.string.load_failed_title) }
    }
    ScreenScaffold(
        title = stringResource(R.string.home_title),
        onRefresh = { viewModel.refresh(ForumIndexRefreshMode.PULL_TO_REFRESH) },
        isRefreshing = viewModel.isRefreshing,
        onSearch = onSearch,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
    ) { padding ->
        ForumIndexContent(
            index = viewModel.index,
            cacheLoaded = viewModel.cacheLoaded,
            statsLoaded = viewModel.statsLoaded,
            loadError = resolvedErrorMessage,
            isRetrying = viewModel.isRetrying || viewModel.isRefreshing,
            onRetry = { viewModel.refresh(ForumIndexRefreshMode.BANNER_RETRY) },
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            onForum = onForum,
            listState = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(tabContentPadding(padding)),
        )
    }
}

internal fun toggleCollapsedCategory(collapsedIds: Set<Int>, categoryId: Int): Set<Int> =
    if (categoryId in collapsedIds) collapsedIds - categoryId else collapsedIds + categoryId

private val forumIcons = arrayOfNulls<ImageVector>(ForumTopic.entries.size)

internal fun forumIconFor(forum: YamiboForum): ImageVector {
    val topic = when (forum.id) {
        16 -> ForumTopic.ADMIN
        370 -> ForumTopic.GUIDE
        5 -> ForumTopic.ANIME
        else -> forum.topic
    }
    return forumIcons[topic.ordinal] ?: when (topic) {
        ForumTopic.ADMIN -> Icons.Rounded.AdminPanelSettings
        ForumTopic.GUIDE -> Icons.AutoMirrored.Rounded.MenuBook
        ForumTopic.MANGA -> Icons.Rounded.AutoStories
        ForumTopic.ANIME -> Icons.Rounded.LiveTv
        ForumTopic.LITERATURE -> Icons.Rounded.EditNote
        ForumTopic.GAMES -> Icons.Rounded.SportsEsports
        ForumTopic.ART -> Icons.Rounded.Palette
        ForumTopic.FILM -> Icons.Rounded.Theaters
        ForumTopic.MUSIC -> Icons.Rounded.Headphones
        ForumTopic.TRANSLATION -> Icons.Rounded.Translate
        ForumTopic.MARKET -> Icons.Rounded.ShoppingBag
        ForumTopic.EVENTS -> Icons.Rounded.Celebration
        ForumTopic.CHAT -> Icons.Rounded.LocalCafe
        ForumTopic.OTHER -> Icons.Rounded.Forum
    }.also { forumIcons[topic.ordinal] = it }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ForumIndexContent(
    index: YamiboForumIndex,
    cacheLoaded: Boolean,
    statsLoaded: Boolean,
    loadError: String?,
    isRetrying: Boolean,
    onRetry: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onForum: (YamiboForum) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    var collapsedCategoryIds by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    val collapsedSet = remember(collapsedCategoryIds) { collapsedCategoryIds.toSet() }
    var savedFirstVisibleKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savedFirstVisibleOffset by rememberSaveable { mutableIntStateOf(0) }
    var scrollRestored by remember { mutableStateOf(savedFirstVisibleKey == null) }
    var userScrolled by remember { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    val placementSpec = if (reducedMotion) null else PocketMotion.offsetEnterTween()
    var displayedError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(loadError) {
        if (loadError != null) displayedError = loadError
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) userScrolled = true
            }
    }

    LaunchedEffect(cacheLoaded, statsLoaded, loadError, index, collapsedSet, userScrolled) {
        if (scrollRestored) return@LaunchedEffect
        val targetKey = savedFirstVisibleKey
        if (targetKey == null || userScrolled) {
            scrollRestored = true
            return@LaunchedEffect
        }
        if (!cacheLoaded && !statsLoaded) return@LaunchedEffect
        val targetIndex = findItemIndexByKey(index, collapsedSet, targetKey)
        if (targetIndex >= 0) {
            listState.scrollToItem(targetIndex, savedFirstVisibleOffset.coerceAtLeast(0))
            if (statsLoaded || (cacheLoaded && loadError != null)) {
                scrollRestored = true
            }
        } else if (statsLoaded || (cacheLoaded && loadError != null)) {
            scrollRestored = true
        }
    }

    LaunchedEffect(listState, scrollRestored) {
        if (!scrollRestored) return@LaunchedEffect
        snapshotFlow {
            val firstIndex = listState.firstVisibleItemIndex
            val firstItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIndex }
            (firstItem?.key?.toString()) to listState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect { (key, offset) ->
                if (key != null) {
                    savedFirstVisibleKey = key
                    savedFirstVisibleOffset = offset
                }
            }
    }

    Column(modifier = modifier) {
        AnimatedVisibility(
            visible = loadError != null && displayedError != null,
            enter = PocketMotion.searchBarEnter(reducedMotion),
            exit = PocketMotion.searchBarExit(reducedMotion),
        ) {
            displayedError?.let { message ->
                ForumIndexRefreshErrorBanner(
                    message = message,
                    retrying = isRetrying,
                    onRetry = onRetry,
                    modifier = Modifier.padding(
                        start = PocketSpacing.screen,
                        top = 12.dp,
                        end = PocketSpacing.screen,
                    ),
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = PocketSpacing.screen, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(PocketSpacing.itemGap),
        ) {
            index.categories.forEachIndexed { categoryIndex, category ->
                val collapsed = category.id in collapsedSet
                item(key = "category-${category.id}") {
                    CategoryHeader(
                        name = category.name,
                        count = category.forums.size,
                        collapsed = collapsed,
                        onToggle = {
                            collapsedCategoryIds = toggleCollapsedCategory(collapsedSet, category.id).toList()
                        },
                        modifier = Modifier
                            .animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = placementSpec)
                            .padding(top = if (categoryIndex == 0) 0.dp else 14.dp),
                    )
                }
                if (!collapsed) {
                    items(category.forums, key = { it.id }) { forum ->
                        ForumCard(
                            forum = forum,
                            statsLoaded = statsLoaded,
                            onClick = onForum,
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = PocketMotion.enterTween(),
                                    fadeOutSpec = PocketMotion.exitTween(),
                                    placementSpec = placementSpec,
                                )
                                .then(with(sharedTransitionScope) {
                                    Modifier.sharedBounds(
                                        rememberSharedContentState("forum-${forum.id}"),
                                        animatedVisibilityScope,
                                    )
                                }),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ForumIndexRefreshErrorBanner(
    message: String,
    retrying: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message.ifBlank { stringResource(R.string.load_failed_title) },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val retryLabel = stringResource(R.string.action_retry)
            val retryingLabel = stringResource(R.string.home_forum_retrying)
            TextButton(
                onClick = onRetry,
                enabled = !retrying,
                modifier = Modifier.semantics {
                    contentDescription = if (retrying) retryingLabel else retryLabel
                },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                if (retrying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}

@Composable
private fun CategoryHeader(
    name: String,
    count: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onToggle,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.home_forum_count, count),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val chevronRotation = animateFloatAsState(
                targetValue = if (collapsed) 0f else 180f,
                animationSpec = PocketMotion.enterTween(),
                label = "categoryChevronRotation",
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = stringResource(
                    if (collapsed) R.string.home_expand_category else R.string.home_collapse_category,
                    name,
                ),
                modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = chevronRotation.value },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ForumCard(
    forum: YamiboForum,
    statsLoaded: Boolean,
    onClick: (YamiboForum) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = { onClick(forum) },
        modifier = modifier.fillMaxWidth(),
        colors = pocketCardColors(),
        shape = MaterialTheme.shapes.medium,
        border = pocketCardBorder(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = forumIconFor(forum),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = forum.name,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (statsLoaded && forum.todayPostCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        TodayBadge(forum.todayPostCount)
                    }
                }
                if (forum.description.isNotBlank()) {
                    Text(
                        text = forum.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val statsLoadingDescription = stringResource(R.string.home_forum_stats_loading_description)
                Text(
                    text = if (statsLoaded) {
                        stringResource(
                            R.string.home_forum_stats,
                            formatCount(forum.threadCount),
                            formatCount(forum.postCount),
                        )
                    } else {
                        stringResource(R.string.home_forum_stats_placeholder)
                    },
                    modifier = if (statsLoaded) {
                        Modifier
                    } else {
                        Modifier.clearAndSetSemantics { text = AnnotatedString(statsLoadingDescription) }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun TodayBadge(count: Int) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = stringResource(R.string.home_today_badge, formatCount(count)),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

internal fun findItemIndexByKey(
    index: YamiboForumIndex,
    collapsedCategoryIds: Set<Int>,
    targetKey: String,
): Int {
    var cursor = 0
    for (category in index.categories) {
        if ("category-${category.id}" == targetKey) return cursor
        cursor++
        if (category.id !in collapsedCategoryIds) {
            for (forum in category.forums) {
                if (forum.id.toString() == targetKey) return cursor
                cursor++
            }
        }
    }
    return -1
}

private fun formatCount(value: Int): String = NumberFormat.getIntegerInstance().format(value)
