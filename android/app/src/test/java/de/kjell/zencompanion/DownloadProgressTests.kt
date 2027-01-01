package de.kjell.zencompanion

import de.kjell.zencompanion.ui.browser.DownloadProgress
import de.kjell.zencompanion.ui.browser.DownloadStall
import org.junit.Assert.*
import org.junit.Test

class DownloadProgressTests {
    @Test
    fun stalledAtZeroOrPartwayThrough() {
        val stall = DownloadStall(100)
        assertFalse(stall.expired(0, 60_099))
        assertTrue(stall.expired(0, 60_100))
        val active = DownloadStall(0)
        assertFalse(active.expired(20, 50_000))
        assertFalse(active.expired(30, 100_000))
        assertTrue(active.expired(30, 160_000))
    }

    @Test
    fun aRestartHasItsOwnTimeout() {
        val stall = DownloadStall(0)
        assertFalse(stall.expired(100, 1_000))
        assertFalse(stall.expired(0, 60_000))
        assertFalse(stall.expired(0, 61_000))
        assertTrue(stall.expired(0, 120_000))
    }

    @Test
    fun rejectPrematureEofUnlessLengthIsUnknown() {
        val progress = DownloadProgress(100)
        assertFalse(progress.complete())
        progress.written(99, 0)
        assertFalse(progress.complete())
        progress.written(1, 10)
        assertTrue(progress.complete())
        assertTrue(DownloadProgress(-1).complete())
        assertTrue(DownloadProgress(0).complete())
    }

    @Test
    fun countsEveryChunkEvenBetweenUpdates() {
        val progress = DownloadProgress(100)
        assertTrue(progress.written(10, 0))
        assertFalse(progress.written(20, 10))
        assertTrue(progress.written(70, 20))
        assertEquals(100L, progress.bytes)
        val unknown = DownloadProgress(-1)
        assertTrue(unknown.written(10, 0))
        assertTrue(unknown.written(10, 500))
        assertEquals(20L, unknown.bytes)
    }
}
