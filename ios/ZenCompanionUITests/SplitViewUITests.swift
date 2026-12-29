import Network
import XCTest

/// The split view's own ways: making one and using both pages, its card in the
/// tab switcher, the handle, and the same sideways. What a split does to the
/// tabs is checked without the UI in `SplitViewTests`.
@MainActor
final class SplitViewUITests: BrowserUITestCase {
    // MARK: - Tests

    func testSplitPagesAreUsableAndSearchFromPane() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSplitExcepting: do {
            app.buttons["More"].tap()
            XCTAssertTrue(app.buttons["Split View"].existsWithin(5))
            app.buttons["Split View"].tap()
            let card = app.buttons["Page A"]
            XCTAssertTrue(card.existsWithin(5))
            attach("picker")
            card.tap()
        }
        XCTAssertTrue(app.textFields["Bottom input"].existsWithin(8), app.debugDescription)
        XCTAssertTrue(app.buttons["Split handle"].exists)
        attach("split")

        // (a) The top pane (Page B) takes a touch: the first touch both
        // activates it and focuses its field, and typing goes into the site.
        let topField = app.textFields["Bottom input"]
        topField.tap()
        XCTAssertTrue(app.keyboards.element.existsWithin(5), "First touch focuses the top field")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Top pane becomes active alongside the touch")
        topField.typeText("hello top")
        attach("top-typing")
        XCTAssertTrue(waitForValue(topField, "hello top"), "\(String(describing: topField.value))")
        dismissKeyboardIfNeeded()
        app.buttons["Echo B"].tap()
        XCTAssertTrue(app.staticTexts["hello top"].existsWithin(3), app.debugDescription)

        // (b) The bottom pane (Page A) does the same.
        let bottomField = app.textFields["Top input"]
        bottomField.tap()
        XCTAssertTrue(app.keyboards.element.existsWithin(5), "First touch focuses the bottom field")
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Bottom pane becomes active alongside the touch")
        bottomField.typeText("hello bottom")
        attach("bottom-typing")
        XCTAssertTrue(waitForValue(bottomField, "hello bottom"), "\(String(describing: bottomField.value))")
        dismissKeyboardIfNeeded()
        app.buttons["Echo A"].tap()
        XCTAssertTrue(app.staticTexts["hello bottom"].existsWithin(3), app.debugDescription)

        // (c) Searching from the top pane's address bar loads the result in
        // that pane and leaves the bottom page alone.
        app.staticTexts["Page B"].firstMatch.tap()
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Top pane active for address search")
        app.buttons["Page B"].tap()
        let addressEditor = app.textViews.firstMatch
        XCTAssertTrue(addressEditor.existsWithin(5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.existsWithin(5))
        assertEditorSitsOnTheKeyboard(addressEditor)
        attach("top-address-editor")
        addressEditor.typeText(server.pageC)
        attach("top-address-typed")
        submitAddress()
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].exists, "The bottom pane stays on Page A")
        attach("top-searched")
    }

    func testTabSwitcherClosingSplitAndOpeningAnotherTab() throws {
        app.launchArguments += ["-tab_layout", "grid"]
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = "\(server.pageA)\n\(server.pageB)\n\(server.pageC)"
        app.launch()
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(60))

        // Split Page C with Page B; Page A stays an ordinary tab.
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].existsWithin(5))
        app.buttons["Split View"].tap()
        let cardB = app.buttons["Page B"]
        XCTAssertTrue(cardB.existsWithin(5), app.debugDescription)
        cardB.tap()
        XCTAssertTrue(app.buttons["Split handle"].existsWithin(5), app.debugDescription)
        attach("split-three-pages")

        // Open the tab switcher: the split is one card.
        app.buttons["3 open pages"].tap()
        XCTAssertTrue(app.staticTexts["Page A"].existsWithin(5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page C · Page B"].existsWithin(4), app.debugDescription)
        attach("grid-with-split")

        // Close the split card from the switcher: a swipe takes a grid card away.
        let cardBefore = app.staticTexts["Page A"].firstMatch.frame
        attach("grid-before-close")
        let splitCard = app.staticTexts["Page C · Page B"].firstMatch
        splitCard.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.5))
            .press(forDuration: 0.05, thenDragTo: splitCard.coordinate(withNormalizedOffset: CGVector(dx: 1.1, dy: 0.5)))
        XCTAssertTrue(waitForDisappearance(app.staticTexts["Page C · Page B"], timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].existsWithin(4), app.debugDescription)
        let cardAfter = app.staticTexts["Page A"].firstMatch.frame
        XCTAssertEqual(cardBefore.midX, cardAfter.midX, accuracy: 2, "The remaining card does not move while the split card closes")
        XCTAssertEqual(cardBefore.midY, cardAfter.midY, accuracy: 2, "The remaining card does not move while the split card closes")
        attach("grid-after-close")

        // Open the remaining tab from the switcher.
        app.staticTexts["Page A"].firstMatch.tap()
        // The page's own field: the card carries the title, but no field.
        XCTAssertTrue(app.textFields["Top input"].existsWithin(5), app.debugDescription)
        XCTAssertFalse(app.staticTexts["Page C"].exists)
        attach("after-open-a")
    }

    /// Everything the handle answers to in one split: each launch costs more
    /// than the gestures themselves.
    func testHandleTapsAndSidewaysPulls() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.existsWithin(5), app.debugDescription)
        let pageA = app.staticTexts["Page A"].firstMatch
        let pageB = app.staticTexts["Page B"].firstMatch
        XCTAssertTrue(pageA.existsWithin(5))
        let center = handle.frame.midY
        XCTAssertLessThan(pageB.frame.midY, center)
        XCTAssertGreaterThan(pageA.frame.midY, center)

        // A long press shows no menu.
        handle.press(forDuration: 1.4)
        Thread.sleep(forTimeInterval: 0.4)
        XCTAssertFalse(app.buttons["Swap"].exists, "The handle has no long-press menu")
        XCTAssertFalse(app.buttons["Equal Size"].exists)
        XCTAssertFalse(app.buttons["Separate Tabs"].exists)
        attach("handle-long-press")

        // One tap does nothing.
        handle.tap()
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertLessThan(pageB.frame.midY, center, "A single tap leaves the panes alone")

        // A short pull springs back.
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 45, dy: 0)))
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertTrue(handle.exists, "A short pull keeps the split")
        XCTAssertEqual(handle.frame.midY, center, accuracy: 2)
        attach("sideways-short")

        // Two taps swap the panes.
        handle.doubleTap()
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline, pageA.frame.midY > center { Thread.sleep(forTimeInterval: 0.1) }
        XCTAssertLessThan(pageA.frame.midY, center, "Page A moved up")
        XCTAssertGreaterThan(pageB.frame.midY, center, "Page B moved down")
        XCTAssertEqual(handle.frame.midY, center, accuracy: 2, "The handle stayed in place")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "The active side stays the bottom one, now Page B")
        attach("double-tap-swapped")

        // A long pull ends the split.
        start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 130, dy: 0)))
        XCTAssertTrue(waitForDisappearance(handle, timeout: 5), "A long pull separates the tabs")
        XCTAssertTrue(pageB.existsWithin(4), "The active page stays on screen")
        XCTAssertFalse(pageA.exists)
        XCTAssertTrue(app.buttons["2 open pages"].existsWithin(4), "Both pages stay open")
        attach("sideways-separated")
    }

    func testLandscapeInactiveScrollResizeAndSeparate() throws {
        XCUIDevice.shared.orientation = .landscapeLeft
        addTeardownBlock { XCUIDevice.shared.orientation = .portrait }
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.existsWithin(5), app.debugDescription)

        // Scroll the inactive left pane on the first touch.
        let leftHeading = app.staticTexts["Page B"].firstMatch
        let leftStart = leftHeading.frame.minY
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.65))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.38)))
        XCTAssertLessThan(leftHeading.frame.minY, leftStart - 10, "Inactive left page scrolls on the first touch")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Left pane becomes active alongside the scroll")
        attach("landscape-inactive-scrolled")

        // Drag the handle from 15 pt left of the visible gap (inside the
        // left page's edge); the right page keeps its content anchored at
        // its left edge and stays at its scroll position.
        let rightField = app.textFields["Top input"]
        XCTAssertTrue(rightField.exists)
        let handleCenter0 = handle.frame.midX
        let rightOffset0 = rightField.frame.minX - (handleCenter0 + SplitGap.half)
        let leftY0 = leftHeading.frame.minY
        let start = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(
            dx: handleCenter0 - SplitGap.half - 15, dy: app.frame.midY
        ))
        start.press(forDuration: 0.15, thenDragTo: start.withOffset(CGVector(dx: -70, dy: 0)))
        Thread.sleep(forTimeInterval: 0.8)
        let handleCenter1 = handle.frame.midX
        XCTAssertLessThan(handleCenter1, handleCenter0 - 35, "A drag 15 pt left of the gap moves the handle")
        XCTAssertEqual(leftHeading.frame.minY, leftY0, accuracy: 3, "The left page did not scroll during the resize")
        let rightOffset1 = rightField.frame.minX - (handleCenter1 + SplitGap.half)
        XCTAssertEqual(rightOffset1, rightOffset0, accuracy: 3, "The right page keeps its scroll position at its left edge")
        attach("landscape-resized")

        // Pulled along the gap, the handle ends the split.
        let pull = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
        pull.press(forDuration: 0.1, thenDragTo: pull.withOffset(CGVector(dx: 0, dy: 130)))
        XCTAssertTrue(waitForDisappearance(handle, timeout: 5), "Pulling along the gap separates the tabs")
        XCTAssertTrue(leftHeading.existsWithin(4), "The active page stays on screen")
        attach("landscape-separated")
    }

    // MARK: - Helpers

    /// Both halves show their address, so only the active one's pane, which
    /// is marked as selected, tells them apart.
    private func waitForActive(_ title: String, timeout: TimeInterval) -> Bool {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@ AND selected == true", title))
            .firstMatch.existsWithin(timeout)
    }

    private func waitForDisappearance(_ element: XCUIElement, timeout: TimeInterval) -> Bool {
        !element.exists || element.waitForNonExistence(timeout: timeout)
    }

    /// The address editor is right above the keyboard, no hole between them.
    private func assertEditorSitsOnTheKeyboard(
        _ editor: XCUIElement, file: StaticString = #filePath, line: UInt = #line
    ) {
        Thread.sleep(forTimeInterval: 0.8)
        let gap = app.keyboards.element.frame.minY - editor.frame.maxY
        XCTAssertGreaterThan(gap, 0, "The editor is above the keyboard", file: file, line: line)
        // The keyboard's own row of suggestions may count as outside it.
        XCTAssertLessThan(gap, 90, "The editor sits on the keyboard", file: file, line: line)
    }

    /// A web field reports what was typed a moment after the last key.
    private func waitForValue(_ field: XCUIElement, _ value: String, timeout: TimeInterval = 5) -> Bool {
        if field.value as? String == value { return true }
        let typed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", value), object: field)
        return XCTWaiter().wait(for: [typed], timeout: timeout) == .completed
    }

    private func openSplitWithPageA() {
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].existsWithin(5))
        app.buttons["Split View"].tap()
        let card = app.buttons["Page A"]
        XCTAssertTrue(card.existsWithin(5), app.debugDescription)
        card.tap()
    }

    private func submitAddress() {
        for name in ["Go", "go", "Return"] {
            let key = app.keyboards.buttons[name].firstMatch
            // With a hardware keyboard the keys exist below the screen.
            if key.exists, app.frame.contains(key.frame) { key.tap(); return }
        }
        app.typeText("\n")
    }

    private func dismissKeyboardIfNeeded() {
        if app.keyboards.element.exists {
            let done = app.buttons["Done"]
            if done.exists, done.isHittable {
                done.tap()
                XCTAssertTrue(waitForDisappearance(app.keyboards.element, timeout: 5))
            }
        }
    }
}

/// Half of the split's 14 pt black gap between the panes.
private enum SplitGap {
    static let half: CGFloat = 7
}

/// Serves the UI tests' pages from the test runner on loopback.
final class LocalPages: @unchecked Sendable {
    private(set) var port: UInt16 = 0
    var pageA: String { "http://127.0.0.1:\(port)/a" }
    var pageB: String { "http://127.0.0.1:\(port)/b" }
    var pageC: String { "http://127.0.0.1:\(port)/c" }
    /// An article with a menu of its own, for the reader.
    var pageE: String { "http://127.0.0.1:\(port)/e" }
    /// Asks a question and offers a file.
    var pageD: String { "http://127.0.0.1:\(port)/d" }
    private var listener: NWListener
    private let queue = DispatchQueue(label: "SplitViewUITests.LocalPages")
    /// Keeps each connection alive until it is done; only touched on `queue`.
    private var connections: [ObjectIdentifier: NWConnection] = [:]

    init() throws {
        listener = try NWListener(using: .tcp, on: .any)
        try start()
    }

    /// After `stop()`: the same addresses answer again.
    func startAgain() throws {
        let parameters = NWParameters.tcp
        parameters.allowLocalEndpointReuse = true
        listener = try NWListener(using: parameters, on: NWEndpoint.Port(rawValue: port)!)
        try start()
    }

    private func start() throws {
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
        let id = ObjectIdentifier(connection)
        connections[id] = connection
        connection.stateUpdateHandler = { [weak self, weak connection] state in
            guard let self, let connection else { return }
            switch state {
            case .ready:
                self.receive(connection, buffer: Data())
            case .failed:
                connection.cancel()
            case .cancelled:
                self.connections[id] = nil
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
        let file = path.split(separator: "?").first.map(String.init) ?? path
        let page: String
        var type = "text/html; charset=utf-8"
        switch file {
        case "/a": page = Self.htmlA
        case "/b": page = Self.htmlB
        case "/c": page = Self.htmlC
        case "/d": page = Self.htmlD
        case "/e": page = Self.htmlE
        case "/notes.bin":
            page = "notes"
            type = "application/octet-stream\r\nContent-Disposition: attachment; filename=notes.bin"
        default: page = Self.htmlA
        }
        let body = Data(page.utf8)
        let header = "HTTP/1.1 200 OK\r\nContent-Type: \(type)\r\nContent-Length: \(body.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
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
    <p><a href="/c" target="_blank">New tab to C</a></p>
    <div id="tall"></div></body></html>
    """

    private static let htmlB = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page B</title>
    <style>body{font-family:-apple-system;margin:0;padding:18px;background:#e8f4fa;color:#222}input{font-size:18px;padding:10px;width:90%}button{font-size:18px;padding:10px 18px}</style></head>
    <body><h1>Page B</h1><p>Bottom page local content</p>
    <p id="site"></p><script>document.getElementById('site').textContent=/Mobile/.test(navigator.userAgent)?'mobile site':'desktop site'</script>
    <input id="fieldB" placeholder="Bottom input"><p><button onclick="document.getElementById('outB').textContent=document.getElementById('fieldB').value">Echo B</button></p><p id="outB">nothing yet</p>
    <p><a href="/c">Link on B</a></p><div style="height:1400px"></div></body></html>
    """

    private static let htmlC = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page C</title></head><body><h1>Page C</h1><p>Searched page</p></body></html>
    """

    private static let htmlD = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page D</title></head><body><h1>Page D</h1>
    <p><button onclick="document.getElementById('out').textContent='answer '+confirm('Really?')">Ask</button></p><p id="out">nothing yet</p>
    <p><a href="/notes.bin">Get the file</a></p></body></html>
    """

    private static let htmlE = """
    <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>Page E</title></head><body><nav><p>Page navigation</p></nav><article><h1>Page E</h1>
    \((1...8).map { "<p>Paragraph \($0) tells a story about a lighthouse, the boats that pass it at night, and the keeper who counts them, one after the other, until the morning comes and the lamp goes out again.</p>" }.joined())
    </article></body></html>
    """
}
