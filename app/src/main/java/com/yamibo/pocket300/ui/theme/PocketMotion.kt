package com.yamibo.pocket300.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

internal object PocketMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
    val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    const val DurationFast = 140
    const val DurationExit = 160
    const val DurationEnter = 220
    const val DurationNavEnter = 240
    const val DurationNavExit = 180
    const val DurationDataReveal = 260

    fun <T> enterTween(durationMillis: Int = DurationEnter) =
        tween<T>(durationMillis = durationMillis, easing = EaseOut)

    fun <T> exitTween(durationMillis: Int = DurationExit) =
        tween<T>(durationMillis = durationMillis, easing = EaseOut)

    fun <T> moveTween(durationMillis: Int = DurationEnter) =
        tween<T>(durationMillis = durationMillis, easing = EaseInOut)

    fun floatPullSpring() = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun offsetEnterTween(durationMillis: Int = DurationEnter) =
        tween<IntOffset>(durationMillis = durationMillis, easing = EaseOut)

    fun offsetExitTween(durationMillis: Int = DurationExit) =
        tween<IntOffset>(durationMillis = durationMillis, easing = EaseOut)

    fun sizeEnterTween(durationMillis: Int = DurationEnter) =
        tween<IntSize>(durationMillis = durationMillis, easing = EaseOut)

    fun sizeExitTween(durationMillis: Int = DurationExit) =
        tween<IntSize>(durationMillis = durationMillis, easing = EaseOut)

    fun searchBarEnter(reducedMotion: Boolean) = if (reducedMotion) {
        fadeIn(enterTween(DurationFast))
    } else {
        expandVertically(sizeEnterTween(), expandFrom = Alignment.Top) + fadeIn(enterTween())
    }

    fun searchBarExit(reducedMotion: Boolean) = if (reducedMotion) {
        fadeOut(exitTween(DurationFast))
    } else {
        shrinkVertically(sizeExitTween(), shrinkTowards = Alignment.Top) + fadeOut(exitTween())
    }
}

@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { isReducedMotionEnabled(context) }
}

internal fun isReducedMotionEnabled(context: Context): Boolean = try {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
} catch (_: Exception) {
    false
}
