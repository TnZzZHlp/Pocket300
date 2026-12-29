package com.yamibo.pocket300.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.LocalScreenRefreshing

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

internal enum class ListFooterState { LOADING, ERROR, LOAD_MORE, END }

internal fun listFooterState(
    isLoadingMore: Boolean,
    hasNextPage: Boolean,
    hasError: Boolean = false,
): ListFooterState = when {
    isLoadingMore -> ListFooterState.LOADING
    hasError -> ListFooterState.ERROR
    hasNextPage -> ListFooterState.LOAD_MORE
    else -> ListFooterState.END
}

@Composable
internal fun ListFooter(
    hasNextPage: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    errorMessage: String? = null,
) {
    if (LocalScreenRefreshing.current) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (listFooterState(isLoadingMore, hasNextPage, hasError = !errorMessage.isNullOrBlank())) {
            ListFooterState.LOADING -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
            )
            ListFooterState.ERROR -> {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onLoadMore) {
                    Text(stringResource(R.string.action_retry))
                }
            }
            ListFooterState.LOAD_MORE -> TextButton(onClick = onLoadMore) {
                Text(stringResource(R.string.list_load_more_hint))
            }
            ListFooterState.END -> Text(
                stringResource(R.string.list_end),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal const val DEFAULT_AUTO_LOAD_PREFETCH_DISTANCE = 4

internal fun shouldAutoLoadNextPage(
    isScrollInProgress: Boolean,
    lastScrolledForward: Boolean,
    lastVisibleIndex: Int,
    totalItemsCount: Int,
    prefetchDistance: Int = DEFAULT_AUTO_LOAD_PREFETCH_DISTANCE,
): Boolean {
    if (!isScrollInProgress || !lastScrolledForward || totalItemsCount <= 0 || lastVisibleIndex < 0) {
        return false
    }
    val threshold = (totalItemsCount - 1 - prefetchDistance.coerceAtLeast(0)).coerceAtLeast(0)
    return lastVisibleIndex >= threshold
}

@Composable
internal fun AutoLoadNextPage(
    listState: LazyListState,
    hasNextPage: Boolean,
    onLoadMore: () -> Unit,
    prefetchDistance: Int = DEFAULT_AUTO_LOAD_PREFETCH_DISTANCE,
) {
    val canLoadMore by rememberUpdatedState(hasNextPage && !LocalScreenRefreshing.current)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState, prefetchDistance) {
        snapshotFlow {
            if (!canLoadMore || !listState.isScrollInProgress || !listState.lastScrolledForward) {
                return@snapshotFlow false
            }
            val layoutInfo = listState.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            shouldAutoLoadNextPage(
                isScrollInProgress = true,
                lastScrolledForward = true,
                lastVisibleIndex = lastVisibleIndex,
                totalItemsCount = layoutInfo.totalItemsCount,
                prefetchDistance = prefetchDistance,
            )
        }.collect { shouldLoad ->
            if (shouldLoad) currentOnLoadMore()
        }
    }
}
