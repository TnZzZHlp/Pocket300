package com.yamibo.pocket300.ui.screens

import androidx.collection.MutableIntIntMap
import com.yamibo.pocket300.data.CustomListQuickReaderNavigation
import com.yamibo.pocket300.data.CustomListThread
import com.yamibo.pocket300.data.CustomThreadList
import com.yamibo.pocket300.data.resolveEffectiveQuickReaderNavigation

internal class ReaderBookQueue(
    val list: CustomThreadList,
    threads: List<CustomListThread>,
) {
    val orderedThreads = filterAndSortCustomListThreads(
        threads = threads,
        readThreadIds = emptySet(),
        readFilter = ThreadReadFilter.ALL,
        publicationOrder = ThreadPublicationOrder.OLDEST_FIRST,
    )
    private val threadIndexes = if (resolveEffectiveQuickReaderNavigation(list) == CustomListQuickReaderNavigation.THREAD) {
        MutableIntIntMap(orderedThreads.size).apply {
            orderedThreads.forEachIndexed { index, thread -> getOrPut(thread.threadId) { index } }
        }
    } else null

    fun navigationFor(threadId: Int): ReaderBookThreadNavigation? {
        val index = threadIndexes?.getOrDefault(threadId, -1) ?: return null
        if (index < 0) return null
        return ReaderBookThreadNavigation(
            index = index,
            previous = orderedThreads.getOrNull(index - 1),
            next = orderedThreads.getOrNull(index + 1),
        )
    }
}

internal data class ReaderBookThreadNavigation(
    val index: Int,
    val previous: CustomListThread?,
    val next: CustomListThread?,
)
