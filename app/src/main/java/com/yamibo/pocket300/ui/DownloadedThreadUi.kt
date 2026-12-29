package com.yamibo.pocket300.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.yamibo.pocket300.data.download.DownloadedThread

internal val LocalDownloadedThreadIds = compositionLocalOf<Set<Int>> {
    emptySet()
}

@Stable
internal class DownloadedThreadIdsState(
    initial: Set<Int> = emptySet(),
) {
    var ids by mutableStateOf(initial)
}

internal val LocalDownloadedThreadIdsState = staticCompositionLocalOf<DownloadedThreadIdsState?> { null }

@Composable
internal fun rememberDownloadedThreadIds(): Set<Int> {
    val state = LocalDownloadedThreadIdsState.current
    return state?.ids ?: LocalDownloadedThreadIds.current
}

@Composable
internal fun rememberDownloadedThreadCount(): Int {
    val state = LocalDownloadedThreadIdsState.current
    if (state != null) {
        return remember(state) { derivedStateOf { state.ids.size } }.value
    }
    return LocalDownloadedThreadIds.current.size
}

@Composable
internal fun rememberIsThreadDownloaded(threadId: Int): Boolean {
    val state = LocalDownloadedThreadIdsState.current
    if (state != null) {
        return remember(threadId, state) { derivedStateOf { threadId in state.ids } }.value
    }
    return threadId in LocalDownloadedThreadIds.current
}

internal fun completedThreadIds(downloads: Iterable<DownloadedThread>): Set<Int> =
    downloads.mapTo(linkedSetOf()) { it.key.threadId }

internal fun shouldShowDownloadedIndicator(
    threadId: Int,
    downloadedThreadIds: Set<Int>,
): Boolean = threadId in downloadedThreadIds
