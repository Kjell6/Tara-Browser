import XCTest

/// The app and the computer through the sync, with Mozilla's servers played
/// by `SyncServer`: what the computer has shows up, what the phone saves
/// arrives there, and trouble on the way loses nothing. Signing in itself
/// needs a real account and stays a check by hand.
@MainActor
final class SyncUITests: BrowserUITestCase {
    private var sync: SyncServer!

    override func setUp() async throws {
        try await super.setUp()
        sync = try SyncServer()
        app.launchEnvironment["TARA_UI_TEST_SYNC"] = "\(sync.port)"
        // Bookmarks go to the computer only.
        app.launchArguments += ["-bookmarksZenEnabled", "YES", "-bookmarksCustomEnabled", "NO"]

        sync.put(space: "space-1", "Work", children: ["tab-plan", "folder-1"])
        sync.put(space: "space-2", "Home", children: ["tab-recipes"])
        sync.put(tab: "tab-plan", "Plan", server.pageA, space: "space-1")
        sync.put(tab: "tab-article", "Article", server.pageE, space: "space-1", folder: "folder-1")
        sync.put(tab: "tab-recipes", "Recipes", server.pageC, space: "space-2")
        sync.put(tab: "tab-mail", "Mail", server.pageD, space: nil, essential: true)
        sync.put("spaces", "folder-1", ["kind": "folder", "data": [
            "folderId": "folder-1", "name": "Reading", "workspaceUuid": "space-1", "children": ["tab-article"],
        ] as [String: Any]])
        sync.put("spaces", "layout", ["kind": "layout", "data": [
            "spaces": ["space-1", "space-2"], "essentials": ["default": ["tab-mail"]],
        ] as [String: Any]])
        sync.put("bookmarks", "places", ["type": "folder", "title": "root", "children": ["mobile"], "dateAdded": 0])
        sync.put("bookmarks", "mobile", [
            "type": "folder", "title": "mobile", "parentid": "places", "parentName": "",
            "children": ["b-old"], "dateAdded": 10,
        ])
        sync.put("bookmarks", "b-old", [
            "type": "bookmark", "title": "Old", "bmkUri": server.pageC, "parentid": "mobile",
            "parentName": "mobile", "dateAdded": 20, "tags": [String](),
        ])
    }

    override func tearDown() async throws {
        try await super.tearDown()
        sync?.stop()
        sync = nil
    }

    /// Spaces, a folder and an essential of the computer show, and a tap on
    /// one of its tabs opens the page.
    func testTheComputersSpacesAppearAndOpen() throws {
        openSpaces()
        XCTAssertTrue(app.buttons["Mail"].firstMatch.existsWithin(5), app.debugDescription)
        let folder = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Reading'")).firstMatch
        XCTAssertTrue(folder.existsWithin(5), app.debugDescription)
        let inside = app.buttons["Article"].firstMatch
        if !inside.exists { folder.tap() }
        XCTAssertTrue(inside.existsWithin(5), app.debugDescription)
        attach("work")

        app.buttons["Home"].firstMatch.tap()
        let recipes = app.buttons["Recipes"].firstMatch
        XCTAssertTrue(recipes.existsWithin(5), app.debugDescription)
        attach("home")
        recipes.tap()
        XCTAssertTrue(app.staticTexts["Page C"].existsWithin(8), app.debugDescription)
    }

    /// A pinned page and a bookmark arrive at the computer. It saved a tab of
    /// its own at the same moment, and that one stays too.
    func testAPinAndABookmarkArriveAtTheComputer() throws {
        let own = server.pageE
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60))
        openPageMenu()
        let pin = app.buttons["Pin Tab to Space"]
        // Offered once the spaces are read.
        XCTAssertTrue(pin.existsWithin(10), app.debugDescription)
        sync.beforeNextWrite { computer in
            computer.put(tab: "tab-own", "Own", own, space: "space-1")
            computer.put(space: "space-1", "Work", children: ["tab-plan", "folder-1", "tab-own"])
        }
        pin.tap()
        attach("pinned")
        // The row that offers another place stays for five seconds first.
        waitUntil("The pin arrives") { self.pinned(self.server.pageB) != nil }
        let id = try XCTUnwrap(pinned(server.pageB)?["id"] as? String)
        waitUntil("The space lists the pin") { self.children(of: "space-1").contains(id) }
        XCTAssertEqual(Set(children(of: "space-1")), ["tab-plan", "folder-1", "tab-own", id])
        XCTAssertEqual(sync.record("spaces", "space-1")?["fromTheFuture"] as? String, "kept")
        XCTAssertEqual(children(of: "space-2"), ["tab-recipes"])

        if !app.buttons["Downloads"].exists { openPageMenu() }
        let direct = app.buttons["Add Bookmark"]
        if !direct.existsWithin(2) { app.buttons["Save"].firstMatch.tap() }
        XCTAssertTrue(direct.existsWithin(5), app.debugDescription)
        direct.tap()
        let save = app.buttons["Save Bookmark"]
        XCTAssertTrue(save.existsWithin(8), app.debugDescription)
        attach("bookmark")
        save.tap()
        waitUntil("The bookmark arrives") { self.bookmark(self.server.pageB) != nil }
        let saved = try XCTUnwrap(bookmark(server.pageB))
        XCTAssertEqual(saved["title"] as? String, "Page B")
        let folder = try XCTUnwrap(sync.record("bookmarks", try XCTUnwrap(saved["parentid"] as? String)))
        XCTAssertTrue((folder["children"] as? [String] ?? []).contains(saved["id"] as? String ?? ""))
        XCTAssertNotNil(bookmark(server.pageC), "The older bookmark is still there")
    }

    /// The computer renames, adds and closes tabs: a pull on the list shows it.
    func testWhatChangesOnTheComputerShowsAfterAPull() throws {
        openSpaces()
        sync.put(tab: "tab-new", "Fresh", server.pageC, space: "space-1")
        sync.put(space: "space-1", "Work", children: ["tab-new", "folder-1"])
        sync.put("spaces", "tab-plan", ["deleted": true])
        pullToRefresh()
        XCTAssertTrue(app.buttons["Fresh"].firstMatch.existsWithin(8), app.debugDescription)
        XCTAssertTrue(app.buttons["Plan"].firstMatch.waitForNonExistence(timeout: 5), "The closed tab is gone")
        attach("refreshed")
    }

    /// While Mozilla's servers fail, what was read before stays, also through
    /// a restart, and the line that says so refreshes once they are back.
    func testFailingServersLoseNothing() throws {
        openSpaces()
        sync.set(.down)
        pullToRefresh()
        let failed = app.buttons["Couldn't refresh. Tap to try again."]
        XCTAssertTrue(failed.existsWithin(10), app.debugDescription)
        XCTAssertTrue(app.buttons["Plan"].firstMatch.exists)
        attach("failed")

        restart()
        showSpaces()
        XCTAssertTrue(app.buttons["Plan"].firstMatch.existsWithin(8), app.debugDescription)
        XCTAssertTrue(failed.existsWithin(10), app.debugDescription)
        sync.set(.none)
        sync.put(tab: "tab-plan", "New plan", server.pageA, space: "space-1")
        failed.tap()
        XCTAssertTrue(app.buttons["New plan"].firstMatch.existsWithin(8), app.debugDescription)
        XCTAssertFalse(failed.exists)
    }

    /// The session was ended elsewhere: the app says so and asks for a new
    /// sign-in. The open pages are not the account's and stay.
    func testAnEndedSessionIsExplainedAndKeepsTheOpenPages() throws {
        openSpaces()
        sync.set(.sessionEnded)
        pullToRefresh()
        let notice = app.staticTexts.matching(
            NSPredicate(format: "label BEGINSWITH 'Your Mozilla account sign-in ended'")
        ).firstMatch
        if !notice.existsWithin(8) { showSpaces() }
        XCTAssertTrue(notice.existsWithin(5), app.debugDescription)
        XCTAssertFalse(app.buttons["Plan"].firstMatch.exists)
        attach("session-ended")
        app.buttons["Back to browser"].firstMatch.tap()
        if !app.buttons["Settings"].firstMatch.existsWithin(5) { openSwitcher(count: 2) }
        for page in ["Page A", "Page B"] {
            XCTAssertTrue(app.staticTexts[page].firstMatch.existsWithin(5), app.debugDescription)
        }
    }

    /// Signing out ends the session at Mozilla, takes the computer's tabs off
    /// the phone and changes nothing on the computer.
    func testSigningOutLeavesTheComputerAlone() throws {
        openSpaces()
        let before = spacesRecords()
        app.buttons["Back to browser"].firstMatch.tap()
        if !app.buttons["Settings"].firstMatch.existsWithin(3) { openSwitcher(count: 2) }
        app.buttons["Settings"].firstMatch.tap()
        let page = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Desktop Sync'")).firstMatch
        XCTAssertTrue(page.existsWithin(5), app.debugDescription)
        page.tap()
        let signOut = app.buttons["Sign out"].firstMatch
        XCTAssertTrue(signOut.existsWithin(5), app.debugDescription)
        while !signOut.isHittable, signOut.exists { app.swipeUp() }
        attach("desktop-sync")
        signOut.tap()
        let confirm = app.alerts.buttons["Sign out"]
        XCTAssertTrue(confirm.existsWithin(5), app.debugDescription)
        confirm.tap()

        waitUntil("The session ends at Mozilla") { self.sync.received.contains("POST /v1/session/destroy") }
        let prompt = app.staticTexts["Spaces from your computer appear here"]
        if !prompt.existsWithin(5) { showSpaces() }
        XCTAssertTrue(prompt.existsWithin(5), app.debugDescription)
        XCTAssertFalse(app.buttons["Plan"].firstMatch.exists)
        attach("signed-out")
        XCTAssertEqual(spacesRecords(), before)
    }

    // MARK: - Helpers

    /// What the computer's spaces hold, to compare.
    private func spacesRecords() -> NSDictionary {
        Dictionary(uniqueKeysWithValues: sync.records("spaces").map { ($0["id"] as? String ?? "", $0) }) as NSDictionary
    }

    /// Starts the app and slides its spaces in.
    private func openSpaces(line: UInt = #line) {
        app.launch()
        XCTAssertTrue(app.staticTexts["Page B"].existsWithin(60), app.debugDescription, line: line)
        openSwitcher(count: 2, line: line)
        showSpaces(line: line)
        XCTAssertTrue(app.buttons["Plan"].firstMatch.existsWithin(10), app.debugDescription, line: line)
    }

    private func showSpaces(line: UInt = #line) {
        let show = app.buttons["Show spaces"].firstMatch
        if !show.existsWithin(5) { openSwitcher(count: 2, line: line) }
        show.tap()
        XCTAssertTrue(app.buttons["Back to browser"].firstMatch.existsWithin(5), app.debugDescription, line: line)
    }

    private func pullToRefresh() {
        drag(from: CGVector(dx: 0.5, dy: 0.4), to: CGVector(dx: 0.5, dy: 0.9))
    }

    /// The account stays with the test's server through a restart.
    override func restart() {
        XCUIDevice.shared.press(.home)
        _ = app.wait(for: .runningBackgroundSuspended, timeout: 10)
        app.terminate()
        app.launchEnvironment = ["TARA_UI_TEST_RESTART": "1", "TARA_UI_TEST_SYNC": "\(sync.port)"]
        app.launch()
    }

    private func waitUntil(_ what: String, line: UInt = #line, _ condition: () -> Bool) {
        // Some of it runs with low priority: on a busy Mac that takes a while.
        let end = Date().addingTimeInterval(60)
        while !condition() {
            guard Date() < end else { return XCTFail(what + ". Received: \(sync.received)", line: line) }
            Thread.sleep(forTimeInterval: 0.2)
        }
    }

    private func pinned(_ url: String) -> [String: Any]? {
        sync.records("spaces").first { ($0["data"] as? [String: Any])?["url"] as? String == url }
    }

    private func bookmark(_ url: String) -> [String: Any]? {
        sync.records("bookmarks").first { $0["bmkUri"] as? String == url }
    }

    private func children(of space: String) -> [String] {
        (sync.record("spaces", space)?["data"] as? [String: Any])?["children"] as? [String] ?? []
    }
}
