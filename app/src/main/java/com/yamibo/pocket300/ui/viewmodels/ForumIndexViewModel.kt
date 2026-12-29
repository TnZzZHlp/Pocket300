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
import com.yamibo.pocket300.api.YamiboApiException
import com.yamibo.pocket300.api.YamiboAuthState
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.api.YamiboForumIndexResponse
import com.yamibo.pocket300.data.DEFAULT_FORUM_INDEX
import com.yamibo.pocket300.data.ForumIndexCacheCoordinator
import com.yamibo.pocket300.data.ForumIndexCacheStore
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.api
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal sealed interface ForumIndexError {
    data object EmptyResponse : ForumIndexError
    data object AuthMismatch : ForumIndexError
    data class Message(val text: String) : ForumIndexError
}

internal enum class ForumIndexRefreshMode {
    SILENT,
    PULL_TO_REFRESH,
    BANNER_RETRY,
}

internal class ForumIndexViewModel(
    private val cacheCoordinator: ForumIndexCacheCoordinator,
    private val authStateFlow: StateFlow<YamiboAuthState>,
    private val fetchForumIndex: suspend () -> YamiboForumIndexResponse = {
        api.forums.getForumIndexWithAuth()
    },
    private val confirmSession: suspend () -> Unit = {},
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

    private var currentScopeKey = authStateFlow.value.scopeKey
    private var lastExplicitAuthEpoch = authStateFlow.value.explicitAuthEpoch
    private var displayedDataScopeKey: String? = null
    private var scopeGeneration = 0
    private var hasFreshNetworkData = false
    private var autoRefreshChainCount = 0
    private var fetchInFlight = false

    private var cacheLoadJob: Job? = null
    private var loadJob: Job? = null
    private var cacheWriteJob: Job? = null
    private var cacheLoadGeneration = 0
    private var refreshGeneration = 0
    private var lastSucceededGeneration = 0

    init {
        observeAuthScope()
        loadCachedIndex(currentScopeKey, scopeGeneration)
        load(ForumIndexRefreshMode.SILENT)
    }

    fun refresh(mode: ForumIndexRefreshMode = ForumIndexRefreshMode.PULL_TO_REFRESH) {
        if (mode != ForumIndexRefreshMode.SILENT) {
            autoRefreshChainCount = 0
        }
        load(mode)
    }

    private fun observeAuthScope() {
        scope.launch {
            authStateFlow.collect { nextState ->
                val nextScope = nextState.scopeKey
                val isExplicitAction = nextState.explicitAuthEpoch != lastExplicitAuthEpoch
                if (isExplicitAction) {
                    lastExplicitAuthEpoch = nextState.explicitAuthEpoch
                    autoRefreshChainCount = 0
                    if (nextScope != currentScopeKey) {
                        switchScope(nextScope, triggerRefresh = true)
                    } else {
                        load(ForumIndexRefreshMode.SILENT)
                    }
                    return@collect
                }
                if (nextScope == currentScopeKey) return@collect
                val isColdStartUidResolution =
                    currentScopeKey.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
                        nextScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX)
                val displayedMatchesTarget =
                    displayedDataScopeKey == null || displayedDataScopeKey == nextScope
                if (isColdStartUidResolution && displayedMatchesTarget) {
                    currentScopeKey = nextScope
                    if (!fetchInFlight) {
                        autoRefreshChainCount = 0
                    }
                    if (!hasFreshNetworkData && displayedDataScopeKey == null) {
                        loadCachedIndex(nextScope, scopeGeneration)
                    }
                } else if (fetchInFlight) {
                    if (autoRefreshChainCount < MAX_AUTO_REFRESH_CHAIN) {
                        autoRefreshChainCount++
                        switchScope(nextScope, triggerRefresh = true)
                    } else {
                        switchScope(nextScope, triggerRefresh = false)
                        loadError = ForumIndexError.AuthMismatch
                    }
                } else {
                    autoRefreshChainCount = 0
                    switchScope(nextScope, triggerRefresh = true)
                }
            }
        }
    }

    private fun switchScope(nextScope: String, triggerRefresh: Boolean) {
        val previousScope = currentScopeKey
        currentScopeKey = nextScope
        displayedDataScopeKey = null
        val nextScopeGeneration = ++scopeGeneration
        hasFreshNetworkData = false
        cacheLoaded = false
        statsLoaded = false
        index = DEFAULT_FORUM_INDEX
        loadError = null
        lastSucceededGeneration = 0

        val switchedAwayFromAuth = previousScope != GUEST_AUTH_SCOPE_KEY && nextScope != previousScope

        cacheLoadJob?.cancel()
        cacheLoadJob = scope.launch {
            if (switchedAwayFromAuth) {
                cacheCoordinator.clearAuthenticatedCaches()
            }
            val result = cacheCoordinator.loadWithScope(nextScope)
            if (nextScopeGeneration == scopeGeneration && !hasFreshNetworkData) {
                index = result.index
                displayedDataScopeKey = result.resolvedScopeKey
                cacheLoaded = true
            }
        }
        if (triggerRefresh) {
            load(ForumIndexRefreshMode.SILENT)
        } else {
            loadJob?.cancel()
            refreshGeneration++
            fetchInFlight = false
            isRefreshing = false
            isRetrying = false
        }
    }

    private fun loadCachedIndex(scopeKey: String, expectedScopeGeneration: Int) {
        cacheLoadJob?.cancel()
        val expectedCacheGeneration = ++cacheLoadGeneration
        cacheLoadJob = scope.launch {
            val result = cacheCoordinator.loadWithScope(scopeKey)
            if (
                expectedScopeGeneration == scopeGeneration &&
                expectedCacheGeneration == cacheLoadGeneration &&
                !hasFreshNetworkData
            ) {
                index = result.index
                displayedDataScopeKey = result.resolvedScopeKey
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
            fetchInFlight = true
            try {
                val result = try {
                    LoadState.Ready(fetchForumIndex())
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: YamiboApiException) {
                    if (error.serverCode == "auth_changed") {
                        if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                            return@launch
                        }
                        val authoritativeScope = authStateFlow.value.scopeKey
                        handleAuthMismatch(
                            isColdStartAliasConflict = authoritativeScope.startsWith(
                                ForumIndexCacheStore.COOKIE_SCOPE_PREFIX,
                            ),
                            authoritativeScope = authoritativeScope,
                            generation = generation,
                            expectedScopeGeneration = expectedScopeGeneration,
                        )
                        return@launch
                    }
                    LoadState.Failed(error.message ?: "请求失败")
                } catch (error: Exception) {
                    LoadState.Failed(error.message ?: error::class.java.simpleName)
                }
                when (result) {
                    is LoadState.Ready -> {
                        if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                            return@launch
                        }
                        val response = result.value
                        val authoritativeScope = authStateFlow.value.scopeKey
                        val responseScope = response.resolvedScopeKey
                        if (responseScope == null || !scopesCompatible(authoritativeScope, responseScope)) {
                            val isColdStartAliasConflict =
                                responseScope != null &&
                                    authoritativeScope.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
                                    responseScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX) &&
                                    displayedDataScopeKey != null &&
                                    displayedDataScopeKey != responseScope
                            handleAuthMismatch(
                                isColdStartAliasConflict = isColdStartAliasConflict,
                                authoritativeScope = authoritativeScope,
                                generation = generation,
                                expectedScopeGeneration = expectedScopeGeneration,
                            )
                            return@launch
                        }
                        // parseForumIndex already trims and deduplicates, but may retain empty categories.
                        val parsed = response.index
                        val normalized = if (parsed.categories.any { it.forums.isEmpty() }) {
                            YamiboForumIndex(parsed.categories.filter { it.forums.isNotEmpty() })
                        } else {
                            parsed
                        }
                        if (normalized.categories.isEmpty()) {
                            loadError = ForumIndexError.EmptyResponse
                            return@launch
                        }
                        index = normalized
                        displayedDataScopeKey = responseScope
                        cacheLoaded = true
                        statsLoaded = true
                        hasFreshNetworkData = true
                        loadError = null
                        autoRefreshChainCount = 0
                        lastSucceededGeneration = generation

                        persistIndexAsync(
                            scopeKey = responseScope,
                            normalized = normalized,
                            cookieAliasScopeKey = response.cookieAliasScopeKey,
                            generation = generation,
                            expectedScopeGeneration = expectedScopeGeneration,
                        )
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
                    fetchInFlight = false
                    isRefreshing = false
                    isRetrying = false
                }
            }
        }
    }

    private suspend fun handleAuthMismatch(
        isColdStartAliasConflict: Boolean,
        authoritativeScope: String,
        generation: Int,
        expectedScopeGeneration: Int,
    ) {
        if (isColdStartAliasConflict) {
            cacheLoadGeneration++
            cacheLoadJob?.cancel()
            cacheLoadJob = null
            index = DEFAULT_FORUM_INDEX
            displayedDataScopeKey = null
            statsLoaded = false
            hasFreshNetworkData = false
            cacheLoaded = true
            cacheCoordinator.clearCookieAlias(authoritativeScope)
            runCatching { confirmSession() }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
            }
            if (generation != refreshGeneration || expectedScopeGeneration != scopeGeneration) {
                return
            }
        }
        val updatedAuthoritativeScope = authStateFlow.value.scopeKey
        if (autoRefreshChainCount < MAX_AUTO_REFRESH_CHAIN) {
            autoRefreshChainCount++
            if (updatedAuthoritativeScope != currentScopeKey) {
                switchScope(updatedAuthoritativeScope, triggerRefresh = true)
            } else {
                load(ForumIndexRefreshMode.SILENT)
            }
        } else {
            if (updatedAuthoritativeScope != currentScopeKey) {
                switchScope(updatedAuthoritativeScope, triggerRefresh = false)
            }
            loadError = ForumIndexError.AuthMismatch
        }
    }

    private fun scopesCompatible(authoritativeScope: String, responseScope: String): Boolean {
        if (authoritativeScope == responseScope) return true
        return authoritativeScope.startsWith(ForumIndexCacheStore.COOKIE_SCOPE_PREFIX) &&
            responseScope.startsWith(ForumIndexCacheStore.UID_SCOPE_PREFIX) &&
            (displayedDataScopeKey == null || displayedDataScopeKey == responseScope)
    }

    private fun persistIndexAsync(
        scopeKey: String,
        normalized: YamiboForumIndex,
        cookieAliasScopeKey: String?,
        generation: Int,
        expectedScopeGeneration: Int,
    ) {
        cacheWriteJob?.cancel()
        cacheWriteJob = scope.launch {
            if (generation < lastSucceededGeneration || expectedScopeGeneration != scopeGeneration) {
                return@launch
            }
            if (!scopesCompatible(authStateFlow.value.scopeKey, scopeKey)) {
                return@launch
            }
            cacheCoordinator.save(
                scopeKey = scopeKey,
                index = normalized,
                cookieAliasScopeKey = cookieAliasScopeKey,
            )
        }
    }

    internal suspend fun awaitCacheLoadForTest() {
        cacheLoadJob?.join()
    }

    internal suspend fun awaitRefreshForTest() {
        loadJob?.join()
    }

    internal suspend fun awaitPendingWork() {
        while (true) {
            val cacheJob = cacheLoadJob
            val refreshJob = loadJob
            val writeJob = cacheWriteJob
            cacheJob?.join()
            refreshJob?.join()
            writeJob?.join()
            if (cacheLoadJob === cacheJob && loadJob === refreshJob && cacheWriteJob === writeJob) {
                break
            }
        }
    }

    companion object {
        private const val MAX_AUTO_REFRESH_CHAIN = 1

        fun factory(context: Context): ViewModelProvider.Factory {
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
                        authStateFlow = api.auth.authState,
                        confirmSession = { api.auth.getCurrentSession(forceRefresh = true) },
                    ) as T
                }
            }
        }
    }
}
