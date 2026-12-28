package de.kjell.zencompanion

import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.ui.browser.PageHistoryEntry
import de.kjell.zencompanion.ui.browser.PageHistoryEntry.Target
import de.kjell.zencompanion.ui.browser.entriesAhead
import de.kjell.zencompanion.ui.browser.entriesBehind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a long press on Back and Forward lists, as iOS's `PageHistoryMenuTests`. */
class PageHistoryTests {
    private fun places(current: Int, vararg names: String) = PageView.Places(
        names.map { PageView.Place("https://$it.example/", it) },
        current,
    )

    private val opener = PageHistoryEntry(Target.Opener, "Opener", "https://opener.example/")

    @Test
    fun `back lists the nearest page first and leaves the current one out`() {
        val behind = entriesBehind(places(2, "a", "b", "c", "d"), reveals = false, opener = null)
        assertEquals(listOf("b", "a"), behind.map { it.title })
        assertEquals(listOf(Target.Place(1), Target.Place(0)), behind.map { it.target })
    }

    @Test
    fun `forward lists the nearest page first`() {
        val ahead = entriesAhead(places(1, "a", "b", "c", "d"))
        assertEquals(listOf("c", "d"), ahead.map { it.title })
        assertEquals(listOf(Target.Place(2), Target.Place(3)), ahead.map { it.target })
    }

    @Test
    fun `the tab that opened this one comes after its own pages`() {
        val behind = entriesBehind(places(1, "a", "b"), reveals = false, opener = opener)
        assertEquals(listOf(Target.Place(0), Target.Opener), behind.map { it.target })
    }

    @Test
    fun `the opener stands alone while the tab has no list`() {
        assertEquals(listOf(opener), entriesBehind(null, reveals = false, opener = opener))
        assertTrue(entriesBehind(null, reveals = false, opener = null).isEmpty())
        assertTrue(entriesAhead(null).isEmpty())
    }

    @Test
    fun `a page under an error comes first`() {
        val behind = entriesBehind(places(1, "a", "b"), reveals = true, opener = null)
        assertEquals(listOf(Target.Reveal, Target.Place(0)), behind.map { it.target })
        assertEquals("b", behind.first().title)
    }

    @Test
    fun `a page without a title shows its host and an empty page is left out`() {
        val list = PageView.Places(
            listOf(
                PageView.Place("about:blank", ""),
                PageView.Place("https://one.example/x", ""),
                PageView.Place("https://two.example/", "Two"),
            ),
            current = 2,
        )
        val behind = entriesBehind(list, reveals = false, opener = null)
        assertEquals(listOf("one.example"), behind.map { it.title })
        assertEquals(listOf(Target.Place(1)), behind.map { it.target })
    }
}
