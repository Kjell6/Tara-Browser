import XCTest

/// What every UI test starts from: the app signed out, past its first launch,
/// with Page A and Page B open and Page B on screen.
@MainActor
class BrowserUITestCase: XCTestCase {
    var server: LocalPages!
    var app: XCUIApplication!

    override func setUp() async throws {
        continueAfterFailure = false
        // Whatever ran on this simulator before may have left it sideways.
        XCUIDevice.shared.orientation = .portrait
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

    func attach(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func drag(from start: CGVector, to end: CGVector) {
        app.coordinate(withNormalizedOffset: start).press(
            forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: end)
        )
    }

    // MARK: - Ways through the app

    func openSwitcher(count: Int, line: UInt = #line) {
        let pages = app.buttons["\(count) open pages"]
        XCTAssertTrue(pages.existsWithin(8), app.debugDescription, line: line)
        pages.tap()
        XCTAssertTrue(app.buttons["Settings"].existsWithin(5), app.debugDescription, line: line)
    }

    /// A tab in the grid. The address bar's button has the same name, so only
    /// something as big as a card counts.
    func gridCard(_ title: String, line: UInt = #line) throws -> XCUIElement {
        let cards = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", title))
        XCTAssertTrue(cards.firstMatch.existsWithin(5), app.debugDescription, line: line)
        return try XCTUnwrap(
            cards.allElementsBoundByIndex.first { $0.frame.height > 100 }, app.debugDescription, line: line
        )
    }

    func openCard(_ title: String, line: UInt = #line) {
        guard let card = try? gridCard(title, line: line) else { return }
        card.tap()
        XCTAssertTrue(app.buttons["Settings"].waitForNonExistence(timeout: 5), app.debugDescription, line: line)
    }

    /// The page menu is a sheet: its first row there means it is up.
    func openPageMenu(line: UInt = #line) {
        let more = app.buttons["More"].firstMatch
        XCTAssertTrue(more.existsWithin(8), app.debugDescription, line: line)
        more.tap()
        let first = app.buttons["Downloads"]
        XCTAssertTrue(first.existsWithin(5), app.debugDescription, line: line)
        // Still sliding up, a tap would land beside its row.
        var place = CGRect.null
        for _ in 0..<20 where first.frame != place {
            place = first.frame
            Thread.sleep(forTimeInterval: 0.15)
        }
    }

    /// A tap on the page above the menu, below the status bar: up there the
    /// system keeps taps to itself.
    func closePageMenu(line: UInt = #line) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.2)).tap()
        XCTAssertTrue(app.buttons["Downloads"].waitForNonExistence(timeout: 5), app.debugDescription, line: line)
    }

    /// For a name that more than one control has, some of them covered.
    func tapHittable(_ label: String, line: UInt = #line) {
        let all = app.buttons.matching(NSPredicate(format: "label == %@", label)).allElementsBoundByIndex
        // Once a keyboard was up, XCTest calls the whole bar covered, though
        // it takes taps: then the one that is on screen.
        let match = all.last { $0.isHittable } ?? all.last { app.frame.contains($0.frame) }
        guard let match else { return XCTFail("\(label): \(app.debugDescription)", line: line) }
        match.tap()
    }

    /// Ends the app and starts it again with what it kept on the disk.
    func restart() {
        XCUIDevice.shared.press(.home)
        _ = app.wait(for: .runningBackgroundSuspended, timeout: 10)
        app.terminate()
        // The hook would clear the open tabs.
        app.launchEnvironment = ["TARA_UI_TEST_RESTART": "1"]
        app.launch()
    }
}
