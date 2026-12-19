package com.yamibo.pocket300.ui.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yamibo.pocket300.api.YamiboForumIndex
import com.yamibo.pocket300.data.ForumIndexCacheStore
import com.yamibo.pocket300.ui.LoadState
import com.yamibo.pocket300.ui.api
import com.yamibo.pocket300.ui.load
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class ForumIndexViewModel(
    private val cacheStore: ForumIndexCacheStore,
    private val fetchForumIndex: suspend () -> YamiboForumIndex = { api.forums.getForumIndex() },
    private val scopeOverride: CoroutineScope? = null,
) : ViewModel() {
    var index: YamiboForumIndex by mutableStateOf(cacheStore.loadOrDefault())
        private set

    var statsLoaded by mutableStateOf(false)
        private set

    var loadError: String? by mutableStateOf(null)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    private var loadJob: Job? = null
    private var refreshGeneration = 0

    init {
        load(showRefreshIndicator = false)
    }

    fun refresh(showRefreshIndicator: Boolean = true) {
        load(showRefreshIndicator)
    }

    private fun load(showRefreshIndicator: Boolean) {
        loadJob?.cancel()
        val generation = ++refreshGeneration
        loadError = null
        if (showRefreshIndicator) isRefreshing = true
        loadJob = (scopeOverride ?: viewModelScope).launch {
            try {
                when (val result = load { fetchForumIndex() }) {
                    is LoadState.Ready -> {
                        if (generation != refreshGeneration) return@launch
                        index = result.value
                        statsLoaded = true
                        loadError = null
                        cacheStore.save(result.value)
                    }
                    is LoadState.Failed -> {
                        if (generation != refreshGeneration) return@launch
                        loadError = result.message
                    }
                    LoadState.Loading -> Unit
                }
            } finally {
                if (generation == refreshGeneration) isRefreshing = false
            }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ForumIndexViewModel(ForumIndexCacheStore(context.applicationContext)) as T
        }
    }
}
