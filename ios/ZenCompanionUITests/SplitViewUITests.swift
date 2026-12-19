import Network
import XCTest

/// Real interaction tests for the split view: two local pages in one tab, the
/// web content of both panes, the picker, the address editor and leaving the
/// split.
@MainActor
final class SplitViewUITests: XCTestCase {
    private var server: LocalPages!
    private var app: XCUIApplication!

    override func setUp() async throws {
        continueAfterFailure = false
        server = try LocalPages()
        app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", "(en)",
            "-AppleLocale", "en_US",
            "-didCompleteBrowserOnboarding", "YES",
            "-firstLaunchVersion", "2.1",
            "-whatsNewShownVersion", "2.1",
            "-didDismissSyncSetupHint", "YES",
            "-didRequestReview", "YES",
            "-didShowShareExtensionTip", "YES",
            "-shouldPresentStoreReview", "NO",
        ]
        app.launchEnvironment["TARA_UI_TEST"] = "1"
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = "\(server.pageA)\n\(server.pageB)"
    }

    override func tearDown() async throws {
        app?.terminate()
        server?.stop()
        server = nil
        app = nil
    }

    // MARK: - Tests

    func testSplitPagesAreUsableAndSearchFromPane() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitExcepting: do {
            app.buttons["More"].tap()
            XCTAssertTrue(app.buttons["Split View"].waitForExistence(timeout: 5))
            app.buttons["Split View"].tap()
            let card = app.buttons["Page A"]
            XCTAssertTrue(card.waitForExistence(timeout: 5))
            attach("picker")
            card.tap()
        }
        XCTAssertTrue(app.textFields["Bottom input"].waitForExistence(timeout: 8), app.debugDescription)
        XCTAssertTrue(app.buttons["Split handle"].exists)
        attach("split")

        // (a) The top pane (Page B) takes a touch: the first activates it, the
        // second focuses its field and typing goes into the site.
        let topField = app.textFields["Bottom input"]
        topField.tap()
        XCTAssertTrue(app.buttons["Page B"].waitForExistence(timeout: 4), "Top pane should become active")
        topField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "Keyboard should come up for the top field")
        topField.typeText("hello top")
        attach("top-typing")
        XCTAssertEqual(topField.value as? String, "hello top")
        dismissKeyboardIfNeeded()
        app.buttons["Echo B"].tap()
        XCTAssertTrue(app.staticTexts["hello top"].waitForExistence(timeout: 3), app.debugDescription)

        // (b) The bottom pane (Page A) does the same.
        let bottomField = app.textFields["Top input"]
        bottomField.tap()
        XCTAssertTrue(app.buttons["Page A"].waitForExistence(timeout: 4), "Bottom pane should become active")
        bottomField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "Keyboard should come up for the bottom field")
        bottomField.typeText("hello bottom")
        attach("bottom-typing")
        XCTAssertEqual(bottomField.value as? String, "hello bottom")
        dismissKeyboardIfNeeded()
        app.buttons["Echo A"].tap()
        XCTAssertTrue(app.staticTexts["hello bottom"].waitForExistence(timeout: 3), app.debugDescription)

        // (c) Searching from the top pane's address bar loads the result in
        // that pane and leaves the bottom page alone.
        app.staticTexts["Page B"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Page B"].waitForExistence(timeout: 4), "Top pane active for address search")
        app.buttons["Page B"].tap()
        let addressEditor = app.textViews.firstMatch
        XCTAssertTrue(addressEditor.waitForExistence(timeout: 5), app.debugDescription)
        attach("top-address-editor")
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        addressEditor.typeText(server.pageC)
        attach("top-address-typed")
        submitAddress()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].exists, "The bottom pane stays on Page A")
        attach("top-searched")
    }

    func testSeparateAndCloseHalf() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].waitForExistence(timeout: 5))
        app.buttons["Split View"].tap()
        let card = app.buttons["Page A"]
        XCTAssertTrue(card.waitForExistence(timeout: 5))
        card.tap()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        attach("split-before-separate")

        // (d1) Separate Tabs from the handle menu.
        app.buttons["Split handle"].press(forDuration: 1.2)
        let separate = app.buttons["Separate Tabs"]
        XCTAssertTrue(separate.waitForExistence(timeout: 4), app.debugDescription)
        separate.tap()
        XCTAssertTrue(waitForDisappearance(app.buttons["Split handle"], timeout: 4), "Split should end")
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), "Active bottom page stays on screen")
        attach("after-separate")

        // Make another split and close its bottom half by dragging the handle
        // past its end.
        let more = app.buttons["More"]
        XCTAssertTrue(more.waitForExistence(timeout: 4), app.debugDescription)
        more.tap()
        XCTAssertTrue(app.buttons["Split View"].waitForExistence(timeout: 5))
        app.buttons["Split View"].tap()
        let pageB = app.buttons["Page B"]
        XCTAssertTrue(pageB.waitForExistence(timeout: 5), app.debugDescription)
        pageB.tap()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        attach("split-before-drag-close")
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.93))
        start.press(forDuration: 0.15, thenDragTo: end)
        XCTAssertTrue(waitForDisappearance(handle, timeout: 5), "Dragging the handle past the end closes the bottom pane")
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), "The top page stays as the full tab")
        XCTAssertFalse(app.staticTexts["Page B"].exists, "The closed bottom page is gone")
        attach("after-handle-close")
    }


    func testBottomSearchAndCancelInPortrait() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(app.buttons["Page A"].waitForExistence(timeout: 5), "Bottom pane is active")
        attach("bottom-split")

        // Search from the bottom pane's address bar.
        app.buttons["Page A"].tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        attach("bottom-address-editor")
        editor.typeText(server.pageC)
        submitAddress()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page B"].exists, "The top pane stays on Page B")
        XCTAssertGreaterThan(app.staticTexts["Page C"].frame.midY, app.staticTexts["Page B"].frame.midY)
        attach("bottom-searched")

        // Cancelling the editor leaves the split exactly as it was.
        XCTAssertTrue(app.buttons["Page C"].waitForExistence(timeout: 4), app.debugDescription)
        app.buttons["Page C"].tap()
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        let cancel = app.buttons.matching(NSPredicate(format: "identifier == 'xmark' AND label == 'Cancel'")).firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 3), app.debugDescription)
        attach("bottom-address-cancel")
        cancel.tap()
        XCTAssertTrue(app.buttons["Page C"].waitForExistence(timeout: 4), app.debugDescription)
        XCTAssertTrue(app.buttons["Split handle"].exists, "Still one split")
        XCTAssertTrue(app.staticTexts["Page B"].exists)
        XCTAssertTrue(app.staticTexts["Page C"].exists)
        attach("bottom-after-cancel")
    }

    func testSplitAndSearchLandscape() throws {
        XCUIDevice.shared.orientation = .landscapeLeft
        addTeardownBlock { XCUIDevice.shared.orientation = .portrait }
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        let top = app.staticTexts["Page B"]
        let bottom = app.staticTexts["Page A"]
        XCTAssertTrue(top.exists)
        XCTAssertTrue(bottom.exists)
        XCTAssertLessThan(top.frame.midX, bottom.frame.midX, "Landscape puts the panes side by side")
        XCTAssertEqual(top.frame.midY, bottom.frame.midY, accuracy: 40)
        attach("landscape-split")

        // Typing in both panes works sideways too.
        let leftField = app.textFields["Bottom input"]
        leftField.tap()
        XCTAssertTrue(app.buttons["Page B"].waitForExistence(timeout: 4), "Left pane becomes active")
        leftField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        leftField.typeText("left")
        XCTAssertEqual(leftField.value as? String, "left")
        attach("landscape-left-typing")
        dismissKeyboardIfNeeded()
        let rightField = app.textFields["Top input"]
        rightField.tap()
        XCTAssertTrue(app.buttons["Page A"].waitForExistence(timeout: 4), "Right pane becomes active")
        rightField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        rightField.typeText("right")
        XCTAssertEqual(rightField.value as? String, "right")
        attach("landscape-right-typing")
        dismissKeyboardIfNeeded()

        // Search from the left pane's address bar.
        app.staticTexts["Page B"].tap()
        XCTAssertTrue(app.buttons["Page B"].waitForExistence(timeout: 4))
        app.buttons["Page B"].tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        attach("landscape-address-editor")
        editor.typeText(server.pageC)
        submitAddress()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].exists, "Right pane stays on Page A")
        XCTAssertLessThan(app.staticTexts["Page C"].frame.midX, app.staticTexts["Page A"].frame.midX)
        attach("landscape-searched-left")

        // Search from the right pane's address bar.
        app.staticTexts["Page A"].tap()
        XCTAssertTrue(app.buttons["Page A"].waitForExistence(timeout: 4))
        app.buttons["Page A"].tap()
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        editor.typeText(server.pageB)
        submitAddress()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page C"].exists, "Left pane stays on Page C")
        XCTAssertGreaterThan(app.staticTexts["Page B"].frame.midX, app.staticTexts["Page C"].frame.midX)
        attach("landscape-searched-right")
    }


    func testTabSwitcherClosingSplitAndOpeningAnotherTab() throws {
        app.launchArguments += ["-tab_layout", "grid"]
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = "\(server.pageA)\n\(server.pageB)\n\(server.pageC)"
        app.launch()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 20))

        // Split Page C with Page B; Page A stays an ordinary tab.
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].waitForExistence(timeout: 5))
        app.buttons["Split View"].tap()
        let cardB = app.buttons["Page B"]
        XCTAssertTrue(cardB.waitForExistence(timeout: 5), app.debugDescription)
        cardB.tap()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        attach("split-three-pages")

        // Open the tab switcher: the split is one card.
        app.buttons["3 open pages"].tap()
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page C · Page B"].waitForExistence(timeout: 4), app.debugDescription)
        attach("grid-with-split")

        // Close the split card from the switcher (the right-hand card).
        let closes = app.buttons.matching(NSPredicate(format: "label == 'Close page'")).allElementsBoundByIndex
        let close = closes.first(where: { $0.frame.midX > app.frame.midX }) ?? closes.first
        XCTAssertNotNil(close, app.debugDescription)
        let cardBefore = app.staticTexts["Page A"].firstMatch.frame
        attach("grid-before-close")
        close?.tap()
        XCTAssertTrue(waitForDisappearance(app.staticTexts["Page C · Page B"], timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), app.debugDescription)
        let cardAfter = app.staticTexts["Page A"].firstMatch.frame
        XCTAssertEqual(cardBefore.midX, cardAfter.midX, accuracy: 2, "The remaining card does not move while the split card closes")
        XCTAssertEqual(cardBefore.midY, cardAfter.midY, accuracy: 2, "The remaining card does not move while the split card closes")
        attach("grid-after-close")

        // Open the remaining tab from the switcher.
        app.staticTexts["Page A"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertFalse(app.staticTexts["Page C"].exists)
        attach("after-open-a")
    }


    func testScrollingAndLinksInBothPanes() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)

        // Bottom pane (Page A, active) scrolls under the finger.
        let bottomTitle = app.staticTexts["Page A"].firstMatch
        let bottomStart = bottomTitle.frame.minY
        let bottomFrom = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.72))
        let bottomTo = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.58))
        bottomFrom.press(forDuration: 0.05, thenDragTo: bottomTo)
        XCTAssertLessThan(bottomTitle.frame.minY, bottomStart - 10, "Bottom page scrolls")
        attach("bottom-scrolled")

        let bottomLink = app.links["Link to C"]
        XCTAssertTrue(bottomLink.waitForExistence(timeout: 3), app.debugDescription)
        if !bottomLink.isHittable {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7))
                .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.58)))
        }
        bottomLink.tap()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 8), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page B"].exists, "Top pane unchanged after bottom link")
        XCTAssertGreaterThan(app.staticTexts["Page C"].firstMatch.frame.midY, app.staticTexts["Page B"].firstMatch.frame.midY)
        attach("bottom-link-opened")

        // Top pane (Page B): activate, scroll and follow its own link.
        app.staticTexts["Page B"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Page B"].waitForExistence(timeout: 4), app.debugDescription)
        let topTitle = app.staticTexts["Page B"].firstMatch
        let topStart = topTitle.frame.minY
        let topFrom = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
        let topTo = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.16))
        topFrom.press(forDuration: 0.05, thenDragTo: topTo)
        XCTAssertLessThan(topTitle.frame.minY, topStart - 10, "Top page scrolls")
        attach("top-scrolled")
        // Back to the top where the link sits, then leave it a little higher
        // in the pane so the dock's swipe reach cannot take the tap.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.18))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.38)))
        Thread.sleep(forTimeInterval: 0.8)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.30))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.22)))
        Thread.sleep(forTimeInterval: 0.8)
        let topLink = app.links["Link on B"]
        XCTAssertTrue(topLink.waitForExistence(timeout: 3), app.debugDescription)
        topLink.tap()
        XCTAssertTrue(app.buttons["Page C"].waitForExistence(timeout: 8), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 8), app.debugDescription)
        attach("top-link-opened")
    }


    func testNewTabFromSplitOverview() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        app.buttons["2 open pages"].tap()
        let newPage = app.buttons["New Page"]
        XCTAssertTrue(newPage.waitForExistence(timeout: 5), app.debugDescription)
        attach("overview-from-split")
        newPage.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 6), "A new tab opens its search with the keyboard")
        XCTAssertTrue(waitForDisappearance(app.buttons["Split handle"], timeout: 5), "The split stage is gone once the new tab takes over")
        attach("new-tab-from-split")
    }

    // MARK: - Helpers

    private func attach(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func waitForDisappearance(_ element: XCUIElement, timeout: TimeInterval) -> Bool {
        let predicate = NSPredicate(format: "exists == false")
        let expectation = XCTNSPredicateExpectation(predicate: predicate, object: element)
        return XCTWaiter.wait(for: [expectation], timeout: timeout) == .completed
    }

    private func openSplitWithPageA() {
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].waitForExistence(timeout: 5))
        app.buttons["Split View"].tap()
        let card = app.buttons["Page A"]
        XCTAssertTrue(card.waitForExistence(timeout: 5), app.debugDescription)
        card.tap()
    }

    private func submitAddress() {
        let go = app.keyboards.buttons["Go"]
        if go.exists { go.tap(); return }
        let lower = app.keyboards.buttons["go"]
        if lower.exists { lower.tap(); return }
        app.keyboards.buttons["Return"].firstMatch.tap()
    }

    private func dismissKeyboardIfNeeded() {
        if app.keyboards.element.exists {
            let done = app.buttons["Done"]
            if done.exists, done.isHittable { done.tap() }
        }
    }
}

/// Serves the split tests' pages from the test runner on loopback.
private final class LocalPages: @unchecked Sendable {
    private(set) var port: UInt16 = 0
    var pageA: String { "http://127.0.0.1:\(port)/a" }
    var pageB: String { "http://127.0.0.1:\(port)/b" }
    var pageC: String { "http://127.0.0.1:\(port)/c" }
    private let listener: NWListener
    private let queue = DispatchQueue(label: "SplitViewUITests.LocalPages")

    init() throws {
        listener = try NWListener(using: .tcp, on: .any)
        let ready = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { [weak listener] state in
            if case .ready = state {
                self.port = listener?.port?.rawValue ?? 0
                ready.signal()
            }
        }
        listener.newConnectionHandler = { [weak self] connection in
            self?.accept(connection)
        }
        listener.start(queue: queue)
        guard ready.wait(timeout: .now() + 5) == .success, port > 0 else {
            throw NSError(domain: "LocalPages", code: 1, userInfo: [NSLocalizedDescriptionKey: "listener did not start"])
        }
    }

    func stop() {
        listener.cancel()
    }

    private func accept(_ connection: NWConnection) {
        connection.stateUpdateHandler = { [weak self, weak connection] state in
            guard let self, let connection else { return }
            switch state {
            case .ready:
                self.receive(connection, buffer: Data())
            case .failed, .cancelled:
                connection.cancel()
            default:
                break
            }
        }
        connection.start(queue: queue)
    }

    private func receive(_ connection: NWConnection, buffer: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 64 * 1024) { [weak self, weak connection] data, _, done, _ in
            guard let self, let connection else { return }
            var buffer = buffer
            if let data { buffer.append(data) }
            if buffer.range(of: Data("\r\n\r\n".utf8)) != nil {
                self.respond(connection, request: String(decoding: buffer, as: UTF8.self))
                return
            }
            if done {
                connection.cancel()
                return
            }
            self.receive(connection, buffer: buffer)
        }
    }

    private func respond(_ connection: NWConnection, request: String) {
        let path = request.split(separator: " ").dropFirst().first.map(String.init) ?? "/"
        let page: String
        switch path {
        case "/a": page = Self.htmlA
        case "/b": page = Self.htmlB
        case "/c": page = Self.htmlC
        default: page = Self.htmlA
        }
        let body = Data(page.utf8)
        let header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: \(body.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        connection.send(content: Data(header.utf8) + body, completion: .contentProcessed { _ in
            connection.cancel()
        })
    }

    private static let htmlA = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page A</title>
    <style>body{font-family:-apple-system;margin:0;padding:18px;background:#faf4e8;color:#222}input{font-size:18px;padding:10px;width:90%}#tall{height:1400px;background:linear-gradient(#faf4e8,#bcd)}button{font-size:18px;padding:10px 18px}</style></head>
    <body><h1>Page A</h1><p>Top page local content</p>
    <input id="fieldA" placeholder="Top input"><p><button onclick="document.getElementById('outA').textContent=document.getElementById('fieldA').value">Echo A</button></p><p id="outA">nothing yet</p>
    <p><a href="/c">Link to C</a></p>
    <div id="tall"></div></body></html>
    """

    private static let htmlB = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page B</title>
    <style>body{font-family:-apple-system;margin:0;padding:18px;background:#e8f4fa;color:#222}input{font-size:18px;padding:10px;width:90%}button{font-size:18px;padding:10px 18px}</style></head>
    <body><h1>Page B</h1><p>Bottom page local content</p>
    <input id="fieldB" placeholder="Bottom input"><p><button onclick="document.getElementById('outB').textContent=document.getElementById('fieldB').value">Echo B</button></p><p id="outB">nothing yet</p>
    <p><a href="/c">Link on B</a></p><div style="height:1400px"></div></body></html>
    """

    private static let htmlC = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page C</title></head><body><h1>Page C</h1><p>Searched page</p></body></html>
    """
}
