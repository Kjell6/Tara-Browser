import XCTest

@testable import ZenCompanion

/// The shared sources are part of this bundle too; the setup model works with
/// the app's own.
private typealias AppEngine = ZenCompanion.ArdiaEngine

final class ArdiaSetupModelTests: XCTestCase {
    private let entropy = Data((0..<32).map { UInt8($0) })
    private var root: URL!
    private var storage: URL!
    private var desktop: FakeArdiaDesktop!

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

    private func engine() -> AppEngine { AppEngine(container: storage, now: { FakeArdiaDesktop.now }) }

    private func storedFiles() -> [URL] {
        (FileManager.default.enumerator(at: storage, includingPropertiesForKeys: nil)?.compactMap { $0 as? URL } ?? [])
            .filter { !$0.hasDirectoryPath }
    }

    private actor Joining: ArdiaJoining {
        let engine: AppEngine
        private(set) var abandoned = 0

        init(_ engine: AppEngine) { self.engine = engine }

        func join(_ account: ZenCompanion.ArdiaAccount, folder: URL) async throws -> AppEngine.Outcome {
            try await engine.join(account, folder: folder, deviceName: "Phone")
        }

        func sync(_ account: ZenCompanion.ArdiaAccount) async throws -> AppEngine.Outcome {
            try await engine.sync(account, deviceName: "Phone", announces: false)
        }

        func abandon(_ account: ZenCompanion.ArdiaAccount) async {
            abandoned += 1
            await engine.abandon(account)
        }
    }

    @MainActor
    func testSetupConnects() async {
        let model = ArdiaSetupModel(joining: Joining(engine()), pause: {})
        XCTAssertFalse(model.canConnect)
        model.picked(.success(desktop.folder))
        XCTAssertEqual(model.folderName, "Ardia Sync")
        model.phrase = ZenCompanion.ArdiaPhrase.words(for: entropy).joined(separator: " ")
        XCTAssertTrue(model.canConnect)
        let snapshot = await model.connect()
        XCTAssertEqual(snapshot?.browser, .ardia)
        XCTAssertEqual(snapshot?.ardia?.entropy, entropy)
        XCTAssertNil(model.error)
    }

    @MainActor
    func testSetupExplainsWhatIsWrong() async throws {
        let joining = Joining(engine())
        let model = ArdiaSetupModel(joining: joining, mostTries: 2, pause: {})
        model.picked(.success(root.appendingPathComponent("storage")))
        model.phrase = "one two"
        let short = await model.connect()
        XCTAssertNil(short)
        XCTAssertNotNil(model.phraseError)

        model.phrase = ZenCompanion.ArdiaPhrase.words(for: entropy).joined(separator: " ")
        XCTAssertNil(model.phraseError)
        let wrong = await model.connect()
        XCTAssertNil(wrong)
        XCTAssertEqual(model.error, ZenCompanion.ArdiaSyncError.notASyncFolder.localizedDescription)

        // The folder is there, its files are not yet.
        let arriving = root.appendingPathComponent("arriving")
        try FileManager.default.createDirectory(
            at: arriving.appendingPathComponent(desktop.chain.lastPathComponent), withIntermediateDirectories: true
        )
        model.picked(.success(arriving))
        let early = await model.connect()
        XCTAssertNil(early)
        XCTAssertEqual(model.error, ZenCompanion.ArdiaSyncError.stillDownloading.localizedDescription)
        let abandoned = await joining.abandoned
        XCTAssertEqual(abandoned, 2)
        XCTAssertEqual(storedFiles(), [])
    }
}
