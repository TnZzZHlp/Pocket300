package com.yamibo.pocket300.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope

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

private const val CAN_PULL = 1
private const val CAN_TRIGGER = 2

@Stable
internal class PagedImageNextPullController(
    scope: CoroutineScope,
    onThreshold: () -> Unit,
    private val pull: PagedImageNextPull,
    private val canPull: () -> Boolean,
    private val canTrigger: () -> Boolean,
    private val loadNext: () -> Unit,
) : ReaderPullController(scope, onThreshold) {
    private var state = PagedImageNextPullState()
        set(value) {
            if (field == value) return
            field = value
            updatePull(value.pullDistancePx, value.readyToTrigger)
        }

    fun updateAvailability(enabled: Boolean, triggerable: Boolean) {
        if (!enabled) {
            state = PagedImageNextPullState()
            cancelPull()
        } else if (!triggerable && state.readyToTrigger) {
            state = state.copy(readyToTrigger = false)
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (state.pullDistancePx == 0f || !canPull()) return Offset.Zero
        val (next, consumed) = pull.onPreScroll(state, available, source == NestedScrollSource.UserInput)
        state = next
        return consumed
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!canPull()) return Offset.Zero
        val (next, pulled) = pull.onPostScroll(
            state, available, source == NestedScrollSource.UserInput, canTrigger(),
        )
        state = next
        return pulled
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (state.pullDistancePx <= 0f) return Velocity.Zero
        val trigger = pull.shouldTriggerOnRelease(state, canPull() && canTrigger())
        release()
        state = PagedImageNextPullState()
        if (!trigger) return Velocity.Zero
        loadNext()
        return available
    }
}

@Composable
internal fun rememberPagedImageNextPullController(
    direction: PagedImageNextPullDirection,
    canPull: () -> Boolean,
    canTrigger: Boolean,
    onLoadNextFloor: (() -> Unit)?,
): PagedImageNextPullController {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic by rememberUpdatedState(LocalHapticFeedback.current)
    val currentCanPull by rememberUpdatedState(canPull)
    val currentCanTrigger by rememberUpdatedState(canTrigger && onLoadNextFloor != null)
    val currentLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    val controller = remember(direction, density, scope) {
        PagedImageNextPullController(
            scope = scope,
            onThreshold = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            pull = PagedImageNextPull(
                direction,
                with(density) { PAGED_NEXT_PULL_THRESHOLD.toPx() },
                with(density) { PAGED_NEXT_MAX_PULL.toPx() },
            ),
            canPull = { currentCanPull() },
            canTrigger = { currentCanTrigger },
            loadNext = { currentLoadNextFloor?.invoke() },
        )
    }

    LaunchedEffect(controller) {
        snapshotFlow {
            (if (currentCanPull()) CAN_PULL else 0) or (if (currentCanTrigger) CAN_TRIGGER else 0)
        }.collect { flags ->
            controller.updateAvailability(flags and CAN_PULL != 0, flags and CAN_TRIGGER != 0)
        }
    }
    return controller
}
