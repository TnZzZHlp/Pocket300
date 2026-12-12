package com.yamibo.pocket300.ui.screens

import com.yamibo.pocket300.data.download.ThreadDownloadKey
import com.yamibo.pocket300.data.download.ThreadDownloadPhase
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class DownloadsScreenTest {
    private val downloads = listOf(
        downloadItem(
            threadId = 101,
            subject = "Summer Story",
            author = "Alice",
            downloadedAt = 100,
        ),
        downloadItem(
            threadId = 102,
            subject = "冬日物语",
            author = "Bob",
            downloadedAt = 300,
        ),
        downloadItem(
            threadId = 103,
            subject = "Another Summer",
            author = "Carol",
            downloadedAt = 200,
        ),
    )

    @Test
    fun blankQuerySortsDownloadsByNewestSavedTime() {
        assertEquals(
            listOf(downloads[1], downloads[2], downloads[0]),
            filterAndSortDownloads(downloads, "  "),
        )
    }

    @Test
    fun filtersDownloadsByTitleIgnoringCaseAndWhitespace() {
        assertEquals(
            listOf(downloads[2], downloads[0]),
            filterAndSortDownloads(downloads, "  SUMMER  "),
        )
    }

    @Test
    fun filtersDownloadsByOriginalPoster() {
        assertEquals(
            listOf(downloads[1]),
            filterAndSortDownloads(downloads, "bob"),
        )
    }

    @Test
    fun requiresEverySearchTermAcrossTitleAndAuthor() {
        assertEquals(
            listOf(downloads[0]),
            filterAndSortDownloads(downloads, "story alice"),
        )
        assertEquals(
            emptyList<DownloadListItem>(),
            filterAndSortDownloads(downloads, "story bob"),
        )
    }

    @Test
    fun queueOrderTakesPrecedenceOverSavedTime() {
        val firstQueued = downloadItem(
            threadId = 201,
            subject = "First queued",
            author = "Alice",
            downloadedAt = 100,
            phase = ThreadDownloadPhase.QUEUED,
        )
        val secondQueued = downloadItem(
            threadId = 202,
            subject = "Second queued",
            author = "Bob",
            downloadedAt = 200,
            phase = ThreadDownloadPhase.QUEUED,
        )
        val completed = downloadItem(
            threadId = 203,
            subject = "Completed",
            author = "Carol",
            downloadedAt = 300,
        )

        assertEquals(
            listOf(secondQueued, firstQueued, completed),
            filterAndSortDownloads(
                downloads = listOf(firstQueued, completed, secondQueued),
                query = "",
                queueOrder = listOf(secondQueued.key, firstQueued.key),
            ),
        )
    }

    @Test
    fun formatsDownloadSizesAtBinaryUnitBoundaries() {
        assertEquals("0 B", formatDownloadSize(-1))
        assertEquals("1023 B", formatDownloadSize(1_023))
        assertEquals("1.0 KB", formatDownloadSize(1_024))
        assertEquals("1.5 MB", formatDownloadSize(1_572_864))
        assertEquals("2.0 GB", formatDownloadSize(2_147_483_648))
    }

    @Test
    fun formatsSavedTimeInRequestedZone() {
        val timestamp = Instant.parse("2026-07-27T03:04:00Z").toEpochMilli()

        assertEquals(
            "2026-07-27 11:04",
            formatDownloadTime(timestamp, ZoneOffset.ofHours(8)),
        )
    }

    @Test
    fun savedTimeMatchesCivilMinutesAcrossCalendarAndOffsetBoundaries() {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val transition = Instant.parse("2024-03-10T07:00:00Z").toEpochMilli()
        val leapDay = Instant.parse("2000-02-29T12:00:00Z").toEpochMilli()
        for (zone in listOf(ZoneOffset.UTC, ZoneOffset.ofHoursMinutes(-3, -30), ZoneId.of("America/New_York"))) {
            for (millis in listOf(Long.MIN_VALUE, -1L, leapDay, transition - 1, transition, Long.MAX_VALUE)) {
                val expected = Instant.ofEpochMilli(millis).atZone(zone).format(formatter)
                assertEquals(expected, formatDownloadTime(millis, zone))
            }
        }
    }

    @Test
    fun usesTheSameSharedContentKeyAsEveryThreadEntryPoint() {
        assertEquals("thread-101", threadSharedContentKey(101))
    }

    @Test
    fun oneListItemRepresentsTheWholeThread() {
        val item = downloadItem(
            threadId = 123,
            subject = "Whole thread",
            author = "Original poster",
            downloadedAt = 400,
            postCount = 42,
            imageCount = 9,
            phase = ThreadDownloadPhase.FETCHING_PAGES,
        )

        assertEquals(ThreadDownloadKey(123), item.key)
        assertEquals(42, item.postCount)
        assertEquals(9, item.imageCount)
        assertEquals(ThreadDownloadPhase.FETCHING_PAGES, item.phase)
    }

    @Test
    fun totalsDownloadedBytesAcrossItemsAndClampsNegatives() {
        val items = listOf(
            downloadItem(1, "One", "A", downloadedAt = 1L, sizeBytes = 1_024L),
            downloadItem(2, "Two", "B", downloadedAt = 2L, sizeBytes = -50L),
            downloadItem(3, "Three", "C", downloadedAt = 3L, sizeBytes = 2_048L),
        )

        assertEquals(3_072L, totalDownloadedBytes(items))
        assertEquals(0L, totalDownloadedBytes(emptyList()))
    }

    private fun downloadItem(
        threadId: Int,
        subject: String,
        author: String,
        downloadedAt: Long,
        postCount: Int = 1,
        imageCount: Int = 0,
        sizeBytes: Long = 1,
        phase: ThreadDownloadPhase = ThreadDownloadPhase.COMPLETED,
    ) = DownloadListItem(
        key = ThreadDownloadKey(threadId),
        subject = subject,
        author = author,
        postCount = postCount,
        imageCount = imageCount,
        completedPages = 0,
        totalPages = 0,
        completedImages = 0,
        sizeBytes = sizeBytes,
        downloadedAt = downloadedAt,
        phase = phase,
    )
}
