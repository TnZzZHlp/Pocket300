package com.yamibo.pocket300.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateSetOf

internal class ImageCascadeRetryState {
    private val retryCounts = mutableStateMapOf<Int, Int>()
    private val failedIndices = mutableStateSetOf<Int>()

    fun retryCount(index: Int): Int = retryCounts[index] ?: 0

    fun isFailed(index: Int): Boolean = index in failedIndices

    fun markFailed(index: Int) {
        failedIndices.add(index)
    }

    fun markLoading(index: Int) = clear(index)

    fun markLoaded(index: Int) = clear(index)

    fun clear(index: Int) {
        failedIndices.remove(index)
    }

    fun retryFrom(index: Int): List<Int> {
        val targets = listOf(index) + failedIndices.filter { it > index }.sorted()
        targets.forEach { target ->
            retryCounts[target] = retryCount(target) + 1
            clear(target)
        }
        return targets
    }
}
