package com.yamibo.pocket300.ui.screens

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
    private val navigation = resolveEffectiveQuickReaderNavigation(list)

    fun navigationFor(threadId: Int): ReaderBookThreadNavigation? {
        if (navigation != CustomListQuickReaderNavigation.THREAD) return null
        val index = orderedThreads.indexOfFirst { it.threadId == threadId }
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
