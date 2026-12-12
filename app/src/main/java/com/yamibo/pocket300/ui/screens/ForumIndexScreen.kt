package com.yamibo.pocket300.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.ui.LoadContent
import com.yamibo.pocket300.ui.tabContentPadding
import com.yamibo.pocket300.ui.ScreenScaffold
import com.yamibo.pocket300.ui.components.ForumIndexLoadingSkeleton
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.pocketCardBorder
import com.yamibo.pocket300.ui.theme.pocketCardColors
import com.yamibo.pocket300.ui.theme.rememberReducedMotion
import com.yamibo.pocket300.ui.viewmodels.ForumIndexViewModel
import kotlinx.coroutines.launch
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun ForumIndexScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    authStateVersion: Int,
    scrollToTopTrigger: Int = 0,
    onForum: (YamiboForum) -> Unit,
    onSearch: (() -> Unit)?,
) {
    val viewModel: ForumIndexViewModel = viewModel()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(authStateVersion) {
        if (authStateVersion > 0) viewModel.refresh(showRefreshIndicator = false)
    }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) listState.animateScrollToItem(0)
    }
    ScreenScaffold(
        title = stringResource(R.string.home_title),
        onRefresh = { viewModel.refresh() },
        isRefreshing = viewModel.isRefreshing,
        onSearch = onSearch,
        onTopBarDoubleClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
    ) { padding ->
        LoadContent(
            viewModel.state,
            tabContentPadding(padding),
            onRetry = { viewModel.refresh(showRefreshIndicator = false) },
            loading = { ForumIndexLoadingSkeleton() },
        ) { index ->
            ForumIndexContent(
                index = index,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                onForum = onForum,
                listState = listState,
            )
        }
    }
}

internal fun toggleCollapsedCategory(collapsedIds: Set<Int>, categoryId: Int): Set<Int> =
    if (categoryId in collapsedIds) collapsedIds - categoryId else collapsedIds + categoryId

internal fun forumIconFor(forum: YamiboForum): ImageVector {
    when (forum.id) {
        16 -> return Icons.Rounded.AdminPanelSettings
        370 -> return Icons.AutoMirrored.Rounded.MenuBook
        5 -> return Icons.Rounded.LiveTv
    }
    val name = forum.name
    var best = forumIconRules.size
    for (offset in name.indices) {
        val candidates = forumKeywordBuckets[forumKeywordBucket(name[offset])] ?: continue
        for (candidate in candidates) {
            if (candidate.priority >= best) break
            val word = candidate.word
            val matches = if (word == "gal") name.regionMatches(offset, word, 0, 3, ignoreCase = true)
            else name.startsWith(word, offset)
            if (matches) {
                best = candidate.priority
                if (best == 0) return Icons.Rounded.AdminPanelSettings
                break
            }
        }
    }
    return if (best == forumIconRules.size) Icons.Rounded.Forum else forumIconRules[best].icon()
}

private class ForumIconRule(vararg val words: String, val icon: () -> ImageVector)
private class ForumKeyword(val priority: Int, val word: String)

private val forumIconRules = arrayOf(
    ForumIconRule("管理", "站务", "站務", "公告", "事务", "事務") { Icons.Rounded.AdminPanelSettings },
    ForumIconRule("指南", "帮助", "幫助", "新手", "指引", "教程") { Icons.AutoMirrored.Rounded.MenuBook },
    ForumIconRule("漫画", "漫畫", "连环画", "連環畫") { Icons.Rounded.AutoStories },
    ForumIconRule("动漫", "動漫", "动画", "動畫", "番剧", "番劇") { Icons.Rounded.LiveTv },
    ForumIconRule("文学", "文學", "小说", "小說", "同人", "文章", "原创", "原創") { Icons.Rounded.EditNote },
    ForumIconRule("游戏", "遊戲", "gal", "手游", "手遊") { Icons.Rounded.SportsEsports },
    ForumIconRule("图区", "圖區", "画廊", "畫廊", "美图", "美圖", "插画", "插畫", "绘图", "繪圖", "图片", "圖片") { Icons.Rounded.Palette },
    ForumIconRule("影视", "影視", "电影", "電影", "剧集", "劇集", "视频", "視頻") { Icons.Rounded.Theaters },
    ForumIconRule("音乐", "音樂", "音声", "音聲", "广播剧", "廣播劇", "歌曲") { Icons.Rounded.Headphones },
    ForumIconRule("翻译", "翻譯", "汉化", "漢化", "译作", "譯作", "资源", "資源") { Icons.Rounded.Translate },
    ForumIconRule("交易", "周边", "周邊", "二手", "代购", "代購", "市集") { Icons.Rounded.ShoppingBag },
    ForumIconRule("活动", "活動", "投票", "祭", "庆典", "慶典") { Icons.Rounded.Celebration },
    ForumIconRule("水区", "水區", "闲聊", "閒聊", "茶馆", "茶館", "海域", "杂谈", "雜談", "灌水") { Icons.Rounded.LocalCafe },
)

private fun forumKeywordBucket(first: Char): Int = if (first == 'G') 'g'.code else first.code and 255

private val forumKeywordBuckets = arrayOfNulls<Array<ForumKeyword>>(256).apply {
    forumIconRules.forEachIndexed { priority, rule ->
        for (word in rule.words) {
            val bucket = forumKeywordBucket(word[0])
            val keyword = ForumKeyword(priority, word)
            this[bucket] = this[bucket]?.plus(keyword) ?: arrayOf(keyword)
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ForumIndexContent(
    index: YamiboForumIndex,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onForum: (YamiboForum) -> Unit,
    listState: LazyListState,
) {
    var collapsedCategoryIds by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    val collapsedSet = remember(collapsedCategoryIds) { collapsedCategoryIds.toSet() }
    val reducedMotion = rememberReducedMotion()
    val placementSpec = if (reducedMotion) null else PocketMotion.offsetEnterTween()
    LazyColumn(
        state = listState,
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
                    if (forum.todayPostCount > 0) {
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
                Text(
                    text = stringResource(
                        R.string.home_forum_stats,
                        formatCount(forum.threadCount),
                        formatCount(forum.postCount),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.home_open_forum, forum.name),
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

private fun formatCount(value: Int): String = NumberFormat.getIntegerInstance().format(value)
