package de.kjell.zencompanion

import de.kjell.zencompanion.engine.PageView
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the engine is told of the bar over a page's foot. */
class BarRoomTests {
    @Test
    fun theClippingGoesFromZeroToTheBarsTravel() {
        assertEquals(0, PageView.BarRoom(hidden = 160, travel = 160).clipping)
        assertEquals(-60, PageView.BarRoom(hidden = 100, travel = 160).clipping)
        assertEquals(-160, PageView.BarRoom(hidden = 0, travel = 160).clipping)
    }

    @Test
    fun aSpringThatGoesTooFarStaysWithinTheTravel() {
        assertEquals(0, PageView.BarRoom(hidden = 170, travel = 160).clipping)
        assertEquals(-160, PageView.BarRoom(hidden = -8, travel = 160).clipping)
    }
}
