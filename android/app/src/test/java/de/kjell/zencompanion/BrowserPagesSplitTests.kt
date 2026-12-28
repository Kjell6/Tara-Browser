package de.kjell.zencompanion

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import de.kjell.zencompanion.data.BrowserSettings
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.sync.SpacesSyncService
import de.kjell.zencompanion.sync.TabsToSave
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.BrowserRepository
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.browser.PeekOrigin
import de.kjell.zencompanion.ui.browser.RendererRecovery
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The live side of split view: both halves of the active split keep their
 * sessions live, stay protected from the live-page trim, and pause together
 * when the tab is left. The split operations wake the pages the store puts on
 * screen.
 */
class BrowserPagesSplitTests {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private val a = "https://a.example/"
    private val b = "https://b.example/"
    private val c = "https://c.example/"

    private fun browser(dir: File = folder.newFolder()): Pair<BrowserPages, OpenPagesStore> {
        val store = OpenPagesStore(dir, recordClosedPage = { _, _, _, _ -> })
        val pages = BrowserPages(SplitFakeAppContext(), store, SplitFakeBrowserRepository())
        return pages to store
    }

    @Test
    fun aLostRendererBringsThePageOnScreenBackAndLetsTheOthersSleep() {
        val (pages, _) = browser()
        val hidden = pages.open(a, title = "A")
        val shown = pages.open(b, title = "B")
        shown.recovery = RendererRecovery { 0L }
        val generation = shown.pageViewGeneration

        assertTrue(pages.rendererGone(hidden))
        assertTrue(pages.rendererGone(shown))

        assertFalse(hidden in pages.live)
        assertTrue(shown in pages.live)
        assertEquals(generation + 1, shown.pageViewGeneration)
        assertFalse("It died again right after it came back", pages.rendererGone(shown))
        assertNull(shown.wakeLoad)
    }

    @Test
    fun pickingTheOpenerLeavesASplitForIt() {
        val (pages, store) = browser()
        val opener = pages.open(a, title = "A")
        val other = pages.open(c, title = "C")
        val linked = pages.open(b, title = "B", openerId = opener.id)
        assertNotNull(pages.makeSplit(other.id, linked.id))

        pages.closeToOpener(linked.id)

        assertEquals(opener.id, store.activeId.value)
        assertEquals(setOf(opener.id, other.id), store.pages.value.map { it.id }.toSet())
    }

    @Test
    fun aRendererLostInTheBackgroundIsNeverThePagesFault() {
        var now = 0L
        val recovery = RendererRecovery { now }

        assertTrue(recovery.shouldRecover())
        now = 30_000L
        assertFalse(recovery.shouldRecover())
        recovery.appWentToBackground()
        assertTrue(recovery.shouldRecover())
        assertTrue("Ended twice in one absence", recovery.shouldRecover())
        recovery.appCameBack()
        assertTrue(recovery.shouldRecover())
        assertFalse(recovery.shouldRecover())
        now += RendererRecovery.WINDOW_MS
        assertTrue(recovery.shouldRecover())
    }

    @Test
    fun testALinkPreviewOpensAsTheOtherHalfOfANewSplit() {
        val (pages, store) = browser()
        val opener = pages.open(a, title = "A")
        pages.startPeek(b, title = "B", origin = PeekOrigin.Link(opener))

        val split = pages.openPeekInSplit()

        assertNotNull(split)
        assertNull(pages.peek)
        assertNull(pages.peekOrigin)
        assertEquals(opener.id, split!!.firstId)
        val second = store.page(split.secondId)
        assertEquals(b, second?.url)
        assertEquals(1, store.tabs().size)
        assertEquals(second?.id, store.activeId.value)
        assertEquals(true, store.activeTab?.isSplit)
        val liveIds = pages.live.map { it.id }.toSet()
        assertTrue(opener.id in liveIds)
        assertTrue(second!!.id in liveIds)
    }

    @Test
    fun theLinkPreviewItselfBecomesTheOtherHalf() {
        val (pages, store) = browser()
        val opener = pages.open(a, title = "A")
        pages.startPeek(b, title = "B", origin = PeekOrigin.Link(opener))
        val preview = pages.peek!!
        preview.viewModel.onCurrentUrlChange(c)
        preview.viewModel.zoomIn()
        val zoom = preview.viewModel.state.value.pageZoom

        val split = pages.openPeekInSplit()!!

        // The same live page, where the reader had got to in it.
        assertSame(preview, pages.session(split.secondId))
        assertEquals(preview.id, split.secondId)
        assertEquals(c, store.page(split.secondId)?.url)
        assertEquals(zoom, store.page(split.secondId)?.zoom)
        // From now on what changes in it is the page's.
        preview.viewModel.onCurrentUrlChange(a)
        assertEquals(a, store.page(split.secondId)?.url)
        preview.viewModel.zoomIn()
        assertEquals(preview.viewModel.state.value.pageZoom, store.page(split.secondId)?.zoom)
    }

    @Test
    fun aPrivatePreviewInASplitGoesByItsOwnLock() {
        val (pages, store) = browser()
        val opener = pages.open(a, title = "A", profile = "p1")
        pages.startPeek(b, title = "B", origin = PeekOrigin.Link(opener))
        val preview = pages.peek!!
        assertEquals(opener.id, preview.privateLockId)

        val split = pages.openPeekInSplit()!!

        assertEquals("p1", store.page(split.secondId)?.privateProfile)
        assertEquals(split.secondId, preview.privateLockId)
    }

    @Test
    fun aLinkPreviewWhosePageHasGoneOpensAsATabInsteadOfASplit() {
        val (pages, store) = browser()
        val opener = pages.open(a, "A")
        pages.startPeek(b, title = "B", origin = PeekOrigin.Link(opener))
        pages.close(opener.id)

        assertNull(pages.openPeekInSplit())

        assertNull(pages.peek)
        assertEquals(listOf(b), store.pages.value.map { it.url })
        assertTrue(store.splits.value.isEmpty())
    }

    @Test
    fun bothHalvesOfTheActiveSplitStayLiveAndProtectedFromTrim() {
        val (pages, store) = browser()
        val others = (1..5).map { pages.open("https://other$it.example/") }
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!

        // Both halves are live however many pages were live before.
        var liveIds = pages.live.map { it.id }.toSet()
        assertTrue(first.id in liveIds)
        assertTrue(second.id in liveIds)
        assertTrue(pages.live.size <= BrowserPages.LIVE_LIMIT)
        assertEquals(split.id, store.activeSplit?.id)

        // Leaving the tab pauses both halves.
        val firstSession = pages.session(first.id)!!
        val secondSession = pages.session(second.id)!!
        firstSession.onScreen = true
        secondSession.onScreen = true
        pages.activate(others.last().id)
        assertFalse(firstSession.onScreen)
        assertFalse(secondSession.onScreen)

        // Opening other pages trims the split halves out of the live set.
        val fresh = (1..5).map { pages.open("https://fresh$it.example/") }
        liveIds = pages.live.map { it.id }.toSet()
        assertFalse(first.id in liveIds)
        assertFalse(second.id in liveIds)

        // Coming back to the split makes both halves live again, together.
        pages.activate(first.id)
        liveIds = pages.live.map { it.id }.toSet()
        assertTrue(first.id in liveIds)
        assertTrue(second.id in liveIds)
        assertTrue(pages.live.size <= BrowserPages.LIVE_LIMIT)
        assertEquals(first.id, store.activeId.value)
        assertEquals(first.id, pages.active?.id)
        assertTrue(fresh.isNotEmpty())
    }

    @Test
    fun swapKeepsBothHalvesLiveAndMovesTheActiveHalf() {
        val (pages, store) = browser()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!

        pages.swapSplit(split.id)

        assertEquals(second.id, store.split(split.id)?.firstId)
        assertEquals(first.id, store.split(split.id)?.secondId)
        assertEquals(first.id, store.activeId.value)
        assertEquals(first.id, pages.active?.id)
        val liveIds = pages.live.map { it.id }.toSet()
        assertTrue(first.id in liveIds)
        assertTrue(second.id in liveIds)
    }

    @Test
    fun separateTurnsTheOtherHalfIntoABackgroundTab() {
        val (pages, store) = browser()
        val first = pages.open(a)
        val second = pages.open(b)
        pages.open(c)
        val split = pages.makeSplit(first.id, second.id)!!
        val firstSession = pages.session(first.id)!!
        val secondSession = pages.session(second.id)!!
        firstSession.onScreen = true
        secondSession.onScreen = true

        pages.separateSplit(split.id)

        assertTrue(store.splits.value.isEmpty())
        assertEquals(second.id, store.activeId.value)
        assertEquals(second.id, pages.active?.id)
        assertTrue("The half not in front leaves the screen", !firstSession.onScreen)
        assertTrue(secondSession.onScreen)
        assertEquals(3, store.tabs().size)
    }

    @Test
    fun closingTheActiveHalfBringsTheOtherHalfBackOnScreen() {
        val (pages, store) = browser()
        val first = pages.open(a)
        val second = pages.open(b)
        pages.open(c)
        pages.makeSplit(first.id, second.id)
        assertEquals(second.id, store.activeId.value)

        pages.closeSplitPane(second.id)

        assertTrue(store.splits.value.isEmpty())
        assertEquals(first.id, store.activeId.value)
        assertEquals(first.id, pages.active?.id)
        assertTrue(first.id in pages.live.map { it.id })
        assertNull(pages.session(second.id))
    }

    @Test
    fun closingASplitCardClosesBothPagesAndWakesTheNextTab() {
        val (pages, store) = browser()
        val first = pages.open(a)
        val second = pages.open(b)
        val split = pages.makeSplit(first.id, second.id)!!
        val other = pages.open(c)
        assertEquals(other.id, store.activeId.value)

        val stillOpen = pages.closeTab(split.id)

        assertTrue(stillOpen)
        assertTrue(store.splits.value.isEmpty())
        assertNull(store.page(first.id))
        assertNull(store.page(second.id))
        assertEquals(listOf(other.id), store.pages.value.map { it.id })
        assertEquals(other.id, store.activeId.value)
        assertEquals(other.id, pages.active?.id)
        assertEquals(setOf(other.id), pages.live.map { it.id }.toSet())
        assertNull(pages.session(first.id))
        assertNull(pages.session(second.id))
    }

    @Test
    fun openingTheSpacesLeavesEveryPageAwakeAndTheOneOnScreenThere() {
        val dir = folder.newFolder()
        val (pages, store) = browser(dir)
        val behind = pages.open(a, title = "A")
        val shown = pages.open(b, title = "B")
        val generations = listOf(behind, shown).map { it.pageViewGeneration }

        pages.spacesOpened()

        assertSame(shown, pages.active)
        assertEquals(listOf(behind, shown), pages.live.toList())
        assertSame(behind, pages.session(behind.id))
        assertEquals(generations, listOf(behind, shown).map { it.pageViewGeneration })
        // Saved all the same: the app can end while the spaces are open.
        assertTrue(store.pages.value.all { it.isKept })
        assertEquals(2, browser(dir).second.pages.value.size)
    }

    @Test
    fun aSpacesTabOnlyLookedAtGoesOnceAnotherIsOpenedFromTheSpaces() {
        val (pages, store) = browser()
        val own = pages.open(a)
        val lookedAt = pages.open(b, openedFromSpace = true)
        pages.spacesOpened()
        assertSame("Still there to come back to", lookedAt, pages.active)

        val next = pages.open(c, openedFromSpace = true)
        pages.closePassing()

        assertEquals(listOf(own.id, next.id), store.pages.value.map { it.id })
        assertSame(next, pages.active)
        assertEquals(listOf(own, next), pages.live.toList())
        assertNull(pages.session(lookedAt.id))
    }

    @Test
    fun aSplitWithANewAddressGetsItsOwnLiveSession() {
        val (pages, store) = browser()
        val first = pages.open(a)

        val split = pages.makeSplit(first.id, adding = b)!!

        val secondId = split.secondId
        assertEquals(b, store.page(secondId)?.url)
        assertEquals(secondId, store.activeId.value)
        assertNotNull(pages.session(secondId))
        val liveIds = pages.live.map { it.id }.toSet()
        assertTrue(first.id in liveIds)
        assertTrue(secondId in liveIds)
        assertEquals(1, store.tabs().size)
    }

    @Test
    fun preparingNeighboursWakesBothHalvesOfANeighbourSplit() {
        val (pages, store) = browser()
        val first = pages.open(a)
        val second = pages.open(b)
        pages.makeSplit(first.id, second.id)
        pages.open(c)
        // Start with nothing live to see the neighbours bring their split back.
        pages.live.clear()

        pages.prepareNeighbours()

        val liveIds = pages.live.map { it.id }.toSet()
        assertTrue(first.id in liveIds)
        assertTrue(second.id in liveIds)
        assertEquals(2, store.tabs().size)
    }
}

internal class SplitFakeAppContext : ContextWrapper(null) {
    private val prefs = mutableMapOf<String, String>()
    private val files = File(System.getProperty("java.io.tmpdir"), "zen-browser-split-${System.nanoTime()}")

    override fun getApplicationContext(): Context = this

    override fun getFilesDir(): File = files

    override fun getNoBackupFilesDir(): File = files

    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
        SplitFakePrefs(prefs)
}

private class SplitFakePrefs(
    private val values: MutableMap<String, String>,
) : SharedPreferences {
    override fun getAll(): MutableMap<String, *> = values

    override fun getString(key: String?, defValue: String?): String? = values[key] ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues

    override fun getInt(key: String?, defValue: Int): Int = defValue

    override fun getLong(key: String?, defValue: Long): Long = defValue

    override fun getFloat(key: String?, defValue: Float): Float = defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean = defValue

    override fun contains(key: String?): Boolean = values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = SplitFakePrefsEditor(values)

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit
}

private class SplitFakePrefsEditor(
    private val values: MutableMap<String, String>,
) : SharedPreferences.Editor {
    override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
        if (key != null && value != null) values[key] = value
    }

    override fun putStringSet(key: String?, defValues: MutableSet<String>?): SharedPreferences.Editor = this

    override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this

    override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this

    override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this

    override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = this

    override fun remove(key: String?): SharedPreferences.Editor = apply { values.remove(key) }

    override fun clear(): SharedPreferences.Editor = apply { values.clear() }

    override fun commit(): Boolean = true

    override fun apply() = Unit
}

internal class SplitFakeBrowserRepository : BrowserRepository {
    override val cachedSnapshot: ZenSpaces.ZenSnapshot? = null

    override fun lastSpaceId(): String? = null

    override fun setLastSpaceId(id: String?) = Unit

    override suspend fun refresh(): ZenSpaces.ZenSnapshot = ZenSpaces.ZenSnapshot(emptyList())

    override suspend fun saveTabs(save: TabsToSave, spaceId: String, folderId: String?, kind: SaveKind) =
        SpacesSyncService.AddTabOutcome(save.recordId, kind)

    override suspend fun addTab(
        url: String,
        title: String,
        spaceId: String,
        folderId: String?,
        kind: SaveKind,
    ): SpacesSyncService.AddTabOutcome = SpacesSyncService.AddTabOutcome("tab", kind)

    override suspend fun deleteTab(id: String) = Unit

    override suspend fun renameTab(id: String, label: String) = Unit

    override suspend fun moveTab(id: String, spaceId: String, folderId: String?) = Unit

    override suspend fun pinTab(id: String, spaceId: String) = Unit

    override fun isDemo(): Boolean = false

    override fun saveKind(): SaveKind = SaveKind.PINNED
}
