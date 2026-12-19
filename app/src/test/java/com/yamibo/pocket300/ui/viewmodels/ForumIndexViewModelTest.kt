package com.yamibo.pocket300.ui.viewmodels

import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumIndexViewModelTest {

    private fun memoryStore(): Pair<MutableMap<String, String>, ForumIndexCacheStore> {
        val storage = linkedMapOf<String, String>()
        val store = ForumIndexCacheStore(
            read = { key -> storage[key] },
            write = { key, value -> storage[key] = value },
            clearAuthScopes = { storage.keys.removeAll { it != GUEST_AUTH_SCOPE_KEY } },
        )
        return storage to store
    }

    private fun sampleIndex(
        vararg forumIds: Int,
        postCount: Int = 100,
        threadCount: Int = 20,
        todayPostCount: Int = 3,
    ) = YamiboForumIndex(
        categories = listOf(
            YamiboForumCategory(
                id = 2,
                name = "江湖",
                forums = forumIds.map { id ->
                    YamiboForum(
                        id = id,
                        name = "板块$id",
                        postCount = postCount,
                        threadCount = threadCount,
                        todayPostCount = todayPostCount,
                        description = "描述$id",
                    )
                },
            ),
        ),
    )

    @Test
    fun showsDefaultForumsImmediatelyAndUpdatesStatsWhenFetchSucceeds() = runBlocking {
        val (_, store) = memoryStore()
        val gate = CompletableDeferred<YamiboForumIndex>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = { gate.await() },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            assertEquals(DEFAULT_FORUM_INDEX, viewModel.index)
            assertFalse(viewModel.statsLoaded)
            assertNull(viewModel.loadError)

            val fresh = sampleIndex(5, 49)
            gate.complete(fresh)
            viewModel.awaitPendingWork()

            assertEquals(fresh, viewModel.index)
            assertTrue(viewModel.statsLoaded)
            assertNull(viewModel.loadError)
            assertEquals(
                listOf(5, 49),
                store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun slowerCacheReadDoesNotOverwriteFresherNetworkResult() = runBlocking {
        val storage = linkedMapOf<String, String>()
        val cacheReadStarted = CompletableDeferred<Unit>()
        val allowCacheRead = CompletableDeferred<Unit>()
        val seedStore = ForumIndexCacheStore(
            read = { storage[it] },
            write = { k, v -> storage[k] = v },
        )
        seedStore.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5, 16))

        val slowStore = ForumIndexCacheStore(
            read = { key ->
                cacheReadStarted.complete(Unit)
                runBlocking { allowCacheRead.await() }
                storage[key]
            },
            write = { k, v -> storage[k] = v },
        )
        val fresh = sampleIndex(5, 49, postCount = 999)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = slowStore,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = { fresh },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            cacheReadStarted.await()
            viewModel.awaitRefreshForTest()
            assertTrue(viewModel.statsLoaded)
            allowCacheRead.complete(Unit)
            viewModel.awaitPendingWork()

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)
            assertEquals(999, viewModel.index.categories.single().forums.first().postCount)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun emptyNetworkResponsePreservesCachedForumsAndReportsError() = runBlocking {
        val (_, store) = memoryStore()
        store.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5, 49))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = { YamiboForumIndex(emptyList()) },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertFalse(viewModel.statsLoaded)
            assertEquals(ForumIndexViewModel.DEFAULT_EMPTY_RESPONSE_ERROR, viewModel.loadError)
            assertEquals(
                listOf(5, 49),
                store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun deduplicatesIdsInNetworkResponseBeforeUpdatingStateAndCache() = runBlocking {
        val (_, store) = memoryStore()
        val duplicated = YamiboForumIndex(
            categories = listOf(
                YamiboForumCategory(
                    id = 2,
                    name = "江湖",
                    forums = listOf(
                        YamiboForum(5, "動漫區", 100, 10, 1, ""),
                        YamiboForum(5, "重复动漫区", 200, 20, 2, ""),
                    ),
                ),
                YamiboForumCategory(
                    id = 2,
                    name = "重复分类",
                    forums = listOf(YamiboForum(49, "文學區", 50, 5, 0, "")),
                ),
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = { duplicated },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()

            assertEquals(1, viewModel.index.categories.size)
            assertEquals(listOf(5), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun keepsPreviousStatsWhenRefreshFailsAfterInitialSuccess() = runBlocking {
        val (_, store) = memoryStore()
        val initial = sampleIndex(5, 49, postCount = 321)
        var shouldFail = false
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = {
                    if (shouldFail) throw IllegalStateException("网络中断")
                    initial
                },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()
            assertTrue(viewModel.statsLoaded)
            assertEquals(321, viewModel.index.categories.single().forums.first().postCount)

            shouldFail = true
            viewModel.refresh(showRefreshIndicator = true)
            viewModel.awaitPendingWork()

            assertTrue(viewModel.statsLoaded)
            assertFalse(viewModel.isRefreshing)
            assertEquals("网络中断", viewModel.loadError)
            assertEquals(321, viewModel.index.categories.single().forums.first().postCount)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun generationGuardPreventsStaleSlowRequestFromOverwritingNewerRefresh() = runBlocking {
        val (_, store) = memoryStore()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<YamiboForumIndex>()
        val secondStarted = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<YamiboForumIndex>()
        var callCount = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = {
                    when (++callCount) {
                        1 -> withContext(NonCancellable) {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                        }
                        else -> {
                            secondStarted.complete(Unit)
                            releaseSecond.await()
                        }
                    }
                },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            firstStarted.await()
            viewModel.refresh(showRefreshIndicator = true)
            secondStarted.await()
            assertTrue(viewModel.isRefreshing)

            // Second request finishes first with fresh data.
            val newer = sampleIndex(5, 49, postCount = 888)
            releaseSecond.complete(newer)
            viewModel.awaitPendingWork()
            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertFalse(viewModel.isRefreshing)

            // Stale first request finishes later with older data; must be ignored.
            releaseFirst.complete(sampleIndex(16, postCount = 111))
            scope.coroutineContext[Job]!!.children.forEach { it.join() }

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertEquals(888, viewModel.index.categories.single().forums.first().postCount)
            assertNull(viewModel.loadError)
            assertEquals(
                listOf(5, 49),
                store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun staleSlowRequestFailureDoesNotOverwriteNewerRefreshSuccess() = runBlocking {
        val (_, store) = memoryStore()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<YamiboForumIndex>()
        var callCount = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = {
                    when (++callCount) {
                        1 -> withContext(NonCancellable) {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                            throw IllegalStateException("旧请求超时")
                        }
                        else -> {
                            secondStarted.complete(Unit)
                            releaseSecond.await()
                        }
                    }
                },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            firstStarted.await()
            viewModel.refresh(showRefreshIndicator = true)
            secondStarted.await()

            releaseSecond.complete(sampleIndex(5, 49, postCount = 777))
            viewModel.awaitPendingWork()
            assertNull(viewModel.loadError)

            releaseFirst.complete(Unit)
            scope.coroutineContext[Job]!!.children.forEach { it.join() }

            assertNull(viewModel.loadError)
            assertFalse(viewModel.isRefreshing)
            assertEquals(777, viewModel.index.categories.single().forums.first().postCount)
        } finally {
            scope.cancel()
        }
    }

    @Test(timeout = 10_000)
    fun silentRefreshTakingOverManualRefreshClearsRefreshIndicator() = runBlocking {
        val (_, store) = memoryStore()
        val manualStarted = CompletableDeferred<Unit>()
        val manualGate = CompletableDeferred<YamiboForumIndex>()
        val silentGate = CompletableDeferred<YamiboForumIndex>()
        var callCount = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthScopeKey = GUEST_AUTH_SCOPE_KEY,
                fetchForumIndex = {
                    when (++callCount) {
                        1 -> sampleIndex(5)
                        2 -> {
                            manualStarted.complete(Unit)
                            manualGate.await()
                        }
                        else -> silentGate.await()
                    }
                },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()
            viewModel.refresh(showRefreshIndicator = true)
            manualStarted.await()
            assertTrue(viewModel.isRefreshing)

            viewModel.refresh(showRefreshIndicator = false)
            assertFalse(viewModel.isRefreshing)

            silentGate.complete(sampleIndex(5, 49))
            viewModel.awaitPendingWork()
            assertFalse(viewModel.isRefreshing)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun authStateChangeIsIdempotentAndIsolatesUserCachesOnLogout() = runBlocking {
        val (_, store) = memoryStore()
        store.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5))
        store.save("auth_userA", sampleIndex(5, 49, 30))

        var fetchCount = 0
        var shouldFail = false
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                initialAuthStateVersion = 1,
                initialAuthScopeKey = "auth_userA",
                fetchForumIndex = {
                    fetchCount++
                    if (shouldFail) throw IllegalStateException("离线")
                    sampleIndex(5, 49, 30, postCount = 500)
                },
                ioDispatcher = Dispatchers.Default,
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()
            assertEquals(1, fetchCount)
            assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)

            // Calling with same version and scope must be a no-op (no duplicate refresh).
            viewModel.onAuthStateChanged(authStateVersion = 1, authScopeKey = "auth_userA")
            viewModel.awaitPendingWork()
            assertEquals(1, fetchCount)

            // Logout while offline: must switch to guest cache, reset stats, and clear userA cache.
            shouldFail = true
            viewModel.onAuthStateChanged(authStateVersion = 2, authScopeKey = GUEST_AUTH_SCOPE_KEY)
            viewModel.awaitPendingWork()

            assertEquals(2, fetchCount)
            assertFalse(viewModel.statsLoaded)
            assertEquals("离线", viewModel.loadError)
            assertEquals(listOf(5), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("auth_userA"))
        } finally {
            scope.cancel()
        }
    }
}
