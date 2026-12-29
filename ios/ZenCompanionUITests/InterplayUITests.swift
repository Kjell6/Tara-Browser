import XCTest

/// Features that get in each other's way: the page menu with tabs, split view
/// and a restart, links that arrive while something else is open, turning the
/// phone, and pages that fail and come back. Most of what broke in the app
/// broke between two features that each worked alone.
@MainActor
final class InterplayUITests: BrowserUITestCase {
    override func setUp() async throws {
        try await super.setUp()
        app.launchArguments += ["-tab_layout", "grid", "-browser_controls_mode", "standard"]
    }

    // MARK: - The page menu

    /// Zoom and desktop site belong to one tab: the other tab stays as it was,
    /// a link followed in the tab keeps them, and so does a restart.
    func testZoomAndDesktopSiteStayWithTheirTab() throws {
        launch()
        XCTAssertTrue(app.staticTexts["mobile site"].exists)
        openPageMenu()
        app.buttons["Zoom In"].tap()
        app.buttons["Zoom In"].tap()
        XCTAssertTrue(app.buttons["Reset page zoom"].existsWithin(3), "The menu stays open while zooming")
        flip("Request Desktop Site")
        closePageMenu()
        XCTAssertTrue(app.staticTexts["desktop site"].existsWithin(8), app.debugDescription)
        attach("zoomed-desktop")

        openSwitcher(count: 2)
        openCard("Page A")
        openPageMenu()
        XCTAssertTrue(app.buttons["100%"].existsWithin(3), "The other tab is not zoomed")
        XCTAssertFalse(isOn("Request Desktop Site"), "The other tab is still the phone's site")
        closePageMenu()

        restart()
        openCard("Page B")
        XCTAssertTrue(app.staticTexts["desktop site"].existsWithin(10), app.debugDescription)
        openPageMenu()
        XCTAssertTrue(app.buttons["Reset page zoom"].existsWithin(3), "The zoom is back after a restart")
        XCTAssertTrue(isOn("Request Desktop Site"))
        app.buttons["Reset page zoom"].tap()
        XCTAssertTrue(app.buttons["100%"].existsWithin(3))
        attach("after-restart")
    }

    /// Whatever the menu opens comes up, and afterwards the bar and the menu
    /// work again: the address, the downloads, the reader with Find, sharing.
    func testTheMenuGivesWayToWhatItOpens() throws {
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = server.pageE
        app.launch()
        XCTAssertTrue(app.staticTexts["Page E"].existsWithin(60))

        openPageMenu()
        app.buttons["Downloads"].tap()
        let downloads = app.navigationBars["Downloads"]
        XCTAssertTrue(downloads.existsWithin(5), app.debugDescription)
        attach("downloads")
        downloads.buttons.firstMatch.tap()
        XCTAssertTrue(downloads.waitForNonExistence(timeout: 5))

        openPageMenu()
        app.buttons["Share"].firstMatch.tap()
        let share = app.otherElements["ActivityListView"]
        XCTAssertTrue(share.existsWithin(10), app.debugDescription)
        attach("share")
        drag(from: CGVector(dx: 0.5, dy: 0.55), to: CGVector(dx: 0.5, dy: 0.99))
        XCTAssertTrue(share.waitForNonExistence(timeout: 5), app.debugDescription)
        // The menu stays under the share sheet, unless the same pull took it.
        Thread.sleep(forTimeInterval: 1)
        if app.buttons["Downloads"].exists { closePageMenu() }

        // The reader covers the page and goes again; Find still finds after it.
        openPageMenu()
        app.buttons["Reader"].tap()
        // The page stays underneath, so only the reader itself tells.
        let reader = app.scrollViews["Reader"]
        XCTAssertTrue(reader.existsWithin(8), app.debugDescription)
        attach("reader")
        openPageMenu()
        app.buttons["Reader"].tap()
        XCTAssertTrue(reader.waitForNonExistence(timeout: 5), app.debugDescription)
        openPageMenu()
        app.buttons["Find on Page"].tap()
        XCTAssertTrue(app.keyboards.element.existsWithin(5))
        app.typeText("navigation")
        attach("find")
        app.buttons["find.doneButton"].tap()

        // The address in the menu's own row leads to the editor.
        openPageMenu()
        tapHittable("Page E")
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.existsWithin(5), "The keyboard follows the menu going down")
        editor.typeText(server.pageC + "\n")
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)
        openPageMenu()
        attach("menu-on-new-page")
    }

    /// Blocking turned off for a site is off in its other tab too, survives
    /// going back in the menu, and can be turned on again from there.
    func testASitesSettingsHoldInItsOtherTab() throws {
        launch()
        openSiteSettings()
        // A run that broke off may have left it off.
        if !isOn("Block Ads and Trackers") { flip("Block Ads and Trackers") }
        flip("Block Ads and Trackers")
        XCTAssertFalse(isOn("Block Ads and Trackers"))
        app.buttons["Back"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Downloads"].existsWithin(5), app.debugDescription)
        closePageMenu()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(8), "The page is there again after reloading")

        openSwitcher(count: 2)
        openCard("Page A")
        openSiteSettings()
        XCTAssertFalse(isOn("Block Ads and Trackers"), "Same site, same setting")
        attach("other-tab")
        flip("Block Ads and Trackers")
        XCTAssertTrue(isOn("Block Ads and Trackers"))
    }

    /// In a split the menu acts on the half in use, and each page keeps its
    /// zoom when the halves swap and part.
    func testInASplitTheMenuActsOnTheHalfInUse() throws {
        launch()
        openPageMenu()
        app.buttons["Split View"].tap()
        let card = app.buttons["Page A"]
        XCTAssertTrue(card.existsWithin(5), app.debugDescription)
        card.tap()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.existsWithin(5), app.debugDescription)

        openPageMenu()
        app.buttons["Zoom In"].tap()
        XCTAssertTrue(app.buttons["Reset page zoom"].existsWithin(3))
        closePageMenu()
        attach("lower-zoomed")
        app.staticTexts["Bottom page local content"].tap()
        XCTAssertTrue(isActive("Page B"), app.debugDescription)
        openPageMenu()
        XCTAssertTrue(app.buttons["100%"].existsWithin(3), "The upper half is not zoomed")

        app.buttons["Swap"].tap()
        XCTAssertTrue(app.buttons["Downloads"].waitForNonExistence(timeout: 5))
        openPageMenu()
        app.buttons["Separate Tabs"].tap()
        XCTAssertTrue(handle.waitForNonExistence(timeout: 5), app.debugDescription)
        openSwitcher(count: 2)
        openCard("Page A")
        openPageMenu()
        XCTAssertTrue(app.buttons["Reset page zoom"].existsWithin(3), "Page A kept its zoom")
        attach("page-a-alone")
    }

    /// "Keep Tab Open" holds against Close All, and what went is in the archive.
    func testCloseAllLeavesATabThatIsKeptOpen() throws {
        launch()
        openPageMenu()
        app.buttons["Keep Tab Open"].tap()
        XCTAssertTrue(app.buttons["Downloads"].waitForNonExistence(timeout: 5))
        openSwitcher(count: 2)
        app.buttons["Archive"].firstMatch.press(forDuration: 1.2)
        let closeAll = app.buttons["Close All"].firstMatch
        XCTAssertTrue(closeAll.existsWithin(5), app.debugDescription)
        closeAll.tap()
        XCTAssertTrue(app.staticTexts["Close all pages?"].existsWithin(5), app.debugDescription)
        attach("question")
        app.buttons["Close All"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Page A"].firstMatch.waitForNonExistence(timeout: 5), app.debugDescription)
        openCard("Page B")
        XCTAssertTrue(app.textFields["Bottom input"].existsWithin(8), "The kept tab still works")
        XCTAssertTrue(app.buttons["1 open page"].exists, app.debugDescription)
        attach("kept")
    }

    // MARK: - Links from outside

    /// A link from another app is shown, whatever is open at that moment, and
    /// what was typed into a page before is still there afterwards.
    func testALinkArrivesOverWhateverIsOpen() throws {
        launch()
        let field = app.textFields["Bottom input"]
        field.tap()
        XCTAssertTrue(app.keyboards.element.existsWithin(5))
        field.typeText("half written")
        // A busy simulator can swallow the keys of a keyboard just up.
        if field.value as? String != "half written" { field.typeText("half written") }
        XCTAssertEqual(field.value as? String, "half written")
        arrive("over-keyboard", count: 3)
        // Now, while the page is awake: with more tabs open it is put to sleep.
        openSwitcher(count: 3)
        openCard("Page B")
        XCTAssertTrue(field.existsWithin(8), app.debugDescription)
        XCTAssertEqual(field.value as? String, "half written", "The page kept what was typed")

        openPageMenu()
        arrive("over-menu", count: 4)

        app.buttons["Page C"].firstMatch.tap()
        XCTAssertTrue(app.textViews.firstMatch.existsWithin(5), app.debugDescription)
        app.typeText("never sent")
        arrive("over-editor", count: 5)

        openSwitcher(count: 5)
        arrive("over-switcher", count: 6)

        openSwitcher(count: 6)
        app.buttons["Settings"].tap()
        XCTAssertTrue(app.buttons["Privacy & Blocking"].firstMatch.existsWithin(5), app.debugDescription)
        arrive("over-settings", count: 7)

        openSwitcher(count: 7)
        openCard("Page B")
        XCTAssertTrue(field.existsWithin(8), app.debugDescription)
    }

    // MARK: - Turning and leaving

    /// Turned sideways and back, and left for the home screen, an open menu,
    /// a half-typed address and the tab switcher are still what they were.
    func testTurningAndLeavingKeepWhatIsOpen() throws {
        addTeardownBlock { XCUIDevice.shared.orientation = .portrait }
        launch()
        openPageMenu()
        turnThereAndBack()
        XCTAssertTrue(app.buttons["Downloads"].existsWithin(5), "The menu is still open")
        leaveAndReturn()
        XCTAssertTrue(app.buttons["Zoom In"].existsWithin(5), app.debugDescription)
        app.buttons["Zoom In"].tap()
        XCTAssertTrue(app.buttons["Reset page zoom"].existsWithin(3), "The menu still works")
        closePageMenu()

        app.buttons["Page B"].firstMatch.tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        editor.typeText("half typed")
        turnThereAndBack()
        XCTAssertEqual(editor.value as? String, "half typed", app.debugDescription)
        attach("editor-after-turning")
        app.buttons.matching(NSPredicate(format: "identifier == 'xmark' AND label == 'Cancel'")).firstMatch.tap()

        openSwitcher(count: 2)
        turnThereAndBack()
        leaveAndReturn()
        attach("switcher-after-turning")
        openCard("Page A")
        XCTAssertTrue(app.textFields["Top input"].isHittable, app.debugDescription)
        openPageMenu()
    }

    /// A private tab and a group come back after a restart, each as it was,
    /// and the private page is still kept out of sight in the switcher.
    func testAGroupAndAPrivateTabSurviveARestart() throws {
        launch()
        openSwitcher(count: 2)
        let pageA = app.buttons["Page A"].firstMatch
        pageA.press(forDuration: 1.2)
        XCTAssertTrue(app.buttons["Add to group"].existsWithin(5), app.debugDescription)
        app.buttons["Add to group"].tap()
        app.buttons["New Group"].firstMatch.tap()
        XCTAssertTrue(card("New Group").existsWithin(5), app.debugDescription)
        app.buttons["New Page"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Private"].firstMatch.existsWithin(6), app.debugDescription)
        app.buttons["Private"].firstMatch.tap()
        app.textViews.firstMatch.typeText(server.pageC + "\n")
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)

        restart()
        XCTAssertTrue(app.buttons["Settings"].existsWithin(60))
        attach("after-restart")
        XCTAssertTrue(card("New Group").existsWithin(5), app.debugDescription)
        XCTAssertTrue(card("Private Tab").existsWithin(5), app.debugDescription)
        XCTAssertFalse(card("Page C").exists, "The switcher does not name the private page")
        card("Private Tab").tap()
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(10), app.debugDescription)
    }

    // MARK: - Pages that fail

    /// A server that is gone leaves the error with a bar and menu that work,
    /// and Reload brings the page back once the server is there again.
    func testAFailedPageComesBackWithReload() throws {
        launch()
        server.stop()
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Reload"].firstMatch.existsWithin(5), app.debugDescription)
        tapHittable("Reload")
        let failed = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'responding'")).firstMatch
        XCTAssertTrue(failed.existsWithin(15), app.debugDescription)
        attach("failed")
        openSwitcher(count: 2)
        openCard("Page A")
        XCTAssertTrue(app.textFields["Top input"].existsWithin(5), "The other tab is untouched")
        openSwitcher(count: 2)
        openCard("Page B")
        XCTAssertTrue(failed.existsWithin(5), app.debugDescription)

        try server.startAgain()
        openPageMenu()
        tapHittable("Reload")
        XCTAssertTrue(app.textFields["Bottom input"].existsWithin(10), app.debugDescription)
        XCTAssertFalse(failed.exists)
        attach("back")
    }

    // MARK: - Helpers

    private func launch() {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
    }

    private func openSiteSettings(line: UInt = #line) {
        openPageMenu(line: line)
        app.buttons["Site Settings"].tap()
        XCTAssertTrue(toggle("Block Ads and Trackers").existsWithin(5), app.debugDescription, line: line)
    }

    private func toggle(_ label: String) -> XCUIElement {
        app.switches.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
    }

    private func isOn(_ label: String) -> Bool {
        toggle(label).value as? String == "1"
    }

    /// The switch sits at the end of its row, which counts as one element.
    private func flip(_ label: String, line: UInt = #line) {
        let row = toggle(label)
        XCTAssertTrue(row.existsWithin(5), app.debugDescription, line: line)
        let before = row.value as? String
        row.coordinate(withNormalizedOffset: CGVector(dx: 1, dy: 0.5)).withOffset(CGVector(dx: -28, dy: 0)).tap()
        let end = Date().addingTimeInterval(5)
        while Date() < end, toggle(label).value as? String == before { usleep(200_000) }
        XCTAssertNotEqual(toggle(label).value as? String, before, label, line: line)
    }

    private func card(_ title: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", title)).firstMatch
    }

    private func isActive(_ title: String) -> Bool {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@ AND selected == true", title)).firstMatch.existsWithin(4)
    }

    /// Another app hands over Page C, at an address not open yet.
    private func arrive(_ name: String, count: Int, line: UInt = #line) {
        let page = "\(server.pageC)?\(name)".addingPercentEncoding(withAllowedCharacters: .alphanumerics)!
        XCUIDevice.shared.system.open(URL(string: "tara://open?url=\(page)")!)
        let pages = app.buttons["\(count) open pages"]
        XCTAssertTrue(pages.existsWithin(10), "\(name): \(app.debugDescription)", line: line)
        XCTAssertTrue(app.staticTexts["Page C"].firstMatch.existsWithin(8), name, line: line)
        attach(name)
        // That nothing covers it shows in the next step, which uses the bar.
        XCTAssertFalse(app.keyboards.element.exists, name, line: line)
    }

    private func turnThereAndBack() {
        XCUIDevice.shared.orientation = .landscapeLeft
        Thread.sleep(forTimeInterval: 1.5)
        attach("sideways")
        XCUIDevice.shared.orientation = .portrait
        Thread.sleep(forTimeInterval: 1.5)
    }

    private func leaveAndReturn() {
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1)
        app.activate()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 10))
    }
}
