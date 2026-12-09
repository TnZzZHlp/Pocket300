package com.yamibo.pocket300.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import com.yamibo.pocket300.ui.icons.CollectionsBookmark
import androidx.compose.material.icons.rounded.Favorite
import com.yamibo.pocket300.ui.icons.Forum
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.BangumiApi
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.data.BangumiCollectionImporter
import com.yamibo.pocket300.data.BangumiSubjectBinding
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.ThreadAuthorRepository
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.ui.screens.BANGUMI_SEARCH_RESULT_KEY
import com.yamibo.pocket300.ui.screens.BangumiImportScreen
import com.yamibo.pocket300.ui.screens.BangumiSearchScreen
import com.yamibo.pocket300.ui.screens.CustomListDetailScreen
import com.yamibo.pocket300.ui.screens.CustomListEditorScreen
import com.yamibo.pocket300.ui.screens.DownloadsScreen
import com.yamibo.pocket300.ui.screens.FavoritesScreen
import com.yamibo.pocket300.ui.screens.ForumIndexScreen
import com.yamibo.pocket300.ui.screens.ForumScreen
import com.yamibo.pocket300.ui.screens.ListScreen
import com.yamibo.pocket300.ui.screens.LogScreen
import com.yamibo.pocket300.ui.screens.ProfileScreen
import com.yamibo.pocket300.ui.screens.ReaderContent
import com.yamibo.pocket300.ui.screens.ReaderContentSource
import com.yamibo.pocket300.ui.screens.ReaderScreen
import com.yamibo.pocket300.ui.screens.RatingsScreen
import com.yamibo.pocket300.ui.screens.ReadingHistoryScreen
import com.yamibo.pocket300.ui.screens.SearchScreen
import com.yamibo.pocket300.ui.screens.SettingsScreen
import com.yamibo.pocket300.ui.screens.ThreadScreen
import com.yamibo.pocket300.ui.screens.clearForumSnapshots
import com.yamibo.pocket300.ui.theme.PocketTheme

internal val api = Pocket300Application.api

private data class Tab(val route: String, @param:StringRes val label: Int, val icon: ImageVector)

private class OpeningCustomListHolder {
    var list: CustomThreadList? = null
}

private val tabs = listOf(
    Tab("home", R.string.tab_forum, Icons.Rounded.Forum),
    Tab("list", R.string.tab_list, Icons.Rounded.CollectionsBookmark),
    Tab("favorites", R.string.tab_favorites, Icons.Rounded.Favorite),
    Tab("profile", R.string.tab_profile, Icons.Rounded.AccountCircle),
)

/**
 * Keeps top-level tab screens clear of the navigation rail on wide windows. The rail already
 * draws behind the start system inset, so that inset is consumed here instead of padded twice.
 */
@Composable
private fun TabScreenFrame(railPadding: Dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(start = railPadding)
            .consumeWindowInsets(PaddingValues(start = railPadding)),
    ) {
        CompositionLocalProvider(LocalNavigationRailPadding provides railPadding, content = content)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Pocket300App() {
    val context = LocalContext.current
    val themePreferencesStore = remember(context) { AppThemePreferencesStore(context) }
    val historyDatabase = remember(context) { ReadingHistoryDatabase.getInstance(context) }
    val customListDatabase = remember(context) { CustomListDatabase.getInstance(context) }
    val isAuthenticated by api.auth.isAuthenticated.collectAsState()
    val customListCount by customListDatabase.listCount.collectAsState()
    val hasLocalCustomLists = customListCount > 0
    val threadAuthors = remember {
        ThreadAuthorRepository(loadAuthor = { threadId ->
            api.posts.getThreadPosts(GetThreadPostsInput(threadId)).thread.author
        })
    }
    val downloadManager = remember(context) {
        ThreadDownloadManager.getInstance(context.applicationContext)
    }
    LaunchedEffect(downloadManager) {
        downloadManager.resumePendingDownloads()
    }
    val readingHistory by historyDatabase.entries.collectAsState()
    val downloads by downloadManager.downloads.collectAsState()
    val completedDownloadThreadIds = remember(downloads) {
        completedThreadIds(downloads)
    }
    var colorTheme by rememberSaveable { mutableStateOf(themePreferencesStore.load()) }

    CustomListAutoRefreshEffect(enabled = isAuthenticated)

    PocketTheme(colorTheme = colorTheme) {
        val navController = rememberNavController()
        var authStateVersion by rememberSaveable { mutableIntStateOf(0) }
        var homeScrollToTop by rememberSaveable { mutableIntStateOf(0) }
        var listScrollToTop by rememberSaveable { mutableIntStateOf(0) }
        var favoritesScrollToTop by rememberSaveable { mutableIntStateOf(0) }
        var profileScrollToTop by rememberSaveable { mutableIntStateOf(0) }
        var readerContent by remember { mutableStateOf<ReaderContent?>(null) }
        val openingCustomList = remember { OpeningCustomListHolder() }
        val appUpdate = rememberAppUpdateState()
        var updateBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val entry by navController.currentBackStackEntryAsState()
        val route = entry?.destination?.route.orEmpty()
        val visibleTabs = remember(isAuthenticated) {
            tabs.filter { isTabVisible(it.route, isAuthenticated) }
        }
        val isTopLevel = visibleTabs.any { it.route == route }

        LaunchedEffect(authStateVersion) {
            if (authStateVersion > 0) clearForumSnapshots()
            runCatching { api.auth.getCurrentSession() }
        }

        LaunchedEffect(route, isAuthenticated, hasLocalCustomLists) {
            if (shouldRedirectUnauthorizedRoute(route, isAuthenticated, hasLocalCustomLists)) {
                val isOverlayRoute = route.startsWith("search") ||
                    route.startsWith("ratings/") ||
                    route == "custom-list/new" ||
                    route.endsWith("/edit")
                if (isOverlayRoute && navController.previousBackStackEntry != null) {
                    navController.navigateUp()
                } else {
                    val fallback = if (hasLocalCustomLists && route.startsWith("custom-list/")) {
                        "list"
                    } else {
                        "home"
                    }
                    navController.navigate(fallback) {
                        popUpTo("home") { saveState = false }
                        launchSingleTop = true
                    }
                }
            }
        }

        fun openThread(threadId: Int, route: String, autoResume: Boolean = false) {
            navController.navigate(
                resolveThreadNavigationRoute(
                    route = route,
                    lastReadFloor = readingHistory[threadId]?.lastReadFloor,
                    autoResume = autoResume,
                ),
            )
        }

        CompositionLocalProvider(
            LocalReadingHistory provides readingHistory,
            LocalThreadAuthors provides threadAuthors,
            LocalDownloadedThreadIds provides completedDownloadThreadIds,
        ) {
        SharedTransitionLayout {
      val sharedTransitionScope = this
      val navigationLayout = appNavigationLayoutFor(
          windowWidthClassFor(LocalWindowInfo.current.containerDpSize.width),
      )
      val useNavigationRail = navigationLayout == AppNavigationLayout.NAVIGATION_RAIL
      var bottomBarHeightPx by remember { mutableIntStateOf(0) }
      var navigationRailWidthPx by remember { mutableIntStateOf(0) }
      val density = LocalDensity.current
      val bottomBarPadding = if (useNavigationRail) 0.dp else with(density) { bottomBarHeightPx.toDp() }
      val navigationRailPadding = when {
          !useNavigationRail -> 0.dp
          navigationRailWidthPx > 0 -> with(density) { navigationRailWidthPx.toDp() }
          else -> 80.dp // Rail width before its first measurement.
      }

      fun onTabClick(tab: Tab) {
          if (shouldScrollTabToTopOnClick(route, tab.route)) {
              when (tab.route) {
                  "home" -> homeScrollToTop++
                  "list" -> listScrollToTop++
                  "favorites" -> favoritesScrollToTop++
                  "profile" -> profileScrollToTop++
              }
          } else {
              navController.navigate(tab.route) {
                  popUpTo("home") { saveState = true }
                  launchSingleTop = true
                  restoreState = true
              }
          }
      }

      Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background,
      ) {
        CompositionLocalProvider(LocalBottomBarPadding provides bottomBarPadding) {
        Box(Modifier.fillMaxSize()) {
        NavHost(
            navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(tween(240)) },
            exitTransition = { fadeOut(tween(180)) },
            popEnterTransition = { fadeIn(tween(240)) },
            popExitTransition = { fadeOut(tween(180)) },
        ) {
            composable("home") { TabScreenFrame(navigationRailPadding) {
                ForumIndexScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    authStateVersion = authStateVersion,
                    scrollToTopTrigger = homeScrollToTop,
                    onForum = { navController.navigate("forum/${it.id}") },
                    onSearch = if (isAuthenticated) ({ navController.navigate("search") }) else null,
                )
            } }
            composable("favorites") { TabScreenFrame(navigationRailPadding) {
                FavoritesScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    authStateVersion = authStateVersion,
                    scrollToTopTrigger = favoritesScrollToTop,
                    onThread = {
                        openThread(
                            it.threadId,
                            "thread/${it.threadId}?favoriteId=${it.favoriteId}",
                        )
                    },
                )
            } }
            composable("list") { TabScreenFrame(navigationRailPadding) {
                ListScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    scrollToTopTrigger = listScrollToTop,
                    canModifyAndSync = isAuthenticated,
                    onCreate = { navController.navigate("custom-list/new") },
                    onImportBangumi = { navController.navigate("bookshelf/import-bangumi") },
                    onEdit = { navController.navigate("custom-list/$it/edit") },
                    onDownload = {
                        openingCustomList.list = it
                        navController.navigate("custom-list/${it.id}?download=true")
                    },
                    onOpen = {
                        openingCustomList.list = it
                        navController.navigate("custom-list/${it.id}")
                    },
                )
            } }
            composable("bookshelf/import-bangumi") {
                val session = (context.applicationContext as Pocket300Application).bangumiSession
                val importer = remember(session, customListDatabase) {
                    BangumiCollectionImporter(
                        session = session,
                        database = customListDatabase,
                        loadForumIndex = { api.forums.getForumIndex() },
                    )
                }
                BangumiImportScreen(
                    session = session,
                    importer = importer,
                    onBack = navController::navigateUp,
                    onOpenSettings = { navController.navigate("settings") },
                    onImported = { navController.navigateUp() },
                )
            }
            composable("custom-list/new") { backStack ->
                val selectedBangumi by backStack.savedStateHandle
                    .getStateFlow<BangumiSubjectBinding?>(BANGUMI_SEARCH_RESULT_KEY, null)
                    .collectAsState()
                CustomListEditorScreen(
                    listId = null,
                    selectedBangumiBinding = selectedBangumi,
                    onConsumeSelectedBangumi = {
                        backStack.savedStateHandle.remove<BangumiSubjectBinding>(BANGUMI_SEARCH_RESULT_KEY)
                    },
                    onOpenBangumiSearch = { keyword ->
                        navController.navigate("bangumi/search?keyword=${Uri.encode(keyword.trim())}")
                    },
                    onBack = navController::navigateUp,
                    onSaved = { listId ->
                        navController.navigate("custom-list/$listId") {
                            popUpTo("custom-list/new") { inclusive = true }
                        }
                    },
                    onDeleted = navController::navigateUp,
                )
            }
            composable(
                route = "custom-list/{listId}?download={download}",
                arguments = listOf(
                    navArgument("listId") { type = NavType.LongType },
                    navArgument("download") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { backStack ->
                val listId = backStack.arguments?.getLong("listId") ?: return@composable
                CustomListDetailScreen(
                    listId = listId,
                    initialList = remember(backStack) { openingCustomList.list?.takeIf { it.id == listId } },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    canSyncAndEdit = isAuthenticated,
                    openDownloadDialog = backStack.arguments?.getBoolean("download") == true,
                    onBack = navController::navigateUp,
                    onEdit = { navController.navigate("custom-list/$listId/edit") },
                    onOpenSettings = { navController.navigate("settings") },
                    onThread = { openThread(it.threadId, "thread/${it.threadId}") },
                    onQuickReader = { thread, targetFloor, targetPostIndex, mode ->
                        readerContent = null
                        navController.navigate(
                            "reader/${thread.threadId}/0/1?offline=false" +
                                "&postIndex=$targetPostIndex&floor=$targetFloor&mode=${mode.name}&listId=$listId",
                        )
                    },
                )
            }
            composable(
                route = "custom-list/{listId}/edit",
                arguments = listOf(navArgument("listId") { type = NavType.LongType }),
            ) { backStack ->
                val selectedBangumi by backStack.savedStateHandle
                    .getStateFlow<BangumiSubjectBinding?>(BANGUMI_SEARCH_RESULT_KEY, null)
                    .collectAsState()
                CustomListEditorScreen(
                    listId = backStack.arguments?.getLong("listId") ?: return@composable,
                    selectedBangumiBinding = selectedBangumi,
                    onConsumeSelectedBangumi = {
                        backStack.savedStateHandle.remove<BangumiSubjectBinding>(BANGUMI_SEARCH_RESULT_KEY)
                    },
                    onOpenBangumiSearch = { keyword ->
                        navController.navigate("bangumi/search?keyword=${Uri.encode(keyword.trim())}")
                    },
                    onBack = navController::navigateUp,
                    onSaved = { navController.navigateUp() },
                    onDeleted = { navController.popBackStack("list", inclusive = false) },
                )
            }
            composable(
                route = "bangumi/search?keyword={keyword}",
                arguments = listOf(
                    navArgument("keyword") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { backStack ->
                val bangumiApi = remember { BangumiApi() }
                BangumiSearchScreen(
                    api = bangumiApi,
                    initialKeyword = backStack.arguments?.getString("keyword").orEmpty(),
                    onBack = navController::navigateUp,
                    onSelected = { selectedBinding ->
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set(BANGUMI_SEARCH_RESULT_KEY, selectedBinding)
                        navController.navigateUp()
                    },
                )
            }
            composable("history") {
                ReadingHistoryScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    onBack = navController::navigateUp,
                    onThread = {
                        openThread(it.threadId, "thread/${it.threadId}", autoResume = true)
                    },
                )
            }
            composable("downloads") {
                DownloadsScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    onBack = navController::navigateUp,
                    onOpen = { download ->
                        readerContent = null
                        navController.navigate("thread/${download.key.threadId}?offline=true")
                    },
                )
            }
            composable("profile") { TabScreenFrame(navigationRailPadding) {
                ProfileScreen(
                    scrollToTopTrigger = profileScrollToTop,
                    onAuthStateChanged = { authStateVersion++ },
                    onDownloads = { navController.navigate("downloads") },
                    onHistory = { navController.navigate("history") },
                    onSettings = { navController.navigate("settings") },
                )
            } }
            composable("settings") {
                SettingsScreen(
                    colorTheme = colorTheme,
                    onColorThemeChange = { updated ->
                        colorTheme = updated
                        themePreferencesStore.save(updated)
                    },
                    onLogs = { navController.navigate("logs") },
                    isCheckingForUpdate = appUpdate.isChecking,
                    onCheckForUpdate = appUpdate::checkManually,
                    onBack = navController::navigateUp,
                )
            }
            composable("logs") {
                LogScreen(onBack = navController::navigateUp)
            }
            composable(
                route = "search?forumId={forumId}",
                arguments = listOf(
                    navArgument("forumId") { type = NavType.IntType; defaultValue = 0 },
                ),
            ) {
                SearchScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    onBack = navController::navigateUp,
                    onThread = { openThread(it.id, "thread/${it.id}") },
                )
            }
            composable(
                route = "forum/{forumId}",
                arguments = listOf(navArgument("forumId") { type = NavType.IntType }),
            ) { backStack ->
                val forumId = backStack.arguments?.getInt("forumId") ?: return@composable
                ForumScreen(
                    forumId = forumId,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    authStateVersion = authStateVersion,
                    onBack = navController::navigateUp,
                    onForum = { navController.navigate("forum/$it") },
                    onSearch = if (isAuthenticated) {
                        { navController.navigate("search?forumId=$forumId") }
                    } else {
                        null
                    },
                    onThread = { openThread(it.id, "thread/${it.id}") },
                )
            }
            composable(
                route = "thread/{threadId}?floor={floor}&postId={postId}&page={page}" +
                    "&favoriteId={favoriteId}&offline={offline}",
                arguments = listOf(
                    navArgument("threadId") { type = NavType.IntType },
                    navArgument("floor") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("postId") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("page") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("favoriteId") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("offline") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { backStack ->
                val offlineOnly = backStack.arguments?.getBoolean("offline") ?: false
                ThreadScreen(
                    threadId = backStack.arguments?.getInt("threadId") ?: return@composable,
                    initialFloor = backStack.arguments?.getInt("floor") ?: 0,
                    initialPostId = backStack.arguments?.getInt("postId") ?: 0,
                    initialPage = backStack.arguments?.getInt("page") ?: 0,
                    initialFavoriteId = backStack.arguments?.getInt("favoriteId") ?: 0,
                    offlineOnly = offlineOnly,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    isAuthenticated = isAuthenticated,
                    onBack = navController::navigateUp,
                    onForum = { navController.navigate("forum/$it") },
                    onRatings = { threadId, postId -> navController.navigate("ratings/$threadId/$postId") },
                    onReader = { content, page ->
                        readerContent = content
                        val offline = content.source == ReaderContentSource.DOWNLOAD
                        navController.navigate(
                            "reader/${content.thread.id}/${content.post.id}/$page?offline=$offline",
                        )
                    },
                    onThread = {
                        navController.navigate(
                            "thread/${it.id}?postId=${it.postId ?: 0}" +
                                "&page=${it.page ?: 0}&offline=$offlineOnly",
                        )
                    },
                )
            }
            composable(
                route = "reader/{threadId}/{postId}/{page}?offline={offline}" +
                    "&postIndex={postIndex}&floor={floor}&mode={mode}&listId={listId}",
                arguments = listOf(
                    navArgument("threadId") { type = NavType.IntType },
                    navArgument("postId") { type = NavType.IntType },
                    navArgument("page") { type = NavType.IntType },
                    navArgument("offline") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument("postIndex") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument("floor") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument("mode") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("listId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                ),
            ) { backStack ->
                val offlineOnly = backStack.arguments?.getBoolean("offline") ?: false
                val modeArg = backStack.arguments?.getString("mode").orEmpty()
                val initialMode = ReaderMode.entries.firstOrNull { it.name.equals(modeArg, ignoreCase = true) }
                ReaderScreen(
                    threadId = backStack.arguments?.getInt("threadId") ?: return@composable,
                    postId = backStack.arguments?.getInt("postId") ?: return@composable,
                    initialPage = backStack.arguments?.getInt("page") ?: 1,
                    initialContent = readerContent,
                    offlineOnly = offlineOnly,
                    initialPostIndex = backStack.arguments?.getInt("postIndex") ?: 0,
                    initialFloor = backStack.arguments?.getInt("floor") ?: 0,
                    initialMode = initialMode,
                    bookshelfListId = backStack.arguments?.getLong("listId") ?: -1L,
                    onBack = navController::navigateUp,
                    onForum = { navController.navigate("forum/$it") },
                    onThread = {
                        navController.navigate(
                            "thread/${it.id}?postId=${it.postId ?: 0}" +
                                "&page=${it.page ?: 0}&offline=$offlineOnly",
                        )
                    },
                )
            }
            composable(
                route = "ratings/{threadId}/{postId}",
                arguments = listOf(
                    navArgument("threadId") { type = NavType.IntType },
                    navArgument("postId") { type = NavType.IntType },
                ),
            ) { backStack ->
                RatingsScreen(
                    threadId = backStack.arguments?.getInt("threadId") ?: return@composable,
                    postId = backStack.arguments?.getInt("postId") ?: return@composable,
                    onBack = navController::navigateUp,
                )
            }
        }
        val update = appUpdate.availableUpdate
        AnimatedVisibility(
            visible = update != null && !updateBannerDismissed && isTopLevel,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = 12.dp + if (useNavigationRail) {
                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    } else {
                        bottomBarPadding
                    },
                    start = navigationRailPadding + 16.dp,
                    end = 16.dp,
                ),
        ) {
            if (update != null) {
                UpdateAvailablePill(
                    update = update,
                    onShowDetails = appUpdate::showDetails,
                    onDismiss = { updateBannerDismissed = true },
                )
            }
        }
        AnimatedVisibility(
            visible = isTopLevel && !useNavigationRail,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(Modifier.onSizeChanged { bottomBarHeightPx = it.height }) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    visibleTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { onTabClick(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = isTopLevel && useNavigationRail,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight(),
        ) {
            Row(Modifier.fillMaxHeight().onSizeChanged { navigationRailWidthPx = it.width }) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Spacer(Modifier.height(8.dp))
                    visibleTabs.forEach { tab ->
                        NavigationRailItem(
                            selected = route == tab.route,
                            onClick = { onTabClick(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        }
        }
      }
        }
        }

        if (appUpdate.detailsVisible) {
            appUpdate.availableUpdate?.let { update ->
                AppUpdateDetailsSheet(update = update, onDismiss = appUpdate::dismissDetails)
            }
        }
    }
}
