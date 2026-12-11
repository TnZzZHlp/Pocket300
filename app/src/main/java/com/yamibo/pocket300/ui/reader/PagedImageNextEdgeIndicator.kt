package com.yamibo.pocket300.ui.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R
import com.yamibo.pocket300.ui.theme.PocketMotion

@Composable
internal fun pagedImageNextFooterLabels(
    direction: PagedImageNextPullDirection,
    threadLabels: ReaderNextFooterLabels?,
    nextThreadTitle: String?,
    nextFloorNumber: Int?,
): ReaderNextFooterLabels {
    val pull = when {
        threadLabels != null -> when (direction) {
            PagedImageNextPullDirection.LEFT -> if (nextThreadTitle != null) {
                stringResource(R.string.reader_swipe_left_next_thread_titled, nextThreadTitle)
            } else {
                stringResource(R.string.reader_swipe_left_next_thread)
            }
            PagedImageNextPullDirection.RIGHT -> if (nextThreadTitle != null) {
                stringResource(R.string.reader_swipe_right_next_thread_titled, nextThreadTitle)
            } else {
                stringResource(R.string.reader_swipe_right_next_thread)
            }
            PagedImageNextPullDirection.UP -> threadLabels.pull
        }
        nextFloorNumber != null -> stringResource(
            when (direction) {
                PagedImageNextPullDirection.LEFT -> R.string.reader_swipe_left_next_floor_numbered
                PagedImageNextPullDirection.RIGHT -> R.string.reader_swipe_right_next_floor_numbered
                PagedImageNextPullDirection.UP -> R.string.reader_pull_next_floor_numbered
            },
            nextFloorNumber,
        )
        else -> stringResource(
            when (direction) {
                PagedImageNextPullDirection.LEFT -> R.string.reader_swipe_left_next_floor
                PagedImageNextPullDirection.RIGHT -> R.string.reader_swipe_right_next_floor
                PagedImageNextPullDirection.UP -> R.string.reader_pull_next_floor
            },
        )
    }
    return threadLabels?.copy(pull = pull) ?: ReaderNextFooterLabels(
        pull = pull,
        release = if (nextFloorNumber != null) {
            stringResource(R.string.reader_release_next_floor_numbered, nextFloorNumber)
        } else {
            stringResource(R.string.reader_release_next_floor)
        },
        loading = stringResource(R.string.reader_loading_next_floor),
        last = stringResource(R.string.reader_last_floor),
    )
}

@Composable
internal fun PagedImageNextEdgeIndicator(
    direction: PagedImageNextPullDirection,
    pullState: PagedImageNextPullState,
    hasNextFloor: Boolean,
    switchingFloor: Boolean,
    labels: ReaderNextFooterLabels,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val ready = pullState.readyToTrigger && !switchingFloor && hasNextFloor
    val contentColor = if (ready) colors.onPrimaryContainer else colors.inverseOnSurface
    val arrowRotation = animateFloatAsState(
        targetValue = if (ready) 180f else 0f,
        animationSpec = PocketMotion.floatPullSpring(),
        label = "pagedNextArrowRotation",
    )
    val animatedPullDistance = animateFloatAsState(
        targetValue = pullState.pullDistancePx,
        animationSpec = PocketMotion.floatPullSpring(),
        label = "pagedNextPullOffset",
    )
    val baseRotation = when (direction) {
        PagedImageNextPullDirection.LEFT -> 90f
        PagedImageNextPullDirection.RIGHT -> -90f
        PagedImageNextPullDirection.UP -> 180f
    }

    Surface(
        modifier = modifier.widthIn(max = 280.dp).graphicsLayer {
            val offset = direction.toOffset(animatedPullDistance.value * 0.25f)
            translationX = offset.x
            translationY = offset.y
        },
        shape = MaterialTheme.shapes.medium,
        color = if (ready) colors.primaryContainer else colors.inverseSurface,
        contentColor = contentColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.3f)),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                switchingFloor -> CircularProgressIndicator(
                    Modifier.size(16.dp),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
                hasNextFloor -> Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = baseRotation + arrowRotation.value },
                )
            }
            Text(
                text = when {
                    switchingFloor -> labels.loading
                    !hasNextFloor -> labels.last
                    ready -> labels.release
                    else -> labels.pull
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
