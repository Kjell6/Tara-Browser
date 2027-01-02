#if TARA_TEST
import SwiftUI
import WebKit

/// "Tara Test", the app a branch is tried out in (configuration `TaraTest`).
/// Every new installation starts from the same filled state, so nothing has to
/// be opened or typed first. Opening the app again changes nothing.
///
/// A new feature that shows or keeps something adds its example in `fill()`.
@MainActor
enum TaraTest {
    /// Where this installation lives: iOS gives every one a new folder.
    private static let installationKey = "taraTest.installation"
    private static let picturesMissingKey = "taraTest.picturesMissing"

    /// Runs at launch, before any store reads the disk.
    static func prepare() {
        let installation = Bundle.main.bundlePath
        guard UserDefaults.standard.string(forKey: installationKey) != installation else { return }
        // A Keychain that cannot be read now may hold a real sign-in: the next
        // launch tries again.
        let isSignedIn: Bool
        do {
            let account = try AccountStore.loadFromKeychainOrThrow()
            isSignedIn = account.map { !$0.isDemo } ?? false
        } catch { return }
        clear(keepingAccount: isSignedIn)
        if !isSignedIn {
            // Without the sample spaces the next launch tries again.
            do { try AccountStore.save(DemoCatalog.account) } catch { return }
            SpacesSyncService.cache(DemoCatalog.snapshot)
        }
        fill()
        UserDefaults.standard.set(true, forKey: picturesMissingKey)
        UserDefaults.standard.set(installation, forKey: installationKey)
    }

    /// The stores hold their state in memory, so the next launch starts over.
    static func startOver() {
        UserDefaults.standard.removeObject(forKey: installationKey)
        CFPreferencesAppSynchronize(kCFPreferencesCurrentApplication)
        exit(0)
    }

    // MARK: - Clearing

    /// Everything goes unless it is named here, so what a new feature keeps
    /// goes too. Websites' own data and the compiled block lists stay.
    private static func clear(keepingAccount: Bool) {
        let files = FileManager.default
        remove(in: files.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0],
               except: ["cookie-ages.json", "content-blocking"])
        remove(in: files.urls(for: .documentDirectory, in: .userDomainMask)[0], except: [])

        var shared: Set = ["Library", "send-tab.lock"]
        var sharedKeys: Set<String> = []
        if keepingAccount {
            shared.formUnion(["ardia", "spaces-cache.json", "bookmarks-sync-cache.json"])
            sharedKeys = ["spacesCacheTime", "signedInEmail", "safeSyncEnabled"]
        }
        remove(in: AppGroup.container, except: shared)

        remove(in: UserDefaults.standard, except: [KeychainSessionCookieVault.installTokenKey])
        remove(in: AppGroup.defaults, except: sharedKeys)
    }

    private static func remove(in defaults: UserDefaults, except kept: Set<String>) {
        for key in defaults.dictionaryRepresentation().keys where !kept.contains(key) {
            defaults.removeObject(forKey: key)
        }
    }

    private static func remove(in folder: URL, except kept: Set<String>) {
        let files = FileManager.default
        for name in (try? files.contentsOfDirectory(atPath: folder.path)) ?? []
        where !kept.contains(name) && !name.hasPrefix(".") {
            try? files.removeItem(at: folder.appendingPathComponent(name))
        }
    }

    // MARK: - The sample state

    private static func fill() {
        let preferences = AppServices.preferences
        preferences.setString(FirstLaunch.bundleVersion, PreferenceKeys.firstLaunchVersion, scope: .standard)
        for key in [
            PreferenceKeys.didCompleteBrowserOnboarding, PreferenceKeys.didDismissSyncSetupHint,
            PreferenceKeys.didRequestReview
        ] {
            preferences.setBool(true, key, scope: .standard)
        }
        fillTabs()
        fillHistory()
        fillArchive()
        fillBookmarks()
    }

    private static func fillTabs() {
        let store = OpenPagesStore.shared
        store.openGroup(name: "Weekend trip", color: .blue, pages: [
            address("https://en.wikivoyage.org/wiki/Copenhagen", "Copenhagen – Travel guide"),
            address("https://en.wikipedia.org/wiki/Tivoli_Gardens", "Tivoli Gardens"),
            address("https://en.wikipedia.org/wiki/Nyhavn", "Nyhavn")
        ], activates: false)
        tab("https://www.swift.org", "Swift.org")
        tab("https://news.ycombinator.com", "Hacker News")
        store.restoreTab(ClosedPage(
            id: UUID(), url: "https://developer.mozilla.org/en-US/docs/Web/HTML", title: "HTML | MDN",
            closedAt: Date(), reason: .manual, split: ClosedSplit(id: "tara-test-split", ratio: 0.5),
            secondURL: "https://developer.mozilla.org/en-US/docs/Web/CSS", secondTitle: "CSS | MDN"
        ), activates: false)
        tab("https://www.eff.org", "Electronic Frontier Foundation")?.model.makePrivate(UUID())
        tab("https://en.wikipedia.org/wiki/Lighthouse", "Lighthouse")

        // The last one was used just now, the others up to two days ago.
        let count = store.tabs.count
        for (index, tab) in store.tabs.enumerated() {
            let time = hours(Double(count - 1 - index) * 6)
            for (place, page) in tab.pages.enumerated() { page.lastUsedAt = time.addingTimeInterval(Double(place)) }
        }
        store.writeKeptPages()
    }

    @discardableResult
    private static func tab(_ url: String, _ title: String) -> OpenPage? {
        OpenPagesStore.shared.restoreTab(
            ClosedPage(id: UUID(), url: url, title: title, closedAt: Date(), reason: .manual), activates: false
        )
    }

    /// Weeks of browsing: several pages a day, one of them often again.
    private static func fillHistory() {
        var visits: [String: BrowserVisit] = [:]
        for (index, page) in pages.enumerated() {
            let time = hours(moment(index, of: pages.count, days: 45))
            let count = 1 + index * 7 % 12
            visits[page.url] = BrowserVisit(
                url: page.url, title: page.title, lastVisited: time, visits: count,
                firstVisited: time.addingTimeInterval(-Double(count - 1) * 86_400),
                // One page that was swiped out of the suggestions.
                neverSuggest: index == 3 ? true : nil
            )
        }
        try? BrowserHistoryStore.shared.add(visits)
    }

    /// Nearly as much as the archive holds: single tabs, groups and Split Views.
    private static func fillArchive() {
        let archive = ClosedPagesStore.shared
        let single = Array(pages.dropFirst(5))
        for (index, page) in single.enumerated() {
            archive.record(
                url: URL(string: page.url), title: page.title, reason: index % 3 == 0 ? .automatic : .manual,
                at: hours(moment(index, of: single.count, days: 28))
            )
        }
        let groups: [(name: String, color: TabGroupColor?, hoursAgo: Double, pages: [String])] = [
            ("Baking", .orange, 7, ["Sourdough", "Rye bread", "Cinnamon roll", "Baker's yeast"]),
            ("New bike", .green, 52, ["Gravel bicycle", "Derailleur", "Bicycle pedal"]),
            ("Museums", nil, 201, ["Louvre", "Rijksmuseum", "Uffizi", "Museo del Prado", "Tate Modern"]),
            ("Winter hike", .purple, 480, ["Snowshoe", "Harz", "Brocken"])
        ]
        for group in groups {
            archive.record(
                group: group.name, color: group.color, pages: group.pages.map { address(wiki($0), $0) },
                reason: .manual, at: hours(group.hoursAgo)
            )
        }
        for (hoursAgo, first, second) in [(30.0, "Espresso", "Moka pot"), (170, "Oslo", "Bergen")] {
            let split = ClosedSplit(id: first, ratio: 0.5)
            archive.recordTab(from: "", pages: [first, second].map {
                ClosedAddress(url: URL(string: wiki($0)), title: $0, split: split)
            }, reason: .manual, at: hours(hoursAgo))
        }
        archive.saveNow()
    }

    /// Page `index` of `count`, newest first: bunched into evenings, denser lately.
    private static func moment(_ index: Int, of count: Int, days: Double) -> Double {
        let day = (days * pow(Double(index) / Double(count), 1.4)).rounded(.down)
        return day * 24 + 0.3 + Double(index * 5 % 9) * 0.6
    }

    private static func wiki(_ title: String) -> String {
        let name = title.replacingOccurrences(of: " ", with: "_")
        return "https://en.wikipedia.org/wiki/" + (name.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? name)
    }

    private static let pages: [(url: String, title: String)] = [
        (wiki("Lighthouse"), "Lighthouse - Wikipedia"),
        ("https://news.ycombinator.com", "Hacker News"),
        ("https://www.swift.org", "Swift.org - Welcome to Swift.org"),
        ("https://github.com/trending", "Trending repositories on GitHub"),
        ("https://en.wikivoyage.org/wiki/Copenhagen", "Copenhagen – Travel guide at Wikivoyage"),
        ("https://www.openstreetmap.org", "OpenStreetMap"),
        ("https://webkit.org/blog/", "Blog | WebKit"),
        ("https://developer.mozilla.org/en-US/docs/Web/HTML", "HTML | MDN"),
        ("https://developer.mozilla.org/en-US/docs/Web/CSS", "CSS | MDN"),
        ("https://www.nasa.gov", "NASA"),
        ("https://apod.nasa.gov/apod/astropix.html", "Astronomy Picture of the Day"),
        ("https://www.gutenberg.org", "Project Gutenberg"),
        ("https://archive.org", "Internet Archive"),
        ("https://www.eff.org/issues/privacy", "Privacy | Electronic Frontier Foundation"),
        ("https://commonmark.org", "CommonMark"),
        ("https://html.spec.whatwg.org", "HTML Standard"),
        ("https://www.python.org", "Welcome to Python.org"),
        ("https://www.rust-lang.org", "Rust Programming Language"),
        ("https://kotlinlang.org", "Kotlin Programming Language"),
        ("https://sqlite.org", "SQLite Home Page")
    ] + [
        "Tivoli Gardens", "Nyhavn", "Aurora", "Fjord", "Tide", "Sailing", "Compass", "Cartography", "Volcano",
        "Glacier", "Honey bee", "Hummingbird", "Red panda", "Octopus", "Blue whale", "Barn owl", "Hedgehog",
        "Oak", "Moss", "Fern", "Lavender", "Bonsai", "Tomato", "Olive oil", "Saffron", "Ramen", "Falafel",
        "Tea", "Chocolate", "Typography", "Helvetica", "Bauhaus", "Letterpress printing", "Origami", "Ceramic",
        "Photography", "Film noir", "Jazz", "Cello", "Synthesizer", "Chess", "Go (game)", "Marathon", "Climbing",
        "Sundial", "Telescope", "Saturn", "Voyager 1", "Black hole", "Prime number", "Fractal", "Möbius strip",
        "Suspension bridge", "Night train", "Tram", "Hot air balloon", "Tokyo", "Lisbon", "Reykjavík", "Edinburgh"
    ].map { (wiki($0), "\($0) - Wikipedia") }

    private static func fillBookmarks() {
        let added = Int64(Date().timeIntervalSince1970 * 1000)
        func page(_ title: String, _ url: String, in folder: String? = nil) -> BookmarkItem {
            BookmarkItem(id: url, kind: .bookmark, title: title, url: url, parentId: folder, dateAdded: added)
        }
        func folder(_ id: String, _ title: String, in parent: String? = nil) -> BookmarkItem {
            BookmarkItem(id: id, kind: .folder, title: title, url: nil, parentId: parent, dateAdded: added)
        }
        try? LocalBookmarksStore.shared.rewrite { $0 = [
            folder("tara-test-web", "Web development"),
            page("MDN Web Docs", "https://developer.mozilla.org", in: "tara-test-web"),
            page("WebKit Blog", "https://webkit.org/blog/", in: "tara-test-web"),
            folder("tara-test-specs", "Specs", in: "tara-test-web"),
            page("HTML Standard", "https://html.spec.whatwg.org", in: "tara-test-specs"),
            folder("tara-test-reading", "Reading"),
            page("Project Gutenberg", "https://www.gutenberg.org", in: "tara-test-reading"),
            page("Internet Archive", "https://archive.org", in: "tara-test-reading"),
            page("Hacker News", "https://news.ycombinator.com"),
            page("Astronomy Picture of the Day", "https://apod.nasa.gov/apod/astropix.html"),
            page("OpenStreetMap", "https://www.openstreetmap.org")
        ] }
    }

    private static func address(_ url: String, _ title: String) -> ClosedAddress {
        ClosedAddress(url: URL(string: url), title: title)
    }

    private static func hours(_ hoursAgo: Double) -> Date { Date().addingTimeInterval(-hoursAgo * 3_600) }

    // MARK: - Pictures

    /// Tabs nobody has looked at have no picture for the tab switcher. Takes
    /// them once, one page after the other, in a web view under the app.
    static func takePictures() async {
        guard UserDefaults.standard.bool(forKey: picturesMissingKey) else { return }
        try? await Task.sleep(for: .seconds(1))
        guard let window = UIApplication.shared.connectedScenes
            .compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first else { return }
        let store = OpenPagesStore.shared
        var size = window.bounds.size
        size.height -= window.safeAreaInsets.top

        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        let webView = WKWebView(frame: .zero, configuration: configuration)
        webView.isUserInteractionEnabled = false
        webView.accessibilityElementsHidden = true
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        window.insertSubview(webView, at: 0)
        defer { webView.removeFromSuperview() }

        var complete = true
        for tab in store.tabs.reversed() {
            webView.frame.size = CGSize(width: size.width, height: tab.isSplit ? size.height / 2 : size.height)
            for page in tab.pages {
                await store.loadShot(of: page)
                guard page.shot == nil, let url = page.url else { continue }
                guard let image = await picture(of: url, in: webView) else { complete = false; continue }
                // Opened or closed meanwhile: it has its own, or needs none.
                guard page.shot == nil, page.url == url, page.isKept, store.page(page.id) != nil else { continue }
                page.shot = image
                store.writeShot(image, of: page)
            }
        }
        if complete { UserDefaults.standard.removeObject(forKey: picturesMissingKey) }
    }

    private static func picture(of url: URL, in webView: WKWebView) async -> UIImage? {
        webView.load(URLRequest(url: url))
        var waits = 0
        repeat {
            try? await Task.sleep(for: .milliseconds(200))
            waits += 1
        } while webView.isLoading && waits < 60
        // Offline, `url` stays empty or on the page before.
        guard !Task.isCancelled, webView.url?.host == url.host, webView.estimatedProgress > 0.5 else { return nil }
        try? await Task.sleep(for: .milliseconds(700))
        let snapshot = WKSnapshotConfiguration()
        snapshot.snapshotWidth = 240
        return try? await webView.takeSnapshot(configuration: snapshot)
    }
}

/// The way back to the sample state, small at the end of Tara Test's Settings.
struct TaraTestStartOverButton: View {
    @State private var isConfirming = false

    var body: some View {
        Button("Start Over") { isConfirming = true }
            .font(.system(size: 15, weight: .medium))
            .buttonStyle(.bordered)
            .buttonBorderShape(.capsule)
            .tint(.secondary)
            .alert("Start over?", isPresented: $isConfirming) {
                Button("Start Over", role: .destructive) { TaraTest.startOver() }
                Button("common.cancel", role: .cancel) {}
            } message: {
                Text("Everything you changed in Tara Test goes, settings and downloads too. A Zen or Ardia sign-in stays. Tara Test closes and starts fresh when you open it again.")
            }
    }
}
#endif
