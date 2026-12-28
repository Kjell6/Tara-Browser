package de.kjell.zencompanion.sync

import de.kjell.zencompanion.data.SaveKind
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

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}

/**
 * Saves that failed. The same tabs going to the same place again take the ids
 * of the first try, which may have arrived in part; anywhere else they are a
 * new save.
 */
class FailedSaves {
    data class Destination(val spaceId: String, val folderId: String?, val kind: SaveKind)

    private val tries = mutableListOf<Pair<TabsToSave, Destination>>()

    /** The save to send: under the name its folder has now. */
    fun resuming(save: TabsToSave, destination: Destination): TabsToSave {
        fun urls(save: TabsToSave) = save.entries.map { entry -> entry.tabs.map { it.url } }
        val failed = tries.lastOrNull { (failed, place) ->
            place == destination && (failed.folder == null) == (save.folder == null) && urls(failed) == urls(save)
        }?.first ?: return save
        return failed.copy(folder = save.folder?.let { failed.folder?.copy(name = it.name) })
    }

    fun add(save: TabsToSave, destination: Destination) {
        remove(save)
        tries += save to destination
    }

    fun remove(save: TabsToSave) {
        tries.removeAll { it.first.recordId == save.recordId }
    }
}
