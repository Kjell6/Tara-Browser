import Foundation
import os

/// What an account needs to open its Ardia sync. The folder's bookmark lives
/// with the local copy (`ArdiaStorage`), because the system renews it.
struct ArdiaAccount: Equatable, Sendable {
    /// Names this sign-in's local files.
    let uid: String
    let entropy: Data
}

/// This sign-in's files in the App Group: the local copy, the folder's
/// bookmark, and the edits the share sheet left for the app.
struct ArdiaStorage {
    let directory: URL

    init(uid: String, in container: URL = AppGroup.container) {
        directory = container
            .appendingPathComponent("ardia", isDirectory: true)
            .appendingPathComponent(uid, isDirectory: true)
    }

    private var replicaURL: URL { directory.appendingPathComponent("replica.json") }
    private var bookmarkURL: URL { directory.appendingPathComponent("folder.bookmark") }
    private var queueURL: URL { directory.appendingPathComponent("queue", isDirectory: true) }

    /// Nil when there is no usable copy. One that is there but can't be read
    /// right now throws: starting over would only be right without one.
    func loadReplica() throws -> ArdiaReplica? {
        guard FileManager.default.fileExists(atPath: replicaURL.path) else { return nil }
        guard let data = try? Data(contentsOf: replicaURL) else { throw SyncError.storageUnavailable }
        return ArdiaReplica(encoded: data)
    }

    func save(_ replica: ArdiaReplica) throws {
        try write(replica.encoded(), to: replicaURL)
    }

    /// The folder, and whether the system wants its bookmark made anew.
    func folder() throws -> URL {
        guard let bookmark = try? Data(contentsOf: bookmarkURL) else { throw ArdiaSyncError.folderUnavailable }
        var isStale = false
        guard let url = try? URL(resolvingBookmarkData: bookmark, bookmarkDataIsStale: &isStale) else {
            throw ArdiaSyncError.folderUnavailable
        }
        if isStale {
            let isScoped = url.startAccessingSecurityScopedResource()
            defer { if isScoped { url.stopAccessingSecurityScopedResource() } }
            try? save(folder: url)
        }
        return url
    }

    /// Needs access to `folder` when it is called.
    func save(folder: URL) throws {
        try write(folder.bookmarkData(), to: bookmarkURL)
    }

    func enqueue(_ edit: ArdiaQueuedEdit) throws {
        let name = "\(Int64(Date().timeIntervalSince1970 * 1000))-\(UUID().uuidString).json"
        try write(JSONEncoder().encode(edit), to: queueURL.appendingPathComponent(name))
    }

    func queued() -> [(file: URL, edit: ArdiaQueuedEdit?)] {
        let files = (try? FileManager.default.contentsOfDirectory(at: queueURL, includingPropertiesForKeys: nil)) ?? []
        return files.sorted { $0.lastPathComponent < $1.lastPathComponent }.map { file in
            (file, (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode(ArdiaQueuedEdit.self, from: $0) })
        }
    }

    func removeAll() {
        try? FileManager.default.removeItem(at: directory)
    }

    private static let endedMark = "ended"

    /// Notes that the sign-in is over, for `removeEnded`: the files themselves
    /// go only after the folder was told, and the app may be closed before.
    func markEnded() {
        guard FileManager.default.fileExists(atPath: directory.path) else { return }
        try? Data().write(to: directory.appendingPathComponent(Self.endedMark))
    }

    static func removeEnded(in container: URL) {
        let all = container.appendingPathComponent("ardia", isDirectory: true)
        let folders = (try? FileManager.default.contentsOfDirectory(at: all, includingPropertiesForKeys: nil)) ?? []
        for folder in folders
        where FileManager.default.fileExists(atPath: folder.appendingPathComponent(endedMark).path) {
            try? FileManager.default.removeItem(at: folder)
        }
    }

    /// Tab titles and addresses stay on this device and out of its backups.
    private func write(_ data: Data, to file: URL) throws {
        try FileManager.default.createDirectory(
            at: file.deletingLastPathComponent(),
            withIntermediateDirectories: true
        )
        var folder = directory
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? folder.setResourceValues(values)
        try data.write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
}

/// An edit made in the share sheet, which can't open the sync folder. The app
/// carries it out the next time it syncs. Keys are settled when the edit is
/// made, so carrying one out twice changes nothing.
enum ArdiaQueuedEdit: Codable, Equatable {
    case addTab(key: String, url: String, title: String, profile: String, folder: String?, normal: Bool)
    case addBookmark(key: String, url: String, title: String, parent: String?)
    case moveBookmark(id: String, parent: String)
    case deleteBookmark(id: String)

    func apply(to editor: inout ArdiaEditor) throws {
        switch self {
        case .addTab(let key, let url, let title, let profile, let folder, let normal):
            let scope = editor.replica.scopes[ArdiaReplica.scope(ofProfile: profile)]
            guard scope?.records["pin:t:\(key)"] == nil, scope?.records["otab:t:\(key)"] == nil else { return }
            _ = try editor.addTab(key: key, url: url, title: title, profile: profile, folder: folder, normal: normal)
        case .addBookmark(let key, let url, let title, let parent):
            guard !editor.replica.scopes.values.contains(where: { $0.records["bm:\(key)"] != nil }) else { return }
            _ = try editor.addBookmark(key: key, url: url, title: title, parent: parent)
        case .moveBookmark(let id, let parent):
            try editor.moveBookmark(id, to: parent, expecting: nil) { $0.count }
        case .deleteBookmark(let id):
            try editor.deleteBookmark(id, expecting: nil)
        }
    }
}

/// Runs the Ardia sync: reads new files from the folder into the local copy,
/// and writes this phone's changes as new files.
///
/// File access blocks (iCloud answers when it likes), so the actor runs on a
/// queue of its own instead of the shared thread pool.
actor ArdiaEngine {
    static let shared = ArdiaEngine()

    private static let log = Logger(subsystem: "de.kjell.zencompanion", category: "ardia")

    private let queue = DispatchSerialQueue(label: "de.kjell.zencompanion.ardia", qos: .userInitiated)
    nonisolated var unownedExecutor: UnownedSerialExecutor { queue.asUnownedSerialExecutor() }

    private let container: URL
    private let now: @Sendable () -> Double
    /// The copy in memory and the sign-in it belongs to.
    private var loaded: (uid: String, replica: ArdiaReplica)?
    /// Sign-ins that ended here: work still queued for one must not bring its
    /// files back.
    private var ended: Set<String> = []

    init(
        container: URL = AppGroup.container,
        now: @escaping @Sendable () -> Double = { Date().timeIntervalSince1970 * 1000 }
    ) {
        self.container = container
        self.now = now
    }

    struct Outcome {
        let replica: ArdiaReplica
        /// Files that are listed but not on this phone yet.
        let waiting: Int
    }

    // MARK: Joining

    /// First sync of a new sign-in: checks that the folder holds the sync the
    /// phrase names, and reads it. `folder` comes from the system's picker.
    func join(_ account: ArdiaAccount, folder: URL, deviceName: String) throws -> Outcome {
        let storage = ArdiaStorage(uid: account.uid, in: container)
        let isScoped = folder.startAccessingSecurityScopedResource()
        defer { if isScoped { folder.stopAccessingSecurityScopedResource() } }
        // Before anything is kept: a wrong phrase leaves nothing behind.
        _ = try ArdiaFolder(root: folder, chainTag: ArdiaKeys(entropy: account.entropy).chainTag)
        do {
            try storage.save(folder: folder)
            return try sync(account, deviceName: deviceName, announces: false)
        } catch {
            forget(account)
            throw error
        }
    }

    // MARK: Syncing

    /// One full round. `announces` lists this phone on the desktop; a sign-in
    /// that is not finished doesn't yet.
    func sync(_ account: ArdiaAccount, deviceName: String, announces: Bool = true) throws -> Outcome {
        let storage = try storage(account)
        let keys = ArdiaKeys(entropy: account.entropy)
        let before = try replica(account, storage)
        var replica = before
        let folder = try ArdiaFolder(root: storage.folder(), chainTag: keys.chainTag)
        var waiting = try pull(ArdiaReplica.app, into: &replica, folder, keys)
        for profile in ArdiaView(replica: replica).profiles {
            waiting += try pull(ArdiaReplica.scope(ofProfile: profile.id), into: &replica, folder, keys)
        }
        let queued = applyQueued(storage, to: &replica)
        if announces, !ArdiaView(replica: replica).profiles.isEmpty {
            var editor = ArdiaEditor(replica: replica, now: now())
            editor.announce(name: deviceName)
            editor.expireSends()
            replica = editor.replica
        }
        if replica != before { try keep(replica, account, storage) }
        for file in queued { try? FileManager.default.removeItem(at: file) }
        try flush(&replica, account, storage, folder, keys)
        return Outcome(replica: replica, waiting: waiting)
    }

    private func pull(
        _ scope: String,
        into replica: inout ArdiaReplica,
        _ folder: ArdiaFolder,
        _ keys: ArdiaKeys
    ) throws -> Int {
        let tag = keys.scopeTag(scope)
        let known = replica.scopes[scope]?.files ?? []
        let listing = try folder.read(tag, except: known)
        let files = listing.files.compactMap { id, data -> (id: String, file: ArdiaFile)? in
            guard let payload = try? keys.open(data, scopeTag: tag, fileID: id), let file = ArdiaFile(payload: payload) else {
                // Half copied, or from a newer Ardia: tried again next time.
                Self.log.error("ardia: a sync file could not be read")
                return nil
            }
            return (id, file)
        }
        replica.merge(files, into: scope, now: now())
        // Files Ardia has cleaned away are not worth remembering.
        if !listing.present.isEmpty { replica.scopes[scope]?.files.formIntersection(listing.present) }
        return listing.waiting
    }

    /// The local copy with the share sheet's edits in it. They leave the queue
    /// once the copy that holds them is on disk.
    private func takingQueued(_ account: ArdiaAccount, _ storage: ArdiaStorage) throws -> ArdiaReplica {
        let before = try replica(account, storage)
        var replica = before
        let queued = applyQueued(storage, to: &replica)
        if replica != before { try keep(replica, account, storage) }
        for file in queued { try? FileManager.default.removeItem(at: file) }
        return replica
    }

    private func applyQueued(_ storage: ArdiaStorage, to replica: inout ArdiaReplica) -> [URL] {
        storage.queued().map { file, edit in
            var editor = ArdiaEditor(replica: replica, now: now())
            do {
                try edit?.apply(to: &editor)
                replica = editor.replica
            } catch {
                // Its space or folder is gone; there is nothing left to do.
                Self.log.error("ardia: a queued edit no longer applies")
            }
            return file
        }
    }

    /// Writes every change that is not in the folder yet. A batch is on disk
    /// here, with its number and file id, before the folder sees it.
    private func flush(
        _ replica: inout ArdiaReplica,
        _ account: ArdiaAccount,
        _ storage: ArdiaStorage,
        _ folder: ArdiaFolder,
        _ keys: ArdiaKeys
    ) throws {
        while true {
            var batches: [(scope: String, batch: ArdiaBatch)] = []
            for scope in replica.scopes.keys.sorted() {
                if let batch = replica.scopes[scope]?.nextBatch(now: now()) { batches.append((scope, batch)) }
            }
            guard !batches.isEmpty else { return }
            try keep(replica, account, storage)
            for (scope, batch) in batches {
                let tag = keys.scopeTag(scope)
                let sealed = try keys.seal(batch.payload(device: replica.device), scopeTag: tag, fileID: batch.fileID)
                try folder.write(sealed, id: batch.fileID, scopeTag: tag)
                replica.scopes[scope]?.finish(batch, device: replica.device)
            }
            try keep(replica, account, storage)
        }
    }

    // MARK: Editing

    /// Makes an edit in the local copy and writes it to the folder. When the
    /// folder can't be reached the edit waits here and goes out with the next
    /// sync, which is also what reports the folder.
    func edit<T>(
        _ account: ArdiaAccount,
        _ change: @Sendable (inout ArdiaEditor) throws -> T
    ) throws -> (result: T, replica: ArdiaReplica) {
        let storage = try storage(account)
        // The screens already show what the share sheet saved, so an edit may
        // be about just that.
        let before = try takingQueued(account, storage)
        var editor = ArdiaEditor(replica: before, now: now())
        let result = try change(&editor)
        var replica = editor.replica
        guard replica != before else { return (result, replica) }
        try keep(replica, account, storage)
        do {
            let keys = ArdiaKeys(entropy: account.entropy)
            let folder = try ArdiaFolder(root: storage.folder(), chainTag: keys.chainTag)
            try flush(&replica, account, storage, folder, keys)
        } catch {
            Self.log.error("ardia: an edit waits for the folder")
        }
        return (result, loaded?.replica ?? replica)
    }

    /// The local copy as it is, without reading the folder.
    func current(_ account: ArdiaAccount) throws -> ArdiaReplica {
        try replica(account, try storage(account))
    }

    // MARK: Leaving

    /// Takes this phone off the desktop's device list, best effort, and
    /// deletes everything the sign-in kept here.
    func leave(_ account: ArdiaAccount) {
        _ = try? edit(account) { $0.retire() }
        forget(account)
    }

    /// A join that did not become a sign-in: the desktop never saw this phone,
    /// so only the local files go.
    func abandon(_ account: ArdiaAccount) {
        forget(account)
    }

    /// At launch: what a sign-out left behind because the app was closed
    /// before it was done.
    func clearLeftovers() {
        ArdiaStorage.removeEnded(in: container)
    }

    private func forget(_ account: ArdiaAccount) {
        ended.insert(account.uid)
        if loaded?.uid == account.uid { loaded = nil }
        ArdiaStorage(uid: account.uid, in: container).removeAll()
    }

    // MARK: The local copy

    private func storage(_ account: ArdiaAccount) throws -> ArdiaStorage {
        guard !ended.contains(account.uid) else { throw SyncError.notSignedIn }
        return ArdiaStorage(uid: account.uid, in: container)
    }

    /// Without a copy on disk this phone starts as a new device: its old
    /// change numbers are unknown, and one must never be used twice.
    private func replica(_ account: ArdiaAccount, _ storage: ArdiaStorage) throws -> ArdiaReplica {
        if let loaded, loaded.uid == account.uid { return loaded.replica }
        let replica = try storage.loadReplica() ?? ArdiaReplica()
        loaded = (account.uid, replica)
        return replica
    }

    private func keep(_ replica: ArdiaReplica, _ account: ArdiaAccount, _ storage: ArdiaStorage) throws {
        do {
            try storage.save(replica)
        } catch {
            throw SyncError.storageUnavailable
        }
        loaded = (account.uid, replica)
    }
}
