package de.kjell.zencompanion

import de.kjell.zencompanion.engine.ReaderScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderScrollTests {
    private val scroll = ReaderScroll().apply { onMove(0, 3f, byUser = false) }

    @Test
    fun aFingerAndItsMomentumAreTheReader() {
        scroll.onTouch()
        assertTrue(scroll.onMove(40, 3f, byUser = true))
        assertTrue(scroll.onMove(90, 3f, byUser = true))
        assertEquals(90, scroll.y)
    }

    @Test
    fun aMoveOfThePageItselfIsNot() {
        scroll.onTouch()
        assertFalse(scroll.onMove(500, 3f, byUser = false))
    }

    @Test
    fun zoomingIsNotScrolling() {
        scroll.onTouch()
        assertFalse(scroll.onMove(240, 3.4f, byUser = true))
        assertFalse(scroll.onMove(280, 3.9f, byUser = true))
        assertTrue(scroll.onMove(300, 3.9f, byUser = true))
    }

    @Test
    fun theOldDocumentsMomentumDoesNotCountOnceTheNextOneLoads() {
        scroll.onTouch()
        scroll.onMove(500, 3f, byUser = true)
        scroll.onLoadStarted()
        assertFalse(scroll.onMove(560, 3f, byUser = true))
        scroll.onNewDocument()
        assertEquals(0, scroll.y)
        scroll.onTouch()
        assertTrue(scroll.onMove(30, 3f, byUser = true))
    }
}
