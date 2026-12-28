package de.kjell.zencompanion.sync

import java.util.UUID

/**
 * Open tabs that go to the desktop browser together: a tab group as a new
 * folder, or one Split View. The ids are made once, so trying again after an
 * error writes the same records instead of a second folder. Port of
 * `TabsToSave.swift`.
 */
data class TabsToSave(
    /** The new folder around the entries; null saves them on their own. */
    val folder: Folder?,
    val entries: List<Entry>,
) {
    data class Folder(val id: String = newId(), val name: String)

    data class Tab(val id: String = newId(), val url: String, val title: String)

    /** One tab, or the tabs of one Split View in their order. */
    data class Entry(val id: String = newId(), val tabs: List<Tab>) {
        val isSplit: Boolean get() = tabs.size > 1

        /** What stands in the parent's list: the split, or its one tab. */
        val childId: String get() = if (isSplit) id else tabs.firstOrNull()?.id ?: id
    }

    val tabs: List<Tab> get() = entries.flatMap { it.tabs }

    /** What a caller can find the save by. */
    val recordId: String get() = folder?.id ?: entries.firstOrNull()?.childId.orEmpty()

    /**
     * The same tabs again, after a save that failed: with the ids of that try,
     * under the name the folder has now.
     */
    fun retrying(failed: TabsToSave?): TabsToSave {
        fun urls(save: TabsToSave) = save.entries.map { entry -> entry.tabs.map { it.url } }
        if (failed == null || (failed.folder == null) != (folder == null) || urls(failed) != urls(this)) return this
        return failed.copy(folder = folder?.let { failed.folder?.copy(name = it.name) })
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}
