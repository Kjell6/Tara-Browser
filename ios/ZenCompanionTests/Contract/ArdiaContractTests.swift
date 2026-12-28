import Foundation
import XCTest

/// Applies the golden fixture `ardia-edits` step by step; the same steps run in
/// `ArdiaContractTests.kt`.
enum ArdiaFixtureEdits {
    static func merge(_ files: [String: [[String: String]]], into replica: inout ArdiaReplica, now: Double) {
        for (scope, list) in files {
            let parsed = list.compactMap { file in
                ArdiaFile(payload: Data(file["payload"]!.utf8)).map { (file["id"]!, $0) }
            }
            replica.merge(parsed, into: scope, now: now)
        }
    }

    /// What the edit answered, nil when it has no answer.
    static func apply(_ edit: [String: Any], to editor: inout ArdiaEditor) throws -> Bool? {
        let text = { (key: String) in edit[key] as? String }
        switch text("edit") {
        case "addTab":
            return try editor.addTab(
                key: text("key")!, url: text("url")!, title: text("title")!,
                profile: text("space")!, folder: text("folder"), normal: edit["normal"] as! Bool
            )
        case "pinTab": try editor.pinTab(text("key")!, profile: text("space")!)
        case "moveTab": try editor.moveTab(text("key")!, toFolder: text("folder"), profile: text("space")!)
        case "renameTab": try editor.renameTab(text("key")!, to: text("name"))
        case "deleteTab": editor.deleteTab(text("key")!)
        case "addBookmark":
            return try editor.addBookmark(
                key: text("key")!, url: text("url")!, title: text("title")!, parent: text("parent")
            )
        case "moveBookmark":
            let index = edit["index"] as! Int
            try editor.moveBookmark(text("id")!, to: text("parent")!, expecting: nil) { _ in index }
        case "renameBookmark": try editor.renameBookmark(text("id")!, to: text("title")!)
        case "deleteBookmark": try editor.deleteBookmark(text("id")!, expecting: text("url"))
        default: fatalError("unknown edit \(edit)")
        }
        return nil
    }
}

/// The golden fixtures in `shared/contract/fixtures/ardia/`: Ardia's own code
/// says what these files mean.
final class ArdiaContractTests: XCTestCase {
    // MARK: Keys

    func testKeysMatchArdias() throws {
        let fixture = ContractFixtures.json("ardia-keys")
        var keys: [String: ArdiaKeys] = [:]
        for sync in fixture["syncs"] as! [[String: Any]] {
            let phrase = sync["phrase"] as! String
            let entropy = try ArdiaPhrase.entropy(from: phrase)
            XCTAssertEqual(FxACrypto.hex(entropy), sync["entropyHex"] as? String)
            XCTAssertEqual(ArdiaPhrase.words(for: entropy).joined(separator: " "), phrase)
            let made = ArdiaKeys(entropy: entropy)
            XCTAssertEqual(made.chainTag, sync["chainTag"] as? String)
            for (scope, tag) in sync["scopeTags"] as! [String: String] {
                XCTAssertEqual(made.scopeTag(scope), tag, scope)
            }
            keys[sync["id"] as! String] = made
        }
        for file in fixture["files"] as! [[String: String]] {
            let made = keys[file["sync"]!]!
            let opened = try made.open(
                Data(base64Encoded: file["file"]!)!, scopeTag: made.scopeTag(file["scope"]!), fileID: file["id"]!
            )
            XCTAssertEqual(opened, Data(base64Encoded: file["payload"]!))
        }
        for file in fixture["damaged"] as! [[String: String]] {
            let made = keys[file["sync"]!]!
            XCTAssertThrowsError(try made.open(
                Data(base64Encoded: file["file"]!)!, scopeTag: made.scopeTag(file["scope"]!), fileID: file["id"]!
            ))
        }
    }

    func testSealedFileOpensOnlyWhereItBelongs() throws {
        let keys = ArdiaKeys(entropy: Data(repeating: 7, count: 32))
        let payload = Data("{\"v\":1}".utf8)
        let file = try keys.seal(payload, scopeTag: "scope", fileID: "file")
        XCTAssertEqual(try keys.open(file, scopeTag: "scope", fileID: "file"), payload)
        XCTAssertThrowsError(try keys.open(file, scopeTag: "scope", fileID: "other"))
        XCTAssertThrowsError(try keys.open(file.dropLast(), scopeTag: "scope", fileID: "file"))
        XCTAssertThrowsError(try ArdiaKeys(entropy: Data(repeating: 8, count: 32)).open(file, scopeTag: "scope", fileID: "file"))
    }

    func testPhraseTellsWhatIsWrong() throws {
        let phrase = ArdiaPhrase.words(for: Data((0..<32).map { UInt8($0) }))
        let numbered = phrase.enumerated().map { "\($0 + 1). \($1.uppercased())" }.joined(separator: "\n")
        XCTAssertEqual(try ArdiaPhrase.entropy(from: numbered), Data((0..<32).map { UInt8($0) }))
        XCTAssertThrowsError(try ArdiaPhrase.entropy(from: "one two")) {
            XCTAssertEqual($0 as? ArdiaPhraseError, .wordCount(2))
        }
        var typo = phrase
        typo[4] = "qqqqq"
        XCTAssertThrowsError(try ArdiaPhrase.entropy(from: typo.joined(separator: " "))) {
            XCTAssertEqual($0 as? ArdiaPhraseError, .unknownWord("qqqqq", position: 5))
        }
        var swapped = phrase
        swapped.swapAt(0, 1)
        XCTAssertThrowsError(try ArdiaPhrase.entropy(from: swapped.joined(separator: " "))) {
            XCTAssertEqual($0 as? ArdiaPhraseError, .checksum)
        }
    }

    // MARK: Merging and reading

    func testPositionsMatchArdias() {
        for item in ContractFixtures.cases("ardia-positions") {
            let input = (item["input"] as! [Any]).map { $0 as? String }
            XCTAssertEqual(ArdiaOrder.assignPositions(input), item["expect"] as! [String], "\(input)")
        }
    }

    func testSyncedFilesReadLikeInArdia() throws {
        for name in ["ardia-sync-1", "ardia-sync-2", "ardia-sync-3"] {
            let fixture = ContractFixtures.json(name)
            let files = fixture["files"] as! [String: [[String: String]]]
            let now = (fixture["now"] as! NSNumber).doubleValue
            var atOnce = ArdiaReplica(device: "me")
            ArdiaFixtureEdits.merge(files, into: &atOnce, now: now)
            check(atOnce, against: fixture["expect"] as! [String: Any], name)
            XCTAssertEqual(ArdiaReplica(encoded: try atOnce.encoded()), atOnce, "\(name) storage")

            // File by file, newest first: the folder hands them over in any order.
            var oneByOne = ArdiaReplica(device: "me")
            for (scope, list) in files {
                for file in list.reversed() {
                    ArdiaFixtureEdits.merge([scope: [file]], into: &oneByOne, now: now)
                }
            }
            check(oneByOne, against: fixture["expect"] as! [String: Any], "\(name) one by one")
        }
    }

    // MARK: Edits

    func testEditsReadLikeInArdia() throws {
        let fixture = ContractFixtures.json("ardia-edits")
        let now = (fixture["now"] as! NSNumber).doubleValue
        let files = fixture["files"] as! [String: [[String: String]]]
        var replica = ArdiaReplica(device: "me")
        ArdiaFixtureEdits.merge(files, into: &replica, now: now)
        var editor = ArdiaEditor(replica: replica, now: now)
        for edit in fixture["edits"] as! [[String: Any]] {
            if let failure = edit["fails"] as? String {
                XCTAssertThrowsError(try ArdiaFixtureEdits.apply(edit, to: &editor), "\(edit)") {
                    XCTAssertEqual("\($0)", failure)
                }
            } else {
                let answer = try ArdiaFixtureEdits.apply(edit, to: &editor)
                XCTAssertEqual(answer, (edit["isNormal"] ?? edit["isNew"]) as? Bool, "\(edit)")
            }
        }
        let expected = fixture["expect"] as! [String: Any]
        check(editor.replica, against: expected, "edited")
        let open = ArdiaView(replica: editor.replica).snapshot(now: Date()).spaces.first { $0.id == "P1" }?.tabs
        XCTAssertEqual(open?.map(Self.text), fixture["expectOpen"] as? [String])

        // What the edits write reads the same on a device that only has the files.
        var other = ArdiaReplica(device: "other")
        ArdiaFixtureEdits.merge(files, into: &other, now: now)
        for scope in editor.replica.scopes.keys {
            while let batch = editor.replica.scopes[scope]?.nextBatch(now: now) {
                let payload = try batch.payload(device: "me")
                other.merge([(batch.fileID, try XCTUnwrap(ArdiaFile(payload: payload)))], into: scope, now: now)
                editor.replica.scopes[scope]?.finish(batch, device: "me")
            }
        }
        check(other, against: expected, "written files")
    }

    func testTabsSavedTogetherReadLikeInArdia() throws {
        let fixture = ContractFixtures.json("ardia-save-tabs")
        let now = (fixture["now"] as! NSNumber).doubleValue
        for item in fixture["cases"] as! [[String: Any]] {
            let label = item["id"] as! String
            let input = item["input"] as! [String: Any], expected = item["expect"] as! [String: Any]
            let space = input["space"] as! String
            var replica = ArdiaReplica(device: "me")
            ArdiaFixtureEdits.merge(fixture["files"] as! [String: [[String: String]]], into: &replica, now: now)
            let before = replica.scopes["p:\(space)"]?.live("") ?? [:]
            var editor = ArdiaEditor(replica: replica, now: now)
            let save = TabsToSave(fixture: input["save"] as! [String: Any])

            // The second try after a lost answer changes nothing.
            for attempt in 1...2 {
                let isNormal = try editor.saveTabs(
                    save, profile: space, folder: input["folder"] as? String, normal: input["normal"] as! Bool
                )
                XCTAssertEqual(isNormal, expected["isNormal"] as? Bool, "\(label) \(attempt)")
                let changed = (editor.replica.scopes["p:\(space)"]?.live("") ?? [:]).filter { before[$0.key] != $0.value }
                XCTAssertEqual(
                    changed, (expected["records"] as! [String: Any]).mapValues { ArdiaJSON($0) }, "\(label) \(attempt)"
                )
                let shown = try XCTUnwrap(ArdiaView(replica: editor.replica).snapshot(now: Date()).space(id: space))
                XCTAssertEqual(shown.pinned.map(Self.text), expected["rows"] as? [String], "\(label) \(attempt)")
                XCTAssertEqual(shown.tabs.map(Self.text), expected["open"] as? [String], "\(label) \(attempt)")
            }
        }
    }

    // MARK: The fixtures' text form

    private func check(_ replica: ArdiaReplica, against expected: [String: Any], _ label: String) {
        let view = ArdiaView(replica: replica)
        let snapshot = view.snapshot(now: Date())
        XCTAssertEqual(snapshot.spaces.map(\.id), expected["order"] as! [String], label)
        let main = view.dataOwners.first?.id
        let tree = view.bookmarks()
        for (id, value) in expected["spaces"] as! [String: [String: Any]] {
            let label = "\(label) \(id)"
            guard let space = snapshot.space(id: id) else { XCTFail(label); continue }
            XCTAssertEqual(space.name, value["name"] as? String, label)
            XCTAssertEqual(snapshot.essentials[id]?.map(Self.text), value["tiles"] as? [String], label)
            XCTAssertEqual(space.pinned.map(Self.text), value["rows"] as? [String], label)
            let owner = value["dataOwner"] as! String
            XCTAssertEqual(view.dataOwner(of: id), owner, label)
            let bar = value["bar"] as! String, other = value["other"] as! String
            let prefix = owner == main ? "" : "\(owner)/"
            let roots = owner == main ? tree : tree.first { $0.id == prefix }?.children ?? []
            if roots.isEmpty {
                XCTAssertEqual(bar + other, "", label)
            } else {
                XCTAssertEqual(Self.text(roots[0].children, prefix), bar, label)
                XCTAssertEqual(Self.text(roots[1].children, prefix), other, label)
            }
            let visits = view.scope(ofProfile: owner).live("h:")
                .map { "\($0.key) \(Int($0.value["at"]?.number ?? 0))" }.sorted()
            let expectedVisits = (value["history"] as! [[Any]]).map { "\($0[0]) \(($0[1] as! NSNumber).intValue)" }.sorted()
            XCTAssertEqual(visits, expectedVisits, label)
        }
    }

    private static func text(_ tab: ZenTab) -> String {
        "\(tab.id)|\(tab.staticLabel ?? tab.title)|\(tab.url)|\(tab.icon ?? "-")"
    }

    private static func text(_ folder: ZenFolder) -> String {
        "\(folder.id)[\(folder.name):"
            + (folder.tabs.map(text) + (folder.subfolders ?? []).map(text)).joined(separator: ",") + "]"
    }

    private static func text(_ item: ZenItem) -> String {
        switch item {
        case .tab(let tab): text(tab)
        case .folder(let folder): text(folder)
        case .split: "split"
        }
    }

    private static func text(_ nodes: [BookmarkNode], _ prefix: String) -> String {
        nodes.map { node in
            "\(node.id.dropFirst(prefix.count))=\(node.title)"
                + (node.kind == .folder ? "{\(text(node.children, prefix))}" : ":\(node.url ?? "")")
        }.joined(separator: ",")
    }
}

extension TabsToSave {
    /// `save` in the fixtures `wire-save-tabs` and `ardia-save-tabs`.
    init(fixture: [String: Any]) {
        let folder = fixture["folder"] as? [String: String]
        self.init(
            folder: folder.map { Folder(id: $0["id"]!, name: $0["name"]!) },
            entries: (fixture["entries"] as! [[String: Any]]).map { entry in
                Entry(id: entry["id"] as! String, tabs: (entry["tabs"] as! [[String: String]]).map {
                    Tab(id: $0["id"]!, url: URL(string: $0["url"]!)!, title: $0["title"]!)
                })
            }
        )
    }
}
