package com.yamibo.pocket300.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yamibo.pocket300.BuildConfig
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.AppUpdateChecker
import com.yamibo.pocket300.api.AvailableAppUpdate
import com.yamibo.pocket300.api.GetThreadPostsInput
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.ThreadAuthorRepository
import com.yamibo.pocket300.data.ReadingHistoryDatabase
import com.yamibo.pocket300.data.download.ThreadDownloadManager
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

private val tabs = listOf(
    Tab("home", R.string.tab_forum, Icons.Rounded.Forum),
    Tab("list", R.string.tab_list, Icons.AutoMirrored.Rounded.List),
    Tab("favorites", R.string.tab_favorites, Icons.Rounded.Favorite),
    Tab("profile", R.string.tab_profile, Icons.Rounded.AccountCircle),
)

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
        var availableUpdate by remember { mutableStateOf<AvailableAppUpdate?>(null) }
        var updateBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val uriHandler = LocalUriHandler.current
        val entry by navController.currentBackStackEntryAsState()
        val route = entry?.destination?.route.orEmpty()
        val visibleTabs = remember(isAuthenticated, hasLocalCustomLists) {
            tabs.filter { isTabVisible(it.route, isAuthenticated, hasLocalCustomLists) }
        }
        val isTopLevel = visibleTabs.any { it.route == route }

        LaunchedEffect(Unit) {
            availableUpdate = AppUpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
        }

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
      Scaffold(
          modifier = Modifier.fillMaxSize(),
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          bottomBar = {
              AnimatedVisibility(
                  visible = isTopLevel,
                  enter = fadeIn(),
                  exit = fadeOut(),
              ) {
                  Column {
                      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                      NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                          visibleTabs.forEach { tab ->
                              NavigationBarItem(
                                  selected = route == tab.route,
                                  onClick = {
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
                                  },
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
          },
      ) { navigationPadding ->
        val contentBottomPadding = navigationContentBottomPadding(
            isTopLevel,
            navigationPadding.calculateBottomPadding(),
        )
        Box(Modifier.fillMaxSize()) {
        NavHost(
            navController,
            startDestination = "home",
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = contentBottomPadding),
        ) {
            composable("home") {
                ForumIndexScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    authStateVersion = authStateVersion,
                    scrollToTopTrigger = homeScrollToTop,
                    onForum = { navController.navigate("forum/${it.id}") },
                    onSearch = if (isAuthenticated) ({ navController.navigate("search") }) else null,
                )
            }
            composable("favorites") {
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
            }
            composable("list") {
                ListScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    scrollToTopTrigger = listScrollToTop,
                    canModifyAndSync = isAuthenticated,
                    onCreate = { navController.navigate("custom-list/new") },
                    onEdit = { navController.navigate("custom-list/$it/edit") },
                    onOpen = { navController.navigate("custom-list/$it") },
                )
            }
            composable("custom-list/new") {
                CustomListEditorScreen(
                    listId = null,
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
                route = "custom-list/{listId}",
                arguments = listOf(navArgument("listId") { type = NavType.LongType }),
            ) { backStack ->
                val listId = backStack.arguments?.getLong("listId") ?: return@composable
                CustomListDetailScreen(
                    listId = listId,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    canSyncAndEdit = isAuthenticated,
                    onBack = navController::navigateUp,
                    onEdit = { navController.navigate("custom-list/$listId/edit") },
                    onThread = { openThread(it.threadId, "thread/${it.threadId}") },
                )
            }
            composable(
                route = "custom-list/{listId}/edit",
                arguments = listOf(navArgument("listId") { type = NavType.LongType }),
            ) { backStack ->
                CustomListEditorScreen(
                    listId = backStack.arguments?.getLong("listId") ?: return@composable,
                    onBack = navController::navigateUp,
                    onSaved = { navController.navigateUp() },
                    onDeleted = { navController.popBackStack("list", inclusive = false) },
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
            composable("profile") {
                ProfileScreen(
                    scrollToTopTrigger = profileScrollToTop,
                    onAuthStateChanged = { authStateVersion++ },
                    onDownloads = { navController.navigate("downloads") },
                    onHistory = { navController.navigate("history") },
                    onSettings = { navController.navigate("settings") },
                )
            }
            composable("settings") {
                SettingsScreen(
                    colorTheme = colorTheme,
                    onColorThemeChange = { updated ->
                        colorTheme = updated
                        themePreferencesStore.save(updated)
                    },
                    onLogs = { navController.navigate("logs") },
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
                route = "reader/{threadId}/{postId}/{page}?offline={offline}",
                arguments = listOf(
                    navArgument("threadId") { type = NavType.IntType },
                    navArgument("postId") { type = NavType.IntType },
                    navArgument("page") { type = NavType.IntType },
                    navArgument("offline") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { backStack ->
                val offlineOnly = backStack.arguments?.getBoolean("offline") ?: false
                ReaderScreen(
                    threadId = backStack.arguments?.getInt("threadId") ?: return@composable,
                    postId = backStack.arguments?.getInt("postId") ?: return@composable,
                    initialPage = backStack.arguments?.getInt("page") ?: 1,
                    initialContent = readerContent,
                    offlineOnly = offlineOnly,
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
        val update = availableUpdate
        AnimatedVisibility(
            visible = update != null && !updateBannerDismissed && isTopLevel,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentBottomPadding + 12.dp, start = 16.dp, end = 16.dp),
        ) {
            if (update != null) {
                UpdateAvailablePill(
                    update = update,
                    onOpenRelease = { uriHandler.openUri(update.releaseUrl) },
                    onDismiss = { updateBannerDismissed = true },
                )
            }
        }
        }
      }
        }
        }
    }
}

@Composable
private fun UpdateAvailablePill(
    update: AvailableAppUpdate,
    onOpenRelease: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.inversePrimary,
            )
            Text(
                text = stringResource(R.string.update_available_message, update.tagName),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onOpenRelease,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.inversePrimary,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.update_available_action),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_dismiss),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                )
            }
        }
    }
}
