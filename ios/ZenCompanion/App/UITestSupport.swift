#if DEBUG
import Foundation
import WebKit

/// Launch hooks for `ZenCompanionUITests`. Only active when the UI test runner
/// sets `TARA_UI_TEST`; with `TARA_UI_TEST_OPEN` (web addresses, one per line)
/// the app starts from no open pages and opens each in turn, leaving the last
/// one on screen. `TARA_UI_TEST_SYNC` (a port) signs in a made-up account
/// whose Mozilla servers are the test's own. `TARA_UI_TEST_RESTART` keeps what
/// the test did so far. All also work as launch arguments (`-TARA_UI_TEST 1`),
/// for tools that cannot set the environment.
@MainActor
enum UITestSupport {
    private static let activeKey = "TARA_UI_TEST"
    private static let openKey = "TARA_UI_TEST_OPEN"
    private static let syncKey = "TARA_UI_TEST_SYNC"
    private static let restartKey = "TARA_UI_TEST_RESTART"

    /// The keys match `SyncServer` in `ZenCompanionUITests`.
    private static let testAccount = AccountSnapshot(
        email: "reader@example.com",
        uid: "ui-test",
        sessionTokenHex: String(repeating: "11", count: 32),
        kBHex: String(repeating: "22", count: 32)
    )

    static var isActive: Bool {
        value(activeKey) == "1"
    }

    private static func value(_ key: String) -> String? {
        ProcessInfo.processInfo.environment[key] ?? UserDefaults.standard.string(forKey: key)
    }

    /// Runs at launch, before any store reads the disk.
    static func prepare() {
        let syncPort = value(syncKey).flatMap(Int.init)
        // An account of the tests' own, also after a restart: one signed in on
        // this simulator is not touched, and no other start can knock at
        // Mozilla's door with the made-up one.
        if isActive || value(restartKey) == "1" { AccountStore.secureStore = TestAccountStore() }
        if let syncPort { AccountStore.transport = LoopbackTransport(port: syncPort) }
        guard isActive else { return }
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.removeItem(at: support.appendingPathComponent("OpenPages"))
        try? FileManager.default.removeItem(at: ClosedPagesStore.defaultFileURL)
        try? FileManager.default.removeItem(at: AppGroup.container.appendingPathComponent("bookmarks.json"))
        // What the test before was signed in with.
        AccountStore.clear()
        SpacesSyncService.deleteCachedSnapshot()
        BookmarksSyncService.clearCache()
        if syncPort != nil { try? AccountStore.save(testAccount) }
    }

    /// Stands in for the Keychain, which an unsigned simulator build has not.
    private final class TestAccountStore: AccountSecureStore {
        private let key = "TARA_UI_TEST_ACCOUNT"
        func read() -> Data? { UserDefaults.standard.data(forKey: key) }
        func write(_ data: Data) -> Bool {
            UserDefaults.standard.set(data, forKey: key)
            return true
        }
        func delete() { UserDefaults.standard.removeObject(forKey: key) }
    }

    /// Sends what is meant for Mozilla to the test's server on this Mac, with
    /// the address it was meant for in a header.
    private final class LoopbackTransport: SyncHTTPTransport {
        private let port: Int

        init(port: Int) { self.port = port }

        func send(_ request: SyncHTTPRequest) async throws -> SyncHTTPResponse {
            var headers = request.headers
            headers["X-Meant-For"] = request.url.absoluteString
            return try await URLSessionTransport.shared.send(SyncHTTPRequest(
                method: request.method,
                url: URL(string: "http://127.0.0.1:\(port)/")!,
                headers: headers,
                body: request.body
            ))
        }
    }

    /// Once the home screen is up: opens the pages the test asked for.
    static func run() async {
        guard isActive, let raw = value(openKey), !raw.isEmpty else { return }
        try? await Task.sleep(for: .milliseconds(600))
        for line in raw.split(separator: "\n") {
            guard let url = URL(string: String(line)) else { continue }
            LinkArrival.arrived.send(.page(IncomingLink(url: url)))
            // Before the navigation starts, isLoading is also false. Wait for
            // the local fixture's title so its tab is identifiable after the
            // next page takes the foreground, even on a busy simulator.
            for _ in 0..<100 {
                if let page = OpenPagesStore.shared.pages.first(where: { $0.url == url }),
                   let view = page.model.webView, view.url != nil,
                   !view.isLoading, !page.model.isLoading,
                   url.host != "127.0.0.1" || !page.model.pageTitle.isEmpty {
                    break
                }
                try? await Task.sleep(for: .milliseconds(100))
            }
        }
    }
}
#endif
