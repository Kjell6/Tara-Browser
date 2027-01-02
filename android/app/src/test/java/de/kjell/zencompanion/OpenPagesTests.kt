package de.kjell.zencompanion

import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.TabSortOrder
import de.kjell.zencompanion.data.KeptPagesPolicy
import de.kjell.zencompanion.data.LeaveAction
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenPagesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OpenPagesTests {
    @get:Rule val folder = TemporaryFolder()

    private var clock = 1_000_000L
    private val exit = OpenPagesStore.PageExit(failed = false, browsedAway = false)

    private fun store(dir: java.io.File = folder.root) =
        // Recording is tested on its own: these pages never touch the archive.
        OpenPagesStore(dir, now = { clock }, recordClosedPage = { _, _, _, _ -> })

    private val a = "https://a.example/"
    private val b = "https://b.example/"
    private val c = "https://c.example/"

    @Test
    fun aPageTakesItsLatestAddressAcrossARestart() {
        val pages = store()
        val page = pages.open(a, "A")
        pages.promote(page.id) { exit }

        pages.update(page.id, b, "")
        pages.update(page.id, "", "B")

        val reopened = store().pages.value.single()
        assertEquals(b, reopened.url)
        assertEquals("B", reopened.title)
    }

    @Test
    fun firstSaveIsImmediateAndQueuedUpdatesCannotRestoreClearedTabs() {
        val waiting = mutableListOf<Runnable>()
        val pages = OpenPagesStore(
            folder.root,
            now = { clock },
            recordClosedPage = { _, _, _, _ -> },
            disk = { waiting += it },
        )
        val page = pages.open(a, "A")
        pages.promote(page.id) { exit }
        assertEquals(a, store().pages.value.single().url)
        pages.update(page.id, b, "B")
        assertEquals(b, store().pages.value.single().url)
        pages.update(page.id, b, "Updated")
        // The list in memory is current at once, the file follows.
        assertEquals(b, pages.pages.value.single().url)
        assertEquals("B", store().pages.value.single().title)

        // Leaving the app does not wait for the writer.
        pages.writeNow()
        assertEquals(b, store().pages.value.single().url)

        // A write that was still waiting must not bring cleared pages back.
        pages.update(page.id, b, "Queued")
        pages.close(page.id)
        assertTrue(store().pages.value.isEmpty())
        val another = pages.open(c)
        pages.promote(another.id) { exit }
        pages.update(another.id, c, "Queued")
        pages.closeAll()
        waiting.forEach { it.run() }
        assertTrue(store().pages.value.isEmpty())
    }

    @Test
    fun expirySeesRecentUseAndSeparatedTabsEvenIfTheWriterNeverRuns() {
        val pages = OpenPagesStore(folder.root, now = { clock }, disk = { _ -> })
        val first = pages.open(a)
        val second = pages.open(b)
        pages.promote { exit }
        clock += 1000
        pages.activate(first.id)
        assertEquals(clock, store().page(first.id)?.lastUsedAt)
        val split = requireNotNull(pages.makeSplit(first.id, second.id))
        assertEquals(1, store().tabs().size)
        pages.separateSplit(split.id)
        assertEquals(2, store().tabs().size)
        clock += 1000
        pages.endSession { exit }
        assertEquals(clock, store().lastUsedPage()?.lastUsedAt)
    }

    @Test
    fun leavingRetriesAFailedWriteWithoutAnotherTabChange() {
        val dir = folder.newFile()
        val pages = store(dir)
        val page = pages.open(a)
        pages.promote(page.id) { exit }
        assertTrue(dir.delete())
        pages.writeNow()
        assertEquals(a, store(dir).pages.value.single().url)
    }

    @Test
    fun aPageKeepsItsOwnZoomAcrossARestart() {
        val pages = store()
        val page = pages.open(a)
        pages.promote(page.id) { exit }
        pages.updateZoom(page.id, 1.25f)

        // The next launch reads the page back at the zoom it was left at, not
        // at the Settings level that would start a new page.
        assertEquals(1.25f, store().pages.value.single().zoom ?: 0f, 0.0001f)
    }

    @Test
    fun aPageFromBeforeStoredZoomsStillLoads() {
        val raw = """[{"id":"a","url":"https://a.example/","title":"A","keptAt":1,"lastUsedAt":1}]"""
        val page = OpenPagesStore.decode(raw).single()
        assertEquals("https://a.example/", page.url)
        assertEquals("A", page.title)
        // No zoom of its own: the reader's setting starts it, as a new page.
        assertNull(page.zoom)
    }

    @Test
    fun aPageKeepsItsOwnDesktopChoiceAcrossARestart() {
        val pages = store()
        val page = pages.open(a)
        pages.promote(page.id) { exit }
        pages.updateDesktop(page.id, true)

        // The next launch reads the page back in desktop mode, whatever the
        // Settings default says then.
        assertEquals(true, store().pages.value.single().desktop)
    }

    @Test
    fun theDesktopChoiceSurvivesTheJsonAndOldPagesStillLoad() {
        val stored = listOf(
            OpenPage(id = "a", url = a, title = "A", keptAt = 1L, lastUsedAt = 1L, desktop = true),
            OpenPage(id = "b", url = b, title = "B", keptAt = 2L, lastUsedAt = 2L, desktop = false),
            OpenPage(id = "c", url = c, title = "C", keptAt = 3L, lastUsedAt = 3L),
        )
        val read = OpenPagesStore.decode(OpenPagesStore.encode(stored))
        assertEquals(listOf<Boolean?>(true, false, null), read.map { it.desktop })

        // A file from before pages kept a choice has no key: it loads, and the
        // Settings default starts it.
        val raw = """[{"id":"a","url":"https://a.example/","title":"A","keptAt":1,"lastUsedAt":1}]"""
        assertNull(OpenPagesStore.decode(raw).single().desktop)
    }

    @Test
    fun thePageOnScreenLastIsTheOneToReopen() {
        val pages = store()
        val first = pages.open(a)
        pages.promote(first.id) { exit }
        clock += 10
        val second = pages.open(b)
        pages.promote(second.id) { exit }
        pages.activate(first.id)
        // Leaving the app marks the page on screen as used then.
        clock += 10
        pages.markActiveUsed()

        assertEquals(first.id, store().lastUsedPage()?.id)
    }

    @Test
    fun nothingToReopenWithoutSavedPages() {
        assertNull(store().lastUsedPage())
    }

    @Test
    fun aNewOrFailedPageIsNotSavedToStay() {
        val pages = store()
        val blank = pages.open("")
        pages.promote(blank.id) { exit }
        assertFalse(pages.page(blank.id)!!.isKept)

        val failed = pages.open(a)
        pages.promote(failed.id) { exit.copy(failed = true) }
        assertFalse(pages.page(failed.id)!!.isKept)
    }

    @Test
    fun anUntouchedTabFromASpaceDoesNotStayButOneBrowsedAwayFromDoes() {
        val pages = store()
        pages.open(a, openedFromSpace = true)
        pages.endSession { exit }
        assertTrue(pages.pages.value.isEmpty())

        val browsed = pages.open(a, openedFromSpace = true)
        pages.endSession { exit.copy(browsedAway = true) }
        assertEquals(listOf(browsed.id), pages.pages.value.map { it.id })
    }

    @Test
    fun leavePolicy() {
        fun action(
            isKept: Boolean = false,
            url: String = a,
            failed: Boolean = false,
            fromSpace: Boolean = false,
            browsedAway: Boolean = false,
        ) = KeptPagesPolicy.onLeave(isKept, url, failed, fromSpace, browsedAway)

        assertEquals(LeaveAction.UPDATE, action(isKept = true))
        assertEquals(LeaveAction.KEEP, action())
        assertEquals(LeaveAction.DISCARD, action(url = "about:blank"))
        assertEquals(LeaveAction.DISCARD, action(url = ""))
        assertEquals(LeaveAction.DISCARD, action(failed = true))
        assertEquals(LeaveAction.DISCARD, action(fromSpace = true))
        assertEquals(LeaveAction.KEEP, action(fromSpace = true, browsedAway = true))
    }

    @Test
    fun neighboursFollowTheRecencyOrder() {
        val pages = store()
        pages.open(a)
        val second = pages.open(b)
        val third = pages.open(c)

        pages.activate(second.id)

        val (previous, next) = pages.neighbours()
        assertEquals(second.id, pages.recencyOrder().last().id)
        assertEquals(third.id, previous?.id)
        assertEquals(null, next?.id)
    }

    /** By creation date a tab keeps its place, however often it is used. */
    @Test
    fun creationOrderKeepsTheTabOnScreenInItsPlace() {
        val pages = store()
        val first = pages.open(a)
        clock += 1
        val second = pages.open(b)
        clock += 1
        val third = pages.open(c)
        clock += 1
        pages.activate(second.id)
        assertEquals(listOf(first.id, third.id, second.id), pages.deckOrder().map { it.id })

        pages.setSortOrder(TabSortOrder.CREATED)

        assertEquals(listOf(first.id, second.id, third.id), pages.deckOrder().map { it.id })
        val (previous, next) = pages.neighbours()
        assertEquals(first.id, previous?.id)
        assertEquals(third.id, next?.id)
    }

    /** Changed right after a swipe, the order the swipe held gives way at once. */
    @Test
    fun anotherSortOrderReplacesTheOneHeldByASwipe() {
        val pages = store()
        val first = pages.open(a)
        clock += 1
        val second = pages.open(b)
        clock += 1
        pages.activate(first.id)
        pages.beginSwitching()

        pages.setSortOrder(TabSortOrder.CREATED)

        assertEquals(listOf(first.id, second.id), pages.deckOrder().map { it.id })
    }

    @Test
    fun creationDateSurvivesARestart() {
        val pages = store()
        val first = pages.open(a)
        clock += 1
        val second = pages.open(b)
        clock += 1
        // The older tab loads, and so stays, after the newer one.
        pages.promote(second.id) { exit }
        clock += 1
        pages.promote(first.id) { exit }
        pages.activate(first.id)

        val reopened = store()
        reopened.setSortOrder(TabSortOrder.CREATED)

        assertEquals(listOf(first.id, second.id), reopened.deckOrder().map { it.id })
    }

    /** A file from a build without the date: a page was first saved right after it opened. */
    @Test
    fun aPageWithoutACreationDateTakesTheOneItWasKeptAt() {
        val raw = """[{"id":"a","url":"https://a.example/","title":"A","keptAt":1,"lastUsedAt":9}]"""
        assertEquals(1L, OpenPagesStore.decode(raw).single().createdAt)
    }

    /**
     * A new page comes in right of the page on screen, even when that one is
     * not the newest; once it has loaded it takes its place by date.
     */
    @Test
    fun aNewPageStandsBesideThePageItWasOpenedFrom() {
        val pages = store()
        pages.setSortOrder(TabSortOrder.CREATED)
        val first = pages.open(a)
        clock += 1
        val second = pages.open(b)
        clock += 1
        pages.activate(first.id)
        clock += 1

        val new = pages.open("")
        assertEquals(first.id, pages.neighbours().first?.id)
        assertNull(pages.neighbours().second)
        assertEquals(listOf(first.id, second.id, new.id), pages.deckOrder().map { it.id })

        pages.update(new.id, c, "C")
        assertEquals(second.id, pages.neighbours().first?.id)
    }

    @Test
    fun closingTheActivePageBringsBackTheOneUsedLast() {
        val pages = store()
        val first = pages.open(a)
        clock += 1
        val second = pages.open(b)
        clock += 1
        pages.open(c)
        clock += 1
        pages.activate(first.id)
        clock += 1
        pages.activate(second.id)

        assertEquals(first.id, pages.close(second.id))
    }

    @Test
    fun closingANewPageBringsBackThePageBeforeIt() {
        val pages = store()
        val before = pages.open(a)
        clock += 1
        val blank = pages.open("")

        assertEquals(blank.id, pages.activeId.value)
        assertEquals(before.id, pages.close(blank.id))
        assertEquals(before.id, pages.activeId.value)
    }

    @Test
    fun aPageWithoutAnAddressIsNeverPutBack() {
        val blank = OpenPage(id = "blank", url = "", title = "", keptAt = clock, lastUsedAt = clock)
        java.io.File(folder.root, "pages.json").writeText(OpenPagesStore.encode(listOf(blank)))

        assertTrue(store().pages.value.isEmpty())
    }

    @Test
    fun aPageWithoutAnAddressIsNeverWritten() {
        val blank = OpenPage(id = "blank", url = "", title = "", keptAt = clock, lastUsedAt = clock)
        val kept = OpenPage(id = "kept", url = a, title = "A", keptAt = clock, lastUsedAt = clock)

        assertEquals(listOf("kept"), OpenPagesStore.persisted(listOf(blank, kept)).map { it.id })
    }

    @Test
    fun frozenDeckDropsClosedTabsAndAppendsNewOnesWithTheirLatestTitle() {
        val pages = store()
        val first = pages.open(a)
        val middle = pages.open(b)
        val last = pages.open(c)
        pages.beginSwitching()
        pages.discard(middle.id)
        val added = pages.open(b, openerId = first.id)
        pages.update(added.id, b, "New title")

        val deck = pages.deckTabs()
        assertEquals(listOf(first.id, last.id, added.id), deck.map { it.id })
        assertEquals("New title", deck.last().primary.title)
    }

    @Test
    fun switchingKeepsTheOrderUntilThePageIsChosen() {
        val pages = store()
        pages.open(a)
        val second = pages.open(b)
        val third = pages.open(c)

        pages.beginSwitching()
        pages.activate(second.id)

        assertEquals(third.id, pages.neighbours().second?.id)
        // The deck shows the same order: the page swiped to is not in front.
        assertEquals(third.id, pages.deckOrder().last().id)

        pages.releaseSwitchingOrder()
        assertEquals(second.id, pages.deckOrder().last().id)
    }

    @Test
    fun aMovedPageKeepsItsPlaceAcrossARestart() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        val third = pages.open(c)
        listOf(first, second, third).forEach { pages.promote(it.id) { exit } }

        pages.move(first.id, third.id)
        assertEquals(listOf(second.id, third.id, first.id), pages.pages.value.map { it.id })

        pages.move(third.id, second.id)
        assertEquals(listOf(third.id, second.id, first.id), pages.pages.value.map { it.id })
        assertEquals(listOf(third.id, second.id, first.id), store().pages.value.map { it.id })
    }

    @Test
    fun aLinkOpensBesideItsOpenerAndClosingReturnsThere() {
        val pages = store()
        val opener = pages.open(a)
        val other = pages.open(b)
        pages.activate(opener.id)
        val link = pages.open(c, openerId = opener.id)

        assertEquals(listOf(a, c, b), pages.pages.value.map { it.url })

        assertEquals(opener.id, pages.close(link.id))
        assertEquals(listOf(opener.id, other.id), pages.pages.value.map { it.id })
    }

    @Test
    fun closingTheLastPageLeavesNothingOnScreen() {
        val pages = store()
        val page = pages.open(a)
        assertNull(pages.close(page.id))
        assertNull(pages.activeId.value)
    }

    @Test
    fun aPagesWayBackEndsWhenItsOpenerGoesWithTheBrowser() {
        val pages = store()
        // A space's untouched tab: it is the one that does not stay.
        val opener = pages.open(a, openedFromSpace = true)
        val linked = pages.open(b, openerId = opener.id)

        pages.endSession { exit }

        assertEquals(listOf(linked.id), pages.pages.value.map { it.id })
        assertEquals(null, pages.page(linked.id)!!.openerId)
    }

    @Test
    fun leavingTheAppCountsAsUseOfThePageOnScreenOnly() {
        val pages = store()
        val idle = pages.open(a)
        val used = pages.open(b)
        val start = clock

        clock += KeptPageLifetime.DAY.millis!!
        pages.markActiveUsed()

        assertEquals(start, pages.page(idle.id)!!.lastUsedAt)
        assertEquals(clock, pages.page(used.id)!!.lastUsedAt)
    }

    @Test
    fun aLoadedPageSurvivesTheAppEndingWithoutWarning() {
        val pages = store()
        val loaded = pages.open(a)
        val blank = pages.open("")

        pages.promote(loaded.id) { exit }
        pages.promote(blank.id) { exit }

        assertEquals(listOf(loaded.id), store().pages.value.map { it.id })
    }

    @Test
    fun closingTheBrowserOnlyRefreshesThePageOnScreen() {
        val pages = store()
        val idle = pages.open(a)
        val used = pages.open(b)
        val start = clock

        clock += 20 * KeptPageLifetime.DAY.millis!!
        pages.endSession { exit }
        assertEquals(start, pages.page(idle.id)!!.lastUsedAt)
        assertEquals(clock, pages.page(used.id)!!.lastUsedAt)

        clock += 10 * KeptPageLifetime.DAY.millis!!
        pages.closeExpired(KeptPageLifetime.MONTH)
        assertEquals(listOf(used.id), pages.pages.value.map { it.id })
    }

    @Test
    fun pagesCloseAfterTheChosenPeriod() {
        assertClosesAfter(KeptPageLifetime.DAY, 24 * 60 * 60 * 1000L)
    }

    @Test
    fun pagesCloseAfterTwelveHoursWhenThatIsChosen() {
        assertClosesAfter(KeptPageLifetime.TWELVE_HOURS, 12 * 60 * 60 * 1000L)
    }

    @Test
    fun pagesCloseAfterThreeDaysWhenThatIsChosen() {
        assertClosesAfter(KeptPageLifetime.THREE_DAYS, 3 * 24 * 60 * 60 * 1000L)
    }

    private fun assertClosesAfter(lifetime: KeptPageLifetime, millis: Long) {
        val pages = store()
        pages.open(a)
        pages.endSession { exit }

        clock += millis - 1
        pages.closeExpired(lifetime)
        assertEquals(1, pages.pages.value.size)

        clock += 1
        pages.closeExpired(lifetime)
        assertTrue(pages.pages.value.isEmpty())
        assertTrue(store().pages.value.isEmpty())
    }

    @Test
    fun theLifetimesAreInTheMenuOrder() {
        assertEquals(
            listOf(
                KeptPageLifetime.TWELVE_HOURS,
                KeptPageLifetime.DAY,
                KeptPageLifetime.THREE_DAYS,
                KeptPageLifetime.WEEK,
                KeptPageLifetime.MONTH,
                KeptPageLifetime.NEVER,
            ),
            KeptPageLifetime.entries,
        )
    }

    @Test
    fun thePageOnScreenNeverExpires() {
        val pages = store()
        val page = pages.open(a)
        pages.promote(page.id) { exit }

        clock += 10 * KeptPageLifetime.DAY.millis!!
        pages.closeExpired(KeptPageLifetime.DAY)

        assertEquals(page.id, pages.activeId.value)
    }

    @Test
    fun pagesStayWhenNoLifetimeIsChosen() {
        val pages = store()
        val page = pages.open(a)
        pages.endSession { exit }

        clock += 365 * KeptPageLifetime.DAY.millis!!
        pages.closeExpired(KeptPageLifetime.NEVER)

        assertEquals(listOf(page.id), pages.pages.value.map { it.id })
    }

    @Test
    fun pagesCloseAfterAMonthUnlessToldOtherwise() {
        assertEquals(KeptPageLifetime.MONTH, KeptPageLifetime.fromStorage(null))
        assertEquals(KeptPageLifetime.MONTH, KeptPageLifetime.fromStorage("nonsense"))
        assertEquals(KeptPageLifetime.TWELVE_HOURS, KeptPageLifetime.fromStorage("twelve_hours"))
        assertEquals(KeptPageLifetime.DAY, KeptPageLifetime.fromStorage("day"))
        assertEquals(KeptPageLifetime.THREE_DAYS, KeptPageLifetime.fromStorage("three_days"))
        assertEquals(KeptPageLifetime.NEVER, KeptPageLifetime.fromStorage("never"))
    }

    @Test
    fun pagesStayWhenTheBrowserClosesLikeInAnyBrowser() {
        val pages = store()
        val page = pages.open(a)
        pages.endSession { exit }

        assertEquals(listOf(page.id), pages.pages.value.map { it.id })
        assertEquals(listOf(a), store().pages.value.map { it.url })
    }

    @Test
    fun aPinnedPageStaysOpen() {
        val pages = store()
        val page = pages.open(a)
        pages.promote(page.id) { exit }

        pages.pinStarted(page.id)
        pages.endSession { exit }

        assertEquals(listOf(page.id), pages.pages.value.map { it.id })
        assertEquals(listOf(page.id), store().pages.value.map { it.id })
    }

    @Test
    fun aSpacesTabStaysOnceItIsPinnedFromHere() {
        val pages = store()
        val page = pages.open(a, openedFromSpace = true)

        pages.pinStarted(page.id)
        pages.endSession { exit }

        assertEquals(listOf(page.id), pages.pages.value.map { it.id })
    }

    @Test
    fun aDamagedFileLosesTheListNotTheApp() {
        java.io.File(folder.root, "pages.json").writeText("not json")
        assertTrue(store().pages.value.isEmpty())
    }

    @Test
    fun aWriteThatFailsKeepsTheListInMemory() {
        // A file where the store's directory should be: nothing can be written.
        val blocked = java.io.File(folder.root, "blocked")
        blocked.writeText("not a directory")
        val pages = store(blocked)

        val page = pages.open(a)
        pages.promote(page.id) { exit }

        assertTrue(pages.page(page.id)!!.isKept)
        assertEquals(listOf(page.id), pages.pages.value.map { it.id })
    }

    @Test
    fun aTabKeptOpenOutlivesTheLifetimeAcrossARestart() {
        val pages = store()
        val page = pages.open(a)
        pages.setStaysOpen(pages.tabs().single(), true)
        pages.endSession { exit }

        clock += 100 * KeptPageLifetime.DAY.millis!!
        val reopened = store()
        reopened.closeExpired(KeptPageLifetime.DAY)
        assertEquals(listOf(page.id), reopened.pages.value.map { it.id })
        assertTrue(reopened.tabs().single().staysOpen)

        reopened.setStaysOpen(reopened.tabs().single(), false)
        reopened.closeExpired(KeptPageLifetime.DAY)
        assertTrue(reopened.pages.value.isEmpty())
    }

    @Test
    fun closeAllSparesTabsKeptOpen() {
        val pages = store()
        val kept = pages.open(a)
        pages.setStaysOpen(pages.tabs().single(), true)
        pages.open(b)
        pages.open(c)

        pages.closeAll()

        assertEquals(listOf(kept.id), pages.pages.value.map { it.id })
        assertEquals(kept.id, pages.activeId.value)
        assertEquals(listOf(kept.id), store().pages.value.map { it.id })
    }

    @Test
    fun aTabKeptOpenStillClosesByHand() {
        val pages = store()
        val page = pages.open(a)
        pages.setStaysOpen(pages.tabs().single(), true)

        pages.close(page.id)

        assertTrue(pages.pages.value.isEmpty())
    }

    @Test
    fun aSplitIsKeptOpenAsOneTab() {
        val pages = store()
        val first = pages.open(a)
        val second = pages.open(b)
        pages.makeSplit(first.id, second.id)
        pages.setStaysOpen(pages.tabs().single(), true)
        pages.endSession { exit }

        clock += 10 * KeptPageLifetime.DAY.millis!!
        pages.closeExpired(KeptPageLifetime.DAY)
        pages.closeAll()

        assertEquals(setOf(first.id, second.id), pages.pages.value.map { it.id }.toSet())
        assertEquals(1, pages.splits.value.size)
    }

    @Test
    fun aPageJoiningATabKeptOpenIsKeptWithIt() {
        val pages = store()
        val kept = pages.open(a)
        pages.setStaysOpen(pages.tabs().single(), true)
        val joining = pages.open(b)

        pages.makeSplit(kept.id, joining.id)

        val reopened = store()
        assertEquals(setOf(kept.id, joining.id), reopened.pages.value.map { it.id }.toSet())
        assertEquals(1, reopened.splits.value.size)

        // Its own mark, not only its other half's.
        reopened.close(kept.id)
        assertTrue(reopened.page(joining.id)!!.staysOpen)
    }

    @Test
    fun closeAllLeavesNothingOnDisk() {
        val dir = java.io.File(folder.root, "pages")
        val pages = store(dir)
        val page = pages.open(a)
        pages.promote(page.id) { exit }

        pages.closeAll()

        assertTrue(pages.pages.value.isEmpty())
        assertFalse(dir.exists())
    }

    @Test
    fun privatePagesKeepTheirOwnProfileThroughARestart() {
        val pages = listOf(
            OpenPage(id = "a", url = "https://a.example/", title = "A", keptAt = 1L, lastUsedAt = 1L, privateProfile = "private-1"),
            OpenPage(id = "b", url = "https://b.example/", title = "B", keptAt = 2L, lastUsedAt = 2L, privateProfile = "private-2"),
            OpenPage(id = "c", url = "https://c.example/", title = "C", keptAt = 3L, lastUsedAt = 3L),
        )
        val read = OpenPagesStore.decode(OpenPagesStore.encode(pages))
        assertEquals(listOf("private-1", "private-2", null), read.map { it.privateProfile })
        assertEquals(listOf(true, true, false), read.map { it.isPrivate })
    }

    @Test
    fun aPrivatePageFromBeforeProfilesGetsOneOfItsOwn() {
        val raw = """[{"id":"a","url":"https://a.example/","title":"A","keptAt":1,"lastUsedAt":1,"isPrivate":true}]"""
        assertEquals("private-a", OpenPagesStore.decode(raw).single().privateProfile)
    }

    @Test
    fun keyboardStepsGoFurtherBackAndComeRoundAtTheEnd() {
        val pages = store()
        val opened = listOf(a, b, c).map { clock += 1; pages.open(it) }
        fun step(toRight: Boolean): String? {
            clock += 1
            val target = pages.holdStep(toRight) ?: return null
            // It lies beside the page on screen, on the side the slide goes to.
            val (left, right) = pages.neighbourTabs()
            assertEquals(target.id, (if (toRight) right else left)?.id)
            pages.activate(target.id)
            return target.id
        }
        assertEquals(opened[1].id, step(toRight = false))
        assertEquals(opened[0].id, step(toRight = false))
        assertEquals(opened[2].id, step(toRight = false))
        assertEquals(opened[0].id, step(toRight = true))
        // Settled, the tab looked at last is the newest again.
        pages.releaseSwitchingOrder()
        assertEquals(opened[0].id, pages.recencyTabs().last().id)
    }

    @Test
    fun aKeyboardStepStaysInTheGroup() {
        val pages = store()
        val alone = pages.open(a)
        clock += 1
        val first = pages.open(b)
        val group = pages.makeGroup(pages.tab(first.id)!!)
        assertNull(pages.holdStep(toRight = false))
        clock += 1
        val second = pages.open(c, groupId = group.id)
        assertEquals(first.id, pages.holdStep(toRight = true)?.id)
        assertEquals(alone.id, pages.deckTabs().first().id)
        assertEquals(second.id, pages.activeId.value)
    }

    @Test
    fun aKeyboardStepLeavesAnEmptyPageByTheChosenOrder() {
        val pages = store()
        pages.setSortOrder(TabSortOrder.CREATED)
        val first = pages.open(a)
        clock += 1
        pages.open(b)
        clock += 1
        pages.open("")
        // Right of the newest tab the oldest comes round, not the one used last.
        assertEquals(first.id, pages.holdStep(toRight = true)?.id)
        assertEquals(first.id, pages.neighbourTabs().second?.id)
    }

    @Test
    fun thePageAfterClosingIsTheOneThatComesBack() {
        val pages = store()
        val opener = pages.open(a)
        clock += 1
        val other = pages.open(b)
        clock += 1
        val link = pages.open(c, openerId = opener.id)
        assertEquals(opener.id, pages.pageAfterClosing(link.id)?.id)
        // Side by side for the slide, whatever lies between them.
        pages.holdBeside(left = opener.id, right = link.id)
        assertEquals(opener.id, pages.neighbourTabs().first?.id)
        pages.releaseBeside()
        assertEquals(other.id, pages.neighbourTabs().first?.id)
        assertEquals(opener.id, pages.close(link.id))
        pages.close(other.id)
        assertNull(pages.pageAfterClosing(opener.id))
    }
}
