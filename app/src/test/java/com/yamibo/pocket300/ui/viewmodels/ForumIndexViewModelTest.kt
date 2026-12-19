package com.yamibo.pocket300.ui.viewmodels

import com.yamibo.pocket300.api.YamiboForum
import com.yamibo.pocket300.api.YamiboForumCategory
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumIndexViewModelTest {

    @Test
    fun showsDefaultForumsImmediatelyAndUpdatesStatsWhenFetchSucceeds() {
        var persisted: String? = null
        val store = ForumIndexCacheStore(read = { persisted }, write = { persisted = it })
        val gate = CompletableDeferred<YamiboForumIndex>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                fetchForumIndex = { gate.await() },
                scopeOverride = scope,
            )

            assertEquals(DEFAULT_FORUM_INDEX, viewModel.index)
            assertFalse(viewModel.statsLoaded)
            assertNull(viewModel.loadError)

            val fresh = YamiboForumIndex(
                categories = listOf(
                    YamiboForumCategory(
                        id = 2,
                        name = "江湖",
                        forums = listOf(
                            YamiboForum(5, "動漫區", postCount = 100, threadCount = 20, todayPostCount = 3, description = "描述"),
                            YamiboForum(49, "文學區", postCount = 50, threadCount = 10, todayPostCount = 1, description = ""),
                        ),
                    ),
                ),
            )
            gate.complete(fresh)

            assertEquals(fresh, viewModel.index)
            assertTrue(viewModel.statsLoaded)
            assertNull(viewModel.loadError)
            assertEquals(listOf(5, 49), store.loadOrDefault().categories.single().forums.map(YamiboForum::id))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun keepsCachedForumsVisibleAndReportsErrorWhenFetchFailsThenRecoversOnRetry() {
        var persisted: String? = null
        val store = ForumIndexCacheStore(read = { persisted }, write = { persisted = it })
        val cached = YamiboForumIndex(
            categories = listOf(
                YamiboForumCategory(
                    id = 2,
                    name = "江湖",
                    forums = listOf(
                        YamiboForum(5, "動漫區", postCount = 10, threadCount = 2, todayPostCount = 1, description = ""),
                        YamiboForum(49, "文學區", postCount = 20, threadCount = 4, todayPostCount = 2, description = ""),
                    ),
                ),
            ),
        )
        store.save(cached)

        var shouldFail = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val viewModel = ForumIndexViewModel(
                cacheStore = store,
                fetchForumIndex = {
                    if (shouldFail) throw IllegalStateException("网络异常")
                    cached
                },
                scopeOverride = scope,
            )

            assertEquals(listOf(5, 49), viewModel.index.categories.single().forums.map(YamiboForum::id))
            assertFalse(viewModel.statsLoaded)
            assertEquals("网络异常", viewModel.loadError)

            shouldFail = false
            viewModel.refresh(showRefreshIndicator = false)

            assertTrue(viewModel.statsLoaded)
            assertNull(viewModel.loadError)
            assertEquals(10, viewModel.index.categories.single().forums.first().postCount)
        } finally {
            scope.cancel()
        }
    }
}
