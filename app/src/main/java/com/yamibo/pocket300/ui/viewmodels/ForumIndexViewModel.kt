package com.yamibo.pocket300.ui.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yamibo.pocket300.R
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheStore
import com.yamibo.pocket300.data.normalizeForumIndex
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.load
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class ForumIndexViewModel(
    private val cacheStore: ForumIndexCacheStore,
    initialAuthStateVersion: Int = 0,
    initialAuthScopeKey: String = GUEST_AUTH_SCOPE_KEY,
    private val emptyResponseErrorMessage: String = DEFAULT_EMPTY_RESPONSE_ERROR,
    private val fetchForumIndex: suspend () -> YamiboForumIndex = { api.forums.getForumIndex() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scopeOverride: CoroutineScope? = null,
) : ViewModel() {
    var index: YamiboForumIndex by mutableStateOf(DEFAULT_FORUM_INDEX)
        private set

    var statsLoaded by mutableStateOf(false)
        private set

    var loadError: String? by mutableStateOf(null)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private var currentAuthStateVersion = initialAuthStateVersion
    private var currentScopeKey = initialAuthScopeKey
    private var scopeGeneration = 0
    private var hasFreshNetworkData = false

    private var cacheLoadJob: Job? = null
    private var loadJob: Job? = null
    private var cacheWriteJob: Job? = null
    private val cacheWriteMutex = Mutex()
    private var refreshGeneration = 0

    init {
        loadCachedIndex(currentScopeKey, scopeGeneration)
        load(showRefreshIndicator = false)
    }

    fun onAuthStateChanged(authStateVersion: Int, authScopeKey: String) {
        if (authStateVersion == currentAuthStateVersion && authScopeKey == currentScopeKey) {
            return
        }
        val wasAuthenticated = currentScopeKey != GUEST_AUTH_SCOPE_KEY
        currentAuthStateVersion = authStateVersion
        currentScopeKey = authScopeKey
        val nextScopeGeneration = ++scopeGeneration
        hasFreshNetworkData = false
        statsLoaded = false
        index = DEFAULT_FORUM_INDEX
        loadError = null

        if (wasAuthenticated && authScopeKey == GUEST_AUTH_SCOPE_KEY) {
            cacheWriteJob = scope.launch {
                cacheWriteMutex.withLock {
                    withContext(ioDispatcher) {
                        cacheStore.clearAuthenticatedCaches()
                    }
                }
            }
        }
        loadCachedIndex(authScopeKey, nextScopeGeneration)
        load(showRefreshIndicator = false)
    }

    fun refresh(showRefreshIndicator: Boolean = true) {
        load(showRefreshIndicator)
    }

    private fun loadCachedIndex(scopeKey: String, expectedScopeGeneration: Int) {
        cacheLoadJob?.cancel()
        cacheLoadJob = scope.launch {
            val cached = withContext(ioDispatcher) {
                cacheStore.loadOrDefault(scopeKey)
            }
            if (expectedScopeGeneration == scopeGeneration && !hasFreshNetworkData) {
                index = cached
            }
        }
    }

    private fun load(showRefreshIndicator: Boolean) {
        loadJob?.cancel()
        val generation = ++refreshGeneration
        val expectedScopeKey = currentScopeKey
        val expectedScopeGeneration = scopeGeneration
        isRefreshing = showRefreshIndicator
        loadJob = scope.launch {
            try {
                when (val result = load { fetchForumIndex() }) {
                    is LoadState.Ready -> {
                        if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                            return@launch
                        }
                        val normalized = normalizeForumIndex(result.value)
                        if (normalized == null) {
                            loadError = emptyResponseErrorMessage
                            return@launch
                        }
                        index = normalized
                        statsLoaded = true
                        hasFreshNetworkData = true
                        loadError = null
                        persistIndexAsync(expectedScopeKey, normalized, generation, expectedScopeGeneration)
                    }
                    is LoadState.Failed -> {
                        if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                            return@launch
                        }
                        loadError = result.message
                    }
                    LoadState.Loading -> Unit
                }
            } finally {
                if (generation == refreshGeneration) {
                    isRefreshing = false
                }
            }
        }
    }

    private fun persistIndexAsync(
        scopeKey: String,
        normalized: YamiboForumIndex,
        generation: Int,
        expectedScopeGeneration: Int,
    ) {
        cacheWriteJob = scope.launch {
            cacheWriteMutex.withLock {
                if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                    return@withLock
                }
                withContext(ioDispatcher) {
                    cacheStore.save(scopeKey, normalized)
                }
            }
        }
    }

    internal suspend fun awaitRefreshForTest() {
        loadJob?.join()
    }

    internal suspend fun awaitPendingWork() {
        cacheLoadJob?.join()
        loadJob?.join()
        cacheWriteJob?.join()
    }

    companion object {
        internal const val DEFAULT_EMPTY_RESPONSE_ERROR = "未获取到有效板块数据"

        fun factory(
            context: Context,
            initialAuthStateVersion: Int,
            initialAuthScopeKey: String,
        ): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            val emptyErrorMessage = appContext.getString(R.string.home_forum_empty_error)
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(ForumIndexViewModel::class.java)) {
                        "Unsupported ViewModel class: ${modelClass.name}"
                    }
                    return ForumIndexViewModel(
                        cacheStore = ForumIndexCacheStore(appContext),
                        initialAuthStateVersion = initialAuthStateVersion,
                        initialAuthScopeKey = initialAuthScopeKey,
                        emptyResponseErrorMessage = emptyErrorMessage,
                    ) as T
                }
            }
        }
    }
}
