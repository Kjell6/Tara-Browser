import XCTest

/// Tab groups through the real tab switcher: making one from the long-press
/// menu, going in and out of it, new tabs inside, and taking it apart.
@MainActor
final class TabGroupUITests: XCTestCase {
    private var server: LocalPages!
    private var app: XCUIApplication!

    override func setUp() async throws {
        continueAfterFailure = false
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
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = "\(server.pageA)\n\(server.pageB)\n\(server.pageC)"
    }

    override func tearDown() async throws {
        app?.terminate()
        server?.stop()
        server = nil
        app = nil
    }

    func testGroupingInTheDeck() throws {
        try groupAndUngroup(layout: "app_switcher")
    }

    func testGroupingInTheGrid() throws {
        try groupAndUngroup(layout: "grid")
    }

    private func groupAndUngroup(layout: String) throws {
        app.launchArguments += ["-tab_layout", layout]
        app.launch()
        XCTAssertTrue(app.staticTexts["Page C"].waitForExistence(timeout: 20))
        app.buttons["3 open pages"].tap()
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)

        // A new group: the tab is in it at once and nothing else comes up.
        hold("Page C")
        attach("menu")
        app.buttons["Add to group"].tap()
        let new = app.buttons["New Group"].firstMatch
        XCTAssertTrue(new.waitForExistence(timeout: 4), app.debugDescription)
        attach("submenu")
        new.tap()
        XCTAssertTrue(appears("New Group · 1"), app.debugDescription)
        sleep(1)
        attach("group-of-one")

        // The second joins it from its own menu.
        hold("Page B")
        app.buttons["Add to group"].tap()
        // The first makes a new one; the group that is there has only its name.
        let existing = app.buttons.matching(NSPredicate(format: "label == 'New Group'")).element(boundBy: 1)
        XCTAssertTrue(existing.waitForExistence(timeout: 4), app.debugDescription)
        attach("submenu-with-group")
        existing.tap()
        XCTAssertTrue(appears("New Group · 2"), app.debugDescription)
        sleep(1)
        attach("group-of-2")

        // The third is picked in the grid that the group's own name leads to.
        card("New Group · 2").tap()
        let back = app.buttons["Back"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 4), app.debugDescription)
        sleep(1)
        app.buttons["New Group"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Add tabs"].waitForExistence(timeout: 4), app.debugDescription)
        sleep(1)
        attach("title-menu")
        app.buttons["Add tabs"].tap()
        XCTAssertTrue(app.navigationBars["Add tabs"].waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)
        attach("add-tabs")
        XCTAssertFalse(app.buttons["Add"].isEnabled)
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(
            dx: app.frame.width * 0.28, dy: app.navigationBars["Add tabs"].frame.maxY + 120
        )).tap()
        XCTAssertTrue(app.buttons["Add 1"].waitForExistence(timeout: 4), app.debugDescription)
        attach("add-tabs-picked")
        app.buttons["Add 1"].tap()
        XCTAssertTrue(appears("Page A"), app.debugDescription)
        sleep(1)
        attach("inside")
        XCTAssertTrue(card("Page A").exists)
        XCTAssertTrue(card("Page C").exists)
        // Short of far enough the group stays open.
        swipe(from: 0.01, to: 0.2)
        XCTAssertTrue(back.exists, "A short swipe leaves the group open")
        XCTAssertTrue(card("Page A").exists)
        swipe(from: 0.01, to: 0.8)
        XCTAssertTrue(back.waitForNonExistence(timeout: 4), "A swipe from the edge leads out")
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        attach("outside-after-swipe")
        card("New Group · 3").tap()
        XCTAssertTrue(back.waitForExistence(timeout: 4), app.debugDescription)
        sleep(1)
        // From the middle: beside the grid's cards at once, in the deck once
        // the swipes have run past the group's first card.
        for _ in 0..<4 where back.exists { swipe(from: 0.5, to: 0.98) }
        XCTAssertFalse(back.exists, "A swipe past the first card leads out")
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        card("New Group · 3").tap()
        XCTAssertTrue(back.waitForExistence(timeout: 4), app.debugDescription)
        sleep(1)
        back.tap()
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        sleep(1)
        attach("outside")
        checkGroupColor()

        // A new tab made inside is the group's; given up, it leads back there.
        card("New Group · 3").tap()
        XCTAssertTrue(back.waitForExistence(timeout: 4))
        sleep(1)
        app.buttons["New Page"].tap()
        XCTAssertTrue(app.keyboards.element.waitForExistence(timeout: 6))
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.waitForExistence(timeout: 5), app.debugDescription)
        editor.typeText(server.pageA + "\n")
        XCTAssertTrue(app.buttons["4 open pages"].waitForExistence(timeout: 8), app.debugDescription)
        sleep(2)
        app.buttons["4 open pages"].tap()
        XCTAssertTrue(app.buttons["New Group"].waitForExistence(timeout: 5), "The switcher opens in the page's group")
        sleep(1)
        attach("inside-with-new-tab")

        // One leaves, the rest fall apart into tabs of their own.
        hold("Page C")
        app.buttons["Remove from group"].tap()
        sleep(1)
        XCTAssertFalse(card("Page C").exists)
        back.tap()
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        sleep(1)
        attach("outside-after-removing")
        hold("New Group · 3")
        attach("group-menu")
        app.buttons["Rename"].tap()
        // Scope both actions to the presented system alert. SwiftUI also
        // exposes a transient alert while it moves above the keyboard.
        let rename = app.alerts["Rename group"]
        let name = rename.textFields.firstMatch
        XCTAssertTrue(name.waitForExistence(timeout: 4), app.debugDescription)
        name.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 10), app.debugDescription)
        name.typeText(" Japan")
        let done = rename.buttons["Done"]
        XCTAssertTrue(done.waitForExistence(timeout: 5), app.debugDescription)
        done.tap()
        XCTAssertTrue(rename.waitForNonExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(appears("New Group Japan · 3"), app.debugDescription)
        sleep(1)
        hold("New Group Japan · 3")

        // Closed, the group is one row in the archive and comes back whole. The
        // switcher then comes up where it was left: outside the group.
        app.buttons["Close group"].tap()
        XCTAssertTrue(appears("Page C"), app.debugDescription)
        app.buttons["Archive"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Show tabs"].waitForExistence(timeout: 5), app.debugDescription)
        sleep(1)
        attach("archive")
        app.buttons["Show tabs"].tap()
        sleep(1)
        attach("archive-group-open")
        app.staticTexts["New Group Japan"].tap()
        XCTAssertTrue(app.buttons["4 open pages"].waitForExistence(timeout: 8), app.debugDescription)
        sleep(2)
        app.buttons["4 open pages"].tap()
        XCTAssertTrue(appears("New Group Japan · 3"), app.debugDescription)
        sleep(1)
        attach("reopened")
        hold("New Group Japan · 3")
        app.buttons["Ungroup"].tap()
        XCTAssertTrue(appears("Page B"), app.debugDescription)
        XCTAssertFalse(card("New Group Japan · 3").exists)
        sleep(1)
        attach("ungrouped")
    }

    private func checkGroupColor() {
        // Give the group the blue ring from its long-press menu.
        hold("New Group · 3")
        let color = app.buttons["Color"]
        XCTAssertTrue(color.waitForExistence(timeout: 4), app.debugDescription)
        color.tap()
        let blue = app.buttons["Blue"]
        XCTAssertTrue(blue.waitForExistence(timeout: 4), app.debugDescription)
        blue.tap()
        XCTAssertTrue(blue.waitForNonExistence(timeout: 4), app.debugDescription)
        let previousAppearance = XCUIDevice.shared.appearance
        defer { XCUIDevice.shared.appearance = previousAppearance }
        XCUIDevice.shared.appearance = .light
        sleep(2)
        attach("blue-group-light")
        XCUIDevice.shared.appearance = .dark
        sleep(2)
        attach("blue-group-dark")
    }

    private func swipe(from: CGFloat, to: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: from, dy: 0.45)).press(
            forDuration: 0.05,
            thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: to, dy: 0.45)),
            withVelocity: 300, thenHoldForDuration: 0.2
        )
        sleep(1)
    }

    /// A card, not the hidden address bar's button of the same name.
    private func card(_ title: String) -> XCUIElement {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH %@ AND NOT (label CONTAINS 'http')", title))
            .allElementsBoundByIndex.first { $0.frame.height > 100 && $0.frame.width < app.frame.width * 0.95 }
            ?? app.buttons[title + " (no card)"]
    }

    /// Asks anew each time: a card on its way is not the card at rest.
    private func appears(_ title: String) -> Bool {
        let end = Date().addingTimeInterval(5)
        while Date() < end {
            if card(title).exists { return true }
            usleep(200_000)
        }
        return false
    }

    /// Long press on a part of the card that no other card covers.
    private func hold(_ title: String) {
        XCTAssertTrue(appears(title), app.debugDescription)
        let card = card(title)
        // A group's hand reaches out over its neighbor; its front card is the middle.
        let left = title.contains(" · ") ? card.frame.midX : max(card.frame.minX, 0) + 12
        app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: left, dy: card.frame.midY)).press(forDuration: 1.1)
        sleep(1)
    }

    private func attach(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
