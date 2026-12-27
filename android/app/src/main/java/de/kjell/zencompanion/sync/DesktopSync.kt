package de.kjell.zencompanion.sync

import android.content.Context
import androidx.annotation.DrawableRes
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.sync.ardia.ArdiaSyncProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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
    /**
     * Marks what comes from this browser among the app's own icons, such as
     * its bookmarks: a plain symbol that recalls the logo.
     */
    @DrawableRes val symbol: Int,
) {
    ZEN("zen", "Zen", R.drawable.browser_zen, R.drawable.ic_zen_ring),
    ARDIA("ardia", "Ardia", R.drawable.browser_ardia, R.drawable.ic_ardia_hills),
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

    /**
     * Has a list of devices a page can be sent to, and that send pages here.
     * Without one, "Send to Device" is nowhere in the app.
     */
    val sendsTabs: Boolean
        get() = when (this) {
            ZEN -> true
            ARDIA -> true
        }

    /** Whether a tab group can be saved as a normal one. Zen's folders are always pinned. */
    val savesNormalGroups: Boolean
        get() = when (this) {
            ZEN -> false
            ARDIA -> true
        }

    /** Whether a normal (unpinned) tab can get a name of its own. */
    val renamesNormalTabs: Boolean
        get() = when (this) {
            ZEN -> true
            ARDIA -> false
        }

    companion object {
        /**
         * The one offered by name wherever sync can be set up: nearly every
         * reader has it. The rest are one tap further, in [others].
         */
        val suggested = ZEN
        val others: List<DesktopBrowser> get() = entries - suggested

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

    /**
     * Saves a tab group as a new folder, or a Split View into a space or
     * folder. Tabs keep their ids, so a second try changes nothing twice.
     */
    suspend fun saveTabs(
        save: TabsToSave,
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

    /**
     * The browser's own way to send a page to another device; null where
     * [DesktopBrowser.sendsTabs] is false.
     */
    val sendTab: SendTabProvider?

    /**
     * Ends a sign-in the app has just forgotten. What must hold even if the
     * app is closed now happens at once; the rest is the returned work.
     */
    fun end(account: AccountStore.AccountSnapshot): suspend () -> Unit

    /** At launch: finishes what an [end] before could not. */
    suspend fun clearLeftovers() = Unit
}

object DesktopSync {
    /** The browser the signed-in account belongs to; Zen while signed out and for the demo account. */
    fun browser(context: Context): DesktopBrowser = AccountStore.load(context)?.browser ?: DesktopBrowser.ZEN

    fun current(context: Context): DesktopSyncProvider = provider(context, browser(context))

    fun provider(context: Context, browser: DesktopBrowser): DesktopSyncProvider = when (browser) {
        DesktopBrowser.ZEN -> ZenSyncProvider(context.applicationContext ?: context)
        DesktopBrowser.ARDIA -> ArdiaSyncProvider(context.applicationContext ?: context)
    }

    fun clearLeftovers(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            DesktopBrowser.entries.forEach { runCatching { provider(context, it).clearLeftovers() } }
        }
    }
}

/** Zen, through Firefox Sync. Demo mode is part of these services. */
class ZenSyncProvider(private val context: Context) : DesktopSyncProvider {
    override suspend fun refresh() = SpacesSyncService.refresh(context)

    override suspend fun addTab(url: String, title: String, spaceId: String, folderId: String?, kind: SaveKind) =
        SpacesSyncService.addTab(context, url, title, spaceId, folderId, kind)

    override suspend fun saveTabs(save: TabsToSave, spaceId: String, folderId: String?, kind: SaveKind) =
        SpacesSyncService.saveTabs(context, save, spaceId, folderId, kind)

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

    override val sendTab: SendTabProvider? get() = SendTabProviders.zen(context)

    /**
     * The session ends on Mozilla's server, which removes this device from the
     * account. Send Tab's keys, index and inbox go for this session only,
     * never for a sign-in that lands meanwhile.
     */
    override fun end(account: AccountStore.AccountSnapshot): suspend () -> Unit = {
        coroutineScope {
            launch { runCatching { SendTabProviders.zen(context).reset(sendTabSessionHash(account.sessionTokenHex)) } }
            launch {
                runCatching { FxAClient(transport = AccountStore.authTransport).destroySession(account.sessionTokenHex) }
            }
        }
    }
}
