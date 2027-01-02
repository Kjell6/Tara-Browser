import XCTest

/// The hardware keyboard's shortcuts, pressed for real.
///
/// XCTest now and then loses a key before it reaches the app, so most are
/// pressed again until they show. It never delivers Esc; ⌘. is the same key to
/// the system.
@MainActor
final class KeyboardUITests: BrowserUITestCase {
    private func launch(layout: String = "grid", tabs: [String]? = nil) {
        app.launchArguments += ["-tab_layout", layout, "-browser_controls_mode", "standard"]
        if let tabs { app.launchEnvironment["TARA_UI_TEST_OPEN"] = tabs.joined(separator: "\n") }
        app.launch()
        XCTAssertTrue(pageB.existsWithin(60))
        // The app learns its shortcuts with the first key that goes down.
        press(.shift)
        Thread.sleep(forTimeInterval: 1)
    }

    private func press(_ key: String, _ modifiers: XCUIElement.KeyModifierFlags = .command) {
        app.typeKey(key, modifierFlags: modifiers)
    }

    private func press(_ key: XCUIKeyboardKey, _ modifiers: XCUIElement.KeyModifierFlags = []) {
        app.typeKey(key, modifierFlags: modifiers)
    }

    private func press(
        _ key: String, _ modifiers: XCUIElement.KeyModifierFlags = .command, shows element: XCUIElement,
        line: UInt = #line
    ) {
        press(key, modifiers, until: { element.existsWithin(5) }, line: line)
    }

    private func press(
        _ key: String, _ modifiers: XCUIElement.KeyModifierFlags = .command, until done: () -> Bool,
        line: UInt = #line
    ) {
        for _ in 0..<4 {
            press(key, modifiers)
            if done() {
                // The next key comes once the animation is over.
                Thread.sleep(forTimeInterval: 1.2)
                return
            }
        }
        XCTFail(app.debugDescription, line: line)
    }

    private func escape(hides element: XCUIElement, line: UInt = #line) {
        press(".", until: { element.waitForNonExistence(timeout: 5) }, line: line)
    }

    private func enter(_ address: String, line: UInt = #line) {
        for _ in 0..<4 {
            editor.typeText(address)
            if editor.value as? String == address { return editor.typeText("\n") }
            press("a")
        }
        XCTFail(app.debugDescription, line: line)
    }

    private var left: String { XCUIKeyboardKey.leftArrow.rawValue }
    private var right: String { XCUIKeyboardKey.rightArrow.rawValue }
    private var tab: String { XCUIKeyboardKey.tab.rawValue }

    private var pageA: XCUIElement { app.textFields["Top input"] }
    private var pageB: XCUIElement { app.textFields["Bottom input"] }
    private var pageC: XCUIElement { app.staticTexts["Page C"] }
    private var editor: XCUIElement { app.textViews.firstMatch }
    /// Stands in the tab switcher only.
    private var switcher: XCUIElement { app.buttons["Settings"] }

    private func openPages(_ count: Int) -> XCUIElement { app.buttons["\(count) open pages"] }

    private func toggleSwitcher(until done: () -> Bool, line: UInt = #line) {
        // The key's character depends on the Mac's keyboard; on a German one it is #.
        for _ in 0..<3 {
            for key in ["\\", "#"] {
                press(key, [.command, .shift])
                if done() {
                    Thread.sleep(forTimeInterval: 1)
                    return
                }
            }
        }
        XCTFail(app.debugDescription, line: line)
    }

    func testOpeningClosingAndBringingBackATab() {
        launch()
        press("t", shows: editor)
        enter(server.pageC)
        XCTAssertTrue(pageC.existsWithin(8), app.debugDescription)
        XCTAssertTrue(openPages(3).existsWithin(5), app.debugDescription)
        Thread.sleep(forTimeInterval: 1.5)

        press("w", shows: openPages(2))
        XCTAssertTrue(pageB.existsWithin(5), app.debugDescription)

        press("t", [.command, .shift], shows: openPages(3))
        XCTAssertTrue(pageC.existsWithin(8), app.debugDescription)
    }

    func testEscapeEndsAnEmptyTabAndThePrivateOneOpensPrivate() {
        launch()
        press("n", [.command, .shift], shows: editor)
        XCTAssertTrue(app.staticTexts["You’re browsing privately"].exists, app.debugDescription)
        escape(hides: editor)
        XCTAssertTrue(pageB.existsWithin(5), app.debugDescription)
        XCTAssertTrue(openPages(2).existsWithin(5), app.debugDescription)
        press("l", shows: editor)
        escape(hides: editor)
        XCTAssertTrue(pageB.existsWithin(5), app.debugDescription)
    }

    func testControlTabSwitchesBackAndForthAndWrapsRound() {
        launch(tabs: [server.pageA, server.pageC, server.pageB])
        // Also with the page's own field focused.
        pageB.tap()
        press(tab, .control, shows: pageC)
        press(tab, .control, shows: pageA)
        // It goes round.
        press(tab, .control, shows: pageB)
        press(tab, [.control, .shift], shows: pageA)
        XCTAssertTrue(openPages(3).exists, "Switching opens no tab")
        // Once the order has settled, the tab before this one comes first.
        Thread.sleep(forTimeInterval: 4)
        press(tab, .control, shows: pageB)
    }

    func testBackForwardReloadFindAndHistory() {
        launch()
        press("l", shows: editor)
        enter(server.pageC)
        XCTAssertTrue(pageC.existsWithin(8), app.debugDescription)
        Thread.sleep(forTimeInterval: 1.5)
        press(left, shows: pageB)
        press(right, shows: pageC)
        press(left, shows: pageB)

        // While typing, ⌘ and an arrow move the caret.
        pageB.tap()
        pageB.typeText("abc")
        press(left, until: {
            pageB.typeText("x")
            return (pageB.value as? String)?.hasPrefix("x") == true
        })
        press(right)
        XCTAssertTrue(pageB.existsWithin(2), app.debugDescription)

        press("c", [.command, .shift], shows: app.staticTexts["Link Copied"])
        press("f", shows: app.searchFields.firstMatch)
        escape(hides: app.searchFields.firstMatch)
        press("r", until: { pageB.existsWithin(8) && (pageB.value as? String)?.hasPrefix("x") != true })
        press("y", until: { pageC.firstMatch.existsWithin(5) })
        attach("history")
    }

    func testClosingInASplitLeavesTheOtherHalf() {
        launch()
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].existsWithin(5), app.debugDescription)
        app.buttons["Split View"].tap()
        XCTAssertTrue(app.buttons["Page A"].existsWithin(5), app.debugDescription)
        app.buttons["Page A"].tap()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.existsWithin(8), app.debugDescription)
        XCTAssertTrue(pageA.existsWithin(5), app.debugDescription)
        pageB.tap()
        Thread.sleep(forTimeInterval: 1)
        press("w", until: { handle.waitForNonExistence(timeout: 5) })
        XCTAssertTrue(pageA.existsWithin(5), app.debugDescription)
        XCTAssertFalse(pageB.exists, app.debugDescription)
        XCTAssertTrue(app.buttons["1 open page"].existsWithin(5), app.debugDescription)
    }

    func testArrowsPickATabInTheGrid() {
        launch(tabs: [server.pageA, server.pageC, server.pageB])
        pickTabs()
    }

    func testArrowsPickATabInTheDeck() {
        launch(layout: "app_switcher", tabs: [server.pageA, server.pageC, server.pageB])
        pickTabs()
    }

    /// The cards stand A, C, B; B is on screen.
    private func pickTabs() {
        toggleSwitcher { switcher.existsWithin(5) }
        attach("nothing-marked")
        press(.leftArrow)
        Thread.sleep(forTimeInterval: 0.5)
        attach("marked-page-b")
        press(.leftArrow)
        Thread.sleep(forTimeInterval: 0.5)
        attach("marked-page-c")
        press("w")
        Thread.sleep(forTimeInterval: 1)
        attach("closed-page-c")
        for _ in 0..<3 { press(.leftArrow) }
        Thread.sleep(forTimeInterval: 0.5)
        attach("marked-page-a")
        press("\n", [], until: { switcher.waitForNonExistence(timeout: 5) })
        XCTAssertTrue(pageA.existsWithin(5), app.debugDescription)
        XCTAssertTrue(openPages(2).existsWithin(5), app.debugDescription)
        toggleSwitcher { switcher.existsWithin(5) }
        escape(hides: switcher)
        XCTAssertTrue(pageA.existsWithin(5), app.debugDescription)
    }
}
