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
    var url: URL? = nil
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

    /// 2.2, the update about tabs.
    @MainActor static let latest = WhatsNewRelease(
        version: "2.2",
        features: [
            WhatsNewFeature(
                title: "Split View",
                detail: "Compare prices or check a map while you read. Keep both tabs in view without switching back and forth.",
                scene: .split,
                tint: .forest
            ),
            WhatsNewFeature(
                title: "Tab Groups",
                detail: "Keep your tabs organized by grouping pages that belong together.",
                scene: .groups,
                tint: .sea
            ),
            WhatsNewFeature(
                title: "Keep Incoming Links Separate",
                detail: "Open links from other apps in a sheet, like in Little Zen. Keep a page as a regular tab if you need it later.",
                scene: .links,
                tint: .lagoon
            ),
            WhatsNewFeature(
                title: "Switch Between Views",
                detail: "Pinch to switch quickly between Tab Switcher and Grid View. The updated grid makes it easier to keep track of your tabs.",
                scene: .views,
                tint: .rose
            ),
            WhatsNewFeature(
                title: "Customize Your Menu",
                detail: "Choose what appears in the ••• menu and keep your favorite actions within easy reach.",
                scene: .menu,
                tint: .clay
            ),
            WhatsNewFeature(
                title: "Extension Support",
                detail: "Install extensions directly from the Chrome or Firefox store. Support is experimental, so some extensions may not work as expected.",
                scene: .extensions,
                tint: .plum,
                isAvailable: BrowserExtensions.isAvailable
            ),
        ],
        items: [
            WhatsNewItem(symbol: "pin", title: "Keep a Tab Open", detail: "Choose “Keep Tab Open” to stop a tab from being archived automatically."),
            WhatsNewItem(symbol: "speedometer", title: "Faster Browsing", detail: "Tara Browser feels faster and more responsive."),
            WhatsNewItem(symbol: "wrench.and.screwdriver", title: "Bug Fixes", detail: "We fixed several issues, including one where the toolbar covered content at the bottom of a page."),
            WhatsNewItem(symbol: "desktopcomputer", title: "Desktop Sync", detail: "Sync is coming to more desktop browsers. Have one in mind? Share your suggestion on GitHub.", url: URL(string: "https://github.com/Kjell6/Tara-Browser/issues/new?template=feature_request.yml")),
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
