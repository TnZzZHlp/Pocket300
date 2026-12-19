package com.yamibo.pocket300.ui.viewmodels

import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboForumIndexResponse
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheCoordinator
import com.yamibo.pocket300.data.ForumIndexCacheStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumIndexViewModelTest {

    private fun memoryStore(): Pair<ConcurrentHashMap<String, String>, ForumIndexCacheStore> {
        val storage = ConcurrentHashMap<String, String>()
        val store = ForumIndexCacheStore(
            read = { key -> storage[key] },
            write = { key, value -> storage[key] = value },
            removeKeysMatching = { predicate -> storage.keys.removeIf(predicate) },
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

    private fun responseOf(
        index: YamiboForumIndex,
        scopeKey: String? = GUEST_AUTH_SCOPE_KEY,
        cookieScopeKey: String = GUEST_AUTH_SCOPE_KEY,
    ) = YamiboForumIndexResponse(
        index = index,
        resolvedScopeKey = scopeKey,
        cookieScopeKey = cookieScopeKey,
    )

    private inline fun withTestDispatchers(
        block: (mainScope: CoroutineScope, ioDispatcher: kotlinx.coroutines.ExecutorCoroutineDispatcher) -> Unit,
    ) {
        val mainDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val ioDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val mainScope = CoroutineScope(SupervisorJob() + mainDispatcher)
        try {
            block(mainScope, ioDispatcher)
        } finally {
            mainScope.cancel()
            mainDispatcher.close()
            ioDispatcher.close()
        }
    }

    @Test(timeout = 10_000)
    fun showsDefaultForumsImmediatelyAndUpdatesStatsWhenFetchSucceeds() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
            val gate = CompletableDeferred<YamiboForumIndexResponse>()

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
                fetchForumIndex = { gate.await() },
                scopeOverride = scope,
            )

            assertEquals(DEFAULT_FORUM_INDEX, viewModel.index)
            assertFalse(viewModel.statsLoaded)
            assertNull(viewModel.loadError)

            val fresh = sampleIndex(5, 49)
            gate.complete(responseOf(fresh))
            viewModel.awaitPendingWork()

            assertEquals(fresh, viewModel.index)
            assertTrue(viewModel.statsLoaded)
            assertNull(viewModel.loadError)
            assertEquals(
                listOf(5, 49),
                store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
        }
    }

    @Test(timeout = 10_000)
    fun slowerCacheReadDoesNotOverwriteFresherNetworkResult() = withTestDispatchers { scope, io ->
        runBlocking {
            val (storage, seedStore) = memoryStore()
            seedStore.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5, 16))
            val oldJsonSnapshot = storage[ForumIndexCacheStore.preferenceKey(GUEST_AUTH_SCOPE_KEY)]!!

            val cacheReadStarted = CompletableDeferred<Unit>()
            val allowCacheRead = CompletableDeferred<Unit>()
            val slowStore = ForumIndexCacheStore(
                read = {
                    cacheReadStarted.complete(Unit)
                    runBlocking { allowCacheRead.await() }
                    oldJsonSnapshot
                },
                write = { k, v -> storage[k] = v },
                removeKeysMatching = { predicate -> storage.keys.removeIf(predicate) },
            )
            val coordinator = ForumIndexCacheCoordinator(slowStore, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
            val fresh = sampleIndex(5, 49, postCount = 999)

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
                fetchForumIndex = { responseOf(fresh) },
                scopeOverride = scope,
            )

            cacheReadStarted.await()
            viewModel.awaitRefreshForTest()
            assertTrue(viewModel.statsLoaded)
            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))

            allowCacheRead.complete(Unit)
            viewModel.awaitPendingWork()

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)
            assertEquals(999, viewModel.index.categories.single().forums.first().postCount)
        }
    }

    @Test(timeout = 10_000)
    fun emptyNetworkResponsePreservesCachedForumsAndReportsTypedEmptyError() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            store.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5, 49))
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
                fetchForumIndex = { responseOf(YamiboForumIndex(emptyList())) },
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertFalse(viewModel.statsLoaded)
            assertEquals(ForumIndexError.EmptyResponse, viewModel.loadError)
            assertEquals(
                listOf(5, 49),
                store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
        }
    }

    @Test(timeout = 10_000)
    fun keepsPreviousStatsWhenRefreshFailsAfterInitialSuccess() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
            val initial = sampleIndex(5, 49, postCount = 321)
            var shouldFail = false

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
                fetchForumIndex = {
                    if (shouldFail) throw IllegalStateException("网络中断")
                    responseOf(initial)
                },
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()
            assertTrue(viewModel.statsLoaded)

            shouldFail = true
            viewModel.refresh(ForumIndexRefreshMode.PULL_TO_REFRESH)
            viewModel.awaitPendingWork()

            assertTrue(viewModel.statsLoaded)
            assertFalse(viewModel.isRefreshing)
            assertEquals(ForumIndexError.Message("网络中断"), viewModel.loadError)
            assertEquals(321, viewModel.index.categories.single().forums.first().postCount)
        }
    }

    @Test(timeout = 10_000)
    fun subsequentFailedRefreshDoesNotDropPersistenceOfPreviousSuccess() = withTestDispatchers { scope, io ->
        runBlocking {
            val (storage, baseStore) = memoryStore()
            val writeGate = CompletableDeferred<Unit>()
            val writeStarted = CompletableDeferred<Unit>()
            var writeCount = 0
            val gatedStore = ForumIndexCacheStore(
                read = { key -> storage[key] },
                write = { key, value ->
                    if (++writeCount == 1) {
                        writeStarted.complete(Unit)
                        runBlocking { writeGate.await() }
                    }
                    storage[key] = value
                },
                removeKeysMatching = { predicate -> storage.keys.removeIf(predicate) },
            )
            val coordinator = ForumIndexCacheCoordinator(gatedStore, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
            var callCount = 0
            val firstSuccess = sampleIndex(5, 49, postCount = 200)
            val secondSuccess = sampleIndex(5, 49, 30, postCount = 400)

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
                fetchForumIndex = {
                    when (++callCount) {
                        1 -> responseOf(firstSuccess)
                        2 -> responseOf(secondSuccess)
                        else -> throw IllegalStateException("第三次失败")
                    }
                },
                scopeOverride = scope,
            )

            // First write holds the coordinator mutex.
            writeStarted.await()

            // Second refresh succeeds and queues its write.
            viewModel.refresh(ForumIndexRefreshMode.SILENT)
            viewModel.awaitRefreshForTest()
            assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))

            // Third refresh starts and fails while second write is still waiting on mutex.
            viewModel.refresh(ForumIndexRefreshMode.SILENT)
            viewModel.awaitRefreshForTest()
            assertEquals(ForumIndexError.Message("第三次失败"), viewModel.loadError)

            // Release mutex; second successful result must still be persisted!
            writeGate.complete(Unit)
            viewModel.awaitPendingWork()

            assertEquals(
                listOf(5, 49, 30),
                baseStore.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
        }
    }

    @Test(timeout = 10_000)
    fun generationGuardPreventsStaleSlowRequestFromOverwritingNewerRefresh() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<YamiboForumIndexResponse>()
            val secondStarted = CompletableDeferred<Unit>()
            val releaseSecond = CompletableDeferred<YamiboForumIndexResponse>()
            var callCount = 0

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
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
                scopeOverride = scope,
            )

            firstStarted.await()
            viewModel.refresh(ForumIndexRefreshMode.PULL_TO_REFRESH)
            secondStarted.await()
            assertTrue(viewModel.isRefreshing)

            releaseSecond.complete(responseOf(sampleIndex(5, 49, postCount = 888)))
            viewModel.awaitPendingWork()
            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertFalse(viewModel.isRefreshing)

            releaseFirst.complete(responseOf(sampleIndex(16, postCount = 111)))
            scope.coroutineContext[Job]!!.children.filter { it.isActive }.forEach {
                // Only non-observer children finish; await specifically via a fresh turn.
            }
            viewModel.awaitPendingWork()

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertEquals(888, viewModel.index.categories.single().forums.first().postCount)
            assertNull(viewModel.loadError)
        }
    }

    @Test(timeout = 10_000)
    fun bannerRetrySetsRetryingWithoutPullToRefreshOverlayAndSilentTakeoverClearsBoth() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
                val retryStarted = CompletableDeferred<Unit>()
                val retryGate = CompletableDeferred<YamiboForumIndexResponse>()
                val silentGate = CompletableDeferred<YamiboForumIndexResponse>()
                var callCount = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authScopeFlow = authScope,
                    fetchForumIndex = {
                        when (++callCount) {
                            1 -> throw IllegalStateException("首次失败")
                            2 -> {
                                retryStarted.complete(Unit)
                                retryGate.await()
                            }
                            else -> silentGate.await()
                        }
                    },
                    scopeOverride = scope,
                )

                viewModel.awaitPendingWork()
                assertEquals(ForumIndexError.Message("首次失败"), viewModel.loadError)

                viewModel.refresh(ForumIndexRefreshMode.BANNER_RETRY)
                retryStarted.await()
                assertTrue(viewModel.isRetrying)
                assertFalse(viewModel.isRefreshing)

                viewModel.refresh(ForumIndexRefreshMode.SILENT)
                assertFalse(viewModel.isRetrying)
                assertFalse(viewModel.isRefreshing)

                silentGate.complete(responseOf(sampleIndex(5, 49)))
                viewModel.awaitPendingWork()
                assertNull(viewModel.loadError)
                assertFalse(viewModel.isRetrying)
                assertFalse(viewModel.isRefreshing)
            }
        }

    @Test(timeout = 10_000)
    fun mismatchedResponseScopeDoesNotPolluteOldScopeCache() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authScope = MutableStateFlow(GUEST_AUTH_SCOPE_KEY)
            var callCount = 0

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authScopeFlow = authScope,
                fetchForumIndex = {
                    when (++callCount) {
                        // Response belongs to uid_99 while authoritative scope is still guest.
                        1 -> responseOf(sampleIndex(5, 49, 30), scopeKey = "uid_99", cookieScopeKey = "auth_99")
                        else -> responseOf(sampleIndex(5), scopeKey = GUEST_AUTH_SCOPE_KEY)
                    }
                },
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()

            assertEquals(2, callCount)
            assertEquals(listOf(5), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertEquals(
                listOf(5),
                store.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
            )
            assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_99"))
        }
    }

    @Test(timeout = 10_000)
    fun authScopeFlowChangeClearsAuthCachesAndResetsIndexEvenWithoutComposeCallback() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                store.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5))
                store.save("uid_1", sampleIndex(5, 49, 30), cookieAliasScopeKey = "auth_u1")
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authScope = MutableStateFlow("uid_1")

                var fetchCount = 0
                var shouldFail = false
                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authScopeFlow = authScope,
                    initialAuthStateVersion = 1,
                    fetchForumIndex = {
                        fetchCount++
                        if (shouldFail) throw IllegalStateException("离线")
                        responseOf(sampleIndex(5, 49, 30, postCount = 500), scopeKey = "uid_1", cookieScopeKey = "auth_u1")
                    },
                    scopeOverride = scope,
                )

                viewModel.awaitPendingWork()
                assertEquals(1, fetchCount)
                assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))
                assertTrue(viewModel.statsLoaded)

                // Same authStateVersion is idempotent (no duplicate refresh).
                viewModel.onAuthStateVersionChanged(1)
                viewModel.awaitPendingWork()
                assertEquals(1, fetchCount)

                // Logout happens while offline via authScopeFlow directly (e.g., on ProfileScreen).
                shouldFail = true
                authScope.value = GUEST_AUTH_SCOPE_KEY
                // Wait for collector + switchScope jobs on mainScope.
                withContext(scope.coroutineContext) { Unit }
                viewModel.awaitPendingWork()

                assertEquals(2, fetchCount)
                assertFalse(viewModel.statsLoaded)
                assertEquals(ForumIndexError.Message("离线"), viewModel.loadError)
                assertEquals(listOf(5), viewModel.index.categories.single().forums.map(YamiboForum::id))
                assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_1"))
                assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("auth_u1"))
            }
        }
}
