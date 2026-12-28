package de.kjell.zencompanion

import de.kjell.zencompanion.data.ClosedPageReason
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.browser.LinkSheet
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The sheet for links from other apps: its page is no tab until it is kept. */
class LinkSheetTests {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private var clock = 0L
    private val closed = mutableListOf<Pair<String?, ClosedPageReason>>()
    private val a = "https://a.example/"
    private val b = "https://b.example/"

    private fun browser(isLinkSheet: Boolean, dir: File = folder.newFolder()) = BrowserPages(
        SplitFakeAppContext(),
        OpenPagesStore(dir, recordClosedPage = { url, _, reason, _ -> closed += url to reason }),
        SplitFakeBrowserRepository(),
        isLinkSheet = isLinkSheet,
    )

    private fun sheet(dir: File = folder.newFolder()) = LinkSheet(browser(isLinkSheet = true, dir), now = { clock })

    @Test
    fun theNextLinkSendsTheOneBeforeToTheArchive() {
        val sheet = sheet()
        sheet.open(a)
        sheet.open(b)

        assertEquals(listOf(b), sheet.pages.store.pages.value.map { it.url })
        assertEquals(b, sheet.pages.active?.startUrl)
        assertEquals(listOf(a to ClosedPageReason.MANUAL), closed)
    }

    @Test
    fun closingWaitsForTheSheetToBeOffTheScreen() {
        val sheet = sheet()
        sheet.open(a)

        sheet.close()
        assertTrue(sheet.isShown)
        assertEquals(1, sheet.pages.store.pages.value.size)

        sheet.finish()
        assertFalse(sheet.isShown)
        assertNull(sheet.pages.active)
        assertEquals(listOf(a to ClosedPageReason.MANUAL), closed)
    }

    @Test
    fun aKeptPageMovesOverAsItIs() {
        val sheet = sheet()
        val tabs = browser(isLinkSheet = false)
        val before = tabs.open(b)
        sheet.open(a)
        val session = sheet.pages.active!!

        sheet.keep(tabs, picture = null)

        assertFalse(sheet.isShown)
        assertTrue(sheet.pages.store.pages.value.isEmpty())
        assertSame(session, tabs.active)
        assertTrue(session.isActive())
        assertEquals(listOf(before.id, session.id), tabs.store.pages.value.map { it.id })
        assertTrue(closed.isEmpty())
        // What changes in it from now on is the tab's.
        session.viewModel.onCurrentUrlChange("https://a.example/next")
        assertEquals("https://a.example/next", tabs.store.page(session.id)?.url)
        tabs.close(session.id)
        assertEquals(before.id, tabs.active?.id)
    }

    @Test
    fun aPopupIsKeptWithThePageThatOpenedIt() {
        val sheet = sheet()
        val tabs = browser(isLinkSheet = false)
        sheet.open(a)
        val opener = sheet.pages.active!!
        val popup = sheet.pages.open(b, openerId = opener.id)

        sheet.keep(tabs, picture = null)

        assertEquals(popup.id, tabs.active?.id)
        assertTrue(tabs.canReturnToOpener(popup.id))
        tabs.close(popup.id)
        assertEquals(opener.id, tabs.active?.id)
    }

    @Test
    fun itWaitsAnHourForTheReaderAndNoLonger() {
        val sheet = sheet()
        sheet.open(a)

        sheet.appLeft()
        clock += LinkSheet.LIFETIME_MS - 1
        sheet.appReturned()
        assertTrue(sheet.isShown)

        sheet.appLeft()
        clock += LinkSheet.LIFETIME_MS
        sheet.appReturned()
        assertFalse(sheet.isShown)
        // Nobody closed it: the archive says so.
        assertEquals(listOf(a to ClosedPageReason.AUTOMATIC), closed)
    }

    @Test
    fun aNewStartFindsThePageInTheArchive() {
        val dir = folder.newFolder()
        val sheet = sheet(dir)
        sheet.open(a)
        sheet.pages.saveStayingPages()

        val next = sheet(dir)

        assertFalse(next.isShown)
        assertTrue(next.pages.store.pages.value.isEmpty())
        assertEquals(listOf(a to ClosedPageReason.AUTOMATIC), closed)
    }

    @Test
    fun keepTabOpenIsForTabsOnly() {
        val sheet = sheet()
        sheet.open(a)
        assertFalse(sheet.pages.offersKeepOpen(sheet.pages.store.tabs().first()))
    }
}
