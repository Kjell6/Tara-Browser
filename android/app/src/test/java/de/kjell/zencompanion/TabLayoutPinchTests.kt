package de.kjell.zencompanion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import de.kjell.zencompanion.data.TabLayout.APP_SWITCHER
import de.kjell.zencompanion.data.TabLayout.GRID
import de.kjell.zencompanion.ui.screens.GridCardThrow
import de.kjell.zencompanion.ui.screens.PageGridGeometry
import de.kjell.zencompanion.ui.screens.TabLayoutPinch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pinch between the app switcher and the grid, the same numbers as iOS `TabLayoutPinchTests`. */
class TabLayoutPinchTests {
    @Test
    fun theCardsFollowTheFingersOneToOneTowardTheOtherLayout() {
        assertEquals(0.8f, TabLayoutPinch.zoom(APP_SWITCHER, 0.8f), 0f)
        assertEquals(1.25f, TabLayoutPinch.zoom(GRID, 1.25f), 0f)
    }

    @Test
    fun theWrongWayGivesOnlyALittleAndNeverSnaps() {
        assertTrue(TabLayoutPinch.zoom(APP_SWITCHER, 3f) in 1f..1.1f)
        assertTrue(TabLayoutPinch.zoom(GRID, 0.1f) > 0.9f)
        assertFalse(TabLayoutPinch.snaps(APP_SWITCHER, 3f))
        assertFalse(TabLayoutPinch.snaps(GRID, 0.1f))
        assertFalse(TabLayoutPinch.snapsOnRelease(GRID, 0.7f, 9f))
    }

    @Test
    fun itTakesARealPinchToSnap() {
        assertFalse(TabLayoutPinch.snaps(APP_SWITCHER, 0.8f))
        assertTrue(TabLayoutPinch.snaps(APP_SWITCHER, 0.65f))
        assertFalse(TabLayoutPinch.snaps(GRID, 1.25f))
        assertTrue(TabLayoutPinch.snaps(GRID, 1.45f))
    }

    @Test
    fun aQuickShortPinchSnapsAndASlowOneComesBack() {
        assertTrue(TabLayoutPinch.snapsOnRelease(APP_SWITCHER, 0.82f, -2f))
        assertFalse(TabLayoutPinch.snapsOnRelease(APP_SWITCHER, 0.82f, -0.1f))
        assertFalse(TabLayoutPinch.snapsOnRelease(APP_SWITCHER, 0.97f, -9f))
        assertFalse(TabLayoutPinch.snapsOnRelease(GRID, 1.3f, -2f))
    }

    @Test
    fun cellsOffScreenCarryOnTheRhythmOfTheMeasuredOnes() {
        val grid = PageGridGeometry(width = 1080f, density = 3f)
        val scrolled = grid.slots(6, emptyMap()).map { it.translate(0f, -900f) }
        val slots = grid.slots(6, mapOf(2 to scrolled[2], 3 to scrolled[3]))
        assertEquals(6, slots.size)
        slots.zip(scrolled).forEach { (slot, expected) ->
            assertEquals(expected.left, slot.left, 0.1f)
            assertEquals(expected.top, slot.top, 0.1f)
        }
        assertEquals(1080f - PageGridGeometry.Margin * 3f, slots[1].right, 0.1f)
    }

    @Test
    fun aLowSidewaysSplitCellMovesTheRowsBelowIt() {
        val grid = PageGridGeometry(width = 1080f, density = 3f)
        val usual = PageGridGeometry.Aspect
        val aspects = listOf(2f, 2f, 2f, usual, usual)
        val plain = grid.slots(5, emptyMap())
        // Alone in its row it makes the row lower; beside a page it does not.
        val slots = grid.slots(5, emptyMap(), aspects)
        assertEquals(plain[0].width / 2f, slots[0].height, 0.1f)
        assertEquals(plain[2].top - (plain[0].height - slots[0].height), slots[2].top, 0.1f)
        assertEquals(plain[4].top - plain[2].top, slots[4].top - slots[2].top, 0.1f)
        // The same from rows measured further down.
        val known = grid.slots(5, mapOf(3 to slots[3], 4 to slots[4]), aspects)
        assertEquals(slots[0].top, known[0].top, 0.1f)
    }

    @Test
    fun theCardNearestTheFingersIsPicked() {
        val slots: List<Rect> = PageGridGeometry(width = 1080f, density = 3f).slots(3, emptyMap())
        assertEquals(1, PageGridGeometry.nearest(slots[1].center, slots))
        assertEquals(2, PageGridGeometry.nearest(Offset(150f, 9000f), slots))
        assertNull(PageGridGeometry.nearest(Offset.Zero, emptyList()))
    }

    @Test
    fun aCardBesideTheEdgeClosesWithAShorterSwipeThatWay() {
        val right = Rect(205f, 100f, 385f, 340f)
        val left = Rect(8f, 100f, 188f, 340f)
        assertEquals(65.1f, GridCardThrow.distance(right, 300f, false, 393f, 40f), 0.01f)
        assertEquals(63f, GridCardThrow.distance(left, 90f, true, 393f, 40f), 0.01f)
        assertEquals(393f * 0.3f, GridCardThrow.distance(left, 90f, false, 393f, 40f), 0.01f)
        assertEquals(40f, GridCardThrow.distance(right, 380f, false, 393f, 40f), 0f)
    }
}
