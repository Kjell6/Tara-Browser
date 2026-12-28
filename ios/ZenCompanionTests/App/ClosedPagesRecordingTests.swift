import XCTest

@testable import ZenCompanion

/// What reaches the archive when a page goes, and what does not: a page the
/// reader closed is remembered, a private one and a new tab nothing was
/// ever loaded in are not.
@MainActor
final class ClosedPagesRecordingTests: XCTestCase {
    private let a = URL(string: "https://a.example/")!
    private let b = URL(string: "https://b.example/")!

    private func tempDirectory() -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return url
    }

    private func tempFile() -> URL {
        tempDirectory().appendingPathComponent("closed-pages.json")
    }

    private func closedStore() -> ClosedPagesStore {
        ClosedPagesStore(fileURL: tempFile(), saveDelay: .zero)
    }

    private func store(
        preferences: FakePreferences = FakePreferences(),
        now: @escaping () -> Date = Date.init,
        closedPages: ClosedPagesStore
    ) -> OpenPagesStore {
        OpenPagesStore(
            directory: tempDirectory(),
            preferences: preferences,
            now: now,
            closedPages: closedPages,
            makeModel: { MiniBrowserModel(initialURL: $0, preferences: preferences) }
        )
    }

    // MARK: - Search

    func testSearchFindsTabsByTitleAddressAndSplitHalf() {
        let closed = closedStore()
        closed.record(url: URL(string: "https://www.vedur.is/en"), title: "Weather in Iceland", reason: .manual)
        closed.recordTab(
            from: "g", pages: [
                ClosedAddress(url: a, title: "Left", split: ClosedSplit(id: "s", ratio: 0.5)),
                ClosedAddress(url: b, title: "Right", split: ClosedSplit(id: "s", ratio: 0.5)),
            ], reason: .manual, at: Date()
        )
        func found(_ query: String) -> [String?] {
            let words = BrowserHistoryStore.words(in: query)
            return ClosedEntry.rows(of: closed.entries).filter { $0.matches(words) != nil }.map(\.pages[0].title)
        }

        XCTAssertEqual(found("  "), ["Left", "Weather in Iceland"])
        XCTAssertEqual(found("ICELAND vedur"), ["Weather in Iceland"])
        XCTAssertEqual(found("right"), ["Left"])
        XCTAssertEqual(found("b.example"), ["Left"])
        XCTAssertEqual(found("iceland left"), [])
    }

    func testSearchFindsAGroupByItsNameOrTheTabsInIt() throws {
        let closed = closedStore()
        closed.record(group: "Summer trip", pages: [
            ClosedAddress(url: a, title: "Flights"), ClosedAddress(url: b, title: "Campsites"),
        ], reason: .manual)
        let entry = try XCTUnwrap(ClosedEntry.rows(of: closed.entries).first)

        XCTAssertEqual(entry.matches(["summer"]), [])
        XCTAssertEqual(entry.matches(["flights"])?.map(\.title), ["Flights"])
        XCTAssertEqual(entry.matches(["trip", "camp"])?.map(\.title), ["Campsites"])
        XCTAssertNil(entry.matches(["trip", "hotel"]))
    }

    // MARK: - What the reader closed

    func testClosingAPageFromTheMenuRemembersIt() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        let page = pages.open(url: a, title: "A")

        pages.close(page.id)

        XCTAssertEqual(closed.entries.map(\.url), ["https://a.example/"])
        XCTAssertEqual(closed.entries.map(\.title), ["A"])
        XCTAssertEqual(closed.entries.map(\.reason), [.manual])
    }

    func testAPageThatClosedItselfIsRememberedAsTheReaderClosingIt() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        let page = pages.open(url: a, title: "A")

        pages.pageRequestedClose(page.model)

        XCTAssertEqual(closed.entries.map(\.url), ["https://a.example/"])
        XCTAssertEqual(closed.entries.map(\.reason), [.manual])
    }

    func testCloseAllRemembersEveryPage() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        pages.open(url: a, title: "A")
        pages.open(url: b, title: "B")

        pages.closeAll()

        XCTAssertEqual(closed.entries.map(\.url), ["https://b.example/", "https://a.example/"])
        XCTAssertEqual(closed.entries.map(\.reason), [.manual, .manual])
    }

    // MARK: - What is left out

    func testAPrivatePageIsNeverRemembered() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        let page = pages.open(url: a, title: "A")
        page.model.makePrivate(UUID())

        pages.close(page.id)

        XCTAssertTrue(closed.entries.isEmpty)
    }

    func testANewTabWithoutAnAddressIsNeverRemembered() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        let blank = pages.open(url: nil)

        pages.endEmptyAddress(blank.id)

        XCTAssertTrue(pages.pages.isEmpty)
        XCTAssertTrue(closed.entries.isEmpty)
    }

    // MARK: - What the browser closed by itself

    func testAPageThatRunsOutOfItsLifetimeIsRememberedAsAutomatic() {
        let closed = closedStore()
        let preferences = FakePreferences()
        preferences.setString(KeptPageLifetime.day.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
        var clock = Date(timeIntervalSince1970: 1_000_000)
        let pages = store(preferences: preferences, now: { clock }, closedPages: closed)
        _ = pages.open(url: a, title: "A")
        pages.endBrowserSession()

        clock += 86_400
        pages.closeExpired()

        XCTAssertTrue(pages.pages.isEmpty)
        XCTAssertEqual(closed.entries.map(\.url), ["https://a.example/"])
        XCTAssertEqual(closed.entries.map(\.reason), [.automatic])
    }

    func testAPageThatStaysIsNotRemembered() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        pages.open(url: a, title: "A")

        pages.endBrowserSession()

        XCTAssertEqual(pages.pages.count, 1, "Every page stays by default")
        XCTAssertTrue(closed.entries.isEmpty)
    }

    func testAnAddressKeepsNoLoginWhenItIsRemembered() {
        let closed = closedStore()
        let pages = store(closedPages: closed)
        let page = pages.open(url: URL(string: "https://reader:secret@a.example/private")!, title: "A")

        pages.close(page.id)

        XCTAssertEqual(closed.entries.map(\.url), ["https://a.example/private"])
    }
}
