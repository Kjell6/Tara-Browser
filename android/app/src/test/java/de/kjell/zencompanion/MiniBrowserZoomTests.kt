package de.kjell.zencompanion

import de.kjell.zencompanion.ui.browser.MiniBrowserZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniBrowserZoomTests {

    @Test
    fun stepsClampToHalfAndDouble() {
        assertEquals(1.1f, MiniBrowserZoom.clamped(1.0f + MiniBrowserZoom.step), 0.001f)
        assertEquals(2.0f, MiniBrowserZoom.clamped(9f), 0.001f)
        assertEquals(0.5f, MiniBrowserZoom.clamped(0.01f), 0.001f)
        assertFalse(MiniBrowserZoom.canZoomIn(2f))
        assertFalse(MiniBrowserZoom.canZoomOut(0.5f))
    }

    @Test
    fun labelsAreWholePercents() {
        assertEquals("100%", MiniBrowserZoom.percentLabel(1f))
        assertEquals("50%", MiniBrowserZoom.percentLabel(0.5f))
        assertEquals("110%", MiniBrowserZoom.percentLabel(1.1f))
    }

    @Test
    fun resetIsOnlyOfferedWhenZoomed() {
        assertFalse(MiniBrowserZoom.canReset(MiniBrowserZoom.default))
        assertTrue(MiniBrowserZoom.canReset(1.1f))
        assertTrue(MiniBrowserZoom.canReset(0.9f))
    }

    @Test
    fun aStepFromOffTheLadderGoesToTheNextLadderValue() {
        // Settings offers 115% and 85%, which are not on this menu's ladder.
        assertEquals(1.2f, MiniBrowserZoom.stepped(1.15f, up = true), 0.001f)
        assertEquals(1.1f, MiniBrowserZoom.stepped(1.15f, up = false), 0.001f)
        assertEquals(0.9f, MiniBrowserZoom.stepped(0.85f, up = true), 0.001f)
        assertEquals(0.8f, MiniBrowserZoom.stepped(0.85f, up = false), 0.001f)
        // On the ladder it moves one step.
        assertEquals(1.3f, MiniBrowserZoom.stepped(1.2f, up = true), 0.001f)
        assertEquals(1.1f, MiniBrowserZoom.stepped(1.2f, up = false), 0.001f)
        // And it stays inside the menu's own range.
        assertEquals(2f, MiniBrowserZoom.stepped(2f, up = true), 0.001f)
        assertEquals(0.5f, MiniBrowserZoom.stepped(0.5f, up = false), 0.001f)
    }

    @Test
    fun theMenuNamesOnlyWhatDiffersFromAnOrdinaryPage() {
        assertEquals(null, MiniBrowserZoom.displaySummary(1f, desktop = false))
        assertEquals("125%", MiniBrowserZoom.displaySummary(1.25f, desktop = false))
        assertEquals("Desktop", MiniBrowserZoom.displaySummary(1f, desktop = true))
        assertEquals("Desktop, 90%", MiniBrowserZoom.displaySummary(0.9f, desktop = true))
    }
}
