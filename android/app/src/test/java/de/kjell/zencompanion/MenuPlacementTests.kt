package de.kjell.zencompanion

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import de.kjell.zencompanion.ui.theme.TouchMenuPositionProvider
import de.kjell.zencompanion.ui.theme.menuStart
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a long press's menu opens along one axis: window 1000, margin 20. */
class MenuPlacementTests {
    private fun start(touch: Int, size: Int) = menuStart(touch = touch, size = size, window = 1000, margin = 20)

    @Test
    fun opensAfterTheFingerWhenItFits() = assertEquals(300, start(touch = 300, size = 400))

    @Test
    fun opensBeforeTheFingerNearTheFarEdge() = assertEquals(500, start(touch = 900, size = 400))

    @Test
    fun surroundsTheFingerWhenNeitherSideFits() = assertEquals(200, start(touch = 500, size = 600))

    @Test
    fun staysInsideTheWindow() {
        assertEquals(20, start(touch = 5, size = 400))
        assertEquals(580, start(touch = 995, size = 400))
    }

    @Test
    fun givesUpTheMarginsWhenItIsTooLong() {
        assertEquals(20, start(touch = 500, size = 960))
        assertEquals(10, start(touch = 500, size = 980))
        assertEquals(0, start(touch = 500, size = 1000))
        assertEquals(0, start(touch = 500, size = 2000))
    }

    private fun TouchMenuPositionProvider.place(width: Int, height: Int) = calculatePosition(
        IntRect(0, 0, 1080, 2340), IntSize(1080, 2340), LayoutDirection.Ltr, IntSize(width, height),
    )

    @Test
    fun tallerSubmenuMovesOnlyByTheOverflowAndBackRestoresTheMenu() {
        val menu = TouchMenuPositionProvider(IntOffset(583, 1200), margin = 42)
        assertEquals(IntOffset(583, 1200), menu.place(400, 770))
        assertEquals(IntOffset(583, 1098), menu.place(370, 1200))
        assertEquals(IntOffset(583, 1200), menu.place(400, 770))
    }

    @Test
    fun shorterSubmenuKeepsTheCornerEvenWhenItWouldFitBelowTheFinger() {
        val menu = TouchMenuPositionProvider(IntOffset(900, 1800), margin = 42)
        assertEquals(IntOffset(500, 1030), menu.place(400, 770))
        assertEquals(IntOffset(500, 1030), menu.place(170, 400))
        assertEquals(IntOffset(438, 1030), menu.place(600, 400))
    }
}
