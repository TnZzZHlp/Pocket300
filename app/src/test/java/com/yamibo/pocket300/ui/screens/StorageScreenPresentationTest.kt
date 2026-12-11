package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.AppStorageUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageScreenPresentationTest {
    @Test
    fun storageUsageSegmentsReturnsEmptyWhenTotalIsZero() {
        val usage = AppStorageUsage(
            imageAndTempCacheBytes = 0L,
            bookshelfCoverBytes = 0L,
            readerFontsBytes = 0L,
            downloadedFonts = emptyList(),
            offlineDownloadsBytes = 0L,
            offlineThreadCount = 0,
        )

        assertTrue(storageUsageSegments(usage).isEmpty())
    }

    @Test
    fun storageUsageSegmentsOmitsEmptyBucketsAndComputesFractions() {
        val usage = AppStorageUsage(
            imageAndTempCacheBytes = 100L,
            bookshelfCoverBytes = 0L,
            readerFontsBytes = 300L,
            downloadedFonts = emptyList(),
            offlineDownloadsBytes = 600L,
            offlineThreadCount = 2,
        )

        val segments = storageUsageSegments(usage)
        assertEquals(
            listOf(
                StorageBucket.IMAGE_CACHE,
                StorageBucket.READER_FONTS,
                StorageBucket.OFFLINE_DOWNLOADS,
            ),
            segments.map(StorageSegment::bucket),
        )
        assertEquals(0.1f, segments[0].fraction, 0.001f)
        assertEquals(0.3f, segments[1].fraction, 0.001f)
        assertEquals(0.6f, segments[2].fraction, 0.001f)
    }
}
