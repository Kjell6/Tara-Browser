package de.kjell.zencompanion

import de.kjell.zencompanion.ui.browser.LinkLift
import de.kjell.zencompanion.ui.browser.PlateRow
import de.kjell.zencompanion.ui.browser.morphEase
import de.kjell.zencompanion.ui.browser.plateCorners
import de.kjell.zencompanion.ui.browser.plateRows
import de.kjell.zencompanion.ui.browser.spreadRows
import de.kjell.zencompanion.ui.browser.tapHighlightStrength
import de.kjell.zencompanion.ui.browser.withoutHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The link a preview grows out of. */
class LinkMorphTests {
    @Test
    fun `parts of the card come in between their two points`() {
        assertEquals(0f, morphEase(0.2f, 0.3f, 0.75f), 0f)
        assertEquals(0.5f, morphEase(0.5f, 0.25f, 0.75f), 0.001f)
        // The spring runs a little past the end.
        assertEquals(1f, morphEase(1.02f, 0.3f, 0.75f), 0f)
    }

    @Test
    fun `the plate keeps to the text of each line`() {
        // A link that ends one line and starts the next.
        val rows = plateRows(
            listOf(PlateRow(288f, 8f, 408f, 30f), PlateRow(8f, 38f, 158f, 60f)), 416f, 66f, 1f,
        )
        assertEquals(listOf(PlateRow(282f, 4f, 414f, 34f), PlateRow(2f, 34f, 164f, 64f)), rows)
        assertEquals(listOf(4, 4), plateCorners(rows, 8f).map { it.size })
    }

    @Test
    fun `lines under each other share one plate`() {
        val rows = plateRows(
            listOf(PlateRow(100f, 8f, 300f, 28f), PlateRow(8f, 44f, 300f, 64f)), 308f, 72f, 1f,
        )
        val corners = plateCorners(rows, 8f).single()
        // One step on the left, halfway between the lines; the right side is straight.
        assertTrue("$corners", 94f to 36f in corners && 2f to 36f in corners)
    }

    @Test
    fun `pieces of one line are one row`() {
        val rows = plateRows(
            listOf(PlateRow(10f, 10f, 50f, 30f), PlateRow(50f, 12f, 110f, 30f)), 200f, 60f, 1f,
        )
        assertEquals(listOf(PlateRow(4f, 6f, 116f, 34f)), rows)
    }

    @Test
    fun `the plate fills out into the whole card`() {
        val rows = listOf(PlateRow(282f, 4f, 414f, 34f), PlateRow(2f, 34f, 164f, 64f))
        assertEquals(rows, spreadRows(rows, 370f, 500f, 0f))
        assertEquals(
            listOf(PlateRow(0f, 0f, 370f, 34f), PlateRow(0f, 34f, 370f, 500f)),
            spreadRows(rows, 370f, 500f, 1f),
        )
    }

    @Test
    fun `a big link rises by a few points only`() {
        assertEquals(1.05f, LinkLift.raisedScale(100f, 30f, 1f), 0.001f)
        assertEquals(1.035f, LinkLift.raisedScale(400f, 200f, 1f), 0.001f)
    }

    @Test
    fun `the WebView's tap highlight comes off a link on a plain page`() {
        // 40 % of #33B5E5 over white, and over black text.
        val white = 0xFFFFFFFF.toInt()
        val strength = tapHighlightStrength(0xFFADE1F5.toInt(), white)!!
        assertEquals(0.4f, strength, 0.01f)
        val paper = withoutHighlight(0xFFADE1F5.toInt(), strength)
        val ink = withoutHighlight(0xFF14485C.toInt(), strength)
        fun channels(color: Int) = listOf(16, 8, 0).map { color shr it and 0xFF }
        assertEquals(0xFF, paper ushr 24)
        assertEquals(0xFF, ink ushr 24)
        assertTrue("${channels(paper)}", channels(paper).all { it > 250 })
        assertTrue("${channels(ink)}", channels(ink).all { it < 5 })
    }

    @Test
    fun `a link on its own colour is no highlight`() {
        assertNull(tapHighlightStrength(0xFFFFE08A.toInt(), 0xFFFFFFFF.toInt()))
        assertNull(tapHighlightStrength(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()))
    }
}
