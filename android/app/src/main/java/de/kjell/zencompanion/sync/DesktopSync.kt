package de.kjell.zencompanion.sync

import android.content.Context
import androidx.annotation.DrawableRes
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.sync.ardia.ArdiaSyncProvider

/**
 * The desktop browser this app syncs with. There is one account at a time, so
 * there is one of these at a time.
 */
enum class DesktopBrowser(
    val storageValue: String,
    /** The browser's own name, the same in every language. */
    val displayName: String,
    /**
     * The browser's own logo, unaltered. Only to say which browser is meant,
     * next to its name; never in ads or store images.
     */
    @DrawableRes val logo: Int,
) {
    ZEN("zen", "Zen", R.drawable.browser_zen),
    ARDIA("ardia", "Ardia", R.drawable.browser_ardia),
    ;

    // What sets the browsers apart in the app's own screens. Every `when`
    // names every browser, so adding one asks for each answer.

    /**
     * Connected through a Mozilla account: an address to show, a session to
     * sign out of. Without one there is only a sync to disconnect.
     */
    val usesMozillaAccount: Boolean
        get() = when (this) {
            ZEN -> true
            ARDIA -> false
        }

    /** Keeps its sidebar out of the sync until a switch on the computer is on. */
    val needsSidebarSwitch: Boolean
        get() = when (this) {
            ZEN -> true
            ARDIA -> false
        }

    /** Whether a normal (unpinned) tab can get a name of its own. */
    val renamesNormalTabs: Boolean
        get() = when (this) {
            ZEN -> true
            ARDIA -> false
        }

    companion object {
        /** Accounts stored before there was a choice are Zen's; null is a browser this version doesn't know. */
        fun fromStorage(value: String?): DesktopBrowser? =
            if (value.isNullOrEmpty()) ZEN else entries.firstOrNull { it.storageValue == value }
    }
}

/**
 * The sync with one desktop browser: its spaces and tabs, its bookmarks, its
 * history and its device list. Screens, the share sheet and the widgets only
 * know this; which browser answers follows the signed-in account. Port of
 * `DesktopSync.swift`.
 *
 * Every implementation keeps the shared caches (`SnapshotCache`,
 * `BookmarksSyncService.cachedTree`) current and emits
 * `AppEvents.emitSnapshotStale()` after a write.
 */
interface DesktopSyncProvider {
    /** Reads the spaces and caches them. */
    suspend fun refresh(): ZenSpaces.ZenSnapshot
    suspend fun addTab(
        url: String,
        title: String,
        spaceId: String,
        folderId: String?,
        kind: SaveKind,
    ): SpacesSyncService.AddTabOutcome
    suspend fun deleteTab(id: String)
    suspend fun renameTab(id: String, label: String)
    suspend fun moveTab(id: String, spaceId: String, folderId: String?)
    suspend fun pinTab(id: String, spaceId: String)

    /** Reads the bookmark tree and caches it. */
    suspend fun fetchBookmarks(): List<BookmarkNode>
    suspend fun addBookmark(url: String, title: String, parentId: String?): BookmarkSaveResult
    suspend fun moveBookmark(
        id: String,
        parentId: String,
        placement: BookmarkMovePlacement = BookmarkMovePlacement.End,
        from: String? = null,
        expectedBmkUri: String? = null,
    )
    suspend fun renameBookmark(id: String, title: String)
    suspend fun deleteBookmark(id: String, expectedBmkUri: String? = null): BookmarkDeleteResult

    suspend fun activity(): SyncedActivityService.Activity

    val sendTab: SendTabProvider
}

object DesktopSync {
    /** The browser the signed-in account belongs to; Zen while signed out and for the demo account. */
    fun browser(context: Context): DesktopBrowser = AccountStore.load(context)?.browser ?: DesktopBrowser.ZEN

    fun current(context: Context): DesktopSyncProvider = when (browser(context)) {
        DesktopBrowser.ZEN -> ZenSyncProvider(context.applicationContext ?: context)
        DesktopBrowser.ARDIA -> ArdiaSyncProvider(context.applicationContext ?: context)
    }
}

/** Zen, through Firefox Sync. Demo mode is part of these services. */
class ZenSyncProvider(private val context: Context) : DesktopSyncProvider {
    override suspend fun refresh() = SpacesSyncService.refresh(context)

    override suspend fun addTab(url: String, title: String, spaceId: String, folderId: String?, kind: SaveKind) =
        SpacesSyncService.addTab(context, url, title, spaceId, folderId, kind)

    override suspend fun deleteTab(id: String) = SpacesSyncService.deleteTab(context, id)
    override suspend fun renameTab(id: String, label: String) = SpacesSyncService.renameTab(context, id, label)
    override suspend fun moveTab(id: String, spaceId: String, folderId: String?) =
        SpacesSyncService.moveTab(context, id, spaceId, folderId)
    override suspend fun pinTab(id: String, spaceId: String) = SpacesSyncService.pinTab(context, id, spaceId)

    override suspend fun fetchBookmarks() = BookmarksSyncService.fetchTree(context)
    override suspend fun addBookmark(url: String, title: String, parentId: String?) =
        BookmarksSyncService.add(context, url, title, parentId)

    override suspend fun moveBookmark(
        id: String,
        parentId: String,
        placement: BookmarkMovePlacement,
        from: String?,
        expectedBmkUri: String?,
    ) = BookmarksSyncService.move(context, id, parentId, placement, from, expectedBmkUri)

    override suspend fun renameBookmark(id: String, title: String) = BookmarksSyncService.rename(context, id, title)
    override suspend fun deleteBookmark(id: String, expectedBmkUri: String?) =
        BookmarksSyncService.delete(context, id, expectedBmkUri)

    override suspend fun activity() = SyncedActivityService.load(context)

    override val sendTab: SendTabProvider get() = SendTabProviders.zen(context)
}
