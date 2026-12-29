package com.yamibo.pocket300.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.ui.theme.PocketSpacing
import com.yamibo.pocket300.ui.theme.rememberReducedMotion

@Composable
internal fun CustomListOverviewLoadingSkeleton() {
    ListLoadingCanvas { placeholder ->
        val card = placeholder.copy(alpha = 0.4f)
        repeat(4) { row ->
            val top = 12 + row * 124
            skeletonBar(card, top, 1f, 112, radius = 12)
            skeletonBar(placeholder, top + 16, 0.42f, 16, x = 0.05f)
            skeletonBar(placeholder, top + 44, 0.56f, 12, x = 0.05f)
            skeletonBar(placeholder, top + 68, 0.36f, 10, x = 0.05f)
            skeletonBar(placeholder, top + 86, 0.28f, 10, x = 0.05f)
            skeletonBar(placeholder, top + 24, 0.18f, 64, x = 0.77f, radius = 12)
        }
    }
}

@Composable
internal fun ThreadListLoadingSkeleton(
    showFilters: Boolean = false,
    compactFilters: Boolean = false,
    animate: Boolean = true,
) {
    val firstRowTop = when {
        !showFilters -> 8
        compactFilters -> 36
        else -> 62
    }
    ListLoadingCanvas(
        animate = animate,
        drawDividers = { divider ->
            for (index in threadTitleWidths.indices) {
                val dividerY = (firstRowTop + index * THREAD_ROW_HEIGHT).dp.toPx()
                if (dividerY > size.height) break
                drawLine(divider, Offset(0f, dividerY), Offset(size.width, dividerY))
            }
        },
    ) { placeholder ->
        if (showFilters) {
            if (compactFilters) {
                skeletonBar(placeholder, 4, 0.13f, 28, radius = 14)
                skeletonBar(placeholder, 4, 0.2f, 28, x = 0.15f, radius = 14)
                skeletonBar(placeholder, 4, 0.16f, 28, x = 0.37f, radius = 14)
                skeletonBar(placeholder, 4, 0.24f, 28, x = 0.55f, radius = 14)
            } else {
                skeletonBar(placeholder, 16, 0.16f, 30)
                skeletonBar(placeholder, 16, 0.16f, 30, x = 0.19f)
                skeletonBar(placeholder, 16, 0.16f, 30, x = 0.38f)
                skeletonBar(placeholder, 16, 0.24f, 30, x = 0.76f)
            }
        }
        for (index in threadTitleWidths.indices) {
            val top = firstRowTop + index * THREAD_ROW_HEIGHT
            if (top.dp.toPx() > size.height) break
            drawCircle(
                color = placeholder,
                radius = 12.dp.toPx(),
                center = Offset(12.dp.toPx(), (top + 24).dp.toPx()),
            )
            skeletonBar(placeholder, top + 19, 0.28f, 10, x = 0.16f)
            skeletonBar(placeholder, top + 47, threadTitleWidths[index], 16)
            skeletonBar(placeholder, top + 81, 0.25f, 10)
        }
    }
}

@Composable
internal fun rememberSkeletonPulseAlpha(): State<Float> {
    val transition = rememberInfiniteTransition(label = "skeleton-pulse")
    return transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton-pulse-alpha",
    )
}

@Composable
internal fun ListLoadingCanvas(
    animate: Boolean = true,
    drawDividers: (DrawScope.(Color) -> Unit)? = null,
    draw: DrawScope.(placeholder: Color) -> Unit,
) {
    val basePlaceholder = MaterialTheme.colorScheme.surfaceVariant
    val divider = MaterialTheme.colorScheme.outlineVariant
    val pulseAlpha = if (animate && !rememberReducedMotion()) rememberSkeletonPulseAlpha() else null
    Canvas(
        Modifier
            .fillMaxSize()
            .padding(horizontal = PocketSpacing.screen)
            .clipToBounds()
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
            .drawBehind { drawDividers?.invoke(this, divider) }
            .graphicsLayer { alpha = pulseAlpha?.value ?: 0.68f },
    ) {
        draw(basePlaceholder)
    }
}

private fun DrawScope.skeletonBar(
    color: Color,
    y: Int,
    fraction: Float,
    height: Int,
    x: Float = 0f,
    radius: Int = 4,
) {
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width * x, y.dp.toPx()),
        size = Size(size.width * fraction, height.dp.toPx()),
        cornerRadius = CornerRadius(radius.dp.toPx()),
    )
}

private const val THREAD_ROW_HEIGHT = 114
private val threadTitleWidths = floatArrayOf(0.86f, 0.68f, 0.94f, 0.76f, 0.81f, 0.71f)
