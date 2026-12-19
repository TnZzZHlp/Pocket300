package com.yamibo.pocket300.ui.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yamibo.pocket300.Pocket300Application
import com.yamibo.pocket300.api.GUEST_AUTH_SCOPE_KEY
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboForumIndexResponse
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheCoordinator
import com.yamibo.pocket300.data.ForumIndexCacheStore
import com.yamibo.pocket300.data.normalizeForumIndex
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.load
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal sealed interface ForumIndexError {
    data object EmptyResponse : ForumIndexError
    data class Message(val text: String) : ForumIndexError
}

internal enum class ForumIndexRefreshMode {
    SILENT,
    PULL_TO_REFRESH,
    BANNER_RETRY,
}

internal class ForumIndexViewModel(
    private val cacheCoordinator: ForumIndexCacheCoordinator,
    private val authScopeFlow: StateFlow<String>,
    initialAuthStateVersion: Int = 0,
    private val fetchForumIndex: suspend () -> YamiboForumIndexResponse = {
        api.forums.getForumIndexWithAuth()
    },
    private val scopeOverride: CoroutineScope? = null,
) : ViewModel() {
    var index: YamiboForumIndex by mutableStateOf(DEFAULT_FORUM_INDEX)
        private set

    var cacheLoaded by mutableStateOf(false)
        private set

    var statsLoaded by mutableStateOf(false)
        private set

    var loadError: ForumIndexError? by mutableStateOf(null)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var isRetrying by mutableStateOf(false)
        private set

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private var currentAuthStateVersion = initialAuthStateVersion
    private var currentScopeKey = authScopeFlow.value
    private var scopeGeneration = 0
    private var hasFreshNetworkData = false

    private var cacheLoadJob: Job? = null
    private var loadJob: Job? = null
    private var cacheWriteJob: Job? = null
    private var refreshGeneration = 0
    private var lastSucceededGeneration = 0

    init {
        observeAuthScope()
        loadCachedIndex(currentScopeKey, scopeGeneration)
        load(ForumIndexRefreshMode.SILENT)
    }

    fun onAuthStateVersionChanged(authStateVersion: Int) {
        if (authStateVersion == currentAuthStateVersion) return
        currentAuthStateVersion = authStateVersion
        switchScope(authScopeFlow.value, forceReset = true)
    }

    fun refresh(mode: ForumIndexRefreshMode = ForumIndexRefreshMode.PULL_TO_REFRESH) {
        load(mode)
    }

    private fun observeAuthScope() {
        scope.launch {
            authScopeFlow.collect { nextScope ->
                if (nextScope == currentScopeKey) return@collect
                val isColdStartUidResolution =
                    currentScopeKey.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
                        nextScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX)
                if (isColdStartUidResolution) {
                    currentScopeKey = nextScope
                    if (!hasFreshNetworkData) {
                        loadCachedIndex(nextScope, scopeGeneration)
                    }
                } else {
                    switchScope(nextScope, forceReset = false)
                }
            }
        }
    }

    private fun switchScope(nextScope: String, forceReset: Boolean) {
        if (!forceReset && nextScope == currentScopeKey) return
        val previousScope = currentScopeKey
        currentScopeKey = nextScope
        val nextScopeGeneration = ++scopeGeneration
        hasFreshNetworkData = false
        cacheLoaded = false
        statsLoaded = false
        index = DEFAULT_FORUM_INDEX
        loadError = null
        lastSucceededGeneration = 0

        val switchedAwayFromAuth = previousScope != GUEST_AUTH_SCOPE_KEY &&
            nextScope != previousScope &&
            !(previousScope.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
                nextScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX))

        cacheLoadJob?.cancel()
        cacheLoadJob = scope.launch {
            if (switchedAwayFromAuth) {
                cacheCoordinator.clearAuthenticatedCaches()
            }
            val cached = cacheCoordinator.loadOrDefault(nextScope)
            if (nextScopeGeneration == scopeGeneration && !hasFreshNetworkData) {
                index = cached
                cacheLoaded = true
            }
        }
        load(ForumIndexRefreshMode.SILENT)
    }

    private fun loadCachedIndex(scopeKey: String, expectedScopeGeneration: Int) {
        cacheLoadJob?.cancel()
        cacheLoadJob = scope.launch {
            val cached = cacheCoordinator.loadOrDefault(scopeKey)
            if (expectedScopeGeneration == scopeGeneration && !hasFreshNetworkData) {
                index = cached
                cacheLoaded = true
            }
        }
    }

    private fun load(mode: ForumIndexRefreshMode) {
        loadJob?.cancel()
        val generation = ++refreshGeneration
        val expectedScopeGeneration = scopeGeneration
        isRefreshing = mode == ForumIndexRefreshMode.PULL_TO_REFRESH
        isRetrying = mode == ForumIndexRefreshMode.BANNER_RETRY
        loadJob = scope.launch {
            try {
                when (val result = load { fetchForumIndex() }) {
                    is LoadState.Ready -> {
                        if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                            return@launch
                        }
                        val response = result.value
                        val authoritativeScope = authScopeFlow.value
                        val responseScope = response.resolvedScopeKey
                        if (responseScope != null && !scopesCompatible(authoritativeScope, responseScope)) {
                            // Auth state changed in flight; reload for the authoritative identity instead of polluting cache.
                            switchScope(authoritativeScope, forceReset = true)
                            return@launch
                        }
                        val normalized = normalizeForumIndex(response.index)
                        if (normalized == null) {
                            loadError = ForumIndexError.EmptyResponse
                            return@launch
                        }
                        index = normalized
                        cacheLoaded = true
                        statsLoaded = true
                        hasFreshNetworkData = true
                        loadError = null
                        lastSucceededGeneration = generation

                        if (responseScope != null) {
                            persistIndexAsync(
                                scopeKey = responseScope,
                                normalized = normalized,
                                cookieAliasScopeKey = response.cookieScopeKey,
                                generation = generation,
                                expectedScopeGeneration = expectedScopeGeneration,
                            )
                        }
                    }
                    is LoadState.Failed -> {
                        if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                            return@launch
                        }
                        loadError = ForumIndexError.Message(result.message)
                    }
                    LoadState.Loading -> Unit
                }
            } finally {
                if (generation == refreshGeneration) {
                    isRefreshing = false
                    isRetrying = false
                }
            }
        }
    }

    private fun scopesCompatible(authoritativeScope: String, responseScope: String): Boolean {
        if (authoritativeScope == responseScope) return true
        return authoritativeScope.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
            responseScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX)
    }

    private fun persistIndexAsync(
        scopeKey: String,
        normalized: YamiboForumIndex,
        cookieAliasScopeKey: String?,
        generation: Int,
        expectedScopeGeneration: Int,
    ) {
        cacheWriteJob = scope.launch {
            if (generation < lastSucceededGeneration || expectedScopeGeneration != scopeGeneration) {
                return@launch
            }
            if (!scopesCompatible(authScopeFlow.value, scopeKey)) {
                return@launch
            }
            cacheCoordinator.save(
                scopeKey = scopeKey,
                index = normalized,
                cookieAliasScopeKey = cookieAliasScopeKey,
            )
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
        fun factory(
            context: Context,
            initialAuthStateVersion: Int,
        ): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            val coordinator = (appContext as? Pocket300Application)?.forumIndexCache
                ?: ForumIndexCacheCoordinator(ForumIndexCacheStore(appContext))
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(ForumIndexViewModel::class.java)) {
                        "Unsupported ViewModel class: ${modelClass.name}"
                    }
                    return ForumIndexViewModel(
                        cacheCoordinator = coordinator,
                        authScopeFlow = api.auth.authScopeKey,
                        initialAuthStateVersion = initialAuthStateVersion,
                    ) as T
                }
            }
        }
    }
}
