package de.kjell.zencompanion

import androidx.compose.ui.geometry.Offset
import de.kjell.zencompanion.data.PageMenuEditorGeometry
import de.kjell.zencompanion.data.PageMenuEditorGeometry.Target
import de.kjell.zencompanion.data.PageMenuEntry
import de.kjell.zencompanion.data.PageMenuExtension
import de.kjell.zencompanion.data.PageMenuItem
import de.kjell.zencompanion.data.PageMenuItem.*
import de.kjell.zencompanion.data.PageMenuLayout
import de.kjell.zencompanion.data.PageMenuLayout.Place
import de.kjell.zencompanion.data.PageMenuLayout.Refusal
import de.kjell.zencompanion.data.PageMenuLayout.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The same cases as iOS's `PageMenuLayoutTests.swift`. */
class PageMenuLayoutTests {
    private val standard = PageMenuLayout.STANDARD

    private fun all(layout: PageMenuLayout) = Zone.entries.flatMap(layout::items)

    private fun assertComplete(layout: PageMenuLayout, message: String = "") {
        assertEquals(message, PageMenuItem.entries.toSet(), all(layout).toSet())
        assertEquals(message, PageMenuItem.entries.size, all(layout).size)
    }

    /** IDs as the stores give them, and one with every separator in it. */
    private val ownExtensions = listOf("uBlock0@raymondhill.net", "{73a6fe31-595d}", "a%2C,/:;@b").map(::PageMenuExtension)

    private fun geometry(
        layout: PageMenuLayout,
        extensions: List<String> = ownExtensions.take(2).map { it.id },
        listsExtensions: Boolean = true,
        isEditing: Boolean = true,
    ) = PageMenuEditorGeometry(
        layout,
        370f,
        PageMenuEditorGeometry.Metrics(
            rowHeight = 50f, wideTileHeight = 52f, tileHeight = 64f, captionHeight = 28f, hintHeight = 20f,
            gap = 10f, tileGap = 2f, sectionGap = 24f, edge = 6f,
        ),
        extensions,
        listsExtensions,
        isEditing,
    )

    @Test
    fun theMenuStaysWhereItIsWhenEditingStarts() {
        val editing = geometry(standard)
        val looking = geometry(standard, isEditing = false)
        val menu = listOf(Zone.TOP, Zone.MAIN, Zone.BOTTOM).flatMap(standard::items)
        assertEquals(menu.toSet(), looking.items.keys.toSet())
        menu.forEach { assertEquals(editing.items[it], looking.items[it]) }
        assertEquals(looking.items.getValue(SHARE).bottom, looking.height)
        assertNull(looking.extensionsRow)
    }

    /** What stands under Not Shown from the start. */
    private val extras = listOf(SEND_TO_DEVICE, PIN_OTHER, TAB_GROUP, FORCE_DARK, HISTORY, PRINT)

    @Test
    fun standardHoldsEveryEntryOnceAndSurvivesStoring() {
        assertComplete(standard)
        assertEquals(standard, PageMenuLayout.fromStorage(null))
        assertEquals(standard, PageMenuLayout.fromStorage(standard.stored))
        assertEquals(
            "top:downloads,extensions;main:site_settings,desktop_site,page_zoom/reader,translate_page/" +
                "keep_open,split_view;bottom:find,share,save,pin;site:block_ads,cookie_banners/translate_site;" +
                "hidden:send_to_device,pin_other,tab_group,force_dark,history,print",
            standard.stored,
        )
    }

    @Test
    fun minusSendsPageEntriesToSiteSettingsAndHidesTheRest() {
        var layout = listOf(TRANSLATE_PAGE, PAGE_ZOOM, READER, DESKTOP_SITE).fold(standard) { l, i -> l.removed(i) }
        assertEquals(
            listOf(
                listOf(BLOCK_ADS, COOKIE_BANNERS), listOf(TRANSLATE_SITE),
                listOf(DESKTOP_SITE, PAGE_ZOOM), listOf(READER, TRANSLATE_PAGE),
            ),
            layout.groups(Zone.SITE),
        )
        val gone = listOf(KEEP_OPEN, SPLIT_VIEW, PIN, SAVE, DOWNLOADS, EXTENSIONS)
        layout = gone.fold(layout) { l, i -> l.removed(i) }
        assertEquals(extras + gone, layout.items(Zone.HIDDEN))
        assertEquals(listOf(listOf(SITE_SETTINGS)), layout.removed(SITE_SETTINGS).groups(Zone.MAIN))
        assertEquals(layout, PageMenuLayout.fromStorage(layout.stored))
    }

    @Test
    fun plusPutsSiteEntriesUnderSiteSettingsAndOthersBackHome() {
        var layout = standard.added(BLOCK_ADS).added(COOKIE_BANNERS)
        assertEquals(
            listOf(SITE_SETTINGS, BLOCK_ADS, COOKIE_BANNERS, DESKTOP_SITE, PAGE_ZOOM), layout.groups(Zone.MAIN)[0],
        )
        assertEquals(standard, layout.removed(COOKIE_BANNERS).removed(BLOCK_ADS))
        layout = standard.removed(SHARE).removed(SPLIT_VIEW).removed(DOWNLOADS)
        assertEquals(standard, layout.added(DOWNLOADS).added(SPLIT_VIEW).added(SHARE))
    }

    @Test
    fun tileLimitsAndRowOnlyEntries() {
        assertEquals(Refusal.NeedsRow, standard.refusal(PAGE_ZOOM, Zone.BOTTOM))
        val more = listOf(READER, TRANSLATE_PAGE, KEEP_OPEN, SPLIT_VIEW)
        val full = more.fold(standard) { l, i -> l.moved(i, Place(Zone.BOTTOM)) }
        assertEquals(8, full.items(Zone.BOTTOM).size)
        assertEquals(Refusal.Full(8), full.refusal(DESKTOP_SITE, Zone.BOTTOM))
        // The top holds as many, and either end can be empty.
        val top = full.items(Zone.BOTTOM).dropLast(2).fold(full) { l, i -> l.moved(i, Place(Zone.TOP)) }
        assertEquals(8, top.items(Zone.TOP).size)
        assertEquals(Refusal.Full(8), top.refusal(DESKTOP_SITE, Zone.TOP))
        val empty = top.items(Zone.BOTTOM).fold(top) { l, i -> l.removed(i) }
        assertEquals(emptyList<PageMenuEntry>(), empty.items(Zone.BOTTOM))
        assertEquals(empty, PageMenuLayout.fromStorage(empty.stored))
        assertEquals(listOf(true, true, false, false), (1..4).map(PageMenuLayout::tilesAreWide))
        assertEquals(
            listOf(listOf(1), listOf(2), listOf(3), listOf(4), listOf(2, 3), listOf(3, 3), listOf(3, 4), listOf(4, 4)),
            (1..8).map(PageMenuLayout::tileRows),
        )
    }

    @Test
    fun damagedAndOlderStoredLayoutsKeepEveryEntry() {
        for (stored in listOf(
            "nonsense", "main:reader,reader/reader", "top:page_zoom,find,share,save;hidden:site_settings",
            "bottom:find;site:site_settings;main:", "main:reader;main:reader,find", standard.stored + ";future:x",
        )) assertComplete(PageMenuLayout.fromStorage(stored), stored)
        // An entry an update brings goes beside its neighbour.
        assertEquals(standard, PageMenuLayout.fromStorage(standard.stored.replace(",translate_page", "")))
    }

    /**
     * Stored by the first version with this setting. It has to read the same
     * for ever: a stored name that changes would throw the entry back to its
     * default place for everyone who moved it.
     */
    @Test
    fun aMenuStoredByTheFirstVersionStillReadsTheSame() {
        val layout = PageMenuLayout.fromStorage(
            "top:reader;main:block_ads,site_settings/share,page_zoom,cookie_banners;" +
                "bottom:split_view,pin,desktop_site,downloads,find;site:translate_page/translate_site;" +
                "hidden:keep_open,save,extensions",
        )
        assertEquals(READER, layout.items(Zone.TOP).first())
        assertEquals(
            listOf(listOf(BLOCK_ADS, SITE_SETTINGS), listOf(SHARE, PAGE_ZOOM, COOKIE_BANNERS)),
            layout.groups(Zone.MAIN).take(2),
        )
        assertEquals(listOf(SPLIT_VIEW, PIN, DESKTOP_SITE, DOWNLOADS, FIND), layout.items(Zone.BOTTOM).take(5))
        assertEquals(listOf(listOf(TRANSLATE_PAGE), listOf(TRANSLATE_SITE)), layout.groups(Zone.SITE).take(2))
        assertEquals(listOf(KEEP_OPEN, SAVE, EXTENSIONS), layout.items(Zone.HIDDEN).take(3))
    }

    /**
     * An update brings a control to a menu that was rearranged beyond
     * recognition: it is there, once, where the standard layout has it, and
     * nothing else moved. Every entry plays the new one, so this holds for the
     * next one too.
     */
    @Test
    fun aNewControlJoinsAnyRearrangedMenuWithoutMovingAnything() {
        repeat(400) {
            var layout = standard
            repeat(60) {
                val zone = Zone.entries.random()
                val place = Place(zone, (0..4).random(), (0..8).random(), zone.hasCards && listOf(true, false).random())
                layout = layout.moved((PageMenuItem.entries + ownExtensions).random(), place)
            }
            assertEquals(layout, PageMenuLayout.fromStorage(layout.stored))
            for (item in PageMenuItem.entries) {
                val before = storedWithout(layout, item)
                val after = PageMenuLayout.fromStorage(before)
                assertEquals(before, 1, all(after).count { it == item })
                assertEquals("$item moved something", before, storedWithout(after, item))
                val home = standard.placeOf(item).zone
                val full = home.isTiles && (layout.items(home) - item).size >= PageMenuLayout.TILE_LIMIT
                assertEquals(before, if (full) Zone.MAIN else home, after.placeOf(item).zone)
            }
        }
    }

    /** What a version that never heard of [item] would have stored. */
    private fun storedWithout(layout: PageMenuLayout, item: PageMenuItem) = Zone.entries.joinToString(";") { zone ->
        zone.storageValue + ":" + layout.groups(zone).map { it - item }.filter { it.isNotEmpty() }
            .joinToString("/") { group -> group.joinToString(",") { it.storageValue } }
    }

    @Test
    fun stepsLoseNothing() {
        for (item in PageMenuItem.entries) for (delta in listOf(1, -1)) {
            var layout = standard
            repeat(60) {
                layout = layout.stepped(item, delta)
                assertComplete(layout)
            }
        }
    }

    /**
     * A finger held still never makes the menu jump back and forth, wherever
     * it is, whatever it holds and however many tiles there are.
     */
    @Test
    fun aHeldFingerSettles() {
        val tiles = standard.moved(READER, Place(Zone.TOP)).moved(DESKTOP_SITE, Place(Zone.TOP))
            .moved(KEEP_OPEN, Place(Zone.BOTTOM)).moved(ownExtensions[0], Place(Zone.MAIN))
        val few = listOf(DOWNLOADS, EXTENSIONS, FIND, SHARE).fold(standard) { l, i -> l.removed(i) }
        val held = PageMenuItem.entries + ownExtensions.take(2)
        for (start in listOf(standard, tiles, few)) for (item in held) for (y in 0..1200 step 3) for (x in listOf(40f, 180f, 320f)) {
            val seen = mutableListOf(start)
            while (true) {
                val to = geometry(seen.last()).target(item, Offset(x, y.toFloat())) as? Target.To ?: break
                val next = seen.last().moved(item, to.place)
                if (next == seen.last()) break
                assertFalse("$item jumps at $x, $y", next in seen)
                seen += next
            }
        }
    }

    /**
     * An extension is an entry like any other once it has a place. Without one
     * it stands in no zone, only in the list on the settings page.
     */
    @Test
    fun anExtensionTakesAPlaceAndGivesItBack() {
        val (first, second, third) = ownExtensions
        for (item in ownExtensions) {
            assertEquals(item, PageMenuEntry.fromStorage(item.storageValue))
            assertEquals(Zone.HIDDEN, standard.placeOf(item).zone)
            val shown = standard.added(item)
            assertEquals(listOf(KEEP_OPEN, SPLIT_VIEW, item), shown.groups(Zone.MAIN).last())
            assertEquals(standard, shown.removed(item))
        }
        assertEquals("ext=a%252C%2C%2F%3A%3B@b", third.storageValue)
        assertNull(PageMenuEntry.fromStorage("ext="))
        val placed = standard.moved(first, Place(Zone.TOP, index = 1))
            .moved(second, Place(Zone.SITE, group = 1, newGroup = true)).moved(third, Place(Zone.BOTTOM))
        assertEquals(placed, PageMenuLayout.fromStorage(placed.stored))
        assertEquals(listOf(DOWNLOADS, first, EXTENSIONS), placed.items(Zone.TOP))
        val kept = placed.keepingExtensions(listOf(second.id))
        assertEquals(listOf(DOWNLOADS, EXTENSIONS), kept.items(Zone.TOP))
        assertEquals(listOf(second), kept.groups(Zone.SITE)[1])
        assertEquals(standard, kept.moved(second, Place(Zone.HIDDEN)))
        assertEquals(standard, PageMenuLayout.fromStorage("hidden:" + first.storageValue))
    }

    @Test
    fun theListOfExtensionsOpensUnderNotShown() {
        val (a, b) = listOf("a", "b").map(::PageMenuExtension)
        val print = geometry(standard).items.getValue(PRINT)
        val closed = geometry(standard, listOf("a", "b"), listsExtensions = false)
        assertEquals(print.bottom, closed.extensionsRow?.top)
        assertNull(closed.items[a])
        val open = geometry(standard, listOf("a", "b"))
        val second = open.items.getValue(b)
        assertEquals(print.bottom + 2 * print.height, second.top)
        assertNull(open.target(a, second.center))
        assertEquals(Target.To(Place(Zone.HIDDEN, index = 6)), open.target(SHARE, second.center))
        assertNull(geometry(standard.added(a).added(b), listOf("a", "b")).extensionsRow)
    }

    @Test
    fun dropTargets() {
        val geometry = geometry(standard)
        val reader = geometry.items.getValue(READER)
        assertEquals(
            Target.To(Place(Zone.MAIN, group = 1)), geometry.target(BLOCK_ADS, Offset(100f, reader.center.y - 5)),
        )
        assertEquals(
            Target.To(Place(Zone.MAIN, group = 1, newGroup = true)),
            geometry.target(BLOCK_ADS, Offset(100f, reader.top - 5)),
        )
        val share = geometry.items.getValue(SHARE)
        assertEquals(
            Target.To(Place(Zone.BOTTOM, index = 1)), geometry.target(READER, Offset(share.left + 3, share.center.y)),
        )
        assertEquals(Target.Refused(Refusal.NeedsRow), geometry.target(PAGE_ZOOM, share.center))
        assertNull(geometry.target(SHARE, share.center))
    }

    /**
     * Extras start out of sight, for new and for older menus, and the plus
     * brings one to the end of the rows.
     */
    @Test
    fun anExtraStartsHiddenAndThePlusBringsIt() {
        assertEquals(extras, standard.items(Zone.HIDDEN))
        val older = PageMenuLayout.fromStorage("top:;main:site_settings/reader;hidden:pin")
        assertEquals(listOf(PIN) + extras, older.items(Zone.HIDDEN))
        for (extra in extras) {
            val shown = standard.added(extra)
            assertEquals(listOf(KEEP_OPEN, SPLIT_VIEW, extra), shown.groups(Zone.MAIN).last())
            assertEquals(standard, shown.removed(extra))
        }
    }

    /**
     * Pin follows the choice in Settings. A reader who shows both ways, or
     * only the other one, keeps what they see when that choice changes.
     */
    @Test
    fun changingHowTabsAreSavedKeepsWhatTheReaderChose() {
        assertEquals(standard, standard.afterSaveKindChange())
        val both = standard.moved(PIN_OTHER, PageMenuLayout.Place(Zone.BOTTOM, index = 0)).afterSaveKindChange()
        assertEquals(listOf(PIN, FIND, SHARE, SAVE, PIN_OTHER), both.items(Zone.BOTTOM))
        val one = both.removed(PIN).afterSaveKindChange()
        assertEquals(listOf(FIND, SHARE, SAVE, PIN), one.items(Zone.BOTTOM))
        assertEquals(extras, one.items(Zone.HIDDEN))
    }
}
