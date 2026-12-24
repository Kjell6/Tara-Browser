package de.kjell.zencompanion.sync.ardia

/**
 * One profile's sidebar as its records describe it: which tab sits in which
 * group, and in what order (`shared/contract/ardia/SPEC.md` §6). The same
 * reading serves the pinned tabs and the open tabs, and it is what an edit
 * plans its positions against. Port of `ArdiaSidebar.swift`.
 */
class ArdiaSidebar private constructor(
    /** The tabs by key. */
    val tabs: Map<String, ArdiaValue>,
    groups: Map<String, ArdiaValue>,
    parentOf: (String) -> String?,
) {
    data class Entry(val key: String, val position: String)

    sealed interface Node {
        data class Tab(val key: String) : Node
        data class Group(val key: String, val children: List<Node>) : Node
    }

    /** The groups' own records by key. */
    val groups: MutableMap<String, ArdiaValue> = groups.toMutableMap()

    /** A nested group's parent. */
    val parents: Map<String, String>

    /** The innermost group of a tab. */
    val groupOf: MutableMap<String, String>

    /** Pinned tabs that show as tiles above the list, in order. */
    var tiles: List<String> = emptyList()
        private set

    /** Rows and groups below the tiles, in the order Ardia shows them. */
    var nodes: List<Node> = emptyList()
        private set

    init {
        val parents = mutableMapOf<String, String>()
        for (id in groups.keys) parentOf(id)?.let { if (it != id && it in groups) parents[id] = it }
        // Two devices can nest two groups into each other: the first of the
        // circle, by key, becomes a group of its own again.
        for (start in groups.keys.sorted()) {
            val path = mutableListOf<String>()
            var at: String? = start
            while (at != null) {
                val loop = path.indexOf(at)
                if (loop >= 0) {
                    parents.remove(path.drop(loop).min())
                    break
                }
                path += at
                at = parents[at]
            }
        }
        this.parents = parents
        groupOf = mutableMapOf()
        for ((key, value) in tabs) value.field("g").string?.let { if (it in groups) groupOf[key] = it }
    }

    /**
     * A group follows the row its order record names; one without a record, or
     * whose row is gone, comes after the last row. With no order record at
     * all, positions alone decide.
     */
    private fun pinnedNodes(rows: List<String>, order: Map<String, ArdiaValue>): List<Node> {
        val blocks = rootGroups.mapNotNull { root ->
            children(root).takeIf { it.isNotEmpty() }?.let { root to Node.Group(root, it) }
        }
        if (blocks.none { it.first in order }) {
            val all = rows.map { Entry(it, positionOfTab(it)) to Node.Tab(it) } +
                blocks.map { Entry(it.first, positionOfGroup(it.first)) to it.second }
            return all.sortedWith { a, b -> IN_ORDER.compare(a.first, b.first) }.map { it.second }
        }
        val first = mutableListOf<Node>()
        val after = mutableMapOf<String, MutableList<Node>>()
        val last = mutableListOf<Node>()
        for ((root, block) in blocks) {
            val anchor = order[root]
            val row = anchor.field("a").string
            when {
                anchor == null -> last += block
                row == null -> first += block
                row in rows -> after.getOrPut(row) { mutableListOf() } += block
                else -> last += block
            }
        }
        return first + rows.flatMap { listOf(Node.Tab(it)) + after[it].orEmpty() } + last
    }

    /** The groups around and including [group], outermost first. */
    fun chain(group: String): List<String> = generateSequence(group) { parents[it] }.toList().asReversed()

    /** Standalone pinned tabs and outermost groups share one row of positions. */
    fun positionOfTab(key: String): String = position(tabs[key], key)
    fun positionOfGroup(key: String): String = position(groups[key], key)

    private fun position(value: ArdiaValue, key: String): String = value.field("pos").string ?: "\uffff$key"

    fun ordered(keys: Collection<String>): List<Entry> = keys.map { Entry(it, positionOfTab(it)) }.sortedWith(IN_ORDER)

    val rootGroups: List<String>
        get() = groups.keys.filter { it !in parents }.map { Entry(it, positionOfGroup(it)) }.sortedWith(IN_ORDER).map { it.key }

    /** Every tab inside an outermost group, nested ones included, in order. */
    fun members(root: String): List<Entry> = ordered(tabs.keys.filter { key -> groupOf[key]?.let { chain(it)[0] } == root })

    private fun children(root: String): List<Node> {
        val branches = mutableMapOf(root to mutableListOf<Pair<Boolean, String>>())
        for (member in members(root)) {
            val group = groupOf[member.key] ?: continue
            chain(group).zipWithNext { parent, id ->
                if (id !in branches) {
                    branches[id] = mutableListOf()
                    branches[parent]?.add(false to id)
                }
            }
            branches[group]?.add(true to member.key)
        }
        fun build(id: String): List<Node> = branches[id].orEmpty().map { (isTab, key) ->
            if (isTab) Node.Tab(key) else Node.Group(key, build(key))
        }
        return build(root)
    }

    companion object {
        val IN_ORDER: Comparator<Entry> = compareBy({ it.position }, { it.key })

        fun pinned(scope: ArdiaScope): ArdiaSidebar {
            val top = scope.live("pin:g:").filterValues { it.isObject }
            val nested = scope.live("pinn:g:").filterValues { it.isObject }
            val sidebar = ArdiaSidebar(
                tabs = scope.live("pin:t:").filterValues { it.isObject },
                groups = nested + top,
                parentOf = { nested[it].field("p").string },
            )
            // Where both records exist, the nested one describes a nested
            // group. Only the other one has a position.
            for ((id, value) in nested) {
                val look = if (id in sidebar.parents) value else sidebar.groups[id]
                sidebar.groups[id] = look.setting("pos", top[id].field("pos"))
            }
            for ((key, value) in scope.live("pinn:t:")) {
                val outer = sidebar.groupOf[key] ?: continue
                val inner = value.field("g").string?.takeIf { it in sidebar.groups } ?: continue
                if (sidebar.chain(inner)[0] == sidebar.chain(outer)[0]) sidebar.groupOf[key] = inner
            }
            val rows = scope.live("pinrow:").filterValues { it.number == 1.0 }.keys
            val standalone = sidebar.ordered(sidebar.tabs.keys.filter { it !in sidebar.groupOf }).map { it.key }
            sidebar.tiles = standalone.filter { it !in rows }
            sidebar.nodes = sidebar.pinnedNodes(standalone.filter { it in rows }, scope.live("pord:g:"))
            return sidebar
        }

        fun open(scope: ArdiaScope): ArdiaSidebar {
            val groups = scope.live("otab:g:").filterValues { it.isObject }
            val pinned = scope.live("pin:t:")
            val sidebar = ArdiaSidebar(
                // Pinning a tab writes its pin before the open tab goes.
                tabs = scope.live("otab:t:").filter { (key, value) ->
                    key !in pinned && isWeb(value.field("u").string) && value.field("pos").text != null
                },
                groups = groups,
                parentOf = { groups[it].field("p").string },
            )
            // A group stands where its first tab stands.
            val placed = mutableSetOf<String>()
            sidebar.nodes = sidebar.ordered(sidebar.tabs.keys).mapNotNull { entry ->
                val root = sidebar.groupOf[entry.key]?.let { sidebar.chain(it)[0] }
                when {
                    root == null -> Node.Tab(entry.key)
                    placed.add(root) -> Node.Group(root, sidebar.children(root))
                    else -> null
                }
            }
            return sidebar
        }

        fun isWeb(url: String?): Boolean =
            url != null && (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))
    }
}
