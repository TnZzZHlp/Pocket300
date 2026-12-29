package com.yamibo.pocket300.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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

    private val defaultEnterTween: TweenSpec<Any> = tween(durationMillis = DurationEnter, easing = EaseOut)
    private val fastEnterTween: TweenSpec<Any> = tween(durationMillis = DurationFast, easing = EaseOut)
    private val navEnterTween: TweenSpec<Any> = tween(durationMillis = DurationNavEnter, easing = EaseOut)
    private val defaultExitTween: TweenSpec<Any> = tween(durationMillis = DurationExit, easing = EaseOut)
    private val fastExitTween: TweenSpec<Any> = tween(durationMillis = DurationFast, easing = EaseOut)
    private val navExitTween: TweenSpec<Any> = tween(durationMillis = DurationNavExit, easing = EaseOut)
    private val defaultMoveTween: TweenSpec<Any> = tween(durationMillis = DurationEnter, easing = EaseInOut)
    private val defaultFloatPullSpring: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    private val defaultOffsetEnterTween: TweenSpec<IntOffset> =
        tween(durationMillis = DurationEnter, easing = EaseOut)
    private val defaultOffsetExitTween: TweenSpec<IntOffset> =
        tween(durationMillis = DurationExit, easing = EaseOut)
    private val defaultSizeEnterTween: TweenSpec<IntSize> =
        tween(durationMillis = DurationEnter, easing = EaseOut)
    private val defaultSizeExitTween: TweenSpec<IntSize> =
        tween(durationMillis = DurationExit, easing = EaseOut)
    private val reducedSearchBarEnter: EnterTransition = fadeIn(enterTween(DurationFast))
    private val fullSearchBarEnter: EnterTransition =
        expandVertically(defaultSizeEnterTween, expandFrom = Alignment.Top) + fadeIn(enterTween())
    private val reducedSearchBarExit: ExitTransition = fadeOut(exitTween(DurationFast))
    private val fullSearchBarExit: ExitTransition =
        shrinkVertically(defaultSizeExitTween, shrinkTowards = Alignment.Top) + fadeOut(exitTween())

    @Suppress("UNCHECKED_CAST")
    fun <T> enterTween(durationMillis: Int = DurationEnter): TweenSpec<T> = when (durationMillis) {
        DurationEnter -> defaultEnterTween as TweenSpec<T>
        DurationFast -> fastEnterTween as TweenSpec<T>
        DurationNavEnter -> navEnterTween as TweenSpec<T>
        else -> tween(durationMillis = durationMillis, easing = EaseOut)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> exitTween(durationMillis: Int = DurationExit): TweenSpec<T> = when (durationMillis) {
        DurationExit -> defaultExitTween as TweenSpec<T>
        DurationFast -> fastExitTween as TweenSpec<T>
        DurationNavExit -> navExitTween as TweenSpec<T>
        else -> tween(durationMillis = durationMillis, easing = EaseOut)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> moveTween(durationMillis: Int = DurationEnter): TweenSpec<T> =
        if (durationMillis == DurationEnter) defaultMoveTween as TweenSpec<T>
        else tween(durationMillis = durationMillis, easing = EaseInOut)

    fun floatPullSpring(): SpringSpec<Float> = defaultFloatPullSpring

    fun offsetEnterTween(durationMillis: Int = DurationEnter): TweenSpec<IntOffset> =
        if (durationMillis == DurationEnter) defaultOffsetEnterTween
        else tween(durationMillis = durationMillis, easing = EaseOut)

    fun offsetExitTween(durationMillis: Int = DurationExit): TweenSpec<IntOffset> =
        if (durationMillis == DurationExit) defaultOffsetExitTween
        else tween(durationMillis = durationMillis, easing = EaseOut)

    fun sizeEnterTween(durationMillis: Int = DurationEnter): TweenSpec<IntSize> =
        if (durationMillis == DurationEnter) defaultSizeEnterTween
        else tween(durationMillis = durationMillis, easing = EaseOut)

    fun sizeExitTween(durationMillis: Int = DurationExit): TweenSpec<IntSize> =
        if (durationMillis == DurationExit) defaultSizeExitTween
        else tween(durationMillis = durationMillis, easing = EaseOut)

    fun searchBarEnter(reducedMotion: Boolean): EnterTransition =
        if (reducedMotion) reducedSearchBarEnter else fullSearchBarEnter

    fun searchBarExit(reducedMotion: Boolean): ExitTransition =
        if (reducedMotion) reducedSearchBarExit else fullSearchBarExit
}

internal val LocalReducedMotion = staticCompositionLocalOf<Boolean?> { null }

@Composable
internal fun ProvideReducedMotion(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(isReducedMotionEnabled(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = isReducedMotionEnabled(context)
            }
        }
        runCatching {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
    CompositionLocalProvider(LocalReducedMotion provides reduced, content = content)
}

@Composable
internal fun rememberReducedMotion(): Boolean {
    LocalReducedMotion.current?.let { return it }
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
