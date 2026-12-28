package de.kjell.zencompanion

import de.kjell.zencompanion.data.ClosedEntry
import de.kjell.zencompanion.data.ClosedPage
import de.kjell.zencompanion.data.ClosedPageReason
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.ClosedTabGroup
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.data.searchWords
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * What reaches the archive when a page goes, and what does not: a page the
 * reader closed is remembered, a private one and a new tab nothing was
 * ever loaded in are not.
 *
 * iOS port: `ClosedPagesRecordingTests.swift`.
 */
class ClosedPagesRecordingTests {
    @get:Rule val folder = TemporaryFolder()

    private var clock = 1_000_000L
    private val exit = OpenPagesStore.PageExit(failed = false, browsedAway = false)

    private val a = "https://a.example/"
    private val b = "https://b.example/"

    /**
     * The archive's list for a test, on a file of its own so no test writes
     * the reader's own.
     */
    private fun store(): OpenPagesStore {
        val closedFile = File(folder.newFolder(), "closed-pages.json")
        ClosedPages.start(closedFile)
        return OpenPagesStore(
            folder.newFolder(),
            now = { clock },
            recordClosedPage = ClosedPages::record,
        )
    }

    // MARK: - Search

    private fun closed(url: String, title: String) = ClosedPage(url, url, title, clock, ClosedPageReason.MANUAL)

    @Test
    fun searchFindsTabsByTitleAddressAndSplitHalf() {
        val rows = listOf(
            closed(a, "Left").copy(secondUrl = b, secondTitle = "Right"),
            closed("https://www.vedur.is/en", "Weather in Iceland"),
        ).map { ClosedEntry(null, listOf(it)) }
        fun found(query: String) = rows.filter { it.matches(searchWords(query)) != null }.map { it.pages[0].title }

        assertEquals(listOf("Left", "Weather in Iceland"), found("  "))
        assertEquals(listOf("Weather in Iceland"), found("ICELAND vedur"))
        assertEquals(listOf("Left"), found("right"))
        assertEquals(listOf("Left"), found("b.example"))
        assertEquals(emptyList<String>(), found("iceland left"))
    }

    @Test
    fun searchFindsAGroupByItsNameOrTheTabsInIt() {
        val entry = ClosedEntry(
            ClosedTabGroup("g", "Summer trip"),
            listOf(closed(a, "Flights"), closed(b, "Campsites")),
        )

        assertEquals(emptyList<ClosedPage>(), entry.matches(listOf("summer")))
        assertEquals(listOf("Flights"), entry.matches(listOf("flights"))?.map { it.title })
        assertEquals(listOf("Campsites"), entry.matches(listOf("trip", "camp"))?.map { it.title })
        assertNull(entry.matches(listOf("trip", "hotel")))
    }

    // MARK: - What the reader closed

    @Test
    fun closingAPageFromTheMenuRemembersIt() {
        val pages = store()
        val page = pages.open(a, "A")

        pages.close(page.id)

        val entries = ClosedPages.entries.value
        assertEquals(listOf("https://a.example/"), entries.map { it.url })
        assertEquals(listOf("A"), entries.map { it.title })
        assertEquals(listOf(ClosedPageReason.MANUAL), entries.map { it.reason })
    }

    @Test
    fun aPageThatClosedItselfIsRememberedAsTheReaderClosingIt() {
        // The menu, the swipe and `window.close()` all end on the same close.
        val pages = store()
        val page = pages.open(a)

        pages.close(page.id)

        val entries = ClosedPages.entries.value
        assertEquals(listOf("https://a.example/"), entries.map { it.url })
        assertEquals(listOf<Any?>(null), entries.map { it.title })
        assertEquals(listOf(ClosedPageReason.MANUAL), entries.map { it.reason })
    }

    @Test
    fun closeAllRemembersEveryPage() {
        val pages = store()
        pages.open(a, "A")
        pages.open(b, "B")

        pages.closeAll()

        val entries = ClosedPages.entries.value
        assertEquals(listOf("https://b.example/", "https://a.example/"), entries.map { it.url })
        assertEquals(listOf(ClosedPageReason.MANUAL, ClosedPageReason.MANUAL), entries.map { it.reason })
    }

    // MARK: - What is left out

    @Test
    fun aPrivatePageIsNeverRemembered() {
        val pages = store()
        val page = pages.open(a, "A", privateProfile = "private-1")

        pages.close(page.id)

        assertTrue(ClosedPages.entries.value.isEmpty())
    }

    @Test
    fun aNewTabWithoutAnAddressIsNeverRemembered() {
        val pages = store()
        val blank = pages.open("")

        pages.discard(blank.id)

        assertTrue(pages.pages.value.isEmpty())
        assertTrue(ClosedPages.entries.value.isEmpty())
    }

    // MARK: - What the browser closed by itself

    @Test
    fun aPageThatRunsOutOfItsLifetimeIsRememberedAsAutomatic() {
        val pages = store()
        val page = pages.open(a, "A")
        pages.endSession { exit }

        clock += 86_400_000L
        pages.closeExpired(KeptPageLifetime.DAY)

        assertTrue(pages.pages.value.isEmpty())
        val entries = ClosedPages.entries.value
        assertEquals(listOf("https://a.example/"), entries.map { it.url })
        assertEquals(listOf(ClosedPageReason.AUTOMATIC), entries.map { it.reason })
    }

    @Test
    fun aPageThatNeverLoadedIsLetGoAtTheEndWithoutAnEntry() {
        val pages = store()
        pages.open("")
        pages.open(a, "A")

        pages.endSession { exit }

        assertEquals("The page that loaded stays", 1, pages.pages.value.size)
        assertTrue("A new tab nothing was loaded in has not closed", ClosedPages.entries.value.isEmpty())
    }

    @Test
    fun aPageThatStaysIsNotRemembered() {
        val pages = store()
        pages.open(a, "A")

        pages.endSession { exit }

        assertEquals("Every page stays by default", 1, pages.pages.value.size)
        assertTrue(ClosedPages.entries.value.isEmpty())
    }

    @Test
    fun anAddressKeepsNoLoginWhenItIsRemembered() {
        val pages = store()
        val page = pages.open("https://reader:secret@a.example/private", "A")

        pages.close(page.id)

        assertEquals(listOf("https://a.example/private"), ClosedPages.entries.value.map { it.url })
    }
}
