package de.kjell.zencompanion.sync.ardia

import de.kjell.zencompanion.sync.TabsToSave
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

sealed class ArdiaEditException : Exception() {
    /** The profile, tab, folder or bookmark is not there (any more). */
    class NotFound : ArdiaEditException()

    /** A folder into itself, or a root. */
    class NotMovable : ArdiaEditException()

    /** Another address sits behind this bookmark now. */
    class Changed : ArdiaEditException()

    /** Ardia names an open tab after its page; only pinned tabs have a name. */
    class OpenTabHasNoName : ArdiaEditException()
}

/**
 * The app's edits as Ardia records (`shared/contract/ardia/SPEC.md` §10).
 * Every edit first reads what is there, so fields it doesn't touch, and fields
 * this app doesn't know, stay. It changes [replica] in place; a caller that
 * must be able to back out hands in a copy. Port of `ArdiaEdits.swift`.
 */
class ArdiaEditor(val replica: ArdiaReplica, private val now: Double) {
    private val view: ArdiaView get() = ArdiaView(replica)

    private fun scope(profile: String): ArdiaScope = view.scope(profile)

    private fun put(value: ArdiaValue, key: String, profile: String) {
        if (scope(profile).value(key) != value) replica.put(value, key, ArdiaReplica.scopeOfProfile(profile), now)
    }

    private fun remove(keys: List<String>, profile: String) {
        for (key in keys) replica.remove(key, ArdiaReplica.scopeOfProfile(profile), now)
    }

    // MARK: Tabs

    /**
     * Adds a tab. A normal one needs the profile to sync its open tabs, or it
     * becomes a pinned one. Returns whether it is a normal tab.
     */
    fun addTab(key: String, url: String, title: String, profile: String, folder: String?, normal: Boolean): Boolean {
        if (view.profiles.none { it.id == profile }) throw ArdiaEditException.NotFound()
        if (normal && view.syncsOpenTabs(profile)) {
            putOpenTabs(listOf(Triple(key, url, title)), group = null, profile)
            return true
        }
        place(
            mapOf("g" to null, "u" to url, "t" to null, "i" to null, "ti" to title, "pos" to null),
            key, folder, profile,
        )
        return false
    }

    /** Writes open tabs (key, address, title) before all others, in their order. */
    private fun putOpenTabs(tabs: List<Triple<String, String, String>>, group: String?, profile: String) {
        val new = tabs.map { it.first }.toSet()
        val sidebar = ArdiaSidebar.open(scope(profile))
        val order = sidebar.ordered(sidebar.tabs.keys.filter { it !in new })
        val positions = ArdiaOrder.assignPositions(tabs.map { null } + order.map { it.position })
        tabs.zip(positions).forEach { (tab, position) ->
            val (key, url, title) = tab
            put(
                mapOf("u" to url, "t" to title, "pos" to position, "g" to group, "a" to Math.floor(now / 60_000) * 60_000),
                "otab:t:$key", profile,
            )
        }
        order.zip(positions.drop(tabs.size)).forEach { (entry, position) ->
            if (entry.position != position) {
                put(sidebar.tabs[entry.key].setting("pos", position), "otab:t:${entry.key}", profile)
            }
        }
    }

    /**
     * Saves a tab group as a new folder after all others, or before all open
     * tabs when it is a normal one; or tabs without a new folder. Ardia keeps
     * splits on the computer they were made on, so a Split View becomes tabs
     * side by side in the list. What an earlier try wrote stays where it is.
     * Returns whether the tabs are normal ones.
     */
    fun saveTabs(save: TabsToSave, profile: String, folder: String?, normal: Boolean): Boolean {
        if (view.profiles.none { it.id == profile }) throw ArdiaEditException.NotFound()
        val tabs = save.tabs.map { Triple(key(it.id, "tab-"), it.url, it.title) }
        val group = save.folder?.let { key(it.id, "g-") }
        val name = save.folder?.name.orEmpty()
        if (normal && view.syncsOpenTabs(profile)) {
            if (group != null) {
                val look = scope(profile).value("otab:g:$group") ?: mapOf("i" to null, "c" to null, "p" to null)
                put(look.setting("n", name), "otab:g:$group", profile)
            }
            putOpenTabs(tabs.filter { scope(profile).value("otab:t:${it.first}") == null }, group, profile)
            return true
        }
        if (group != null) {
            val look = scope(profile).value("pin:g:$group")
                ?: mapOf("i" to null, "c" to null, "pos" to rootPosition(group, afterGroups = true, profile))
            put(look.setting("n", name), "pin:g:$group", profile)
        }
        for ((key, url, title) in tabs) {
            if (scope(profile).value("pin:t:$key") != null) continue
            addTab(key, url, title, profile, group ?: folder, normal = false)
        }
        return false
    }

    private fun key(id: String, prefix: String): String = prefix + id.replace("-", "")

    /**
     * A place at the end of the rows, or after every folder. Tiles and rows
     * come before the folders in the shared row of positions; a neighbour is
     * renumbered only where there is no room.
     */
    private fun rootPosition(key: String, afterGroups: Boolean, profile: String): String {
        val sidebar = ArdiaSidebar.pinned(scope(profile))
        val tabs = sidebar.ordered(sidebar.tabs.keys.filter { it !in sidebar.groupOf && it != key })
        val groups = sidebar.rootGroups.filter { it != key }
        val slot = if (afterGroups) tabs.size + groups.size else tabs.size
        val existing = (tabs.map { it.position } + groups.map { sidebar.positionOfGroup(it) })
            .toMutableList<String?>().also { it.add(slot, null) }
        val positions = ArdiaOrder.assignPositions(existing).toMutableList()
        val position = positions.removeAt(slot)
        tabs.zip(positions).forEach { (entry, new) ->
            if (entry.position != new) {
                put(sidebar.tabs[entry.key].setting("pos", new), "pin:t:${entry.key}", profile)
            }
        }
        groups.zip(positions.drop(tabs.size)).forEach { (group, new) ->
            val record = scope(profile).value("pin:g:$group")
            if (record != null && sidebar.positionOfGroup(group) != new) {
                put(record.setting("pos", new), "pin:g:$group", profile)
            }
        }
        return position
    }

    /**
     * Writes a pinned tab as the last row of the space, or as the last tab of
     * a folder. A folder that is gone means the space.
     */
    private fun place(value: ArdiaValue, key: String, folder: String?, profile: String) {
        val sidebar = ArdiaSidebar.pinned(scope(profile))
        if (folder == null || folder !in sidebar.groups) {
            val position = rootPosition(key, afterGroups = false, profile)
            put(value.setting("g", null).setting("pos", position), "pin:t:$key", profile)
            put(1.0, "pinrow:$key", profile)
            remove(listOf("pinn:t:$key", "tilefold:$key", "pgh:$key"), profile)
            return
        }
        val root = sidebar.chain(folder)[0]
        val members = sidebar.members(root).filter { it.key != key }
        // After the folder's last tab, so the tabs of a nested folder stay
        // together in the outer one's list.
        val last = members.indexOfLast { member -> sidebar.groupOf[member.key]?.let { folder in sidebar.chain(it) } == true }
        val index = if (last >= 0) last + 1 else members.size
        val existing = members.mapTo(mutableListOf<String?>()) { it.position }.also { it.add(index, null) }
        val positions = ArdiaOrder.assignPositions(existing)
        members.forEachIndexed { offset, member ->
            val position = positions[if (offset < index) offset else offset + 1]
            if (member.position != position) {
                put(sidebar.tabs[member.key].setting("pos", position), "pin:t:${member.key}", profile)
            }
        }
        put(value.setting("g", root).setting("pos", positions[index]), "pin:t:$key", profile)
        if (folder == root) remove(listOf("pinn:t:$key"), profile) else put(mapOf("g" to folder), "pinn:t:$key", profile)
        remove(listOf("pinrow:$key", "tilefold:$key"), profile)
    }

    /** The profile that holds [key], and whether it is pinned there. */
    private fun find(key: String): Pair<String, Boolean>? {
        val profiles = view.profiles
        profiles.firstOrNull { scope(it.id).value("pin:t:$key") != null }?.let { return it.id to true }
        profiles.firstOrNull { scope(it.id).value("otab:t:$key") != null }?.let { return it.id to false }
        return null
    }

    /** Deletes a tab; one that is already gone is fine. */
    fun deleteTab(key: String) {
        val (profile, isPinned) = find(key) ?: return
        val keys = if (isPinned) listOf("pin:t:", "pinrow:", "pinn:t:", "tilefold:", "pgh:") else listOf("otab:t:")
        remove(keys.map { it + key }, profile)
    }

    /** Gives a pinned tab its own name; null shows the page's title again. */
    fun renameTab(key: String, label: String?) {
        val (profile, isPinned) = find(key) ?: throw ArdiaEditException.NotFound()
        if (!isPinned) throw ArdiaEditException.OpenTabHasNoName()
        put(scope(profile).value("pin:t:$key").setting("t", label), "pin:t:$key", profile)
    }

    /** Moves a pinned tab into a folder of its space, or out of one. */
    fun moveTab(key: String, folder: String?, profile: String) {
        val value = scope(profile).value("pin:t:$key") ?: throw ArdiaEditException.NotFound()
        val sidebar = ArdiaSidebar.pinned(scope(profile))
        if (folder != null && folder !in sidebar.groups) throw ArdiaEditException.NotFound()
        if (sidebar.groupOf[key] == folder && !(folder == null && key in sidebar.tiles)) return
        place(value, key, folder, profile)
    }

    /** Makes an open tab a pinned one. It keeps its key, so the desktop pins the very tab it has open. */
    fun pinTab(key: String, profile: String) {
        val open = scope(profile).value("otab:t:$key") ?: throw ArdiaEditException.NotFound()
        place(
            mapOf(
                "g" to null, "u" to (open.field("u") ?: ""), "t" to null, "i" to null,
                "ti" to (open.field("t") ?: ""), "pos" to null,
            ),
            key, null, profile,
        )
        remove(listOf("otab:t:$key"), profile)
    }

    // MARK: Bookmarks

    /** Adds a bookmark at the end of a folder. False when the address is already among that profile's bookmarks. */
    fun addBookmark(key: String, url: String, title: String, parent: String?): Boolean {
        val place = view.bookmarkPlace(parent?.takeIf { it.isNotEmpty() } ?: "toolbar") ?: throw ArdiaEditException.NotFound()
        val bookmarks = ArdiaBookmarks(scope(place.owner))
        requireFolder(place.key, bookmarks)
        if (bookmarks.values.values.any { it.field("k").string == "u" && sameAddress(it.field("u").string, url) }) return false
        insert(mapOf("k" to "u", "p" to place.key, "t" to title, "u" to url, "a" to now), key, { it.size }, place, bookmarks)
        return true
    }

    /**
     * Moves a bookmark or folder. [index] gives its place among the ids of the
     * destination's other children.
     */
    fun moveBookmark(id: String, parent: String, expectedUrl: String?, index: (List<String>) -> Int) {
        val from = view.bookmarkPlace(id) ?: throw ArdiaEditException.NotFound()
        val to = view.bookmarkPlace(parent) ?: throw ArdiaEditException.NotFound()
        val source = ArdiaBookmarks(scope(from.owner))
        val value = source.values[from.key] ?: throw ArdiaEditException.NotFound()
        if (expectedUrl != null && !sameAddress(value.field("u").string, expectedUrl)) throw ArdiaEditException.Changed()
        val target = if (from.owner == to.owner) source else ArdiaBookmarks(scope(to.owner))
        requireFolder(to.key, target)
        val subtree = source.subtree(from.key)
        if (from.owner == to.owner) {
            if (to.key in subtree) throw ArdiaEditException.NotMovable()
        } else {
            // Another profile keeps its bookmarks in its own scope: what sits
            // inside a folder goes with it.
            for (key in subtree.drop(1)) put(source.values[key], "bm:$key", to.owner)
        }
        val prefix = if (parent.startsWith("${to.owner}/")) "${to.owner}/" else ""
        insert(value, from.key, { siblings -> index(siblings.map { prefix + it }) }, to, target)
        if (from.owner != to.owner) remove(subtree.map { "bm:$it" }, from.owner)
    }

    private fun requireFolder(key: String, bookmarks: ArdiaBookmarks) {
        if (key != "bar" && key != "other" && bookmarks.values[key].field("k").string != "f") {
            throw ArdiaEditException.NotFound()
        }
    }

    private fun insert(
        value: ArdiaValue,
        key: String,
        index: (List<String>) -> Int,
        place: ArdiaView.BookmarkPlace,
        bookmarks: ArdiaBookmarks,
    ) {
        val siblings = bookmarks.children(place.key).filter { it != key }
        val slot = index(siblings).coerceIn(0, siblings.size)
        val existing = siblings.mapTo(mutableListOf()) { bookmarks.values[it].field("pos").string }.also { it.add(slot, null) }
        val positions = ArdiaOrder.assignPositions(existing)
        siblings.forEachIndexed { offset, sibling ->
            val position = positions[if (offset < slot) offset else offset + 1]
            val record = bookmarks.values[sibling]
            if (record.field("pos") != position) put(record.setting("pos", position), "bm:$sibling", place.owner)
        }
        put(value.setting("p", place.key).setting("pos", positions[slot]), "bm:$key", place.owner)
    }

    fun renameBookmark(id: String, title: String) {
        val place = view.bookmarkPlace(id) ?: throw ArdiaEditException.NotFound()
        val value = scope(place.owner).value("bm:${place.key}") ?: throw ArdiaEditException.NotFound()
        put(value.setting("t", title), "bm:${place.key}", place.owner)
    }

    /** Deletes a bookmark, or a folder with everything in it. False when it was already gone. */
    fun deleteBookmark(id: String, expectedUrl: String?): Boolean {
        val place = view.bookmarkPlace(id)
        if (place == null || place.key in listOf("bar", "other", "")) throw ArdiaEditException.NotMovable()
        val bookmarks = ArdiaBookmarks(scope(place.owner))
        val value = bookmarks.values[place.key] ?: return false
        if (expectedUrl != null && !sameAddress(value.field("u").string, expectedUrl)) throw ArdiaEditException.Changed()
        remove(bookmarks.subtree(place.key).map { "bm:$it" }, place.owner)
        return true
    }

    // MARK: This device and sent tabs

    /**
     * What the desktop needs to list this phone and send tabs to it: one record
     * in the app scope, renewed daily, and one in every profile.
     */
    fun announce(name: String) {
        val key = "dev:${replica.device}"
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(now.toLong()))
        val device = mapOf("n" to name, "k" to "phone", "f" to listOf("send"), "s" to day)
        if (replica.scopes[ArdiaReplica.APP]?.value(key) != device) replica.put(device, key, ArdiaReplica.APP, now)
        val tabs = mapOf("n" to name, "k" to "phone", "tabs" to emptyList<Any?>())
        for (profile in view.profiles) put(tabs, "tabs:${replica.device}", profile.id)
    }

    /** Takes this phone off the desktop's lists. */
    fun retire() {
        replica.remove("dev:${replica.device}", ArdiaReplica.APP, now)
        for (scope in replica.scopes.keys.toList()) {
            if (scope != ArdiaReplica.APP) replica.remove("tabs:${replica.device}", scope, now)
        }
    }

    fun send(url: String, title: String, device: String) {
        val target = view.sendTargets().firstOrNull { it.id == device } ?: throw ArdiaEditException.NotFound()
        put(
            mapOf("u" to url, "t" to title, "to" to device, "from" to replica.device, "at" to now),
            "send:${UUID.randomUUID()}", target.profile,
        )
    }

    /** Removes an arrival once this phone has taken it. */
    fun acknowledge(arrival: ArdiaView.Arrival) = remove(listOf(arrival.key), arrival.profile)

    /** Takes back this phone's sent tabs that were never opened. */
    fun expireSends() {
        for (profile in view.profiles) {
            for ((id, value) in scope(profile.id).live("send:")) {
                val isOld = now >= (value.field("at").number ?: 0.0) + SEND_LIFETIME
                if (value.field("from").string == replica.device && isOld) remove(listOf("send:$id"), profile.id)
            }
        }
    }

    companion object {
        /** Sent tabs nobody opened are taken back after this long. */
        const val SEND_LIFETIME = 7 * 86_400_000.0

        fun newTabKey(): String = "tab-" + UUID.randomUUID().toString().replace("-", "")

        /** The same address, a bare origin's trailing slash aside. */
        fun sameAddress(a: String?, b: String?): Boolean {
            if (a == null || b == null) return false
            fun key(url: String): String {
                if (!url.endsWith("/")) return url
                val isOrigin = runCatching { java.net.URI(url) }.getOrNull()
                    ?.let { it.host != null && it.path == "/" && it.rawQuery == null && it.rawFragment == null } == true
                return if (isOrigin) url.dropLast(1) else url
            }
            return a == b || key(a) == key(b)
        }
    }
}
