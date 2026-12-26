package de.kjell.zencompanion.sync.ardia

import de.kjell.zencompanion.sync.SyncError
import de.kjell.zencompanion.util.moveOver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** What an account needs to open its Ardia sync. [uid] names this sign-in's local files. */
class ArdiaAccount(val uid: String, val entropy: ByteArray)

/** This sign-in's files: the local copy and the address of the folder. */
class ArdiaStorage(root: File, uid: String) {
    private val directory = File(File(root, "ardia"), uid)
    private val replicaFile get() = File(directory, "replica.json")
    private val folderFile get() = File(directory, "folder.txt")

    /**
     * Null when there is no usable copy. One that is there but can't be read
     * right now throws: starting over would only be right without one.
     */
    fun loadReplica(): ArdiaReplica? {
        if (!replicaFile.exists()) return null
        val text = runCatching { replicaFile.readText() }.getOrNull() ?: throw SyncError.StorageUnavailable
        return ArdiaReplica.decode(text)
    }

    fun save(replica: ArdiaReplica) = write(replica.encoded(), replicaFile)

    fun folder(): String? = runCatching { folderFile.readText() }.getOrNull()

    fun saveFolder(address: String) = write(address, folderFile)

    fun removeAll() {
        directory.deleteRecursively()
    }

    /**
     * Notes that the sign-in is over, for [removeEnded]: the files themselves
     * go only after the folder was told, and the app may be closed before.
     */
    fun markEnded() {
        if (directory.exists()) runCatching { File(directory, ENDED).createNewFile() }
    }

    companion object {
        private const val ENDED = "ended"

        /** Returns the addresses of the folders no other sign-in uses. */
        fun removeEnded(root: File): List<String> =
            File(root, "ardia").listFiles().orEmpty().filter { File(it, ENDED).exists() }.mapNotNull {
                val storage = ArdiaStorage(root, it.name)
                storage.folder().also { storage.removeAll() }
            }.filterNot { isInUse(root, it) }

        /** Whether a sign-in that is still here works on this folder. */
        fun isInUse(root: File, folder: String): Boolean =
            File(root, "ardia").listFiles().orEmpty().any { ArdiaStorage(root, it.name).folder() == folder }
    }

    private fun write(text: String, file: File) {
        val temp = File(directory, "${file.name}.tmp")
        val isWritten = runCatching {
            directory.mkdirs()
            temp.writeText(text)
        }.isSuccess && temp.moveOver(file)
        if (!isWritten) throw SyncError.StorageUnavailable
    }
}

/**
 * Runs the Ardia sync: reads new files from the folder into the local copy, and
 * writes this phone's changes as new files. Port of `ArdiaEngine.swift`. The
 * share sheet runs in the app's own process here, so it edits like the app.
 *
 * [open] turns a stored folder address into the folder.
 */
class ArdiaEngine(
    private val root: File,
    private val open: (String) -> ArdiaDirectory,
    private val now: () -> Double = { System.currentTimeMillis().toDouble() },
) {
    private val mutex = Mutex()

    /** The copy in memory and the sign-in it belongs to. Never changed in place. */
    private var loaded: Pair<String, ArdiaReplica>? = null

    /** Sign-ins that ended here: work still queued for one must not bring its files back. */
    private val ended = mutableSetOf<String>()

    /** [waiting] counts files that are listed but not readable yet. */
    class Outcome(val replica: ArdiaReplica, val waiting: Int)

    private suspend fun <T> alone(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    // MARK: Joining

    /**
     * First sync of a new sign-in: checks that the folder holds the sync the
     * phrase names, and reads it.
     */
    suspend fun join(account: ArdiaAccount, folder: String, deviceName: String): Outcome = alone {
        // Before anything is kept: a wrong phrase leaves nothing behind.
        ArdiaFolder(open(folder), ArdiaKeys(account.entropy).chainTag)
        try {
            storage(account).saveFolder(folder)
            syncLocked(account, deviceName, announces = false)
        } catch (error: Exception) {
            forget(account)
            throw error
        }
    }

    // MARK: Syncing

    /**
     * One full round. [announces] lists this phone on the desktop; a sign-in
     * that is not finished doesn't yet.
     */
    suspend fun sync(account: ArdiaAccount, deviceName: String, announces: Boolean = true): Outcome =
        alone { syncLocked(account, deviceName, announces) }

    private fun folder(storage: ArdiaStorage, keys: ArdiaKeys): ArdiaFolder =
        ArdiaFolder(open(storage.folder() ?: throw ArdiaSyncException.FolderUnavailable()), keys.chainTag)

    private fun syncLocked(account: ArdiaAccount, deviceName: String, announces: Boolean): Outcome {
        val storage = storage(account)
        val keys = ArdiaKeys(account.entropy)
        val before = replica(account, storage)
        val replica = before.copy()
        val folder = folder(storage, keys)
        var waiting = pull(ArdiaReplica.APP, replica, folder, keys)
        for (profile in ArdiaView(replica).profiles) {
            waiting += pull(ArdiaReplica.scopeOfProfile(profile.id), replica, folder, keys)
        }
        if (announces && ArdiaView(replica).profiles.isNotEmpty()) {
            ArdiaEditor(replica, now()).apply {
                announce(deviceName)
                expireSends()
            }
        }
        if (replica != before) keep(replica, account, storage)
        return Outcome(flush(replica, account, storage, folder, keys), waiting)
    }

    private fun pull(scope: String, replica: ArdiaReplica, folder: ArdiaFolder, keys: ArdiaKeys): Int {
        val tag = keys.scopeTag(scope)
        val listing = folder.read(tag, replica.scopes[scope]?.files.orEmpty())
        val files = listing.files.mapNotNull { (id, data) ->
            // Half copied, or from a newer Ardia: tried again next time.
            val payload = try {
                keys.open(data, tag, id)
            } catch (_: ArdiaFileException) {
                null
            }
            payload?.let(ArdiaFile::parse)?.let { id to it }
        }
        replica.merge(files, scope, now())
        // Files Ardia has cleaned away are not worth remembering.
        if (listing.present.isNotEmpty()) replica.scopes[scope]?.files?.retainAll(listing.present)
        return listing.waiting
    }

    /**
     * Writes every change that is not in the folder yet and returns the copy
     * after it. A batch is on disk here, with its number and file id, before
     * the folder sees it.
     */
    private fun flush(
        from: ArdiaReplica,
        account: ArdiaAccount,
        storage: ArdiaStorage,
        folder: ArdiaFolder,
        keys: ArdiaKeys,
    ): ArdiaReplica {
        var replica = from
        while (true) {
            val next = replica.copy()
            val batches = next.scopes.toSortedMap().mapNotNull { (scope, state) -> state.nextBatch(now())?.let { scope to it } }
            if (batches.isEmpty()) return replica
            keep(next, account, storage)
            val done = next.copy()
            for ((scope, batch) in batches) {
                val tag = keys.scopeTag(scope)
                folder.write(keys.seal(batch.payload(next.device), tag, batch.fileId), batch.fileId, tag)
                done.scopes[scope]?.finish(batch, next.device)
            }
            keep(done, account, storage)
            replica = done
        }
    }

    // MARK: Editing

    /**
     * Makes an edit in the local copy and writes it to the folder. When the
     * folder can't be reached the edit waits here and goes out with the next
     * sync, which is also what reports the folder.
     */
    suspend fun <T> edit(account: ArdiaAccount, change: (ArdiaEditor) -> T): Pair<T, ArdiaReplica> = alone {
        editLocked(account, change)
    }

    private fun <T> editLocked(account: ArdiaAccount, change: (ArdiaEditor) -> T): Pair<T, ArdiaReplica> {
        val storage = storage(account)
        val before = replica(account, storage)
        val replica = before.copy()
        val result = change(ArdiaEditor(replica, now()))
        if (replica == before) return result to before
        keep(replica, account, storage)
        try {
            val keys = ArdiaKeys(account.entropy)
            flush(replica, account, storage, folder(storage, keys), keys)
        } catch (_: ArdiaSyncException) {
            // Waits for the folder.
        }
        return result to (loaded?.second ?: replica)
    }

    // MARK: Leaving

    /**
     * Takes this phone off the desktop's device list, best effort, and deletes
     * everything the sign-in kept here. Returns the folder's address, so the
     * caller can give its permission back, unless a newer sign-in uses it.
     */
    suspend fun leave(account: ArdiaAccount): String? = alone {
        runCatching { editLocked(account) { it.retire() } }
        val folder = ArdiaStorage(root, account.uid).folder()
        forget(account)
        folder?.takeUnless { ArdiaStorage.isInUse(root, it) }
    }

    /** A join that did not become a sign-in: the desktop never saw this phone, so only the local files go. */
    suspend fun abandon(account: ArdiaAccount) = alone { forget(account) }

    /**
     * At launch: what a sign-out left behind because the app was closed before
     * it was done. Returns the addresses of the folders.
     */
    suspend fun clearLeftovers(): List<String> = alone { ArdiaStorage.removeEnded(root) }

    private fun forget(account: ArdiaAccount) {
        ended += account.uid
        if (loaded?.first == account.uid) loaded = null
        ArdiaStorage(root, account.uid).removeAll()
    }

    // MARK: The local copy

    private fun storage(account: ArdiaAccount): ArdiaStorage {
        if (account.uid in ended) throw SyncError.NotSignedIn
        return ArdiaStorage(root, account.uid)
    }

    /**
     * Without a copy on disk this phone starts as a new device: its old change
     * numbers are unknown, and one must never be used twice.
     */
    private fun replica(account: ArdiaAccount, storage: ArdiaStorage): ArdiaReplica {
        loaded?.let { (uid, replica) -> if (uid == account.uid) return replica }
        return (storage.loadReplica() ?: ArdiaReplica()).also { loaded = account.uid to it }
    }

    private fun keep(replica: ArdiaReplica, account: ArdiaAccount, storage: ArdiaStorage) {
        storage.save(replica)
        loaded = account.uid to replica
    }
}
