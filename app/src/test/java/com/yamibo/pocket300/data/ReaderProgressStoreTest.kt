package com.yamibo.pocket300.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderProgressStoreTest {
    @Test
    fun restoresBothReadingModesIndependentlyForEachThreadAndPost() {
        var saved: String? = null
        val store = ReaderProgressStore({ saved }, { saved = it })
        store.saveText(1, 7, 0.65f)
        store.saveImage(1, 7, 4)
        store.saveImage(2, 7, 1)
        store.saveText(1, 8, 0.2f)

        val reopened = ReaderProgressStore({ saved }, { saved = it })

        assertEquals(ReaderProgress(0.65f, 4), reopened.load(1, 7))
        assertEquals(ReaderProgress(0f, 1), reopened.load(2, 7))
        assertEquals(ReaderProgress(0.2f, 0), reopened.load(1, 8))
        assertEquals(ReaderProgress(), reopened.load(2, 8))
    }

    @Test
    fun readsPositionsOnceAndServesUpdatesFromMemory() {
        var reads = 0
        val writes = mutableListOf<String>()
        val store = ReaderProgressStore(
            read = {
                reads++
                "1:7:0.5:3"
            },
            write = { writes.add(it) },
        )

        repeat(3) { assertEquals(ReaderProgress(0.5f, 3), store.load(1, 7)) }
        assertEquals(0, writes.size)

        store.saveImage(1, 7, 4)
        store.saveText(1, 7, 0.75f)
        store.saveImage(1, 7, 4)

        assertEquals(ReaderProgress(0.75f, 4), store.load(1, 7))
        assertEquals(1, reads)
        assertEquals(listOf("1:7:0.5:4", "1:7:0.75:4"), writes)
    }

    @Test
    fun evictsLeastRecentlyUsedPositionAcrossRestarts() {
        var saved: String? = null
        val store = ReaderProgressStore({ saved }, { saved = it }, capacity = 2)
        store.saveImage(1, 1, 1)
        store.saveImage(1, 2, 2)
        store.load(1, 1)

        val reopened = ReaderProgressStore({ saved }, { saved = it }, capacity = 2)
        reopened.saveImage(1, 3, 3)

        assertEquals(ReaderProgress(imageIndex = 1), reopened.load(1, 1))
        assertEquals(ReaderProgress(), reopened.load(1, 2))
        assertEquals(ReaderProgress(imageIndex = 3), reopened.load(1, 3))
    }

    @Test
    fun skipsMalformedStoredPositionsWithoutLosingValidEntries() {
        val store = ReaderProgressStore(
            { "1:7:NaN:4\n1:8:0.5:3\n1:9:0.2:-1" },
            {},
        )

        assertEquals(ReaderProgress(), store.load(1, 7))
        assertEquals(ReaderProgress(0.5f, 3), store.load(1, 8))
        assertEquals(ReaderProgress(), store.load(1, 9))
    }
}
