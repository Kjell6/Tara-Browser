package de.kjell.zencompanion.sync.ardia

import de.kjell.zencompanion.sync.BookmarkNode
import de.kjell.zencompanion.sync.BookmarkNodeKind
import de.kjell.zencompanion.sync.ZenSpaces
import java.text.Collator
import java.util.Date

/**
 * Reads an Ardia replica as what the app shows: profiles as spaces, their
 * bookmarks, history and devices (`shared/contract/ardia/SPEC.md` §5 to §9).
 * Port of `ArdiaView.swift`.
 */
class ArdiaView(val replica: ArdiaReplica) {
    private val app: ArdiaScope get() = replica.scopes[ArdiaReplica.APP] ?: ArdiaScope()

    fun scope(profile: String): ArdiaScope = replica.scopes[ArdiaReplica.scopeOfProfile(profile)] ?: ArdiaScope()

    // MARK: Profiles

    data class Profile(val id: String, val name: String, val icon: String?, val isDefault: Boolean)

    /** The profiles in the order the desktop last had them. */
    val profiles: List<Profile> by lazy {
        val live = app.live("prof:").filterValues { it.isObject }
        val ids = live.keys.sorted()
        val main = ids.firstOrNull { live[it].field("d").bool == true } ?: ids.firstOrNull()
        val order = spaceOrder()
        ids.map { id ->
            Profile(id, live[id].field("n").text ?: "Profile", icon(live[id].field("i")), id == main)
        }.sortedWith(
            compareBy<Profile> { profile -> order.indexOf(profile.id).let { if (it < 0) order.size else it } }
                .thenByDescending { it.isDefault }
                .thenComparing({ it.name }, NAMES)
                .thenBy { it.id },
        )
    }

    /** The order the newest device record of another device lists. */
    private fun spaceOrder(): List<String> =
        app.live("dev:").filterKeys { it != replica.device }.mapNotNull { (id, value) ->
            val order = value.field("o").list?.mapNotNull { it.string }?.takeIf { it.isNotEmpty() }
            val stamp = app.records["dev:$id"]?.stamp
            if (order == null || stamp == null) null else Triple(stamp, id, order)
        }.maxWithOrNull(compareBy<Triple<String, String, List<String>>> { it.first }.thenByDescending { it.second })?.third
            .orEmpty()

    /**
     * The profile whose bookmarks and history [id] uses. Profiles can share
     * them; a circle settles on its first member by id.
     */
    fun dataOwner(id: String): String {
        val path = mutableListOf(id)
        while (true) {
            val owner = app.value("share:${path.last()}").field("o").string ?: break
            if (owner == path.last() || app.value("prof:$owner") == null) break
            val loop = path.indexOf(owner)
            if (loop >= 0) return path.drop(loop).min()
            path += owner
        }
        return path.last()
    }

    // MARK: Spaces

    fun snapshot(nowMillis: Long): ZenSpaces.ZenSnapshot {
        val essentials = mutableMapOf<String, List<ZenSpaces.ZenTab>>()
        var capability = ZenSpaces.NormalTabsCapability.DISABLED
        val spaces = profiles.map { profile ->
            val scope = scope(profile.id)
            val pinned = ArdiaSidebar.pinned(scope)
            essentials[profile.id] = pinned.tiles.mapNotNull { pinnedTab(it, pinned.tabs[it]) }
            var tabs = emptyList<ZenSpaces.ZenItem>()
            val takesNormalTabs = syncsOpenTabs(profile.id)
            if (takesNormalTabs) {
                capability = ZenSpaces.NormalTabsCapability.ENABLED
                val open = ArdiaSidebar.open(scope)
                tabs = items(open.nodes, open, ::openTab)
            }
            ZenSpaces.ZenSpace(
                id = profile.id,
                name = profile.name,
                icon = profile.icon,
                containerGuid = profile.id,
                theme = theme(profile.id),
                pinned = items(pinned.nodes, pinned, ::pinnedTab),
                tabs = tabs,
                takesNormalTabs = takesNormalTabs,
            )
        }
        return ZenSpaces.ZenSnapshot(
            spaces = spaces,
            essentials = essentials,
            fetchedAtMillis = nowMillis,
            separateEssentialsPref = true,
            normalTabsCapability = capability,
        )
    }

    /**
     * Whether a profile syncs its open tabs: the profile's switch, unless a
     * newer marker says the desktop took its open tabs back.
     */
    fun syncsOpenTabs(id: String): Boolean {
        val flag = app.records["ptab:$id"] ?: return false
        if (flag.value.field("on").bool != true) return false
        val marker = scope(id).records["otab:on"]
        if (marker == null || marker.value.field("on").bool != false) return true
        return flag.stamp >= marker.stamp
    }

    private fun items(
        nodes: List<ArdiaSidebar.Node>,
        sidebar: ArdiaSidebar,
        tab: (String, ArdiaValue) -> ZenSpaces.ZenTab?,
    ): List<ZenSpaces.ZenItem> = nodes.mapNotNull { node ->
        when (node) {
            is ArdiaSidebar.Node.Tab -> tab(node.key, sidebar.tabs[node.key])?.let { ZenSpaces.ZenItem.Tab(it) }
            is ArdiaSidebar.Node.Group -> ZenSpaces.ZenItem.Folder(folder(node, sidebar, tab))
        }
    }

    /** `ZenFolder` lists its tabs before its subfolders. */
    private fun folder(
        node: ArdiaSidebar.Node.Group,
        sidebar: ArdiaSidebar,
        tab: (String, ArdiaValue) -> ZenSpaces.ZenTab?,
    ): ZenSpaces.ZenFolder = ZenSpaces.ZenFolder(
        id = node.key,
        name = sidebar.groups[node.key].field("n").text ?: "Folder",
        icon = icon(sidebar.groups[node.key].field("i")),
        tabs = node.children.filterIsInstance<ArdiaSidebar.Node.Tab>().mapNotNull { tab(it.key, sidebar.tabs[it.key]) },
        subfolders = node.children.filterIsInstance<ArdiaSidebar.Node.Group>()
            .map { folder(it, sidebar, tab) }.takeIf { it.isNotEmpty() },
    )

    private fun pinnedTab(key: String, value: ArdiaValue): ZenSpaces.ZenTab? {
        val url = value.field("u").string?.takeIf(ArdiaSidebar::isWeb) ?: return null
        val icon = icon(value.field("i"))
        return ZenSpaces.ZenTab(
            id = key,
            url = url,
            title = value.field("ti").string ?: "",
            icon = icon,
            hasStaticIcon = icon != null,
            staticLabel = value.field("t").text,
        )
    }

    private fun openTab(key: String, value: ArdiaValue): ZenSpaces.ZenTab? {
        val url = value.field("u").string ?: return null
        return ZenSpaces.ZenTab(id = key, url = url, title = value.field("t").string ?: "")
    }

    /**
     * A profile's own colours. Its light look stands for both, as a Zen theme
     * does; a profile fixed to Dark shows its dark one.
     */
    private fun theme(id: String): ZenSpaces.ZenSpaceTheme? {
        val record = app.value("pth:$id")
        if (record.field("preset").bool == true) return null
        val theme = if (record == null) app.value("prof:$id").field("th") else record.field("t")
        if (!theme.isObject) return null
        val dark = theme.field("dark").takeIf { theme.field("mode").string == "dark" && colors(it).isNotEmpty() }
        val look = dark ?: theme
        val colors = colors(look).ifEmpty { return null }
        return ZenSpaces.ZenSpaceTheme(
            type = "gradient",
            dots = colors.map { ZenSpaces.ZenThemeDot(color = it) },
            opacity = (look.field("intensity").number ?: 0.6).coerceIn(0.0, 1.0),
            texture = (look.field("grain").number ?: 0.0).coerceIn(0.0, 1.0),
            lightness = null,
        )
    }

    private fun colors(look: ArdiaValue): List<ZenSpaces.ZenColorValue> =
        look.field("stops").list.orEmpty().take(16).mapNotNull { stop ->
            val color = stop.field("color")
            val parts = listOf("r", "g", "b").mapNotNull { color.field(it).number }
            if (parts.size == 3 && parts.all { Math.abs(it) < 4 }) ZenSpaces.ZenColorValue(parts[0], parts[1], parts[2]) else null
        }.take(3)

    // MARK: Bookmarks

    /** [key] is `bar`, `other`, or a record key. */
    data class BookmarkPlace(val owner: String, val key: String)

    /** The profiles that hold bookmarks and history, the main one first. */
    val dataOwners: List<Profile> by lazy {
        val main = profiles.firstOrNull { it.isDefault }?.let { dataOwner(it.id) }
        val owners = profiles.map { dataOwner(it.id) }.toSet()
        profiles.filter { it.id == main } + profiles.filter { it.id in owners && it.id != main }
    }

    /**
     * Bookmark ids are the record keys. Those of a profile that keeps its own
     * bookmarks beside the main ones carry the profile in front.
     */
    fun bookmarks(): List<BookmarkNode> {
        val main = dataOwners.firstOrNull() ?: return emptyList()
        val others = dataOwners.drop(1).mapNotNull { owner ->
            val roots = bookmarkRoots(owner.id, "${owner.id}/")
            if (roots.all { it.children.isEmpty() }) return@mapNotNull null
            BookmarkNode(
                id = "${owner.id}/",
                kind = BookmarkNodeKind.FOLDER,
                title = owner.name,
                children = roots,
                isRoot = true,
                isSynthetic = true,
            )
        }
        return bookmarkRoots(main.id, null) + others
    }

    fun bookmarkPlace(id: String): BookmarkPlace? {
        val main = dataOwners.firstOrNull() ?: return null
        dataOwners.drop(1).firstOrNull { id.startsWith("${it.id}/") }?.let {
            return BookmarkPlace(it.id, id.substring(it.id.length + 1))
        }
        return BookmarkPlace(
            main.id,
            when (id) {
                "toolbar", "mobile" -> "bar"
                "unfiled", "menu" -> "other"
                else -> id
            },
        )
    }

    private fun bookmarkRoots(owner: String, prefix: String?): List<BookmarkNode> {
        val folder = ArdiaBookmarks(scope(owner))
        fun nodes(parent: String, depth: Int): List<BookmarkNode> {
            if (depth >= 100) return emptyList()
            return folder.children(parent).map { key ->
                val value = folder.values[key]
                val isFolder = value.field("k").string == "f"
                BookmarkNode(
                    id = prefix.orEmpty() + key,
                    kind = if (isFolder) BookmarkNodeKind.FOLDER else BookmarkNodeKind.BOOKMARK,
                    title = value.field("t").string ?: "",
                    url = if (isFolder) null else value.field("u").string ?: "",
                    children = if (isFolder) nodes(key, depth + 1) else emptyList(),
                )
            }
        }
        fun root(key: String, id: String, title: String) = BookmarkNode(
            id = prefix?.let { it + key } ?: id,
            kind = BookmarkNodeKind.FOLDER,
            title = title,
            children = nodes(key, 0),
            isRoot = true,
        )
        return listOf(root("bar", "toolbar", "Bookmarks Bar"), root("other", "unfiled", "Other Bookmarks"))
    }

    // MARK: History

    data class Page(val url: String, val title: String, val lastVisit: Date)

    fun history(limit: Int): List<Page> {
        val newest = mutableMapOf<String, Pair<String, Double>>()
        for (owner in dataOwners) {
            for ((url, value) in scope(owner.id).live("h:")) {
                val at = value.field("at").number ?: 0.0
                if (ArdiaSidebar.isWeb(url) && at > (newest[url]?.second ?: 0.0)) {
                    newest[url] = (value.field("t").string ?: "") to at
                }
            }
        }
        return newest.entries.sortedWith(compareByDescending<Map.Entry<String, Pair<String, Double>>> { it.value.second }.thenBy { it.key })
            .take(limit)
            .map { Page(it.key, it.value.first, Date(it.value.second.toLong())) }
    }

    // MARK: Devices

    /** [profile] is the one a tab for this device goes through. */
    data class Device(val id: String, val name: String, val isPhone: Boolean, val profile: String)

    /** Devices that take tabs, the most recently seen first. */
    fun sendTargets(): List<Device> {
        val profiles = profiles.sortedByDescending { it.isDefault }
        return app.live("dev:").mapNotNull { (id, value) ->
            if (id == replica.device || value.field("f").list?.contains("send") != true) return@mapNotNull null
            val profile = profiles.firstOrNull { id in scope(it.id).seen } ?: return@mapNotNull null
            Device(
                id = id,
                name = value.field("n").text ?: "Unknown Device",
                isPhone = value.field("k").string == "phone",
                profile = profile.id,
            ) to (scope(profile.id).seen[id] ?: 0.0)
        }.sortedWith(compareByDescending<Pair<Device, Double>> { it.second }.thenBy { it.first.id }).map { it.first }
    }

    data class Arrival(
        val profile: String,
        val key: String,
        val url: String,
        val title: String,
        val from: String?,
        val at: Double,
    )

    /** Tabs other devices sent to this one, oldest first. */
    fun arrivals(): List<Arrival> = profiles.flatMap { profile ->
        scope(profile.id).live("send:").mapNotNull { (id, value) ->
            val from = value.field("from").string
            if (value.field("to").string != replica.device || from == null || from == replica.device) return@mapNotNull null
            Arrival(
                profile = profile.id,
                key = "send:$id",
                url = value.field("u").string ?: "",
                title = value.field("t").string ?: "",
                from = app.value("dev:$from").field("n").text,
                at = value.field("at").number ?: 0.0,
            )
        }
    }.sortedWith(compareBy({ it.at }, { it.key }))

    companion object {
        /**
         * An emoji, or `symbol:` and the name of an SF Symbol. The symbols that
         * stand for "none" are none.
         */
        fun icon(value: ArdiaValue): String? =
            value.text?.takeIf { it != "symbol:ardia:no-icon" && it != "symbol:square.stack.fill" }

        /** As people read names: case aside, and "Profile 2" before "Profile 10". */
        private val NAMES = Comparator<String> { a, b ->
            val collator = Collator.getInstance()
            val parts = Regex("\\d+|\\D+")
            val left = parts.findAll(a).map { it.value }.toList()
            val right = parts.findAll(b).map { it.value }.toList()
            for ((one, other) in left.zip(right)) {
                val numbers = one.toBigIntegerOrNull() to other.toBigIntegerOrNull()
                val order = if (numbers.first != null && numbers.second != null) {
                    numbers.first!!.compareTo(numbers.second!!)
                } else {
                    collator.compare(one, other)
                }
                if (order != 0) return@Comparator order
            }
            left.size - right.size
        }
    }
}

/** One owner's bookmark records and who sits in which folder. */
class ArdiaBookmarks(scope: ArdiaScope) {
    val values: Map<String, ArdiaValue> = scope.live("bm:").filter { (key, value) ->
        key != "bar" && key != "other" && value.field("k").string in listOf("u", "f")
    }
    private val childrenByParent: Map<String, List<String>>

    init {
        val parents = values.mapValues { (_, value) ->
            val parent = value.field("p").string ?: "other"
            val known = parent == "bar" || parent == "other" || values[parent].field("k").string == "f"
            if (known) parent else "other"
        }.toMutableMap()
        // Two devices can move two folders into each other: the first of the
        // circle, by key, falls back to Other Bookmarks.
        val rooted = mutableSetOf<String>()
        for (key in values.keys.sorted()) {
            val path = mutableListOf<String>()
            var at = key
            var looped = false
            while (at !in rooted) {
                val parent = parents[at] ?: break
                if (at in path) {
                    looped = true
                    break
                }
                path += at
                at = parent
            }
            if (looped) {
                parents[key] = "other"
                rooted += key
            } else {
                rooted += path
            }
        }
        childrenByParent = parents.entries.groupBy({ it.value }, { it.key })
    }

    /** The keys inside a folder, in order. */
    fun children(parent: String): List<String> = childrenByParent[parent].orEmpty()
        .map { ArdiaSidebar.Entry(it, values[it].field("pos").string ?: "") }
        .sortedWith(ArdiaSidebar.IN_ORDER)
        .map { it.key }

    /** [key] and everything below it. */
    fun subtree(key: String): List<String> {
        val out = linkedSetOf<String>()
        val stack = ArrayDeque(listOf(key))
        while (stack.isNotEmpty()) {
            val at = stack.removeLast()
            if (out.add(at)) stack += childrenByParent[at].orEmpty()
        }
        return out.toList()
    }
}
