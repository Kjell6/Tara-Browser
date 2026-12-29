import XCTest

/// A computer that syncs through `folder`, written with the same file format.
final class FakeArdiaDesktop {
    static let now = 1_780_000_000_000.0
    let folder: URL
    private let keys: ArdiaKeys
    private var replica = ArdiaReplica(device: "mac")

    var chain: URL { folder.appendingPathComponent(keys.chainTag) }

    init(folder: URL, entropy: Data) throws {
        self.folder = folder
        keys = ArdiaKeys(entropy: entropy)
        put(["n": .string("Home"), "d": .bool(true)], "prof:P1", in: "app")
        put(["n": .string("Mac"), "k": .string("mac"), "f": .array([.string("send")]), "s": .string("20260528")],
            "dev:mac", in: "app")
        put(["u": .string("https://a.example/"), "ti": .string("A"), "g": .null, "pos": .string("V")], "pin:t:t1")
        replica.put(.number(1), for: "pinrow:t1", in: "p:P1", now: Self.now)
        try write()
    }

    func put(_ value: [String: ArdiaJSON], _ key: String, in scope: String = "p:P1") {
        replica.put(.object(value), for: key, in: scope, now: Self.now)
    }

    func write() throws {
        for scope in replica.scopes.keys {
            while let batch = replica.scopes[scope]?.nextBatch(now: Self.now) {
                let tag = keys.scopeTag(scope)
                let directory = chain.appendingPathComponent(tag)
                try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
                try keys.seal(batch.payload(device: "mac"), scopeTag: tag, fileID: batch.fileID)
                    .write(to: directory.appendingPathComponent("\(batch.fileID).nns"))
                replica.scopes[scope]?.finish(batch, device: "mac")
            }
        }
    }

    var fileCount: Int {
        FileManager.default.enumerator(at: folder, includingPropertiesForKeys: nil)!
            .compactMap { $0 as? URL }.filter { $0.pathExtension == "nns" }.count
    }

    /// Reads everything the folder holds, as another device would.
    func read() throws -> ArdiaView {
        var out = ArdiaReplica(device: "reader")
        for scope in ["app", "p:P1"] {
            let tag = keys.scopeTag(scope)
            let files = try FileManager.default.contentsOfDirectory(
                at: chain.appendingPathComponent(tag), includingPropertiesForKeys: nil
            ).map { file -> (id: String, file: ArdiaFile) in
                let id = file.deletingPathExtension().lastPathComponent
                let payload = try keys.open(Data(contentsOf: file), scopeTag: tag, fileID: id)
                return (id, try XCTUnwrap(ArdiaFile(payload: payload)))
            }
            out.merge(files, into: scope, now: Self.now)
        }
        return ArdiaView(replica: out)
    }

    func devices() throws -> [String] {
        try XCTUnwrap(read().replica.scopes["app"]).live("dev:").keys.sorted()
    }
}

final class ArdiaEngineTests: XCTestCase {
    private let entropy = Data((0..<32).map { UInt8($0) })
    private var root: URL!
    private var storage: URL!
    private var desktop: FakeArdiaDesktop!
    private var account: ArdiaAccount { ArdiaAccount(uid: "sign-in", entropy: entropy) }

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appendingPathComponent("ardia-\(UUID().uuidString)")
        storage = root.appendingPathComponent("storage")
        let folder = root.appendingPathComponent("Ardia Sync")
        for url in [storage!, folder] {
            try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        }
        desktop = try FakeArdiaDesktop(folder: folder, entropy: entropy)
    }

    override func tearDown() {
        try? FileManager.default.removeItem(at: root)
    }

    private func engine() -> ArdiaEngine { ArdiaEngine(container: storage, now: { FakeArdiaDesktop.now }) }

    private func urls(_ replica: ArdiaReplica) -> [String] {
        ArdiaView(replica: replica).snapshot(now: Date()).spaces.flatMap(\.pinned).compactMap {
            if case .tab(let tab) = $0 { tab.url } else { nil }
        }
    }

    private func label(_ view: ArdiaView, _ key: String) -> String? {
        view.scope(ofProfile: "P1").value("pin:t:\(key)")?["t"]?.string
    }

    private func storedFiles() -> [URL] {
        (FileManager.default.enumerator(at: storage, includingPropertiesForKeys: nil)?.compactMap { $0 as? URL } ?? [])
            .filter { !$0.hasDirectoryPath }
    }

    private func assertFails(
        _ expected: ArdiaSyncError,
        line: UInt = #line,
        _ body: () async throws -> Void
    ) async {
        do {
            try await body()
            XCTFail("expected \(expected)", line: line)
        } catch {
            XCTAssertEqual(error as? ArdiaSyncError, expected, line: line)
        }
    }

    // MARK: Joining

    func testJoinReadsTheFolderAndStaysUnlisted() async throws {
        let outcome = try await engine().join(account, folder: desktop.folder, deviceName: "Phone")
        XCTAssertEqual(urls(outcome.replica), ["https://a.example/"])
        XCTAssertEqual(outcome.waiting, 0)
        XCTAssertEqual(try desktop.devices(), ["mac"])
    }

    func testJoinFindsTheSyncAroundAndInsideTheChosenFolder() async throws {
        for (uid, folder) in [("around", root!), ("inside", desktop.chain)] {
            let account = ArdiaAccount(uid: uid, entropy: entropy)
            let outcome = try await engine().join(account, folder: folder, deviceName: "Phone")
            XCTAssertEqual(ArdiaView(replica: outcome.replica).profiles.count, 1, uid)
        }
    }

    func testJoinTellsAWrongFolderFromWrongWordsAndKeepsNothing() async throws {
        let empty = root.appendingPathComponent("empty")
        try FileManager.default.createDirectory(at: empty, withIntermediateDirectories: true)
        await assertFails(.notASyncFolder) {
            _ = try await engine().join(account, folder: empty, deviceName: "Phone")
        }
        await assertFails(.otherPhrase) {
            let other = ArdiaAccount(uid: "other", entropy: Data(count: 32))
            _ = try await engine().join(other, folder: desktop.folder, deviceName: "Phone")
        }
        XCTAssertEqual(storedFiles(), [])
    }

    // MARK: Syncing

    func testSyncListsThePhoneAndTakesNewFiles() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        let outcome = try await engine.sync(account, deviceName: "Phone")
        XCTAssertEqual(ArdiaView(replica: outcome.replica).sendTargets().map(\.id), ["mac"])
        XCTAssertEqual(try desktop.devices().count, 2)

        let files = desktop.fileCount
        _ = try await engine.sync(account, deviceName: "Phone")
        XCTAssertEqual(desktop.fileCount, files, "a sync without changes writes nothing")

        desktop.put(["n": .string("Folder"), "pos": .string("X")], "pin:g:g1")
        desktop.put(["u": .string("https://b.example/"), "ti": .string("B"), "g": .null, "pos": .string("U")], "pin:t:t2")
        try desktop.write()
        let snapshot = ArdiaView(replica: try await engine.sync(account, deviceName: "Phone").replica).snapshot(now: Date())
        XCTAssertEqual(snapshot.essentials["P1"]?.map(\.url), ["https://b.example/"])
        XCTAssertEqual(snapshot.spaces.first?.pinned.map(\.id), ["t1"], "a folder without tabs stays away")
    }

    func testEditWaitsForTheFolderAcrossARestart() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        // An unreadable sync: its folder is there, but nothing can be created.
        let hidden = root.appendingPathComponent("hidden")
        try FileManager.default.moveItem(at: desktop.chain, to: hidden)
        let (_, replica) = try await engine.edit(account) { try $0.renameTab("t1", to: "Mine") }
        XCTAssertEqual(label(ArdiaView(replica: replica), "t1"), "Mine")
        try FileManager.default.moveItem(at: hidden, to: desktop.chain)
        XCTAssertNil(label(try desktop.read(), "t1"))

        _ = try await self.engine().sync(account, deviceName: "Phone")
        XCTAssertEqual(label(try desktop.read(), "t1"), "Mine")
    }

    /// The share sheet can't open the folder; the app carries its edits out.
    func testQueuedEditsGoOutWithTheNextSync() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        let queue = ArdiaStorage(uid: account.uid, in: storage)
        let edit = ArdiaQueuedEdit.addTab(
            key: "new", url: "https://n.example/", title: "New", profile: "P1", folder: nil, normal: false
        )
        try queue.enqueue(edit)
        try queue.enqueue(edit)
        try queue.enqueue(.moveBookmark(id: "gone", parent: "toolbar"))
        _ = try await engine.sync(account, deviceName: "Phone")
        XCTAssertEqual(urls(try desktop.read().replica), ["https://a.example/", "https://n.example/"])
        XCTAssertTrue(queue.queued().isEmpty)
    }

    /// The screens show a queued tab at once, so it can be deleted before any
    /// sync, and then it must not come back.
    func testAQueuedTabCanBeDeletedBeforeTheNextSync() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        let queue = ArdiaStorage(uid: account.uid, in: storage)
        try queue.enqueue(.addTab(
            key: "new", url: "https://n.example/", title: "New", profile: "P1", folder: nil, normal: false
        ))
        let (_, replica) = try await engine.edit(account) { $0.deleteTab("new") }
        XCTAssertEqual(urls(replica), ["https://a.example/"])
        XCTAssertTrue(queue.queued().isEmpty)
        _ = try await engine.sync(account, deviceName: "Phone")
        XCTAssertEqual(urls(try desktop.read().replica), ["https://a.example/"])
    }

    /// It shows up at the top of the Ardia Bookmarks page, not in a folder.
    func testBookmarkWithoutAFolderGoesIntoTheBar() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        for (key, parent) in [("b1", nil), ("b2", "mobile")] as [(String, String?)] {
            _ = try await engine.edit(account) {
                try $0.addBookmark(key: key, url: "https://\(key).example/", title: key, parent: parent)
            }
        }
        let roots = try desktop.read().bookmarks()
        XCTAssertEqual(roots.first { $0.id == "toolbar" }?.children.map(\.id), ["b1", "b2"])
        XCTAssertEqual(roots.first { $0.id == "unfiled" }?.children.count, 0)
    }

    func testTabsGoBothWays() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        let device = try await engine.sync(account, deviceName: "Phone").replica.device
        _ = try await engine.edit(account) { try $0.send(url: "https://s.example/", title: "S", to: "mac") }
        let sent = try desktop.read().scope(ofProfile: "P1").live("send:")
        XCTAssertEqual(sent.values.first?["to"]?.string, "mac")

        desktop.put([
            "u": .string("https://r.example/"), "t": .string("R"), "to": .string(device),
            "from": .string("mac"), "at": .number(FakeArdiaDesktop.now)
        ], "send:x")
        try desktop.write()
        let arrivals = ArdiaView(replica: try await engine.sync(account, deviceName: "Phone").replica).arrivals()
        XCTAssertEqual(arrivals.map(\.url), ["https://r.example/"])
        let (_, after) = try await engine.edit(account) { editor in arrivals.forEach { editor.acknowledge($0) } }
        XCTAssertTrue(ArdiaView(replica: after).arrivals().isEmpty)
    }

    // MARK: Leaving

    func testLeavingTakesThePhoneOffTheListAndDeletesTheCopy() async throws {
        let engine = engine()
        _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        _ = try await engine.sync(account, deviceName: "Phone")
        await engine.leave(account)
        XCTAssertEqual(try desktop.devices(), ["mac"])
        XCTAssertEqual(storedFiles(), [])
        do {
            _ = try await engine.sync(account, deviceName: "Phone")
            XCTFail("a sign-in that ended must not sync")
        } catch let error as SyncError {
            guard case .notSignedIn = error else {
                return XCTFail("expected SyncError.notSignedIn, got \(error)")
            }
            XCTAssertEqual(storedFiles(), [])
        } catch {
            XCTFail("expected SyncError.notSignedIn, got \(error)")
        }
    }

    func testLaunchRemovesOnlyWhatASignOutLeftBehind() async throws {
        let engine = engine()
        let other = ArdiaAccount(uid: "other", entropy: entropy)
        for account in [account, other] {
            _ = try await engine.join(account, folder: desktop.folder, deviceName: "Phone")
        }
        ArdiaStorage(uid: other.uid, in: storage).markEnded()
        await self.engine().clearLeftovers()
        XCTAssertNotNil(try ArdiaStorage(uid: account.uid, in: storage).loadReplica())
        XCTAssertNil(try ArdiaStorage(uid: other.uid, in: storage).loadReplica())
    }

    // MARK: The account

    func testAccountKeepsItsBrowser() throws {
        let saved = AccountSnapshot(
            email: "", uid: "u", sessionTokenHex: "", kBHex: "", browser: .ardia, ardiaEntropyHex: FxACrypto.hex(entropy)
        )
        let loaded = try JSONDecoder().decode(AccountSnapshot.self, from: JSONEncoder().encode(saved))
        XCTAssertEqual(loaded.browser, .ardia)
        XCTAssertEqual(loaded.ardia?.entropy, entropy)

        let old = Data(#"{"email":"a@b.c","uid":"u","sessionTokenHex":"aa","kBHex":"bb"}"#.utf8)
        let zen = try JSONDecoder().decode(AccountSnapshot.self, from: old)
        XCTAssertEqual(zen.browser, .zen)
        XCTAssertNil(zen.ardia)
    }
}
