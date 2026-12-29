import Foundation

/// A big change: a page of its own in the What's New sheet, a card with a
/// moving picture of the app and up to two sentences below it.
struct WhatsNewFeature: Identifiable, Equatable {
    let title: String
    let detail: String
    let scene: WhatsNewScene
    /// The page's background.
    let tint: WhatsNewTint
    /// False leaves it out, e.g. where this iOS version lacks the feature.
    var isAvailable = true

    var id: String { title }
}

/// A small change: a row on the sheet's last page, a symbol, its name and one line.
struct WhatsNewItem: Identifiable, Equatable {
    let symbol: String
    let title: String
    let detail: String
    var isAvailable = true

    var id: String { title }
}

/// The notes on the What's New sheet, replaced as a whole for a release that
/// has something to show: features become cards, items the last page. Either
/// may be empty; with items alone the sheet is that one page. The copy lives
/// here and not in the String Catalog: it is content, not chrome.
struct WhatsNewRelease: Equatable {
    /// The store release these notes belong to, not the running build.
    let version: String
    var features: [WhatsNewFeature] = []
    var items: [WhatsNewItem] = []

    /// 2.2, the update about tabs. The scenes are still to be drawn.
    @MainActor static let latest = WhatsNewRelease(
        version: "2.2",
        features: [
            WhatsNewFeature(
                title: "Split View",
                detail: "See two tabs at once. Open it from the page menu and drag the handle to give one more room.",
                scene: .placeholder(symbol: "rectangle.split.1x2"),
                tint: .forest
            ),
            WhatsNewFeature(
                title: "Tab Groups",
                detail: "Keep tabs that belong together on one card. Hold a tab to add it to a group.",
                scene: .placeholder(symbol: "square.on.square"),
                tint: .sea
            ),
            WhatsNewFeature(
                title: "Pinch Your Tabs",
                detail: "Pinch in the tab switcher to change between large cards and the grid.",
                scene: .placeholder(symbol: "square.grid.2x2"),
                tint: .rose
            ),
            WhatsNewFeature(
                title: "Look at Links First",
                detail: "Links from other apps can open in a sheet first. Turn on “Stage incoming links” in Settings › Tabs.",
                scene: .placeholder(symbol: "link"),
                tint: .lagoon
            ),
            WhatsNewFeature(
                title: "Your Page Menu",
                detail: "Rearrange the page menu, add what you use and hide the rest. It’s in Settings.",
                scene: .placeholder(symbol: "ellipsis.circle"),
                tint: .clay
            ),
            WhatsNewFeature(
                title: "Extensions",
                detail: "Add extensions and your own userscripts, and use them from the page menu. They’re still experimental.",
                scene: .placeholder(symbol: "puzzlepiece.extension"),
                tint: .plum,
                isAvailable: BrowserExtensions.isAvailable
            ),
        ],
        items: [
            WhatsNewItem(symbol: "pin", title: "Keep Tab Open", detail: "It never moves to the archive by itself."),
            WhatsNewItem(symbol: "arrow.up.arrow.down", title: "Sort Your Tabs", detail: "By last use or by date created."),
            WhatsNewItem(symbol: "plus.magnifyingglass", title: "Zoom Any Page", detail: "Even where a website blocks it."),
        ]
    )

    /// This release's notes on GitHub, every change and fix.
    var changelogURL: URL {
        URL(string: "https://github.com/Kjell6/Tara-Browser/releases/tag/v\(version)")!
    }
}

/// Whether the notes still have to be shown. They come up once, at the first
/// plain start of an app that has reached their release.
@MainActor
struct WhatsNewStore {
    private let preferences: PreferencesStoring
    private let currentVersion: String
    private let release: WhatsNewRelease

    init(
        preferences: PreferencesStoring = AppServices.preferences,
        currentVersion: String = FirstLaunch.bundleVersion,
        release: WhatsNewRelease = .latest
    ) {
        self.preferences = preferences
        self.currentVersion = currentVersion
        self.release = release
    }

    /// Only for readers of an earlier version: to a fresh install nothing is
    /// new. While the onboarding is due it comes first, and counts as the
    /// notes (see `HomeView`).
    var shouldPresent: Bool {
        #if DEBUG
        // Shows them again on an installed app.
        if ProcessInfo.processInfo.arguments.contains("-showWhatsNew") { return true }
        #endif
        guard !Self.isVersion(currentVersion, before: release.version),
              preferences.bool(PreferenceKeys.didCompleteBrowserOnboarding, scope: .standard),
              let firstLaunch = preferences.string(PreferenceKeys.firstLaunchVersion, scope: .standard)
        else { return false }
        guard firstLaunch == PreferenceKeys.updatedFromEarlierVersion
            || Self.isVersion(firstLaunch, before: release.version)
        else { return false }
        guard let shown = preferences.string(PreferenceKeys.whatsNewShownVersion, scope: .standard) else { return true }
        return Self.isVersion(shown, before: release.version)
    }

    /// Call when the sheet comes up, not when it goes: an app killed under it
    /// must not show it at every launch.
    /// A build older than the notes has not shown them, whatever its onboarding
    /// told.
    func markPresented() {
        guard !Self.isVersion(currentVersion, before: release.version) else { return }
        preferences.setString(release.version, PreferenceKeys.whatsNewShownVersion, scope: .standard)
    }

    private static func isVersion(_ version: String, before other: String) -> Bool {
        version.compare(other, options: .numeric) == .orderedAscending
    }

    // MARK: This launch

    /// A link or a widget opened the app: the notes wait for a plain start.
    private(set) static var launchHasLink = false
    /// The sheet came up at this launch. The review prompt waits for a later one.
    private(set) static var shownThisLaunch = false

    static func noteLink() { launchHasLink = true }
    static func noteShownAtLaunch() { shownThisLaunch = true }
}
