import Foundation
import UIKit

extension AccountSnapshot {
    /// The sign-in as the Ardia engine needs it; nil for any other browser.
    var ardia: ArdiaAccount? {
        guard browser == .ardia, let hex = ardiaEntropyHex, let entropy = try? FxACrypto.unhex(hex), entropy.count == 32
        else { return nil }
        return ArdiaAccount(uid: uid, entropy: entropy)
    }
}

/// Ardia, through its encrypted sync folder.
///
/// The app opens that folder itself. The share sheet can't, so it shows what
/// the app cached last and leaves its edits for the app (`ArdiaQueuedEdit`).
struct ArdiaSyncProvider: DesktopSyncProvider {
    private static let mostHistory = 400

    private let engine: ArdiaEngine
    private let isExtension: Bool

    init(engine: ArdiaEngine = .shared, isExtension: Bool = BookmarksSaving.runsInShareExtension) {
        self.engine = engine
        self.isExtension = isExtension
    }

    private static func account() throws -> ArdiaAccount {
        guard let account = AccountStore.load()?.ardia else { throw SyncError.notSignedIn }
        return account
    }

    /// The name Ardia's device list shows.
    static var deviceName: String {
        get async { await MainActor.run { "Tara on \(UIDevice.current.model)" } }
    }

    // MARK: Caches

    /// Shows what the local copy holds, unless the sign-in ended meanwhile.
    @discardableResult
    private static func publish(_ replica: ArdiaReplica, generation: Int) throws -> ZenSnapshot {
        guard AccountStore.isCurrent(generation) else { throw SyncError.notSignedIn }
        let view = ArdiaView(replica: replica)
        let snapshot = view.snapshot(now: Date())
        SpacesSyncService.cache(snapshot)
        BookmarksSyncService.publish(view.bookmarks(), generation: generation)
        return snapshot
    }

    private func sync() async throws -> ArdiaReplica {
        let generation = AccountStore.currentGeneration
        let outcome = try await engine.sync(Self.account(), deviceName: Self.deviceName)
        try Self.publish(outcome.replica, generation: generation)
        ArdiaFollowUp.shared.schedule(waiting: outcome.waiting)
        return outcome.replica
    }

    private func edit<T: Sendable>(_ change: @escaping @Sendable (inout ArdiaEditor) throws -> T) async throws -> T {
        let generation = AccountStore.currentGeneration
        let (result, replica) = try await engine.edit(Self.account(), change)
        try Self.publish(replica, generation: generation)
        Self.changed()
        return result
    }

    private static func changed() {
        NotificationCenter.default.post(name: .zenCompanionSnapshotStale, object: nil)
    }

    private func enqueue(_ edit: ArdiaQueuedEdit) throws {
        do {
            try ArdiaStorage(uid: Self.account().uid).enqueue(edit)
        } catch let error as SyncError {
            throw error
        } catch {
            throw SyncError.storageUnavailable
        }
    }

    // MARK: Spaces

    func refresh() async throws -> ZenSnapshot {
        if isExtension {
            guard let cached = SpacesSyncService.cachedSnapshot() else { throw ArdiaSyncError.needsApp }
            return cached
        }
        return ArdiaView(replica: try await sync()).snapshot(now: Date())
    }

    func addTab(url: URL, title: String, to spaceId: String, folderId: String?, kind: SaveKind) async throws -> AddTabOutcome {
        let key = ArdiaEditor.newTabKey()
        let address = url.absoluteString
        let wantsNormal = kind == .normal
        let isNormal: Bool
        if isExtension {
            guard var snapshot = SpacesSyncService.cachedSnapshot(),
                  let index = snapshot.spaces.firstIndex(where: { $0.id == spaceId })
            else { throw ArdiaSyncError.needsApp }
            isNormal = wantsNormal && snapshot.normalTabsCapability.allowsNormalTabs
            try enqueue(.addTab(
                key: key, url: address, title: title, profile: spaceId, folder: folderId, normal: isNormal
            ))
            let tab = ZenTab(id: key, url: address, title: title)
            if isNormal {
                snapshot.spaces[index].tabs.insert(.tab(tab), at: 0)
            } else {
                snapshot.spaces[index].pinned = SpacesSyncEdits.inserting(
                    tab,
                    folderId: folderId,
                    into: snapshot.spaces[index].pinned
                )
            }
            SpacesSyncService.cache(snapshot)
        } else {
            isNormal = try await edit {
                try $0.addTab(
                    key: key, url: address, title: title, profile: spaceId, folder: folderId, normal: wantsNormal
                )
            }
        }
        if isNormal { return .normal(recordId: key) }
        return wantsNormal ? .fallback(recordId: key) : .pinned(recordId: key)
    }

    /// Only the app saves groups and splits, the share sheet never does.
    func saveTabs(_ save: TabsToSave, to spaceId: String, folderId: String?, kind: SaveKind) async throws -> AddTabOutcome {
        let isNormal = try await edit {
            try $0.saveTabs(save, profile: spaceId, folder: folderId, normal: kind == .normal)
        }
        return AddTabOutcome(
            recordId: save.recordID,
            kind: isNormal ? .normal : .pinned,
            fellBackToPinned: kind == .normal && !isNormal
        )
    }

    func deleteTab(id: String) async throws {
        try await edit { $0.deleteTab(id) }
    }

    func renameTab(id: String, label: String) async throws {
        let label = SpacesSyncService.normalizedStaticLabel(label)
        try await edit { try $0.renameTab(id, to: label) }
    }

    func moveTab(id: String, toFolder folderId: String?, in spaceId: String) async throws {
        let folder = TabMove.normalize(folderId)
        try await edit { try $0.moveTab(id, toFolder: folder, profile: spaceId) }
    }

    func pinTab(id: String, in spaceId: String) async throws {
        try await edit { try $0.pinTab(id, profile: spaceId) }
    }

    // MARK: Bookmarks

    /// The app's other callers know the bookmark errors by these names.
    private func bookmarkEdit<T: Sendable>(
        _ change: @escaping @Sendable (inout ArdiaEditor) throws -> T
    ) async throws -> T {
        do {
            return try await edit(change)
        } catch ArdiaEditError.notFound {
            throw BookmarksSyncError.notFound
        } catch ArdiaEditError.changed {
            throw BookmarksSyncError.changed
        } catch ArdiaEditError.notMovable {
            throw BookmarksSyncError.notMovable
        }
    }

    func fetchBookmarks() async throws -> [BookmarkNode] {
        if isExtension {
            guard let cached = BookmarksSyncService.cachedTree() else { throw ArdiaSyncError.needsApp }
            return cached
        }
        // The spaces refresh reads the same files; its tree is this one.
        return ArdiaView(replica: try await sync()).bookmarks()
    }

    func addBookmark(url: String, title: String, parentid: String?) async throws -> BookmarkSaveResult {
        let url = url.trimmingCharacters(in: .whitespacesAndNewlines)
        let key = ArdiaKeys.newID()
        guard isExtension else {
            return try await bookmarkEdit {
                try $0.addBookmark(key: key, url: url, title: title, parent: parentid)
            } ? .saved : .alreadySaved
        }
        let tree = try await fetchBookmarks()
        guard !tree.contains(where: { $0.containsBookmark(url: url) }) else { return .alreadySaved }
        let node = BookmarkNode(id: key, kind: .bookmark, title: title, url: url)
        guard let next = tree.inserting(node, into: Self.folder(parentid), at: nil) else {
            throw BookmarksSyncError.notFound
        }
        try enqueue(.addBookmark(key: key, url: url, title: title, parent: parentid))
        BookmarksSyncService.cache(next)
        return .saved
    }

    /// Ardia has no folder for phones. A bookmark saved without a folder goes
    /// into the Bookmarks Bar, the top level of the Ardia Bookmarks page.
    private static func folder(_ parentid: String?) -> String {
        guard let parentid, !parentid.isEmpty, parentid != "mobile" else { return "toolbar" }
        return parentid
    }

    func moveBookmark(
        id: String,
        parentid: String,
        placement: BookmarkMovePlacement,
        from: String?,
        expectedBmkUri: String?
    ) async throws {
        guard isExtension else {
            return try await bookmarkEdit {
                try $0.moveBookmark(id, to: parentid, expecting: expectedBmkUri, index: placement.index)
            }
        }
        guard let next = try await fetchBookmarks().moving(id, into: Self.folder(parentid), at: nil) else {
            throw BookmarksSyncError.notFound
        }
        try enqueue(.moveBookmark(id: id, parent: parentid))
        BookmarksSyncService.cache(next)
    }

    func renameBookmark(id: String, title: String) async throws {
        try await bookmarkEdit { try $0.renameBookmark(id, to: title) }
    }

    func deleteBookmark(id: String, expectedBmkUri: String?) async throws {
        guard isExtension else {
            return try await bookmarkEdit { try $0.deleteBookmark(id, expecting: expectedBmkUri) }
        }
        let tree = try await fetchBookmarks()
        try enqueue(.deleteBookmark(id: id))
        BookmarksSyncService.cache(tree.removing(id).tree)
    }

    // MARK: History

    func activity() async throws -> SyncedActivityService.Activity {
        let replica = try await sync()
        return SyncedActivityService.Activity(history: ArdiaView(replica: replica).history(limit: Self.mostHistory).map {
            SyncedActivityService.HistoryEntry(title: $0.title, url: $0.url, lastVisit: $0.lastVisit)
        })
    }

    // MARK: Send Tab

    var sendTab: (any SendTabProviding)? { ArdiaSendTabProvider(engine: engine, isExtension: isExtension) }

    // MARK: The end of a sign-in

    /// Off the desktop's device list, and the local copy goes.
    func end(_ account: AccountSnapshot) -> @Sendable () async -> Void {
        guard let ardia = account.ardia else { return {} }
        ArdiaStorage(uid: ardia.uid).markEnded()
        return { [engine] in await engine.leave(ardia) }
    }

    func clearLeftovers() async { await engine.clearLeftovers() }
}

/// Send Tab over the sync folder: a tab for another device is a record that
/// device deletes once it has opened the tab.
struct ArdiaSendTabProvider: SendTabProviding {
    let engine: ArdiaEngine
    let isExtension: Bool

    private func account() throws -> ArdiaAccount {
        guard let account = AccountStore.load()?.ardia else { throw SendTabError.notSignedIn }
        return account
    }

    /// Every sync lists this phone; there is nothing else to register.
    func registerIfNeeded() async throws {}

    func devices() async throws -> [SendTabDevice] {
        // A tab that only leaves when the app is next opened is not sent.
        guard !isExtension else { throw ArdiaSyncError.needsApp }
        let replica = try await engine.sync(account(), deviceName: ArdiaSyncProvider.deviceName).replica
        let targets = ArdiaView(replica: replica).sendTargets()
        guard !targets.isEmpty else { throw SendTabError.noDevices }
        return targets.map {
            SendTabDevice(id: $0.id, name: $0.name, type: $0.isPhone ? "mobile" : "desktop", keysBlob: "")
        }
    }

    func send(url: URL, title: String, to device: SendTabDevice) async throws {
        guard ArdiaSidebar.isWeb(url.absoluteString) else { throw SendTabError.invalidURL }
        _ = try await engine.edit(account()) {
            try $0.send(url: url.absoluteString, title: title, to: device.id)
        }
    }

    func receive() async throws {
        guard !isExtension else { return }
        _ = try await engine.sync(account(), deviceName: ArdiaSyncProvider.deviceName)
    }

    func drainInbox() async -> [ReceivedTab] {
        guard !isExtension, let account = try? account() else { return [] }
        let taken = try? await engine.edit(account) { editor in
            let arrivals = ArdiaView(replica: editor.replica).arrivals()
            for arrival in arrivals { editor.acknowledge(arrival) }
            return arrivals
        }
        return (taken?.result ?? []).enumerated().compactMap { index, arrival in
            guard ArdiaSidebar.isWeb(arrival.url), let url = URL(string: arrival.url) else { return nil }
            return ReceivedTab(
                url: url,
                title: arrival.title.isEmpty ? nil : arrival.title,
                fromDeviceName: arrival.from,
                index: index
            )
        }
    }

    /// Nothing is kept apart from the local copy, which goes with the sign-in.
    func reset(session: String?) async {}
}

/// Files iCloud still has to fetch arrive a moment after they were asked for:
/// the spaces are read again then, a few times at most.
final class ArdiaFollowUp: @unchecked Sendable {
    static let shared = ArdiaFollowUp()

    private static let most = 6
    private let lock = NSLock()
    private var left = most
    private var isScheduled = false

    func schedule(waiting: Int) {
        let isDue = lock.withLock {
            guard waiting > 0 else {
                left = Self.most
                return false
            }
            guard left > 0, !isScheduled else { return false }
            left -= 1
            isScheduled = true
            return true
        }
        guard isDue else { return }
        Task {
            try? await Task.sleep(for: .seconds(3))
            lock.withLock { isScheduled = false }
            NotificationCenter.default.post(name: .zenCompanionSnapshotStale, object: nil)
        }
    }
}
