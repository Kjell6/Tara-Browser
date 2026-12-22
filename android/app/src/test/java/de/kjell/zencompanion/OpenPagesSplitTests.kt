package de.kjell.zencompanion

import de.kjell.zencompanion.data.ClosedPageReason
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.data.OpenSplit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The split-view store, one to one with iOS's `SplitViewTests`: a split is
 * one tab in the deck, the neighbours and the saved pages, with its own
 * ratio, active half and close semantics.
 *
 * iOS port: `SplitViewTests.swift` (the store cases; geometry and gesture
 * tests live with the split geometry).
 */
class OpenPagesSplitTests {
    @get:Rule val folder = TemporaryFolder()

    private var clock = 1_000L
    private val exit = OpenPagesStore.PageExit(failed = false, pinnedHere = false, browsedAway = false)

    private val a = "https://a.example/"
    private val b = "https://b.example/"
    private val c = "https://c.example/"
    private val d = "https://d.example/"

    private fun tick() {
        clock += 1
    }

    private fun store(
        dir: File = folder.root,
        archived: MutableList<Pair<String?, ClosedPageReason>>? = null,
    ) = OpenPagesStore(
        dir,
        now = { clock },
        recordClosedPage = { url, _, reason, _ ->
            archived?.add(url to reason)
        },
    )

    private fun keep(pages: OpenPagesStore, vararg ids: String) {
        for (id in ids) pages.promote(id) { exit }
    }

    // MARK: - Making a split

    @Test
    fun testTwoPagesBecomeOneTabAndSecondPaneIsActive() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)

        val split = pages.makeSplit(first.id, second.id)

        assertNotNull(split)
        assertEquals(1, pages.splits.value.size)
        assertEquals("Both pages are still open pages", listOf(first.id, second.id), pages.pages.value.map { it.id })
        assertEquals("A split is one tab", 1, pages.tabs().size)
        assertEquals(split?.id, pages.tabs().first().id)
        assertEquals(listOf(first.id, second.id), pages.tabs().first().pages.map { it.id })
        assertEquals(0.5f, pages.tabs().first().split?.ratio ?: 0f, 0.0001f)
        assertEquals(second.id, pages.activeId.value)
        assertEquals(split?.id, pages.activeTab?.id)
    }

    @Test
    fun testAddingAnAddressOpensItAsTheSecondPane() {
        val pages = store()
        val first = pages.open(a)

        val split = pages.makeSplit(first.id, adding = b)

        assertNotNull(split)
        assertEquals(2, pages.pages.value.size)
        assertEquals(1, pages.tabs().size)
        val second = pages.page(split!!.secondId)
        assertEquals(b, second?.url)
        assertEquals(second?.id, pages.activeId.value)
        // The new page is a real open page owned by the same store.
        assertEquals(second, pages.page(second?.id ?: ""))
        assertTrue(pages.tabs().single().pages.contains(second))
    }

    @Test
    fun testMakingASplitFromASplitPageTakesItAndLeavesItsOtherHalf() {
        val pages = store()
        val aPage = pages.open(a)
        val bPage = pages.open(b)
        val cPage = pages.open(c)
        pages.makeSplit(aPage.id, bPage.id)

        pages.makeSplit(cPage.id, bPage.id)

        assertEquals(1, pages.splits.value.size)
        assertEquals(cPage.id, pages.splits.value.first().firstId)
        assertEquals(bPage.id, pages.splits.value.first().secondId)
        assertEquals(2, pages.tabs().size)
        assertTrue(pages.tabs().any { it.pages.map { page -> page.id } == listOf(aPage.id) })
        assertTrue(pages.tabs().any { it.pages.map { page -> page.id } == listOf(cPage.id, bPage.id) })
    }

    // MARK: - Handle ratio, swap and separate

    @Test
    fun testRatioIsClampedAndPersistedOnTheSplit() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!

        pages.setSplitRatio(0.1f, split.id)
        assertEquals(0.2f, pages.split(split.id)?.ratio ?: 0f, 0.0001f)
        pages.setSplitRatio(0.9f, split.id)
        assertEquals(0.8f, pages.split(split.id)?.ratio ?: 0f, 0.0001f)
        pages.setSplitRatio(2f / 3f, split.id)
        assertEquals(2f / 3f, pages.split(split.id)?.ratio ?: 0f, 0.0001f)
    }

    @Test
    fun testSwapExchangesPanesAndKeepsTheActiveSide() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!
        assertEquals("Second pane starts active", second.id, pages.activeId.value)

        pages.swapSplit(split.id)

        assertEquals(second.id, pages.split(split.id)?.firstId)
        assertEquals(first.id, pages.split(split.id)?.secondId)
        assertEquals("The active pane stays the bottom/right pane", first.id, pages.activeId.value)
        assertEquals(listOf(second.id, first.id), pages.tabs().first().pages.map { it.id })
    }

    @Test
    fun testSeparateKeepsBothPagesAsNormalTabs() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val third = pages.open(c)
        val split = pages.makeSplit(first.id, second.id)!!
        pages.activate(second.id)

        pages.separateSplit(split.id)

        assertTrue(pages.splits.value.isEmpty())
        assertEquals(3, pages.tabs().size)
        assertEquals(setOf(first.id, second.id, third.id), pages.tabs().map { it.id }.toSet())
        assertTrue(pages.tabs().all { it.split == null })
        assertEquals(second.id, pages.activeId.value)
    }

    // MARK: - Closing

    @Test
    fun testClosingOneHalfClosesThatPageAndLeavesTheOtherAsANormalTab() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val third = pages.open(c)
        pages.makeSplit(first.id, second.id)
        assertEquals(second.id, pages.activeId.value)

        val stillOpen = pages.closeSplitPane(first.id)

        assertTrue(stillOpen)
        assertTrue(pages.splits.value.isEmpty())
        assertNull(pages.page(first.id))
        assertEquals(listOf(second.id, third.id), pages.pages.value.map { it.id })
        assertEquals("The remaining half stays on screen", second.id, pages.activeId.value)
        assertEquals(listOf(second.id, third.id), pages.tabs().map { it.id })
    }

    @Test
    fun testClosingTheActiveHalfBringsTheOtherHalfBackOnScreen() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val other = pages.open(c)
        pages.makeSplit(first.id, second.id)
        assertEquals(second.id, pages.activeId.value)

        pages.closeSplitPane(second.id)

        assertTrue(pages.splits.value.isEmpty())
        assertEquals("The other half becomes the full-screen tab", first.id, pages.activeId.value)
        assertEquals(listOf(first.id, other.id), pages.pages.value.map { it.id })
        assertEquals(first.id, pages.activeTab?.id)
    }

    @Test
    fun testClosingTheSplitCardClosesBothPagesAndOpensTheNextTab() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!
        val other = pages.open(c)

        assertEquals("Opening a new page made its own tab active", other.id, pages.activeId.value)
        pages.closeTab(split.id)

        assertTrue(pages.splits.value.isEmpty())
        assertNull(pages.page(first.id))
        assertNull(pages.page(second.id))
        assertEquals(listOf(other.id), pages.pages.value.map { it.id })
        assertEquals(other.id, pages.activeId.value)
    }

    @Test
    fun testClosingAllClearsSplits() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        pages.makeSplit(first.id, second.id)

        pages.closeAll()

        assertTrue(pages.pages.value.isEmpty())
        assertTrue(pages.splits.value.isEmpty())
        assertTrue(pages.tabs().isEmpty())
        assertNull(pages.activeId.value)
    }

    // MARK: - Order in the deck and neighbours

    @Test
    fun testSplitCountsAsOneTabInDeckAndNeighbours() {
        clock = 1_000L
        val pages = store()
        val first = pages.open(a)
        tick()
        val bPage = pages.open(b)
        tick()
        val cPage = pages.open(c)
        tick()
        val dPage = pages.open(d)
        tick()

        val split = pages.makeSplit(bPage.id, cPage.id)!!
        // makeSplit activates the second half: recency order ends with the split.
        assertEquals(3, pages.tabs().size)
        assertEquals(listOf(first.id, dPage.id, split.id), pages.recencyTabs().map { it.id })
        assertEquals(dPage.id, pages.neighbours().first?.id)
        assertNull(pages.neighbours().second)

        // Moving to the other half of the split is still the same tab.
        pages.activate(cPage.id)
        assertEquals(dPage.id, pages.neighbours().first?.id)
        assertEquals(split.id, pages.activeTab?.id)

        // A frozen switching order treats the split as one stop in both
        // directions: back to d and forward to the split.
        pages.beginSwitching()
        pages.activate(dPage.id)
        assertEquals(first.id, pages.neighbourTabs().first?.id)
        assertEquals("The split is the next single stop", split.id, pages.neighbourTabs().second?.id)
        val next = pages.neighbours().second
        assertEquals(split.id, pages.tabContaining(next?.id ?: "")?.id)
        pages.activate(next?.id ?: "")
        assertEquals("Swiping to either half lands on the split", split.id, pages.activeTab?.id)
        pages.releaseSwitchingOrder()

        // Back at rest the split is one card next to the current tab.
        pages.activate(dPage.id)
        assertEquals(listOf(first.id, split.id, dPage.id), pages.recencyTabs().map { it.id })
        assertEquals(split.id, pages.tabContaining(pages.neighbours().first?.id ?: "")?.id)
    }

    @Test
    fun testComingBackToASplitKeepsTheHalfLastUsed() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!
        pages.open(c)

        val tab = pages.tabs().first { it.id == split.id }
        assertEquals(second.id, pages.representative(of = tab).id)

        pages.activate(first.id)
        pages.open(d)
        assertEquals(first.id, pages.representative(of = tab).id)
    }

    @Test
    fun testSwitchingOrderHoldsTheSplitAsOneStop() {
        val pages = store()
        val aPage = pages.open(a)
        val bPage = pages.open(b)
        val cPage = pages.open(c)
        val split = pages.makeSplit(bPage.id, cPage.id)!!
        pages.activate(aPage.id)

        pages.beginSwitching()
        assertEquals(listOf(split.id, aPage.id), pages.deckTabs().map { it.id })
        val previous = pages.neighbourTabs().first
        assertEquals(split.id, previous?.id)
        pages.activate(previous!!.primary.id)
        assertEquals(split.id, pages.activeTab?.id)
        // Frozen order still sees the split as one stop with a page behind it.
        assertNull(pages.neighbourTabs().first)
        assertEquals(aPage.id, pages.neighbourTabs().second?.id)
        pages.releaseSwitchingOrder()
    }

    // MARK: - Persistence

    @Test
    fun testSplitAndRatioSurviveARestartWithItsKeptPages() {
        val dir = folder.newFolder()
        val pages = store(dir)
        val first = pages.open(a, title = "A")
        val second = pages.open(b, title = "B")
        val split = pages.makeSplit(first.id, second.id)!!
        pages.setSplitRatio(2f / 3f, split.id)
        keep(pages, first.id, second.id)
        pages.endSession { exit }

        val reopened = store(dir)

        assertEquals(listOf(first.id, second.id), reopened.pages.value.map { it.id })
        assertEquals(1, reopened.splits.value.size)
        assertEquals(first.id, reopened.splits.value.first().firstId)
        assertEquals(second.id, reopened.splits.value.first().secondId)
        assertEquals(2f / 3f, reopened.splits.value.first().ratio, 0.0001f)
        assertEquals(1, reopened.tabs().size)
        assertEquals(listOf(first.id, second.id), reopened.tabs().first().pages.map { it.id })
        assertNull(reopened.activeId.value)
    }

    @Test
    fun testAHalfThatDidNotStayComesBackAsANormalPage() {
        val dir = folder.newFolder()
        val pages = store(dir)
        val first = pages.open(a, title = "A")
        // An untouched tab from a space is discarded when the browser closes.
        val second = pages.open(b, openedFromSpace = true)
        pages.makeSplit(first.id, second.id)
        keep(pages, first.id)
        pages.endSession { exit }

        val reopened = store(dir)

        assertEquals(listOf(first.id), reopened.pages.value.map { it.id })
        assertTrue(reopened.splits.value.isEmpty())
        assertEquals(listOf(first.id), reopened.tabs().map { it.id })
    }

    @Test
    fun testClosingAHalfDoesNotLeaveAStaleSplitOnDisk() {
        val dir = folder.newFolder()
        val pages = store(dir)
        val first = pages.open(a, title = "A")
        val second = pages.open(b, title = "B")
        pages.makeSplit(first.id, second.id)
        keep(pages, first.id, second.id)
        pages.closeSplitPane(second.id)
        pages.endSession { exit }

        val reopened = store(dir)

        assertEquals(listOf(first.id), reopened.pages.value.map { it.id })
        assertTrue(reopened.splits.value.isEmpty())
    }

    @Test
    fun oldStoredPagesWithoutSplitsStillLoad() {
        val raw = """[{"id":"a","url":"https://a.example/","title":"A","keptAt":1,"lastUsedAt":1}]"""
        val stored = OpenPagesStore.decodeStored(raw)
        assertEquals(listOf("a"), stored.pages.map { it.id })
        assertTrue(stored.splits.isEmpty())
    }

    @Test
    fun aSplitWithOnlyOneHalfOnDiskComesBackAsANormalPage() {
        val raw = """[{"id":"a","url":"https://a.example/","title":"A","keptAt":1,"lastUsedAt":1,""" +
            """"splitID":"s","splitPart":0,"splitRatio":0.5}]"""
        val stored = OpenPagesStore.decodeStored(raw)
        assertEquals(listOf("a"), stored.pages.map { it.id })
        assertTrue(stored.splits.isEmpty())
    }

    @Test
    fun aRestoredSplitClampsItsStoredRatio() {
        val pages = listOf(
            OpenPage(id = "a", url = a, title = "A", keptAt = 1L, lastUsedAt = 1L),
            OpenPage(id = "b", url = b, title = "B", keptAt = 1L, lastUsedAt = 1L),
        )
        val encoded = OpenPagesStore.encode(pages, listOf(OpenSplit("s", "a", "b", ratio = 0.95f)))
        val stored = OpenPagesStore.decodeStored(encoded)
        assertEquals(0.8f, stored.splits.single().ratio, 0.0001f)
    }

    @Test
    fun aPrivateHalfSurvivesWithItsSplitAndIsNotArchivedOnClose() {
        val dir = folder.newFolder()
        val archived = mutableListOf<Pair<String?, ClosedPageReason>>()
        val pages = store(dir, archived)
        val privatePage = pages.open(a, title = "A", privateProfile = "private-a")
        val normal = pages.open(b, title = "B")
        val split = pages.makeSplit(privatePage.id, normal.id)!!
        keep(pages, privatePage.id, normal.id)
        pages.endSession { exit }

        val reopened = store(dir, archived)
        assertEquals(listOf(privatePage.id, normal.id), reopened.pages.value.map { it.id })
        assertEquals("private-a", reopened.page(privatePage.id)?.privateProfile)
        assertEquals(split.id, reopened.splits.value.single().id)

        reopened.closeTab(split.id)
        assertEquals(
            // The normal half is archived; the private half never is.
            listOf(b to ClosedPageReason.MANUAL),
            archived.filter { it.first == a || it.first == b },
        )
    }

    // MARK: - Expiry

    @Test
    fun anExpiredSplitClosesAsOneTab() {
        val archived = mutableListOf<Pair<String?, ClosedPageReason>>()
        val pages = store(archived = archived)
        val first = pages.open(a, title = "A")
        val second = pages.open(b, title = "B")
        val active = pages.open(c, title = "C")
        pages.makeSplit(first.id, second.id)
        pages.activate(active.id)
        keep(pages, first.id, second.id, active.id)

        clock += KeptPageLifetime.DAY.millis!!
        pages.closeExpired(KeptPageLifetime.DAY)

        assertEquals(listOf(active.id), pages.pages.value.map { it.id })
        assertTrue(pages.splits.value.isEmpty())
        assertEquals(
            listOf(a to ClosedPageReason.AUTOMATIC, b to ClosedPageReason.AUTOMATIC),
            archived.filter { it.first == a || it.first == b },
        )
    }

    @Test
    fun theSplitOnScreenNeverExpires() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!
        keep(pages, first.id, second.id)

        clock += 10 * KeptPageLifetime.DAY.millis!!
        pages.closeExpired(KeptPageLifetime.DAY)

        assertEquals(split.id, pages.activeTab?.id)
        assertEquals(listOf(first.id, second.id), pages.pages.value.map { it.id })
        assertFalse(pages.splits.value.isEmpty())
    }

    @Test
    fun theHalfThatANewSplitLeavesBehindWasInUseUntilNow() {
        val lifetime = KeptPageLifetime.DAY
        for (typed in listOf(false, true)) {
            val pages = store(dir = folder.newFolder())
            val first = pages.open(a)
            val left = pages.open(b)
            val other = pages.open(c)
            pages.makeSplit(first.id, left.id)
            pages.activate(first.id)
            keep(pages, first.id, left.id, other.id)

            clock += 2 * lifetime.millis!!
            if (typed) pages.makeSplit(first.id, adding = d) else pages.makeSplit(first.id, other.id)
            pages.closeExpired(lifetime)

            assertNotNull("It was on screen until now", pages.page(left.id))
            assertEquals(1, pages.splits.value.size)
        }
    }

    // MARK: - Both halves are on screen

    @Test
    fun testAnotherPageInFrontEndsThePicker() {
        val pages = store()
        val first = pages.open(a)
        pages.beginSplitSetup(first.id)
        assertTrue(pages.isSettingUpSplit)

        pages.open(b)

        assertFalse("The picker went with the page it was opened from", pages.isSettingUpSplit)
        pages.activate(first.id)
        assertFalse(pages.isSettingUpSplit)
    }

    @Test
    fun testClosingThePageEndsItsPicker() {
        val pages = store()
        val first = pages.open(a)
        pages.beginSplitSetup(first.id)

        pages.close(first.id)

        assertFalse(pages.isSettingUpSplit)
    }

    @Test
    fun testBothHalvesAreOnScreen() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val hidden = pages.open(c)
        val split = pages.makeSplit(first.id, second.id)!!

        assertTrue(pages.isOnScreen(first.id))
        assertTrue(pages.isOnScreen(second.id))
        assertFalse(pages.isOnScreen(hidden.id))

        pages.separateSplit(split.id)
        assertFalse(pages.isOnScreen(first.id))
    }

    @Test
    fun testAPinInTheOtherHalfDoesNotCloseIt() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        keep(pages, first.id, second.id)
        pages.makeSplit(first.id, second.id)

        pages.pinned(first.id, a) { one, two -> one == two }

        assertNotNull("It is still on screen", pages.page(first.id))
        assertEquals(1, pages.splits.value.size)
    }

    @Test
    fun testLeavingASplitCountsBothHalvesAsUsed() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val third = pages.open(c, activates = false)
        pages.makeSplit(first.id, second.id)
        clock += 50

        pages.activate(third.id)

        assertEquals(clock, pages.page(first.id)?.lastUsedAt)
        assertEquals(clock, pages.page(second.id)?.lastUsedAt)
    }
}
