#if DEBUG
import Foundation

/// Launch hooks for `ZenCompanionUITests`. Only active when the UI test runner
/// sets `TARA_UI_TEST`; with `TARA_UI_TEST_OPEN` (web addresses, one per line)
/// the app starts from no open pages and opens each in turn, leaving the last
/// one on screen. Both also work as launch arguments (`-TARA_UI_TEST 1`), for
/// tools that cannot set the environment.
@MainActor
enum UITestSupport {
    private static let activeKey = "TARA_UI_TEST"
    private static let openKey = "TARA_UI_TEST_OPEN"

    static var isActive: Bool {
        value(activeKey) == "1"
    }

    private static func value(_ key: String) -> String? {
        ProcessInfo.processInfo.environment[key] ?? UserDefaults.standard.string(forKey: key)
    }

    /// Runs at launch, before any store reads the disk.
    static func prepare() {
        guard isActive else { return }
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.removeItem(at: support.appendingPathComponent("OpenPages"))
        try? FileManager.default.removeItem(at: ClosedPagesStore.defaultFileURL)
    }

    /// Once the home screen is up: opens the pages the test asked for.
    static func run() async {
        guard isActive, let raw = value(openKey), !raw.isEmpty else { return }
        try? await Task.sleep(for: .milliseconds(600))
        for line in raw.split(separator: "\n") {
            guard let url = URL(string: String(line)) else { continue }
            LinkArrival.arrived.send(.page(IncomingLink(url: url)))
            try? await Task.sleep(for: .milliseconds(400))
            for _ in 0..<100 {
                if let page = OpenPagesStore.shared.pages.first(where: { $0.url == url }),
                   page.model.webView != nil, !page.model.isLoading {
                    break
                }
                try? await Task.sleep(for: .milliseconds(100))
            }
            try? await Task.sleep(for: .milliseconds(500))
        }
    }
}
#endif
