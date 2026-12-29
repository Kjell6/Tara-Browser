package de.kjell.zencompanion.data

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs

/**
 * One entry of the page menu: a [PageMenuItem] the app brings along or one of
 * the reader's extensions. The storage names are stored; iOS's
 * `PageMenuLayout.swift` uses the same names and the same rules.
 */
sealed interface PageMenuEntry {
    val storageValue: String

    /**
     * The Site Settings card an entry belongs to, or null for one that has no
     * business there. Taken off the menu, an entry with a card moves to Site
     * Settings; any other is not shown at all.
     */
    val siteCard: Int? get() = null

    /** Its place within that card. */
    val siteOrder: Int get() = 0

    /** Carries a control that needs a row's width. */
    val needsRow: Boolean get() = false

    companion object {
        fun fromStorage(name: String): PageMenuEntry? =
            PageMenuItem.entries.firstOrNull { it.storageValue == name } ?: PageMenuExtension.fromStorage(name)
    }
}

/**
 * One of the reader's extensions. It is no part of the standard layout: until
 * the reader puts it somewhere, it stands nowhere, which counts as hidden.
 */
data class PageMenuExtension(val id: String) : PageMenuEntry {
    override val storageValue: String
        get() = PREFIX + ESCAPES.fold(id) { name, (sign, code) -> name.replace(sign, code) }

    companion object {
        private const val PREFIX = "ext="

        /**
         * What separates entries in a stored layout must not stand in an ID.
         * The percent sign comes first, so what it escapes is not escaped again.
         */
        private val ESCAPES = listOf("%" to "%25", "," to "%2C", "/" to "%2F", ":" to "%3A", ";" to "%3B")

        fun fromStorage(name: String): PageMenuExtension? {
            if (!name.startsWith(PREFIX) || name == PREFIX) return null
            return PageMenuExtension(
                ESCAPES.foldRight(name.removePrefix(PREFIX)) { (sign, code), id -> id.replace(code, sign) },
            )
        }
    }
}

/** The entries the app brings along. */
enum class PageMenuItem(
    override val storageValue: String,
    override val siteCard: Int? = null,
    override val siteOrder: Int = 0,
    override val needsRow: Boolean = false,
) : PageMenuEntry {
    DOWNLOADS("downloads"),
    EXTENSIONS("extensions"),
    SITE_SETTINGS("site_settings"),
    DESKTOP_SITE("desktop_site", siteCard = 2, siteOrder = 0),
    PAGE_ZOOM("page_zoom", siteCard = 2, siteOrder = 1, needsRow = true),
    READER("reader", siteCard = 3, siteOrder = 0),
    TRANSLATE_PAGE("translate_page", siteCard = 3, siteOrder = 1),
    KEEP_OPEN("keep_open"),
    SPLIT_VIEW("split_view"),
    FIND("find"),
    SHARE("share"),
    SAVE("save"),
    PIN("pin"),
    BLOCK_ADS("block_ads", siteCard = 0, siteOrder = 0),
    COOKIE_BANNERS("cookie_banners", siteCard = 0, siteOrder = 1, needsRow = true),
    TRANSLATE_SITE("translate_site", siteCard = 1, needsRow = true),
    SEND_TO_DEVICE("send_to_device"),

    /**
     * Saves the tab to a space the way [PIN] does not: that one follows the
     * choice between pinned and normal tabs in Settings.
     */
    PIN_OTHER("pin_other"),
    TAB_GROUP("tab_group"),
    FORCE_DARK("force_dark"),
    HISTORY("history"),
    PRINT("print"),
}

/**
 * Where every entry of the page menu stands: tiles on top and at the bottom,
 * cards of rows between them, the Site Settings page, and what is not shown.
 */
class PageMenuLayout private constructor(private val zones: Map<Zone, List<List<PageMenuEntry>>>) {
    enum class Zone(
        val storageValue: String,
        val isTiles: Boolean = false,
        /** Rows here are split into cards; every other zone is one list. */
        val hasCards: Boolean = false,
    ) {
        /** The tiles on top. */
        TOP("top", isTiles = true),

        /** The cards of the menu's first page. */
        MAIN("main", hasCards = true),

        /** The tiles at the bottom. */
        BOTTOM("bottom", isTiles = true),

        /** The cards of the Site Settings page. */
        SITE("site", hasCards = true),

        /** Not Shown. An extension is never listed here: hidden, it is in no zone. */
        HIDDEN("hidden"),
    }

    /**
     * A slot: the index counts the group's other entries, without the one that
     * moves there. [newGroup] opens a card of its own at [group].
     */
    data class Place(val zone: Zone, val group: Int = 0, val index: Int = 0, val newGroup: Boolean = false)

    sealed interface Refusal {
        data object StaysInMenu : Refusal
        data object NeedsRow : Refusal
        data class Full(val limit: Int) : Refusal
    }

    /** The cards of a zone; a zone without cards is always one group. */
    fun groups(zone: Zone): List<List<PageMenuEntry>> = zones[zone].orEmpty()

    fun items(zone: Zone): List<PageMenuEntry> = groups(zone).flatten()

    fun placeOf(item: PageMenuEntry): Place {
        for (zone in Zone.entries) {
            groups(zone).forEachIndexed { group, items ->
                val index = items.indexOf(item)
                if (index >= 0) return Place(zone, group, index)
            }
        }
        return Place(Zone.HIDDEN)
    }

    /** Why an entry cannot go to a zone, or null when it can. */
    fun refusal(item: PageMenuEntry, zone: Zone): Refusal? {
        val from = placeOf(item).zone
        return when {
            from == zone -> null
            item == PageMenuItem.SITE_SETTINGS && (zone == Zone.HIDDEN || zone == Zone.SITE) -> Refusal.StaysInMenu
            zone.isTiles && item.needsRow -> Refusal.NeedsRow
            zone.isTiles && items(zone).size >= TILE_LIMIT -> Refusal.Full(TILE_LIMIT)
            else -> null
        }
    }

    /**
     * The group an entry leaves stays until it has landed, so the place's
     * group number still means the same card.
     */
    fun moved(item: PageMenuEntry, to: Place): PageMenuLayout =
        if (refusal(item, to.zone) != null) this else without(item).inserting(item, to).withoutEmptyCards()

    /** The minus: off the menu's first page, to Site Settings or out of sight. */
    fun canRemove(item: PageMenuEntry): Boolean {
        val zone = placeOf(item).zone
        if (zone == Zone.SITE || zone == Zone.HIDDEN) return false
        return refusal(item, if (item.siteCard == null) Zone.HIDDEN else Zone.SITE) == null
    }

    fun removed(item: PageMenuEntry): PageMenuLayout {
        if (!canRemove(item)) return this
        if (item.siteCard == null) {
            val rest = without(item)
            val extra = STANDARD.placeOf(item).zone == Zone.HIDDEN
            return (if (extra) rest.insertedAtHome(item) else rest.inserting(item, Place(Zone.HIDDEN, index = Int.MAX_VALUE)))
                .withoutEmptyCards()
        }
        val card = requireNotNull(item.siteCard)
        val groups = groups(Zone.SITE)
        val group = groups.indexOfFirst { items -> items.any { it.siteCard == card } }
        if (group < 0) {
            val next = groups.indexOfFirst { items -> items.any { (it.siteCard ?: Int.MAX_VALUE) > card } }
            return moved(item, Place(Zone.SITE, if (next < 0) groups.size else next, newGroup = true))
        }
        val next = groups[group].indexOfFirst { it.siteCard == card && it.siteOrder > item.siteOrder }
        val index = if (next >= 0) next else groups[group].indexOfLast { it.siteCard == card } + 1
        return moved(item, Place(Zone.SITE, group, index))
    }

    /**
     * The plus: onto the menu's first page. What belongs to the site lands
     * right under Site Settings, anything else back where it is by default, or
     * last of the rows when that is out of sight.
     */
    fun added(item: PageMenuEntry): PageMenuLayout {
        val zone = placeOf(item).zone
        if (zone != Zone.SITE && zone != Zone.HIDDEN) return this
        if (item.siteCard == null) {
            val rest = without(item)
            val shown = STANDARD.placeOf(item).zone != Zone.HIDDEN
            return (if (shown) rest.insertedAtHome(item) else rest.insertedLast(item)).withoutEmptyCards()
        }
        val anchor = placeOf(PageMenuItem.SITE_SETTINGS)
        if (anchor.zone != Zone.MAIN) return moved(item, Place(Zone.MAIN, newGroup = groups(Zone.MAIN).isEmpty()))
        val card = groups(Zone.MAIN)[anchor.group]
        var index = anchor.index + 1
        while (index < card.size && STANDARD.placeOf(card[index]).zone == Zone.SITE) index++
        return moved(item, Place(Zone.MAIN, anchor.group, index))
    }

    /**
     * Forgets extensions that are not among these: a removed one is gone, and
     * starts anew if it is ever installed again.
     */
    fun keepingExtensions(ids: List<String>) = PageMenuLayout(
        zones.mapValues { (_, groups) -> groups.map { group -> group.filter { it !is PageMenuExtension || it.id in ids } } },
    ).withoutEmptyCards()

    /**
     * Settings saves tabs the other way from now on, so [PageMenuItem.PIN] and
     * [PageMenuItem.PIN_OTHER] trade meanings. A menu with only Pin follows
     * Settings. In any other the two trade places as well, so nothing the
     * reader chose changes.
     */
    fun afterSaveKindChange(): PageMenuLayout {
        val pinShown = placeOf(PageMenuItem.PIN).zone != Zone.HIDDEN
        if (pinShown && placeOf(PageMenuItem.PIN_OTHER).zone == Zone.HIDDEN) return this
        val traded = PageMenuLayout(
            zones.mapValues { (_, groups) ->
                groups.map { group ->
                    group.map {
                        when (it) {
                            PageMenuItem.PIN -> PageMenuItem.PIN_OTHER
                            PageMenuItem.PIN_OTHER -> PageMenuItem.PIN
                            else -> it
                        }
                    }
                }
            },
        )
        // Out of sight again, it stands where the standard layout has it.
        if (traded.placeOf(PageMenuItem.PIN_OTHER).zone != Zone.HIDDEN) return traded
        return traded.without(PageMenuItem.PIN_OTHER).insertedAtHome(PageMenuItem.PIN_OTHER)
    }

    /** One step up or down, into the next card or zone at an end: the drag for TalkBack. */
    fun stepped(item: PageMenuEntry, delta: Int): PageMenuLayout {
        val from = placeOf(item)
        val groups = groups(from.zone)
        if (from.index + delta in groups[from.group].indices) {
            return moved(item, from.copy(index = from.index + delta))
        }
        val next = from.group + delta
        if (next in groups.indices) {
            return moved(item, Place(from.zone, next, if (delta > 0) 0 else groups[next].size))
        }
        var zone = from.zone.ordinal + delta
        while (zone in Zone.entries.indices) {
            val target = Zone.entries[zone]
            if (refusal(item, target) == null) {
                val cards = groups(target)
                return moved(
                    item,
                    Place(
                        zone = target,
                        group = if (delta > 0) 0 else cards.lastIndex.coerceAtLeast(0),
                        index = if (delta > 0) 0 else cards.lastOrNull()?.size ?: 0,
                        newGroup = cards.isEmpty(),
                    ),
                )
            }
            zone += delta
        }
        return this
    }

    private fun without(item: PageMenuEntry) =
        PageMenuLayout(zones.mapValues { (_, groups) -> groups.map { it - item } })

    private fun inserting(item: PageMenuEntry, place: Place): PageMenuLayout {
        if (item is PageMenuExtension && place.zone == Zone.HIDDEN) return this
        val groups = groups(place.zone).toMutableList()
        // A zone without cards is one list, whatever group the place names.
        val number = if (place.zone.hasCards) place.group else 0
        if (place.zone.hasCards && (place.newGroup || number !in groups.indices)) {
            groups.add(number.coerceIn(0, groups.size), listOf(item))
        } else {
            val group = groups[number].toMutableList()
            group.add(place.index.coerceIn(0, group.size), item)
            groups[number] = group
        }
        return PageMenuLayout(zones + (place.zone to groups))
    }

    private fun withoutEmptyCards() = PageMenuLayout(
        zones.mapValues { (zone, groups) -> if (zone.hasCards) groups.filter { it.isNotEmpty() } else groups },
    )

    /**
     * Puts an entry that stands nowhere at its default place: beside the
     * neighbours it has there, or in a card of its own where they are gone.
     */
    private fun insertedAtHome(item: PageMenuEntry): PageMenuLayout {
        val home = STANDARD.placeOf(item)
        if (home.zone.isTiles && items(home.zone).size >= TILE_LIMIT) return insertedLast(item)
        val siblings = STANDARD.groups(home.zone)[home.group]
        val here = items(home.zone)
        siblings.take(home.index).lastOrNull { it in here }?.let {
            val place = placeOf(it)
            return inserting(item, place.copy(index = place.index + 1))
        }
        siblings.drop(home.index + 1).firstOrNull { it in here }?.let { return inserting(item, placeOf(it)) }
        return inserting(
            item,
            Place(home.zone, groups(home.zone).size, here.size, newGroup = home.zone.hasCards),
        )
    }

    /** At the end of the menu's last card. */
    private fun insertedLast(item: PageMenuEntry): PageMenuLayout {
        val cards = groups(Zone.MAIN)
        return inserting(item, Place(Zone.MAIN, cards.lastIndex.coerceAtLeast(0), cards.lastOrNull()?.size ?: 0))
    }

    /** `top:downloads,extensions;main:site_settings,desktop_site/reader;…` */
    val stored: String
        get() = Zone.entries.joinToString(";") { zone ->
            zone.storageValue + ":" +
                groups(zone).joinToString("/") { group -> group.joinToString(",") { it.storageValue } }
        }

    override fun equals(other: Any?): Boolean = other is PageMenuLayout && other.zones == zones

    override fun hashCode(): Int = zones.hashCode()

    override fun toString(): String = stored

    companion object {
        /** How many tiles the top and the bottom each hold. */
        const val TILE_LIMIT = 8

        val STANDARD = PageMenuLayout(
            mapOf(
                Zone.TOP to listOf(listOf(PageMenuItem.DOWNLOADS, PageMenuItem.EXTENSIONS)),
                Zone.MAIN to listOf(
                    listOf(PageMenuItem.SITE_SETTINGS, PageMenuItem.DESKTOP_SITE, PageMenuItem.PAGE_ZOOM),
                    listOf(PageMenuItem.READER, PageMenuItem.TRANSLATE_PAGE),
                    listOf(PageMenuItem.KEEP_OPEN, PageMenuItem.SPLIT_VIEW),
                ),
                Zone.BOTTOM to listOf(
                    listOf(PageMenuItem.FIND, PageMenuItem.SHARE, PageMenuItem.SAVE, PageMenuItem.PIN),
                ),
                Zone.SITE to listOf(
                    listOf(PageMenuItem.BLOCK_ADS, PageMenuItem.COOKIE_BANNERS),
                    listOf(PageMenuItem.TRANSLATE_SITE),
                ),
                // Extras: they have a place elsewhere, and stand here for whoever wants them.
                Zone.HIDDEN to listOf(
                    listOf(
                        PageMenuItem.SEND_TO_DEVICE, PageMenuItem.PIN_OTHER, PageMenuItem.TAB_GROUP,
                        PageMenuItem.FORCE_DARK, PageMenuItem.HISTORY, PageMenuItem.PRINT,
                    ),
                ),
            ),
        )

        /** Up to two tiles are wide, icon beside name; more are small, icon over name. */
        fun tilesAreWide(count: Int): Boolean = count <= 2

        /**
         * How many tiles each row holds: one row up to four, then two, the
         * upper one never the fuller.
         */
        fun tileRows(count: Int): List<Int> = when {
            count == 0 -> emptyList()
            count <= 4 -> listOf(count)
            else -> listOf(count / 2, count - count / 2)
        }

        /**
         * Reads a stored layout. Names it does not know are skipped, and
         * entries it does not name, new in an update, go to their default place.
         */
        fun fromStorage(stored: String?): PageMenuLayout {
            if (stored.isNullOrEmpty()) return STANDARD
            val zones = Zone.entries.associateWith { zone ->
                if (zone.hasCards) emptyList() else listOf(emptyList<PageMenuEntry>())
            }.toMutableMap()
            val seen = mutableSetOf<PageMenuEntry>()
            val read = mutableSetOf<Zone>()
            for (part in stored.split(";")) {
                val zone = Zone.entries.firstOrNull { it.storageValue == part.substringBefore(":") } ?: continue
                if (":" !in part || !read.add(zone)) continue
                val groups = part.substringAfter(":").split("/").map { card ->
                    card.split(",")
                        .mapNotNull(PageMenuEntry::fromStorage)
                        .filterNot { zone.isTiles && it.needsRow }
                        .filterNot { it == PageMenuItem.SITE_SETTINGS && (zone == Zone.SITE || zone == Zone.HIDDEN) }
                        .filterNot { it is PageMenuExtension && zone == Zone.HIDDEN }
                        .filter(seen::add)
                }
                if (zone.hasCards) {
                    zones[zone] = groups
                } else {
                    val limit = if (zone.isTiles) TILE_LIMIT else Int.MAX_VALUE
                    val all = groups.flatten()
                    seen -= all.drop(limit).toSet()
                    zones[zone] = listOf(all.take(limit))
                }
            }
            return PageMenuItem.entries.filterNot { it in seen }
                .fold(PageMenuLayout(zones).withoutEmptyCards()) { layout, item -> layout.insertedAtHome(item) }
        }
    }
}

/**
 * Where everything on the Page Menu settings page stands, in pixels. Every
 * entry's frame comes from the layout alone, so an entry stays one composable
 * while it moves between cards and tiles, and a finger is matched against
 * frames that no running animation moves.
 */
class PageMenuEditorGeometry(
    val layout: PageMenuLayout,
    private val width: Float,
    private val metrics: Metrics,
    /** The installed extensions. */
    private val extensions: List<String> = emptyList(),
    /** Whether their list under Not Shown is open. */
    private val listsExtensions: Boolean = false,
    /** Without it there is the menu alone, at the same place, and nothing for what stands empty. */
    private val isEditing: Boolean = true,
) {
    data class Metrics(
        val rowHeight: Float,
        val wideTileHeight: Float,
        val tileHeight: Float,
        val captionHeight: Float,
        val hintHeight: Float,
        /** Between cards, and between wide tiles. */
        val gap: Float,
        /** Between small tiles, which are one connected block. */
        val tileGap: Float,
        val sectionGap: Float,
        /** How near a card's edge the finger opens a new card. */
        val edge: Float,
    )

    /** The cards of rows, and the drop areas of the tiles. [isEmpty] stands in for a zone with nothing in it. */
    data class Card(val zone: PageMenuLayout.Zone, val group: Int, val frame: Rect, val isEmpty: Boolean = false)

    val items = mutableMapOf<PageMenuEntry, Rect>()
    val cards = mutableListOf<Card>()

    /** The top of the captions: the menu's own, Site Settings, Not Shown. */
    val captions = mutableListOf<Float>()

    /** The installed extensions that have no place in the menu. */
    val restingExtensions: List<PageMenuExtension> =
        extensions.map(::PageMenuExtension).filter { layout.placeOf(it).zone == PageMenuLayout.Zone.HIDDEN }

    /**
     * The row under Not Shown that opens the list of extensions; null when
     * every one of them has a place, or there is none.
     */
    var extensionsRow: Rect? = null
        private set

    /** All rows of the Not Shown card, the extensions' ones included. */
    val hiddenRows: Int
        get() = layout.items(PageMenuLayout.Zone.HIDDEN).size + when {
            restingExtensions.isEmpty() -> 0
            listsExtensions -> 1 + restingExtensions.size
            else -> 1
        }
    val height: Float

    init {
        var y = 0f
        captions += y
        y += metrics.captionHeight
        y = tiles(PageMenuLayout.Zone.TOP, y)
        y = rowCards(PageMenuLayout.Zone.MAIN, y)
        y = tiles(PageMenuLayout.Zone.BOTTOM, y)
        if (isEditing) {
            y += metrics.sectionGap - metrics.gap
            captions += y
            y += metrics.captionHeight + metrics.hintHeight
            y = rowCards(PageMenuLayout.Zone.SITE, y)
            y += metrics.sectionGap - metrics.gap
            captions += y
            y += metrics.captionHeight
            y = hiddenCard(y)
        }
        height = y - metrics.gap
    }

    private fun rowCards(zone: PageMenuLayout.Zone, start: Float): Float {
        var y = start
        val groups = layout.groups(zone).filter { it.isNotEmpty() }
        if (groups.isEmpty() && isEditing) {
            cards += Card(zone, 0, Rect(0f, y, width, y + metrics.rowHeight), isEmpty = true)
            y += metrics.rowHeight + metrics.gap
        }
        groups.forEachIndexed { group, members ->
            val bottom = y + members.size * metrics.rowHeight
            cards += Card(zone, group, Rect(0f, y, width, bottom))
            members.forEachIndexed { index, item ->
                val rowTop = y + index * metrics.rowHeight
                items[item] = Rect(0f, rowTop, width, rowTop + metrics.rowHeight)
            }
            y = bottom + metrics.gap
        }
        return y
    }

    /** One card: the entries, the extensions' row, and their list when open. */
    private fun hiddenCard(start: Float): Float {
        if (restingExtensions.isEmpty()) return rowCards(PageMenuLayout.Zone.HIDDEN, start)
        var y = start
        fun row() = Rect(0f, y, width, y + metrics.rowHeight).also { y = it.bottom }
        layout.items(PageMenuLayout.Zone.HIDDEN).forEach { items[it] = row() }
        extensionsRow = row()
        if (listsExtensions) restingExtensions.forEach { items[it] = row() }
        cards += Card(PageMenuLayout.Zone.HIDDEN, 0, Rect(0f, start, width, y))
        return y + metrics.gap
    }

    private fun tiles(zone: PageMenuLayout.Zone, start: Float): Float {
        val members = layout.items(zone)
        if (members.isEmpty() && !isEditing) return start
        val rows = PageMenuLayout.tileRows(members.size)
        val wide = PageMenuLayout.tilesAreWide(members.size)
        val tileHeight = if (wide) metrics.wideTileHeight else metrics.tileHeight
        val gap = if (wide) metrics.gap else metrics.tileGap
        var y = start
        var next = 0
        rows.forEachIndexed { row, count ->
            if (row > 0) y += gap
            val side = (width - (count - 1) * gap) / count
            repeat(count) { column ->
                val left = column * (side + gap)
                items[members[next++]] = Rect(left, y, left + side, y + tileHeight)
            }
            y += tileHeight
        }
        if (rows.isEmpty()) y += metrics.gap
        cards += Card(zone, 0, Rect(0f, start, width, y), isEmpty = rows.isEmpty())
        return if (y > start) y + metrics.gap else y
    }

    sealed interface Target {
        data class To(val place: PageMenuLayout.Place) : Target
        data class Refused(val refusal: PageMenuLayout.Refusal) : Target
    }

    /**
     * Where the entry under the finger would go. Null over its own place and
     * outside every zone: nothing moves then.
     */
    fun target(item: PageMenuEntry, point: Offset): Target? {
        val target = nearest(item, point)
        if (target !is Target.To || !target.place.zone.isTiles || layout.placeOf(item).zone != target.place.zone) {
            return target
        }
        // Tiles change size with their row, so the tile that makes way can end
        // up under the finger again. A move that would be taken back at once
        // is not made.
        val moved = layout.moved(item, target.place)
        if (moved == layout) return null
        val next = PageMenuEditorGeometry(moved, width, metrics, extensions, listsExtensions, isEditing).nearest(item, point) as? Target.To
        return target.takeIf { next == null || next == target }
    }

    private fun nearest(item: PageMenuEntry, point: Offset): Target? {
        if (items[item]?.contains(point) == true) return null
        val from = layout.placeOf(item)
        val alone = from.zone.hasCards && layout.groups(from.zone)[from.group].size == 1
        val half = metrics.gap / 2
        for (card in cards) {
            val frame = card.frame
            // The gap over or under a card opens a new one.
            if (card.zone.hasCards && !card.isEmpty && layout.refusal(item, card.zone) == null) {
                for ((edge, group) in listOf(frame.top - half to card.group, frame.bottom + half to card.group + 1)) {
                    if (abs(point.y - edge) >= metrics.edge) continue
                    val same = alone && from.zone == card.zone && (group == from.group || group == from.group + 1)
                    return if (same) null else Target.To(PageMenuLayout.Place(card.zone, group, newGroup = true))
                }
            }
            val slack = if (card.zone.isTiles) metrics.edge else 0f
            if (point.y < frame.top - slack || point.y > frame.bottom + slack) continue
            layout.refusal(item, card.zone)?.let { return Target.Refused(it) }
            // Their list keeps its own order.
            val resting = from.zone == PageMenuLayout.Zone.HIDDEN && item is PageMenuExtension
            if (resting && card.zone == PageMenuLayout.Zone.HIDDEN) return null
            if (card.isEmpty) return Target.To(PageMenuLayout.Place(card.zone, newGroup = card.zone.hasCards))
            val others = layout.groups(card.zone)[card.group] - item
            val before = others.indexOfFirst { other ->
                val rect = items.getValue(other)
                if (card.zone.isTiles) {
                    point.y < rect.top - metrics.tileGap ||
                        (point.y <= rect.bottom + metrics.tileGap && point.x < rect.center.x)
                } else {
                    point.y < rect.center.y
                }
            }
            return Target.To(PageMenuLayout.Place(card.zone, card.group, if (before < 0) others.size else before))
        }
        return null
    }
}
