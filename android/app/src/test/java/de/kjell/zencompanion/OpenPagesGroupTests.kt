package de.kjell.zencompanion

import de.kjell.zencompanion.data.ClosedPage
import de.kjell.zencompanion.data.ClosedPageReason
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.ClosedTabGroup
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.MAX_CLOSED_PAGES
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.OpenTabGroup
import de.kjell.zencompanion.data.ClosedAddress
import de.kjell.zencompanion.data.ClosedSplit
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.SpacesSyncCacheOps
import de.kjell.zencompanion.data.TabSortOrder
import de.kjell.zencompanion.data.closedEntries
import de.kjell.zencompanion.data.prunedClosedPages
import de.kjell.zencompanion.data.withClosedPage
import de.kjell.zencompanion.sync.FailedSaves
import de.kjell.zencompanion.sync.TabsToSave
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.screens.TabGroupHand
import de.kjell.zencompanion.ui.screens.cardMatchesId
import de.kjell.zencompanion.ui.screens.shownPages
import de.kjell.zencompanion.ui.screens.tabCardTitle
import de.kjell.zencompanion.ui.screens.groupToSave
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Tab groups in the store and on their cards. iOS port: `TabGroupTests.swift`. */
class OpenPagesGroupTests {
    @get:Rule val folder = TemporaryFolder()

    private var clock = 1_000L
    private val a = "https://a.example/"
    private val b = "https://b.example/"
    private val c = "https://c.example/"
    private val d = "https://d.example/"

    private fun store(dir: File = folder.root) =
        OpenPagesStore(
            dir,
            now = { clock },
            recordClosedPage = { url, _, _, _ -> closed += null to listOf(url) },
            recordGroupedTab = {
                archivedTabs += it
                closed += null to listOf(it.url)
            },
            recordClosedGroup = { name, pages, _, _, _ ->
                closed += name to pages.map { it.url }
                closedAddresses = pages
            },
        )

    private val archivedTabs = mutableListOf<ClosedPage>()
    private var closedAddresses = listOf<ClosedAddress>()

    /** What went to the archive: a group's name, or null, and its addresses. */
    private val closed = mutableListOf<Pair<String?, List<String?>>>()

    private fun OpenPagesStore.add(url: String?, groupId: String? = null, openerId: String? = null): OpenPage {
        clock += 1
        return open(url.orEmpty(), openerId = openerId, groupId = groupId)
    }

    private fun OpenPagesStore.tab(page: OpenPage): OpenTab = tabContaining(page.id)!!
    private fun List<OpenTab>.ids() = map { it.id }

    @Test
    fun `several tabs join a group at once and only ungrouped ones are offered`() {
        val store = store()
        val (first, second, third, fourth) = listOf(a, b, c, d).map { store.add(it) }
        val group = store.makeGroup(store.tab(first))
        val other = store.makeGroup(store.tab(second))
        assertEquals(listOf(third.id, fourth.id), store.ungroupedTabs().ids())

        store.addToGroup(store.ungroupedTabs(), group.id)

        assertEquals(listOf(first.id, third.id, fourth.id), store.cards(group.id).ids())
        assertEquals(listOf(second.id), store.cards(other.id).ids())
        assertTrue(store.ungroupedTabs().isEmpty())
        assertTrue(store.page(third.id)!!.isKept)
    }

    @Test
    fun `the split picker offers a group as one card with its tabs inside`() {
        val store = store()
        val (first, second, third, fourth) = listOf(a, b, c, d).map { store.add(it) }
        store.add(null)
        val group = store.makeGroup(store.tab(first))
        store.addToGroup(store.tab(third), group.id)

        val top = store.splitChoices(fourth.id)
        // As in the tab switcher, the newest last.
        assertEquals(listOf(second.id, group.id), top.ids())
        assertEquals(third.id, top.last().face.id)
        assertEquals(listOf(first.id, third.id), store.splitChoices(fourth.id, group.id).ids())

        // The page the split starts from is never offered, nor shown on the group's card.
        val beside = store.splitChoices(third.id)
        assertEquals(listOf(second.id, group.id, fourth.id), beside.ids())
        assertEquals(listOf(first.id), beside[1].members.ids())
        assertEquals(listOf(first.id), store.splitChoices(third.id, group.id).ids())
    }

    @Test
    fun `a group is saved with its split but without private tabs and those without an address`() {
        val store = store()
        val (first, left, right) = listOf(a, b, c).map { store.add(it) }
        val group = store.makeGroup(store.tab(first))
        store.makeSplit(left.id, right.id)
        store.addToGroup(store.tab(left), group.id)
        store.add(null, groupId = group.id)
        store.addToGroup(store.tab(store.open(d, privateProfile = "private")), group.id)

        val card = store.cards().first { it.id == group.id }
        val save = groupToSave(card)!!
        assertEquals(group.name, save.folder?.name)
        assertEquals(listOf(listOf(a), listOf(b, c)), save.entries.map { entry -> entry.tabs.map { it.url } })
        assertEquals(listOf(false, true), save.entries.map { it.isSplit })
    }

    @Test
    fun `saving again after an error keeps the ids and takes the new name`() {
        fun save(name: String?, vararg entries: List<String>) = TabsToSave(
            name?.let { TabsToSave.Folder(name = it) },
            entries.map { urls -> TabsToSave.Entry(tabs = urls.map { TabsToSave.Tab(url = it, title = "") }) },
        )
        val work = FailedSaves.Destination("work", null, SaveKind.PINNED)
        val failed = save("Trip", listOf(a), listOf(b, c))
        val split = save(null, listOf(a, b))
        val failures = FailedSaves()
        failures.add(failed, work)
        failures.add(split, work)

        assertEquals(
            failed.copy(folder = failed.folder?.copy(name = "Japan")),
            failures.resuming(save("Japan", listOf(a), listOf(b, c)), work),
        )
        assertEquals(split, failures.resuming(save(null, listOf(a, b)), work))
        listOf(save("Trip", listOf(a, b), listOf(c)), save("Trip", listOf(a)), save(null, listOf(a), listOf(b, c)))
            .forEach { assertEquals(it, failures.resuming(it, work)) }

        // Somewhere else it is a new save: the first try may have arrived.
        val again = save("Trip", listOf(a), listOf(b, c))
        listOf(work.copy(spaceId = "home"), work.copy(folderId = "f"), work.copy(kind = SaveKind.NORMAL))
            .forEach { assertEquals(again, failures.resuming(again, it)) }

        // Another save that worked leaves this one alone.
        failures.remove(split)
        assertEquals(failed, failures.resuming(again, work))
        failures.remove(failed)
        assertEquals(again, failures.resuming(again, work))
    }

    @Test
    fun `a split saved into its folder again stays there once`() {
        val split = TabsToSave.Entry("s", listOf(TabsToSave.Tab("1", a, "A"), TabsToSave.Tab("2", b, "B")))
        val save = TabsToSave(null, listOf(split))
        val folder = ZenSpaces.ZenFolder(id = "f", name = "F", icon = null, tabs = emptyList())
        // The first try left one of its tabs in the space.
        val stray = ZenSpaces.ZenItem.Tab(ZenSpaces.ZenTab("1", a, "A", hasStaticIcon = false))
        var snapshot = ZenSpaces.ZenSnapshot(
            spaces = listOf(
                ZenSpaces.ZenSpace(
                    id = "work", name = "Work", icon = null, containerGuid = null, theme = null,
                    pinned = listOf(ZenSpaces.ZenItem.Folder(folder), stray),
                ),
            ),
            essentials = emptyMap(),
            fetchedAtMillis = 0,
        )
        repeat(2) {
            snapshot = SpacesSyncCacheOps.saveTabs(snapshot, save, "work", "f", SaveKind.PINNED, 0)
            val pinned = snapshot.spaces.single().pinned
            assertEquals(listOf("f"), pinned.map { it.id })
            assertEquals(listOf("s"), (pinned.single() as ZenSpaces.ZenItem.Folder).folder.rows.map { it.id })
        }
    }

    @Test
    fun testAGroupIsOneCardWhereItsNewestTabStands() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val third = pages.add(c)

        val group = pages.makeGroup(pages.tab(first))
        assertEquals("New Group", group.name)
        assertEquals("Making a group moves nothing", listOf(group.id, second.id, third.id), pages.cards().ids())

        pages.addToGroup(pages.tab(third), group.id)
        assertEquals(listOf(second.id, group.id), pages.cards().ids())
        assertEquals(listOf(first.id, third.id), pages.cards(group.id).ids())
        assertEquals(third.id, pages.cards().last().face.id)
    }

    @Test
    fun testEveryNewGroupHasTheSameName() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        pages.makeGroup(pages.tab(first))
        pages.makeGroup(pages.tab(second))
        assertEquals(listOf("New Group", "New Group"), pages.groups.value.map { it.name })
    }

    @Test
    fun testAGroupGoesWithItsLastTab() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)

        pages.closeTab(first.id)
        assertNotNull(pages.group(group.id))
        pages.removeFromGroup(pages.tab(second))
        assertTrue(pages.groups.value.isEmpty())
        assertEquals(listOf(second.id), pages.cards().ids())
    }

    @Test
    fun testClosingAGroupClosesItsTabsAndUngroupingKeepsThem() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val third = pages.add(c)
        val group = pages.makeGroup(pages.tab(second))
        pages.addToGroup(pages.tab(third), group.id)

        pages.ungroup(group.id)
        assertEquals(listOf(first.id, second.id, third.id), pages.cards().ids())

        val again = pages.makeGroup(pages.tab(second))
        pages.addToGroup(pages.tab(third), again.id)
        assertTrue(pages.closeTab(again.id))
        assertEquals(listOf(first.id), pages.pages.value.map { it.id })
        assertEquals(first.id, pages.activeId.value)
        assertTrue(pages.groups.value.isEmpty())
    }

    @Test
    fun testNewTabsAndLinksStayInTheGroup() {
        val pages = store()
        val first = pages.add(a)
        val group = pages.makeGroup(pages.tab(first))

        assertEquals("A link's new tab", group.id, pages.page(pages.add(b, openerId = first.id).id)?.groupId)
        assertEquals("The plus inside the group", group.id, pages.page(pages.add(null, groupId = group.id).id)?.groupId)
        assertNull("A tab opened elsewhere", pages.page(pages.add(c).id)?.groupId)
        assertNull(pages.page(pages.add(d, groupId = "gone").id)?.groupId)
    }

    @Test
    fun testASplitIsInOneGroup() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))

        val split = pages.makeSplit(first.id, second.id)!!
        assertEquals(group.id, pages.page(second.id)?.groupId)
        assertEquals(listOf(split.id), pages.cards(group.id).ids())
        val card = pages.cards().first()
        assertFalse("Two pages alone do not make a card a split", card.isSplit)
        assertTrue(card.face.isSplit)
    }

    @Test
    fun testRenamingIgnoresBlanks() {
        val pages = store()
        val group = pages.makeGroup(pages.tab(pages.add(a)))
        pages.renameGroup(group.id, "  Japan ")
        assertEquals("Japan", pages.group(group.id)?.name)
        pages.renameGroup(group.id, "   ")
        assertEquals("Japan", pages.group(group.id)?.name)
    }

    @Test
    fun testGroupsComeBackAfterARestart() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)
        pages.renameGroup(group.id, "Japan")

        val restored = store()
        assertEquals(listOf(OpenTabGroup(group.id, "Japan")), restored.groups.value)
        assertEquals(listOf(group.id), restored.cards().ids())
        assertEquals(listOf(first.id, second.id), restored.cards(group.id).ids())
    }

    @Test
    fun testCloseAllLeavesAKeptTabItsGroup() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)
        pages.setStaysOpen(pages.tab(first), true)

        pages.closeAll()
        assertEquals(listOf(first.id), pages.cards(group.id).ids())
        pages.setStaysOpen(pages.tab(first), false)
        pages.closeAll()
        assertTrue(pages.groups.value.isEmpty())
    }

    // MARK: - The address bar's swipe

    @Test
    fun testTheSwipeStaysInTheGroupAndOutsideSkipsIt() {
        val pages = store()
        val (first, second, third, fourth) = listOf(a, b, c, d).map { pages.add(it) }
        val group = pages.makeGroup(pages.tab(second))
        pages.addToGroup(pages.tab(fourth), group.id)

        assertEquals(second.id, pages.neighbours().first?.id)
        assertNull(pages.neighbours().second)
        clock += 1
        pages.activate(third.id)
        assertEquals(first.id, pages.neighbours().first?.id)
        assertNull(pages.neighbours().second)
    }

    @Test
    fun testTheSwipeForwardsReachesTheGroupsNextTab() {
        val pages = store()
        val (first, _, third, fourth) = listOf(a, b, c, d).map { pages.add(it) }
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(third), group.id)
        pages.addToGroup(pages.tab(fourth), group.id)

        // Chosen in the deck: the order holds until the reader settles.
        pages.beginSwitching()
        clock += 1
        pages.activate(first.id)
        assertEquals(third.id, pages.neighbours().second?.id)
        // Then it is the tab used last, as outside a group: a new one comes next.
        pages.releaseSwitchingOrder()
        assertNull(pages.neighbours().second)
        assertEquals(fourth.id, pages.neighbours().first?.id)

        pages.setSortOrder(TabSortOrder.CREATED)
        assertEquals(third.id, pages.neighbours().second?.id)
        assertNull(pages.neighbours().first)
    }

    // MARK: - The archive

    @Test
    fun testAClosedGroupStaysTogetherAndComesBackWhole() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val third = pages.add(c)
        val group = pages.makeGroup(pages.tab(second))
        pages.addToGroup(pages.tab(third), group.id)
        pages.renameGroup(group.id, "Japan")

        pages.closeTab(group.id)
        assertEquals(listOf<Pair<String?, List<String?>>>("Japan" to listOf(b, c)), closed)

        clock += 10
        val last = pages.addGroup("Japan", listOf(ClosedAddress(b, "B"), ClosedAddress(c, null)))
        val card = pages.cards().last { it.group != null }
        assertEquals(first.id, pages.activeId.value)
        assertEquals("Japan", card.group?.name)
        assertEquals(listOf(b, c), card.members.map { it.primary.url })
        assertEquals(last, card.face.id)
        assertEquals(listOf(true, true), card.pages.map { it.isKept })
        assertNull(pages.addGroup("Empty", emptyList()))
    }

    @Test
    fun testASplitStaysOneOnEveryWayThroughAGroup() {
        val pages = store()
        val (first, second, third) = listOf(a, b, c).map { pages.add(it) }
        val split = pages.makeSplit(first.id, second.id)!!
        pages.setSplitRatio(0.3f, split.id)
        fun isWhole() = pages.splitContaining(first.id)?.id == split.id

        val own = pages.makeGroup(pages.tab(first))
        assertEquals(own.id, pages.page(second.id)?.groupId)
        pages.removeFromGroup(pages.tab(second))
        assertNull(pages.page(first.id)?.groupId)
        assertTrue(isWhole())
        val group = pages.makeGroup(pages.tab(third))
        pages.addToGroup(pages.ungroupedTabs(), group.id)
        assertEquals(listOf(group.id, group.id), listOf(first, second).map { pages.page(it.id)?.groupId })
        pages.ungroup(group.id)
        assertTrue(isWhole())

        val again = pages.makeGroup(pages.tab(third))
        pages.addToGroup(pages.tab(first), again.id)
        pages.closeTab(again.id)
        assertEquals(3, closedAddresses.size)
        clock += 10
        pages.addGroup("Japan", closedAddresses)
        val members = pages.cards().last().members
        assertEquals(2, members.size)
        val back = members.single { it.isSplit }
        assertEquals(listOf(a, b), back.pages.map { it.url })
        assertEquals(0.3f, back.split!!.ratio, 0.001f)

        // One half was opened from the archive alone: the other is a tab.
        clock += 10
        pages.addGroup("Half", closedAddresses.filter { it.url != a })
        assertFalse(pages.cards().last().members.any { it.isSplit })
    }

    @Test
    fun testAClosedGroupKeepsItsFrontCard() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)
        // Leaving one and showing the other happen in the same moment.
        pages.activate(first.id)
        pages.closeTab(group.id)
        assertEquals(listOf<Pair<String?, List<String?>>>("New Group" to listOf(b, a)), closed)
    }

    @Test
    fun testATabClosedOutOfAGroupIsArchivedOnItsOwn() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)
        pages.close(first.id)
        assertEquals(listOf<Pair<String?, List<String?>>>(null to listOf(a)), closed)
    }

    @Test
    fun testCloseAllKeepsGroupsTogether() {
        val pages = store()
        val first = pages.add(a)
        pages.add(b)
        val third = pages.add(c)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(third), group.id)
        pages.closeAll()
        assertEquals(listOf("New Group" to listOf(a, c), null to listOf(b)), closed)
    }

    @Test
    fun groupedTabsExpireIndependentlyAndRejoinOnlyTheirOriginalGroup() {
        val hour = 60 * 60 * 1_000L
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(b)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)
        clock += 20 * hour
        pages.activate(second.id)
        pages.add(c)
        clock += 10 * hour
        pages.closeExpired(KeptPageLifetime.DAY)
        assertEquals(2, pages.cards(group.id).size)
        pages.closeExpired(KeptPageLifetime.DAY, archiveGroupedTabs = true)
        assertEquals(listOf(second.id), pages.cards(group.id).ids())
        val entry = archivedTabs.single()
        assertEquals(ClosedPageReason.AUTOMATIC, entry.reason)
        assertNull(entry.group)
        assertEquals(group.id, entry.originGroupId)
        pages.renameGroup(group.id, "Renamed")
        val restored = pages.restoreTab(entry)
        pages.activate(restored)
        assertEquals(group.id, pages.page(restored)?.groupId)
        archivedTabs.clear()
        clock += 48 * hour
        pages.closeExpired(KeptPageLifetime.DAY, archiveGroupedTabs = true)
        assertEquals(listOf(restored), pages.cards(group.id).ids())
        val other = pages.add(d)
        clock += 48 * hour
        pages.closeExpired(KeptPageLifetime.DAY, archiveGroupedTabs = true)
        assertNull(pages.group(group.id))
        assertEquals(2, archivedTabs.size)
        val unrelated = pages.makeGroup(pages.tab(other))
        pages.renameGroup(unrelated.id, "Renamed")
        assertNull(pages.page(pages.restoreTab(archivedTabs.first()))!!.groupId)
    }

    @Test
    fun restoringFromTheArchiveLeavesTheTabOnScreen() {
        val pages = store()
        val front = pages.add(a)
        val restored = pages.restoreTab(ClosedPage("x", b, "B", clock, ClosedPageReason.MANUAL))
        val last = pages.addGroup("Japan", listOf(ClosedAddress(c, null), ClosedAddress(d, null)))!!
        assertEquals(front.id, pages.activeId.value)
        assertNull(pages.page(restored)?.groupId)
        assertEquals(2, pages.cards(pages.page(last)!!.groupId!!).size)
        assertEquals(4, pages.pages.value.size)
    }

    @Test
    fun twoExpiredTabsAtTheSameAddressStaySeparate() {
        val pages = store()
        val first = pages.add(a)
        val second = pages.add(a)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(second), group.id)
        pages.add(c)
        clock += 48 * 3600_000L
        pages.closeExpired(KeptPageLifetime.DAY, archiveGroupedTabs = true)
        assertNull(pages.group(group.id))
        val entries = archivedTabs.fold(emptyList<ClosedPage>()) { list, tab -> withClosedPage(list, tab) }
        assertEquals(2, closedEntries(entries).size)
        assertEquals(listOf(a, a), entries.map { it.url })
    }

    @Test
    fun groupedSplitExpiresAndRestoresAsOneTab() {
        val pages = store()
        val (first, second, third) = listOf(a, b, c).map { pages.add(it) }
        val split = pages.makeSplit(first.id, second.id)!!
        pages.setSplitRatio(0.3f, split.id)
        val group = pages.makeGroup(pages.tab(first))
        pages.addToGroup(pages.tab(third), group.id)
        pages.activate(third.id)
        clock += 48 * 3600_000L
        pages.closeExpired(KeptPageLifetime.DAY)
        assertTrue(archivedTabs.isEmpty())
        pages.closeExpired(KeptPageLifetime.DAY, archiveGroupedTabs = true)
        assertEquals(listOf(third.id), pages.cards(group.id).ids())
        val file = File(folder.root, "closed-split.json")
        ClosedPages.start(file)
        ClosedPages.recordTab(archivedTabs.single().copy(closedAt = System.currentTimeMillis()))
        ClosedPages.saveNow()
        ClosedPages.start(file)
        val back = pages.tabContaining(pages.restoreTab(ClosedPages.entries.value.single()))!!
        assertEquals(listOf(a, b), back.pages.map { it.url })
        assertEquals(group.id, back.groupId)
        assertEquals(0.3f, back.split!!.ratio, 0.001f)
        ClosedPages.removeAll()
    }

    @Test
    fun testTheArchivesLimitNeverCutsAGroup() {
        val group = ClosedTabGroup("g", "Japan")
        val now = 1_000_000L
        val pages = (0 until MAX_CLOSED_PAGES + 5).map { index ->
            ClosedPage(
                "$index", "https://a.example/$index", null, now - index, ClosedPageReason.MANUAL,
                group.takeIf { index in (MAX_CLOSED_PAGES - 2)..(MAX_CLOSED_PAGES + 2) },
            )
        }
        val kept = prunedClosedPages(pages, now)
        assertEquals(MAX_CLOSED_PAGES + 3, kept.size)
        assertEquals(5, closedEntries(kept).single { it.group != null }.pages.size)
    }

    @Test
    fun testATabWithAGroupedAddressDoesNotTakeItsPlaceInTheArchive() {
        val group = ClosedTabGroup("g", "Japan")
        val grouped = listOf(b, a).mapIndexed { index, url ->
            ClosedPage("$index", url, null, 1_000L, ClosedPageReason.MANUAL, group)
        }
        val pages = withClosedPage(grouped, ClosedPage("x", b, null, 1_000L, ClosedPageReason.MANUAL))
        assertEquals(listOf(1, 2), closedEntries(pages).map { it.pages.size })
    }

    @Test
    fun testGroupsInTheArchiveSurviveARestart() {
        val file = File(folder.root, "closed-pages.json")
        ClosedPages.start(file)
        ClosedPages.recordGroup("Japan", listOf(ClosedAddress(a, "A", ClosedSplit("s", 0.3f)), ClosedAddress(b, null)), ClosedPageReason.MANUAL)
        ClosedPages.recordGroup("Alone", listOf(ClosedAddress(c, "C")), ClosedPageReason.MANUAL)
        ClosedPages.saveNow()
        val saved = ClosedPages.entries.value
        ClosedPages.start(file)
        assertEquals(saved, ClosedPages.entries.value)
        val rows = closedEntries(saved)
        assertEquals(listOf(null, "Japan"), rows.map { it.group?.name })
        assertEquals(listOf(b, a), rows[1].pages.map { it.url })
        ClosedPages.remove(rows[1])
        assertEquals(listOf(c), ClosedPages.entries.value.map { it.url })
        ClosedPages.removeAll()
    }

    // MARK: - The card

    @Test
    fun testAGroupsCardHasItsNameAndItsFrontPictures() {
        val pages = store()
        val opened = listOf(a, b, c, d).map { pages.add(it) }
        val group = pages.makeGroup(pages.tab(opened[0]))
        opened.drop(1).forEach { pages.addToGroup(pages.tab(it), group.id) }

        val card = pages.cards().single()
        assertEquals("New Group", tabCardTitle(card, "Private Tab", "New Page"))
        assertEquals(opened.takeLast(TabGroupHand.Shown).map { it.id }, card.shownPages.map { it.id })
        assertTrue(cardMatchesId(card, group.id))
        assertFalse("A page inside is not the group's card", cardMatchesId(card, opened[0].id))
    }

    @Test
    fun testCardsUnderTheHandLieUnderItsLastOne() {
        assertEquals(listOf(2, 2, 2, 1, 0), (0 until 5).map { TabGroupHand.behind(it, 5) })
        assertEquals(0, TabGroupHand.behind(0, 1))
    }

    @Test
    fun groupColorSurvivesRestartAndCanBeRemoved() {
        val pages = store()
        val group = pages.makeGroup(pages.tab(pages.add(a)))
        assertNull(group.color)
        pages.setGroupColor(group.id, "blue")
        val reopened = store()
        assertEquals("blue", reopened.group(group.id)?.color)
        reopened.setGroupColor(group.id, null)
        val cleared = store().group(group.id)
        assertNotNull(cleared)
        assertNull(cleared?.color)
    }

    @Test
    fun fullHeightHandFitsOneCard() {
        for ((w, h) in listOf(320f to 620f, 160f to 200f, 330f to 200f)) {
            assertEquals(w, TabGroupHand.width(1, w, h, 12f), 0.01f)
            val width = TabGroupHand.width(3, w, h, 12f)
            assertTrue(width in w * 0.8f..w)
            assertTrue(width * 1.06f <= w + 0.01f)
            for (behind in 0 until TabGroupHand.Shown) {
                assertTrue(TabGroupHand.scale(behind, width, h, 12f) in 0.8f..1f)
            }
            if (w > h) {
                val scale = TabGroupHand.scale(2, width, h, 12f)
                assertTrue(TabGroupHand.shift(2, width, h, 12f, scale) < 0f)
            }
            assertTrue(width < TabGroupHand.width(2, w, h, 12f))
            assertEquals(width, TabGroupHand.width(50, w, h, 12f), 0.01f)
            // The grid's hand shows more of those behind, and still fits. A wide
            // card is as wide as it may be either way: there only the turn grows.
            val spread = TabGroupHand.width(3, w, h, 12f, 1f)
            assertTrue(spread >= w * 0.5f)
            if (h > w) assertTrue(spread < width) else assertEquals(width, spread, 0.01f)
            assertEquals(w, TabGroupHand.width(1, w, h, 12f, 1f), 0.01f)
        }
    }
}
