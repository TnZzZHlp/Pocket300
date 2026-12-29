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
import com.yamibo.pocket300.data.ReadingHistoryEntry
import kotlin.math.abs

internal val LocalReadingHistory = compositionLocalOf<Map<Int, ReadingHistoryEntry>> {
    emptyMap()
}

@Stable
internal class ReadingHistoryState(
    initial: Map<Int, ReadingHistoryEntry> = emptyMap(),
) {
    var entries by mutableStateOf(initial)
}

internal val LocalReadingHistoryState = staticCompositionLocalOf<ReadingHistoryState?> { null }

@Composable
internal fun rememberReadingHistoryEntries(): Map<Int, ReadingHistoryEntry> {
    val state = LocalReadingHistoryState.current
    return state?.entries ?: LocalReadingHistory.current
}

@Composable
internal fun rememberReadingHistoryCount(): Int {
    val state = LocalReadingHistoryState.current
    if (state != null) {
        return remember(state) { derivedStateOf { state.entries.size } }.value
    }
    return LocalReadingHistory.current.size
}

@Composable
internal fun rememberIsThreadRead(threadId: Int): Boolean {
    val state = LocalReadingHistoryState.current
    if (state != null) {
        return remember(threadId, state) { derivedStateOf { threadId in state.entries } }.value
    }
    return threadId in LocalReadingHistory.current
}

@Composable
internal fun rememberThreadLastReadFloor(threadId: Int): Int? {
    val state = LocalReadingHistoryState.current
    if (state != null) {
        return remember(threadId, state) { derivedStateOf { state.entries[threadId]?.lastReadFloor } }.value
    }
    return LocalReadingHistory.current[threadId]?.lastReadFloor
}

@Composable
internal fun rememberReadingHistoryEntry(threadId: Int): ReadingHistoryEntry? {
    val state = LocalReadingHistoryState.current
    if (state != null) {
        return remember(threadId, state) { derivedStateOf { state.entries[threadId] } }.value
    }
    return LocalReadingHistory.current[threadId]
}

internal const val RESUME_PROMPT_MIN_FLOOR = 4
internal const val THREAD_READ_ENGAGEMENT_DWELL_MS = 4_000L
internal const val READER_READ_ENGAGEMENT_DWELL_MS = 3_000L
internal const val THREAD_READ_ENGAGEMENT_SCROLL_DP = 480
internal const val THREAD_READ_ENGAGEMENT_MIN_ITEM_DELTA = 2
internal const val READER_READ_ENGAGEMENT_SCROLL_DP = 300
internal const val READING_HISTORY_RECORD_DEBOUNCE_MS = 500L

internal data class ListScrollPosition(
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
)

internal data class ReadingEngagementState(
    val trackingEnabled: Boolean = true,
    val engaged: Boolean = false,
    val allowProgressDowngrade: Boolean = false,
    val lastCommittedFloor: Int? = null,
    val writeEpoch: Int = 0,
) {
    fun onDwellElapsed(): ReadingEngagementState {
        if (!trackingEnabled || engaged) return this
        return copy(engaged = true)
    }

    fun onExplicitInteraction(): ReadingEngagementState {
        if (!trackingEnabled) return this
        return copy(engaged = true, allowProgressDowngrade = true)
    }

    fun onUserScrollEngaged(): ReadingEngagementState {
        if (!trackingEnabled) return this
        return copy(engaged = true, allowProgressDowngrade = true)
    }

    fun onManualMarkUnread(): ReadingEngagementState = copy(
        trackingEnabled = false,
        engaged = false,
        allowProgressDowngrade = false,
        lastCommittedFloor = null,
        writeEpoch = writeEpoch + 1,
    )

    fun onManualMarkRead(floor: Int): ReadingEngagementState = copy(
        trackingEnabled = true,
        engaged = true,
        allowProgressDowngrade = true,
        lastCommittedFloor = floor.coerceAtLeast(1),
        writeEpoch = writeEpoch + 1,
    )

    fun canCommitFloor(
        floor: Int,
        expectedEpoch: Int,
        isForeground: Boolean,
        existingLastReadFloor: Int? = null,
        restoredFloor: Boolean = true,
        resumePromptActive: Boolean = false,
    ): Boolean {
        val normalizedFloor = floor.coerceAtLeast(1)
        val wouldDowngrade = existingLastReadFloor != null &&
            normalizedFloor < existingLastReadFloor &&
            !allowProgressDowngrade
        return trackingEnabled &&
            engaged &&
            !wouldDowngrade &&
            isForeground &&
            restoredFloor &&
            !resumePromptActive &&
            expectedEpoch == writeEpoch &&
            lastCommittedFloor != normalizedFloor
    }

    fun markCommitted(floor: Int): ReadingEngagementState = copy(
        lastCommittedFloor = floor.coerceAtLeast(1),
    )
}

internal fun hasThreadScrollEngagement(
    baseline: ListScrollPosition,
    current: ListScrollPosition,
    thresholdPx: Int,
    minItemDelta: Int = THREAD_READ_ENGAGEMENT_MIN_ITEM_DELTA,
): Boolean = hasThreadScrollEngagement(
    baseline, current.firstVisibleItemIndex, current.firstVisibleItemScrollOffset, thresholdPx, minItemDelta,
)

internal fun hasThreadScrollEngagement(
    baseline: ListScrollPosition,
    index: Int,
    offset: Int,
    thresholdPx: Int,
    minItemDelta: Int = THREAD_READ_ENGAGEMENT_MIN_ITEM_DELTA,
): Boolean {
    val safeThreshold = thresholdPx.coerceAtLeast(1)
    if (abs(index - baseline.firstVisibleItemIndex) >= minItemDelta.coerceAtLeast(1)) {
        return true
    }
    return when {
        index == baseline.firstVisibleItemIndex ->
            abs(offset - baseline.firstVisibleItemScrollOffset) >= safeThreshold
        index > baseline.firstVisibleItemIndex -> offset >= safeThreshold
        else ->
            baseline.firstVisibleItemScrollOffset >= safeThreshold
    }
}

internal fun hasReaderScrollEngagement(
    baselineOffsetPx: Int,
    currentOffsetPx: Int,
    thresholdPx: Int,
): Boolean = abs(currentOffsetPx - baselineOffsetPx) >= thresholdPx.coerceAtLeast(1)

internal fun hasReaderImagePageEngagement(
    initialPage: Int,
    currentPage: Int,
): Boolean = currentPage >= 0 && currentPage != initialPage

internal fun lastReadFloor(
    threadId: Int,
    histories: Map<Int, ReadingHistoryEntry>,
): Int? = histories[threadId]?.lastReadFloor

internal fun resolveResumePromptFloor(
    initialFloor: Int,
    initialPostId: Int,
    lastReadFloor: Int?,
): Int? = lastReadFloor?.takeIf {
    initialFloor <= 0 && initialPostId <= 0 && it >= RESUME_PROMPT_MIN_FLOOR
}

internal fun resolveThreadNavigationRoute(
    route: String,
    lastReadFloor: Int?,
    autoResume: Boolean = false,
): String = if (autoResume && lastReadFloor != null && lastReadFloor >= RESUME_PROMPT_MIN_FLOOR) {
    routeWithLastReadFloor(route, lastReadFloor)
} else {
    route
}

internal fun routeWithLastReadFloor(route: String, floor: Int): String {
    val separator = if ('?' in route) '&' else '?'
    return "$route${separator}floor=${floor.coerceAtLeast(1)}"
}
