package de.kjell.zencompanion

import de.kjell.zencompanion.engine.coveredByKeyboard
import org.junit.Assert.assertEquals
import org.junit.Test

class PageKeyboardTests {
    private fun covered(top: Int, height: Int, keyboard: Int) =
        coveredByKeyboard(top = top, height = height, window = 2400, keyboard = keyboard, least = 126)

    @Test
    fun aPageGivesUpWhatLiesBehindTheKeyboard() {
        // The page ends 160 above the window's foot, over the app's own bar.
        assertEquals(740, covered(top = 136, height = 2104, keyboard = 900))
        assertEquals(900, covered(top = 0, height = 2400, keyboard = 900))
    }

    @Test
    fun aClosedKeyboardLeavesThePageWhole() {
        assertEquals(0, covered(top = 136, height = 2264, keyboard = 0))
    }

    @Test
    fun aSplitsUpperPageStaysWholeAboveTheKeyboard() {
        assertEquals(0, covered(top = 136, height = 1000, keyboard = 900))
        assertEquals(436, covered(top = 136, height = 1800, keyboard = 900))
    }

    @Test
    fun aSplitsLowerPageKeepsAStripWhenItLiesBehindTheKeyboard() {
        assertEquals(674, covered(top = 1600, height = 800, keyboard = 900))
        assertEquals(0, covered(top = 2300, height = 100, keyboard = 900))
    }
}
