import WebKit
import XCTest

@testable import ZenCompanion

/// What a long press on Back and Forward lists, as Android's `PageHistoryTests`.
@MainActor
final class PageHistoryMenuTests: XCTestCase {
    private var directory: URL!

    override func setUpWithError() throws {
        directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws {
        try FileManager.default.removeItem(at: directory)
    }

    private func load(_ name: String, in webView: WKWebView) async throws {
        let file = directory.appendingPathComponent("\(name).html")
        try "<title>\(name)</title>\(name)".write(to: file, atomically: true, encoding: .utf8)
        webView.loadFileURL(file, allowingReadAccessTo: directory)
        try await settle(webView, at: name)
    }

    private func settle(_ webView: WKWebView, at title: String) async throws {
        for _ in 0..<200 {
            if webView.title == title, !webView.isLoading { return }
            try await Task.sleep(for: .milliseconds(50))
        }
        XCTFail("\(title) never loaded")
    }

    private func modelAtThirdOfThree() async throws -> (MiniBrowserModel, WKWebView) {
        let model = MiniBrowserModel(initialURL: nil)
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 300, height: 300))
        model.webView = webView
        for name in ["A", "B", "C"] { try await load(name, in: webView) }
        model.historyDidChange()
        return (model, webView)
    }

    func testBackAndForwardListTheNearestPageFirst() async throws {
        let (model, webView) = try await modelAtThirdOfThree()
        XCTAssertEqual(model.entriesBehind.map(\.title), ["B", "A"])
        XCTAssertTrue(model.entriesAhead.isEmpty)

        let oldest = try XCTUnwrap(model.entriesBehind.last)
        model.go(to: oldest)
        try await settle(webView, at: "A")
        model.historyDidChange()

        XCTAssertTrue(model.entriesBehind.isEmpty)
        XCTAssertEqual(model.entriesAhead.map(\.title), ["B", "C"])
    }

    func testAPageUnderAnErrorComesFirstAndIsShownAgain() async throws {
        let (model, webView) = try await modelAtThirdOfThree()
        model.loadDidFail(NSError(domain: NSURLErrorDomain, code: NSURLErrorTimedOut, userInfo: [
            NSURLErrorFailingURLErrorKey: URL(string: "https://down.example/")!,
        ]))
        XCTAssertNotNil(model.pageError)

        XCTAssertEqual(model.entriesBehind.map(\.title), ["C", "B", "A"])
        XCTAssertEqual(model.entriesBehind.first?.target, .reveal)

        model.go(to: model.entriesBehind[0])
        XCTAssertNil(model.pageError)
        XCTAssertEqual(webView.title, "C")
    }

    func testASleepingPageListsNothing() async throws {
        let (model, _) = try await modelAtThirdOfThree()
        model.sleep()
        XCTAssertTrue(model.entriesBehind.isEmpty)
    }

    func testLongTextStaysOnOneLine() {
        XCTAssertEqual(MenuText.fitted("Berlin", style: .body), "Berlin")
        let long = MenuText.fitted(String(repeating: "Brandenburg Gate ", count: 200), style: .body)
        XCTAssertTrue(long.hasPrefix("Brandenburg"))
        XCTAssertTrue(long.hasSuffix("…"))
        let width = (long as NSString).size(withAttributes: [.font: UIFont.preferredFont(forTextStyle: .body)]).width
        XCTAssertLessThanOrEqual(width, MenuText.width + 1)
        XCTAssertFalse(MenuText.fitted("Two\nlines", style: .body).contains("\n"))
    }
}
