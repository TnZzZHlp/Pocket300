package com.yamibo.pocket300.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import com.yamibo.pocket300.ui.theme.PocketMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Stable
internal abstract class ReaderPullController(
    private val scope: CoroutineScope,
    private val onThreshold: () -> Unit,
) : NestedScrollConnection {
    private var dragDistance by mutableFloatStateOf(0f)
    private var rebound by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    private var releaseJob: Job? = null

    var readyToTrigger by mutableStateOf(false)
        private set
    val isPulling by derivedStateOf { dragDistance > 0f }
    val pullDistancePx: Float get() = rebound?.value ?: dragDistance

    protected fun updatePull(distance: Float, ready: Boolean) {
        if (distance > 0f && releaseJob != null) {
            releaseJob?.cancel()
            releaseJob = null
            rebound = null
        }
        if (ready && !readyToTrigger) onThreshold()
        dragDistance = distance
        readyToTrigger = ready
    }

    protected fun cancelPull() {
        releaseJob?.cancel()
        releaseJob = null
        rebound = null
        dragDistance = 0f
        readyToTrigger = false
    }

    protected fun release() {
        if (dragDistance <= 0f) return
        val animation = Animatable(dragDistance)
        rebound = animation
        updatePull(0f, false)
        releaseJob = scope.launch {
            try {
                animation.animateTo(0f, PocketMotion.floatPullSpring())
            } finally {
                if (rebound === animation) {
                    rebound = null
                    releaseJob = null
                }
            }
        }
    }
}
