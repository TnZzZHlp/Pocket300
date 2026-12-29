package com.yamibo.pocket300.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import com.yamibo.pocket300.ui.icons.CollectionsBookmark
import androidx.compose.material.icons.rounded.Favorite
import com.yamibo.pocket300.ui.icons.Forum
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.navigation.NavHostController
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
import com.yamibo.pocket300.ui.screens.MyRepliesScreen
import com.yamibo.pocket300.ui.screens.NotificationsScreen
import com.yamibo.pocket300.ui.screens.PrivateMessageChatScreen
import com.yamibo.pocket300.ui.screens.PrivateMessagesScreen
import com.yamibo.pocket300.ui.screens.ProfileScreen
import com.yamibo.pocket300.ui.screens.ReaderContent
import com.yamibo.pocket300.ui.screens.ReaderContentSource
import com.yamibo.pocket300.ui.screens.ReaderScreen
import com.yamibo.pocket300.ui.screens.RatingsScreen
import com.yamibo.pocket300.ui.screens.ReadingHistoryScreen
import com.yamibo.pocket300.ui.screens.SearchScreen
import com.yamibo.pocket300.ui.screens.SettingsScreen
import com.yamibo.pocket300.ui.screens.StorageScreen
import com.yamibo.pocket300.ui.screens.SharedUserProfileCache
import com.yamibo.pocket300.ui.screens.SharedUserThreadsCache
import com.yamibo.pocket300.ui.screens.ThreadScreen
import com.yamibo.pocket300.ui.screens.UserProfileScreen
import com.yamibo.pocket300.ui.screens.UserThreadsScreen
import com.yamibo.pocket300.ui.screens.clearForumSnapshots
import com.yamibo.pocket300.ui.theme.PocketMotion
import com.yamibo.pocket300.ui.theme.PocketTheme
import com.yamibo.pocket300.ui.theme.ProvideReducedMotion
import com.yamibo.pocket300.ui.theme.rememberReducedMotion

internal val api = Pocket300Application.api

private data class Tab(val route: String, @param:StringRes val label: Int, val icon: ImageVector)

private class OpeningCustomListHolder {
    var list: CustomThreadList? = null
}

private class ReaderContentHolder {
    var content: ReaderContent? = null
}

private class StringRef(var value: String)

@Stable
private class TabScrollToTopState {
    var home by mutableIntStateOf(0)
    var list by mutableIntStateOf(0)
    var favorites by mutableIntStateOf(0)
    var profile by mutableIntStateOf(0)

    fun trigger(route: String) {
        when (route) {
            "home" -> home++
            "list" -> list++
            "favorites" -> favorites++
            "profile" -> profile++
        }
    }
}

private val tabs by lazy(LazyThreadSafetyMode.NONE) {
    listOf(
        Tab("home", R.string.tab_forum, Icons.Rounded.Forum),
        Tab("list", R.string.tab_list, Icons.Rounded.CollectionsBookmark),
        Tab("favorites", R.string.tab_favorites, Icons.Rounded.Favorite),
        Tab("profile", R.string.tab_profile, Icons.Rounded.AccountCircle),
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Pocket300App() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val themePreferencesStore = remember(appContext) { AppThemePreferencesStore(appContext) }
    val historyDatabase = remember(appContext) { ReadingHistoryDatabase.getInstance(appContext) }
    val customListDatabase = remember(appContext) { CustomListDatabase.getInstance(appContext) }
    val isAuthenticated by api.auth.isAuthenticated.collectAsState()
    val threadAuthors = remember {
        ThreadAuthorRepository(loadAuthor = { threadId ->
            api.posts.getThreadPosts(GetThreadPostsInput(threadId)).thread.author
        })
    }
    val downloadManager = remember(appContext) {
        ThreadDownloadManager.getInstance(appContext)
    }
    LaunchedEffect(downloadManager) {
        downloadManager.resumePendingDownloads()
    }
    val readingHistoryState = remember(historyDatabase) {
        ReadingHistoryState(historyDatabase.entries.value)
    }
    LaunchedEffect(historyDatabase, readingHistoryState) {
        historyDatabase.entries.collect { readingHistoryState.entries = it }
    }
    val downloadedThreadIdsState = remember(downloadManager) {
        DownloadedThreadIdsState(completedThreadIds(downloadManager.downloads.value))
    }
    LaunchedEffect(downloadManager, downloadedThreadIdsState) {
        downloadManager.downloads.collect { downloadedThreadIdsState.ids = completedThreadIds(it) }
    }
    var colorTheme by rememberSaveable { mutableStateOf(themePreferencesStore.load()) }

    CustomListAutoRefreshEffect(enabled = isAuthenticated)

    ProvideReducedMotion {
    PocketTheme(colorTheme = colorTheme) {
        val navController = rememberNavController()
        val lastHandledAuthScopeKey = remember { StringRef(api.auth.authScopeKey.value) }
        var authStateVersion by rememberSaveable { mutableIntStateOf(0) }
        val tabScrollToTop = remember { TabScrollToTopState() }
        val readerContentHolder = remember { ReaderContentHolder() }
        val openingCustomList = remember { OpeningCustomListHolder() }
        val appUpdate = rememberAppUpdateState()
        val bottomBarPaddingState = remember { BottomBarPaddingState() }

        LaunchedEffect(Unit) {
            api.auth.authScopeKey.collect { nextScopeKey ->
                if (nextScopeKey == lastHandledAuthScopeKey.value) return@collect
                val isColdStartUidResolution =
                    lastHandledAuthScopeKey.value.startsWith("auth_") && nextScopeKey.startsWith("uid_")
                lastHandledAuthScopeKey.value = nextScopeKey
                if (!isColdStartUidResolution) {
                    SharedUserProfileCache.clear()
                    SharedUserThreadsCache.clear()
                    clearForumSnapshots()
                    authStateVersion++
                }
            }
        }
        LaunchedEffect(authStateVersion) {
            if (authStateVersion > 0) clearForumSnapshots()
            runCatching { api.auth.getCurrentSession() }
        }
        LaunchedEffect(isAuthenticated, authStateVersion) {
            val scopeKey = authStateVersion * 2 + if (isAuthenticated) 1 else 0
            SharedUserProfileCache.setScope(scopeKey)
            SharedUserThreadsCache.setScope(scopeKey)
        }

        Pocket300AuthRedirectEffect(
            navController = navController,
            customListDatabase = customListDatabase,
            isAuthenticated = isAuthenticated,
        )

        val openThread = remember(navController, historyDatabase) {
            { threadId: Int, route: String, autoResume: Boolean ->
                navController.navigate(
                    resolveThreadNavigationRoute(
                        route = route,
                        lastReadFloor = historyDatabase.entries.value[threadId]?.lastReadFloor,
                        autoResume = autoResume,
                    ),
                )
            }
        }

        CompositionLocalProvider(
            LocalReadingHistoryState provides readingHistoryState,
            LocalThreadAuthors provides threadAuthors,
            LocalDownloadedThreadIdsState provides downloadedThreadIdsState,
            LocalBottomBarPaddingState provides bottomBarPaddingState,
        ) {
        SharedTransitionLayout {
            val sharedTransitionScope = this
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(Modifier.fillMaxSize()) {
                    NavHost(
                        navController,
                        startDestination = "home",
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = { fadeIn(PocketMotion.enterTween(PocketMotion.DurationNavEnter)) },
                        exitTransition = { fadeOut(PocketMotion.exitTween(PocketMotion.DurationNavExit)) },
                        popEnterTransition = { fadeIn(PocketMotion.enterTween(PocketMotion.DurationNavEnter)) },
                        popExitTransition = { fadeOut(PocketMotion.exitTween(PocketMotion.DurationNavExit)) },
                    ) {
                        composable("home") {
                            ForumIndexScreen(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                scrollToTopTrigger = tabScrollToTop.home,
                                onForum = { navController.navigate("forum/${it.id}") },
                                onSearch = if (isAuthenticated) ({ navController.navigate("search") }) else null,
                            )
                        }
                        composable("favorites") {
                            FavoritesScreen(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                authStateVersion = authStateVersion,
                                scrollToTopTrigger = tabScrollToTop.favorites,
                                onThread = {
                                    openThread(
                                        it.threadId,
                                        "thread/${it.threadId}?favoriteId=${it.favoriteId}",
                                        false,
                                    )
                                },
                            )
                        }
                        composable("list") {
                            ListScreen(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                scrollToTopTrigger = tabScrollToTop.list,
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
                        }
                        composable("bookshelf/import-bangumi") {
                            val session = (appContext as Pocket300Application).bangumiSession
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
                                onThread = { openThread(it.threadId, "thread/${it.threadId}", false) },
                                onQuickReader = { thread, targetFloor, targetPostIndex, mode ->
                                    readerContentHolder.content = null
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
                                    openThread(it.threadId, "thread/${it.threadId}", true)
                                },
                            )
                        }
                        composable("downloads") {
                            DownloadsScreen(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                onBack = navController::navigateUp,
                                onOpen = { download ->
                                    readerContentHolder.content = null
                                    navController.navigate("thread/${download.key.threadId}?offline=true")
                                },
                            )
                        }
                        composable("profile") {
                            ProfileRoute(
                                scrollToTopTrigger = tabScrollToTop.profile,
                                onAuthStateChanged = {
                                    if (api.auth.authScopeKey.value == lastHandledAuthScopeKey.value) {
                                        SharedUserProfileCache.clear()
                                        SharedUserThreadsCache.clear()
                                        clearForumSnapshots()
                                        authStateVersion++
                                    }
                                },
                                onDownloads = { navController.navigate("downloads") },
                                onHistory = { navController.navigate("history") },
                                onNotifications = {
                                    navController.navigate("notifications") { launchSingleTop = true }
                                },
                                onPrivateMessages = {
                                    navController.navigate("pm") { launchSingleTop = true }
                                },
                                onMyThreads = { session ->
                                    navController.navigate(
                                        "user-threads/${session.uid}?name=${Uri.encode(session.username)}" +
                                            "&avatar=${Uri.encode(session.avatarUrl)}",
                                    )
                                },
                                onMyReplies = { session ->
                                    navController.navigate("my-replies/${session.uid}") { launchSingleTop = true }
                                },
                                onSettings = { navController.navigate("settings") },
                            )
                        }
                        composable(
                            route = "my-replies/{uid}",
                            arguments = listOf(navArgument("uid") { type = NavType.IntType }),
                        ) { backStack ->
                            val uid = backStack.arguments?.getInt("uid") ?: return@composable
                            MyRepliesScreen(
                                uid = uid,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                onReply = { reply ->
                                    openThread(
                                        reply.threadId,
                                        "thread/${reply.threadId}?postId=${reply.postId ?: 0}",
                                        false,
                                    )
                                },
                                onBack = navController::navigateUp,
                            )
                        }
                        composable("notifications") {
                            NotificationsScreen(
                                onOpenTarget = { target ->
                                    openThread(
                                        target.threadId,
                                        "thread/${target.threadId}?postId=${target.postId ?: 0}",
                                        false,
                                    )
                                },
                                onAuthor = { author ->
                                    val uid = author.id ?: return@NotificationsScreen
                                    navController.navigate(
                                        "user/$uid?name=${Uri.encode(author.name)}" +
                                            "&avatar=${Uri.encode(author.avatarUrl.orEmpty())}&offline=false",
                                    )
                                },
                                onBack = navController::navigateUp,
                            )
                        }
                        composable("pm") {
                            PrivateMessagesScreen(
                                onConversation = { conversation ->
                                    navController.navigate(
                                        "pm/${conversation.peerUid}?name=${Uri.encode(conversation.peerName)}",
                                    ) { launchSingleTop = true }
                                },
                                onBack = navController::navigateUp,
                            )
                        }
                        composable(
                            route = "pm/{uid}?name={name}",
                            arguments = listOf(
                                navArgument("uid") { type = NavType.IntType },
                                navArgument("name") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                            ),
                        ) { backStack ->
                            val peerUid = backStack.arguments?.getInt("uid") ?: return@composable
                            if (peerUid <= 0) return@composable
                            PrivateMessageChatScreen(
                                peerUid = peerUid,
                                peerName = backStack.arguments?.getString("name").orEmpty(),
                                onBack = navController::navigateUp,
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                colorTheme = colorTheme,
                                onColorThemeChange = { updated ->
                                    colorTheme = updated
                                    themePreferencesStore.save(updated)
                                },
                                onStorage = {
                                    navController.navigate("storage") { launchSingleTop = true }
                                },
                                onLogs = { navController.navigate("logs") },
                                isCheckingForUpdate = appUpdate.isChecking,
                                onCheckForUpdate = appUpdate::checkManually,
                                onBack = navController::navigateUp,
                            )
                        }
                        composable("storage") {
                            StorageScreen(
                                onOpenDownloads = {
                                    navController.navigate("downloads") { launchSingleTop = true }
                                },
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
                                onThread = { openThread(it.id, "thread/${it.id}", false) },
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
                                onThread = { openThread(it.id, "thread/${it.id}", false) },
                                onNewThreadCreated = { createdTid -> openThread(createdTid, "thread/$createdTid", false) },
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
                                    readerContentHolder.content = content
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
                                onUserProfile = { author ->
                                    val uid = author.id ?: return@ThreadScreen
                                    if (uid > 0) {
                                        navController.navigate(
                                            "user/$uid?name=${Uri.encode(author.name)}" +
                                                "&avatar=${Uri.encode(author.avatarUrl.orEmpty())}" +
                                                "&offline=$offlineOnly",
                                        )
                                    }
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
                                initialContent = remember(backStack) { readerContentHolder.content },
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
                                onUserProfile = { author, profileOffline ->
                                    val uid = author.id ?: return@ReaderScreen
                                    if (uid > 0) {
                                        navController.navigate(
                                            "user/$uid?name=${Uri.encode(author.name)}" +
                                                "&avatar=${Uri.encode(author.avatarUrl.orEmpty())}" +
                                                "&offline=$profileOffline",
                                        )
                                    }
                                },
                            )
                        }
                        composable(
                            route = "user/{uid}?name={name}&avatar={avatar}&offline={offline}",
                            arguments = listOf(
                                navArgument("uid") { type = NavType.IntType },
                                navArgument("name") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                                navArgument("avatar") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                                navArgument("offline") {
                                    type = NavType.BoolType
                                    defaultValue = false
                                },
                            ),
                        ) { backStack ->
                            val uid = backStack.arguments?.getInt("uid") ?: return@composable
                            if (uid <= 0) return@composable
                            UserProfileScreen(
                                uid = uid,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                initialName = backStack.arguments?.getString("name").orEmpty(),
                                initialAvatarUrl = backStack.arguments?.getString("avatar").orEmpty(),
                                offlineOnly = backStack.arguments?.getBoolean("offline") ?: false,
                                onBack = navController::navigateUp,
                                onThread = { thread -> openThread(thread.id, "thread/${thread.id}", false) },
                                onSendMessage = { author ->
                                    val targetUid = author.id ?: return@UserProfileScreen
                                    navController.navigate(
                                        "pm/$targetUid?name=${Uri.encode(author.name)}",
                                    ) { launchSingleTop = true }
                                },
                            )
                        }
                        composable(
                            route = "user-threads/{uid}?name={name}&avatar={avatar}",
                            arguments = listOf(
                                navArgument("uid") { type = NavType.IntType },
                                navArgument("name") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                                navArgument("avatar") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                            ),
                        ) { backStack ->
                            val uid = backStack.arguments?.getInt("uid") ?: return@composable
                            if (uid <= 0) return@composable
                            UserThreadsScreen(
                                uid = uid,
                                title = stringResource(R.string.profile_my_threads),
                                authorName = backStack.arguments?.getString("name").orEmpty(),
                                authorAvatarUrl = backStack.arguments?.getString("avatar").orEmpty(),
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                                onBack = navController::navigateUp,
                                onThread = { thread -> openThread(thread.id, "thread/${thread.id}", false) },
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

                    Pocket300UpdateBanner(
                        navController = navController,
                        isAuthenticated = isAuthenticated,
                        appUpdate = appUpdate,
                        bottomBarPaddingState = bottomBarPaddingState,
                    )

                    Pocket300BottomBar(
                        navController = navController,
                        isAuthenticated = isAuthenticated,
                        sharedTransitionScope = sharedTransitionScope,
                        bottomBarPaddingState = bottomBarPaddingState,
                        onReselectTab = tabScrollToTop::trigger,
                    )
                }
            }
        }
        }

        Pocket300UpdateDetailsHost(appUpdate = appUpdate)
    }
    }
}

@Composable
private fun Pocket300AuthRedirectEffect(
    navController: NavHostController,
    customListDatabase: CustomListDatabase,
    isAuthenticated: Boolean,
) {
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val customListCount by customListDatabase.listCount.collectAsState()
    val hasLocalCustomLists = customListCount > 0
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
}

@Composable
private fun ProfileRoute(
    scrollToTopTrigger: Int,
    onAuthStateChanged: () -> Unit,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    onNotifications: () -> Unit,
    onPrivateMessages: () -> Unit,
    onMyThreads: (com.yamibo.pocket300.api.YamiboSession) -> Unit,
    onMyReplies: (com.yamibo.pocket300.api.YamiboSession) -> Unit,
    onSettings: () -> Unit,
) {
    val noticeCounts by api.noticeCounts.collectAsState()
    ProfileScreen(
        scrollToTopTrigger = scrollToTopTrigger,
        unreadNotificationsCount = noticeCounts.unreadNotifications,
        unreadPmCount = noticeCounts.newPm,
        onAuthStateChanged = onAuthStateChanged,
        onDownloads = onDownloads,
        onHistory = onHistory,
        onNotifications = onNotifications,
        onPrivateMessages = onPrivateMessages,
        onMyThreads = onMyThreads,
        onMyReplies = onMyReplies,
        onSettings = onSettings,
    )
}

@Composable
private fun BoxScope.Pocket300UpdateBanner(
    navController: NavHostController,
    isAuthenticated: Boolean,
    appUpdate: AppUpdateState,
    bottomBarPaddingState: BottomBarPaddingState,
) {
    val update = appUpdate.availableUpdate ?: return
    var updateBannerDismissed by rememberSaveable { mutableStateOf(false) }
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val isTopLevel = remember(route, isAuthenticated) {
        tabs.any { it.route == route && isTabVisible(it.route, isAuthenticated) }
    }
    val reducedMotion = rememberReducedMotion()
    AnimatedVisibility(
        visible = !updateBannerDismissed && isTopLevel,
        enter = if (reducedMotion) {
            fadeIn(PocketMotion.enterTween())
        } else {
            slideInVertically(PocketMotion.offsetEnterTween()) { it } + fadeIn(PocketMotion.enterTween())
        },
        exit = if (reducedMotion) {
            fadeOut(PocketMotion.exitTween())
        } else {
            slideOutVertically(PocketMotion.offsetExitTween()) { it } + fadeOut(PocketMotion.exitTween())
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottomBarPaddingState.padding + 12.dp, start = 16.dp, end = 16.dp),
    ) {
        UpdateAvailablePill(
            update = update,
            onShowDetails = appUpdate::showDetails,
            onDismiss = { updateBannerDismissed = true },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun BoxScope.Pocket300BottomBar(
    navController: NavHostController,
    isAuthenticated: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    bottomBarPaddingState: BottomBarPaddingState,
    onReselectTab: (String) -> Unit,
) {
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val visibleTabs = remember(isAuthenticated) {
        tabs.filter { isTabVisible(it.route, isAuthenticated) }
    }
    val isTopLevel = visibleTabs.any { it.route == route }
    val density = LocalDensity.current
    with(sharedTransitionScope) {
        AnimatedVisibility(
            visible = isTopLevel,
            enter = fadeIn(PocketMotion.enterTween(PocketMotion.DurationNavEnter)),
            exit = fadeOut(PocketMotion.exitTween(PocketMotion.DurationNavExit)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f),
        ) {
            val itemColors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(
                Modifier.onSizeChanged { size ->
                    val next = with(density) { size.height.toDp() }
                    if (bottomBarPaddingState.padding != next) {
                        bottomBarPaddingState.padding = next
                    }
                },
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    visibleTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                if (shouldScrollTabToTopOnClick(route, tab.route)) {
                                    onReselectTab(tab.route)
                                } else {
                                    navController.navigate(tab.route) {
                                        popUpTo("home") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                if (tab.route == "profile" && isAuthenticated) {
                                    ProfileTabIcon(tab.icon)
                                } else {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(stringResource(tab.label)) },
                            colors = itemColors,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileTabIcon(icon: ImageVector) {
    val noticeCounts by api.noticeCounts.collectAsState()
    val unreadBadge = noticeCounts.totalUnread
    if (unreadBadge > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(
                        if (unreadBadge > 99) "99+"
                        else unreadBadge.toString(),
                    )
                }
            },
        ) {
            Icon(icon, contentDescription = null)
        }
    } else {
        Icon(icon, contentDescription = null)
    }
}

@Composable
private fun Pocket300UpdateDetailsHost(appUpdate: AppUpdateState) {
    if (appUpdate.detailsVisible) {
        appUpdate.availableUpdate?.let { update ->
            AppUpdateDetailsSheet(update = update, onDismiss = appUpdate::dismissDetails)
        }
    }
}
