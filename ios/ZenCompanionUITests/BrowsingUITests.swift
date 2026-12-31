import XCTest

/// The ways through the app everyone takes: the first launch, typing an
/// address, going back, the bar and the tab switcher, bookmarks and history,
/// private tabs, settings, a restart, a page's questions and the spaces.
@MainActor
final class BrowsingUITests: BrowserUITestCase {
    override func setUp() async throws {
        try await super.setUp()
        app.launchArguments += ["-tab_layout", "grid", "-browser_controls_mode", "standard"]
    }

    /// A page is replaced by a typed address, comes back with Back, and a
    /// tab swiped away in the switcher returns from the archive.
    func testTypingAnAddressGoingBackAndBringingAClosedTabBack() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        app.buttons["Page B"].firstMatch.tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        editor.typeText(server.pageC + "\n")
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForNonExistence(timeout: 8))
        XCTAssertTrue(app.buttons["2 open pages"].existsWithin(5), "The address opened in the same tab")
        // The page grows back to its full size first.
        Thread.sleep(forTimeInterval: 1.5)

        tapHittable("Back")
        XCTAssertTrue(app.textFields["Bottom input"].existsWithin(8), "Back leads to Page B")
        attach("back-on-page-b")

        app.buttons["2 open pages"].tap()
        XCTAssertTrue(app.buttons["Settings"].existsWithin(5), app.debugDescription)
        let card = try gridCard("Page A")
        card.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.5))
            .press(forDuration: 0.05, thenDragTo: card.coordinate(withNormalizedOffset: CGVector(dx: 1.3, dy: 0.5)))
        XCTAssertTrue(app.staticTexts["Page A"].firstMatch.waitForNonExistence(timeout: 8), app.debugDescription)
        attach("closed")

        app.buttons["Archive"].firstMatch.tap()
        let archived = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Page A'")).firstMatch
        XCTAssertTrue(archived.existsWithin(5), app.debugDescription)
        attach("archive")
        archived.tap()
        XCTAssertTrue(app.textFields["Top input"].existsWithin(8), app.debugDescription)
        XCTAssertTrue(app.buttons["2 open pages"].existsWithin(5), "The closed tab is open again")
    }

    /// The spaces slide in over the tab switcher and give the page back.
    func testTheSpacesComeAndGo() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        app.buttons["2 open pages"].tap()
        let spaces = app.buttons["Show spaces"].firstMatch
        XCTAssertTrue(spaces.existsWithin(5), app.debugDescription)
        spaces.tap()
        let back = app.buttons["Back to browser"].firstMatch
        XCTAssertTrue(back.existsWithin(5), app.debugDescription)
        attach("spaces")
        // What is left of the browser at the edge leads back to it.
        back.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        XCTAssertTrue(back.waitForNonExistence(timeout: 5), app.debugDescription)
        let card = app.staticTexts["Page A"].firstMatch
        XCTAssertTrue(card.existsWithin(5), app.debugDescription)
        card.tap()
        XCTAssertTrue(app.textFields["Top input"].existsWithin(8), app.debugDescription)
        attach("page-again")
    }

    /// A page a link opened in a new tab has no history: the swipe from the
    /// left edge ends it and brings its opener back, as the back button does.
    func testSwipingBackFromALinksNewTabReturnsToItsOpener() throws {
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = server.pageA
        app.launch()
        let link = app.links["New tab to C"]
        XCTAssertTrue(link.existsWithin(60))
        link.tap()
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)
        // The slide or load is over before the finger comes down.
        Thread.sleep(forTimeInterval: 1.5)

        // A short pull lets go again and the page stays.
        swipeFromLeftEdge(to: 0.2, holding: 0.3)
        Thread.sleep(forTimeInterval: 1)
        attach("stayed")
        XCTAssertTrue(app.staticTexts["Page C"].isHittable)

        swipeFromLeftEdge(to: 0.8, holding: 0)
        XCTAssertTrue(link.existsWithin(5), app.debugDescription)
        Thread.sleep(forTimeInterval: 1)
        attach("returned")
        XCTAssertTrue(link.isHittable)
        XCTAssertFalse(app.staticTexts["Page C"].exists)
    }

    /// Scrolled away, the bar is a small pill at the bottom edge. It keeps the
    /// bar's swipes, a tap opens it, and a swipe on it is never a tap.
    func testThePillKeepsTheBarsSwipes() throws {
        // Minimal mode has no pill.
        app.launchArguments += ["-browser_controls_mode", "standard"]
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        let more = app.buttons["More"]
        let pill = app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.frame.midX, dy: app.frame.maxY - 36))
        func foldBar() {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7))
                .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.3)))
            XCTAssertTrue(more.waitForNonExistence(timeout: 5), app.debugDescription)
            sleep(1)
        }

        foldBar()
        attach("pill")
        pill.tap()
        XCTAssertTrue(more.existsWithin(5), "A tap opens the bar")
        sleep(1)

        foldBar()
        pill.press(forDuration: 0.05, thenDragTo: pill.withOffset(CGVector(dx: 0, dy: -300)))
        XCTAssertTrue(app.buttons["Settings"].existsWithin(5), app.debugDescription)
        attach("pill-pulled-up")
        // The bar's address, faded out under the overview, has the same label.
        let card = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Page B"))
            .allElementsBoundByIndex.first { $0.frame.height > 100 }
        try XCTUnwrap(card, app.debugDescription).tap()
        XCTAssertTrue(app.buttons["Settings"].waitForNonExistence(timeout: 5), "The card opens its page")
        attach("back-on-page-b")

        XCTAssertFalse(more.exists, "The pull was no tap: the bar is still a pill")
        pill.press(forDuration: 0.05, thenDragTo: pill.withOffset(CGVector(dx: 195, dy: 0)))
        XCTAssertTrue(app.staticTexts["Page A"].existsWithin(5), app.debugDescription)
        XCTAssertTrue(more.existsWithin(5), "Page A was never scrolled: its bar is open")
        attach("pill-swiped-to-page-a")
    }

    /// A page is found in, bookmarked, opened from the bookmarks and from the
    /// history, and the bookmark goes again.
    func testFindingBookmarkingAndTheHistory() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        app.buttons["More"].tap()
        let find = app.buttons["Find on Page"]
        XCTAssertTrue(find.existsWithin(5), app.debugDescription)
        attach("page-menu")
        find.tap()
        XCTAssertTrue(app.keyboards.element.existsWithin(5), "Find on Page takes a word at once")
        app.typeText("local")
        XCTAssertTrue(
            app.staticTexts.matching(NSPredicate(format: "label CONTAINS '1 of 1'")).firstMatch.existsWithin(5),
            app.debugDescription
        )
        attach("found")
        app.buttons["find.doneButton"].tap()

        XCTAssertTrue(app.buttons["More"].existsWithin(5), app.debugDescription)
        app.buttons["More"].tap()
        // With the essentials on, Save asks which of the two.
        let direct = app.buttons["Add Bookmark"]
        if !direct.existsWithin(2) { app.buttons["Save"].firstMatch.tap() }
        XCTAssertTrue(direct.existsWithin(5), app.debugDescription)
        direct.tap()
        let save = app.buttons["Save Bookmark"]
        XCTAssertTrue(save.existsWithin(5), app.debugDescription)
        attach("bookmark-sheet")
        save.tap()
        XCTAssertTrue(save.waitForNonExistence(timeout: 5), app.debugDescription)

        // From another page the bookmark leads back to it.
        openSwitcher(count: 2)
        app.buttons["Show spaces"].firstMatch.tap()
        let bookmarks = app.buttons["Bookmarks"].firstMatch
        XCTAssertTrue(bookmarks.existsWithin(5), app.debugDescription)
        bookmarks.tap()
        // The bar beside the drawer names the same page.
        let list = app.buttons.matching(NSPredicate(format: "label == 'Page B' AND NOT value BEGINSWITH 'Connection'"))
        XCTAssertTrue(list.firstMatch.existsWithin(5), app.debugDescription)
        attach("bookmarks")
        XCTAssertEqual(list.allElementsBoundByIndex.filter { $0.frame.minX >= 0 }.count, 1, "Saved once")
        let saved = try XCTUnwrap(list.allElementsBoundByIndex.first { $0.frame.minX >= 0 }, app.debugDescription)
        saved.press(forDuration: 1.2)
        let delete = app.buttons["Delete"].firstMatch
        XCTAssertTrue(delete.existsWithin(5), app.debugDescription)
        delete.tap()
        Thread.sleep(forTimeInterval: 1.5)
        let after = list.allElementsBoundByIndex.filter { $0.frame.minX >= 0 }.count
        XCTAssertEqual(after, 0, "The bookmark is deleted")
        app.buttons["Back to browser"].firstMatch.tap()

        openHistory()
        let visit = visits(of: "/a").firstMatch
        XCTAssertTrue(visit.existsWithin(5), app.debugDescription)
        attach("history")
        visit.tap()
        XCTAssertTrue(app.textFields["Top input"].existsWithin(8), "The visit opens its page")
    }

    /// A private tab loads its page, is covered in the switcher and leaves
    /// nothing in the history.
    func testAPrivateTabLeavesNothingInTheHistory() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSwitcher(count: 2)
        app.buttons["New Page"].firstMatch.tap()
        let toggle = app.buttons["Private"].firstMatch
        XCTAssertTrue(toggle.existsWithin(6), app.debugDescription)
        toggle.tap()
        XCTAssertTrue(app.staticTexts["You’re browsing privately"].existsWithin(5), app.debugDescription)
        app.textViews.firstMatch.typeText(server.pageC + "\n")
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)
        attach("private-page")

        openSwitcher(count: 3)
        XCTAssertTrue(
            app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Private Tab'"))
                .firstMatch.existsWithin(5),
            app.debugDescription
        )
        attach("private-card")
        openHistory()
        XCTAssertTrue(visits(of: "/b").firstMatch.existsWithin(5), app.debugDescription)
        XCTAssertFalse(visits(of: "/c").firstMatch.exists, "The private page is not in the history")
        attach("history-without-it")
    }

    func testToolbarPreviewAndPageMenuEditor() {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSwitcher(count: 2)
        app.buttons["Settings"].tap()
        let title = "Customize Controls"
        let controls = app.buttons[title].firstMatch
        XCTAssertTrue(controls.existsWithin(5), app.debugDescription)
        attach("toolbar-settings-entry")
        controls.tap()
        XCTAssertTrue(app.navigationBars[title].existsWithin(5))
        let compact = app.buttons["Compact"]
        XCTAssertTrue(compact.existsWithin(5))
        compact.tap()
        XCTAssertTrue(compact.isSelected)
        attach("toolbar-compact")

        let edit = app.buttons["Edit Page Menu"].firstMatch
        XCTAssertTrue(edit.existsWithin(5))
        if !edit.isHittable { compact.swipeUp() }
        attach("page-menu-preview")
        edit.tap()
        let done = app.navigationBars["Edit Page Menu"].buttons["Done"].firstMatch
        XCTAssertTrue(done.existsWithin(5), app.debugDescription)
        attach("page-menu-editor")
        done.tap()
        XCTAssertTrue(edit.existsWithin(5))
        XCTAssertTrue(compact.isSelected)
    }

    /// The tabs and a changed setting are still there after the app was ended.
    func testTabsAndSettingsSurviveARestart() throws {
        // The switches below must come from the disk, not from the arguments.
        app.launchArguments = Array(app.launchArguments.dropLast(4))
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSwitcher(count: 2)
        openTabSettings()
        app.buttons["App Switcher"].tap()
        XCTAssertTrue(app.buttons["App Switcher"].isSelected)
        // Without a stored choice it would be the App Switcher again.
        app.buttons["Grid"].tap()
        XCTAssertTrue(app.buttons["Grid"].isSelected)
        XCTAssertFalse(app.buttons["App Switcher"].isSelected)
        attach("settings")

        restart()
        XCTAssertTrue(app.buttons["Settings"].existsWithin(60), "A cold start shows the tab switcher")
        attach("after-restart")
        XCTAssertTrue(app.staticTexts["Page A"].firstMatch.existsWithin(5), app.debugDescription)
        openCard("Page B")
        XCTAssertTrue(app.textFields["Bottom input"].existsWithin(10), "The kept tab loads its page")

        openSwitcher(count: 2)
        openTabSettings()
        XCTAssertTrue(app.buttons["Grid"].isSelected)
    }

    /// A page's questions reach the reader, and an address without a server
    /// shows the error in place of the page until another one is opened.
    func testAPagesQuestionsADownloadAndAnError() throws {
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = server.pageD
        app.launch()
        let ask = app.buttons["Ask"]
        XCTAssertTrue(ask.existsWithin(60), app.debugDescription)
        ask.tap()
        XCTAssertTrue(app.staticTexts["Really?"].existsWithin(5), app.debugDescription)
        attach("question")
        app.buttons["OK"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["answer true"].existsWithin(5), app.debugDescription)

        app.links["Get the file"].tap()
        let question = app.staticTexts["Download notes.bin?"]
        XCTAssertTrue(question.existsWithin(8), app.debugDescription)
        attach("download")
        app.buttons["Cancel"].firstMatch.tap()
        XCTAssertTrue(question.waitForNonExistence(timeout: 5))
        XCTAssertTrue(ask.existsWithin(5), "The page stays")

        // Giving up the download keeps the page's name in the bar.
        tapHittable("Page D")
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        let gone = try LocalPages()
        gone.stop()
        XCTAssertTrue(app.keyboards.firstMatch.existsWithin(5), app.debugDescription)
        editor.typeText(gone.pageA + "\n")
        let failed = app.staticTexts.matching(NSPredicate(format: "label CONTAINS '127.0.0.1' AND label CONTAINS 'responding'"))
        XCTAssertTrue(failed.firstMatch.existsWithin(15), app.debugDescription)
        attach("error")
        // The page underneath is one step back, also on a tab's first page.
        tapHittable("Back")
        XCTAssertTrue(failed.firstMatch.waitForNonExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["answer true"].exists, "The page as it was left")
        tapHittable("Page D")
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        XCTAssertTrue(app.keyboards.firstMatch.existsWithin(5), app.debugDescription)
        editor.typeText(server.pageC + "\n")
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)
    }

    /// The spaces of a synced computer, here the app's own sample account:
    /// its tabs and folders show, and another space is one tap away.
    func testTheSpacesOfAComputer() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openSwitcher(count: 2)
        app.buttons["Show spaces"].firstMatch.tap()
        let prompt = app.staticTexts["Spaces from your computer appear here"]
        XCTAssertTrue(prompt.existsWithin(5), app.debugDescription)
        attach("signed-out")
        // The way in for the store's reviewers.
        prompt.tap(withNumberOfTaps: 5, numberOfTouches: 1)

        // Signing in builds the home anew, on the tab switcher.
        let work = app.buttons["Work"].firstMatch
        if !work.existsWithin(8) {
            app.buttons["Show spaces"].firstMatch.tap()
        }
        XCTAssertTrue(work.existsWithin(5), app.debugDescription)
        work.tap()
        XCTAssertTrue(app.buttons["GitHub"].firstMatch.existsWithin(5), app.debugDescription)
        attach("work")
        app.buttons["Personal"].firstMatch.tap()
        let personal = app.buttons["ChatGPT"].firstMatch
        XCTAssertTrue(personal.existsWithin(5), app.debugDescription)
        XCTAssertTrue(personal.isHittable, "The other space is on screen")
        attach("personal")
    }

    /// The first launch leads through the onboarding, without an account,
    /// into a browser that takes an address.
    func testTheFirstLaunchLeadsIntoTheBrowser() throws {
        app.launchArguments += ["-showOnboarding"]
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = ""
        app.launch()
        let start = app.buttons["Let’s go"]
        XCTAssertTrue(start.existsWithin(60), app.debugDescription)
        attach("welcome")
        start.tap()
        // Every page has one of these ways on; the last one ends it.
        let finish = app.buttons["Start browsing"]
        for _ in 0..<10 where !finish.exists {
            let onward = ["Skip", "Not now", "Continue"].map { app.buttons[$0].firstMatch }
                .first { $0.exists && $0.isHittable }
            onward?.tap()
            _ = finish.waitForExistence(timeout: 1.5)
        }
        XCTAssertTrue(finish.exists, app.debugDescription)
        attach("last-page")
        finish.tap()
        XCTAssertTrue(finish.waitForNonExistence(timeout: 5), app.debugDescription)
        attach("after-onboarding")

        // The spaces come first; what is left of the browser leads to it.
        let browser = app.buttons["Back to browser"].firstMatch
        XCTAssertTrue(browser.existsWithin(5), app.debugDescription)
        browser.tap()
        XCTAssertTrue(browser.waitForNonExistence(timeout: 5), app.debugDescription)
        app.buttons["New Page"].firstMatch.tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        editor.typeText(server.pageA + "\n")
        XCTAssertTrue(app.staticTexts["Page A"].existsWithin(8), app.debugDescription)
        attach("first-page")
    }

    private func swipeFromLeftEdge(to end: CGFloat, holding: TimeInterval) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.002, dy: 0.5)).press(
            forDuration: 0.05,
            thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: end, dy: 0.5)),
            withVelocity: .default,
            thenHoldForDuration: holding
        )
    }

    private func openTabSettings() {
        app.buttons["Settings"].tap()
        let tabs = app.buttons["Tabs"].firstMatch
        XCTAssertTrue(tabs.existsWithin(5), app.debugDescription)
        tabs.tap()
        XCTAssertTrue(app.buttons["App Switcher"].existsWithin(5), app.debugDescription)
    }

    /// From the tab switcher through the archive.
    private func openHistory() {
        app.buttons["Archive"].firstMatch.tap()
        let history = app.buttons["History"].firstMatch
        XCTAssertTrue(history.existsWithin(5), app.debugDescription)
        history.tap()
        XCTAssertTrue(app.navigationBars["Browsing History"].existsWithin(5), app.debugDescription)
    }

    /// History rows of this run: every run has its own port.
    private func visits(of path: String) -> XCUIElementQuery {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "127.0.0.1:\(server.port)\(path)"))
    }
}
