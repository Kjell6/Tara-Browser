package de.kjell.zencompanion.sync.ardia

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.data.AppEvents
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.SnapshotCache
import de.kjell.zencompanion.sync.BookmarkDeleteResult
import de.kjell.zencompanion.sync.BookmarkMovePlacement
import de.kjell.zencompanion.sync.BookmarkNode
import de.kjell.zencompanion.sync.BookmarkSaveResult
import de.kjell.zencompanion.sync.BookmarksSyncService
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.sync.DesktopSyncProvider
import de.kjell.zencompanion.sync.FxACrypto
import de.kjell.zencompanion.sync.ReceivedTab
import de.kjell.zencompanion.sync.SendTabDevice
import de.kjell.zencompanion.sync.SendTabException
import de.kjell.zencompanion.sync.SendTabProvider
import de.kjell.zencompanion.sync.SpacesSyncService
import de.kjell.zencompanion.sync.TabsToSave
import de.kjell.zencompanion.sync.SyncError
import de.kjell.zencompanion.sync.SyncedActivityService
import de.kjell.zencompanion.sync.ZenSpaces
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sign-in as the Ardia engine needs it; null for any other browser. */
val AccountStore.AccountSnapshot.ardia: ArdiaAccount?
    get() = ardiaEntropyHex?.takeIf { browser == DesktopBrowser.ARDIA }
        ?.let { runCatching { FxACrypto.unhex(it) }.getOrNull() }
        ?.takeIf { it.size == 32 }
        ?.let { ArdiaAccount(uid, it) }

/** The one engine of this process, working on folders from the system's picker. */
object ArdiaSync {
    @Volatile
    private var engine: ArdiaEngine? = null

    /** The name Ardia's device list shows. */
    val deviceName: String get() = "Tara on ${Build.MODEL}"

    fun engine(context: Context): ArdiaEngine = engine ?: synchronized(this) {
        engine ?: context.applicationContext.let { app ->
            // Tab titles and addresses stay on this device and out of its backups.
            ArdiaEngine(app.noBackupFilesDir, { DocumentDirectory.open(app, Uri.parse(it)) }).also { engine = it }
        }
    }

    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Keeps access to a folder the reader just chose. False when the storage doesn't allow that. */
    fun keepAccess(context: Context, folder: Uri): Boolean =
        runCatching { context.contentResolver.takePersistableUriPermission(folder, ACCESS) }.isSuccess

    fun giveBackAccess(context: Context, folder: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(folder, ACCESS) }
    }

    /** Ends a sign-in: off the desktop's list, local files gone, access given back. */
    suspend fun leave(context: Context, account: ArdiaAccount) {
        engine(context).leave(account)?.let { giveBackAccess(context, Uri.parse(it)) }
    }

    /** Before [leave], which may not get to finish. */
    fun markEnded(context: Context, account: ArdiaAccount) =
        ArdiaStorage(context.applicationContext.noBackupFilesDir, account.uid).markEnded()

    /** Finishes at launch what a sign-out could not. */
    suspend fun clearLeftovers(context: Context) =
        engine(context).clearLeftovers().forEach { giveBackAccess(context, Uri.parse(it)) }
}

/** Ardia, through its encrypted sync folder. Port of `ArdiaSyncProvider.swift`. */
class ArdiaSyncProvider(private val context: Context) : DesktopSyncProvider {
    private val engine get() = ArdiaSync.engine(context)

    private fun account(): ArdiaAccount = AccountStore.load(context)?.ardia ?: throw SyncError.NotSignedIn

    /** Shows what the local copy holds, unless the sign-in ended meanwhile. */
    private suspend fun publish(replica: ArdiaReplica, generation: Int): ZenSpaces.ZenSnapshot = withContext(publishing) {
        if (!AccountStore.isCurrent(generation)) throw SyncError.NotSignedIn
        val view = ArdiaView(replica)
        val snapshot = view.snapshot(System.currentTimeMillis())
        SnapshotCache.cache(snapshot)
        BookmarksSyncService.publish(context, view.bookmarks(), generation)
        snapshot
    }

    private suspend fun sync(): Pair<ArdiaReplica, ZenSpaces.ZenSnapshot> {
        val generation = AccountStore.currentGeneration
        val outcome = engine.sync(account(), ArdiaSync.deviceName)
        val snapshot = publish(outcome.replica, generation)
        ArdiaFollowUp.schedule(outcome.waiting)
        return outcome.replica to snapshot
    }

    private suspend fun <T> edit(change: (ArdiaEditor) -> T): T {
        val generation = AccountStore.currentGeneration
        val (result, replica) = engine.edit(account(), change)
        publish(replica, generation)
        AppEvents.emitSnapshotStale()
        return result
    }

    // MARK: Spaces

    override suspend fun refresh(): ZenSpaces.ZenSnapshot = sync().second

    override suspend fun addTab(
        url: String,
        title: String,
        spaceId: String,
        folderId: String?,
        kind: SaveKind,
    ): SpacesSyncService.AddTabOutcome {
        val key = ArdiaEditor.newTabKey()
        val wantsNormal = kind == SaveKind.NORMAL
        val isNormal = edit { it.addTab(key, url, title, spaceId, folderId, wantsNormal) }
        return SpacesSyncService.AddTabOutcome(
            recordId = key,
            kind = if (isNormal) SaveKind.NORMAL else SaveKind.PINNED,
            fellBackToPinned = wantsNormal && !isNormal,
        )
    }

    /** Only the app saves groups and splits, the share sheet never does. */
    override suspend fun saveTabs(
        save: TabsToSave,
        spaceId: String,
        folderId: String?,
        kind: SaveKind,
    ): SpacesSyncService.AddTabOutcome {
        val wantsNormal = kind == SaveKind.NORMAL
        val isNormal = edit { it.saveTabs(save, spaceId, folderId, wantsNormal) }
        return SpacesSyncService.AddTabOutcome(
            recordId = save.recordId,
            kind = if (isNormal) SaveKind.NORMAL else SaveKind.PINNED,
            fellBackToPinned = wantsNormal && !isNormal,
        )
    }

    override suspend fun deleteTab(id: String) = edit { it.deleteTab(id) }

    override suspend fun renameTab(id: String, label: String) {
        val name = SpacesSyncService.normalizedStaticLabel(label)
        edit { it.renameTab(id, name) }
    }

    override suspend fun moveTab(id: String, spaceId: String, folderId: String?) =
        edit { it.moveTab(id, folderId?.takeIf(String::isNotBlank), spaceId) }

    override suspend fun pinTab(id: String, spaceId: String) = edit { it.pinTab(id, spaceId) }

    // MARK: Bookmarks

    /** The spaces refresh reads the same files; its tree is this one. */
    override suspend fun fetchBookmarks(): List<BookmarkNode> {
        val replica = sync().first
        return withContext(Dispatchers.Default) { ArdiaView(replica).bookmarks() }
    }

    override suspend fun addBookmark(url: String, title: String, parentId: String?): BookmarkSaveResult {
        val key = ArdiaKeys.newId()
        val isNew = edit { it.addBookmark(key, url.trim(), title, parentId) }
        return if (isNew) BookmarkSaveResult.SAVED else BookmarkSaveResult.ALREADY_SAVED
    }

    override suspend fun moveBookmark(
        id: String,
        parentId: String,
        placement: BookmarkMovePlacement,
        from: String?,
        expectedBmkUri: String?,
    ) = edit { it.moveBookmark(id, parentId, expectedBmkUri, placement::indexIn) }

    override suspend fun renameBookmark(id: String, title: String) = edit { it.renameBookmark(id, title) }

    override suspend fun deleteBookmark(id: String, expectedBmkUri: String?): BookmarkDeleteResult = try {
        edit { it.deleteBookmark(id, expectedBmkUri) }
        BookmarkDeleteResult.DELETED
    } catch (_: ArdiaEditException.Changed) {
        BookmarkDeleteResult.CHANGED
    }

    // MARK: History

    override suspend fun activity(): SyncedActivityService.Activity {
        val replica = sync().first
        return withContext(Dispatchers.Default) {
            SyncedActivityService.Activity(
                ArdiaView(replica).history(MOST_HISTORY).map {
                    SyncedActivityService.HistoryEntry(title = it.title, url = it.url, lastVisit = it.lastVisit)
                },
            )
        }
    }

    override val sendTab: SendTabProvider? get() = ArdiaSendTabProvider(context)

    // MARK: The end of a sign-in

    /** Off the desktop's device list, and the local copy goes. */
    override fun end(account: AccountStore.AccountSnapshot): suspend () -> Unit {
        val ardia = account.ardia ?: return {}
        ArdiaSync.markEnded(context, ardia)
        return { ArdiaSync.leave(context, ardia) }
    }

    override suspend fun clearLeftovers() = ArdiaSync.clearLeftovers(context)

    private companion object {
        const val MOST_HISTORY = 400

        /** One at a time, so an older copy never lands on a newer one. */
        val publishing = Dispatchers.IO.limitedParallelism(1)
    }
}

/**
 * Reads again shortly after a sync that found files it could not open yet. A
 * few times only: the next refresh tries anyway.
 */
private object ArdiaFollowUp {
    private const val MOST = 6
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var left = MOST
    private var isScheduled = false

    @Synchronized
    fun schedule(waiting: Int) {
        if (waiting == 0) {
            left = MOST
            return
        }
        if (left == 0 || isScheduled) return
        left--
        isScheduled = true
        scope.launch {
            delay(3_000)
            synchronized(this@ArdiaFollowUp) { isScheduled = false }
            AppEvents.emitSnapshotStale()
        }
    }
}

/**
 * Send Tab over the sync folder: a tab for another device is a record that
 * device deletes once it has opened the tab.
 */
class ArdiaSendTabProvider(private val context: Context) : SendTabProvider {
    private val engine get() = ArdiaSync.engine(context)

    private fun account(): ArdiaAccount = AccountStore.load(context)?.ardia ?: throw SendTabException.NotSignedIn

    /** Every sync lists this phone; there is nothing else to register. */
    override suspend fun registerIfNeeded() = Unit

    override suspend fun devices(): List<SendTabDevice> {
        val replica = engine.sync(account(), ArdiaSync.deviceName).replica
        return ArdiaView(replica).sendTargets()
            .map { SendTabDevice(id = it.id, name = it.name, type = if (it.isPhone) "mobile" else "desktop", keysBlob = "") }
            .ifEmpty { throw SendTabException.NoDevices }
    }

    override suspend fun send(url: String, title: String, to: SendTabDevice) {
        engine.edit(account()) { it.send(url, title, to.id) }
    }

    override suspend fun receive() {
        engine.sync(account(), ArdiaSync.deviceName)
    }

    override suspend fun drainInbox(sessionHash: String?): List<ReceivedTab> {
        val account = runCatching { account() }.getOrNull() ?: return emptyList()
        // Taking a tab deletes its record, so only this account's own poll may.
        if (sessionHash != account.uid) return emptyList()
        val (taken, _) = engine.edit(account) { editor ->
            ArdiaView(editor.replica).arrivals().onEach(editor::acknowledge)
        }
        return taken.filter { ArdiaSidebar.isWeb(it.url) }.mapIndexed { index, arrival ->
            ReceivedTab(
                url = arrival.url,
                title = arrival.title.ifEmpty { null },
                fromDeviceName = arrival.from,
                index = index.toLong(),
            )
        }
    }

    /** The sign-in itself stands for the session here. */
    override suspend fun currentSessionHash(): String? = AccountStore.load(context)?.ardia?.uid

    /** Nothing is kept apart from the local copy, which goes with the sign-in. */
    override suspend fun reset(sessionHash: String?) = Unit
}
