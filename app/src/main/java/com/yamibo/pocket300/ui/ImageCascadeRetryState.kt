package com.yamibo.pocket300.ui

import androidx.collection.MutableIntObjectMap
import androidx.collection.MutableIntSet
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Stable
internal class ImageCascadeRetryState {
    @Stable
    private class SlotState {
        var retryCount by mutableIntStateOf(0)
        var isFailed by mutableStateOf(false)
    }

    private val slots = MutableIntObjectMap<SlotState>()
    private val failedIndices = MutableIntSet()

    private fun slot(index: Int): SlotState = slots.getOrPut(index) { SlotState() }

    fun retryCount(index: Int): Int = slot(index).retryCount

    fun isFailed(index: Int): Boolean = slot(index).isFailed

    fun markFailed(index: Int) {
        slot(index).isFailed = true
        failedIndices.add(index)
    }

    fun markLoading(index: Int) = clear(index)

    fun markLoaded(index: Int) = clear(index)

    fun clear(index: Int) {
        if (failedIndices.remove(index)) slot(index).isFailed = false
    }

    fun retryFrom(index: Int): List<Int> {
        val targets = ArrayList<Int>(failedIndices.size + 1)
        targets.add(index)
        failedIndices.forEach { if (it > index) targets.add(it) }
        targets.sort()
        for (target in targets) {
            val state = slot(target)
            state.retryCount++
            state.isFailed = false
            failedIndices.remove(target)
        }
        return targets
    }
}
