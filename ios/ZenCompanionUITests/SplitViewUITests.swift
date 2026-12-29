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

    // MARK: - Tests

    /// A page a link opened in a new tab has no history: the swipe from the
    /// left edge ends it and brings its opener back, as the back button does.
    func testSwipingBackFromALinksNewTabReturnsToItsOpener() throws {
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = server.pageA
        app.launch()
        let link = app.links["New tab to C"]
        XCTAssertTrue(link.waitForExistence(timeout: 20))
        link.tap()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 8), app.debugDescription)
        // The slide or load is over before the finger comes down.
        Thread.sleep(forTimeInterval: 1.5)

        // A short pull lets go again and the page stays.
        swipeFromLeftEdge(to: 0.2, holding: 0.3)
        Thread.sleep(forTimeInterval: 1)
        attach("stayed")
        XCTAssertTrue(app.staticTexts["Page C"].isHittable)

        swipeFromLeftEdge(to: 0.8, holding: 0)
        XCTAssertTrue(link.waitForExistence(timeout: 5), app.debugDescription)
        Thread.sleep(forTimeInterval: 1)
        attach("returned")
        XCTAssertTrue(link.isHittable)
        XCTAssertFalse(app.staticTexts["Page C"].exists)
    }

    func testSwipingBackFromALinksNewTabInLandscape() throws {
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = server.pageA
        app.launch()
        let link = app.links["New tab to C"]
        XCTAssertTrue(link.waitForExistence(timeout: 20))
        link.tap()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 8), app.debugDescription)
        // The sensor housing on the left.
        XCUIDevice.shared.orientation = .landscapeLeft
        Thread.sleep(forTimeInterval: 2)
        attach("landscape")
        swipeFromLeftEdge(to: 0.8, holding: 0)
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page C"].waitForNonExistence(timeout: 5))
    }

    private func swipeFromLeftEdge(to end: CGFloat, holding: TimeInterval) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.002, dy: 0.5)).press(
            forDuration: 0.05,
            thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: end, dy: 0.5)),
            withVelocity: .default,
            thenHoldForDuration: holding
        )
    }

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

        // (a) The top pane (Page B) takes a touch: the first touch both
        // activates it and focuses its field, and typing goes into the site.
        let topField = app.textFields["Bottom input"]
        topField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "First touch focuses the top field")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Top pane becomes active alongside the touch")
        topField.typeText("hello top")
        attach("top-typing")
        XCTAssertTrue(waitForValue(topField, "hello top"), "\(String(describing: topField.value))")
        dismissKeyboardIfNeeded()
        app.buttons["Echo B"].tap()
        XCTAssertTrue(app.staticTexts["hello top"].waitForExistence(timeout: 3), app.debugDescription)

        // (b) The bottom pane (Page A) does the same.
        let bottomField = app.textFields["Top input"]
        bottomField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "First touch focuses the bottom field")
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Bottom pane becomes active alongside the touch")
        bottomField.typeText("hello bottom")
        attach("bottom-typing")
        XCTAssertTrue(waitForValue(bottomField, "hello bottom"), "\(String(describing: bottomField.value))")
        dismissKeyboardIfNeeded()
        app.buttons["Echo A"].tap()
        XCTAssertTrue(app.staticTexts["hello bottom"].waitForExistence(timeout: 3), app.debugDescription)

        // (c) Searching from the top pane's address bar loads the result in
        // that pane and leaves the bottom page alone.
        app.staticTexts["Page B"].firstMatch.tap()
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Top pane active for address search")
        app.buttons["Page B"].tap()
        let addressEditor = app.textViews.firstMatch
        XCTAssertTrue(addressEditor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        assertEditorSitsOnTheKeyboard(addressEditor)
        attach("top-address-editor")
        addressEditor.typeText(server.pageC)
        attach("top-address-typed")
        submitAddress()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].exists, "The bottom pane stays on Page A")
        attach("top-searched")
    }

    func testSeparateFromMenuAndByPullingShut() throws {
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

        // (d1) Separate Tabs from the split group in the page menu.
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Separate Tabs"].waitForExistence(timeout: 4), app.debugDescription)
        XCTAssertTrue(app.buttons["Swap"].exists)
        XCTAssertFalse(app.buttons["Equal Size"].exists)
        XCTAssertFalse(app.buttons["Split View"].exists, "The split card replaces Split View while in a split")
        attach("split-menu")
        app.buttons["Separate Tabs"].tap()
        XCTAssertTrue(waitForDisappearance(app.buttons["Split handle"], timeout: 4), "Split should end")
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), "Active bottom page stays on screen")
        attach("after-separate")

        // Make another split and pull its bottom half, the active one, shut:
        // both pages stay open and the top one fills the screen.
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
        attach("split-before-pull-shut")
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.93))
        start.press(forDuration: 0.15, thenDragTo: end)
        XCTAssertTrue(waitForDisappearance(handle, timeout: 5), "Pulling the bottom pane shut ends the split")
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), "The top page stays as the full tab")
        XCTAssertFalse(app.staticTexts["Page B"].exists, "The bottom page is a tab of its own now")
        XCTAssertTrue(app.buttons["2 open pages"].waitForExistence(timeout: 4), "Both pages stay open")
        attach("after-pull-shut")
    }


    func testBottomSearchAndCancelInPortrait() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(waitForActive("Page A", timeout: 5), "Bottom pane is active")
        attach("bottom-split")

        // Search from the bottom pane's address bar.
        app.buttons["Page A"].tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        assertEditorSitsOnTheKeyboard(editor)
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

        // Typing in both panes works sideways too, both on the first touch.
        let leftField = app.textFields["Bottom input"]
        leftField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "First touch focuses the left field")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Left pane becomes active alongside the touch")
        leftField.typeText("left")
        XCTAssertTrue(waitForValue(leftField, "left"), "\(String(describing: leftField.value))")
        attach("landscape-left-typing")
        dismissKeyboardIfNeeded()
        let rightField = app.textFields["Top input"]
        rightField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "First touch focuses the right field")
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Right pane becomes active alongside the touch")
        rightField.typeText("right")
        XCTAssertTrue(waitForValue(rightField, "right"), "\(String(describing: rightField.value))")
        attach("landscape-right-typing")
        dismissKeyboardIfNeeded()

        // Search from the left pane's address bar.
        tapPage(below: leftField)
        XCTAssertTrue(waitForActive("Page B", timeout: 4))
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
        tapPage(below: rightField)
        XCTAssertTrue(waitForActive("Page A", timeout: 4))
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

        // Close the split card from the switcher: a swipe takes a grid card away.
        let cardBefore = app.staticTexts["Page A"].firstMatch.frame
        attach("grid-before-close")
        let splitCard = app.staticTexts["Page C · Page B"].firstMatch
        splitCard.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.5))
            .press(forDuration: 0.05, thenDragTo: splitCard.coordinate(withNormalizedOffset: CGVector(dx: 1.1, dy: 0.5)))
        XCTAssertTrue(waitForDisappearance(app.staticTexts["Page C · Page B"], timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), app.debugDescription)
        let cardAfter = app.staticTexts["Page A"].firstMatch.frame
        XCTAssertEqual(cardBefore.midX, cardAfter.midX, accuracy: 2, "The remaining card does not move while the split card closes")
        XCTAssertEqual(cardBefore.midY, cardAfter.midY, accuracy: 2, "The remaining card does not move while the split card closes")
        attach("grid-after-close")

        // Open the remaining tab from the switcher.
        app.staticTexts["Page A"].firstMatch.tap()
        // The page's own field: the card carries the title, but no field.
        XCTAssertTrue(app.textFields["Top input"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertFalse(app.staticTexts["Page C"].exists)
        attach("after-open-a")
    }

    /// What acts on one page is not offered for a split, which is two.
    func testASplitCardsMenuOnlyConcernsTheWholeTab() throws {
        app.launchArguments += ["-tab_layout", "grid"]
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = "\(server.pageC)\n\(server.pageA)\n\(server.pageB)"
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        app.buttons["3 open pages"].tap()

        let split = app.staticTexts["Page B · Page A"].firstMatch
        XCTAssertTrue(split.waitForExistence(timeout: 5), app.debugDescription)
        split.press(forDuration: 1.2)
        let close = app.buttons["Close tab"].firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 5), app.debugDescription)
        attach("split-card-menu")
        // Pinning is offered: a split is pinned as one.
        for label in ["Share", "Save", "Bookmark", "Send to Device"] {
            XCTAssertFalse(app.buttons[label].exists, label)
        }
        close.tap()
        XCTAssertTrue(waitForDisappearance(split, timeout: 5), app.debugDescription)

        // An ordinary tab keeps them.
        app.staticTexts["Page C"].firstMatch.press(forDuration: 1.2)
        XCTAssertTrue(app.buttons["Share"].waitForExistence(timeout: 5), app.debugDescription)
        attach("page-card-menu")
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
        // Held at the end: with a fling the link may roll out of the pane.
        bottomFrom.press(forDuration: 0.05, thenDragTo: bottomTo, withVelocity: .default, thenHoldForDuration: 0.2)
        XCTAssertLessThan(bottomTitle.frame.minY, bottomStart - 10, "Bottom page scrolls")
        attach("bottom-scrolled")

        let bottomLink = app.links["Link to C"]
        XCTAssertTrue(bottomLink.waitForExistence(timeout: 3), app.debugDescription)
        if !bottomLink.isHittable {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7))
                .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.58)), withVelocity: .default, thenHoldForDuration: 0.2)
        }
        bottomLink.tap()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 8), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page B"].exists, "Top pane unchanged after bottom link")
        XCTAssertGreaterThan(app.staticTexts["Page C"].firstMatch.frame.midY, app.staticTexts["Page B"].firstMatch.frame.midY)
        attach("bottom-link-opened")

        // Top pane (Page B): activate, scroll and follow its own link.
        app.staticTexts["Page B"].firstMatch.tap()
        XCTAssertTrue(waitForActive("Page B", timeout: 4), app.debugDescription)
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
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.22)), withVelocity: .default, thenHoldForDuration: 0.2)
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

    /// The address pill is small in a split: the bar's pull and swipe start
    /// anywhere in the row between the two round buttons.
    func testBarGesturesStartBesideTheAddressPill() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)
        let pages = app.buttons["2 open pages"].frame
        let beside = app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: pages.maxX + 30, dy: pages.midY))

        beside.press(forDuration: 0.05, thenDragTo: beside.withOffset(CGVector(dx: 60, dy: -300)))
        // A card in the deck or a cell in the grid, whichever was used last;
        // only the deck's adds to its label that its tab is on screen.
        let card = app.buttons
            .matching(NSPredicate(format: "label BEGINSWITH %@", "Page B · Page A")).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)
        card.tap()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)

        let right = app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.buttons["More"].frame.minX - 30, dy: pages.midY))
        right.press(forDuration: 0.05, thenDragTo: right.withOffset(CGVector(dx: -230, dy: 0)))
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 6), "Past the last tab a swipe opens a new one")
    }

    /// Scrolled away, the bar is a small pill at the bottom edge. It keeps the
    /// bar's swipes, a tap opens it, and a swipe on it is never a tap.
    func testThePillKeepsTheBarsSwipes() throws {
        // Minimal mode has no pill.
        app.launchArguments += ["-browser_controls_mode", "standard"]
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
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
        XCTAssertTrue(more.waitForExistence(timeout: 5), "A tap opens the bar")
        sleep(1)

        foldBar()
        pill.press(forDuration: 0.05, thenDragTo: pill.withOffset(CGVector(dx: 0, dy: -300)))
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)
        attach("pill-pulled-up")
        // The bar's address, faded out under the overview, has the same label.
        let card = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Page B"))
            .allElementsBoundByIndex.first { $0.frame.height > 100 }
        try XCTUnwrap(card, app.debugDescription).tap()
        XCTAssertTrue(app.buttons["Settings"].waitForNonExistence(timeout: 5), "The card opens its page")
        sleep(1)
        attach("back-on-page-b")

        XCTAssertFalse(more.exists, "The pull was no tap: the bar is still a pill")
        pill.press(forDuration: 0.05, thenDragTo: pill.withOffset(CGVector(dx: 195, dy: 0)))
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(more.waitForExistence(timeout: 5), "Page A was never scrolled: its bar is open")
        attach("pill-swiped-to-page-a")
    }

    func testInactivePaneFirstTouchScrollsAndTypes() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Bottom pane starts active")

        // First touch on the inactive top pane's field focuses it and moves
        // the active bar there in the same touch.
        let topField = app.textFields["Bottom input"]
        topField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "Inactive field takes the first touch")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Top pane becomes active alongside the touch")
        topField.typeText("first")
        XCTAssertTrue(waitForValue(topField, "first"), "\(String(describing: topField.value))")
        attach("first-touch-types-inactive-top")
        dismissKeyboardIfNeeded()

        // Scroll the inactive bottom pane on the first touch.
        let bottomHeading = app.staticTexts["Page A"].firstMatch
        let bottomStart = bottomHeading.frame.minY
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.72))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.58)))
        XCTAssertLessThan(bottomHeading.frame.minY, bottomStart - 10, "Inactive bottom page scrolls on the first touch")
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Bottom pane becomes active alongside the scroll")
        attach("first-touch-scrolls-inactive-bottom")

        // Scroll the now-inactive top pane on the first touch.
        let topHeading = app.staticTexts["Page B"].firstMatch
        let topStart = topHeading.frame.minY
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.34))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.20)))
        XCTAssertLessThan(topHeading.frame.minY, topStart - 10, "Inactive top page scrolls on the first touch")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Top pane becomes active alongside the scroll")
        attach("first-touch-scrolls-inactive-top")
    }

    func testHandleHitTargetAndResizeKeepsContentStill() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)

        // Scroll both pages a little so a reset would be visible.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.34))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.22)))
        Thread.sleep(forTimeInterval: 0.6)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.80))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.70)))
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Bottom pane active")

        let topField = app.textFields["Bottom input"]
        let bottomField = app.textFields["Top input"]
        XCTAssertTrue(topField.exists)
        XCTAssertTrue(bottomField.exists)
        let handleCenter0 = handle.frame.midY
        let topY0 = topField.frame.minY
        let bottomOffset0 = bottomField.frame.minY - (handleCenter0 + SplitGap.half)
        attach("resize-before")

        // Start 15 pt below the visible gap, in the lower page's edge: the
        // drag must move the split, not scroll the page under it.
        let below = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(
            dx: app.frame.midX, dy: handleCenter0 + SplitGap.half + 15
        ))
        below.press(forDuration: 0.15, thenDragTo: below.withOffset(CGVector(dx: 0, dy: 60)))
        Thread.sleep(forTimeInterval: 0.8)
        let handleCenter1 = handle.frame.midY
        XCTAssertGreaterThan(handleCenter1, handleCenter0 + 30, "A drag 15 pt below the gap moves the handle")
        XCTAssertEqual(topField.frame.minY, topY0, accuracy: 3, "The upper page stayed at its scroll position")
        let bottomOffset1 = bottomField.frame.minY - (handleCenter1 + SplitGap.half)
        XCTAssertEqual(bottomOffset1, bottomOffset0, accuracy: 3, "The lower page stayed at its scroll position")
        attach("resize-drag-below-gap")

        // Start 15 pt above the visible gap, in the upper page's edge: same.
        let above = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(
            dx: app.frame.midX, dy: handleCenter1 - SplitGap.half - 15
        ))
        above.press(forDuration: 0.15, thenDragTo: above.withOffset(CGVector(dx: 0, dy: 40)))
        Thread.sleep(forTimeInterval: 0.8)
        let handleCenter2 = handle.frame.midY
        XCTAssertGreaterThan(handleCenter2, handleCenter1 + 15, "A drag 15 pt above the gap moves the handle")
        XCTAssertEqual(topField.frame.minY, topY0, accuracy: 3, "The upper page did not scroll during the second resize")
        let bottomOffset2 = bottomField.frame.minY - (handleCenter2 + SplitGap.half)
        XCTAssertEqual(bottomOffset2, bottomOffset0, accuracy: 3, "The lower page did not scroll during the second resize")
        attach("resize-drag-above-gap")

        // Dragged back near the middle, the handle lands on the half.
        let back = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(
            dx: app.frame.midX, dy: handleCenter2
        ))
        back.press(forDuration: 0.15, thenDragTo: back.withOffset(CGVector(dx: 0, dy: handleCenter0 - handleCenter2)))
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertEqual(handle.frame.midY, handleCenter0, accuracy: 4, "The handle snaps to the half split")
        attach("resize-back-to-half")
    }

    func testSwapFromMenuAndBothPagesKeepWorking() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))

        // Out of a split the page menu has Split View in its own group and no
        // split actions.
        app.buttons["More"].tap()
        let splitView = app.buttons["Split View"]
        XCTAssertTrue(splitView.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertFalse(app.buttons["Swap"].exists)
        XCTAssertFalse(app.buttons["Equal Size"].exists)
        XCTAssertFalse(app.buttons["Separate Tabs"].exists)
        attach("menu-out-of-split")
        splitView.tap()
        let card = app.buttons["Page A"]
        XCTAssertTrue(card.waitForExistence(timeout: 5), app.debugDescription)
        card.tap()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Page A starts active in the bottom pane")

        // In a split the same card offers Swap and Separate Tabs.
        app.buttons["More"].tap()
        let swap = app.buttons["Swap"]
        XCTAssertTrue(swap.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertFalse(app.buttons["Equal Size"].exists)
        XCTAssertTrue(app.buttons["Separate Tabs"].exists)
        XCTAssertFalse(app.buttons["Split View"].exists, "Split View is replaced by the split actions")
        attach("menu-in-split")
        swap.tap()

        let topHeading = app.staticTexts["Page A"].firstMatch
        let bottomHeading = app.staticTexts["Page B"].firstMatch
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline {
            if topHeading.exists, bottomHeading.exists,
               topHeading.frame.midY < bottomHeading.frame.midY {
                break
            }
            Thread.sleep(forTimeInterval: 0.1)
        }
        let topY = topHeading.exists ? topHeading.frame.midY : .infinity
        let bottomY = bottomHeading.exists ? bottomHeading.frame.midY : -.infinity
        XCTAssertLessThan(topY, bottomY, "Swap moves Page A to the upper pane")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "The active side stays the bottom one, now Page B")
        attach("swap-after")

        // Both pages work after the swap, each on the first touch.
        let topField = app.textFields["Top input"]
        topField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "Upper page takes the first touch after swap")
        XCTAssertTrue(waitForActive("Page A", timeout: 4), "Upper page becomes active on the first touch")
        topField.typeText("after swap top")
        XCTAssertTrue(waitForValue(topField, "after swap top"), "\(String(describing: topField.value))")
        attach("swap-type-top")
        dismissKeyboardIfNeeded()

        let bottomField = app.textFields["Bottom input"]
        bottomField.tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5), "Lower page takes the first touch after swap")
        XCTAssertTrue(waitForActive("Page B", timeout: 4), "Lower page becomes active on the first touch")
        bottomField.typeText("after swap bottom")
        XCTAssertTrue(waitForValue(bottomField, "after swap bottom"), "\(String(describing: bottomField.value))")
        attach("swap-type-bottom")
        dismissKeyboardIfNeeded()
    }

    func testLongPressHandleShowsNoMenu() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        handle.press(forDuration: 1.4)
        Thread.sleep(forTimeInterval: 0.4)
        XCTAssertFalse(app.buttons["Swap"].exists, "The handle has no long-press menu")
        XCTAssertFalse(app.buttons["Equal Size"].exists)
        XCTAssertFalse(app.buttons["Separate Tabs"].exists)
        attach("handle-long-press")
    }

    func testSearchingForTheSecondPaneShowsTheFieldAndOpensItThere() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        app.buttons["More"].tap()
        XCTAssertTrue(app.buttons["Split View"].waitForExistence(timeout: 5))
        app.buttons["Split View"].tap()
        let search = app.buttons["Search…"]
        XCTAssertTrue(search.waitForExistence(timeout: 5), app.debugDescription)

        // The field opens above the keyboard; cancelling goes back to picking.
        search.tap()
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        assertEditorSitsOnTheKeyboard(editor)
        attach("picker-search")
        // The picker's own one lies lower, behind the keyboard.
        app.buttons.matching(NSPredicate(format: "identifier == 'xmark' AND label == 'Cancel'")).allElementsBoundByIndex
            .min { $0.frame.minY < $1.frame.minY }?
            .coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        XCTAssertTrue(waitForDisappearance(app.keyboards.element, timeout: 5))
        XCTAssertTrue(app.buttons["Page A"].waitForExistence(timeout: 4), "The picker is still there")
        attach("picker-after-cancel")

        // An address opens in the second half; the first keeps its page.
        search.tap()
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 5))
        editor.typeText(server.pageC)
        attach("picker-search-typed")
        submitAddress()
        XCTAssertTrue(app.buttons["Split handle"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(app.staticTexts["Page B"].exists, "The first half keeps its page")
        XCTAssertGreaterThan(app.staticTexts["Page C"].frame.midY, app.staticTexts["Page B"].frame.midY)
        XCTAssertTrue(app.buttons["Page C"].waitForExistence(timeout: 5), "The new half is active")
        attach("picker-searched")
    }

    func testDoubleTapOnTheHandleSwapsThePanes() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        let pageA = app.staticTexts["Page A"].firstMatch
        let pageB = app.staticTexts["Page B"].firstMatch
        XCTAssertTrue(pageA.waitForExistence(timeout: 5))
        let center = handle.frame.midY
        XCTAssertLessThan(pageB.frame.midY, center)

        // One tap does nothing.
        handle.tap()
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertLessThan(pageB.frame.midY, center, "A single tap leaves the panes alone")

        handle.doubleTap()
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline, pageA.frame.midY > center { Thread.sleep(forTimeInterval: 0.1) }
        XCTAssertLessThan(pageA.frame.midY, center, "Page A moved up")
        XCTAssertGreaterThan(pageB.frame.midY, center, "Page B moved down")
        XCTAssertEqual(handle.frame.midY, center, accuracy: 2, "The handle stayed in place")
        attach("double-tap-swapped")
    }

    func testPullingTheHandleSidewaysSeparatesTheTabs() throws {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        let center = handle.frame.midY
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))

        // A short pull springs back.
        start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 45, dy: 0)))
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertTrue(handle.exists, "A short pull keeps the split")
        XCTAssertEqual(handle.frame.midY, center, accuracy: 2)
        attach("sideways-short")

        start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 130, dy: 0)))
        XCTAssertTrue(waitForDisappearance(handle, timeout: 5), "A long pull separates the tabs")
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), "The active page stays on screen")
        XCTAssertFalse(app.staticTexts["Page B"].exists)
        XCTAssertTrue(app.buttons["2 open pages"].waitForExistence(timeout: 4), "Both pages stay open")
        attach("sideways-separated")
    }

    func testLandscapePullingTheHandleDownSeparatesTheTabs() throws {
        XCUIDevice.shared.orientation = .landscapeLeft
        addTeardownBlock { XCUIDevice.shared.orientation = .portrait }
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
        start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 0, dy: 130)))
        XCTAssertTrue(waitForDisappearance(handle, timeout: 5), "Pulling along the gap separates the tabs")
        XCTAssertTrue(app.staticTexts["Page A"].waitForExistence(timeout: 4), "The active page stays on screen")
        XCTAssertTrue(app.buttons["2 open pages"].waitForExistence(timeout: 4), "Both pages stay open")
        attach("landscape-separated")
    }

    func testLandscapeInactiveScrollAndResize() throws {
        XCUIDevice.shared.orientation = .landscapeLeft
        addTeardownBlock { XCUIDevice.shared.orientation = .portrait }
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].waitForExistence(timeout: 20))
        openSplitWithPageA()
        let handle = app.buttons["Split handle"]
        XCTAssertTrue(handle.waitForExistence(timeout: 5), app.debugDescription)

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
    }

    // MARK: - Helpers

    /// Both halves show their address, so only the active one's pane, which
    /// is marked as selected, tells them apart.
    private func waitForActive(_ title: String, timeout: TimeInterval) -> Bool {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@ AND selected == true", title))
            .firstMatch.waitForExistence(timeout: timeout)
    }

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
        let typed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", value), object: field)
        return XCTWaiter().wait(for: [typed], timeout: timeout) == .completed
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
        for name in ["Go", "go", "Return"] {
            let key = app.keyboards.buttons[name].firstMatch
            // With a hardware keyboard the keys exist below the screen.
            if key.exists, app.frame.contains(key.frame) { key.tap(); return }
        }
        app.typeText("\n")
    }

    /// Taps the empty page to the right of the button under [field]. The
    /// keyboard leaves the page scrolled with its heading out of sight, and a
    /// tap on that races the scroll XCTest does to reach it.
    private func tapPage(below field: XCUIElement) {
        field.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 2)).tap()
    }

    private func dismissKeyboardIfNeeded() {
        if app.keyboards.element.exists {
            let done = app.buttons["Done"]
            if done.exists, done.isHittable { done.tap() }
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
    private let listener: NWListener
    private let queue = DispatchQueue(label: "SplitViewUITests.LocalPages")
    /// Keeps each connection alive until it is done; only touched on `queue`.
    private var connections: [ObjectIdentifier: NWConnection] = [:]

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
    <p><a href="/c" target="_blank">New tab to C</a></p>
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
