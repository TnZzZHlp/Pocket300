package com.yamibo.pocket300.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.theme.PocketMotion

private val NEXT_FLOOR_PULL_THRESHOLD = 64.dp
private val NEXT_FLOOR_MAX_PULL = 112.dp
private const val NEXT_FLOOR_PULL_RESISTANCE = 0.5f

@JvmInline
internal value class ReaderNextFloorPullState private constructor(private val bits: Long) {
    constructor(pullDistancePx: Float = 0f, readyToTrigger: Boolean = false) : this(
        (pullDistancePx.toRawBits().toLong() shl 1) or (if (readyToTrigger) 1L else 0L),
    )

    val pullDistancePx: Float get() = Float.fromBits((bits shr 1).toInt())
    val readyToTrigger: Boolean get() = bits and 1L != 0L
}

internal data class ReaderPullUpdate(val first: ReaderNextFloorPullState, val second: Float)

internal fun updateReaderNextFloorPullOnPreScroll(
    state: ReaderNextFloorPullState,
    availableDeltaY: Float,
    thresholdPx: Float,
): ReaderPullUpdate {
    if (state.pullDistancePx <= 0f || availableDeltaY <= 0f) {
        return ReaderPullUpdate(state, 0f)
    }
    val consumed = minOf(availableDeltaY, state.pullDistancePx)
    val nextDistance = (state.pullDistancePx - consumed).coerceAtLeast(0f)
    return ReaderPullUpdate(ReaderNextFloorPullState(nextDistance, nextDistance >= thresholdPx), consumed)
}

internal fun accumulatePullWithRisingFriction(
    currentPx: Float,
    rawDeltaPx: Float,
    thresholdPx: Float,
    maxPullPx: Float,
    baseResistance: Float = 0.5f,
): Float {
    if (rawDeltaPx <= 0f || maxPullPx <= 0f) return currentPx
    val linearStep = rawDeltaPx * baseResistance
    if (maxPullPx <= thresholdPx) {
        return (currentPx + linearStep).coerceAtMost(maxPullPx)
    }
    val headroom = maxPullPx - thresholdPx
    if (currentPx < thresholdPx) {
        val toThreshold = thresholdPx - currentPx
        if (linearStep <= toThreshold) return currentPx + linearStep
        val overflow = linearStep - toThreshold
        return thresholdPx + headroom * (1f - 1f / (1f + overflow / headroom))
    }
    val overshoot = currentPx - thresholdPx
    val limit = headroom - 0.001f
    val clamped = if (overshoot <= limit) overshoot else overshoot.coerceIn(0f, limit)
    val overflow = headroom * clamped / (headroom - clamped) + linearStep
    return (thresholdPx + headroom * (1f - 1f / (1f + overflow / headroom))).coerceAtMost(maxPullPx)
}

internal fun updateReaderNextFloorPullOnPostScroll(
    state: ReaderNextFloorPullState,
    availableDeltaY: Float,
    isUserInput: Boolean,
    enabled: Boolean,
    thresholdPx: Float,
    maxPullPx: Float,
    resistance: Float = NEXT_FLOOR_PULL_RESISTANCE,
): ReaderPullUpdate {
    if (!enabled || !isUserInput || availableDeltaY >= 0f) {
        return ReaderPullUpdate(state, 0f)
    }
    val nextDistance = accumulatePullWithRisingFriction(
        state.pullDistancePx, -availableDeltaY, thresholdPx, maxPullPx, resistance,
    )
    return ReaderPullUpdate(ReaderNextFloorPullState(nextDistance, nextDistance >= thresholdPx), availableDeltaY)
}

internal fun shouldTriggerReaderNextFloorOnRelease(
    state: ReaderNextFloorPullState,
    enabled: Boolean,
): Boolean = enabled && state.readyToTrigger

internal data class ReaderNextFloorPullController(
    val pullState: ReaderNextFloorPullState,
    val pullProgress: Float,
    val nestedScrollConnection: NestedScrollConnection,
)

@Composable
internal fun rememberReaderNextFloorPullController(
    enabled: Boolean,
    onLoadNextFloor: () -> Unit,
): ReaderNextFloorPullController {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val thresholdPx = with(density) { NEXT_FLOOR_PULL_THRESHOLD.toPx() }
    val maxPullPx = with(density) { NEXT_FLOOR_MAX_PULL.toPx() }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnLoadNextFloor by rememberUpdatedState(onLoadNextFloor)
    var pullState by remember { mutableStateOf(ReaderNextFloorPullState()) }

    LaunchedEffect(enabled) {
        if (!enabled && pullState.pullDistancePx > 0f) {
            pullState = ReaderNextFloorPullState()
        }
    }

    LaunchedEffect(pullState.readyToTrigger) {
        if (pullState.readyToTrigger) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val nestedScrollConnection = remember(thresholdPx, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val (next, consumedY) = updateReaderNextFloorPullOnPreScroll(
                    state = pullState,
                    availableDeltaY = available.y,
                    thresholdPx = thresholdPx,
                )
                pullState = next
                return if (consumedY != 0f) Offset(0f, consumedY) else Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val (next, consumedY) = updateReaderNextFloorPullOnPostScroll(
                    state = pullState,
                    availableDeltaY = available.y,
                    isUserInput = source == NestedScrollSource.UserInput,
                    enabled = currentEnabled,
                    thresholdPx = thresholdPx,
                    maxPullPx = maxPullPx,
                )
                pullState = next
                return if (consumedY != 0f) Offset(0f, consumedY) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val snapshot = pullState
                if (snapshot.pullDistancePx <= 0f) return Velocity.Zero
                pullState = ReaderNextFloorPullState()
                if (shouldTriggerReaderNextFloorOnRelease(snapshot, currentEnabled)) {
                    currentOnLoadNextFloor()
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val progress = if (thresholdPx > 0f) {
        (pullState.pullDistancePx / thresholdPx).coerceIn(0f, 1f)
    } else {
        0f
    }
    return ReaderNextFloorPullController(
        pullState = pullState,
        pullProgress = progress,
        nestedScrollConnection = nestedScrollConnection,
    )
}

internal data class ReaderNextFooterLabels(
    val pull: String,
    val release: String,
    val loading: String,
    val last: String,
)

@Composable
internal fun ReaderNextFloorFooter(
    hasNextFloor: Boolean,
    nextFloorNumber: Int?,
    switchingFloor: Boolean,
    pullState: ReaderNextFloorPullState,
    onLoadNextFloor: (() -> Unit)?,
    modifier: Modifier = Modifier,
    labels: ReaderNextFooterLabels? = null,
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (pullState.readyToTrigger) 180f else 0f,
        animationSpec = PocketMotion.floatPullSpring(),
        label = "nextFloorArrowRotation",
    )
    val contentColor by animateColorAsState(
        targetValue = if (pullState.readyToTrigger) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "nextFloorFooterColor",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        val clickableModifier = if (hasNextFloor && !switchingFloor && onLoadNextFloor != null) {
            Modifier
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClick = onLoadNextFloor)
        } else {
            Modifier
        }
        Surface(
            color = if (pullState.readyToTrigger) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
            },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .then(clickableModifier),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                when {
                    switchingFloor -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = labels?.loading ?: stringResource(R.string.reader_loading_next_floor),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    hasNextFloor -> {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = arrowRotation },
                        )
                        val label = when {
                            labels != null -> if (pullState.readyToTrigger) labels.release else labels.pull
                            pullState.readyToTrigger && nextFloorNumber != null -> stringResource(
                                R.string.reader_release_next_floor_numbered,
                                nextFloorNumber,
                            )
                            pullState.readyToTrigger -> stringResource(R.string.reader_release_next_floor)
                            nextFloorNumber != null -> stringResource(
                                R.string.reader_pull_next_floor_numbered,
                                nextFloorNumber,
                            )
                            else -> stringResource(R.string.reader_pull_next_floor)
                        }
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            color = contentColor,
                        )
                    }

                    else -> {
                        Text(
                            text = labels?.last ?: stringResource(R.string.reader_last_floor),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
