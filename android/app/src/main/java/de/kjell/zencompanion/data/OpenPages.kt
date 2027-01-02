package de.kjell.zencompanion.data

import android.content.Context
import de.kjell.zencompanion.util.PageTitle
import de.kjell.zencompanion.util.moveOver
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * One page open on this phone. Pages stay open like in any browser, and on
 * disk, until they are closed or run out of their lifetime unused. They never
 * enter Zen's data.
 */
data class OpenPage(
    val id: String,
    /** Empty for a new page nothing has loaded in yet. */
    val url: String,
    val title: String,
    /** When the page was saved to stay; null until then. */
    val keptAt: Long? = null,
    val lastUsedAt: Long,
    /** A space's own tab: it stays only once the user browses away. */
    val openedFromSpace: Boolean = false,
    /** The page a link opened this one from. Back returns there. */
    val openerId: String? = null,
    /**
     * The cookie jar of a private page: no history, and website data of
     * its own that no other page sees. Null for a normal page. A private page
     * stays like any other.
     */
    val privateProfile: String? = null,
    /**
     * The page's own zoom, 1.0 = 100%. A page keeps it for its lifetime, so it
     * is saved with the page and read back on a restart. Null for a page from
     * a build that stored only the Settings level: it starts at the reader's
     * setting, as a new page does.
     */
    val zoom: Float? = null,
    /**
     * Whether this page asks for the desktop version of a site. A page keeps
     * its own choice for its lifetime, so it is saved with the page and read
     * back on a restart. Null for a page from a build that stored only the
     * Settings default: it starts at the reader's setting, as a new page does.
     */
    val desktop: Boolean? = null,
    /**
     * When the tab was opened. It never changes, unlike [lastUsedAt]; a new
     * page is first used the moment it is made.
     */
    val createdAt: Long = lastUsedAt,
    /**
     * "Keep tab open": the tab stays past the chosen lifetime and through Close
     * All, until it is closed itself.
     */
    val staysOpen: Boolean = false,
    /** The tab group this page is in; null for a tab on its own. */
    val groupId: String? = null,
) {
    val isKept: Boolean get() = keptAt != null
    val isPrivate: Boolean get() = privateProfile != null
}

/**
 * Which half of a split a page sits in. The first is the top page upright
 * and the left one sideways; the second is the bottom or right page.
 */
enum class SplitPane(val part: Int) {
    FIRST(0),
    SECOND(1),
    ;

    companion object {
        fun fromPart(part: Int?): SplitPane? = entries.firstOrNull { it.part == part }
    }
}

/**
 * One tab made of two open pages. Both pages stay in [OpenPagesStore.pages]
 * like any others; the split only joins them as one tab in the deck, the
 * address bar's order and the screen. Local to this phone.
 */
data class OpenSplit(
    val id: String,
    val firstId: String,
    val secondId: String,
    /** First pane's share of the room left after the gap: 0.2...0.8. */
    val ratio: Float = DEFAULT_RATIO,
) {
    fun pageId(side: SplitPane): String = if (side == SplitPane.FIRST) firstId else secondId

    fun otherId(pageId: String): String? = when (pageId) {
        firstId -> secondId
        secondId -> firstId
        else -> null
    }

    fun sideOf(pageId: String): SplitPane? = when (pageId) {
        firstId -> SplitPane.FIRST
        secondId -> SplitPane.SECOND
        else -> null
    }

    companion object {
        const val DEFAULT_RATIO = 0.5f
        const val MIN_RATIO = 0.2f
        const val MAX_RATIO = 0.8f
        /** A ratio move smaller than this is not a move, as on iOS. */
        const val RATIO_CHANGE_THRESHOLD = 0.0001f

        fun clampRatio(ratio: Float): Float = minOf(maxOf(ratio, MIN_RATIO), MAX_RATIO)
    }
}

/**
 * Where a split's bar stands when that is not the bottom of the screen, where
 * an ordinary tab has its own: above the gap, or under one side.
 */
data class RaisedBarPlace(val side: SplitPane, val ratio: Float) {
    companion object {
        /** Null for a bar at the bottom: a normal tab's, and the lower half's. */
        fun of(pageId: String?, split: OpenSplit?, sideBySide: Boolean): RaisedBarPlace? {
            val side = pageId?.let { split?.sideOf(it) } ?: return null
            return if (sideBySide || side == SplitPane.FIRST) RaisedBarPlace(side, split!!.ratio) else null
        }

        /**
         * Swiping to a tab whose bar stands elsewhere, the bar is gone by half
         * the way, so it never floats over the arriving page.
         */
        fun fade(moved: Float, span: Float): Float =
            if (span <= 0f) 1f else (1f - kotlin.math.abs(moved) / (span / 2f)).coerceAtLeast(0f)
    }
}

/**
 * Tabs that share one card in the tab switcher. The pages say which group they
 * are in; a group goes with its last page. Local to this phone.
 */
data class OpenTabGroup(val id: String, val name: String, val color: String? = null) {
    companion object {
        /** Every new group's name. */
        const val NEW_NAME = "New Group"
    }
}

/**
 * One card in the tab switcher and one stop in the swipe order: a normal
 * page, or a split's two pages in their split order. In the tab switcher
 * alone it can also be a whole group ([OpenPagesStore.cards]).
 */
data class OpenTab(
    /** The page id for a normal tab, the split id for a split, the group id for a group. */
    val id: String,
    val split: OpenSplit?,
    /** In split order: first (top/left), second (bottom/right). For a group the pages of all its tabs. */
    val pages: List<OpenPage>,
    val group: OpenTabGroup? = null,
    /** A group's tabs in the deck's order; empty for anything else. */
    val members: List<OpenTab> = emptyList(),
) {
    /** The tab a card shows: a group's front one, otherwise this one. */
    val face: OpenTab get() = members.lastOrNull() ?: this
    /** The group this tab is in. A split's halves are always in the same one. */
    val groupId: String? get() = if (group == null) pages.firstOrNull()?.groupId else null
    val primary: OpenPage get() = pages.first()
    val secondary: OpenPage? get() = pages.getOrNull(1)
    val isSplit: Boolean get() = split != null
    /**
     * A split goes as one tab, so one half is enough to keep it. In a group
     * each tab answers for itself.
     */
    val staysOpen: Boolean get() = group == null && pages.any { it.staysOpen }

    fun contains(pageId: String?): Boolean {
        if (pageId == null) return false
        return pages.any { it.id == pageId }
    }

    fun page(id: String?): OpenPage? = pages.firstOrNull { it.id == id }
}

/**
 * [row] with a tab beside [current] on that side. At an end the row turns by
 * one: the tab at the far end comes round and lies next to the current one.
 * Null when there is no other tab.
 */
internal fun turnedForStep(row: List<String>, current: String, toRight: Boolean): List<String>? {
    val at = row.indexOf(current)
    if (at < 0 || row.size < 2) return null
    return when {
        toRight && at == row.lastIndex -> row.drop(1) + row.first()
        !toRight && at == 0 -> listOf(row.last()) + row.dropLast(1)
        else -> row
    }
}

/** What one read of `pages.json` brought back: the pages, splits both halves kept, and the groups. */
internal data class StoredPages(
    val pages: List<OpenPage>,
    val splits: List<OpenSplit>,
    val groups: List<OpenTabGroup> = emptyList(),
)

private data class DecodedPage(
    val page: OpenPage,
    val splitId: String?,
    val splitPart: Int?,
    val splitRatio: Float?,
)

/**
 * How long a page stays once the user has left it. A month by default. The
 * entries are in the Settings menu's order, shortest first.
 */
enum class KeptPageLifetime(val storageValue: String, val millis: Long?) {
    TWELVE_HOURS("twelve_hours", 43_200_000L),
    DAY("day", 86_400_000L),
    THREE_DAYS("three_days", 3 * 86_400_000L),
    WEEK("week", 7 * 86_400_000L),
    MONTH("month", 30 * 86_400_000L),
    NEVER("never", null),
    ;

    companion object {
        fun fromStorage(value: String?): KeptPageLifetime =
            entries.firstOrNull { it.storageValue == value } ?: MONTH
    }
}

/** What ending a browser session does with a page. */
enum class LeaveAction { UPDATE, KEEP, DISCARD }

object KeptPagesPolicy {
    /**
     * A page that stays takes its latest address. A page is not kept when there
     * is nothing worth reopening (no web address, a failed load), or when it is
     * a space's tab that was opened and left without browsing away from it.
     * Pinning a page never closes it.
     */
    fun onLeave(
        isKept: Boolean,
        url: String,
        failed: Boolean,
        openedFromSpace: Boolean,
        browsedAway: Boolean,
    ): LeaveAction {
        if (isKept) return LeaveAction.UPDATE
        if (!isWebAddress(url)) return LeaveAction.DISCARD
        if (failed) return LeaveAction.DISCARD
        if (openedFromSpace && !browsedAway) return LeaveAction.DISCARD
        return LeaveAction.KEEP
    }

    fun isWebAddress(url: String): Boolean {
        val scheme = url.substringBefore(':', missingDelimiterValue = "").lowercase()
        return scheme == "http" || scheme == "https"
    }
}

/**
 * Every page open on this phone, the one on screen and what stays on disk.
 *
 * Kept pages live under [dir] as one JSON file plus a picture and a history
 * file per page. They belong to the phone and not to the account, so signing
 * out keeps them. The app's backup rules leave them out.
 * The store knows nothing about page views; `BrowserPages` holds those.
 */
class OpenPagesStore(
    private val dir: File,
    private val now: () -> Long = System::currentTimeMillis,
    /**
     * Where a page that closes leaves its address for the archive. Injected in
     * tests, which never write the reader's own list.
     */
    private val recordClosedPage: (url: String?, title: String?, reason: ClosedPageReason, at: Long) -> Unit =
        ClosedPages::record,
    /** The same for a group that closes as a whole. */
    private val recordClosedGroup: (name: String, pages: List<ClosedAddress>, reason: ClosedPageReason, at: Long, color: String?) -> Unit =
        ClosedPages::recordGroup,
    private val recordGroupedTab: (ClosedPage) -> Unit = ClosedPages::recordTab,
    /**
     * Where the list is written. In place by default; the app hands it to a
     * thread of its own, for title updates while a page is loading.
     */
    private val disk: Executor = Executor { it.run() },
) {
    /** The list as it should be on disk, until it is there. Only the newest counts. */
    private val unwritten = AtomicReference<StoredPages?>(null)

    /** Held for every write to [FILE_NAME] and while the folder goes. */
    private val diskLock = Any()

    private val loaded = read()
    private val _pages = MutableStateFlow(loaded.pages)
    private val _splits = MutableStateFlow(loaded.splits)
    private val _groups = MutableStateFlow(loaded.groups)
    private val _activeId = MutableStateFlow<String?>(null)
    private val _pendingSplitFirstId = MutableStateFlow<String?>(null)
    /** The half each split was last used in. Not persisted. */
    private val lastActiveHalf = HashMap<String, String>()

    /** Oldest first; new pages join at the end, or right after their opener. */
    val pages: StateFlow<List<OpenPage>> = _pages

    /** Splits joining two pages as one tab. Local like the pages themselves. */
    val splits: StateFlow<List<OpenSplit>> = _splits

    /** Tab groups, the oldest first. Local like the pages themselves. */
    val groups: StateFlow<List<OpenTabGroup>> = _groups

    /** The page on screen; null while the browser is closed. */
    val activeId: StateFlow<String?> = _activeId

    /** The page whose split is waiting for its second pane. Not persisted. */
    val pendingSplitFirstId: StateFlow<String?> = _pendingSplitFirstId

    val isSettingUpSplit: Boolean get() = _pendingSplitFirstId.value != null

    /** Told about every page that ended, so its page view can go too. */
    var onPageRemoved: (String) -> Unit = {}

    fun page(id: String): OpenPage? = _pages.value.firstOrNull { it.id == id }

    /**
     * The page that was on screen last, or null with no saved pages. The page
     * in use is marked as the newest as the app goes to the background.
     */
    fun lastUsedPage(): OpenPage? = _pages.value.maxByOrNull { it.lastUsedAt }

    private val _sortOrder = MutableStateFlow(TabSortOrder.LAST_USED)

    /** What the tabs are sorted by, as chosen in Settings. */
    val sortOrder: StateFlow<TabSortOrder> = _sortOrder

    fun setSortOrder(order: TabSortOrder) {
        // An order still held after a swipe is the old one: the new one counts now.
        if (order != _sortOrder.value) releaseSwitchingOrder()
        _sortOrder.value = order
    }

    private val _switchingOrder = MutableStateFlow<List<String>?>(null)

    /** Tab ids in the order the address bar swipes through, while switching. */
    val switchingOrder: StateFlow<List<String>?> = _switchingOrder

    private val _besideTabs = MutableStateFlow<Pair<String, String>?>(null)

    /**
     * Two tabs the keyboard puts side by side for one slide, left and right,
     * wherever they stand in the order: see [holdBeside].
     */
    val besideTabs: StateFlow<Pair<String, String>?> = _besideTabs

    private fun setActiveId(id: String?) {
        _activeId.value = id
        // Another page came to the front (a link from another app, say): the
        // picker went with the page it was opened from.
        if (_pendingSplitFirstId.value != id) _pendingSplitFirstId.value = null
        if (id != null) splitContaining(id)?.let { lastActiveHalf[it.id] = id }
    }

    // MARK: - Tabs and splits

    /** One entry per tab in list order: a split once, in its split order. */
    fun tabs(): List<OpenTab> {
        val pages = _pages.value
        val byId = pages.associateBy { it.id }
        val splitByPage = HashMap<String, OpenSplit>()
        for (split in _splits.value) {
            splitByPage[split.firstId] = split
            splitByPage[split.secondId] = split
        }
        val seen = HashSet<String>()
        val result = ArrayList<OpenTab>(pages.size)
        for (page in pages) {
            val split = splitByPage[page.id]
            if (split != null) {
                if (!seen.add(split.id)) continue
                val members = listOfNotNull(byId[split.firstId], byId[split.secondId])
                if (members.size == 2) {
                    result.add(OpenTab(id = split.id, split = split, pages = members))
                } else if (members.isNotEmpty()) {
                    result.add(OpenTab(id = members[0].id, split = null, pages = listOf(members[0])))
                }
            } else {
                result.add(OpenTab(id = page.id, split = null, pages = listOf(page)))
            }
        }
        return result
    }

    fun tab(id: String): OpenTab? = tabs().firstOrNull { it.id == id }

    fun tabContaining(pageId: String): OpenTab? {
        val split = splitContaining(pageId)
        if (split != null) {
            val members = listOfNotNull(page(split.firstId), page(split.secondId))
            if (members.isEmpty()) return null
            return if (members.size == 2) {
                OpenTab(id = split.id, split = split, pages = members)
            } else {
                OpenTab(id = members[0].id, split = null, pages = members)
            }
        }
        val found = page(pageId) ?: return null
        return OpenTab(id = found.id, split = null, pages = listOf(found))
    }

    val activeTab: OpenTab? get() = _activeId.value?.let(::tabContaining)

    /** The split on screen, when the current tab is one. */
    val activeSplit: OpenSplit? get() = activeTab?.split

    /** Whether the page shows on screen: the active one, or the other half of its split. */
    fun isOnScreen(pageId: String): Boolean = activeTab?.contains(pageId) == true

    fun tabIdFor(pageId: String): String? =
        splitContaining(pageId)?.id ?: page(pageId)?.let { pageId }

    /** The name a deck card or accessibility label shows for a tab. */
    fun title(of: OpenTab): String = of.pages.joinToString(" · ") { it.title }

    fun split(id: String): OpenSplit? = _splits.value.firstOrNull { it.id == id }

    fun splitContaining(pageId: String): OpenSplit? =
        _splits.value.firstOrNull { it.firstId == pageId || it.secondId == pageId }

    /**
     * The page a tab's card and swipes stand for: the active one in the tab
     * on screen, otherwise the half of the split that was used last.
     */
    fun representative(of: OpenTab): OpenPage =
        of.page(_activeId.value) ?: of.page(lastActiveHalf[of.id]) ?: of.primary

    private fun lastUsed(of: OpenTab): Long = of.pages.maxOfOrNull { it.lastUsedAt } ?: Long.MIN_VALUE

    /**
     * Least recently used first, the tab on screen last: the order of the
     * deck, where further right is more recent, as with the running apps.
     */
    fun recencyTabs(): List<OpenTab> {
        val active = _activeId.value
        val all = tabs()
        return all.filter { !it.contains(active) }.sortedBy(::lastUsed) + all.filter { it.contains(active) }
    }

    private fun created(of: OpenTab): Long = of.pages.maxOfOrNull { it.createdAt } ?: Long.MIN_VALUE

    /**
     * The tabs in the order chosen in Settings, the newest last. By creation
     * date the tab on screen keeps its place among the others.
     */
    fun sortedTabs(): List<OpenTab> = when (_sortOrder.value) {
        TabSortOrder.LAST_USED -> recencyTabs()
        TabSortOrder.CREATED -> tabs().sortedBy(::created)
    }

    /**
     * Least recently used first, the page on screen last: the order of the
     * deck, where further right is more recent, as with the running apps.
     */
    fun recencyOrder(): List<OpenPage> = recencyTabs().map(::representative)

    /**
     * The order the deck and the address bar share. It holds still while the
     * user is switching, so swiping back lands on the page just left and a
     * page swiped to does not jump to the front of the deck yet.
     */
    fun deckTabs(): List<OpenTab> {
        val frozen = _switchingOrder.value ?: return sortedTabs()
        // Preserve the frozen order, then append newly opened tabs in list order.
        // Looking up each id via tab() rebuilt every tab for every swipe target.
        val remaining = tabs().associateByTo(LinkedHashMap()) { it.id }
        return frozen.mapNotNull { remaining.remove(it) } + remaining.values
    }

    /**
     * The cards "Add tabs" offers: a tab in another group has to leave that
     * one first, as in its own menu.
     */
    fun ungroupedTabs(): List<OpenTab> = cards().filter { it.group == null }

    /**
     * The tab switcher's cards: at its top level each group is one card,
     * standing where its newest tab does; inside a group, that group's tabs.
     */
    fun cards(groupId: String? = null): List<OpenTab> {
        val ordered = deckTabs()
        if (groupId != null) return ordered.filter { it.groupId == groupId }
        val groups = _groups.value
        if (groups.isEmpty()) return ordered
        val groupsById = groups.associateBy { it.id }
        val membersByGroup = ordered.filter { it.groupId != null }.groupBy { it.groupId }
        return ordered.asReversed().mapNotNull { tab ->
            val id = tab.groupId ?: return@mapNotNull tab
            val group = groupsById[id] ?: return@mapNotNull tab
            val members = membersByGroup.getValue(id)
            if (members.last() !== tab) return@mapNotNull null
            OpenTab(id = group.id, split = null, pages = members.flatMap { it.pages }, group = group, members = members)
        }.asReversed()
    }

    /**
     * The tab switcher's cards as the split picker offers them beside this
     * page, in the same order. A split's halves stand apart, since one page is
     * picked.
     */
    fun splitChoices(besides: String, groupId: String? = null): List<OpenTab> {
        fun offers(page: OpenPage) = page.id != besides && page.url.isNotEmpty()
        return cards(groupId).flatMap { card ->
            val group = card.group ?: return@flatMap card.pages.filter(::offers)
                .sortedBy { if (_sortOrder.value == TabSortOrder.CREATED) it.createdAt else it.lastUsedAt }
                .map { OpenTab(id = it.id, split = null, pages = listOf(it)) }
            // Its card holds its tabs as in the tab switcher, splits whole.
            val members = card.members.filter { !it.contains(besides) && it.pages.any(::offers) }
            if (members.isEmpty()) return@flatMap emptyList()
            listOf(OpenTab(id = group.id, split = null, pages = members.flatMap { it.pages }, group = group, members = members))
        }
    }

    /** The pages the deck's tabs stand for, in the same order. */
    fun deckOrder(): List<OpenPage> = deckTabs().map(::representative)

    /** The tabs either side of the active one, for the address bar swipe. */
    fun neighbourTabs(): Pair<OpenTab?, OpenTab?> {
        val (left, right) = orderedNeighbourTabs()
        val (heldLeft, heldRight) = _besideTabs.value ?: return left to right
        return when (activeTab?.id) {
            heldRight -> tab(heldLeft)?.let { held -> held to right?.takeIf { it.id != held.id } }
            heldLeft -> tab(heldRight)?.let { held -> left?.takeIf { it.id != held.id } to held }
            else -> null
        } ?: (left to right)
    }

    private fun orderedNeighbourTabs(): Pair<OpenTab?, OpenTab?> {
        val active = _activeId.value ?: return null to null
        // A new page without an address stands right of the page it was opened
        // from, wherever that one is, until it loads and takes its own place.
        val current = tabContaining(active) ?: return null to null
        if (_sortOrder.value == TabSortOrder.CREATED && page(active)?.url?.isEmpty() == true) {
            return recencyTabs().dropLast(1).lastOrNull { it.groupId == current.groupId } to null
        }
        // The swipe stays where the reader is: among a group's tabs, or among
        // those in none.
        val ordered = deckTabs().filter { it.groupId == current.groupId }
        val index = ordered.indexOfFirst { it.id == current.id }
        if (index < 0) return null to null
        return ordered.getOrNull(index - 1) to ordered.getOrNull(index + 1)
    }

    /** The pages either side of the active one, for the address bar swipe. */
    fun neighbours(): Pair<OpenPage?, OpenPage?> {
        val (previous, next) = neighbourTabs()
        return previous?.let(::representative) to next?.let(::representative)
    }

    /** A swipe started: the order stays as it is until the user settles. */
    fun beginSwitching() {
        if (_switchingOrder.value == null) _switchingOrder.value = sortedTabs().map { it.id }
    }

    /** The user settled on a page, or chose one in the deck: it is the current one. */
    fun releaseSwitchingOrder() {
        _switchingOrder.value = null
        _besideTabs.value = null
    }

    /**
     * Two tabs lie side by side until the slide from one to the other is over.
     * A tab that closes goes to the page that comes back, and a reopened one
     * comes in beside the page on screen; neither has to be a neighbour.
     */
    fun holdBeside(left: String, right: String) {
        _besideTabs.value = left to right
    }

    fun releaseBeside() {
        _besideTabs.value = null
    }

    /**
     * One step through the tabs with the keyboard: the tab on that side, lying
     * beside the one on screen in the held order. Null with nowhere to go.
     */
    fun holdStep(toRight: Boolean): OpenTab? {
        val current = activeTab ?: return null
        beginSwitching()
        val deck = deckTabs()
        // As the swipe: among a group's tabs, or among those in none.
        val row = deck.filter { it.groupId == current.groupId }.map { it.id }
        val turned = turnedForStep(row, current.id, toRight) ?: return null
        if (turned != row) {
            val inRow = row.toSet()
            val next = turned.iterator()
            _switchingOrder.value = deck.map { if (it.id in inRow) next.next() else it.id }
        }
        val target = turned[turned.indexOf(current.id) + if (toRight) 1 else -1]
        if (toRight) holdBeside(current.id, target) else holdBeside(target, current.id)
        return tab(target)
    }

    /** The page that comes on screen once the active page [id] closes, by [removePages]' rule. */
    fun pageAfterClosing(id: String): OpenPage? {
        val closing = page(id) ?: return null
        return pageAfter(closing, splitContaining(id), _pages.value.filter { it.id != id })
    }

    private fun pageAfter(closing: OpenPage, split: OpenSplit?, rest: List<OpenPage>): OpenPage? {
        fun open(id: String?) = id?.let { rest.firstOrNull { page -> page.id == it } }
        return open(split?.otherId(closing.id))
            ?: open(closing.openerId)
            // However the deck is sorted, the tab used last comes back.
            ?: rest.maxByOrNull { it.lastUsedAt }
    }

    /** A new page turns private or back, before anything has loaded in it. */
    fun setPrivate(id: String, privateProfile: String?) {
        _pages.value = _pages.value.map { if (it.id == id) it.copy(privateProfile = privateProfile) else it }
    }

    /** The profiles the open private pages use. */
    fun privateProfiles(): Set<String> = _pages.value.mapNotNull { it.privateProfile }.toSet()

    /**
     * Opens a new page and puts it on screen. With [activates] false it only
     * joins the pages, right of its opener in a held swipe order, for the
     * browser to slide over to.
     */
    fun open(
        url: String,
        title: String = "",
        openedFromSpace: Boolean = false,
        openerId: String? = null,
        privateProfile: String? = null,
        activates: Boolean = true,
        /** A preview that becomes a page keeps its own. */
        id: String = UUID.randomUUID().toString(),
        /** The group to open in; what a page opens is in that page's own. */
        groupId: String? = null,
    ): OpenPage {
        val page = OpenPage(
            privateProfile = privateProfile,
            id = id,
            url = url,
            title = title,
            lastUsedAt = now(),
            openedFromSpace = openedFromSpace,
            openerId = openerId,
            groupId = groupId?.let(::group)?.id ?: openerId?.let(::page)?.groupId,
        )
        // The page it replaces on screen was in use until now. Its whole tab
        // was, so both halves of a split count as used together.
        val previous = _activeId.value
        val previousTabIds = previous?.let { tabContaining(it)?.pages?.map { p -> p.id }?.toSet() } ?: emptySet()
        val pages = if (activates) {
            _pages.value.map {
                if (it.id == previous || it.id in previousTabIds) it.copy(lastUsedAt = page.lastUsedAt) else it
            }
        } else {
            _pages.value
        }
        val after = pages.indexOfFirst { it.id == openerId }
        _pages.value = if (after >= 0) {
            pages.subList(0, after + 1) + page + pages.subList(after + 1, pages.size)
        } else {
            pages + page
        }
        if (activates) {
            setActiveId(page.id)
        } else {
            _switchingOrder.value?.let { order ->
                // The held order holds tabs: an opener in a split is its tab.
                val anchor = openerId?.let { id -> splitContaining(id)?.id ?: id }
                val at = order.indexOf(anchor)
                if (at >= 0) _switchingOrder.value = order.take(at + 1) + page.id + order.drop(at + 1)
            }
        }
        return page
    }

    /** Puts a page on screen. All pages of its tab count as used together. */
    fun activate(id: String) {
        if (page(id) == null) return
        val at = now()
        // Both halves of a split that leaves were on screen until now.
        val previousIds = _activeId.value?.let { tabContaining(it) }?.pages.orEmpty().map { it.id }
        val usedIds = previousIds + (tabContaining(id)?.pages?.map { it.id } ?: listOf(id))
        change { pages ->
            pages.map {
                if (it.id in usedIds) it.copy(lastUsedAt = at) else it
            }
        }
        setActiveId(id)
    }

    // MARK: - Tab groups

    fun group(id: String): OpenTabGroup? = _groups.value.firstOrNull { it.id == id }

    /** Puts a tab into a group of its own. */
    fun makeGroup(tab: OpenTab): OpenTabGroup {
        val group = OpenTabGroup(id = UUID.randomUUID().toString(), name = OpenTabGroup.NEW_NAME)
        _groups.value += group
        addToGroup(tab, group.id)
        return group
    }

    /**
     * Puts a tab into a group, out of any it was in before. Sorting it in is a
     * reason to stay, so a space's untouched tab stays as well.
     */
    fun addToGroup(tab: OpenTab, groupId: String) = addToGroup(listOf(tab), groupId)

    fun addToGroup(tabs: List<OpenTab>, groupId: String) {
        if (group(groupId) == null) return
        val at = now()
        val ids = tabs.flatMap { it.pages }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        change { pages ->
            pages.map {
                if (it.id !in ids) return@map it
                it.copy(groupId = groupId, keptAt = it.keptAt ?: at.takeIf { _ -> it.url.isNotEmpty() })
            }
        }
    }

    /**
     * Brings a closed group back with all its pages, given in their order.
     * They join without coming on screen. Returns the last one's id.
     */
    fun addGroup(name: String, addresses: List<ClosedAddress>, color: String? = null): String? {
        if (addresses.isEmpty()) return null
        val group = OpenTabGroup(id = UUID.randomUUID().toString(), name = name, color = color)
        _groups.value += group
        return restore(addresses, group.id)
    }

    /** Restore into the original group only while that same group exists. */
    fun restoreTab(tab: ClosedPage): String {
        val addresses = buildList {
            add(tab.address)
            if (tab.secondUrl != null && tab.split != null) {
                add(ClosedAddress(tab.secondUrl, tab.secondTitle, tab.split))
            }
        }
        return restore(addresses, tab.originGroupId?.let(::group)?.id)
    }

    private fun restore(addresses: List<ClosedAddress>, groupId: String?): String {
        val at = now()
        val added = addresses.mapIndexed { index, address ->
            OpenPage(
                id = UUID.randomUUID().toString(),
                url = address.url,
                title = address.title.orEmpty(),
                keptAt = at,
                // Apart in time, so they keep their order in the deck.
                lastUsedAt = at - addresses.size + index,
                groupId = groupId,
            )
        }
        // Both halves are back: they are one tab again.
        val splits = addresses.zipWithNext().mapIndexedNotNull { index, (first, second) ->
            val half = first.split?.takeIf { it.id == second.split?.id } ?: return@mapIndexedNotNull null
            OpenSplit(
                id = UUID.randomUUID().toString(),
                firstId = added[index].id,
                secondId = added[index + 1].id,
                ratio = OpenSplit.clampRatio(half.ratio),
            )
        }
        change(splits = _splits.value + splits) { it + added }
        return added.last().id
    }

    /** Takes a tab out of its group. It stays open on its own. */
    fun removeFromGroup(tab: OpenTab) {
        val ids = tab.pages.map { it.id }.toSet()
        change { pages -> pages.map { if (it.id in ids) it.copy(groupId = null) else it } }
    }

    /** Ends a group; its tabs stay open. */
    fun ungroup(groupId: String) {
        change { pages -> pages.map { if (it.groupId == groupId) it.copy(groupId = null) else it } }
    }

    /** A name of only blanks leaves the one it had. */
    fun renameGroup(groupId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        _groups.value = _groups.value.map { if (it.id == groupId) it.copy(name = trimmed) else it }
        change { it }
    }

    fun setGroupColor(groupId: String, color: String?) {
        _groups.value = _groups.value.map { if (it.id == groupId) it.copy(color = color) else it }
        change { it }
    }

    // MARK: - Split view

    /**
     * Starts a split from [from]: the page stays in the first pane while the
     * picker waits in the second for a page or an address.
     */
    fun beginSplitSetup(from: String) {
        if (page(from) == null || splitContaining(from) != null) return
        _pendingSplitFirstId.value = from
    }

    fun cancelSplitSetup() {
        _pendingSplitFirstId.value = null
    }

    /**
     * Joins two open pages into one split tab. The first is the top/left
     * pane, the second is the bottom/right one. Each page leaves any split it
     * was in before, whose other half stays open as a normal tab.
     */
    fun makeSplit(firstId: String, secondId: String): OpenSplit? {
        if (firstId == secondId || page(firstId) == null || page(secondId) == null) return null
        _pendingSplitFirstId.value = null
        // A page on screen that loses its half to the new split goes to the
        // background now: it was in use until this moment.
        val onScreen = _activeId.value?.let(::tabContaining)?.pages.orEmpty().map { it.id }.toSet()
        val at = now()
        val split = OpenSplit(id = UUID.randomUUID().toString(), firstId = firstId, secondId = secondId)
        val nextSplits = _splits.value.filterNot { old ->
            old.firstId == firstId || old.secondId == firstId ||
                old.firstId == secondId || old.secondId == secondId
        } + split
        // A tab kept open that takes a page in keeps that one too: the split is
        // one tab, and it has to come back whole.
        val staysOpen = page(firstId)?.staysOpen == true || page(secondId)?.staysOpen == true
        // One tab is in one group: the page that takes the other in decides.
        val groupId = page(firstId)?.groupId
        change(splits = nextSplits) { pages ->
            pages.map { page ->
                val used = (if (page.id in onScreen) page.copy(lastUsedAt = at) else page)
                    .let { if (it.id == secondId) it.copy(groupId = groupId) else it }
                if (staysOpen && (page.id == firstId || page.id == secondId)) {
                    used.copy(staysOpen = true, keptAt = page.keptAt ?: at)
                } else {
                    used
                }
            }
        }
        activate(secondId)
        return split
    }

    /**
     * Joins a page with a freshly opened page at [url], for a split started
     * with an address typed into its picker.
     */
    fun makeSplit(
        firstId: String,
        adding: String,
        title: String = "",
        /** The new page's private profile: one of its own beside a private page. */
        privateProfile: String? = null,
    ): OpenSplit? {
        val first = page(firstId) ?: return null
        _pendingSplitFirstId.value = null
        val page = OpenPage(
            id = UUID.randomUUID().toString(),
            url = adding,
            title = title,
            privateProfile = privateProfile,
            lastUsedAt = now(),
        )
        val pages = _pages.value.toMutableList()
        val at = pages.indexOfFirst { it.id == first.id }
        pages.add(at + 1, page)
        _pages.value = pages
        return makeSplit(firstId = firstId, secondId = page.id)
    }

    /**
     * Swaps the two halves' places. The active pane stays the same side of
     * the split, so it now shows the other page.
     */
    fun swapSplit(splitId: String) {
        val index = _splits.value.indexOfFirst { it.id == splitId }
        if (index < 0) return
        val split = _splits.value[index]
        val activeSide = _activeId.value?.let { split.sideOf(it) }
        val swapped = split.copy(firstId = split.secondId, secondId = split.firstId)
        val nextSplits = _splits.value.toMutableList().also { it[index] = swapped }
        change(splits = nextSplits) { pages -> pages }
        if (activeSide != null) {
            setActiveId(swapped.pageId(activeSide))
        }
    }

    /** Ends the split, keeping both pages open as normal tabs. */
    fun separateSplit(splitId: String) {
        val split = split(splitId) ?: return
        val nextSplits = _splits.value.filterNot { it.id == splitId }
        val activeId = _activeId.value
        val side = activeId?.let { split.sideOf(it) }
        val at = now()
        change(splits = nextSplits) { pages ->
            if (side != null && activeId != null) {
                val otherId = split.otherId(activeId)
                pages.map {
                    if (it.id == activeId || it.id == otherId) it.copy(lastUsedAt = at) else it
                }
            } else {
                pages
            }
        }
    }

    /**
     * Keeps the handle's position on the split. The value is clamped to the
     * smallest and largest pane shares.
     */
    fun setSplitRatio(ratio: Float, splitId: String) {
        val index = _splits.value.indexOfFirst { it.id == splitId }
        if (index < 0) return
        val clamped = OpenSplit.clampRatio(ratio)
        val current = _splits.value[index].ratio
        if (abs(current - clamped) <= OpenSplit.RATIO_CHANGE_THRESHOLD) return
        val nextSplits = _splits.value.toMutableList().also {
            it[index] = it[index].copy(ratio = clamped)
        }
        change(splits = nextSplits) { pages -> pages }
    }

    /**
     * Ends one half of a split as a tab; the other half stays as a normal
     * full-screen tab. Same as closing that page.
     */
    fun closeSplitPane(pageId: String): Boolean = close(pageId) != null

    /**
     * Closes a whole card in the tab switcher. A split's pages and a group's
     * tabs close together.
     */
    fun closeTab(tabId: String): Boolean {
        if (group(tabId) != null) {
            return removePages(_pages.value.filter { it.groupId == tabId }, ClosedPageReason.MANUAL) != null
        }
        val tab = tab(tabId)
        if (tab != null && tab.isSplit) {
            return removePages(tab.pages, ClosedPageReason.MANUAL) != null
        }
        val page = page(tabId)
        if (page != null) return close(page.id) != null
        val fallback = tabs().firstOrNull { it.id == tabId }
        if (fallback != null) return removePages(fallback.pages, ClosedPageReason.MANUAL) != null
        return _activeId.value != null
    }

    /** Puts a page where another one is. The swipe follows the same order. */
    fun move(id: String, onto: String) {
        if (id == onto) return
        val pages = _pages.value.toMutableList()
        val from = pages.indexOfFirst { it.id == id }
        val to = pages.indexOfFirst { it.id == onto }
        if (from < 0 || to < 0) return
        pages.add(to, pages.removeAt(from))
        change { pages }
    }

    /** The page moved on. A blank title or address keeps the one it had. */
    fun update(id: String, url: String, title: String) {
        val current = page(id) ?: return
        val next = current.copy(url = url.ifEmpty { current.url }, title = title.ifBlank { current.title })
        if (next == current) return
        if (current.isKept) {
            change(immediate = current.url != next.url) { pages ->
                pages.map { if (it.id == id) next else it }
            }
        } else {
            _pages.value = _pages.value.map { if (it.id == id) next else it }
        }
    }

    /**
     * The page's own zoom changed, or is set as the page is made. It stays with
     * the page: a kept page writes it out at once, so a restart brings it back.
     */
    fun updateZoom(id: String, zoom: Float) {
        val current = page(id) ?: return
        if (current.zoom == zoom) return
        val next = current.copy(zoom = zoom)
        if (current.isKept) {
            change { pages -> pages.map { if (it.id == id) next else it } }
        } else {
            _pages.value = _pages.value.map { if (it.id == id) next else it }
        }
    }

    /**
     * The page's own desktop choice changed, or is set as the page is made. It
     * stays with the page: a kept page writes it out at once, so a restart
     * brings it back instead of the Settings default.
     */
    fun updateDesktop(id: String, desktop: Boolean) {
        val current = page(id) ?: return
        if (current.desktop == desktop) return
        val next = current.copy(desktop = desktop)
        if (current.isKept) {
            change { pages -> pages.map { if (it.id == id) next else it } }
        } else {
            _pages.value = _pages.value.map { if (it.id == id) next else it }
        }
    }

    private fun keep(id: String) {
        val at = now()
        change { pages -> pages.map { if (it.id == id) it.copy(keptAt = at) else it } }
    }

    /** "Keep tab open" for a whole tab, both halves of a split. */
    fun setStaysOpen(tab: OpenTab, staysOpen: Boolean) {
        val ids = tab.pages.map { it.id }.toSet()
        val at = now()
        change { pages ->
            pages.map {
                when {
                    it.id !in ids -> it
                    staysOpen -> it.copy(staysOpen = true, keptAt = it.keptAt ?: at)
                    else -> it.copy(staysOpen = false)
                }
            }
        }
    }

    /** The app is leaving with this page on screen: it counts as used now. */
    fun markActiveUsed() {
        val id = _activeId.value ?: return
        val at = now()
        change { pages -> pages.map { if (it.id == id) it.copy(lastUsedAt = at) else it } }
    }

    /** A space's own tab the user pins from here stays like any other page. */
    fun pinStarted(id: String) {
        _pages.value = _pages.value.map { if (it.id == id) it.copy(openedFromSpace = false) else it }
    }

    /**
     * Ends a page the reader closed: the menu, the card thrown away, the last
     * one of a close-all, `window.close()`. Back on screen comes the page that
     * opened it, otherwise the one used last. Returns the page now on screen.
     */
    fun close(id: String): String? = end(id, ClosedPageReason.MANUAL)

    /**
     * Ends a new tab nothing was ever loaded in. It does not belong in the
     * archive.
     */
    fun discard(id: String): String? = end(id, reason = null)

    /** Ends a page the browser let go of itself, which the archive keeps too. */
    private fun closeByItself(id: String) {
        end(id, ClosedPageReason.AUTOMATIC)
    }

    /**
     * Takes a page off the list, after writing it down when [reason] asks for
     * it. The page is written down while its address and title are still
     * there, before its files go.
     */
    private fun end(id: String, reason: ClosedPageReason?): String? {
        val page = page(id) ?: return _activeId.value
        return removePages(listOf(page), reason)
    }

    /**
     * Takes pages off the list together. A split they belonged to ends with
     * them; a half left behind becomes a normal full-screen tab. When the
     * page on screen goes, the other half comes back first, then its opener,
     * then the tab used last.
     */
    private fun removePages(gone: List<OpenPage>, reason: ClosedPageReason?): String? {
        if (gone.isEmpty()) return _activeId.value
        val goneIds = gone.map { it.id }.toSet()
        val activePage = _activeId.value?.let { active -> gone.firstOrNull { it.id == active } }
        val activeSplit = activePage?.let { splitContaining(it.id) }
        recordClosed(gone, reason)
        val nextSplits = _splits.value.filterNot { it.firstId in goneIds || it.secondId in goneIds }
        change(splits = nextSplits) { pages ->
            pages.filterNot { it.id in goneIds }.map { page ->
                var openerId = page.openerId
                var hops = 0
                while (openerId != null && openerId in goneIds && hops < gone.size + 1) {
                    openerId = gone.firstOrNull { it.id == openerId }?.openerId
                    hops++
                }
                if (openerId != page.openerId) {
                    page.copy(openerId = openerId?.takeIf { it !in goneIds })
                } else {
                    page
                }
            }
        }
        for (page in gone) {
            removeFiles(page.id)
            onPageRemoved(page.id)
        }
        if (activePage != null && _activeId.value == activePage.id) {
            setActiveId(null)
            val next = pageAfter(activePage, activeSplit, _pages.value)
            if (next != null) activate(next.id)
        }
        return _activeId.value
    }

    /** Ends every page but the tabs kept open. */
    fun closeAll() {
        val staying = tabs().filter { it.staysOpen }.flatMap { it.pages }.map { it.id }.toSet()
        if (staying.isNotEmpty()) {
            removePages(_pages.value.filterNot { it.id in staying }, ClosedPageReason.MANUAL)
            return
        }
        // Every page the reader closed, written down before any of them goes.
        recordClosed(_pages.value, ClosedPageReason.MANUAL)
        val ids = _pages.value.map { it.id }
        _pages.value = emptyList()
        _splits.value = emptyList()
        _groups.value = emptyList()
        lastActiveHalf.clear()
        _pendingSplitFirstId.value = null
        setActiveId(null)
        synchronized(diskLock) {
            // A write still waiting must not bring the list back.
            unwritten.set(null)
            dir.deleteRecursively()
        }
        ids.forEach(onPageRemoved)
    }

    /** Ends every page, whatever it is. */
    fun closeEverything(reason: ClosedPageReason) {
        removePages(_pages.value, reason)
    }

    /** Takes every page out for another store to go on with. They did not close: the archive hears nothing. */
    fun takeAll(): List<OpenPage> {
        val taken = _pages.value
        setActiveId(null)
        change(splits = emptyList()) { emptyList() }
        taken.forEach { removeFiles(it.id) }
        return taken
    }

    /** Pages taken out of another store join at the end. One that stayed there stays here. */
    fun adopt(taken: List<OpenPage>) {
        val at = now()
        change { pages -> pages + taken.map { it.copy(keptAt = if (it.isKept) at else null, lastUsedAt = at) } }
    }

    /**
     * Saves the pages that stay. [leaving] answers what the
     * store cannot know about a page: whether it failed and has history.
     */
    fun promote(leaving: (OpenPage) -> PageExit) {
        for (page in _pages.value) promote(page, leaving(page))
    }

    /** One page, as soon as it has loaded: the app can end without saying so. */
    fun promote(id: String, leaving: (OpenPage) -> PageExit) {
        val page = page(id) ?: return
        promote(page, leaving(page))
    }

    private fun promote(page: OpenPage, exit: PageExit) {
        val action = KeptPagesPolicy.onLeave(
            isKept = page.isKept,
            url = page.url,
            failed = exit.failed,
            openedFromSpace = page.openedFromSpace,
            browsedAway = exit.browsedAway,
        )
        if (action == LeaveAction.KEEP) keep(page.id)
    }

    /** The browser is closing: what nothing loaded in, a failed page and a space's untouched tab go. */
    fun endSession(leaving: (OpenPage) -> PageExit) {
        // What each page looked like as it left, asked once: the archive's
        // answer and the keep decision read the same moment.
        val exits = _pages.value.associate { it.id to leaving(it) }
        for (page in _pages.value) promote(page, exits.getValue(page.id))
        val at = now()
        val onScreen = activeTab?.pages?.map { it.id }.orEmpty().toSet()
        val gone = _pages.value.filterNot { it.isKept }
        // A split only comes back when both halves stayed.
        val stayingIds = _pages.value.filter { it.isKept }.map { it.id }.toSet()
        val stayingSplits = _splits.value.filter { it.firstId in stayingIds && it.secondId in stayingIds }
        setActiveId(null)
        change(splits = stayingSplits) { pages ->
            // Only what was in use: the others keep counting down.
            val staying = pages.filter { it.isKept }
            val ids = staying.map { it.id }.toSet()
            staying.map {
                it.copy(
                    lastUsedAt = if (it.id in onScreen) at else it.lastUsedAt,
                    // A page's way back ends with the page it led to.
                    openerId = it.openerId?.takeIf { opener -> opener in ids },
                )
            }
        }
        gone.forEach {
            recordDiscarded(it, exits.getValue(it.id))
            removeFiles(it.id)
            onPageRemoved(it.id)
        }
    }

    /** What [endSession] would not carry on goes, but for the tab on screen. The others stay as they are. */
    fun closePassing(leaving: (OpenPage) -> PageExit) {
        val onScreen = activeTab?.pages?.map { it.id }.orEmpty().toSet()
        val exits = _pages.value.filter { it.id !in onScreen }.associate { it.id to leaving(it) }
        for (page in _pages.value) exits[page.id]?.let { promote(page, it) }
        val gone = _pages.value.filter { it.id in exits && !it.isKept }
        if (gone.isEmpty()) return
        val goneIds = gone.map { it.id }.toSet()
        change(splits = _splits.value.filter { it.firstId !in goneIds && it.secondId !in goneIds }) { pages ->
            pages.filter { it.id !in goneIds }
                .map { it.copy(openerId = it.openerId?.takeIf { opener -> opener !in goneIds }) }
        }
        gone.forEach {
            recordDiscarded(it, exits.getValue(it.id))
            removeFiles(it.id)
            onPageRemoved(it.id)
        }
    }

    /**
     * Pages past the chosen lifetime close by themselves. The page on
     * screen is in use, so it is never one of them, nor is a tab kept open; a
     * split goes as one tab. Grouped tabs expire independently when enabled.
     */
    fun closeExpired(lifetime: KeptPageLifetime, archiveGroupedTabs: Boolean = false) {
        val span = lifetime.millis ?: return
        val deadline = now() - span
        for (tab in tabs()) {
            if (tab.groupId != null && !archiveGroupedTabs) continue
            if (tab.contains(_activeId.value) || tab.pages.any { it.staysOpen }) continue
            if (!tab.pages.all { it.isKept && it.lastUsedAt <= deadline }) continue
            if (tab.isSplit) {
                removePages(tab.pages, ClosedPageReason.AUTOMATIC)
            } else {
                closeByItself(tab.primary.id)
            }
        }
    }

    /**
     * Writes down what closes together. A group that goes as a whole stays one
     * in the archive; a tab that leaves others behind goes there on its own.
     */
    private fun recordClosed(gone: List<OpenPage>, reason: ClosedPageReason?) {
        if (reason == null) return
        val goneIds = gone.map { it.id }.toSet()
        val staying = _pages.value.filterNot { it.id in goneIds }.mapNotNull { it.groupId }.toSet()
        val recorded = HashSet<String>()
        val recordedTabs = HashSet<String>()
        for (page in gone) {
            val group = page.groupId?.let(::group)
            if (group == null) {
                recordClosed(page, reason)
                continue
            }
            if (reason == ClosedPageReason.AUTOMATIC || group.id in staying) {
                val tab = tabContaining(page.id) ?: continue
                if (!recordedTabs.add(tab.id)) continue
                val safe = tab.pages.filter { it.id in goneIds && !it.isPrivate }.mapNotNull { member ->
                    val url = historyAddress(member.url) ?: return@mapNotNull null
                    ClosedAddress(url, PageTitle.usable(member.title, member.url))
                }
                val first = safe.firstOrNull() ?: continue
                val second = safe.getOrNull(1)
                recordGroupedTab(
                    ClosedPage(
                        id = UUID.randomUUID().toString(), url = first.url, title = first.title,
                        closedAt = now(), reason = reason, originGroupId = group.id,
                        split = tab.split?.takeIf { second != null }?.let { ClosedSplit(it.id, it.ratio) },
                        secondUrl = second?.url, secondTitle = second?.title,
                    ),
                )
                continue
            }
            if (!recorded.add(group.id)) continue
            // In the deck's order, so the group comes back with the same card in front.
            val members = deckTabs().flatMap { it.pages }
                .filter { it.id in goneIds && it.groupId == group.id && !it.isPrivate && it.url.isNotEmpty() }
            recordClosedGroup(
                group.name,
                members.map { page ->
                    val split = splitContaining(page.id)?.let { ClosedSplit(it.id, it.ratio) }
                    ClosedAddress(page.url, PageTitle.usable(page.title, page.url), split)
                },
                reason,
                now(),
                group.color,
            )
        }
    }

    /**
     * Writes a page down for the archive, before it is gone. A private page is
     * never written down, and only a web address is worth reopening.
     */
    private fun recordClosed(page: OpenPage, reason: ClosedPageReason?) {
        if (reason == null || page.isPrivate) return
        val address = page.url.ifEmpty { null }
        recordClosedPage(address, PageTitle.usable(page.title, address), reason, now())
    }

    /**
     * A page the browser does not carry into its next session: there was
     * nothing worth reopening. A space's untouched tab is still in its space,
     * so it is left out.
     */
    private fun recordDiscarded(page: OpenPage, exit: PageExit) {
        if (page.openedFromSpace && !exit.browsedAway) return
        if (exit.failed) return
        recordClosed(page, ClosedPageReason.AUTOMATIC)
    }

    fun snapshotFile(id: String): File = File(dir, "$id.jpg")

    fun historyFile(id: String): File = File(dir, "$id.state")

    private fun removeFiles(id: String) {
        snapshotFile(id).delete()
        historyFile(id).delete()
    }

    private fun change(
        splits: List<OpenSplit> = _splits.value,
        immediate: Boolean = true,
        transform: (List<OpenPage>) -> List<OpenPage>,
    ) {
        synchronized(this) {
            val next = transform(_pages.value)
            _pages.value = next
            if (splits != _splits.value) _splits.value = splits
            // A group goes with its last page.
            val used = next.mapNotNull { it.groupId }.toSet()
            if (_groups.value.any { it.id !in used }) _groups.value = _groups.value.filter { it.id in used }
            unwritten.set(StoredPages(next, splits, _groups.value))
        }
        // Only title changes may wait. Startup expiry relies on both recency and split membership.
        if (immediate) writeNow() else disk.execute(::writeNow)
    }

    /**
     * Writes the list if a change still waits for it. Also called as the app
     * leaves the screen, where the process may end at any time.
     */
    fun writeNow() {
        synchronized(diskLock) {
            val stored = unwritten.getAndSet(null) ?: return
            dir.mkdirs()
            val temp = File(dir, "$FILE_NAME.tmp")
            // A full disk must not take the app down: the list in memory still
            // holds and the next write tries again.
            val written = runCatching {
                temp.writeText(encode(persisted(stored.pages), stored.splits, stored.groups))
                temp.moveOver(File(dir, FILE_NAME))
            }.getOrDefault(false)
            if (!written) {
                temp.delete()
                // Retry on stop unless a more recent change is already pending.
                unwritten.compareAndSet(null, stored)
            }
        }
    }

    private fun read(): StoredPages {
        val file = File(dir, FILE_NAME)
        if (!file.exists()) return StoredPages(emptyList(), emptyList())
        // A damaged file loses the list, not the app.
        return runCatching { decodeStored(file.readText()) }.getOrDefault(StoredPages(emptyList(), emptyList()))
    }

    /** What the store cannot know about a page that is being left. */
    data class PageExit(val failed: Boolean, val browsedAway: Boolean)

    companion object {
        private const val FILE_NAME = "pages.json"

        @Volatile private var shared: OpenPagesStore? = null

        fun shared(context: Context): OpenPagesStore =
            shared ?: synchronized(this) {
                shared ?: OpenPagesStore(
                    File(context.applicationContext.noBackupFilesDir, "open_pages"),
                    disk = Executors.newSingleThreadExecutor { Thread(it, "open-pages") },
                )
                    .also {
                        it.setSortOrder(BrowserSettings.getTabSortOrder(context))
                        shared = it
                    }
            }

        /**
         * The page of a link another app handed over, while it is no tab: see
         * `LinkSheet`. On disk too, so a page the app was ended with can still
         * go to the archive at the next start.
         */
        fun linkSheet(context: Context): OpenPagesStore = OpenPagesStore(
            File(context.applicationContext.noBackupFilesDir, "link_sheet"),
            disk = Executors.newSingleThreadExecutor { Thread(it, "link-sheet") },
        )

        /** Another order was chosen in Settings: the open tabs follow at once. */
        fun sortOrderChanged(order: TabSortOrder) {
            shared?.setSortOrder(order)
        }

        internal fun encode(
            pages: List<OpenPage>,
            splits: List<OpenSplit> = emptyList(),
            groups: List<OpenTabGroup> = emptyList(),
        ): String {
            val array = JSONArray()
            for (page in pages) {
                val item = JSONObject()
                    .put("id", page.id)
                    .put("url", page.url)
                    .put("title", page.title)
                    .put("keptAt", page.keptAt)
                    .put("lastUsedAt", page.lastUsedAt)
                    .put("createdAt", page.createdAt)
                    .put("privateProfile", page.privateProfile)
                // Absent for a page that never had one of its own: it starts
                // at the reader's Settings level when it comes back.
                page.zoom?.let { item.put("zoom", it) }
                // Same for the page's own desktop choice: absent means the
                // reader's Settings default starts it.
                page.desktop?.let { item.put("desktop", it) }
                if (page.staysOpen) item.put("staysOpen", true)
                // Absent for a tab on its own.
                groups.firstOrNull { it.id == page.groupId }?.let {
                    item.put("groupID", it.id)
                    item.put("groupName", it.name)
                    item.put("groupColor", it.color)
                }
                // The split both pages belong to, and which side this one is.
                // Absent for a normal page or one whose split is gone.
                val split = splits.firstOrNull { it.firstId == page.id || it.secondId == page.id }
                if (split != null) {
                    item.put("splitID", split.id)
                    item.put("splitPart", if (split.firstId == page.id) SplitPane.FIRST.part else SplitPane.SECOND.part)
                    item.put("splitRatio", split.ratio.toDouble())
                }
                array.put(item)
            }
            return array.toString()
        }

        /** What a restart brings back: pages that stay, and only with an address to open. */
        internal fun persisted(pages: List<OpenPage>): List<OpenPage> =
            pages.filter { it.isKept && it.url.isNotEmpty() }

        internal fun decode(raw: String): List<OpenPage> = decodeStored(raw).pages

        internal fun decodeStored(raw: String): StoredPages {
            val array = JSONArray(raw)
            // A page without an address is only a new tab: it is never put
            // back, however it reached the file.
            val groups = LinkedHashMap<String, OpenTabGroup>()
            val decoded = (0 until array.length()).mapNotNull { index ->
                val item = array.getJSONObject(index)
                val url = item.getString("url")
                if (url.isEmpty()) return@mapNotNull null
                val groupId = item.optString("groupID").ifEmpty { null }
                if (groupId != null) {
                    groups.getOrPut(groupId) {
                        OpenTabGroup(groupId, item.optString("groupName").ifEmpty { OpenTabGroup.NEW_NAME },
                            item.optString("groupColor").ifBlank { null })
                    }
                }
                val page = OpenPage(
                    id = item.getString("id"),
                    url = url,
                    title = item.optString("title"),
                    keptAt = item.getLong("keptAt"),
                    lastUsedAt = item.getLong("lastUsedAt"),
                    // Written before pages kept it: the first save came right after.
                    createdAt = item.optLong("createdAt", item.getLong("keptAt")),
                    privateProfile = item.optString("privateProfile").ifEmpty {
                        // Written before each private page had a profile of its own.
                        if (item.optBoolean("isPrivate")) "private-" + item.getString("id") else null
                    },
                    // Written before pages kept a zoom of their own: there is
                    // none to restore, so the reader's setting starts it.
                    zoom = if (item.has("zoom") && !item.isNull("zoom")) {
                        item.optDouble("zoom").takeIf { !it.isNaN() }?.toFloat()
                    } else {
                        null
                    },
                    // Written before pages kept a desktop choice of their own:
                    // there is none to restore, so the reader's setting starts it.
                    desktop = if (item.has("desktop") && !item.isNull("desktop")) {
                        item.optBoolean("desktop")
                    } else {
                        null
                    },
                    staysOpen = item.optBoolean("staysOpen"),
                    groupId = groupId,
                )
                DecodedPage(
                    page = page,
                    splitId = if (item.has("splitID") && !item.isNull("splitID")) {
                        item.optString("splitID").ifEmpty { null }
                    } else {
                        null
                    },
                    splitPart = if (item.has("splitPart") && !item.isNull("splitPart")) {
                        item.optInt("splitPart", -1)
                    } else {
                        null
                    },
                    splitRatio = if (item.has("splitRatio") && !item.isNull("splitRatio")) {
                        item.optDouble("splitRatio").takeIf { !it.isNaN() }?.toFloat()
                    } else {
                        null
                    },
                )
            }
            val pages = decoded.map { it.page }
            // Splits are only rebuilt when both halves survived, in the order
            // their first page appears in the file.
            val order = ArrayList<String>()
            val halves = HashMap<String, HashMap<Int, String>>()
            val ratios = HashMap<String, Float>()
            for (item in decoded) {
                val splitId = item.splitId ?: continue
                val part = SplitPane.fromPart(item.splitPart) ?: continue
                if (splitId !in halves) {
                    order.add(splitId)
                    halves[splitId] = HashMap()
                }
                halves[splitId]!![part.part] = item.page.id
                item.splitRatio?.let { ratios[splitId] = it }
            }
            val splits = order.mapNotNull { splitId ->
                val first = halves[splitId]?.get(SplitPane.FIRST.part) ?: return@mapNotNull null
                val second = halves[splitId]?.get(SplitPane.SECOND.part) ?: return@mapNotNull null
                if (first == second) return@mapNotNull null
                OpenSplit(
                    id = splitId,
                    firstId = first,
                    secondId = second,
                    ratio = OpenSplit.clampRatio(ratios[splitId] ?: OpenSplit.DEFAULT_RATIO),
                )
            }
            return StoredPages(pages, splits, groups.values.toList())
        }
    }
}
