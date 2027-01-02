import Foundation
import UIKit
import WebKit

/// What a page reports to the open pages it belongs to.
@MainActor
protocol MiniBrowserPageHost: AnyObject {
    func canOfferApp(from model: MiniBrowserModel) -> Bool
    func closeEmptyAppWindow(_ model: MiniBrowserModel)
    /// `target=_blank` or `window.open`. Returns the web view of the new page,
    /// built on WebKit's [configuration].
    func openPopup(from model: MiniBrowserModel, url: URL?, configuration: WKWebViewConfiguration, userInitiated: Bool) -> WKWebView?
    func openInNewPage(_ url: URL, from model: MiniBrowserModel)
    /// The page takes its links for a new tab itself.
    var keepsLinksInPage: Bool { get }
    /// A long press on a link: peek it over the browser, or inside the peek
    /// when the link is in the peek itself. `point` is where the finger is,
    /// in window coordinates, so the preview can grow out of it.
    /// `lift` is the pressed link, for the preview to grow out of. True when a
    /// card comes up, false when the link loads without one.
    func peekLink(_ url: URL, from model: MiniBrowserModel, at point: CGPoint?, lift: LinkLift?) -> Bool
    /// `window.close()`.
    func pageRequestedClose(_ model: MiniBrowserModel)
    func pageDidChange(_ model: MiniBrowserModel)
    func pagePrivacyDidChange()
    func extensionLoadProtectionEnded()
    func pageDidStartLoading(_ model: MiniBrowserModel)
    func pageDidFinishLoading(_ model: MiniBrowserModel)
    func pageWillBePinned(_ model: MiniBrowserModel)
    /// Returns true when the page was out of sight and simply went to sleep.
    func pageProcessDidTerminate(_ model: MiniBrowserModel) -> Bool
}

/// One page open on this phone. Pages stay open like in any browser, and on
/// disk, until they are closed or reach the chosen lifetime. They never enter
/// Zen's data.
@MainActor
@Observable
final class OpenPage: Identifiable {
    let id: String
    let model: MiniBrowserModel
    /// Opened from one of a space's own tabs: it stays only once the user
    /// browses away, so the list does not fill with copies of pinned tabs.
    /// One the user pins from here stays like any other page.
    fileprivate(set) var openedFromSpace: Bool
    /// The page a link opened this one from. Back returns there once this
    /// page's own history runs out.
    var openerID: String?
    /// A new tab opened from the tab switcher: given up, it leads back there.
    @ObservationIgnored var openedFromOverview = false
    /// When the page was saved to stay; nil until then.
    var keptAt: Date?
    /// "Keep tab open": the tab stays past the chosen lifetime and through Close
    /// All, until it is closed itself.
    var staysOpen = false
    /// The tab group this page is in; nil for a tab on its own.
    var groupID: String?
    var lastUsedAt: Date
    /// When the tab was opened. It never changes, unlike `lastUsedAt`.
    let createdAt: Date
    /// The page as it last looked, for the list and the address bar swipe.
    var shot: UIImage?
    /// Bumped when `shot` is let go, so a load still under way does not bring it back.
    @ObservationIgnored var shotGeneration = 0
    /// Counts started pictures, and which one `shot` is: an older one that
    /// comes out late does not take a newer one's place.
    @ObservationIgnored var shotsStarted = 0
    @ObservationIgnored var shotTaken = 0
    /// The pictures still to be taken after a load.
    @ObservationIgnored var laterShots: Task<Void, Never>?
    /// True when `shot` is the picture on disk, so letting go of it loses nothing.
    @ObservationIgnored var dropAfterWrite = false
    @ObservationIgnored var shotStored = false
    /// WebKit's history blob while the page has no web view.
    @ObservationIgnored var history: Any?

    var isKept: Bool { keptAt != nil }
    var url: URL? { model.pageURL }
    var title: String {
        guard let url else { return String(localized: "kept.new_page") }
        return PageTitle.headline(model.pageTitle, url: url)
    }

    init(
        id: String = UUID().uuidString,
        model: MiniBrowserModel,
        openedFromSpace: Bool = false,
        openerID: String? = nil,
        keptAt: Date? = nil,
        lastUsedAt: Date,
        createdAt: Date? = nil
    ) {
        self.id = id
        self.model = model
        self.openedFromSpace = openedFromSpace
        self.openerID = openerID
        self.keptAt = keptAt
        self.lastUsedAt = lastUsedAt
        // A new page is first used the moment it is made.
        self.createdAt = createdAt ?? lastUsedAt
    }
}

/// Which half of a split a page sits in. The first is the top page upright
/// and the left one sideways; the second is the bottom or right page.
enum SplitPane: Int, Codable, CaseIterable {
    case first = 0
    case second = 1
}

/// One tab made of two open pages. Both pages stay in `OpenPagesStore.pages`
/// like any others; the split only joins them as one tab in the deck, the
/// address bar's order and the screen. Local to this phone.
struct OpenSplit: Identifiable, Equatable {
    let id: String
    var firstID: String
    var secondID: String
    /// First pane's share of the room left after the gap: 0.2...0.8.
    var ratio: CGFloat = 0.5

    func pageID(_ side: SplitPane) -> String {
        side == .first ? firstID : secondID
    }

    func otherID(than pageID: String) -> String? {
        if pageID == firstID { return secondID }
        if pageID == secondID { return firstID }
        return nil
    }

    func side(of pageID: String) -> SplitPane? {
        if pageID == firstID { return .first }
        if pageID == secondID { return .second }
        return nil
    }
}

/// Tabs that share one card in the tab switcher. The pages say which group
/// they are in; a group goes with its last page. Local to this phone.
struct OpenTabGroup: Identifiable, Equatable {
    let id: String
    var name: String
    var color: TabGroupColor?
}

/// One card in the tab switcher and one stop in the swipe order: a normal
/// page, or a split's two pages in their split order. In the tab switcher
/// alone it can also be a whole group (`OpenPagesStore.cards(in:)`).
struct OpenTab: Identifiable {
    /// The page id for a normal tab, the split id for a split, the group id
    /// for a group.
    let id: String
    let split: OpenSplit?
    /// In split order: first (top/left), second (bottom/right). For a group
    /// the pages of all its tabs.
    let pages: [OpenPage]
    var group: OpenTabGroup?
    /// A group's tabs in the deck's order; empty for anything else.
    var members: [OpenTab] = []

    /// The tab a card shows: a group's front one, otherwise this one.
    var face: OpenTab { members.last ?? self }
    /// The group this tab is in. A split's halves are always in the same one.
    @MainActor var groupID: String? { group == nil ? pages.first?.groupID : nil }

    var primary: OpenPage { pages[0] }
    var secondary: OpenPage? { pages.count > 1 ? pages[1] : nil }
    var isSplit: Bool { split != nil }
    /// A split goes as one tab, so one half is enough to keep it. In a group
    /// each tab answers for itself.
    var staysOpen: Bool { group == nil && pages.contains(where: \.staysOpen) }

    func contains(_ pageID: String?) -> Bool {
        guard let pageID else { return false }
        return pages.contains { $0.id == pageID }
    }

    func page(_ id: String?) -> OpenPage? {
        pages.first { $0.id == id }
    }
}

/// Where a split's bar stands when that is not the bottom of the screen, where
/// an ordinary tab has its own: above the gap, or under one side.
struct RaisedBarPlace: Equatable {
    let side: SplitPane
    let ratio: CGFloat

    /// Nil for a bar at the bottom: a normal tab's, and the lower half's.
    init?(of pageID: String?, in split: OpenSplit?, sideBySide: Bool) {
        guard let pageID, let split, let side = split.side(of: pageID),
              sideBySide || side == .first else { return nil }
        self.side = side
        ratio = split.ratio
    }

    /// Swiping to a tab whose bar stands elsewhere, the bar is gone by half
    /// the way, so it never floats over the arriving page.
    static func fade(moved: CGFloat, span: CGFloat) -> Double {
        guard span > 0 else { return 1 }
        return Double(max(0, 1 - abs(moved) / (span / 2)))
    }
}

/// How long a page stays once the user has left it. A month by default.
enum KeptPageLifetime: String, CaseIterable, Identifiable {
    case twelveHours = "twelve_hours"
    case day
    case threeDays = "three_days"
    case week
    case month
    case never

    var id: String { rawValue }

    var title: String {
        switch self {
        case .twelveHours: return String(localized: "settings.kept_lifetime.twelve_hours")
        case .day: return String(localized: "settings.kept_lifetime.twenty_four_hours")
        case .threeDays: return String(localized: "settings.kept_lifetime.three_days")
        case .week: return String(localized: "settings.kept_lifetime.week")
        case .month: return String(localized: "settings.kept_lifetime.month")
        case .never: return String(localized: "settings.kept_lifetime.never")
        }
    }

    var interval: TimeInterval? {
        switch self {
        case .twelveHours: return 43_200
        case .day: return 86_400
        case .threeDays: return 3 * 86_400
        case .week: return 7 * 86_400
        case .month: return 30 * 86_400
        case .never: return nil
        }
    }

    /// The value beside "Archive inactive tabs": the menu's choice without its
    /// "After", so the row stays on one line at every width.
    var shortTitle: String {
        switch self {
        case .twelveHours: return String(localized: "settings.kept_lifetime_short.twelve_hours")
        case .day: return String(localized: "settings.kept_lifetime_short.twenty_four_hours")
        case .threeDays: return String(localized: "settings.kept_lifetime_short.three_days")
        case .week: return String(localized: "settings.kept_lifetime_short.week")
        case .month: return String(localized: "settings.kept_lifetime_short.month")
        case .never: return String(localized: "settings.kept_lifetime.never")
        }
    }

    /// The archive's note under its lifetime row: what lands there, and when.
    func archiveFooter(withGroups archivesGroupedTabs: Bool) -> String {
        guard self != .never else { return tabsFooter }
        let groups = archivesGroupedTabs
            ? String(localized: "archive.footer.groups") : String(localized: "archive.footer.groups_stay")
        return "\(tabsFooter) \(groups)"
    }

    private var tabsFooter: String {
        switch self {
        case .twelveHours: return String(localized: "archive.footer.twelve_hours")
        case .day: return String(localized: "archive.footer.twenty_four_hours")
        case .threeDays: return String(localized: "archive.footer.three_days")
        case .week: return String(localized: "archive.footer.week")
        case .month: return String(localized: "archive.footer.month")
        case .never: return String(localized: "archive.footer.never")
        }
    }

    @MainActor
    static func stored(in preferences: PreferencesStoring) -> KeptPageLifetime {
        preferences.string(PreferenceKeys.keptPageLifetime, scope: .standard)
            .flatMap(KeptPageLifetime.init(rawValue:)) ?? .month
    }

    @MainActor
    func store(in preferences: PreferencesStoring) {
        preferences.setString(rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
    }
}

/// What ending a browser session does with a page.
enum LeaveAction: Equatable {
    case update
    case keep
    case discard
}

/// How ending the address edit of a page that never got an address goes. Such
/// a page is a tab the user did not want: it closes instead of staying empty.
enum EmptyAddressEnding: Equatable {
    /// The page before it comes back on screen.
    case back(previousID: String)
    /// It was opened from the open pages' overview, or nothing came before it:
    /// the overview takes its place.
    case overview
}

enum KeptPagesPolicy {
    /// Any page stays, and a kept one takes its latest address. A page is not
    /// kept when there is nothing worth reopening (no web address, a failed
    /// load), or when it is a space's tab that was opened and left without
    /// browsing away from it. Pinning a page never closes it.
    static func onLeave(
        isKept: Bool,
        url: URL?,
        failed: Bool,
        openedFromSpace: Bool,
        browsedAway: Bool
    ) -> LeaveAction {
        if isKept { return .update }
        guard let scheme = url?.scheme?.lowercased(), scheme == "https" || scheme == "http" else { return .discard }
        if failed { return .discard }
        if openedFromSpace && !browsedAway { return .discard }
        return .keep
    }
}

/// What a preview was opened from. A tab in the spaces opens as a page; a
/// link long-pressed in a page takes over that page instead.
enum PeekOrigin {
    case space
    case link(from: MiniBrowserModel)
}

/// Every page open on this phone, the one on screen and what stays on disk.
///
/// The pages live here and not in the browser view, so they outlast it, the way
/// tabs outlast a browser window. Pages stay when the browser closes, unless
/// there is nothing worth reopening, and they close by themselves once the
/// chosen lifetime passes. Only the most recently used pages hold a web view;
/// the others sleep with their history and wake when they are shown. Every page
/// that stays is written to Application Support as one JSON file plus a picture
/// and a history file per page. They belong to the phone and not to the account,
/// so signing out keeps them.
@MainActor
@Observable
final class OpenPagesStore: MiniBrowserPageHost {
    static let shared: OpenPagesStore = {
        let store = OpenPagesStore(
            directory: FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("OpenPages", isDirectory: true)
        )
        store.observeSystem()
        BrowserExtensions.connect(store)
        return store
    }()

    /// The page of a link another app handed over, while it is no tab: see
    /// `LinkSheet`. It is on disk too, so a page the app was ended with can
    /// still go to the archive at the next launch.
    static let linkSheet: OpenPagesStore = {
        let store = OpenPagesStore(
            directory: FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("LinkSheet", isDirectory: true),
            isLinkSheet: true
        )
        store.observeSystem()
        BrowserExtensions.connectLinkSheet(store)
        return store
    }()

    /// Pages with a live web view, the one on screen included. A live page
    /// comes back instantly with its scripts still running; each one costs a
    /// web content process.
    nonisolated static let liveLimit = 4

    /// Oldest first; new pages join at the end, or right after their opener.
    private(set) var pages: [OpenPage] = [] {
        didSet { notifyPagesChange() }
    }
    /// Pages opened, closed, or came to the front. For the extensions.
    @ObservationIgnored var onPagesChange: (() -> Void)?
    // Moving a live preview into pages must never look like closing its tab.
    @ObservationIgnored private var promotingPeek = false

    private func notifyPagesChange() {
        if !promotingPeek { onPagesChange?() }
    }
    /// Splits joining two pages as one tab. Local like the pages themselves.
    private(set) var splits: [OpenSplit] = []
    /// Tab groups, the oldest first. Local like the pages themselves.
    private(set) var groups: [OpenTabGroup] = []
    /// The page on screen; nil while the browser is closed.
    private(set) var activeID: String? {
        didSet {
            // Another page came to the front (a link from another app, say):
            // the picker went with the page it was opened from.
            if pendingSplitFirstID != nil, pendingSplitFirstID != activeID { pendingSplitFirstID = nil }
            if activeID != oldValue { notifyPagesChange() }
            guard let activeID, let split = split(containing: activeID) else { return }
            lastActiveHalf[split.id] = activeID
        }
    }
    /// The half each split was last used in, so coming back to the tab does
    /// not move the bar to its other half. Not persisted.
    @ObservationIgnored private var lastActiveHalf: [String: String] = [:]
    /// A sheet that came up on its own covers the browser: the address field
    /// gives up the keyboard, but its search stays open and goes on after.
    var holdsAddressKeyboard = false
    /// Under the link sheet too: the search behind it waits for the keyboard.
    var keepsKeyboardAway: Bool { holdsAddressKeyboard || (!isLinkSheet && LinkSheet.shared.isShown) }
    /// The current page whose split is waiting for its second pane and page.
    /// Not persisted: closing the picker ends it.
    private(set) var pendingSplitFirstID: String?
    var isSettingUpSplit: Bool { pendingSplitFirstID != nil }

    /// A tab from a space, floating over the spaces instead of opening: not a
    /// page yet. It never enters `pages`, is never saved and keeps out of the
    /// tab switcher, so it either goes or becomes a real page.
    private(set) var peek: MiniBrowserModel? {
        didSet { notifyPagesChange() }
    }
    /// Where the preview came from, so its controls know what opening means.
    private(set) var peekOrigin: PeekOrigin?
    /// Where the finger held the link that raised the preview, in window
    /// coordinates: the card grows out of it and shrinks back into it.
    private(set) var peekAnchor: CGPoint?
    /// That link lifted off its page, when the page could tell where it is:
    /// the card starts as exactly this piece of it.
    private(set) var peekLift: LinkLift?
    /// A link's preview is being taken into its page: the card grows over
    /// the screen while the page loads the link, and the browser's bar is
    /// already back above it.
    private(set) var peekOpening = false
    /// The tab switcher covers the page: nothing behind it can offer an app.
    @ObservationIgnored var isShowingOverview = false

    /// Groups and Split Views whose save failed: another try writes the same records.
    @ObservationIgnored var failedSaves = FailedSaves()

    /// Whether this account can write normal tabs, and the spaces that still
    /// take pinned ones only. Follows the synced browser.
    @ObservationIgnored var pinnedOnlySpaces: Set<String> = [] {
        didSet { pages.forEach { $0.model.pinnedOnlySpaces = pinnedOnlySpaces } }
    }
    @ObservationIgnored var allowsNormalTabs = false {
        didSet { pages.forEach { $0.model.allowsNormalTabs = allowsNormalTabs } }
    }

    /// Whether saving into a space is offered. Follows the signed-in state:
    /// signed out, every page's pin control is off.
    var canSave = true {
        didSet {
            pages.forEach { $0.model.canSave = canSave }
            // An open preview follows too, so its menu drops the signed-in
            // actions on sign-out as the page menu does.
            peek?.canSave = canSave
        }
    }

    /// These pages are the link sheet's, not tabs. Links that ask for a new
    /// tab stay in the page, and nothing here is offered as one.
    @ObservationIgnored let isLinkSheet: Bool
    @ObservationIgnored private let directory: URL
    /// Every write and removal happens here, in the order it was asked for, so
    /// neither encoding nor the disk holds up the main thread, and a write
    /// still under way never brings back the file of a page that just went.
    private nonisolated static let disk = DispatchQueue(label: "open-pages", qos: .userInitiated)
    /// The newest page list on its way to the disk. An older one skips itself.
    @ObservationIgnored private let newestList = PageListTicket()
    @ObservationIgnored private let preferences: PreferencesStoring
    @ObservationIgnored private let now: () -> Date
    /// Where a page that closes leaves its address for the archive. Injected
    /// in tests, which never write the reader's own list.
    @ObservationIgnored private let closedPages: ClosedPagesStore
    /// Page ids in the order the address bar swipes through, while switching.
    private var switchingOrder: [String]?
    /// What it was before a swipe back to an opener moved that one.
    private var orderBeforeReturning: [String]?
    @ObservationIgnored private var isReturning = false
    @ObservationIgnored private var switchingRelease: Task<Void, Never>?
    @ObservationIgnored private let sessionCookies: BrowserSessionCookies?
    @ObservationIgnored private let makeModel: @MainActor (URL?) -> MiniBrowserModel
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    init(
        directory: URL,
        preferences: PreferencesStoring = AppServices.preferences,
        now: @escaping () -> Date = Date.init,
        closedPages: ClosedPagesStore? = nil,
        sessionCookies: BrowserSessionCookies? = nil,
        isLinkSheet: Bool = false,
        makeModel: @escaping @MainActor (URL?) -> MiniBrowserModel = { MiniBrowserModel(initialURL: $0) }
    ) {
        self.isLinkSheet = isLinkSheet
        self.directory = directory
        self.preferences = preferences
        self.now = now
        self.closedPages = closedPages ?? ClosedPagesStore.shared
        self.sessionCookies = sessionCookies
        self.makeModel = makeModel
        let saved = Self.read(from: directory)
        pages = saved.map { saved in
            let model = makeModel(saved.url)
            model.restore(title: saved.title, zoom: saved.zoom, desktop: saved.desktop)
            // Written before each private page had a store of its own: a fresh one.
            if let id = saved.privateDataID ?? (saved.isPrivate == true ? UUID() : nil) {
                model.makePrivate(id)
            }
            model.markAddressAsVisited()
            let page = OpenPage(
                id: saved.id, model: model, keptAt: saved.keptAt, lastUsedAt: saved.lastUsedAt,
                // Written before pages kept it: the first save came right after.
                createdAt: saved.createdAt ?? saved.keptAt
            )
            page.staysOpen = saved.staysOpen ?? false
            page.groupID = saved.groupID
            model.host = self
            return page
        }
        splits = Self.restoredSplits(from: saved, pages: pages)
        groups = Self.restoredGroups(from: saved)
        closeExpired()
        // Their sign-ins stay; what an earlier run left without a page goes.
        // The link sheet knows none of them and must not clear the tabs' own.
        if !isLinkSheet { PrivateBrowsing.startUp(keeping: privateDataIDs) }
    }

    // MARK: - Reading

    var active: OpenPage? {
        guard let activeID else { return nil }
        return page(activeID)
    }

    func page(_ id: String) -> OpenPage? {
        pages.first { $0.id == id }
    }

    /// Puts the page used last back on screen: what "Last tab" does when the
    /// app starts. False when no page stayed, so the overview shows instead.
    @discardableResult
    func reopenLastUsed() -> Bool {
        guard let last = pages.max(by: { $0.lastUsedAt < $1.lastUsedAt }) else { return false }
        activate(last.id)
        return true
    }

    // MARK: - Tabs and splits

    /// One entry per tab in list order: a split once, in its split order.
    var tabs: [OpenTab] {
        let pages = self.pages
        guard !splits.isEmpty else { return pages.map { OpenTab(id: $0.id, split: nil, pages: [$0]) } }
        var seen = Set<String>()
        var result: [OpenTab] = []
        for page in pages {
            if let split = split(containing: page.id) {
                guard seen.insert(split.id).inserted else { continue }
                let members = [self.page(split.firstID), self.page(split.secondID)].compactMap { $0 }
                if members.count == 2 {
                    result.append(OpenTab(id: split.id, split: split, pages: members))
                } else if let only = members.first {
                    result.append(OpenTab(id: only.id, split: nil, pages: [only]))
                }
            } else {
                result.append(OpenTab(id: page.id, split: nil, pages: [page]))
            }
        }
        return result
    }

    func tab(id: String) -> OpenTab? {
        tabs.first { $0.id == id }
    }

    func tab(containing pageID: String) -> OpenTab? {
        if let split = split(containing: pageID) {
            let members = [self.page(split.firstID), self.page(split.secondID)].compactMap { $0 }
            guard !members.isEmpty else { return nil }
            if members.count == 2 {
                return OpenTab(id: split.id, split: split, pages: members)
            }
            return OpenTab(id: members[0].id, split: nil, pages: members)
        }
        guard let found = page(pageID) else { return nil }
        return OpenTab(id: found.id, split: nil, pages: [found])
    }

    var activeTab: OpenTab? {
        activeID.flatMap { tab(containing: $0) }
    }

    /// Whether the page shows on screen: the active one, or the other half of
    /// its split.
    func isOnScreen(_ page: OpenPage) -> Bool {
        activeTab?.contains(page.id) == true
    }

    func tabID(for pageID: String) -> String? {
        split(containing: pageID)?.id ?? (page(pageID) != nil ? pageID : nil)
    }

    /// The name a deck card or accessibility label shows for a tab.
    func title(of tab: OpenTab) -> String {
        tab.pages.map(\.title).joined(separator: " · ")
    }

    func split(_ id: String) -> OpenSplit? {
        splits.first { $0.id == id }
    }

    func split(containing pageID: String) -> OpenSplit? {
        splits.first { $0.firstID == pageID || $0.secondID == pageID }
    }

    /// The page a tab's card and swipes stand for: the active one in the tab
    /// on screen, otherwise the half of the split that was used last.
    func representative(of tab: OpenTab) -> OpenPage {
        tab.page(activeID) ?? tab.page(lastActiveHalf[tab.id]) ?? tab.primary
    }

    private func lastUsed(_ tab: OpenTab) -> Date {
        tab.pages.map(\.lastUsedAt).max() ?? .distantPast
    }

    /// Least recently used first, the tab on screen last: the order of the
    /// deck, where further right is more recent, as with the running apps.
    var recencyTabs: [OpenTab] {
        let active = activeID
        let tabs = self.tabs
        return tabs.filter { !$0.contains(active) }
            .map { (tab: $0, used: lastUsed($0)) }
            .sorted { $0.used < $1.used }
            .map(\.tab)
            + tabs.filter { $0.contains(active) }
    }

    private func created(_ tab: OpenTab) -> Date {
        tab.pages.map(\.createdAt).max() ?? .distantPast
    }

    /// The tabs in the order chosen in Settings, the newest last. By creation
    /// date the tab on screen keeps its place among the others.
    var sortedTabs: [OpenTab] {
        switch TabSortOrder.stored(in: preferences) {
        case .lastUsed: return recencyTabs
        case .created: return tabs.sorted { created($0) < created($1) }
        }
    }

    /// Least recently used first, the page on screen last: the order of the
    /// deck, where further right is more recent, as with the running apps.
    var recencyOrder: [OpenPage] {
        recencyTabs.map(representative)
    }

    /// The order the deck and the address bar share. It holds still while the
    /// user is switching, so swiping back lands on the page just left and a
    /// page swiped to does not jump to the front of the deck yet.
    var deckTabs: [OpenTab] {
        guard let switchingOrder else { return sortedTabs }
        // Asked for on every step of a swipe: the tabs are put together once.
        let tabs = self.tabs
        let byID = Dictionary(tabs.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let known = switchingOrder.compactMap { byID[$0] }
        let seen = Set(switchingOrder)
        return known + tabs.filter { !seen.contains($0.id) }
    }

    /// The tab switcher's cards: at its top level each group is one card,
    /// standing where its newest tab does; inside a group, that group's tabs.
    func cards(in groupID: String? = nil) -> [OpenTab] {
        let ordered = deckTabs
        if let groupID { return ordered.filter { $0.groupID == groupID } }
        var seen = Set<String>()
        var cards: [OpenTab] = []
        for tab in ordered.reversed() {
            guard let group = tab.groupID.flatMap(tabGroup) else {
                cards.append(tab)
                continue
            }
            if seen.insert(group.id).inserted { cards.append(card(of: group, among: ordered)) }
        }
        return cards.reversed()
    }

    /// The cards "Add tabs" offers: a tab in another group has to leave that
    /// one first, as in its own menu.
    var ungroupedTabs: [OpenTab] { cards().filter { $0.group == nil } }

    /// The tab switcher's cards as the split picker offers them beside this
    /// page, in the same order. A split's halves stand apart, since one page is
    /// picked.
    func splitChoices(besides firstID: String, in groupID: String? = nil) -> [OpenTab] {
        func offers(_ page: OpenPage) -> Bool { page.id != firstID && page.url != nil }
        let byCreation = TabSortOrder.stored(in: preferences) == .created
        return cards(in: groupID).flatMap { card -> [OpenTab] in
            guard let group = card.group else {
                return card.pages.filter(offers)
                    .sorted { byCreation ? $0.createdAt < $1.createdAt : $0.lastUsedAt < $1.lastUsedAt }
                    .map { OpenTab(id: $0.id, split: nil, pages: [$0]) }
            }
            // Its card holds its tabs as in the tab switcher, splits whole.
            let members = card.members.filter { !$0.contains(firstID) && $0.pages.contains(where: offers) }
            guard !members.isEmpty else { return [] }
            return [OpenTab(id: group.id, split: nil, pages: members.flatMap(\.pages), group: group, members: members)]
        }
    }

    private func card(of group: OpenTabGroup, among ordered: [OpenTab]) -> OpenTab {
        let members = ordered.filter { $0.groupID == group.id }
        return OpenTab(id: group.id, split: nil, pages: members.flatMap(\.pages), group: group, members: members)
    }

    var deckOrder: [OpenPage] {
        deckTabs.map(representative)
    }

    /// The tabs either side of the active one, for the address bar swipe:
    /// the same neighbours the deck shows it between.
    var neighbourTabs: (previous: OpenTab?, next: OpenTab?) {
        // A new page without an address stands right of the page it was opened
        // from, wherever that one is, until it loads and takes its own place.
        if TabSortOrder.stored(in: preferences) == .created, let active, active.url == nil {
            return (recencyTabs.dropLast().last { $0.groupID == active.groupID }, nil)
        }
        guard let activeID, let current = tab(containing: activeID) else { return (nil, nil) }
        // The swipe stays where the reader is: among a group's tabs, or among
        // those in none. A swipe back reaches the opener wherever it is.
        let ordered = isReturning ? deckTabs : deckTabs.filter { $0.groupID == current.groupID }
        guard let index = ordered.firstIndex(where: { $0.id == current.id }) else { return (nil, nil) }
        return (
            index > 0 ? ordered[index - 1] : nil,
            index < ordered.count - 1 ? ordered[index + 1] : nil
        )
    }

    /// The pages either side of the active one, for the address bar swipe:
    /// the same neighbours the deck shows it between.
    var neighbours: (previous: OpenPage?, next: OpenPage?) {
        let around = neighbourTabs
        return (around.previous.map(representative), around.next.map(representative))
    }

    /// Counts the times the keyboard asked the link preview to close, which
    /// then goes the way a tap beside it sends it.
    var peekCloseRequests = 0

    /// A swipe started: the order stays as it is until the user settles.
    func beginSwitching() {
        switchingRelease?.cancel()
        if switchingOrder == nil { switchingOrder = sortedTabs.map(\.id) }
    }

    /// The keyboard switches tabs: the order holds as for a swipe, and the tab
    /// a slide in that direction leads to comes back. Past the last one it goes
    /// on at the other end, which moves over there for it.
    func beginSwitching(byKeyboard forward: Bool) -> (page: OpenPage, toLeft: Bool)? {
        beginSwitching()
        isReturning = false
        // The deck has the last used tabs on the left, so there the way on is back.
        let toLeft = (TabSortOrder.stored(in: preferences) == .lastUsed) == forward
        if let activeID, let current = tab(containing: activeID) {
            let level = deckTabs.filter { $0.groupID == current.groupID }.map(\.id)
            switchingOrder = Self.wrapped(
                deckTabs.map(\.id), level: level, around: current.id, toLeft: toLeft
            )
        }
        // A new page without an address may have a neighbour on one side only.
        if let page = toLeft ? neighbours.previous : neighbours.next { return (page, toLeft) }
        return (toLeft ? neighbours.next : neighbours.previous).map { ($0, !toLeft) }
    }

    /// `order` with the tab from the other end of `level` beside `current`,
    /// when nothing stands there on that side.
    nonisolated static func wrapped(
        _ order: [String], level: [String], around current: String, toLeft: Bool
    ) -> [String] {
        guard level.count > 1, let first = level.first, let last = level.last,
              current == (toLeft ? first : last) else { return order }
        let moved = toLeft ? last : first
        var order = order.filter { $0 != moved }
        guard let place = order.firstIndex(of: current) else { return order }
        order.insert(moved, at: toLeft ? place : place + 1)
        return order
    }

    /// The page that comes on screen once this one closes, which `removePages`
    /// picks by the same rule: the one that opened it, or the one used last.
    func successor(of page: OpenPage) -> OpenPage? {
        page.openerID.flatMap(self.page)
            ?? pages.filter { $0.id != page.id }.max { $0.lastUsedAt < $1.lastUsedAt }
    }

    /// A swipe back from a page to the one that opened it: that one stands
    /// right before it for as long as the swipe goes, wherever it was used last.
    func beginReturning(from id: String, to openerID: String) {
        switchingRelease?.cancel()
        guard let leaving = tabID(for: id), let opener = tabID(for: openerID), leaving != opener else { return }
        var order = deckTabs.map(\.id).filter { $0 != opener }
        order.insert(opener, at: order.firstIndex(of: leaving) ?? order.endIndex)
        orderBeforeReturning = switchingOrder
        isReturning = true
        switchingOrder = order
    }

    /// The swipe back let go too early: the tabs stand as they did before it,
    /// unless something else has settled their order since.
    func cancelReturning() {
        guard isReturning else { return }
        isReturning = false
        switchingOrder = orderBeforeReturning
        orderBeforeReturning = nil
    }

    /// A swipe ended. A page stayed on for a moment becomes the most recent
    /// one, the way a running app moves to the front once it has been used.
    func finishSwitching(after delay: Duration = .seconds(3)) {
        switchingRelease?.cancel()
        switchingRelease = Task { @MainActor [weak self] in
            try? await Task.sleep(for: delay)
            guard !Task.isCancelled else { return }
            self?.switchingOrder = nil
            self?.isReturning = false
            // A swipe wakes its neighbours, two pages for each split, and one
            // that came back to its tab activates nothing that would trim them.
            self?.trimLivePages()
        }
    }

    /// A page was chosen in the deck: it is the current one at once.
    func releaseSwitchingOrder() {
        switchingRelease?.cancel()
        switchingOrder = nil
        isReturning = false
    }

    // MARK: - Opening and switching

    /// Opens a new page and puts it on screen.
    @discardableResult
    func open(
        url: URL?, title: String? = nil, openedFromSpace: Bool = false, groupID: String? = nil
    ) -> OpenPage {
        let model = makeModel(url)
        if let title { model.restore(title: title) }
        let page = OpenPage(model: model, openedFromSpace: openedFromSpace, lastUsedAt: now())
        page.groupID = groupID.flatMap(tabGroup)?.id
        return insert(page, after: nil)
    }

    /// Shows `url` as a preview. A preview already up goes. It loads right
    /// away, so opening it needs no second request.
    func startPeek(
        url: URL,
        title: String?,
        origin: PeekOrigin = .space,
        anchor: CGPoint? = nil,
        lift: LinkLift? = nil
    ) {
        endPeek()
        let model = makeModel(url)
        if let title { model.restore(title: title) }
        model.host = self
        model.allowsNormalTabs = allowsNormalTabs
        model.pinnedOnlySpaces = pinnedOnlySpaces
        model.canSave = canSave
        // Looked at, not opened: a preview writes no browser history.
        model.isPreview = true
        // A link from a private page is previewed privately, in that page's
        // own store, so it sees the same sign-ins and leaves nothing behind.
        if case .link(let opener) = origin {
            model.inheritPrivacy(from: opener, sharingData: true)
            opener.peekingLink = url
        }
        peek = model
        peekOrigin = origin
        peekAnchor = anchor
        peekLift = lift
        peekOpening = false
        model.wake(history: nil, session: sessionCookies)
    }

    /// Lets the preview go: its web view is released and nothing stays behind.
    /// No history is saved and nothing is persisted.
    func endPeek() {
        guard let model = peek else { return }
        released(peekOrigin)
        peek = nil
        peekOrigin = nil
        peekAnchor = nil
        peekLift = nil
        peekOpening = false
        model.didLeaveScreen()
        // A press inside the preview is over with it.
        model.peekingLink = nil
        model.sleep()
        discardPreviewData(model)
    }

    /// A preview is going: the press that raised its card over a page is over,
    /// so its release guard goes too and a later tap follows its link as any.
    private func released(_ origin: PeekOrigin?) {
        guard case .link(let opener) = origin else { return }
        opener.peekingLink = nil
        opener.peekEnded()
    }

    /// Ends a link's preview, and only a link's: a space's preview belongs to
    /// the spaces screen and stays when the browser's cover goes.
    func endLinkPeek() {
        guard case .link = peekOrigin else { return }
        endPeek()
    }

    /// Opens the preview as a real page, keeping its live web view, so the page
    /// carries on where the reader left it. Nil when no preview was up.
    @discardableResult
    func openPeekAsPage() -> OpenPage? {
        guard let model = peek else { return nil }
        // A link's preview becomes a page beside the one it was pressed in,
        // as a link opened in a new page does: Back returns there.
        var opener: OpenPage?
        if case .link(let from) = peekOrigin {
            opener = pages.first { $0.model === from }
        }
        promotingPeek = true
        defer {
            promotingPeek = false
            notifyPagesChange()
        }
        released(peekOrigin)
        peek = nil
        peekOrigin = nil
        peekAnchor = nil
        peekLift = nil
        peekOpening = false
        let page = insert(
            OpenPage(model: model, openedFromSpace: false, openerID: opener?.id, lastUsedAt: now()),
            after: opener
        )
        // It is a page now: no press is pending on it, and the address it was
        // showing counts as a visit.
        model.peekingLink = nil
        model.recordVisitOnceAsPage()
        return page
    }

    /// A page the browser slides to from the one on screen, the way the
    /// bar's swipe does. Set when a preview opens in a new tab; the browser
    /// takes it and runs the slide.
    var slideTarget: String?

    /// Opens a link's preview as a new tab right of the page it was pressed
    /// in, without showing it yet: the browser slides over to it (see
    /// `slideTarget`), so it reads as a tab of its own. Anything else opens
    /// the plain way.
    @discardableResult
    func openPeekInNewTab() -> OpenPage? {
        guard case .link(let from) = peekOrigin, let model = peek,
              let opener = pages.first(where: { $0.model === from }), opener.id == activeID else {
            return openPeekAsPage()
        }
        promotingPeek = true
        defer {
            promotingPeek = false
            notifyPagesChange()
        }
        released(peekOrigin)
        peek = nil
        peekOrigin = nil
        peekAnchor = nil
        peekLift = nil
        peekOpening = false
        // The order holds still for the slide, with the new tab as the page's
        // right neighbour: where the bar's swipe finds the next page.
        beginSwitching()
        let page = insert(
            OpenPage(model: model, openedFromSpace: false, openerID: opener.id, lastUsedAt: now()),
            after: opener,
            activates: false
        )
        if var order = switchingOrder, let index = order.firstIndex(of: opener.id) {
            order.removeAll { $0 == page.id }
            order.insert(page.id, at: index + 1)
            switchingOrder = order
        } else if var order = switchingOrder, let openerTab = tabID(for: opener.id),
                  let index = order.firstIndex(of: openerTab) {
            order.removeAll { $0 == page.id }
            order.insert(page.id, at: index + 1)
            switchingOrder = order
        }
        model.peekingLink = nil
        model.recordVisitOnceAsPage()
        slideTarget = page.id
        return page
    }

    // MARK: - Tab groups

    func tabGroup(_ id: String) -> OpenTabGroup? {
        groups.first { $0.id == id }
    }

    /// Puts a tab into a group of its own.
    @discardableResult
    func makeGroup(with tab: OpenTab) -> OpenTabGroup {
        let group = OpenTabGroup(id: UUID().uuidString, name: String(localized: "group.new"))
        groups.append(group)
        add(tab, toGroup: group.id)
        return group
    }

    /// Puts a tab into a group, out of any it was in before. Sorting it in is
    /// a reason to stay, so a space's untouched tab stays as well.
    func add(_ tab: OpenTab, toGroup groupID: String) {
        add([tab], toGroup: groupID)
    }

    func add(_ tabs: [OpenTab], toGroup groupID: String) {
        guard tabGroup(groupID) != nil, !tabs.isEmpty else { return }
        for page in tabs.flatMap(\.pages) {
            page.groupID = groupID
            if page.url != nil { keep(page) }
        }
        persist()
    }

    /// Brings a closed group back with all its pages, given in their order, and
    /// puts the last one on screen. The others load once they are looked at.
    /// With `activates` false none comes on screen.
    @discardableResult
    func openGroup(
        name: String, color: TabGroupColor? = nil, pages addresses: [ClosedAddress], activates: Bool = true
    ) -> OpenPage? {
        let addresses = addresses.filter { $0.url != nil }
        guard !addresses.isEmpty else { return nil }
        let group = OpenTabGroup(id: UUID().uuidString, name: name, color: color)
        groups.append(group)
        return restore(addresses, groupID: group.id, activates: activates)
    }

    /// An expired tab never creates a group or joins an unrelated open group.
    /// With `activates` false it only joins the open tabs.
    @discardableResult
    func restoreTab(_ tab: ClosedPage, activates: Bool = true) -> OpenPage? {
        guard let url = URL(string: tab.url) else { return nil }
        var addresses = [ClosedAddress(url: url, title: tab.title, split: tab.split)]
        if let second = tab.secondURL.flatMap(URL.init(string:)), let split = tab.split {
            addresses.append(ClosedAddress(url: second, title: tab.secondTitle, split: split))
        }
        return restore(addresses, groupID: tab.originGroupID.flatMap(tabGroup)?.id, activates: activates)
    }

    private func restore(_ addresses: [ClosedAddress], groupID: String?, activates: Bool) -> OpenPage? {
        let start = now().addingTimeInterval(-0.001 * Double(addresses.count))
        var last: OpenPage?
        for (index, address) in addresses.enumerated() {
            let model = makeModel(address.url)
            if let title = address.title { model.restore(title: title) }
            // Apart in time, so they keep their order in the deck.
            let page = OpenPage(model: model, lastUsedAt: start.addingTimeInterval(0.001 * Double(index)))
            page.groupID = groupID
            page.keptAt = now()
            // Both halves are back: they are one tab again.
            if let half = address.split, index > 0, addresses[index - 1].split?.id == half.id, let first = last {
                splits.append(OpenSplit(
                    id: UUID().uuidString, firstID: first.id, secondID: page.id,
                    ratio: CGFloat(min(max(half.ratio, 0.2), 0.8))
                ))
            }
            last = insert(page, after: nil, activates: false)
        }
        if activates, let last { activate(last.id) }
        return last
    }

    /// Takes a tab out of its group. It stays open on its own.
    func removeFromGroup(_ tab: OpenTab) {
        for page in tab.pages { page.groupID = nil }
        persist()
    }

    /// Ends a group; its tabs stay open.
    func ungroup(_ groupID: String) {
        for page in pages where page.groupID == groupID { page.groupID = nil }
        persist()
    }

    /// A name of only blanks leaves the one it had.
    func renameGroup(_ groupID: String, to name: String) {
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty, let index = groups.firstIndex(where: { $0.id == groupID }) else { return }
        groups[index].name = name
        persist()
    }

    /// Nil takes the group's colour away.
    func setGroupColor(_ groupID: String, to color: TabGroupColor?) {
        guard let index = groups.firstIndex(where: { $0.id == groupID }) else { return }
        groups[index].color = color
        persist()
    }

    // MARK: - Split view

    /// Starts a split from this page: the page stays in the first pane while
    /// the picker waits in the second for a page or an address.
    func beginSplitSetup(from pageID: String) {
        guard page(pageID) != nil, split(containing: pageID) == nil else { return }
        pendingSplitFirstID = pageID
    }

    func cancelSplitSetup() {
        pendingSplitFirstID = nil
    }

    /// Joins two open pages into one split tab. The first is the top/left
    /// pane, the second is the bottom/right one. Each page leaves any split
    /// it was in before, whose other half stays open as a normal tab.
    @discardableResult
    func makeSplit(firstID: String, secondID: String) -> OpenSplit? {
        guard firstID != secondID, page(firstID) != nil, page(secondID) != nil else { return nil }
        pendingSplitFirstID = nil
        let onScreen = activeTab?.pages ?? []
        splits.removeAll { split in
            split.firstID == firstID || split.secondID == firstID
                || split.firstID == secondID || split.secondID == secondID
        }
        let split = OpenSplit(id: UUID().uuidString, firstID: firstID, secondID: secondID)
        splits.append(split)
        // A tab kept open that takes a page in keeps that one too: the split
        // is one tab, and it has to come back whole.
        let halves = [firstID, secondID].compactMap { page($0) }
        // One tab is in one group: the page that takes the other in decides.
        page(secondID)?.groupID = page(firstID)?.groupID
        if halves.contains(where: \.staysOpen) {
            for half in halves {
                half.staysOpen = true
                keep(half)
            }
        }
        activate(secondID)
        // A page on screen that lost its half to the new split went to the
        // background without `activate` seeing it: its tab was split up first.
        for page in onScreen where tab(containing: page.id)?.id != split.id { leaveScreen(page) }
        // `activate` wrote the pages before that page's time was refreshed.
        persist()
        return split
    }

    /// Joins a page with a freshly opened page at `url`, for a split started
    /// with an address typed into its picker.
    @discardableResult
    func makeSplit(firstID: String, adding url: URL, title: String? = nil) -> OpenSplit? {
        guard let first = page(firstID) else { return nil }
        pendingSplitFirstID = nil
        let model = makeModel(url)
        if let title { model.restore(title: title) }
        // Typed beside a private page, it is private too, with data of its own.
        model.inheritPrivacy(from: first.model, sharingData: false)
        let page = insert(
            OpenPage(model: model, lastUsedAt: now()),
            after: first,
            activates: false
        )
        return makeSplit(firstID: firstID, secondID: page.id)
    }

    /// The link preview becomes the second half of a new split with the page
    /// it was pressed in, keeping its live web view. Nil when no link's
    /// preview was up, or when its page has gone: the link then opens as a
    /// tab of its own.
    @discardableResult
    func openPeekInSplit() -> OpenSplit? {
        guard case .link(let from) = peekOrigin, let model = peek else { return nil }
        guard let opener = pages.first(where: { $0.model === from }) else {
            openPeekAsPage()
            return nil
        }
        promotingPeek = true
        defer {
            promotingPeek = false
            notifyPagesChange()
        }
        released(peekOrigin)
        peek = nil
        peekOrigin = nil
        peekAnchor = nil
        peekLift = nil
        peekOpening = false
        pendingSplitFirstID = nil
        let page = insert(
            OpenPage(model: model, openedFromSpace: false, openerID: opener.id, lastUsedAt: now()),
            after: opener,
            activates: false
        )
        model.peekingLink = nil
        model.recordVisitOnceAsPage()
        return makeSplit(firstID: opener.id, secondID: page.id)
    }

    /// Swaps the two halves' places. The active pane stays the same side of
    /// the split, so it now shows the other page.
    func swapSplit(_ splitID: String) {
        guard let index = splits.firstIndex(where: { $0.id == splitID }) else { return }
        let split = splits[index]
        let activeSide = split.side(of: activeID ?? "")
        var swapped = split
        swap(&swapped.firstID, &swapped.secondID)
        splits[index] = swapped
        if let activeSide {
            activeID = swapped.pageID(activeSide)
        }
        persist()
    }

    /// Ends the split, keeping both pages open as normal tabs.
    func separateSplit(_ splitID: String) {
        guard let split = splits.first(where: { $0.id == splitID }) else { return }
        splits.removeAll { $0.id == splitID }
        // The half that is not in front is a background tab from now on.
        if let activeID, let side = split.side(of: activeID), let front = page(activeID),
           let other = page(split.pageID(side == .first ? .second : .first)) {
            leaveScreen(other)
            front.lastUsedAt = now()
        }
        persist()
    }

    /// Keeps the handle's position on the split. The value is clamped to the
    /// smallest and largest pane shares.
    func setSplitRatio(_ ratio: CGFloat, for splitID: String) {
        guard let index = splits.firstIndex(where: { $0.id == splitID }) else { return }
        let clamped = min(max(ratio, 0.2), 0.8)
        guard abs(splits[index].ratio - clamped) > 0.0001 else { return }
        splits[index].ratio = clamped
        persist()
    }

    /// Ends one half of a split as a tab; the other half stays as a normal
    /// full-screen tab. Same as closing that page.
    @discardableResult
    func closeSplitPane(_ pageID: String) -> Bool {
        close(pageID)
    }

    /// Closes a whole card in the tab switcher. A split's pages and a group's
    /// tabs close together.
    @discardableResult
    func closeTab(_ tabID: String) -> Bool {
        if tabGroup(tabID) != nil {
            return removePages(pages.filter { $0.groupID == tabID }, closedAs: .manual)
        }
        if let tab = tab(id: tabID), tab.isSplit {
            return removePages(tab.pages, closedAs: .manual)
        }
        if let page = page(tabID) {
            return close(page.id)
        }
        if let tab = tabs.first(where: { $0.id == tabID }) {
            return removePages(tab.pages, closedAs: .manual)
        }
        return activeID != nil
    }

    /// The first half of taking a link's preview into its page: the page
    /// starts loading the link while the card, grown over the whole screen,
    /// still covers it. The caller ends the preview once the page shows it,
    /// so the reader never sees the page reload. Returns the page's model, or
    /// nil when there was none and the preview was opened the plain way.
    func beginOpeningPeekInPlace() -> MiniBrowserModel? {
        guard case .link(let opener) = peekOrigin, let preview = peek, let url = preview.pageURL,
              let page = pages.first(where: { $0.model === opener }) else {
            openPeekInPlace()
            return nil
        }
        // The press is over: the page may follow the link now.
        released(peekOrigin)
        if page.id != activeID {
            activate(page.id)
        }
        page.model.load(url: url)
        peekOpening = true
        return page.model
    }

    /// A link preview taken into the page it was pressed in: that page becomes
    /// the link instead of a new one opening.
    func openPeekInPlace() {
        guard case .link(let opener) = peekOrigin, let preview = peek, let url = preview.pageURL else {
            endPeek()
            return
        }
        // The page the link was pressed in can be gone while the card is up (a
        // snapshot replaced the pages): the link then becomes a page of its
        // own, rather than loading into a page nothing owns any more.
        guard let page = pages.first(where: { $0.model === opener }) else {
            openPeekAsPage()
            return
        }
        endPeek()
        // The page that becomes the link is the one the reader is on, awake
        // before it takes the new address.
        if page.id != activeID {
            activate(page.id)
        }
        page.model.load(url: url)
    }

    private func insert(_ page: OpenPage, after opener: OpenPage?, activates: Bool = true) -> OpenPage {
        page.model.host = self
        page.model.allowsNormalTabs = allowsNormalTabs
        page.model.pinnedOnlySpaces = pinnedOnlySpaces
        page.model.canSave = canSave
        // What a page opens belongs with it.
        if page.groupID == nil { page.groupID = opener?.groupID }
        if let opener, let index = pages.firstIndex(where: { $0.id == opener.id }) {
            pages.insert(page, at: index + 1)
        } else {
            pages.append(page)
        }
        if activates {
            activate(page.id)
        } else {
            persist()
        }
        return page
    }

    /// Puts a page on screen and leaves the tab that was there. Picking the
    /// other half of the split on screen only moves the controls there.
    func activate(_ id: String) {
        guard let page = page(id) else { return }
        let target = tab(containing: id)
        let current = activeID.flatMap { tab(containing: $0) }
        if let current, current.id != target?.id {
            for member in current.pages { leaveScreen(member) }
        } else if let previous = active, previous.id != id {
            previous.model.commitPendingPinSave()
        }
        let timestamp = now()
        if let target {
            for member in target.pages { member.lastUsedAt = timestamp }
        } else {
            page.lastUsedAt = timestamp
        }
        activeID = id
        if let target {
            for member in target.pages { wake(member, onScreen: member.id == id) }
        } else {
            wake(page, onScreen: true)
        }
        trimLivePages()
        persist()
    }

    private func leaveScreen(_ page: OpenPage) {
        page.model.commitPendingPinSave()
        page.model.didLeaveScreen()
        page.lastUsedAt = now()
        saveHistory(of: page)
    }

    private func wake(_ page: OpenPage, onScreen: Bool, navigation: MiniBrowserModel.WakeNavigation = .restore) {
        guard page.model.webView == nil else { return }
        page.model.wake(history: page.history ?? storedHistory(of: page), onScreen: onScreen, navigation: navigation, session: sessionCookies)
        page.history = nil
        // A locked private page loads behind its cover, without a sound.
        if PrivateTabLock.shared.isLocked(page: page.model.privateLockID) {
            page.model.webView?.setAllMediaPlaybackSuspended(true, completionHandler: nil)
        }
    }

    /// Wakes the tabs either side of the active one, so they can follow the
    /// finger as real pages rather than as pictures. They are not the tab in
    /// front, so their automatic translation waits until they are swiped to.
    func prepareNeighbours() {
        let around = neighbourTabs
        for tab in [around.previous, around.next].compactMap({ $0 }) {
            for page in tab.pages {
                // The swipe shows this picture until the woken page paints.
                Task { await loadShot(of: page) }
                wake(page, onScreen: false)
            }
        }
    }

    /// The private tabs locked: their sound and video stop and cannot start
    /// again until Face ID opens the tab. One that had any media goes to
    /// sleep, so the system's media controls forget the site as well.
    private func silenceLockedPrivatePages() {
        let lock = PrivateTabLock.shared
        for page in pages where lock.isLocked(page: page.model.privateLockID) {
            guard let webView = page.model.webView else { continue }
            Self.silence(webView)
            Task { @MainActor [weak self] in
                // Paused or suspended still reads as media: any at all put
                // the site into the system's media controls.
                let state = await webView.requestMediaPlaybackState()
                guard let self, state != .none, page.model.webView === webView,
                      lock.isLocked(page: page.model.privateLockID) else { return }
                self.putToSleep(page)
            }
        }
        // A link's preview over a private page shares its data, and its sound.
        if let peek, lock.isLocked(page: peek.privateLockID), let webView = peek.webView {
            Self.silence(webView)
        }
    }

    private static func silence(_ webView: WKWebView) {
        webView.pauseAllMediaPlayback(completionHandler: nil)
        webView.closeAllMediaPresentations(completionHandler: nil)
        webView.setAllMediaPlaybackSuspended(true, completionHandler: nil)
    }

    /// The lock was turned off: the media it suspended may play again.
    private func releasePrivatePages() {
        for page in pages where page.model.isPrivate {
            // One that played went to sleep, even in front, where nothing else
            // would wake it.
            if isOnScreen(page) { wake(page, onScreen: page.id == activeID) }
            page.model.webView?.setAllMediaPlaybackSuspended(false, completionHandler: nil)
        }
    }

    /// Face ID opened this private tab: asleep, it wakes; its media may play.
    func privatePageUnlocked(_ page: OpenPage) {
        wake(page, onScreen: page.id == activeID)
        page.model.webView?.setAllMediaPlaybackSuspended(false, completionHandler: nil)
    }

    private func putToSleep(_ page: OpenPage) {
        if let history = page.model.sleep() {
            page.history = history
            writeHistory(history, of: page)
        }
    }

    func extensionLoadProtectionEnded() {
        // Leave the WebKit delegate callback before detaching a web view.
        Task { @MainActor [weak self] in self?.trimLivePages() }
    }

    /// Keeps the most recently used pages live. Both halves of the split on
    /// screen stay awake, whatever the limit.
    private func trimLivePages(limit: Int = OpenPagesStore.liveLimit, protecting target: OpenPage? = nil) {
        let tabPages = activeTab?.pages ?? []
        var awake = Set(tabPages.map(\.id))
        if let target { awake.insert(target.id) }
        // A later wake may trim this page before its first request starts.
        for page in pages where page.model.hasPendingExtensionNavigation { awake.insert(page.id) }
        let live = pages
            .filter { $0.model.webView != nil && !awake.contains($0.id) }
            .sorted { $0.lastUsedAt > $1.lastUsedAt }
        for page in live.dropFirst(max(0, limit - awake.count)) {
            putToSleep(page)
        }
    }

    /// Puts a page where another one is. The swipe follows the same order.
    func move(_ id: String, onto target: String) {
        guard id != target,
              let from = pages.firstIndex(where: { $0.id == id }),
              let to = pages.firstIndex(where: { $0.id == target }) else { return }
        pages.move(fromOffsets: IndexSet(integer: from), toOffset: to > from ? to + 1 : to)
        persist()
    }

    // MARK: - A new page left without an address

    /// A page still waiting for its first address, whose address edit is
    /// ending: that tab was never wanted, so it closes. Nil for a page that
    /// loaded something, which stays as it is.
    func emptyAddressEnding(of id: String) -> EmptyAddressEnding? {
        guard let page = page(id), page.model.opensWithSearch else { return nil }
        if !page.openedFromOverview, let previous = neighbours.previous, previous.id != id {
            return .back(previousID: previous.id)
        }
        return .overview
    }

    /// Ends a page nothing was ever loaded in: the page before it comes back,
    /// or the overview does when it was opened there or none came before.
    /// Returns the page left active, nil when no page is left.
    @discardableResult
    func endEmptyAddress(_ id: String) -> OpenPage? {
        guard let ending = emptyAddressEnding(of: id) else { return page(id) }
        if case .back(let previousID) = ending {
            activate(previousID)
        }
        discardWithoutRecord(id)
        return active
    }

    // MARK: - Closing

    /// Ends a page the reader closed: the menu, the card thrown away, the last
    /// one of a close-all, `window.close()`. Back on screen comes the page that
    /// opened it, otherwise the one used last. Returns false when no page is
    /// left on screen.
    @discardableResult
    func close(_ id: String) -> Bool {
        end(id, closedAs: .manual)
    }

    /// Closes a page for the one it was opened from. In a split `close` would
    /// leave the other half on screen instead.
    func closeToOpener(_ id: String) {
        let openerID = page(id)?.openerID
        close(id)
        if let openerID, activeID != openerID, page(openerID) != nil { activate(openerID) }
    }

    /// Ends a page the browser let go of itself, which the archive keeps too.
    private func closeByItself(_ id: String) {
        end(id, closedAs: .automatic)
    }

    /// Ends a new tab nothing was ever loaded in. It does not belong in the
    /// archive.
    private func discardWithoutRecord(_ id: String) {
        end(id, closedAs: nil)
    }

    /// Takes a page off the list, after writing it down when [reason] asks for
    /// it. The page is written down while its address and title are still
    /// there, before its model and files go.
    @discardableResult
    private func end(_ id: String, closedAs reason: ClosedPageReason?) -> Bool {
        guard let page = page(id) else { return activeID != nil }
        return removePages([page], closedAs: reason)
    }

    /// Takes pages off the list together. A split they belonged to ends with
    /// them; a half left behind becomes a normal full-screen tab. When the
    /// page on screen goes, the other half comes back first, then the opener,
    /// then the tab used last.
    @discardableResult
    private func removePages(_ gone: [OpenPage], closedAs reason: ClosedPageReason?) -> Bool {
        let goneIDs = Set(gone.map(\.id))
        guard !gone.isEmpty else { return activeID != nil }
        let activePage = activeID.flatMap { id in gone.first { $0.id == id } }
        let activeSplit = activePage.flatMap { split(containing: $0.id) }
        recordClosed(gone, reason: reason)
        for page in gone {
            page.model.commitPendingPinSave()
            page.model.sleep()
        }
        let removedSplitIDs = Set(splits.filter {
            goneIDs.contains($0.firstID) || goneIDs.contains($0.secondID)
        }.map(\.id))
        if !removedSplitIDs.isEmpty {
            splits.removeAll { removedSplitIDs.contains($0.id) }
        }
        pages.removeAll { goneIDs.contains($0.id) }
        for page in gone { removeFiles(of: page) }
        for page in pages {
            var openerID = page.openerID
            var hops = 0
            while let id = openerID, goneIDs.contains(id), hops < gone.count + 1 {
                openerID = gone.first { $0.id == id }?.openerID
                hops += 1
            }
            if openerID != page.openerID {
                page.openerID = openerID.flatMap { goneIDs.contains($0) ? nil : $0 }
            }
        }
        // Commit removals before releasing a private profile or returning to the UI.
        if gone.contains(where: \.isKept) { writeKeptPages() }
        discardPrivateData(of: gone)
        if let activePage, activeID == activePage.id {
            activeID = nil
            var next: OpenPage?
            if let activeSplit {
                next = page(activeSplit.otherID(than: activePage.id) ?? "")
            }
            if next == nil, let openerID = activePage.openerID {
                next = page(openerID)
            }
            if next == nil {
                // However the deck is sorted, the tab used last comes back.
                next = pages.max { $0.lastUsedAt < $1.lastUsedAt }
            }
            if let next { activate(next.id) }
        }
        persist()
        return activeID != nil
    }

    /// Ends every page but the tabs kept open. With none of those the browser,
    /// if it was open, closes with them.
    func closeAll() {
        let staying = Set(tabs.filter(\.staysOpen).flatMap(\.pages).map(\.id))
        guard staying.isEmpty else {
            removePages(pages.filter { !staying.contains($0.id) }, closedAs: .manual)
            return
        }
        recordClosed(pages, reason: .manual)
        for page in pages {
            page.model.commitPendingPinSave()
            page.model.sleep()
        }
        let gone = pages
        pages = []
        splits = []
        groups = []
        activeID = nil
        // At once: what the reader closed is off the disk when this returns.
        Self.disk.sync { [directory] in try? FileManager.default.removeItem(at: directory) }
        discardPrivateData(of: gone)
    }

    // MARK: - The link sheet

    /// Opens `url` as the only page: what was there goes to the archive.
    func openAlone(url: URL) {
        endPeek()
        let before = pages
        open(url: url)
        removePages(before, closedAs: .manual)
    }

    /// Ends every page, whatever it is, and the files with them.
    func closeEverything(as reason: ClosedPageReason) {
        endPeek()
        removePages(pages, closedAs: reason)
    }

    /// Moves every page into `other` with its live web view, the one on screen
    /// in front. Nothing loads again.
    func handOver(to other: OpenPagesStore) {
        endPeek()
        let moving = pages
        guard !moving.isEmpty else { return }
        let front = activeID
        // The files go first: here the pages have the same ids.
        for page in moving { removeFiles(of: page) }
        other.adopt(moving, front: front)
        pages = []
        activeID = nil
        persist()
    }

    private func adopt(_ moved: [OpenPage], front: String?) {
        for page in moved {
            _ = insert(page, after: nil, activates: false)
            // Its files were the sheet's: here they are written anew.
            page.keptAt = nil
            keep(page)
            (page.model.webView as? MiniBrowserWebView)?.keepsLineOnNewTop = true
        }
        if let front { activate(front) }
    }

    /// Writes down what closes together. A group that goes as a whole stays one
    /// in the archive; a tab that leaves others behind goes there on its own.
    private func recordClosed(_ gone: [OpenPage], reason: ClosedPageReason?) {
        guard let reason else { return }
        let goneIDs = Set(gone.map(\.id))
        let staying = Set(pages.filter { !goneIDs.contains($0.id) }.compactMap(\.groupID))
        var recordedTabs = Set<String>()
        func address(_ page: OpenPage) -> ClosedAddress {
            ClosedAddress(
                url: page.url, title: PageTitle.usable(page.model.pageTitle, url: page.url),
                split: split(containing: page.id).map { ClosedSplit(id: $0.id, ratio: Double($0.ratio)) }
            )
        }
        var recorded = Set<String>()
        for page in gone {
            guard let group = page.groupID.flatMap(tabGroup) else {
                recordClosed(page, reason: reason)
                continue
            }
            if reason == .automatic || staying.contains(group.id) {
                guard let tab = tab(containing: page.id), recordedTabs.insert(tab.id).inserted else { continue }
                let members = tab.pages.filter { goneIDs.contains($0.id) && !$0.model.isPrivate }
                closedPages.recordTab(from: group.id, pages: members.map(address), reason: reason, at: now())
                continue
            }
            guard recorded.insert(group.id).inserted else { continue }
            // In the deck's order, so the group comes back with the same card in front.
            let members = deckTabs.flatMap(\.pages).filter {
                goneIDs.contains($0.id) && $0.groupID == group.id && !$0.model.isPrivate
            }
            closedPages.record(
                group: group.name,
                color: group.color,
                pages: members.map(address),
                reason: reason,
                at: now()
            )
        }
    }

    /// Writes a page down for the archive, before it is gone. A private page is
    /// never written down, and only a web address is worth reopening.
    private func recordClosed(_ page: OpenPage, reason: ClosedPageReason?) {
        guard let reason, !page.model.isPrivate, let url = page.url else { return }
        closedPages.record(
            url: url,
            title: PageTitle.usable(page.model.pageTitle, url: url),
            reason: reason,
            at: now()
        )
    }

    /// Pages that stay let go of their web views; the others go.
    func endBrowserSession() {
        let onScreen = Set(activeTab?.pages.map(\.id) ?? [])
        activeID = nil
        for page in pages {
            page.model.commitPendingPinSave()
            page.model.didLeaveScreen()
            // Only what was in use: the others keep counting down.
            if onScreen.contains(page.id) { page.lastUsedAt = now() }
            saveIfItStays(page)
            guard page.isKept else {
                page.model.sleep()
                removeFiles(of: page)
                continue
            }
            putToSleep(page)
        }
        let gone = pages.filter { !$0.isKept }
        pages.removeAll { !$0.isKept }
        let remaining = Set(pages.map(\.id))
        splits.removeAll { !remaining.contains($0.firstID) || !remaining.contains($0.secondID) }
        discardPrivateData(of: gone)
        // A page's way back ends with the page it led to.
        for page in pages where page.openerID.flatMap(self.page) == nil {
            page.openerID = nil
        }
        persist()
    }

    /// The spaces cover the browser. Every page goes on as it is, with its
    /// upload, its form and its sound; what the app would need is saved.
    func spacesOpened() {
        guard let onScreen = activeTab?.pages else { return }
        cancelSplitSetup()
        for page in pages {
            page.model.commitPendingPinSave()
            saveIfItStays(page)
            saveHistory(of: page)
        }
        for page in onScreen {
            page.model.collapseMenu()
            page.model.endFindOnPage()
            page.lastUsedAt = now()
        }
        persist()
    }

    /// Another page was opened from the spaces: a space's tab that was only
    /// looked at, and a page with nothing in it, do not pile up behind it.
    func closePassing() {
        let onScreen = Set(activeTab?.pages.map(\.id) ?? [])
        let behind = pages.filter { !onScreen.contains($0.id) }
        for page in behind {
            page.model.commitPendingPinSave()
            saveIfItStays(page)
        }
        removePages(behind.filter { !$0.isKept }, closedAs: nil)
    }

    /// Saves what would stay if the browser closed now, without taking any
    /// page off screen: the app may be ended in the background while the
    /// browser is up.
    func saveStayingPages() {
        for page in pages { saveIfItStays(page) }
        writeKeptPages()
    }

    /// Tabs past the chosen lifetime close by themselves. The tab on screen
    /// is in use, so it is never one of them, nor is a tab kept open; a split
    /// goes as one tab. When enabled, grouped tabs expire independently.
    func closeExpired() {
        guard let interval = KeptPageLifetime.stored(in: preferences).interval else { return }
        let deadline = now().addingTimeInterval(-interval)
        for tab in tabs where !tab.contains(activeID) && !tab.pages.contains(where: \.staysOpen) {
            guard tab.groupID == nil || archivesGroupedTabs else { continue }
            guard tab.pages.allSatisfy({ $0.isKept && $0.lastUsedAt <= deadline }) else { continue }
            if tab.isSplit {
                removePages(tab.pages, closedAs: .automatic)
            } else {
                closeByItself(tab.primary.id)
            }
        }
    }

    private var archivesGroupedTabs: Bool { preferences.bool(PreferenceKeys.archiveTabsInGroups, scope: .standard) }

    // MARK: - Keeping

    /// Whether "Keep tab open" has something to say: on a tab that never expires
    /// it is only there to be turned off again.
    func offersKeepOpen(for tab: OpenTab) -> Bool {
        guard tab.primary.url != nil else { return false }
        let expires = KeptPageLifetime.stored(in: preferences).interval != nil
            && (tab.primary.groupID == nil || archivesGroupedTabs)
        return tab.staysOpen || expires
    }

    func setStaysOpen(_ staysOpen: Bool, tab: OpenTab) {
        for page in tab.pages {
            page.staysOpen = staysOpen
            if staysOpen { keep(page) }
        }
        writeKeptPages()
    }

    private func keep(_ page: OpenPage) {
        guard !page.isKept else { return }
        page.keptAt = now()
        if let shot = page.shot { writeShot(shot, of: page) }
        saveHistory(of: page)
        persist()
    }

    private var privateDataIDs: Set<UUID> {
        var ids = Set(pages.compactMap(\.model.privateDataID))
        // A preview shares its opener's store and is not a page yet: while it
        // is up, that store is in use even when the opener has gone.
        if let id = peek?.privateDataID { ids.insert(id) }
        return ids
    }

    /// Private pages that went take their website data with them, unless a
    /// popup of theirs, or a preview, still has it open.
    private func discardPrivateData(of gone: [OpenPage]) {
        let inUse = privateDataIDs
        for id in Set(gone.compactMap(\.model.privateDataID)) where !inUse.contains(id) {
            PrivateBrowsing.discard(id)
        }
    }

    /// An ending preview takes its private store with it when no page shows
    /// that store any more; a preview of a normal page keeps nothing.
    private func discardPreviewData(_ model: MiniBrowserModel) {
        guard let id = model.privateDataID, !privateDataIDs.contains(id) else { return }
        PrivateBrowsing.discard(id)
    }

    private func saveIfItStays(_ page: OpenPage) {
        let model = page.model
        let action = KeptPagesPolicy.onLeave(
            isKept: page.isKept,
            url: page.url,
            failed: model.pageError != nil,
            openedFromSpace: page.openedFromSpace,
            browsedAway: model.webView?.canGoBack ?? model.sleptWithBackHistory
        )
        if action == .keep { keep(page) }
    }

    // MARK: - Page reports

    func canOfferApp(from model: MiniBrowserModel) -> Bool {
        peek == nil && !isShowingOverview && model.readerArticle == nil &&
            activeTab?.pages.contains { $0.model === model } == true
    }

    /// Keep a real document, a saved tab or a tab without an opener.
    func closeEmptyAppWindow(_ model: MiniBrowserModel) {
        guard let page = pages.first(where: { $0.model === model }),
              let opener = page.openerID, self.page(opener) != nil,
              !page.isKept, !page.staysOpen,
              let view = model.webView, !view.canGoBack, !view.isLoading,
              view.url == nil else { return }
        discardWithoutRecord(page.id)
    }

    func openPopup(from model: MiniBrowserModel, url: URL?, configuration: WKWebViewConfiguration, userInitiated: Bool) -> WKWebView? {
        // A preview has no window to give: a popup loads inside it.
        if peek === model {
            if let url { model.load(url: url) }
            return nil
        }
        let opener = pages.first { $0.model === model }
        let popup = makeModel(url ?? URL(string: "about:blank"))
        popup.inheritPrivacy(from: model, sharingData: true)
        if userInitiated { popup.appOfferAt = CACurrentMediaTime() }
        let webView = MiniBrowserWebDriver.attach(to: popup, configuration: configuration)
        let page = OpenPage(model: popup, openerID: opener?.id, lastUsedAt: now())
        _ = insert(page, after: opener)
        return webView
    }

    /// A link that wants a new tab opens in the page itself: the link sheet
    /// has no tabs.
    var keepsLinksInPage: Bool { isLinkSheet }

    func openInNewPage(_ url: URL, from model: MiniBrowserModel) {
        // A preview has only itself: the link opens in it.
        if peek === model || isLinkSheet {
            model.load(url: url)
            return
        }
        let opener = pages.first { $0.model === model }
        let newModel = makeModel(url)
        newModel.inheritPrivacy(from: model, sharingData: false)
        let page = OpenPage(model: newModel, openerID: opener?.id, lastUsedAt: now())
        _ = insert(page, after: opener)
    }

    // MARK: - For the extensions

    /// A page an extension opened. Behind the one on screen it still loads.
    func openFromExtension(_ url: URL, after opener: MiniBrowserModel?, inFront: Bool) -> OpenPage? {
        // Nothing an extension opens may land beside a private page.
        let opener = pages.first { $0.model === opener } ?? active.flatMap { $0.model.isPrivate ? nil : $0 }
        let page = insert(
            OpenPage(model: makeModel(url), openerID: opener?.id, lastUsedAt: now()),
            after: opener, activates: inFront
        )
        if !inFront { wakeForExtension(page) }
        return page
    }

    func wakeForExtension(_ page: OpenPage, navigation: MiniBrowserModel.WakeNavigation = .restore) {
        page.model.protectExtensionLoad()
        wake(page, onScreen: false, navigation: navigation)
        trimLivePages(protecting: page)
    }

    /// A long press on a link. From a page it peeks the link over the browser;
    /// inside the preview it loads there, so the reader can go on browsing it.
    @discardableResult
    func peekLink(_ url: URL, from model: MiniBrowserModel, at point: CGPoint?, lift: LinkLift? = nil) -> Bool {
        if peek === model {
            // Loaded now, on the press: the lift that ends it must not load
            // the same link a second time.
            model.peekingLink = url
            model.load(url: url)
            return false
        }
        startPeek(url: url, title: nil, origin: .link(from: model), anchor: point, lift: lift)
        return true
    }

    func pageRequestedClose(_ model: MiniBrowserModel) {
        // A page inside the preview asks to close: the preview goes.
        if peek === model {
            endPeek()
            return
        }
        guard let page = pages.first(where: { $0.model === model }) else { return }
        close(page.id)
    }

    func pagePrivacyDidChange() { onPagesChange?() }

    func pageDidChange(_ model: MiniBrowserModel) {
        guard pages.contains(where: { $0.model === model && $0.isKept }) else { return }
        persist()
    }

    /// The pictures still to come were for the page before.
    func pageDidStartLoading(_ model: MiniBrowserModel) {
        guard let page = pages.first(where: { $0.model === model }) else { return }
        page.laterShots?.cancel()
        // A snapshot already in WebKit or being scaled may finish after cancellation.
        // Only captures started for the new document may replace the card now.
        page.shotTaken = page.shotsStarted
    }

    /// A page that stays is saved as soon as it has loaded, not only when the
    /// browser closes: the app can end at any moment without saying so.
    func pageDidFinishLoading(_ model: MiniBrowserModel) {
        guard let page = pages.first(where: { $0.model === model }) else { return }
        saveIfItStays(page)
        saveHistory(of: page)
        guard isOnScreen(page) else { return }
        captureLoaded(page)
    }

    /// Pictures a page that has just loaded, and again while it stays on
    /// screen: a fast page can be done before the browser is up or its text
    /// and photos are drawn, and a page left by a link from another app is
    /// not pictured on the way out.
    private func captureLoaded(_ page: OpenPage) {
        page.laterShots?.cancel()
        page.laterShots = Task { [weak self, weak page] in
            for wait in [0, 500, 1000, 1500] {
                if wait > 0 { try? await Task.sleep(for: .milliseconds(wait)) }
                guard !Task.isCancelled, let self, let page, isOnScreen(page) else { return }
                await capture(page)
            }
        }
    }

    func pageWillBePinned(_ model: MiniBrowserModel) {
        pages.first { $0.model === model }?.openedFromSpace = false
    }

    func pageProcessDidTerminate(_ model: MiniBrowserModel) -> Bool {
        guard let page = pages.first(where: { $0.model === model }), !isOnScreen(page) else { return false }
        putToSleep(page)
        return true
    }

    // MARK: - Pictures

    /// Pictures the page as it looks now. Only the web view is drawn, so the
    /// bar and menus never end up in it, and it has to be on screen. The page
    /// keeps a small copy; the full picture comes back for the zoom into the
    /// overview and is not held on to.
    @discardableResult
    func capture(_ page: OpenPage) async -> UIImage? {
        guard let webView = page.model.webView, webView.window != nil,
              // A fullscreen player is not the page its card shows.
              webView.fullscreenState == .notInFullscreen,
              webView.bounds.width > 0, webView.bounds.height > 0 else { return nil }
        // A web view that runs on under the status bar pictures the page
        // from where it starts, as the card shows it.
        let configuration = WKSnapshotConfiguration()
        let top = (webView as? MiniBrowserWebView)?.topClearance ?? 0
        if top > 0, webView.bounds.height > top {
            configuration.rect = CGRect(
                x: 0, y: top, width: webView.bounds.width, height: webView.bounds.height - top
            )
        }
        page.shotsStarted += 1
        let number = page.shotsStarted
        guard let image = try? await webView.takeSnapshot(configuration: configuration) else { return nil }
        let format = UIGraphicsImageRendererFormat.default()
        let small = await Task.detached(priority: .userInitiated) { Self.shrunk(image, format: format) }.value
        guard number > page.shotTaken else { return image }
        page.shotTaken = number
        page.shot = small
        page.shotStored = false
        // The page may have been closed while the snapshot was on its way.
        if page.isKept, self.page(page.id) != nil { writeShot(small, of: page) }
        return image
    }

    /// Takes the picture of every page still on screen again. A card is the
    /// page at the size the window gives it now; turning the iPhone changes
    /// that size, and a picture kept from the other orientation is drawn
    /// wrong until the page is opened again. Pages with no live view keep
    /// theirs.
    func refreshShots() async {
        for page in pages where page.model.webView != nil {
            guard !Task.isCancelled else { return }
            await capture(page)
        }
    }

    private nonisolated static func shrunk(_ image: UIImage, format: UIGraphicsImageRendererFormat) -> UIImage {
        guard image.size.width > shotWidth else { return image }
        let size = CGSize(width: shotWidth, height: image.size.height * shotWidth / image.size.width)
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }
    }

    func loadShot(of page: OpenPage) async {
        page.dropAfterWrite = false
        guard page.shot == nil else { return }
        let file = fileURL(page.id, "jpg")
        let generation = page.shotGeneration
        // Read and decoded off the main thread, and soon: the cards come up
        // while the page flies to its own, and a JPEG decoded at its first draw
        // would hold them back until the flight is over.
        let image = await Task.detached(priority: .userInitiated) { () -> UIImage? in
            guard let data = try? Data(contentsOf: file), let image = UIImage(data: data) else { return nil }
            return image.preparingForDisplay() ?? image
        }.value
        // Let go again while it loaded: the card is no longer near the focus.
        guard page.shotGeneration == generation else { return }
        if page.shot == nil, let image {
            page.shot = image
            // What the disk holds, so letting go of it costs nothing.
            page.shotStored = true
        }
    }

    /// A card far from the deck's focus lets go of its picture, but only when
    /// the disk can give it back: the page is kept and the picture it holds is
    /// the one on disk (a write still under way, or one that failed, leaves an
    /// older file behind). The page on screen and pages with a web view
    /// keep theirs.
    func dropShot(of page: OpenPage) {
        guard page.id != activeID, page.model.webView == nil, page.isKept else { return }
        if page.shot != nil {
            guard page.shotStored else {
                page.dropAfterWrite = true
                return
            }
            guard FileManager.default.fileExists(atPath: fileURL(page.id, "jpg").path) else { return }
        }
        page.shotGeneration += 1
        page.shot = nil
        page.shotStored = false
    }

    /// A group's tabs behind the ones its card shows have no use for a picture,
    /// once the cards on their way into it have landed.
    func dropHiddenShots(of tab: OpenTab) async {
        guard tab.group != nil else { return }
        try? await Task.sleep(for: .seconds(1))
        guard !Task.isCancelled else { return }
        let shown = Set(tab.shownPages.map(\.id))
        for page in tab.pages where !shown.contains(page.id) { dropShot(of: page) }
    }

    private nonisolated static let shotWidth = 240.0

    func writeShot(_ image: UIImage, of page: OpenPage) {
        page.shotStored = false
        let file = fileURL(page.id, "jpg")
        Self.disk.async { [directory, weak page, weak self] in
            guard let data = image.jpegData(compressionQuality: 0.72) else { return }
            Self.ensureDirectory(directory)
            // A failed write leaves the older file, so the page keeps the
            // newer picture.
            guard (try? data.write(to: file, options: .atomic)) != nil else { return }
            Task { @MainActor in
                guard let page, page.shot === image else { return }
                page.shotStored = true
                if page.dropAfterWrite {
                    page.dropAfterWrite = false
                    self?.dropShot(of: page)
                }
            }
        }
    }

    // MARK: - History

    private func saveHistory(of page: OpenPage) {
        // A sleeping page holds what its web view gave up.
        guard let history = page.model.webView?.interactionState ?? page.history else { return }
        page.history = history
        writeHistory(history, of: page)
    }

    private func writeHistory(_ history: Any, of page: OpenPage) {
        guard page.isKept, let data = history as? Data else { return }
        let file = fileURL(page.id, "state")
        Self.disk.async { [directory] in
            Self.ensureDirectory(directory)
            try? data.write(to: file, options: .atomic)
        }
    }

    private func storedHistory(of page: OpenPage) -> Any? {
        guard page.isKept else { return nil }
        let file = fileURL(page.id, "state")
        return Self.disk.sync { try? Data(contentsOf: file) }
    }

    // MARK: - System

    private func observeSystem() {
        let center = NotificationCenter.default
        observers.append(center.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.didEnterBackground() }
        })
        // Active too: the app still counts as in the background while it is on
        // its way back, and a process can be reported gone in just that moment.
        for name in [UIApplication.willEnterForegroundNotification, UIApplication.didBecomeActiveNotification] {
            observers.append(center.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.recoverLostPages() }
            })
        }
        observers.append(center.addObserver(
            forName: PrivateTabLock.didLock,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.silenceLockedPrivatePages() }
        })
        observers.append(center.addObserver(
            forName: PrivateTabLock.didTurnOff,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.releasePrivatePages() }
        })
        observers.append(center.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.trimLivePages(limit: 1) }
        })
    }

    /// The app may not come back, so what would stay on close is saved now.
    func didEnterBackground() {
        for page in pages {
            // A pin still waiting for its banner goes through first (Android
            // does the same): it decides that a space's own tab stays.
            page.model.commitPinBeforeSuspension()
            saveIfItStays(page)
            if isOnScreen(page) { page.lastUsedAt = now() }
            saveHistory(of: page)
            page.model.appDidEnterBackground()
        }
        peek?.appDidEnterBackground()
        writeKeptPages()
    }

    /// Pages whose web process the system ended meanwhile load again.
    private func recoverLostPages() {
        for page in pages { page.model.appWillEnterForeground() }
        peek?.appWillEnterForeground()
    }

    // MARK: - Files

    private func fileURL(_ id: String, _ suffix: String) -> URL {
        directory.appendingPathComponent("\(id).\(suffix)")
    }

    private func removeFiles(of page: OpenPage) {
        let files = [fileURL(page.id, "jpg"), fileURL(page.id, "state")]
        Self.disk.async { for file in files { try? FileManager.default.removeItem(at: file) } }
    }

    /// Never in a device backup: the pages are local by promise.
    private nonisolated static func ensureDirectory(_ directory: URL) {
        guard !FileManager.default.fileExists(atPath: directory.path) else { return }
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var target = directory
        try? target.setResourceValues(values)
    }

    private func persist() {
        // A group goes with its last page.
        let used = Set(pages.compactMap(\.groupID))
        if groups.contains(where: { !used.contains($0.id) }) { groups.removeAll { !used.contains($0.id) } }
        let saved = pages.compactMap { page -> SavedPage? in
            guard let keptAt = page.keptAt, let url = page.url else { return nil }
            let split = split(containing: page.id)
            let part = split.map { $0.firstID == page.id ? 0 : 1 }
            let group = page.groupID.flatMap(tabGroup)
            return SavedPage(
                id: page.id, url: url, title: page.model.pageTitle, keptAt: keptAt,
                lastUsedAt: page.lastUsedAt, createdAt: page.createdAt, zoom: page.model.pageZoom,
                desktop: page.model.requestsDesktopSite,
                privateDataID: page.model.privateDataID, isPrivate: nil,
                splitID: split?.id, splitPart: part, splitRatio: split.map { Double($0.ratio) },
                staysOpen: page.staysOpen ? true : nil,
                groupID: page.groupID, groupName: group?.name, groupColor: group?.color?.rawValue
            )
        }
        // A page reports its address, title and more within moments: of the
        // lists still waiting only the newest is written.
        let number = newestList.next()
        Self.disk.async { [directory, newestList] in
            guard newestList.isNewest(number) else { return }
            Self.ensureDirectory(directory)
            guard let data = try? JSONEncoder().encode(saved) else { return }
            // The list in memory still holds; the next write tries again.
            try? data.write(to: directory.appendingPathComponent(Self.fileName), options: .atomic)
        }
    }

    /// Writes the pages that stay down now, without waiting for the next
    /// change. Nothing is written away: what is on disk is replaced by what is
    /// here. Everything is on disk when this returns: the app may be ended
    /// right after.
    func writeKeptPages() {
        persist()
        Self.disk.sync {}
    }

    private struct SavedPage: Codable {
        let id: String
        /// A page without one was never a real page; it is not restored.
        let url: URL?
        let title: String
        let keptAt: Date
        let lastUsedAt: Date
        /// Absent in files from builds before tabs could be sorted by it.
        let createdAt: Date?
        /// The page's own zoom. Absent in files from builds that kept only the
        /// global setting, so such a page starts at it as before.
        let zoom: Double?
        /// The page's own desktop choice, made with the page menu. Absent in
        /// files from builds before pages kept it, so such a page starts at the
        /// reader's setting instead.
        let desktop: Bool?
        /// A private page's own website data; absent for a normal page.
        let privateDataID: UUID?
        /// Written by builds before each private page had a store of its own.
        let isPrivate: Bool?
        /// The split both pages belong to, and which side this one is. Absent
        /// for a normal page or when only one half stayed.
        let splitID: String?
        let splitPart: Int?
        let splitRatio: Double?
        /// Absent for a tab that is not kept open.
        let staysOpen: Bool?
        /// The tab group and its name. Absent for a tab on its own.
        let groupID: String?
        let groupName: String?
        /// Absent for a group without a colour.
        let groupColor: String?

        init(
            id: String, url: URL?, title: String, keptAt: Date, lastUsedAt: Date, createdAt: Date?,
            zoom: Double?, desktop: Bool?, privateDataID: UUID?, isPrivate: Bool?,
            splitID: String? = nil, splitPart: Int? = nil, splitRatio: Double? = nil,
            staysOpen: Bool? = nil, groupID: String? = nil, groupName: String? = nil,
            groupColor: String? = nil
        ) {
            self.id = id
            self.url = url
            self.title = title
            self.keptAt = keptAt
            self.lastUsedAt = lastUsedAt
            self.createdAt = createdAt
            self.zoom = zoom
            self.desktop = desktop
            self.privateDataID = privateDataID
            self.isPrivate = isPrivate
            self.splitID = splitID
            self.splitPart = splitPart
            self.splitRatio = splitRatio
            self.staysOpen = staysOpen
            self.groupID = groupID
            self.groupName = groupName
            self.groupColor = groupColor
        }
    }

    private static func restoredGroups(from saved: [SavedPage]) -> [OpenTabGroup] {
        var seen = Set<String>()
        return saved.compactMap { item in
            guard let id = item.groupID, seen.insert(id).inserted else { return nil }
            return OpenTabGroup(
                id: id, name: item.groupName ?? String(localized: "group.new"),
                color: item.groupColor.flatMap(TabGroupColor.init)
            )
        }
    }

    /// Rebuilds splits whose two halves both stayed. One half on its own
    /// comes back as a normal page.
    private static func restoredSplits(from saved: [SavedPage], pages: [OpenPage]) -> [OpenSplit] {
        let pageIDs = Set(pages.map(\.id))
        var order: [String] = []
        var halves: [String: [Int: String]] = [:]
        var ratios: [String: Double] = [:]
        for item in saved {
            guard let splitID = item.splitID, let part = item.splitPart,
                  pageIDs.contains(item.id) else { continue }
            if halves[splitID] == nil { order.append(splitID) }
            halves[splitID, default: [:]][part] = item.id
            if let ratio = item.splitRatio { ratios[splitID] = ratio }
        }
        return order.compactMap { splitID in
            guard let first = halves[splitID]?[0], let second = halves[splitID]?[1],
                  first != second else { return nil }
            let ratio = CGFloat(min(max(ratios[splitID] ?? 0.5, 0.2), 0.8))
            return OpenSplit(id: splitID, firstID: first, secondID: second, ratio: ratio)
        }
    }

    private nonisolated static let fileName = "pages.json"

    private static func read(from directory: URL) -> [SavedPage] {
        let file = directory.appendingPathComponent(fileName)
        guard let data = disk.sync(execute: { try? Data(contentsOf: file) }) else { return [] }
        // A damaged file loses the list, not the app. A page written without
        // an address — by an older build, or a kept page that never loaded —
        // has nothing to reopen and goes.
        let saved = (try? JSONDecoder().decode([SavedPage].self, from: data)) ?? []
        return saved.filter { $0.url != nil }
    }
}

/// Numbers the page lists on their way to the disk, across the main thread
/// that hands them out and the queue that writes them.
private final class PageListTicket: @unchecked Sendable {
    private let lock = NSLock()
    private var last = 0

    func next() -> Int {
        lock.withLock {
            last += 1
            return last
        }
    }

    func isNewest(_ number: Int) -> Bool {
        lock.withLock { number == last }
    }
}
