package com.yamibo.pocket300.ui

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReaderFontManagerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun deleteFontRemovesFileAndResetsStateToNotDownloaded() {
        val fontsDir = temporaryFolder.newFolder("reader_fonts")
        val lxgwFile = File(fontsDir, requireNotNull(ReaderFont.LXGW_WENKAI.fileName)).apply {
            writeBytes(ByteArray(120 * 1024))
        }
        val sourceSerifFile = File(fontsDir, requireNotNull(ReaderFont.SOURCE_HAN_SERIF.fileName)).apply {
            writeBytes(ByteArray(150 * 1024))
        }

        val manager = ReaderFontManager(fontsDir)
        assertTrue(manager.isDownloaded(ReaderFont.LXGW_WENKAI))
        assertEquals(120L * 1024L, manager.fontFileSizeBytes(ReaderFont.LXGW_WENKAI))

        assertTrue(manager.deleteFont(ReaderFont.LXGW_WENKAI))
        assertFalse(lxgwFile.exists())
        assertFalse(manager.isDownloaded(ReaderFont.LXGW_WENKAI))
        assertEquals(0L, manager.fontFileSizeBytes(ReaderFont.LXGW_WENKAI))
        assertEquals(
            ReaderFontDownloadState.NotDownloaded,
            manager.states.value[ReaderFont.LXGW_WENKAI],
        )

        // Other fonts remain intact.
        assertTrue(sourceSerifFile.exists())
        assertTrue(manager.isDownloaded(ReaderFont.SOURCE_HAN_SERIF))
    }

    @Test
    fun clearDownloadedFontsRemovesAllDownloadableFontsAndOrphanTemps() {
        val fontsDir = temporaryFolder.newFolder("reader_fonts")
        File(fontsDir, requireNotNull(ReaderFont.LXGW_WENKAI.fileName)).writeBytes(ByteArray(120 * 1024))
        File(fontsDir, requireNotNull(ReaderFont.SOURCE_HAN_SANS.fileName)).writeBytes(ByteArray(130 * 1024))
        val orphanTemp = File(fontsDir, "stale.otf.tmp").apply { writeBytes(ByteArray(1024)) }

        val manager = ReaderFontManager(fontsDir)
        val deleted = manager.clearDownloadedFonts()

        assertEquals(setOf(ReaderFont.LXGW_WENKAI, ReaderFont.SOURCE_HAN_SANS), deleted)
        assertFalse(manager.isDownloaded(ReaderFont.LXGW_WENKAI))
        assertFalse(manager.isDownloaded(ReaderFont.SOURCE_HAN_SANS))
        assertFalse(orphanTemp.exists())
        assertFalse(manager.deleteFont(ReaderFont.SYSTEM_SANS))
    }

    @Test
    fun clearDownloadedFontsSkipsActivelyDownloadingFontAndPreservesItsTempFile() {
        val fontsDir = temporaryFolder.newFolder("reader_fonts")
        File(fontsDir, requireNotNull(ReaderFont.SOURCE_HAN_SERIF.fileName)).writeBytes(ByteArray(120 * 1024))

        val downloadStarted = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        val downloadFinished = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        try {
            val manager = ReaderFontManager(
                fontsDir = fontsDir,
                scope = scope,
                downloader = { font, destination ->
                    val tempFile = File(fontsDir, "${destination.name}.tmp")
                    tempFile.writeBytes(ByteArray(120 * 1024))
                    downloadStarted.countDown()
                    assertTrue(allowFinish.await(5, TimeUnit.SECONDS))
                    assertTrue(tempFile.isFile)
                    tempFile.renameTo(destination)
                    downloadFinished.countDown()
                },
            )

            manager.ensureDownloaded(ReaderFont.LXGW_WENKAI)
            assertTrue(downloadStarted.await(5, TimeUnit.SECONDS))

            assertFalse(manager.deleteFont(ReaderFont.LXGW_WENKAI))
            val deleted = manager.clearDownloadedFonts()
            assertEquals(setOf(ReaderFont.SOURCE_HAN_SERIF), deleted)
            assertFalse(ReaderFont.LXGW_WENKAI in deleted)

            allowFinish.countDown()
            assertTrue(downloadFinished.await(5, TimeUnit.SECONDS))
            assertTrue(manager.isDownloaded(ReaderFont.LXGW_WENKAI))
        } finally {
            scope.cancel()
        }
    }
}
