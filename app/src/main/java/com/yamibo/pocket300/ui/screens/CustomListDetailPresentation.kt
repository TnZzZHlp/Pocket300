package com.yamibo.pocket300.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.data.CustomListSyncProgress
import kotlinx.coroutines.flow.first

internal enum class CustomListDetailThreadsPhase {
    STATIC_PLACEHOLDER,
    LOADING,
    CONTENT,
}

internal fun customListDetailThreadsPhase(
    entranceFinished: Boolean,
    snapshotLoaded: Boolean,
): CustomListDetailThreadsPhase = when {
    !entranceFinished -> CustomListDetailThreadsPhase.STATIC_PLACEHOLDER
    !snapshotLoaded -> CustomListDetailThreadsPhase.LOADING
    else -> CustomListDetailThreadsPhase.CONTENT
}

internal fun shouldFadeInCustomListDetailThreads(
    previousPhase: CustomListDetailThreadsPhase?,
    phase: CustomListDetailThreadsPhase,
    hasShownThreadsContent: Boolean,
): Boolean = !hasShownThreadsContent && phase == CustomListDetailThreadsPhase.CONTENT &&
    (previousPhase == CustomListDetailThreadsPhase.STATIC_PLACEHOLDER ||
        previousPhase == CustomListDetailThreadsPhase.LOADING)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun rememberBookshelfEntranceFinished(
    listId: Long,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
): State<Boolean> {
    val finished = rememberSaveable(listId) { mutableStateOf(false) }
    val transition = animatedVisibilityScope.transition
    LaunchedEffect(listId, transition, sharedTransitionScope) {
        if (finished.value) return@LaunchedEffect
        snapshotFlow {
            transition.currentState == EnterExitState.Visible &&
                transition.targetState == EnterExitState.Visible &&
                !transition.isRunning &&
                !sharedTransitionScope.isTransitionActive
        }.first { it }
        finished.value = true
    }
    return finished
}

@Composable
internal fun CustomListSyncBanner(progress: State<CustomListSyncProgress?>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    progress.value?.let {
                        stringResource(
                            R.string.custom_list_sync_progress,
                            it.keywordIndex,
                            it.keywordCount,
                            it.keyword,
                            it.page,
                            it.totalPages ?: it.page,
                        )
                    } ?: stringResource(R.string.custom_list_sync_starting),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun CustomListBulkDownloadBanner(progress: State<CustomListBulkDownloadProgress?>) {
    val current = progress.value ?: return
    Text(
        stringResource(
            R.string.custom_list_download_preparing_progress,
            current.completedCount,
            current.totalCount,
        ),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
    )
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
}
