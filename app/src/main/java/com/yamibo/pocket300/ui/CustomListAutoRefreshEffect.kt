package com.yamibo.pocket300.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yamibo.pocket300.data.CustomListAutoRefreshScheduler
import com.yamibo.pocket300.data.CustomListAutoDownloadCoordinator
import com.yamibo.pocket300.data.CustomListDatabase
import com.yamibo.pocket300.data.CustomListRefreshMode
import com.yamibo.pocket300.data.CustomListRepository
import com.yamibo.pocket300.data.download.ThreadDownloadManager
import com.yamibo.pocket300.api.GetForumThreadsInput
import com.yamibo.pocket300.api.GetThreadPostsInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STARTUP_AUTO_REFRESH_DELAY_MS = 5_000L

@Composable
internal fun CustomListAutoRefreshEffect(enabled: Boolean = true) {
    if (!enabled) return
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val database = remember(context) { CustomListDatabase.getInstance(context) }
    val downloadRepository = remember(context) {
        ThreadDownloadManager.getInstance(context.applicationContext)
    }
    val autoDownloadCoordinator = remember(database, downloadRepository) {
        CustomListAutoDownloadCoordinator(
            database = database,
            downloadRepository = downloadRepository,
            loadThreadDetails = { threadId ->
                api.posts.getThreadPosts(GetThreadPostsInput(threadId)).thread
            },
        )
    }
    val repository = remember(database, autoDownloadCoordinator) {
        CustomListRepository(
            database = database,
            searchApi = api.search,
            loadSubforumIds = { forumId ->
                api.threads.getForumThreads(GetForumThreadsInput(forumId = forumId, page = 1, pageSize = 1))
                    .subforums.map { it.id }
            },
            onNewThreadsForAutoDownload = autoDownloadCoordinator::enqueueNewThreads,
        )
    }
    val scheduler = remember(database, repository) {
        CustomListAutoRefreshScheduler(
            loadLists = { withContext(Dispatchers.IO) { database.getLists() } },
            refresh = { list -> repository.refresh(list, CustomListRefreshMode.REGULAR) },
            loadSchedules = { withContext(Dispatchers.IO) { database.getAutoRefreshSchedules() } },
            loadListById = { id -> withContext(Dispatchers.IO) { database.getList(id) } },
        )
    }
    val scope = rememberCoroutineScope()

    DisposableEffect(lifecycleOwner, scheduler) {
        var refreshJob: Job? = null
        var hasStartedOnce = false

        fun startRefreshing() {
            if (refreshJob?.isActive != true) {
                val initialDelay = if (hasStartedOnce) 0L else STARTUP_AUTO_REFRESH_DELAY_MS
                hasStartedOnce = true
                refreshJob = scope.launch(Dispatchers.Default) {
                    if (initialDelay > 0L) delay(initialDelay)
                    scheduler.refreshContinuously()
                }
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> startRefreshing()
                Lifecycle.Event.ON_STOP -> refreshJob?.cancel()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startRefreshing()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            refreshJob?.cancel()
        }
    }
}
