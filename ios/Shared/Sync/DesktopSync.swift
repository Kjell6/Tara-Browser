import Foundation

/// The sync with one desktop browser: its spaces and tabs, its bookmarks, its
/// history and its device list. Screens, the share sheet and the widgets only
/// know this; which browser answers follows the signed-in account.
///
/// Every implementation keeps the shared caches (`SpacesSyncService.cache`,
/// `BookmarksSyncService.publish`) current and posts
/// `.zenCompanionSnapshotStale` after a write.
protocol DesktopSyncProvider: Sendable {
    /// Reads the spaces and caches them.
    func refresh() async throws -> ZenSnapshot
    func addTab(url: URL, title: String, to spaceId: String, folderId: String?, kind: SaveKind) async throws -> AddTabOutcome
    /// Saves a tab group as a new folder, or a Split View into a space or
    /// folder. Tabs keep their ids, so a second try changes nothing twice.
    func saveTabs(_ save: TabsToSave, to spaceId: String, folderId: String?, kind: SaveKind) async throws -> AddTabOutcome
    func deleteTab(id: String) async throws
    func renameTab(id: String, label: String) async throws
    func moveTab(id: String, toFolder folderId: String?, in spaceId: String) async throws
    func pinTab(id: String, in spaceId: String) async throws

    /// Reads the bookmark tree and caches it.
    func fetchBookmarks() async throws -> [BookmarkNode]
    func addBookmark(url: String, title: String, parentid: String?) async throws -> BookmarkSaveResult
    func moveBookmark(
        id: String,
        parentid: String,
        placement: BookmarkMovePlacement,
        from: String?,
        expectedBmkUri: String?
    ) async throws
    func renameBookmark(id: String, title: String) async throws
    func deleteBookmark(id: String, expectedBmkUri: String?) async throws

    func activity() async throws -> SyncedActivityService.Activity

    /// The browser's own way to send a page to another device; nil where
    /// `DesktopBrowser.sendsTabs` is false.
    var sendTab: (any SendTabProviding)? { get }

    /// Ends a sign-in the app has just forgotten. What must hold even if the
    /// app is closed now happens at once; the rest is the returned work.
    func end(_ account: AccountSnapshot) -> @Sendable () async -> Void

    /// At launch: finishes what an `end` before could not.
    func clearLeftovers() async
}

extension DesktopSyncProvider {
    func deleteBookmark(id: String) async throws {
        try await deleteBookmark(id: id, expectedBmkUri: nil)
    }

    func clearLeftovers() async {}
}

enum DesktopSync {
    /// The browser the signed-in account belongs to; Zen while signed out and
    /// for the demo account.
    static var browser: DesktopBrowser { AccountStore.load()?.browser ?? .zen }

    static var current: any DesktopSyncProvider { provider(for: browser) }

    static func provider(for browser: DesktopBrowser) -> any DesktopSyncProvider {
        switch browser {
        case .zen: ZenSyncProvider()
        case .ardia: ArdiaSyncProvider()
        }
    }

    static func clearLeftovers() async {
        for browser in DesktopBrowser.allCases { await provider(for: browser).clearLeftovers() }
    }
}

/// Zen, through Firefox Sync. Demo mode is part of these services.
struct ZenSyncProvider: DesktopSyncProvider {
    func refresh() async throws -> ZenSnapshot { try await SpacesSyncService.refresh() }

    func addTab(url: URL, title: String, to spaceId: String, folderId: String?, kind: SaveKind) async throws -> AddTabOutcome {
        try await SpacesSyncService.addTab(url: url, title: title, to: spaceId, folderId: folderId, kind: kind)
    }

    func saveTabs(_ save: TabsToSave, to spaceId: String, folderId: String?, kind: SaveKind) async throws -> AddTabOutcome {
        try await SpacesSyncService.saveTabs(save, to: spaceId, folderId: folderId, kind: kind)
    }

    func deleteTab(id: String) async throws { try await SpacesSyncService.deleteTab(id: id) }

    func renameTab(id: String, label: String) async throws {
        try await SpacesSyncService.renameTab(id: id, label: label)
    }

    func moveTab(id: String, toFolder folderId: String?, in spaceId: String) async throws {
        try await SpacesSyncService.moveTab(id: id, toFolder: folderId, in: spaceId)
    }

    func pinTab(id: String, in spaceId: String) async throws {
        try await SpacesSyncService.pinTab(id: id, in: spaceId)
    }

    func fetchBookmarks() async throws -> [BookmarkNode] { try await BookmarksSyncService.fetchTree() }

    func addBookmark(url: String, title: String, parentid: String?) async throws -> BookmarkSaveResult {
        try await BookmarksSyncService.add(url: url, title: title, parentid: parentid)
    }

    func moveBookmark(
        id: String,
        parentid: String,
        placement: BookmarkMovePlacement,
        from: String?,
        expectedBmkUri: String?
    ) async throws {
        try await BookmarksSyncService.move(
            id: id,
            parentid: parentid,
            placement: placement,
            from: from,
            expectedBmkUri: expectedBmkUri
        )
    }

    func renameBookmark(id: String, title: String) async throws {
        try await BookmarksSyncService.rename(id: id, title: title)
    }

    func deleteBookmark(id: String, expectedBmkUri: String?) async throws {
        try await BookmarksSyncService.delete(id: id, expectedBmkUri: expectedBmkUri)
    }

    func activity() async throws -> SyncedActivityService.Activity { try await SyncedActivityService.load() }

    var sendTab: (any SendTabProviding)? { SendTabService.shared }

    /// The session ends on Mozilla's server, which removes this device from
    /// the account. Send Tab's keys, index and inbox go for this session only,
    /// never for a sign-in that lands meanwhile.
    func end(_ account: AccountSnapshot) -> @Sendable () async -> Void {
        let transport = AccountStore.transport
        let token = account.sessionTokenHex
        return {
            async let reset: Void = SendTabService.shared.reset(session: SendTabProtocol.sessionHash(token))
            try? await FxAClient(transport: transport).destroySession(sessionToken: token)
            await reset
        }
    }
}
