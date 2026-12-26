import WebKit
import XCTest

@testable import ZenCompanion

/// The history's bin: where each period starts, and that a clearing takes what
/// came in within it and nothing older, also after a restart.
@MainActor
final class ClearBrowsingDataTests: XCTestCase {
    private final class MemoryVault: BrowserSessionCookieVault {
        var data: Data?
        func read() throws -> Data? { data }
        func write(_ data: Data) throws { self.data = data }
        func delete() throws { data = nil }
    }

    private func makeFile(_ name: String) -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        addTeardownBlock { try? FileManager.default.removeItem(at: folder) }
        return folder.appendingPathComponent(name)
    }

    private func date(_ text: String) -> Date { ISO8601DateFormatter().date(from: text)! }

    private func cookie(_ name: String, _ value: String = "1", host: String = "site.example", session: Bool = false) throws -> HTTPCookie {
        let header = "\(name)=\(value); Domain=\(host); Path=/" + (session ? "" : "; Max-Age=86400")
        return try XCTUnwrap(HTTPCookie.cookies(
            withResponseHeaderFields: ["Set-Cookie": header],
            for: URL(string: "https://\(host)/")!
        ).first)
    }

    private func names(in store: WKWebsiteDataStore) async -> [String] {
        await store.httpCookieStore.allCookies().map(\.name).sorted()
    }

    // MARK: - Periods

    func testPeriodsStartAtMidnightOrCountBackFromNow() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Berlin"))
        let now = date("2026-12-25T10:15:00Z") // 11:15 in Berlin
        XCTAssertEqual(ClearPeriod.hour.since(now, calendar: calendar), date("2026-12-25T09:15:00Z"))
        XCTAssertEqual(ClearPeriod.today.since(now, calendar: calendar), date("2026-12-24T23:00:00Z"))
        XCTAssertEqual(ClearPeriod.yesterday.since(now, calendar: calendar), date("2026-12-23T23:00:00Z"))
        XCTAssertEqual(ClearPeriod.week.since(now, calendar: calendar), date("2026-12-18T10:15:00Z"))
        XCTAssertNil(ClearPeriod.all.since(now, calendar: calendar))
    }

    func testTheHourReachesBackOverMidnightAndTodayDoesNot() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Berlin"))
        let now = date("2026-12-24T23:10:00Z") // 00:10 in Berlin
        XCTAssertEqual(ClearPeriod.hour.since(now, calendar: calendar), date("2026-12-24T22:10:00Z"))
        XCTAssertEqual(ClearPeriod.today.since(now, calendar: calendar), date("2026-12-24T23:00:00Z"))
    }

    func testADayWithAnHourLessStillStartsAtMidnight() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Berlin"))
        let now = date("2026-03-30T08:00:00Z") // the day after the clocks went forward
        XCTAssertEqual(ClearPeriod.yesterday.since(now, calendar: calendar), date("2026-03-28T23:00:00Z"))
    }

    // MARK: - History and closed tabs

    func testHistoryLosesWhatWasOpenInThePeriod() throws {
        let file = makeFile("history.json")
        let since = date("2026-12-25T00:00:00Z")
        let store = BrowserHistoryStore(fileURL: file)
        store.record(URL(string: "https://old.example/"), title: "", at: since.addingTimeInterval(-1))
        store.record(URL(string: "https://both.example/"), title: "", at: since.addingTimeInterval(-60))
        store.record(URL(string: "https://both.example/"), title: "", at: since.addingTimeInterval(60))
        store.record(URL(string: "https://edge.example/"), title: "", at: since)
        XCTAssertEqual(store.firstVisits()["both.example"], since.addingTimeInterval(-60))

        store.removeSince(since)
        XCTAssertEqual(store.visits.map(\.host), ["old.example"])
        store.saveNow()
        XCTAssertEqual(BrowserHistoryStore(fileURL: file).visits.map(\.host), ["old.example"])
    }

    func testAnEntryTakenOutAloneIsHandedOnWithItsDate() throws {
        let store = BrowserHistoryStore(fileURL: makeFile("history.json"))
        var forgotten: [String: Date] = [:]
        store.onForget = { forgotten[$0.host] = $0.firstVisited }
        let first = date("2026-12-18T10:00:00Z")
        store.record(URL(string: "https://a.example/"), title: "", at: first)
        store.record(URL(string: "https://a.example/"), title: "", at: first.addingTimeInterval(60))
        store.remove(try XCTUnwrap(store.visits.first))
        XCTAssertEqual(forgotten, ["a.example": first])
        XCTAssertEqual(store.visits, [])
    }

    func testAnEntryWithoutAFirstVisitCountsAsOld() throws {
        let file = makeFile("history.json")
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        // As an earlier version wrote it.
        try Data(#"[{"url":"https://a.example/","title":"A","lastVisited":1000,"visits":1}]"#.utf8).write(to: file)
        let store = BrowserHistoryStore(fileURL: file)
        XCTAssertEqual(store.firstVisits(), ["a.example": .distantPast])

        // A new visit does not make the page new, nor does a new page its site.
        store.record(URL(string: "https://a.example/"), title: "A")
        store.record(URL(string: "https://a.example/two"), title: "Two")
        XCTAssertEqual(store.firstVisits(), ["a.example": .distantPast])
    }

    func testClosedTabsGoWhenClosedInThePeriod() {
        let since = Date().addingTimeInterval(-3_600)
        let store = ClosedPagesStore(fileURL: makeFile("closed.json"))
        store.record(url: URL(string: "https://old.example/"), reason: .manual, at: since.addingTimeInterval(-1))
        store.record(url: URL(string: "https://edge.example/"), reason: .manual, at: since)
        store.record(url: URL(string: "https://new.example/"), reason: .automatic, at: Date())
        store.removeSince(since)
        XCTAssertEqual(store.entries.map(\.host), ["old.example"])
    }

    // MARK: - When a cookie was first seen

    func testCookiesFoundFirstCountAsOldAndLaterOnesAsNew() throws {
        let file = makeFile("ages.json")
        let since = Date().addingTimeInterval(-60)
        var ages = CookieAges(fileURL: file)
        ages.update(with: [try cookie("before")])
        ages.update(with: [try cookie("before", "rewritten"), try cookie("new")])
        XCTAssertFalse(ages.isNew(try cookie("before"), since: since))
        XCTAssertTrue(ages.isNew(try cookie("new"), since: since))

        // After a restart, and with both rewritten.
        ages = CookieAges(fileURL: file)
        ages.update(with: [try cookie("before", "3"), try cookie("new", "3")])
        XCTAssertFalse(ages.isNew(try cookie("before"), since: since))
        XCTAssertTrue(ages.isNew(try cookie("new"), since: since))
        XCTAssertFalse(ages.isNew(try cookie("new"), since: Date().addingTimeInterval(60)))
    }

    func testAnEmptyStoreIsWrittenDownSoTheFirstCookieIsNew() throws {
        let file = makeFile("ages.json")
        var ages = CookieAges(fileURL: file)
        ages.update(with: [])
        ages = CookieAges(fileURL: file)
        ages.update(with: [try cookie("first")])
        XCTAssertTrue(ages.isNew(try cookie("first"), since: Date().addingTimeInterval(-60)))
    }

    func testACookieThatWasGoneIsNewWhenItReturns() throws {
        var ages = CookieAges(fileURL: nil)
        ages.update(with: [try cookie("login")])
        ages.update(with: [])
        ages.update(with: [try cookie("login")])
        XCTAssertTrue(ages.isNew(try cookie("login"), since: Date().addingTimeInterval(-60)))
    }

    func testTheRecordHoldsNoValuesAndStaysOutOfBackups() throws {
        let file = makeFile("ages.json")
        var ages = CookieAges(fileURL: file)
        ages.update(with: [try cookie("login", "secret-value")])
        XCTAssertFalse(try String(contentsOf: file, encoding: .utf8).contains("secret-value"))
        XCTAssertEqual(try file.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
    }

    func testSitesRememberedBeforeTheFirstUpdateDoNotMakeCookiesNew() throws {
        var ages = CookieAges(fileURL: nil)
        ages.rememberSite("site.example", firstVisit: Date())
        let login = try cookie("login")
        ages.update(with: [login])
        XCTAssertFalse(ages.isNew(login, since: Date().addingTimeInterval(-60)))
    }

    func testAFailedWriteIsMadeUpForByTheNextSave() throws {
        let file = makeFile("ages.json")
        let folder = file.deletingLastPathComponent()
        // A file where the folder belongs: nothing can be written.
        try Data().write(to: folder)
        var ages = CookieAges(fileURL: file)
        ages.update(with: [try cookie("login")])
        XCTAssertFalse(FileManager.default.fileExists(atPath: file.path))
        try FileManager.default.removeItem(at: folder)
        ages.update(with: [try cookie("login")])
        XCTAssertTrue(try String(contentsOf: file, encoding: .utf8).contains("login"))
    }

    // MARK: - Clearing the store

    func testOlderCookiesStayAndNewOnesGoAlsoAfterARestart() async throws {
        let file = makeFile("ages.json")
        let vault = MemoryVault()
        let first = WKWebsiteDataStore.nonPersistent()
        // From before the update: the backup of the session cookie and WebKit's own.
        vault.data = try SessionCookieArchive.encode([try cookie("old-session", session: true)])
        await first.httpCookieStore.setCookie(try cookie("old"))
        var session = BrowserSessionCookies(store: first, vault: vault, ages: CookieAges(fileURL: file))
        await session.restore()
        await first.httpCookieStore.setCookie(try cookie("new"))
        await first.httpCookieStore.setCookie(try cookie("new-session", session: true))
        await session.checkpointNow()

        // The next launch: WebKit brings the lasting cookies, the vault the
        // others, and the site rewrites them all.
        let second = WKWebsiteDataStore.nonPersistent()
        await second.httpCookieStore.setCookie(try cookie("old"))
        await second.httpCookieStore.setCookie(try cookie("new"))
        session = BrowserSessionCookies(store: second, vault: vault, ages: CookieAges(fileURL: file))
        await session.restore()
        await second.httpCookieStore.setCookie(try cookie("old", "rewritten"))
        await second.httpCookieStore.setCookie(try cookie("old-session", "rewritten", session: true))
        await second.httpCookieStore.setCookie(try cookie("just-now"))
        let before = await names(in: second)
        XCTAssertEqual(before, ["just-now", "new", "new-session", "old", "old-session"])

        await session.clear(since: Date().addingTimeInterval(-3_600), firstVisits: [:])
        let left = await names(in: second)
        XCTAssertEqual(left, ["old", "old-session"])
        // What was cleared does not come back with the launch after that.
        XCTAssertEqual(try SessionCookieArchive.decode(XCTUnwrap(vault.data)).map(\.name), ["old-session"])
    }

    func testAPeriodAfterTheCookieLeavesIt() async throws {
        let store = WKWebsiteDataStore.nonPersistent()
        let session = BrowserSessionCookies(store: store, vault: MemoryVault())
        await session.restore()
        await store.httpCookieStore.setCookie(try cookie("earlier"))
        await session.checkpointNow()
        await session.clear(since: Date().addingTimeInterval(1), firstVisits: [:])
        let left = await names(in: store)
        XCTAssertEqual(left, ["earlier"])
    }

    func testAllTimeForgetsTheAgesToo() async throws {
        let file = makeFile("ages.json")
        let store = WKWebsiteDataStore.nonPersistent()
        await store.httpCookieStore.setCookie(try cookie("login"))
        let session = BrowserSessionCookies(store: store, vault: MemoryVault(), ages: CookieAges(fileURL: file))
        await session.restore()
        await session.clear()
        let left = await names(in: store)
        XCTAssertEqual(left, [])
        XCTAssertFalse(try String(contentsOf: file, encoding: .utf8).contains("login"))
        await store.httpCookieStore.setCookie(try cookie("login"))
        await session.clear(since: Date().addingTimeInterval(-60), firstVisits: [:])
        let after = await names(in: store)
        XCTAssertEqual(after, [])
    }

    func testTheNextLaunchFinishesAClearingTheAppDidNot() async throws {
        let store = WKWebsiteDataStore.nonPersistent()
        let vault = MemoryVault()
        let agesFile = makeFile("cookie-ages.json"), pendingFile = makeFile("pending-clearing.json")
        // Found by the very first launch: old.
        await store.httpCookieStore.setCookie(try cookie("login", session: true))
        let first = BrowserSessionCookies(store: store, vault: vault, ages: CookieAges(fileURL: agesFile))
        await first.restore()
        let web = StoragePage(store: store)
        try await web.write(on: "fresh.example")
        await store.httpCookieStore.setCookie(try cookie("new", session: true))
        // The site refreshes the older sign-in within the period.
        await store.httpCookieStore.setCookie(try cookie("login", "2", session: true))
        await first.checkpointNow()

        // The app ended with nothing but the request written down.
        PendingClearing(since: Date().addingTimeInterval(-60), firstVisits: ["fresh.example": Date()])
            .write(to: pendingFile)
        let next = BrowserSessionCookies(
            store: store, vault: vault, ages: CookieAges(fileURL: agesFile), pendingURL: pendingFile
        )
        await next.getReady()
        XCTAssertTrue(next.isReady)
        let left = await store.httpCookieStore.allCookies()
        XCTAssertEqual(left.map(\.name), ["login"])
        XCTAssertEqual(left.first?.value, "2")
        let sites = await web.sites()
        XCTAssertEqual(sites, [])
        XCTAssertEqual(try SessionCookieArchive.decode(try XCTUnwrap(vault.data)).map(\.name), ["login"])
        XCTAssertNil(PendingClearing.read(from: pendingFile))
    }

    func testAPendingClearingCoversTheOneBeforeIt() {
        let early = date("2026-12-24T00:00:00Z"), late = date("2026-12-25T00:00:00Z")
        let a = PendingClearing(since: late, firstVisits: ["a.example": late])
        let b = PendingClearing(since: early, firstVisits: ["a.example": early, "b.example": late])
        XCTAssertEqual(a.joined(with: b), PendingClearing(since: early, firstVisits: ["a.example": early, "b.example": late]))
        XCTAssertNil(a.joined(with: PendingClearing(since: nil, firstVisits: [:])).since)
        XCTAssertEqual(a.joined(with: nil), a)
    }

    func testStorageGoesOnlyForSitesThatAreNewAndHoldNoOlderCookie() async throws {
        let store = WKWebsiteDataStore.nonPersistent()
        await store.httpCookieStore.setCookie(try cookie("login", host: "signedin.example"))
        let session = BrowserSessionCookies(store: store, vault: MemoryVault())
        await session.restore()
        let now = Date()
        let since = now.addingTimeInterval(-60)
        let web = StoragePage(store: store)
        for host in ["www.known.example", "app.fresh.example", "signedin.example", "unvisited.example"] {
            try await web.write(on: host)
        }
        var left = await web.sites()
        XCTAssertEqual(left, ["fresh.example", "known.example", "signedin.example", "unvisited.example"])

        await session.clear(since: since, firstVisits: [
            "known.example": since.addingTimeInterval(-60),
            "app.fresh.example": now,
            "signedin.example": now,
        ])
        left = await web.sites()
        XCTAssertEqual(left, ["known.example", "signedin.example", "unvisited.example"])

        // The history that knew the old site went with the first clearing; a
        // visit since then must not make it look new.
        await session.clear(since: since, firstVisits: ["known.example": now])
        left = await web.sites()
        XCTAssertTrue(left.contains("known.example"))
        // A longer period reaches it.
        await session.clear(since: since.addingTimeInterval(-3_600), firstVisits: [:])
        left = await web.sites()
        XCTAssertFalse(left.contains("known.example"))
    }

    func testStorageStaysOldWhenItsHistoryEntryIsDeleted() async throws {
        let store = WKWebsiteDataStore.nonPersistent()
        let session = BrowserSessionCookies(store: store, vault: MemoryVault())
        await session.restore()
        let web = StoragePage(store: store)
        try await web.write(on: "app.site.example")
        let since = Date().addingTimeInterval(-60)
        await session.rememberSite(of: "app.site.example", firstVisit: since.addingTimeInterval(-60))

        // Opened again since: all the history knows is the new visit.
        await session.clear(since: since, firstVisits: ["app.site.example": Date()])
        let left = await web.sites()
        XCTAssertEqual(left, ["site.example"])
    }

    func testStorageAnOlderCookieKeptGoesOnceAPeriodCoversBoth() async throws {
        let store = WKWebsiteDataStore.nonPersistent()
        let session = BrowserSessionCookies(store: store, vault: MemoryVault())
        await session.restore()
        let web = StoragePage(store: store)
        try await web.write(on: "site.example")
        await store.httpCookieStore.setCookie(try cookie("login"))
        await session.checkpointNow()

        // The cookie is older than this period, the visit is not.
        let visit = Date().addingTimeInterval(20)
        await session.clear(since: Date().addingTimeInterval(10), firstVisits: ["site.example": visit])
        var left = await web.sites()
        XCTAssertEqual(left, ["site.example"])

        // Its history is gone by now, its date is not.
        await session.clear(since: Date().addingTimeInterval(-60), firstVisits: [:])
        left = await web.sites()
        XCTAssertEqual(left, [])
    }
}

/// Lets sites that need no network write to their local storage.
@MainActor
private final class StoragePage: NSObject, WKNavigationDelegate {
    private let view: WKWebView
    private var loaded: CheckedContinuation<Void, Never>?

    init(store: WKWebsiteDataStore) {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = store
        view = WKWebView(frame: .zero, configuration: configuration)
        super.init()
        view.navigationDelegate = self
    }

    func write(on host: String) async throws {
        await withCheckedContinuation { continuation in
            loaded = continuation
            view.loadHTMLString("<p>", baseURL: URL(string: "https://\(host)/"))
        }
        _ = try await view.evaluateJavaScript("localStorage.setItem('key', 'value'); 1")
    }

    func sites() async -> [String] {
        await view.configuration.websiteDataStore
            .dataRecords(ofTypes: [WKWebsiteDataTypeLocalStorage]).map(\.displayName).sorted()
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        loaded?.resume()
        loaded = nil
    }
}
