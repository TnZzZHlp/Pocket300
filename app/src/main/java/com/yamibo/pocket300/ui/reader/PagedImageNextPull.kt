package com.yamibo.pocket300.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

private val PAGED_NEXT_PULL_THRESHOLD = 64.dp
private val PAGED_NEXT_MAX_PULL = 112.dp
private const val PAGED_NEXT_PULL_RESISTANCE = 0.5f

internal enum class PagedImageNextPullDirection {
    LEFT,
    RIGHT,
    UP;

    fun forwardDelta(offset: Offset): Float = when (this) {
        LEFT -> -offset.x
        RIGHT -> offset.x
        UP -> -offset.y
    }

    fun toOffset(forwardDelta: Float): Offset = when (this) {
        LEFT -> Offset(-forwardDelta, 0f)
        RIGHT -> Offset(forwardDelta, 0f)
        UP -> Offset(0f, -forwardDelta)
    }
}

internal data class PagedImageNextPullState(
    val pullDistancePx: Float = 0f,
    val readyToTrigger: Boolean = false,
)

internal class PagedImageNextPull(
    private val direction: PagedImageNextPullDirection,
    private val thresholdPx: Float,
    private val maxPullPx: Float,
) {
    fun onPreScroll(
        state: PagedImageNextPullState,
        available: Offset,
        isUserInput: Boolean,
    ): Pair<PagedImageNextPullState, Offset> {
        val delta = direction.forwardDelta(available)
        if (!isUserInput || delta >= 0f || state.pullDistancePx == 0f) return state to Offset.Zero

        val consumed = minOf(-delta, state.pullDistancePx)
        val nextDistance = state.pullDistancePx - consumed
        val nextState = PagedImageNextPullState(
            pullDistancePx = nextDistance,
            readyToTrigger = state.readyToTrigger && nextDistance >= thresholdPx,
        )
        return nextState to direction.toOffset(-consumed)
    }

    fun onPostScroll(
        state: PagedImageNextPullState,
        available: Offset,
        isUserInput: Boolean,
        canTrigger: Boolean,
    ): Pair<PagedImageNextPullState, Offset> {
        val delta = direction.forwardDelta(available)
        if (!isUserInput || delta <= 0f) return state to Offset.Zero

        val distance = accumulatePullWithRisingFriction(
            state.pullDistancePx, delta, thresholdPx, maxPullPx, PAGED_NEXT_PULL_RESISTANCE,
        )
        return PagedImageNextPullState(distance, canTrigger && distance >= thresholdPx) to direction.toOffset(delta)
    }

    fun shouldTriggerOnRelease(state: PagedImageNextPullState, canTrigger: Boolean): Boolean =
        canTrigger && state.readyToTrigger
}

internal data class PagedImageNextPullController(
    val state: PagedImageNextPullState,
    val nestedScrollConnection: NestedScrollConnection,
)

@Composable
internal fun rememberPagedImageNextPullController(
    direction: PagedImageNextPullDirection,
    canPull: () -> Boolean,
    canTrigger: Boolean,
    onLoadNextFloor: (() -> Unit)?,
): PagedImageNextPullController {
    val density = LocalDensity.current
    val thresholdPx = with(density) { PAGED_NEXT_PULL_THRESHOLD.toPx() }
    val maxPullPx = with(density) { PAGED_NEXT_MAX_PULL.toPx() }
    val pull = remember(direction, thresholdPx, maxPullPx) {
        PagedImageNextPull(direction, thresholdPx, maxPullPx)
    }
    val haptic by rememberUpdatedState(LocalHapticFeedback.current)
    val currentCanPull by rememberUpdatedState(canPull)
    val currentCanTrigger by rememberUpdatedState(canTrigger)
    val currentLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    var state by remember(pull) { mutableStateOf(PagedImageNextPullState()) }

    val connection = remember(pull) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!currentCanPull()) return Offset.Zero
                val (next, consumed) = pull.onPreScroll(state, available, source == NestedScrollSource.UserInput)
                state = next
                return consumed
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!currentCanPull()) return Offset.Zero
                val (next, pulled) = pull.onPostScroll(
                    state, available, source == NestedScrollSource.UserInput, currentCanTrigger,
                )
                val crossedThreshold = next.readyToTrigger && !state.readyToTrigger
                state = next
                if (crossedThreshold) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                return pulled
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val load = currentLoadNextFloor
                val shouldTrigger = pull.shouldTriggerOnRelease(state, currentCanPull() && currentCanTrigger)
                state = PagedImageNextPullState()
                if (shouldTrigger && load != null) {
                    load()
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(connection) {
        snapshotFlow { currentCanPull() to currentCanTrigger }.collect { (enabled, triggerable) ->
            if (!enabled) {
                state = PagedImageNextPullState()
            } else if (!triggerable && state.readyToTrigger) {
                state = state.copy(readyToTrigger = false)
            }
        }
    }

    val visibleState = when {
        !canPull() -> PagedImageNextPullState()
        !canTrigger && state.readyToTrigger -> state.copy(readyToTrigger = false)
        else -> state
    }
    return PagedImageNextPullController(visibleState, connection)
}
