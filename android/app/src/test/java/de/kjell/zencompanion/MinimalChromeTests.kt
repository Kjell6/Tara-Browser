package de.kjell.zencompanion

import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.ui.screens.ChromeSwipe
import de.kjell.zencompanion.ui.screens.collapsedBarHeight
import de.kjell.zencompanion.ui.screens.minimizedBarHeight
import de.kjell.zencompanion.ui.screens.pillBottomGap
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The two numbers minimal mode turns on, without a screen: how tall the chrome
 * is, and which way a drag on it is going.
 */
class MinimalChromeTests {
    @Test
    fun theFullChromeIsTwoRows() {
        // TopGap 6 + BarHeight 38 + BetweenRows 5 + PageDockSide 40 + RowGap 8 under the dock.
        assertEquals(97.dp, collapsedBarHeight(minimal = false))
    }

    @Test
    fun minimalChromeIsTheDockAndItsTopGap() {
        // The upper row and its gap are gone: TopGap 6 + PageDockSide 40 + RowGap 8.
        assertEquals(54.dp, collapsedBarHeight(minimal = true))
    }

    @Test
    fun theScrolledAwayBarKeepsAStripForItsPill() {
        // TopGap 6 + pill 28 + the gap under it.
        assertEquals(50.dp, minimizedBarHeight(pillGap = 16.dp))
    }

    @Test
    fun thePillReachesALittleIntoTheGestureStrip() {
        assertEquals(16.dp, pillBottomGap(navigation = 24.dp, tappable = 0.dp, systemGestures = 24.dp))
        // A deeper strip, or one without a visible handle, still counts.
        assertEquals(24.dp, pillBottomGap(navigation = 24.dp, tappable = 0.dp, systemGestures = 32.dp))
        assertEquals(16.dp, pillBottomGap(navigation = 0.dp, tappable = 0.dp, systemGestures = 24.dp))
    }

    @Test
    fun thePillStaysClearOfNavigationButtons() {
        assertEquals(53.dp, pillBottomGap(navigation = 48.dp, tappable = 48.dp, systemGestures = 48.dp))
        // Buttons at the side of a phone held sideways leave the bottom free.
        assertEquals(8.dp, pillBottomGap(navigation = 0.dp, tappable = 0.dp, systemGestures = 0.dp))
    }

    private fun classify(dx: Float, dy: Float, allowsUp: Boolean = true) =
        ChromeSwipe.classify(dx, dy, allowsUp)

    @Test
    fun anUpwardDragIsAPullOnlyWhereThePageMayLeave() {
        assertEquals(ChromeSwipe.Drag.Up, classify(dx = 10f, dy = -40f))
        // The dock has no overview to pull into: the same drag does nothing.
        assertEquals(ChromeSwipe.Drag.None, classify(dx = 10f, dy = -40f, allowsUp = false))
    }

    @Test
    fun aMostlySidewaysDragSwitchesThePage() {
        assertEquals(ChromeSwipe.Drag.Sideways, classify(dx = 120f, dy = 10f))
        assertEquals(ChromeSwipe.Drag.Sideways, classify(dx = -120f, dy = 10f))
        // A little up with a lot sideways is still a page switch.
        assertEquals(ChromeSwipe.Drag.Sideways, classify(dx = 120f, dy = -20f))
    }

    @Test
    fun aDiagonalDragIsNotASwitch() {
        assertEquals(ChromeSwipe.Drag.None, classify(dx = 10f, dy = 10f))
        assertEquals(ChromeSwipe.Drag.None, classify(dx = 40f, dy = 40f))
        // Downwards with nothing sideways: no pull either.
        assertEquals(ChromeSwipe.Drag.None, classify(dx = 10f, dy = 40f))
    }
}
