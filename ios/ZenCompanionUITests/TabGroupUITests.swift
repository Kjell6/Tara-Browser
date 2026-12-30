import XCTest

/// Tab groups through the real tab switcher: making one from the long-press
/// menu, going in and out of it, new tabs inside, and taking it apart.
@MainActor
final class TabGroupUITests: BrowserUITestCase {
    override func setUp() async throws {
        try await super.setUp()
        app.launchEnvironment["TARA_UI_TEST_OPEN"] = "\(server.pageA)\n\(server.pageB)\n\(server.pageC)"
    }

    func testGroupingInTheDeck() throws {
        try groupAndUngroup(layout: "app_switcher", throughout: true)
    }

    func testGroupingInTheGrid() throws {
        try groupAndUngroup(layout: "grid", throughout: false)
    }

    private func openSwitcher() {
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(60))
        app.buttons["3 open pages"].tap()
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5), app.debugDescription)
    }

    /// In the split picker a group opens to its tabs with the way back at the
    /// top, as in the switcher, and a swipe from the pane's left edge leads out.
    func testSplitPickerGroupHasBackAtTheTopAndSwipesBack() throws {
        app.launchArguments += ["-tab_layout", "grid"]
        app.launch()
        openSwitcher()

        // Page B and Page C form a group; Page A stays outside.
        hold("Page C", expecting: "Add to group")
        app.buttons["Add to group"].tap()
        let new = app.buttons["New Group"].firstMatch
        XCTAssertTrue(new.existsWithin(4), app.debugDescription)
        new.tap()
        XCTAssertTrue(appears("New Group · 1"), app.debugDescription)
        hold("Page B", expecting: "Add to group")
        app.buttons["Add to group"].tap()
        let existing = app.buttons.matching(NSPredicate(format: "label == 'New Group'")).element(boundBy: 1)
        XCTAssertTrue(existing.existsWithin(4), app.debugDescription)
        existing.tap()
        XCTAssertTrue(appears("New Group · 2"), app.debugDescription)

        card("Page A").tap()
        XCTAssertTrue(app.buttons["More"].existsWithin(6), app.debugDescription)
        openPageMenu()
        XCTAssertTrue(app.buttons["Split View"].existsWithin(5), app.debugDescription)
        app.buttons["Split View"].tap()
        let groupCard = app.buttons["New Group · 2"]
        XCTAssertTrue(groupCard.existsWithin(5), app.debugDescription)
        // The split's entry morph settles before the picker takes a tap.
        Thread.sleep(forTimeInterval: 0.8)
        groupCard.tap()

        let back = app.buttons["Back"].firstMatch
        XCTAssertTrue(back.existsWithin(5), app.debugDescription)
        let search = app.buttons["Search…"].firstMatch
        XCTAssertTrue(search.existsWithin(4), app.debugDescription)
        XCTAssertLessThan(back.frame.midY, search.frame.midY - 120, "Back sits in the group header at the top")
        attach("split-picker-group-header")
        back.tap()
        XCTAssertTrue(groupCard.existsWithin(5), app.debugDescription)
        XCTAssertTrue(back.waitForNonExistence(timeout: 4))

        // A swipe from the pane's left edge leads out of the group too.
        groupCard.tap()
        XCTAssertTrue(back.existsWithin(5), app.debugDescription)
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.7))
        start.press(
            forDuration: 0.05,
            thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.7)),
            withVelocity: 300,
            thenHoldForDuration: 0.2
        )
        XCTAssertTrue(groupCard.existsWithin(5), app.debugDescription)
        XCTAssertTrue(back.waitForNonExistence(timeout: 4), app.debugDescription)
        attach("split-picker-group-back-after-swipe")
    }

    private func groupAndUngroup(layout: String, throughout: Bool) throws {
        app.launchArguments += ["-tab_layout", layout]
        app.launch()
        openSwitcher()

        // A new group: the tab is in it at once and nothing else comes up.
        hold("Page C", expecting: "Add to group")
        attach("menu")
        app.buttons["Add to group"].tap()
        let new = app.buttons["New Group"].firstMatch
        XCTAssertTrue(new.existsWithin(4), app.debugDescription)
        attach("submenu")
        new.tap()
        XCTAssertTrue(appears("New Group · 1"), app.debugDescription)
        attach("group-of-one")

        // The second joins it from its own menu.
        hold("Page B", expecting: "Add to group")
        app.buttons["Add to group"].tap()
        // The first makes a new one; the group that is there has only its name.
        let existing = app.buttons.matching(NSPredicate(format: "label == 'New Group'")).element(boundBy: 1)
        XCTAssertTrue(existing.existsWithin(4), app.debugDescription)
        attach("submenu-with-group")
        existing.tap()
        XCTAssertTrue(appears("New Group · 2"), app.debugDescription)
        attach("group-of-2")

        // The third is picked in the grid that the group's own name leads to.
        card("New Group · 2").tap()
        let back = app.buttons["Back"].firstMatch
        XCTAssertTrue(back.existsWithin(4), app.debugDescription)
        app.buttons["New Group"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Add tabs"].existsWithin(4), app.debugDescription)
        attach("title-menu")
        app.buttons["Add tabs"].tap()
        XCTAssertTrue(app.navigationBars["Add tabs"].existsWithin(5), app.debugDescription)
        attach("add-tabs")
        XCTAssertFalse(app.buttons["Add"].isEnabled)
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(
            dx: app.frame.width * 0.28, dy: app.navigationBars["Add tabs"].frame.maxY + 120
        )).tap()
        XCTAssertTrue(app.buttons["Add 1"].existsWithin(4), app.debugDescription)
        attach("add-tabs-picked")
        app.buttons["Add 1"].tap()
        XCTAssertTrue(appears("Page A"), app.debugDescription)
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
        XCTAssertTrue(back.existsWithin(4), app.debugDescription)
        // From the middle: beside the grid's cards at once, in the deck once
        // the swipes have run past the group's first card.
        for _ in 0..<4 where back.exists { swipe(from: 0.5, to: 0.98) }
        XCTAssertFalse(back.exists, "A swipe past the first card leads out")
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        card("New Group · 3").tap()
        XCTAssertTrue(back.existsWithin(4), app.debugDescription)
        back.tap()
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        attach("outside")
        // From here on the two layouts share menus, archive and store; what
        // differs is how the cards lie and are swiped.
        guard throughout else { return }
        checkGroupColor()

        // A new tab made inside is the group's; given up, it leads back there.
        card("New Group · 3").tap()
        XCTAssertTrue(back.existsWithin(4))
        app.buttons["New Page"].tap()
        XCTAssertTrue(app.keyboards.element.existsWithin(6))
        let editor = app.textViews.firstMatch
        XCTAssertTrue(editor.existsWithin(5), app.debugDescription)
        editor.typeText(server.pageA + "\n")
        XCTAssertTrue(app.buttons["4 open pages"].existsWithin(8), app.debugDescription)
        app.buttons["4 open pages"].tap()
        XCTAssertTrue(app.buttons["New Group"].existsWithin(5), "The switcher opens in the page's group")
        attach("inside-with-new-tab")

        // One leaves, the rest fall apart into tabs of their own.
        hold("Page C", expecting: "Remove from group")
        app.buttons["Remove from group"].tap()
        XCTAssertTrue(card("Page C").waitForNonExistence(timeout: 4))
        back.tap()
        XCTAssertTrue(appears("New Group · 3"), app.debugDescription)
        attach("outside-after-removing")
        hold("New Group · 3", expecting: "Rename")
        attach("group-menu")
        app.buttons["Rename"].tap()
        // Scope both actions to the presented system alert. SwiftUI also
        // exposes a transient alert while it moves above the keyboard.
        let rename = app.alerts["Rename group"]
        let name = rename.textFields.firstMatch
        XCTAssertTrue(name.existsWithin(4), app.debugDescription)
        name.tap()
        XCTAssertTrue(app.keyboards.firstMatch.existsWithin(10), app.debugDescription)
        name.typeText(" Japan")
        let done = rename.buttons["Done"]
        XCTAssertTrue(done.existsWithin(5), app.debugDescription)
        done.tap()
        XCTAssertTrue(rename.waitForNonExistence(timeout: 5), app.debugDescription)
        XCTAssertTrue(appears("New Group Japan · 3"), app.debugDescription)
        hold("New Group Japan · 3", expecting: "Close group")

        // Closed, the group is one row in the archive and comes back whole. The
        // switcher then comes up where it was left: outside the group.
        app.buttons["Close group"].tap()
        XCTAssertTrue(appears("Page C"), app.debugDescription)
        app.buttons["Archive"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Show tabs"].existsWithin(5), app.debugDescription)
        attach("archive")
        app.buttons["Show tabs"].tap()
        XCTAssertTrue(app.staticTexts["New Group Japan"].existsWithin(4))
        attach("archive-group-open")
        app.staticTexts["New Group Japan"].tap()
        XCTAssertTrue(app.buttons["4 open pages"].existsWithin(8), app.debugDescription)
        app.buttons["4 open pages"].tap()
        XCTAssertTrue(appears("New Group Japan · 3"), app.debugDescription)
        attach("reopened")
        hold("New Group Japan · 3", expecting: "Ungroup")
        app.buttons["Ungroup"].tap()
        XCTAssertTrue(appears("Page B"), app.debugDescription)
        XCTAssertFalse(card("New Group Japan · 3").exists)
        attach("ungrouped")
    }

    private func checkGroupColor() {
        // Give the group the blue ring from its long-press menu.
        hold("New Group · 3", expecting: "Color")
        let color = app.buttons["Color"]
        color.tap()
        let blue = app.buttons["Blue"]
        XCTAssertTrue(blue.existsWithin(4), app.debugDescription)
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
    private func hold(_ title: String, expecting action: String) {
        XCTAssertTrue(appears(title), app.debugDescription)
        let card = card(title)
        // A group's hand reaches out over its neighbor; its front card is the middle.
        let frame = card.frame
        let left = title.contains(" · ") ? frame.midX : max(frame.minX, 0) + 12
        app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: left, dy: frame.midY)).press(forDuration: 1.1)
        XCTAssertTrue(app.buttons[action].existsWithin(5), app.debugDescription)
    }

}

extension XCUIElement {
    /// XCTest waits about a second before its first poll, even for a control
    /// already on screen. A Mac busy with builds takes several times as long, so
    /// what must come gets that time; a short look (up to 3 s) stays short.
    @MainActor
    func existsWithin(_ seconds: TimeInterval) -> Bool {
        exists || waitForExistence(timeout: seconds > 3 ? min(seconds * 3, 60) : seconds)
    }
}
