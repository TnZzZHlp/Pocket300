package com.yamibo.pocket300.ui.viewmodels

import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboAuthState
import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboForumIndexResponse
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheCoordinator
import com.yamibo.pocket300.data.ForumIndexCacheStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
        cookieAliasScopeKey: String? = null,
    ) = YamiboForumIndexResponse(
        index = index,
        resolvedScopeKey = scopeKey,
        cookieAliasScopeKey = cookieAliasScopeKey,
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
            val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
            val gate = CompletableDeferred<YamiboForumIndexResponse>()

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authStateFlow = authState,
                fetchForumIndex = { gate.await() },
                scopeOverride = scope,
            )

            assertEquals(DEFAULT_FORUM_INDEX, viewModel.index)
            assertFalse(viewModel.statsLoaded)
            assertNull(viewModel.loadError)

            val fresh = sampleIndex(5, 49)
            gate.complete(responseOf(fresh))
            viewModel.awaitPendingWork()

            assertSame(fresh, viewModel.index)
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
            val callbackError = AtomicReference<Throwable?>(null)
            val slowStore = ForumIndexCacheStore(
                read = {
                    cacheReadStarted.complete(Unit)
                    runCatching {
                        runBlocking { withTimeout(5_000) { allowCacheRead.await() } }
                    }.onFailure { callbackError.compareAndSet(null, it) }.getOrThrow()
                    oldJsonSnapshot
                },
                write = { k, v -> storage[k] = v },
                removeKeysMatching = { predicate -> storage.keys.removeIf(predicate) },
            )
            try {
                val coordinator = ForumIndexCacheCoordinator(slowStore, io)
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
                val fresh = sampleIndex(5, 49, postCount = 999)

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = { responseOf(fresh) },
                    scopeOverride = scope,
                )

                cacheReadStarted.await()
                viewModel.awaitRefreshForTest()
                assertTrue(viewModel.statsLoaded)
                assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))

                allowCacheRead.complete(Unit)
                viewModel.awaitPendingWork()

                assertNull(callbackError.get())
                assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
                assertTrue(viewModel.statsLoaded)
                assertEquals(999, viewModel.index.categories.single().forums.first().postCount)
            } finally {
                allowCacheRead.complete(Unit)
            }
        }
    }

    @Test(timeout = 10_000)
    fun emptyNetworkResponsePreservesCachedForumsAndReportsTypedEmptyError() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            store.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5, 49))
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authStateFlow = authState,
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
    fun skipsEmptyCategoriesAndRejectsAnIndexWithNoResolvedForums() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val valid = sampleIndex(5, 49)
            val empty = sampleIndex()
            var next = YamiboForumIndex(empty.categories + valid.categories)
            val viewModel = ForumIndexViewModel(
                cacheCoordinator = ForumIndexCacheCoordinator(store, io),
                authStateFlow = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY)),
                fetchForumIndex = { responseOf(next) },
                scopeOverride = scope,
            )
            viewModel.awaitPendingWork()
            assertEquals(valid, viewModel.index)

            next = empty
            viewModel.refresh()
            viewModel.awaitPendingWork()
            assertEquals(ForumIndexError.EmptyResponse, viewModel.loadError)
            assertEquals(valid, viewModel.index)
            assertTrue(viewModel.statsLoaded)
        }
    }

    @Test(timeout = 10_000)
    fun keepsPreviousStatsWhenRefreshFailsAfterInitialSuccess() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
            val initial = sampleIndex(5, 49, postCount = 321)
            var shouldFail = false

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authStateFlow = authState,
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
    fun cancelsSupersededQueuedWritesButKeepsLatestSuccessAfterFailedRefresh() = withTestDispatchers { scope, io ->
        runBlocking {
            val (storage, baseStore) = memoryStore()
            val writeGate = CompletableDeferred<Unit>()
            val writeStarted = CompletableDeferred<Unit>()
            val callbackError = AtomicReference<Throwable?>(null)
            var writeCount = 0
            val gatedStore = ForumIndexCacheStore(
                read = { key -> storage[key] },
                write = { key, value ->
                    if (++writeCount == 1) {
                        writeStarted.complete(Unit)
                        runCatching {
                            runBlocking { withTimeout(5_000) { writeGate.await() } }
                        }.onFailure { callbackError.compareAndSet(null, it) }.getOrThrow()
                    }
                    storage[key] = value
                },
                removeKeysMatching = { predicate -> storage.keys.removeIf(predicate) },
            )
            try {
                val coordinator = ForumIndexCacheCoordinator(gatedStore, io)
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
                var callCount = 0
                val firstSuccess = sampleIndex(5, 49, postCount = 200)
                val queuedSuccess = sampleIndex(5, 49, 16, postCount = 300)
                val latestSuccess = sampleIndex(5, 49, 30, postCount = 400)

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        when (++callCount) {
                            1 -> responseOf(firstSuccess)
                            2 -> responseOf(queuedSuccess)
                            3 -> responseOf(latestSuccess)
                            else -> throw IllegalStateException("第四次失败")
                        }
                    },
                    scopeOverride = scope,
                )

                writeStarted.await()

                viewModel.refresh(ForumIndexRefreshMode.SILENT)
                viewModel.awaitRefreshForTest()
                assertEquals(queuedSuccess, viewModel.index)

                viewModel.refresh(ForumIndexRefreshMode.SILENT)
                viewModel.awaitRefreshForTest()
                assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))

                viewModel.refresh(ForumIndexRefreshMode.SILENT)
                viewModel.awaitRefreshForTest()
                assertEquals(ForumIndexError.Message("第四次失败"), viewModel.loadError)

                writeGate.complete(Unit)
                viewModel.awaitPendingWork()

                assertNull(callbackError.get())
                assertEquals(2, writeCount)
                assertEquals(
                    listOf(5, 49, 30),
                    baseStore.loadOrDefault(GUEST_AUTH_SCOPE_KEY).categories.single().forums.map(YamiboForum::id),
                )
            } finally {
                writeGate.complete(Unit)
            }
        }
    }

    @Test(timeout = 10_000)
    fun generationGuardPreventsStaleSlowRequestFromOverwritingNewerRefresh() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<YamiboForumIndexResponse>()
            val firstCompleted = CompletableDeferred<Unit>()
            val secondStarted = CompletableDeferred<Unit>()
            val releaseSecond = CompletableDeferred<YamiboForumIndexResponse>()
            var callCount = 0

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authStateFlow = authState,
                fetchForumIndex = {
                    when (++callCount) {
                        1 -> withContext(NonCancellable) {
                            try {
                                firstStarted.complete(Unit)
                                releaseFirst.await()
                            } finally {
                                firstCompleted.complete(Unit)
                            }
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
            firstCompleted.await()
            withContext(scope.coroutineContext) { Unit }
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
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
                val retryStarted = CompletableDeferred<Unit>()
                val retryGate = CompletableDeferred<YamiboForumIndexResponse>()
                val silentGate = CompletableDeferred<YamiboForumIndexResponse>()
                var callCount = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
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
    fun mismatchedResponseScopeRetriesOnceWithoutPollutingCacheAndStopsOnPersistentMismatch() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
                var callCount = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        callCount++
                        responseOf(sampleIndex(5, 49, 30), scopeKey = "uid_99", cookieAliasScopeKey = "auth_99")
                    },
                    scopeOverride = scope,
                )

                viewModel.awaitPendingWork()

                assertEquals(2, callCount)
                assertEquals(ForumIndexError.AuthMismatch, viewModel.loadError)
                assertFalse(viewModel.statsLoaded)
                assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault(GUEST_AUTH_SCOPE_KEY))
                assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_99"))
            }
        }

    @Test(timeout = 10_000)
    fun responseWithMissingIdentityDoesNotOverwriteCurrentIndexAndReportsAuthMismatch() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                store.save(GUEST_AUTH_SCOPE_KEY, sampleIndex(5))
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY))
                var callCount = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        callCount++
                        responseOf(sampleIndex(5, 49, 30), scopeKey = null)
                    },
                    scopeOverride = scope,
                )

                viewModel.awaitPendingWork()

                assertEquals(2, callCount)
                assertEquals(ForumIndexError.AuthMismatch, viewModel.loadError)
                assertFalse(viewModel.statsLoaded)
                assertEquals(listOf(5), viewModel.index.categories.single().forums.map(YamiboForum::id))
            }
        }

    @Test(timeout = 10_000)
    fun coldStartCookieAliasMismatchTriggersFullAccountSwitch() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            store.save("uid_1", sampleIndex(5, 49), cookieAliasScopeKey = "auth_cookie")
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authState = MutableStateFlow(YamiboAuthState("auth_cookie"))
            val firstGate = CompletableDeferred<YamiboForumIndexResponse>()
            var callCount = 0

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authStateFlow = authState,
                fetchForumIndex = {
                    if (++callCount == 1) {
                        firstGate.await()
                    } else {
                        responseOf(sampleIndex(30), scopeKey = "uid_2", cookieAliasScopeKey = "auth_cookie")
                    }
                },
                scopeOverride = scope,
            )

            viewModel.awaitCacheLoadForTest()
            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))

            authState.value = YamiboAuthState("uid_2")
            withContext(scope.coroutineContext) { Unit }
            viewModel.awaitPendingWork()

            assertEquals(listOf(30), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)
            assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_1"))
            assertEquals(listOf(30), store.loadOrDefault("uid_2").categories.single().forums.map(YamiboForum::id))
        }
    }

    @Test(timeout = 10_000)
    fun cookieToUidTransitionDoesNotKeepNetworkDataBelongingToDifferentUid() = withTestDispatchers { scope, io ->
        runBlocking {
            val (_, store) = memoryStore()
            val coordinator = ForumIndexCacheCoordinator(store, io)
            val authState = MutableStateFlow(YamiboAuthState("auth_cookie"))
            var callCount = 0

            val viewModel = ForumIndexViewModel(
                cacheCoordinator = coordinator,
                authStateFlow = authState,
                fetchForumIndex = {
                    if (++callCount == 1) {
                        responseOf(sampleIndex(5, 49), scopeKey = "uid_1")
                    } else {
                        responseOf(sampleIndex(30), scopeKey = "uid_2")
                    }
                },
                scopeOverride = scope,
            )

            viewModel.awaitPendingWork()
            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)

            authState.value = YamiboAuthState("uid_2")
            withContext(scope.coroutineContext) { Unit }
            viewModel.awaitPendingWork()

            assertEquals(2, callCount)
            assertEquals(listOf(30), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertTrue(viewModel.statsLoaded)
            assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("uid_1"))
        }
    }

    @Test(timeout = 10_000)
    fun oscillatingAuthScopeDuringFetchStopsAtAutoRefreshBudgetAndRecoversOnRealAuthChange() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY, explicitAuthEpoch = 0L))
                var callCount = 0
                var oscillate = true

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        callCount++
                        if (oscillate) {
                            val nextScope = if (authState.value.scopeKey == GUEST_AUTH_SCOPE_KEY) "uid_1" else GUEST_AUTH_SCOPE_KEY
                            authState.value = authState.value.copy(scopeKey = nextScope)
                            yield()
                            responseOf(sampleIndex(5), scopeKey = nextScope)
                        } else {
                            responseOf(sampleIndex(30), scopeKey = authState.value.scopeKey)
                        }
                    },
                    scopeOverride = scope,
                )

                viewModel.awaitPendingWork()

                assertEquals(2, callCount)
                assertEquals(ForumIndexError.AuthMismatch, viewModel.loadError)
                assertFalse(viewModel.statsLoaded)

                oscillate = false
                authState.value = YamiboAuthState("uid_2", explicitAuthEpoch = 1L)
                withContext(scope.coroutineContext) { Unit }
                viewModel.awaitPendingWork()

                assertEquals(3, callCount)
                assertNull(viewModel.loadError)
                assertTrue(viewModel.statsLoaded)
                assertEquals(listOf(30), viewModel.index.categories.single().forums.map(YamiboForum::id))
            }
        }

    @Test(timeout = 10_000)
    fun threeConsecutiveRealAuthTransitionsWhileFetchInFlightCompleteWithoutAuthMismatch() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authState = MutableStateFlow(YamiboAuthState(GUEST_AUTH_SCOPE_KEY, explicitAuthEpoch = 0L))
                val gates = List(3) { CompletableDeferred<YamiboForumIndexResponse>() }
                val started = List(3) { CompletableDeferred<Unit>() }
                var callCount = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        val current = ++callCount
                        if (current <= 3) {
                            started[current - 1].complete(Unit)
                            gates[current - 1].await()
                        } else {
                            responseOf(sampleIndex(5, 49), scopeKey = "uid_1")
                        }
                    },
                    scopeOverride = scope,
                )

                // guest -> uid_1 -> guest -> uid_1 while requests are in flight
                started[0].await()
                authState.value = YamiboAuthState("uid_1", explicitAuthEpoch = 1L)
                started[1].await()
                authState.value = YamiboAuthState(GUEST_AUTH_SCOPE_KEY, explicitAuthEpoch = 2L)
                started[2].await()
                authState.value = YamiboAuthState("uid_1", explicitAuthEpoch = 3L)

                withContext(scope.coroutineContext) { Unit }
                viewModel.awaitPendingWork()

                assertEquals(4, callCount)
                assertNull(viewModel.loadError)
                assertTrue(viewModel.statsLoaded)
                assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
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
                val authState = MutableStateFlow(YamiboAuthState("uid_1", explicitAuthEpoch = 1L))

                var fetchCount = 0
                var shouldFail = false
                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        fetchCount++
                        if (shouldFail) throw IllegalStateException("离线")
                        responseOf(sampleIndex(5, 49, 30, postCount = 500), scopeKey = "uid_1", cookieAliasScopeKey = "auth_u1")
                    },
                    scopeOverride = scope,
                )

                viewModel.awaitPendingWork()
                assertEquals(1, fetchCount)
                assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))
                assertTrue(viewModel.statsLoaded)

                shouldFail = true
                authState.value = YamiboAuthState(GUEST_AUTH_SCOPE_KEY, explicitAuthEpoch = 2L)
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

    @Test(timeout = 10_000)
    fun coldStartCookieAliasConflictWithUidOnlyResponseEvictsOldCacheAndConfirmsSession() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                store.save("uid_1", sampleIndex(5, 49, 30), cookieAliasScopeKey = "auth_cookie")
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authState = MutableStateFlow(YamiboAuthState("auth_cookie"))
                val releaseFirstFetch = CompletableDeferred<Unit>()
                var confirmCalls = 0
                var fetchCalls = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        val call = ++fetchCalls
                        if (call == 1) {
                            releaseFirstFetch.await()
                        }
                        // UID-only response for uid_2 (authState stays auth_cookie until confirmSession runs).
                        responseOf(sampleIndex(5, 77, postCount = 200), scopeKey = "uid_2", cookieAliasScopeKey = "auth_cookie")
                    },
                    confirmSession = {
                        confirmCalls++
                        // Simulate confirmation failing so authState remains auth_cookie;
                        // even then, uid_1's stale cached forums must have been evicted!
                        throw IllegalStateException("session confirm offline")
                    },
                    scopeOverride = scope,
                )

                try {
                    // Wait until the cached uid_1 forums are displayed via the stale auth_cookie alias.
                    while (!viewModel.cacheLoaded) {
                        kotlinx.coroutines.delay(5)
                    }
                    assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))
                    releaseFirstFetch.complete(Unit)
                    viewModel.awaitPendingWork()
                } finally {
                    releaseFirstFetch.complete(Unit)
                }

                assertEquals(1, confirmCalls)
                assertEquals(2, fetchCalls)
                // After evicting uid_1 and clearing the stale alias, the retry accepted uid_2's live data!
                assertEquals(listOf(5, 77), viewModel.index.categories.single().forums.map(YamiboForum::id))
                assertTrue(viewModel.statsLoaded)
                assertNull(viewModel.loadError)
                assertEquals("uid_2", store.loadWithScope("auth_cookie").resolvedScopeKey)
            }
        }

    @Test(timeout = 10_000)
    fun coldStartAuthChangedExceptionEvictsOldCacheClearsAliasAndConfirmsSession() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (_, store) = memoryStore()
                store.save("uid_1", sampleIndex(5, 49, 30), cookieAliasScopeKey = "auth_cookie")
                val coordinator = ForumIndexCacheCoordinator(store, io)
                val authState = MutableStateFlow(YamiboAuthState("auth_cookie"))
                val releaseFirstFetch = CompletableDeferred<Unit>()
                var confirmCalls = 0
                var fetchCalls = 0

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        val call = ++fetchCalls
                        if (call == 1) {
                            releaseFirstFetch.await()
                        }
                        throw com.yamibo.pocket300.api.YamiboApiException(
                            com.yamibo.pocket300.api.YamiboApiErrorCode.SERVER_ERROR,
                            "登录状态已变化，请重试",
                            serverCode = "auth_changed",
                        )
                    },
                    confirmSession = {
                        confirmCalls++
                        throw IllegalStateException("offline")
                    },
                    scopeOverride = scope,
                )

                try {
                    while (!viewModel.cacheLoaded) {
                        kotlinx.coroutines.delay(5)
                    }
                    assertEquals(listOf(5, 49, 30), viewModel.index.categories.single().forums.map(YamiboForum::id))
                    releaseFirstFetch.complete(Unit)
                    viewModel.awaitPendingWork()
                } finally {
                    releaseFirstFetch.complete(Unit)
                }

                assertEquals(2, confirmCalls)
                assertEquals(2, fetchCalls)
                assertEquals(DEFAULT_FORUM_INDEX, viewModel.index)
                assertFalse(viewModel.statsLoaded)
                assertEquals(ForumIndexError.AuthMismatch, viewModel.loadError)
                assertEquals(DEFAULT_FORUM_INDEX, store.loadOrDefault("auth_cookie"))
            }
        }

    @Test(timeout = 10_000)
    fun slowInFlightCacheReadCannotRepopulateIndexAfterColdStartAuthChangedEviction() =
        withTestDispatchers { scope, io ->
            runBlocking {
                val (backing, baseStore) = memoryStore()
                baseStore.save("uid_1", sampleIndex(5, 49, 30), cookieAliasScopeKey = "auth_cookie")
                val cacheReadEntered = CompletableDeferred<Unit>()
                val releaseCacheRead = CompletableDeferred<Unit>()
                var blockFirstRead = true
                val slowStore = ForumIndexCacheStore(
                    read = { key ->
                        if (blockFirstRead && key == ForumIndexCacheStore.aliasPreferenceKey("auth_cookie")) {
                            blockFirstRead = false
                            cacheReadEntered.complete(Unit)
                            runBlocking { releaseCacheRead.await() }
                        }
                        backing[key]
                    },
                    write = { key, value -> backing[key] = value },
                    removeKeysMatching = { predicate -> backing.keys.removeAll(predicate) },
                )
                val coordinator = ForumIndexCacheCoordinator(slowStore, io)
                val authState = MutableStateFlow(YamiboAuthState("auth_cookie"))
                val authChangedThrown = CompletableDeferred<Unit>()

                val viewModel = ForumIndexViewModel(
                    cacheCoordinator = coordinator,
                    authStateFlow = authState,
                    fetchForumIndex = {
                        cacheReadEntered.await()
                        authChangedThrown.complete(Unit)
                        throw com.yamibo.pocket300.api.YamiboApiException(
                            com.yamibo.pocket300.api.YamiboApiErrorCode.SERVER_ERROR,
                            "登录状态已变化，请重试",
                            serverCode = "auth_changed",
                        )
                    },
                    confirmSession = { throw IllegalStateException("offline") },
                    scopeOverride = scope,
                )

                try {
                    authChangedThrown.await()
                    // Give ViewModel a moment to process auth_changed and cancel/invalidate cacheLoadJob,
                    // then release the blocked slow cache read.
                    kotlinx.coroutines.delay(25)
                    releaseCacheRead.complete(Unit)
                    viewModel.awaitPendingWork()
                } finally {
                    releaseCacheRead.complete(Unit)
                }

                // Stale uid_1 cached forums MUST NOT repopulate the index!
                assertEquals(DEFAULT_FORUM_INDEX, viewModel.index)
                assertEquals(ForumIndexError.AuthMismatch, viewModel.loadError)
                assertEquals(DEFAULT_FORUM_INDEX, baseStore.loadOrDefault("auth_cookie"))
            }
        }
}
