import SwiftUI
import WebKit

/// Holds the two page pictures while Swap's snapshot callbacks complete.
private final class SplitSwapCaptureBox {
    var first: UIImage?
    var second: UIImage?
}

/// In-app mini-browser. The page stays full-bleed behind the floating glass
/// bar, but its layout viewport ends above the bar while the bar is up, so
/// page content is never trapped under the glass.
/// The open menu and the address composer draw over the page, so the page
/// itself does not move. The address composer keeps running down to the
/// screen bottom, behind the keys (`MiniBrowserChrome`). A field on the page
/// does not lift that bar: the keys cover it, and a checkmark above them
/// closes the keyboard.
struct MiniBrowserView: View {
    /// The open pages. The view shows the active one and owns none of them.
    let pages: OpenPagesStore
    let space: ZenSpace
    let allSpaces: [ZenSpace]
    /// Whether a save here may write a normal tab. Comes from the synced
    /// browser's capability, like the share sheet.
    var allowsNormalTabs = false
    /// Whether saving into a space is offered at all. Signed out the pin
    /// control is hidden and no save can be started.
    var canSave = true
    /// The essentials row of the search layer, resolved from its source.
    var essentials: [SearchEssential] = []
    /// Opens Settings from the overview's top corner. Nil keeps the button
    /// out; the spaces drawer hands it in.
    var onOpenSettings: (() -> Void)?
    /// Set in the link sheet, where the browser shows one page that is no tab.
    var linkSheet: LinkSheetControls?
    var onDismiss: () -> Void

    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.spacesDrawer) private var spacesDrawer
    @Environment(\.scenePhase) private var scenePhase
    /// Private tabs behind Face ID, when that is on in Settings.
    @State private var privateLock = PrivateTabLock.shared
    /// The locked page and lock that last asked for Face ID by itself.
    @State private var autoUnlockAsked: String?
    /// The controls mode: `.minimal` keeps only the dock, with the navigation
    /// row moved into the page menu; `.compact` has the address in the dock's
    /// middle, as in a split. Live: toggling it in Settings applies to
    /// the browser that is on screen. Nothing stored yet, the migrated older
    /// switch decides (see `BrowserControlsMode.stored`).
    @AppStorage(PreferenceKeys.browserControlsMode) private var controlsMode = ""

    private var controls: BrowserControlsMode {
        BrowserControlsMode(rawValue: controlsMode) ?? BrowserControlsMode.stored(in: AppServices.preferences)
    }
    private var minimalMode: Bool { controls == .minimal }
    /// Not in the link sheet: the dock's middle is "Keep Tab" there, so the
    /// address keeps its own row.
    private var compactMode: Bool { controls == .compact && linkSheet == nil }
    /// Stands in for the frame between the last page going and the cover closing.
    @State private var placeholder = MiniBrowserModel(initialURL: nil)
    /// The native address field owns the real first responder; this mirrors it
    /// so the chrome can react (composer, keyboard, selection).
    @State private var isAddressFocused = false
    /// The keyboard's height as last reported, even while `keyboardOverlap`
    /// holds on to an earlier one.
    @State private var reportedKeyboardOverlap: CGFloat = 0
    /// Composer is up. Separate from focus so the text field is created
    /// before it becomes first responder, and removed only after it resigns.
    @State private var editingAddress = false
    /// First-frame search chrome when opened from the search pill, so the
    /// sheet never animates unfocused → focused (X button, toolbar, alignment).
    @State private var startsInSearch: Bool
    /// Why the address edit is ending, while it is: a field that resigned for
    /// a submitted address leaves the page alone, a field that went by itself
    /// (a tap off it, the keyboard swiped down) cancels the edit.
    @State private var addressEnding: AddressEnding?
    /// The address field is open for a new split's second half: what is picked
    /// or typed opens there, not in the page already on screen.
    @State private var searchesForSplit = false
    /// A picture is being picked for the search: the keyboard is away for the
    /// picker, and the edit goes on behind it. Named, so a picture that arrives
    /// after its edit has ended finds no taker.
    @State private var searchImagePick: UUID?
    /// Chrome springs stay off while the sheet presents, so the address bar
    /// rides the sheet instead of running a second animation.
    @State private var animateAddressChrome = false
    /// Distance from the screen bottom to the top of the keyboard.
    @State private var keyboardOverlap: CGFloat = 0
    /// Home-indicator inset. The plate fills it; the buttons sit above it.
    @State private var safeBottom: CGFloat = Self.windowSafeBottom()
    /// The key window's width. Sideways on an iPhone the browser's pane is a
    /// strip narrower than it (the sensor housing's insets), and the address
    /// sheet spans the window, not the strip.
    @State private var windowWidth: CGFloat = 0
    /// The overview is up, over the page and the chrome.
    @State private var showOverview: Bool
    @State private var confirmCloseAll = false
    /// The dock shows the overview's controls.
    @State private var overviewControls: Bool
    /// How far the deck has come in: 0 is only the page, 1 is the whole deck.
    @State private var overviewReveal: CGFloat
    /// The live page on its way between full screen and its card.
    @State private var pagePose = PageCardPose.identity
    /// The page is above the deck, moving with the finger or landing on its card.
    @State private var pageFloats = false
    /// How far a private page's cover has come over it in the move: faded in
    /// as the page lifts off, out again if it goes back.
    @State private var privateCoverFade: Double = 0
    /// A private card opened from the deck: its cover stays over the page
    /// once the card has gone, and fades away into it.
    @State private var privateCoverHolds = false
    @State private var chromeFade: CGFloat = 1
    /// The bar coming in at its new place after a swipe, 0 to 1.
    @State private var barArrival: Double = 1
    /// The pull has let go for the overview; the bar takes no new one.
    @State private var committingPull = false
    @State private var pullPassedPoint = false
    /// Every move of the overview takes a new number. A move that finishes
    /// after another has started finds its number gone and leaves things alone.
    @State private var transitionEpoch = 0
    /// The deck's cards above the page's own; see `OpenPagesOverview`.
    @State private var aheadReveal: CGFloat = 1
    /// The first keyboard since launch loads for most of a second and stops
    /// everything on screen: a new page's search waits with it until the move
    /// that brings the page is over.
    @State private var holdsKeyboard = false
    /// A new page's search sheet waits below the screen: it comes up with the
    /// keyboard, as one piece with it.
    @State private var searchBelowScreen = false
    /// The search is over, its sheet still on the way down to the tab switcher.
    @State private var searchLeaves = false
    /// How much higher that sheet set off than it stands over the dock.
    @State private var searchLeaveLift: CGFloat = 0
    /// A new deck each time the page leaves for it, with the order fresh.
    @State private var deckGeneration = 0
    /// The card growing back into its page, and how far it has got.
    @State private var expandingCardID: String?
    /// The group the overview shows; nil at its top level.
    @State private var overviewGroupID: String?
    /// Whether the overview has been up: only then is there a level to go back to.
    @State private var overviewSeen = false
    /// The card the arrow keys marked in the overview.
    @State private var switcherSelection = TabSwitcherSelection()
    /// Tabs the keyboard still wants to switch to once the slide on screen is
    /// over: true goes on, false back.
    @State private var waitingTabSwitches: [Bool] = []
    @State private var cardExpansion: CGFloat = 0
    /// Where the grid's cards sit, for the page to fly into and out of.
    @State private var gridFrames = GridCardFrames()
    /// The browser's own history is up. It belongs to the browser, not to a
    /// page: the overview has no page behind it when it is opened from home.
    @State private var historyShown = false
    /// The archive comes up on its history page, not on the closed tabs.
    @State private var archiveShowsVisits = false
    /// The browser's downloads are up, in the same way the history is: they
    /// belong to the browser, not to a page.
    @State private var downloadsShown = false
    /// The browser's downloads: it belongs to the browser, not to a page, so
    /// the capsule shows on whichever page is in front.
    @State private var downloads = BrowserDownloads.shared
    /// The card the live page stands in for; it shows once the page lands.
    @State private var hiddenCardID: String?
    /// The overview is on its way out for a new page and shows no changes.
    @State private var overviewHoldsCards = false
    /// The page that was the current one when the deck began to go.
    @State private var overviewHeldPageID: String?
    /// What the overview has on its ground, fading as it goes for a new page.
    @State private var overviewContentFade: Double = 1
    @State private var pageFrame: CGRect = .zero
    /// The neighbours sit beside the page while the address bar is swiped.
    @State private var peeking = false
    /// Counts the swipes: one that starts while the last still slides home
    /// keeps the neighbours that slide's end would put away.
    @State private var swipeCount = 0
    /// The swipe heads past the last page, towards a new one. Stays set until
    /// the page has settled, so the way back animates too.
    @State private var revealingNewPage = false
    /// Set once the browser is closing, so a second tap cannot close it twice.
    @State private var leaving = false
    /// How far the address bar swipe has moved the page.
    @State private var pageSwipe: CGFloat = 0
    /// The page a swipe from the left edge is leaving for its opener.
    @State private var returningPageID: String?
    @State private var paneWidth: CGFloat = 0
    /// The page the device sheet was opened for, with the title it had then.
    @State private var sendTabTarget: SendTabTarget?
    /// Tabs other devices sent here, and the line that announces them.
    @State private var inbox = SendTabInbox.shared

    /// The split's handle, its closed-pane drag and its shared layout, read
    /// by this view's chrome placement and by the split stage.
    @State private var splitController = SplitController()
    /// The pane growing into the whole page while a split is entered or left,
    /// and how far it has got. The split stage animates this value.
    @State private var splitMorphPane: SplitPane?
    @State private var splitMorphProgress: CGFloat = 0
    /// A newer transition replaced the one waiting on a completion.
    @State private var splitMorphEpoch = 0
    /// The status bar's top inset, for a split pane's page layout.
    @State private var safeTop: CGFloat = MiniBrowserView.windowSafeTop()
    /// Swap's old page pictures leaping over the already-swapped pages.
    @State private var splitSwapSnapshot: SplitSwapSnapshot?
    @State private var splitSwapSlide: CGFloat = 0
    @State private var splitSwapEpoch = 0
    /// Which of the two bars belongs to the active page. Each half of a split
    /// keeps its own, so activating the other one only trades their sizes.
    @State private var frontBarSlot = 0
    /// The resting half's pill has faded in. Not read straight from
    /// `restingBarHidden`: the split lands from its card in a cut, which
    /// would make the pill pop up.
    @State private var restingBarShown = false
    /// The side safe-area strips, where the sensor housing sits sideways.
    @State private var safeLeft: CGFloat = MiniBrowserView.windowSafeLeft()
    @State private var safeRight: CGFloat = MiniBrowserView.windowSafeRight()

    /// Why the address edit is ending, while it is. See `addressEnding`.
    private enum AddressEnding {
        /// An address was submitted or picked: the page keeps it.
        case submitted
        /// The edit was dismissed, by its button or by the keyboard leaving:
        /// a page that never loaded an address goes with it.
        case cancelled
    }

    init(
        pages: OpenPagesStore,
        space: ZenSpace,
        allSpaces: [ZenSpace],
        allowsNormalTabs: Bool = false,
        canSave: Bool = true,
        essentials: [SearchEssential] = [],
        onOpenSettings: (() -> Void)? = nil,
        startsInOverview: Bool = false,
        linkSheet: LinkSheetControls? = nil,
        onDismiss: @escaping () -> Void
    ) {
        self.pages = pages
        self.space = space
        self.allSpaces = allSpaces
        self.allowsNormalTabs = allowsNormalTabs
        self.canSave = canSave
        self.essentials = essentials
        self.onOpenSettings = onOpenSettings
        self.linkSheet = linkSheet
        self.onDismiss = onDismiss
        let locked = PrivateTabLock.shared.isLocked(page: pages.active?.model.privateLockID)
        _startsInSearch = State(initialValue: !locked && (pages.active?.model.opensWithSearch ?? false))
        _showOverview = State(initialValue: startsInOverview)
        // From home it comes up with the cover, like the browser does.
        _overviewControls = State(initialValue: startsInOverview)
        _overviewReveal = State(initialValue: startsInOverview ? 1 : 0)
    }

    /// The page on screen.
    private var model: MiniBrowserModel { pages.active?.model ?? placeholder }

    /// The tab on screen: a normal page, or a split's two pages.
    private var activeTab: OpenTab? { pages.activeTab }

    /// The split on screen, when the current tab is one.
    private var activeSplit: OpenSplit? { activeTab?.split }

    /// The page waiting for its split picker to choose a second pane.
    private var startingSplitPage: OpenPage? {
        pages.pendingSplitFirstID.flatMap { pages.page($0) }
    }

    private var isSettingUpSplit: Bool { startingSplitPage != nil }

    /// A split, or the picker starting one, fills the screen's edges.
    private var splitShowing: Bool { startingSplitPage != nil || activeSplit != nil }

    /// What the page brings its colour up into: the status bar, or the strip
    /// with the sheet's grabber. The sheet itself lies further down in the
    /// window, so its place there says nothing about it.
    private var topStrip: CGFloat { linkSheet == nil ? pageFrame.minY : LinkSheetControls.topInset }

    /// The status bar's height for the overview's cards, even while a
    /// full-screen split has the browser's root running under it.
    private var overviewTopInset: CGFloat { pageFrame.minY > 0.5 ? pageFrame.minY : safeTop }

    /// The split's strips and proportions, for its card and its flight there.
    private var splitCardLayout: SplitCardLayout {
        SplitCardLayout(
            screen: splitController.size.width > 0 && splitShowing ? splitController.size : Self.windowSize(),
            top: safeTop, leading: safeLeft, trailing: safeRight
        )
    }

    /// The live split between the screen and its card.
    private var splitFlight: SplitFlight? {
        guard activeSplit != nil, pageFloats || privateCoverHolds else { return nil }
        return SplitFlight(
            lift: pagePose.lift, cut: pagePose.cut, corner: pagePose.corner, cover: privateCoverFade
        )
    }

    /// A private page is in the tab on screen, so its move needs the cover.
    private var coversPrivatePage: Bool {
        activeTab?.pages.contains { $0.model.isPrivate } ?? model.isPrivate
    }

    /// The current tab is a split that is there to stay: the address bar sits
    /// small in the dock's middle. Over the overview too, where the same glass
    /// is the new-page button. The compact controls have it there on every tab.
    private var wantsSplitBar: Bool {
        compactMode || activeSplit != nil && startingSplitPage == nil && !(splitMorphPane != nil && splitMorphProgress > 0)
    }

    /// Follows `wantsSplitBar` in an animation of its own, so the bar always
    /// grows and shrinks between its two places, also when the tab itself
    /// changes in a cut.
    @State private var splitBar = false

    /// The page on screen is private and waits for Face ID: it shows its
    /// card's cover, grown to the page, and the controls to unlock it.
    private var privateLocked: Bool {
        pages.active != nil && privateLock.isLocked(page: model.privateLockID)
    }

    /// The locked page is in front, with only the dock over it.
    private var showsLockControls: Bool {
        privateLocked && !overviewControls && !showOverview
    }

    /// Once per lock and page, a locked page in front asks by itself.
    private var autoUnlockKey: String? {
        // Not for a page the link sheet lies over.
        guard linkSheet != nil || !LinkSheet.shared.isShown else { return nil }
        guard showsLockControls, !pageFloats, scenePhase == .active,
              !privateLock.unlocksManually, let id = model.privateLockID else { return nil }
        return "\(id)-\(privateLock.lockCount)"
    }

    /// A loaded page steps back behind the address sheet while it is edited.
    /// A new page has nothing to step back. "Loaded" is not `pageURL != nil`:
    /// a typed `data:` string, an `about:` page or a failed load has a document
    /// on screen and no address the model kept, and it was the one page that
    /// stayed full screen under the sheet — a black wall on a dark page.
    private var pageRecedes: Bool {
        addressEditing && !model.opensWithSearch && !showOverview && !pageFloats && !revealingNewPage
    }

    /// The receded page keeps a 12pt margin on each side.
    private var recededScale: CGFloat {
        guard paneWidth > 0 else { return 1 }
        return (paneWidth - 24) / paneWidth
    }

    /// The receded card's corner on screen.
    private static let recededCorner: CGFloat = 40
    /// How long the overview's cards take to go for a new page, and to come back.
    private static let overviewFade = 0.25

    /// What the page layer is cut to. A split's halves end in the display's
    /// own corners on black, so its card needs at least those: a smaller
    /// corner would leave black showing in them. At rest the display's
    /// corners hide the cut.
    private var pageLayerCorner: CGFloat {
        let receded = pageRecedes ? Self.recededCorner / recededScale : 0
        // Pulled up from the picker, the stage has the page's own outline.
        if isSettingUpSplit, pageFloats { return receded }
        return splitShowing ? max(receded, DisplayCorners.radius + 1) : receded
    }

    /// Behind the receded page: the tab switcher's fog.
    private var recededBackdrop: some View { NebelwaldBackground(drifts: pageRecedes) }

    /// Keyboard focus, the tap that opens the composer, or the search-open first paint.
    private var addressEditing: Bool { editingAddress || isAddressFocused || startsInSearch || searchLeaves }

    /// Minimal mode takes the upper row away once a page is there, leaving
    /// the dock alone. Editing the address brings the row back exactly as it
    /// is normally: the field, the suggestions, and no dock. With no page
    /// nothing changes.
    private var hidesTopBar: Bool {
        guard pages.active != nil else { return false }
        // There the address bar is always shown, in the dock's middle.
        if splitBar { return false }
        return privateLocked || (minimalMode && !addressEditing)
    }

    /// The chrome over a single page is one row high.
    private var chromeIsOneRow: Bool {
        hidesTopBar || (splitBar && activeSplit == nil && !addressEditing)
    }

    /// The page in front just locked: nothing of it may stay above its
    /// cover. The menu folds, an address edit ends (keeping the page), a
    /// link's preview goes and the page's questions are dropped.
    private func pageDidLock() {
        model.collapseMenu()
        model.dropDialogs()
        model.endFindOnPage()
        // The dock stays over the cover, however far the page was scrolled.
        model.setScrollHidesBar(false)
        pages.endLinkPeek()
        if addressEditing {
            addressEnding = .submitted
            isAddressFocused = false
            finishAddressEditing()
        }
    }

    /// Face ID for the page in front. Opened, it wakes if its sound had put
    /// it to sleep, and its media may play again.
    @discardableResult
    private func unlockFrontPage() async -> Bool {
        guard let page = pages.active, scenePhase == .active else { return false }
        guard await privateLock.unlock(page.model.privateLockID) else { return false }
        // Another page came to the front while Face ID was up: the one it
        // was asked for does not stay open behind it.
        guard pages.activeID == page.id, !showOverview else {
            privateLock.lock()
            return false
        }
        releaseOpenPrivatePages()
        return true
    }

    /// The open private pages on screen play again. One reached from another
    /// open private tab may still be held silent from before the unlock.
    private func releaseOpenPrivatePages() {
        for member in activeTab?.pages ?? []
        where member.model.isPrivate && !privateLock.isLocked(page: member.model.privateLockID) {
            pages.privatePageUnlocked(member)
        }
    }

    /// The private pages of the tab on screen: a split's two lock as one.
    private var frontTabLockIDs: Set<UUID> {
        Set(activeTab?.pages.compactMap(\.model.privateLockID) ?? [])
    }

    /// The Unlock button of one half of a split. Moving to that half calls off
    /// any prompt, so this one waits until it is in front.
    private func unlockSplitHalf(_ page: OpenPage) {
        let switches = pages.activeID != page.id
        if switches { activateSplitHalf(page) }
        Task {
            if switches { try? await Task.sleep(for: .milliseconds(100)) }
            guard pages.activeID == page.id else { return }
            await unlockFrontPage()
        }
    }

    /// The bar's hold on the address focus. Its field asks for the keyboard as
    /// soon as it is on screen, also while the keyboard still has to wait.
    private var barAddressFocus: Binding<Bool> {
        Binding(
            get: { isAddressFocused },
            set: { focused in
                if focused, holdsKeyboard { return }
                isAddressFocused = focused
            }
        )
    }

    /// The tab switcher at rest: once its fog is all in, it hides the page and
    /// the ground whole.
    private var overviewCoversPage: Bool {
        showOverview && !pageFloats && expandingCardID == nil && !overviewHoldsCards
    }

    /// Behind everything: the app's ground, the page stepping back, and
    /// the dark of a private page's cover reaching under the status bar.
    private var browserBackdrop: some View {
        ZStack {
            baseBackdrop
            // Shows around the page while it steps back.
            recededBackdrop
                .opacity(pageRecedes ? 1 : 0)
            // The status bar goes dark with the private page's cover.
            if model.isPrivate, activeSplit == nil, pageFloats || privateCoverHolds {
                Palette.background(.dark).opacity(privateCoverFade)
            }
            if privateLocked, activeSplit == nil, !pageFloats, !showOverview {
                Palette.background(.dark)
            }
        }
        .ignoresSafeArea()
    }

    /// Back in the app with no finger on the screen, a page still caught
    /// between itself and its card goes back to being the page, so it can
    /// never stay floating over the tab switcher.
    private func returnStrandedPage() {
        guard pageFloats, !committingPull, expandingCardID == nil else { return }
        returnPage()
    }

    private func browserAppeared() {
        safeBottom = linkSheet?.safeBottom() ?? Self.windowSafeBottom()
        safeTop = Self.windowSafeTop()
        safeLeft = Self.windowSafeLeft()
        safeRight = Self.windowSafeRight()
        // Opened straight into the tab switcher: what ran out of time
        // goes before the list shows it.
        if showOverview { pages.closeExpired() }
        // Tabs that arrived before this page was on screen join the
        // open pages now, rather than waiting for a later arrival.
        // They are tabs, so never the link sheet's.
        if linkSheet == nil { inbox.consume(into: pages) }
        // Opened from home for the overview, no page has asked for this.
        if pages.active != nil, model.opensWithSearch, !privateLocked {
            isAddressFocused = true
        }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(450))
            animateAddressChrome = true
        }
    }

    /// The lock's reactions to this browser, kept out of `body`: the
    /// compiler cannot check it in time with them in it.
    private var lockEvents: PrivateLockEvents {
        PrivateLockEvents(
            autoUnlockKey: autoUnlockKey,
            overviewSettled: showOverview && !pageFloats,
            showOverview: showOverview,
            onAutoUnlock: { key in
                guard key != autoUnlockAsked else { return }
                autoUnlockAsked = key
                await unlockFrontPage()
            },
            frontKey: pages.active.map {
                "\($0.id)-\(pages.tabID(for: $0.id) ?? "")-\($0.model.privateLockID?.uuidString ?? "")"
            },
            lockedAtRest: privateLocked && !pageFloats,
            dialogCount: model.dialogs.count,
            onLocked: pageDidLock,
            frontPageLockID: { pages.active?.model.privateLockID },
            frontTabLockIDs: { frontTabLockIDs },
            onFrontChanged: releaseOpenPrivatePages,
            scenePhase: scenePhase,
            onBecameActive: returnStrandedPage
        )
    }

    /// The page menu belongs to the page: a locked one opens it only once
    /// Face ID has opened the page.
    private func toggleMenu() {
        guard privateLocked, !model.menuExpanded else {
            model.toggleMenu()
            return
        }
        Task {
            let page = pages.active
            guard await unlockFrontPage(), pages.active === page else { return }
            model.toggleMenu()
        }
    }

    /// The bar rides above the keyboard while the address is edited, so the
    /// text being typed stays visible. Otherwise it sits on the screen bottom.
    /// The dock leaves before the keyboard has moved, so the bar holds its
    /// place until the keyboard reaches it: it goes up in one move, never
    /// down first.
    private var chromeBottomInset: CGFloat {
        if barMinimized { return MiniBrowserChromeMetrics.minimizedBottomPadding(safeBottom: safeBottom) }
        // The dock is there already while the search goes down over it.
        guard addressEditing, !searchLeaves else { return chromeBottomPadding }
        let aboveDock = chromeBottomPadding + MiniBrowserChromeMetrics.dockHeight
            + MiniBrowserChromeMetrics.rowSpacing
        return max(aboveDock, keyboardOverlap + 10)
    }

    /// Air between the controls and the physical bottom. The home indicator
    /// occupies the bottom of the safe area; the controls sit just above it.
    /// An iPad's safe area is only as tall as the indicator needs.
    private var chromeBottomPadding: CGFloat {
        max(8, safeBottom - (UIDevice.current.userInterfaceIdiom == .pad ? 0 : 14))
    }

    /// The bar tucks away while the page scrolls down and returns on the way
    /// up. Anything layered over the page keeps it in place: editing the
    /// address, the menu, a toast or pin banner, an error panel, the reader, a
    /// site dialog, and the keyboard. Android's `barVisible` keeps the bar for
    /// the same overlays (it has no in-page keyboard case: the chrome waits
    /// behind the keys there).
    private var barCollapsed: Bool {
        // A long-pressed link's card takes the screen: the bar folds away
        // with the card's growth, as if the page had scrolled, and comes
        // back in the same move when the card goes.
        guard model.scrollHidesBar || (linkPeekShowing && !pages.peekOpening),
              !showOverview,
              !addressEditing,
              !model.menuExpanded,
              model.pinNotice == nil,
              downloads.tasks.isEmpty,
              !model.showPinBanner,
              model.pageError == nil,
              model.readerArticle == nil,
              model.dialogs.isEmpty,
              keyboardOverlap == 0 else { return false }
        return true
    }

    /// A long-pressed link's preview is up over this browser.
    private var linkPeekShowing: Bool {
        guard pages.peek != nil, case .link = pages.peekOrigin else { return false }
        return true
    }

    /// Scrolled away with both rows on screen: the dock leaves, but the
    /// address bar does not. It shrinks into a small pill with the domain at
    /// the screen bottom, the way Safari's bar does, and a tap brings both
    /// rows back. Minimal mode keeps its dock-only bar leaving outright.
    private var barMinimized: Bool {
        barCollapsed && pages.active != nil && !model.findBarShown
            && (activeSplit != nil || !minimalMode)
    }

    /// Out of sight: scrolled away, or the find bar stands in for it, which
    /// would otherwise stack on top of the browser's own bar. A minimized bar
    /// stays on screen.
    private var chromeHidden: Bool {
        (barCollapsed && !barMinimized) || (model.findBarShown && !showOverview)
            || (startingSplitPage != nil && !overviewControls && !addressEditing)
    }

    private var privateChrome: Bool { model.isPrivate && (!overviewControls || searchLeaves) }

    /// Whether the page's share sheet offers "Send to Device": the same signed-in flag
    /// that unlocks saving, a web page, never a private one.
    private var canSendToDevice: Bool {
        SendToDeviceMenu.isVisible(signedIn: canSave, isPrivate: model.isPrivate, url: model.effectiveURL)
    }

    /// The pill was tapped: the bar opens out of it with the scroll's own
    /// spring (no overshoot, so the domain never swings sideways), but the
    /// controls and the dock wait for the glass instead of rising with it.
    @State private var expandingFromTap = false
    /// A link's preview was up a moment ago: the bar it folded comes back the
    /// way a tapped pill opens, the bar growing first and the dock fading in
    /// under it.
    @State private var expandingAfterPeek = false
    /// The bar coming back over a link preview that is being opened: it
    /// fades in above the growing card instead of rising after it.
    @State private var peekOpeningFade: Double = 1

    private func expandFromPill() {
        expandingFromTap = true
        model.expandBarFromTap()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { expandingFromTap = false }
    }

    private var barMotion: Animation {
        reduceMotion ? .easeOut(duration: 0.15) : .spring(response: 0.35, dampingFraction: 0.86)
    }

    private var offersExtension: Bool {
        // One message at a time above the bar; the offer comes back after it.
        !model.isPrivate && !privateLocked && !showOverview && !addressEditing && !model.menuExpanded && !linkPeekShowing
            && model.pinNotice == nil && model.actionNotice == nil && inbox.hint == nil
            && downloads.tasks.isEmpty
    }

    /// How far a toast or pill sits above the screen bottom: the two-row
    /// chrome's old fixed lift normally, and the dock where that is all there
    /// is.
    private var noticeLift: CGFloat {
        if chromeIsOneRow && overviewControls {
            // The overview's dock is taller and sits further up.
            return chromeBottomPadding + MiniBrowserChromeMetrics.overviewDockLift
                + MiniBrowserChromeMetrics.overviewDockHeight + MiniBrowserChromeMetrics.toastAir
        }
        return MiniBrowserChromeMetrics.toastLift(
            minimal: chromeIsOneRow, bottomPadding: chromeBottomPadding
        )
    }

    /// The same from the top, for a notice during an edit. Only a split runs
    /// under the status bar.
    private var noticeDrop: CGFloat { (splitShowing ? safeTop : 0) + 8 }

    /// A page without a theme color takes the app's normal background, so the
    /// browser starts on the same surface as the Settings sheet. The web view
    /// paints its own page over it.
    private var defaultBackground: Color {
        Palette.background(scheme)
    }

    /// The page's own color, or the error panel's while it covers the page:
    /// the failed load leaves the previous page's color behind.
    /// A split lies on black, and so does the picker starting one; pulled up
    /// from there, the page is a whole one again.
    private var sheetBackground: Color {
        activeSplit != nil || (isSettingUpSplit && !(pageFloats && splitMorphProgress > 0))
            ? .black : pageColor(of: model)
    }

    /// Nothing has loaded in the page on screen yet: a new tab. It wears the
    /// tab switcher's fog instead of a blank white sheet. A private page keeps
    /// its own dark look.
    private var showsEmptyPage: Bool {
        pages.active != nil && model.opensWithSearch && !model.isPrivate
    }

    /// The screen behind the page and the status bar's strip: the deck's fog
    /// while a new tab has nothing in it yet.
    @ViewBuilder
    private var baseBackdrop: some View {
        Group {
            if showsEmptyPage || (activeSplit != nil && showOverview) {
                NebelwaldBackground()
            } else {
                sheetBackground
            }
        }
        .background { keyboardShortcuts }
        // Here rather than on the body: the body's modifier chain is at the
        // compiler's limit. The backdrop is always on screen.
        .onChange(of: showOverview, initial: true) { _, isShown in
            pages.isShowingOverview = isShown
            if isShown { overviewSeen = true }
        }
        // Pulled up from the split picker and on to another tab before the page
        // had landed: that tab must not take over the page's half-grown stage.
        .onChange(of: pages.pendingSplitFirstID) { _, id in
            if id == nil, pullsPicker { dropPickerPull() }
        }
        .onReceive(NotificationCenter.default.publisher(for: .taraShowTabSwitcher)) { _ in
            showOverviewFromWidget()
        }
        // A widget opened the spaces straight over a page: behind them lies
        // the overview, as always, and a private page locks.
        .onChange(of: spacesDrawer?.isOpen ?? false) { _, open in
            if open { showOverviewFromWidget(flying: false) }
        }
    }

    /// A widget's Tabs button: the same way in as the dock's. A search still
    /// open ends first, which the dock never has to do: its buttons are under
    /// the keyboard then. A new tab without an address goes, as on cancel.
    /// Under the spaces the page does not fly to its card.
    private func showOverviewFromWidget(flying: Bool = true) {
        guard !showOverview, linkSheet == nil else { return }
        if addressEditing {
            addressEnding = .cancelled
            // No resign by hand: the field would still be told to hold the
            // focus, and take the keyboard back over the overview.
            isAddressFocused = false
            finishAddressEditing()
            if let page = pages.active, pages.emptyAddressEnding(of: page.id) != nil {
                fadeOverviewIn()
                pages.endEmptyAddress(page.id)
                // An empty tab behind it would open its own search over the
                // overview: it goes the same way.
                while let next = pages.active, pages.emptyAddressEnding(of: next.id) != nil {
                    pages.endEmptyAddress(next.id)
                }
                return
            }
        }
        guard !flying else { return openOverview() }
        // The keyboard of a field in the page would stay up over the spaces,
        // and come back with the page's next question if the field kept focus.
        AddressKeyboard.resignNow()
        for page in activeTab?.pages ?? [] {
            page.model.webView?.evaluateJavaScript(
                "document.activeElement && document.activeElement.blur()",
                completionHandler: nil
            )
        }
        fadeOverviewIn()
    }

    /// Behind the page's clear web view. A new tab lets the fog below show
    /// through; a loaded page paints its own colour up to its edges.
    @ViewBuilder
    private var pageBackdrop: some View {
        if revealingNewPage || pageFloats || showsEmptyPage {
            Color.clear
        } else {
            sheetBackground
        }
    }

    private func pageColor(of page: MiniBrowserModel) -> Color {
        if page.pageError != nil { return Palette.background(pageScheme(page)) }
        return page.themeColor ?? Palette.background(pageScheme(page))
    }

    /// A private page is dark, whatever the system says.
    private func pageScheme(_ page: MiniBrowserModel) -> ColorScheme {
        page.isPrivate ? .dark : scheme
    }

    /// The bar's surface: the page's own color, nudged a touch darker or
    /// lighter so the plate is visible against it while still reading as the
    /// site's color. Without a theme color, the system background is nudged.
    private var barBackground: Color {
        (model.themeColor ?? Palette.background(pageScheme(model))).nudgedForBar() ?? sheetBackground
    }

    /// The bar is nearly the page's color, so the page decides whether the
    /// controls must be light or dark — not the system theme.
    private var barScheme: ColorScheme {
        barBackground.isDarkBackground ? .dark : .light
    }

    /// The floating bar and dock, over the page, the overview and the
    /// picture flying between them.
    ///
    /// In a split the half that is not active has a bar too, always folded to
    /// the small pill with its address.
    private var chrome: some View {
        ZStack {
            ForEach(barSlots, id: \.self) { slot in
                // One call for both, so a bar stays itself as it changes roles.
                let isFront = slot == frontBarSlot
                bar(for: isFront ? pages.active : restingSplitPage, isFront: isFront)
                    .transition(.opacity)
            }
        }
        .onChange(of: wantsSplitBar, initial: true) { before, wanted in
            guard splitBar != wanted else { return }
            // On the browser's first appearance it stands there already.
            guard before != wanted else {
                splitBar = wanted
                return
            }
            withAnimation(barMotion) { splitBar = wanted }
        }
        .onChange(of: barSlots.count > 1 && !restingBarHidden, initial: true) { _, shown in
            withAnimation(shown ? .easeOut(duration: 0.3) : .easeOut(duration: 0.12)) { restingBarShown = shown }
        }
        .onChange(of: pages.splits) { old, new in
            let halves = Set(new.flatMap { [$0.firstID, $0.secondID] })
            for id in old.flatMap({ [$0.firstID, $0.secondID] }) where !halves.contains(id) && id != pages.activeID {
                pictureSeparatedPage(id)
            }
            pictureSplitOnceSettled()
        }
    }

    private var barSlots: [Int] {
        splitBar && !overviewControls && restingSplitPage != nil ? [0, 1] : [frontBarSlot]
    }

    /// The half of the split on screen that is not active.
    private var restingSplitPage: OpenPage? {
        guard let split = activeSplit, let side = pages.activeID.flatMap({ split.side(of: $0) }) else { return nil }
        return pages.page(split.pageID(side == .first ? .second : .first))
    }

    /// The resting half's pill is out of the way while its page moves, the
    /// address is edited or the menu, which can reach over it, is open.
    private var restingBarHidden: Bool {
        addressEditing || model.menuExpanded || showOverview || pageFloats || splitFlight != nil || peeking || pageSwipe != 0
            || splitMorphPane != nil || splitController.closingPane != nil || splitController.closing
    }

    private func bar(for page: OpenPage?, isFront: Bool) -> some View {
        let model = page?.model ?? placeholder
        let minimized = !isFront || barMinimized
        let addressEditing = isFront && self.addressEditing
        let splitLayout = splitChromeLayout(front: isFront)
        let activeSplitSide: SplitPane? = activeSplit.flatMap { split in
            pages.activeID.flatMap { split.side(of: $0) }
        }
        let splitClosingActive = splitController.closingPane != nil
            && splitController.closingPane == activeSplitSide
        let splitMaxWidth = splitLayout.map {
            min(MiniBrowserChromeMetrics.maxWidth, max(0, $0.frame.width - 32))
        } ?? (splitShowing
            // The stage runs under the side strips; the bar keeps out of them.
            ? min(MiniBrowserChromeMetrics.maxWidth, max(0, paneWidth - 32))
            : MiniBrowserChromeMetrics.maxWidth)
        let bottomInset: CGFloat = splitLayout.map {
            let panel = ($0.size.height - $0.frame.maxY) + splitBarBottomPadding(for: $0, minimized: minimized)
            // Right above the keyboard, whichever half is edited.
            return addressEditing ? chromeBottomInset : panel
        } ?? (chromeBottomInset + (overviewControls ? MiniBrowserChromeMetrics.overviewDockLift : 0))
        let xOffset = splitLayout.map { $0.frame.midX - $0.size.width / 2 } ?? 0
        let hidden = isFront ? chromeHidden || splitClosingActive : !restingBarShown
        // Hung from an empty layer: with the keyboard up and a full list of
        // suggestions the column is taller than the screen, and laid out as a
        // sibling it would stretch the whole browser, page and bar with it.
        return Color.clear.overlay(alignment: .bottom) {
            MiniBrowserChrome(
                model: model,
                pages: pages,
                space: space,
                allSpaces: allSpaces,
                canSave: canSave,
                onClose: { leaveBrowser() },
                onKeepTab: linkSheet?.onKeep,
                addressEditing: addressEditing,
                sheetBelowScreen: searchBelowScreen,
                sheetLeaves: searchLeaves,
                sheetLift: searchLeaveLift,
                onPickSuggestion: pickSuggestion,
                onPickAddress: pickAddress,
                onPickVisit: pickVisit,
                onOpenPages: openOverview,
                overviewShown: overviewControls,
                canSendToDevice: canSendToDevice,
                onSendToDevice: {
                    if let url = model.effectiveURL { sendTabTarget = SendTabTarget(url: url, title: model.pageTitle) }
                },
                onNewPage: { overviewControls ? openNewPage() : openNewPageFromBar() },
                onOpenHistory: openHistory,
                onOpenVisits: openVisits,
                onOpenDownloads: openDownloads,
                onCloseAll: { confirmCloseAll = true },
                onToggleMenu: toggleMenu,
                hidesTopBar: hidesTopBar,
                minimized: minimized,
                expandsFromTap: expandingFromTap || expandingAfterPeek,
                onBeginAddressEdit: beginAddressEditing,
                onFocusAddress: {
                    if addressEditing, !isAddressFocused { isAddressFocused = true }
                },
                onReturnToOpener: returnToOpener,
                onSwipeStart: beginSwipe,
                onSwipeMove: { pageSwipe = $0 },
                onSwipeEnd: { finishSwipe($0) },
                onDockPullStart: { beginPagePull() },
                onDockPullChange: updatePagePull,
                onDockPullEnd: { endPagePull($0) },
                onSheetPullStart: { beginPagePull(keepsMenu: true) },
                onSheetPullChange: updatePagePull,
                onSheetPullEnd: { endPagePull($0, closesMenu: true) },
                splitBar: splitBar,
                isFront: isFront,
                onSplitView: beginSplitSetup,
                onSwapSplit: swapSplit,
                onSeparateSplit: separateSplit,
                navBar: {
                    MiniBrowserTopBar(
                        model: model,
                        page: page,
                        pages: pages,
                        addressEditing: addressEditing,
                        menuOpen: model.menuExpanded,
                        // Scrolled away a single page's bar is the same pill
                        // in every controls mode.
                        splitPlace: !splitBar || addressEditing || (minimized && activeSplit == nil) ? nil
                            : overviewControls ? .newPage : .address,
                        privateLocked: isFront ? privateLocked : privateLock.isLocked(page: model.privateLockID),
                        revealsNewPage: revealingNewPage,
                        minimized: minimized,
                        onExpand: isFront ? expandFromPill : { if let page { activateSplitHalf(page) } },
                        // The upper half's pill lies right above the gap.
                        onPillDrag: splitLayout.map { $0.pane == .first && !$0.sideBySide } == true
                            ? { splitController.pillDrag = $0 } : nil,
                        swipesPill: isFront,
                        expandsFromTap: expandingFromTap || expandingAfterPeek,
                        onToggleMenu: toggleMenu,
                        isAddressFocused: barAddressFocus,
                        swipeOffset: $pageSwipe,
                        pageSpan: paneWidth + PageHostView.pageGap,
                        onBeginAddressEdit: beginAddressEditing,
                        onCancel: cancelAddressEditing,
                        onSubmit: submitAddress,
                        onImageSearch: offersImageSearch ? pickSearchImage : nil,
                        onReturnToOpener: returnToOpener,
                        onSwipeStart: beginSwipe,
                        onSwipeEnd: { finishSwipe($0) },
                        onPullStart: { beginPagePull() },
                        onPullChange: updatePagePull,
                        onPullEnd: { endPagePull($0) }
                    )
                },
                screenWidth: splitLayout?.frame.width ?? (windowWidth > 0 ? windowWidth : paneWidth),
                screenMinX: splitLayout?.frame.minX ?? 0,
                essentials: essentials
            )
            // On a wide display (iPad, the open iPhone Duo) the bar and the
            // overview's buttons keep a width the thumbs can span, centred,
            // instead of running from edge to edge.
            .frame(maxWidth: splitMaxWidth)
            .padding(.horizontal, 16)
            .padding(.bottom, bottomInset)
            .animation(.spring(response: 0.24, dampingFraction: 0.82), value: overviewControls)
            .frame(maxWidth: .infinity)
            // Air above a menu or list that fills the height: on an iPhone held
            // sideways there is no status bar to keep it off the top edge.
            .padding(.top, 8)
            .offset(x: xOffset)
            .offset(y: isFront && chromeHidden ? 220 : 0)
            // The bar stays where it is while the page is pulled: the overview's
            // controls are separate buttons, so they only fade, never ride.
            // With nothing left to show, the cover is on its way out.
            .opacity(hidden || (pages.active == nil && !showOverview) ? 0 : Double(chromeFade) * barSwipeFade)
            .animation(.easeOut(duration: reduceMotion ? 0.14 : 0.2), value: isSettingUpSplit)
            .allowsHitTesting(!committingPull && !hidden && !searchLeaves)
            // An explicit value here overrides one from further out, so the
            // drawer's covering is folded in.
            .accessibilityHidden(hidden || spacesDrawer?.isOpen == true)
            .environment(\.colorScheme, model.isPrivate && (!overviewControls || searchLeaves) ? .dark : scheme)
            .environment(\.browserInk, model.isPrivate && (!overviewControls || searchLeaves) ? .white : nil)
            // Trading places with the other half's bar: one opens, one folds.
            .animation(barMotion, value: isFront)
        }
    }

    private func raisedBarPlace(of pageID: String?) -> RaisedBarPlace? {
        let size = splitController.size.width > 0 ? splitController.size : Self.windowSize()
        return RaisedBarPlace(
            of: pageID, in: pageID.flatMap { pages.split(containing: $0) }, sideBySide: size.width > size.height
        )
    }

    /// Whether the bar stands somewhere else on the given page's tab.
    private func barMoves(to pageID: String?) -> Bool {
        raisedBarPlace(of: pages.activeID) != raisedBarPlace(of: pageID)
    }

    private var barSwipeFade: Double {
        guard pageSwipe != 0, !pages.splits.isEmpty else { return barArrival }
        let target = pageSwipe < 0 ? pages.neighbours.next : pages.neighbours.previous
        // Nothing before the first tab: the page only gives a little.
        guard target != nil || pageSwipe < 0, barMoves(to: target?.id) else { return barArrival }
        return RaisedBarPlace.fade(moved: pageSwipe, span: paneWidth + PageHostView.pageGap) * barArrival
    }

    /// Goes to the tab a swipe landed on. A bar that stands elsewhere there
    /// left with the swipe and comes in at its new place.
    private func activateSwiped(_ id: String) {
        let moves = barMoves(to: id) || isSettingUpSplit
        // The pill stayed put for the swipe. A page whose own bar is open
        // takes over with the pill, which then grows into that bar.
        if barMinimized, let arriving = pages.page(id)?.model, !arriving.scrollHidesBar {
            arriving.setScrollHidesBar(true)
            DispatchQueue.main.async {
                withAnimation(barMotion) { arriving.setScrollHidesBar(false) }
            }
        }
        pages.activate(id)
        guard moves else { return }
        barArrival = 0
        DispatchQueue.main.async {
            withAnimation(.easeOut(duration: 0.22)) { barArrival = 1 }
        }
    }

    /// Where the active pane's bar sits while a split is on screen, in the
    /// screen's own coordinates (the split stage fills the screen).
    private struct SplitChromeLayout {
        let pane: SplitPane
        let frame: CGRect
        let size: CGSize
        let sideBySide: Bool
    }

    private func splitChromeLayout(front: Bool) -> SplitChromeLayout? {
        guard splitBar, !overviewControls, let split = activeSplit, let activeID = pages.activeID else { return nil }
        let size = splitController.size.width > 0 ? splitController.size : Self.windowSize()
        guard size.width > 0, size.height > 0 else { return nil }
        let sideBySide = size.width > size.height
        let geo = SplitGeometry(
            size: size,
            ratio: splitController.ratio,
            sideBySide: sideBySide,
            gap: SplitStyle.gap * (1 - splitController.closeShut),
            morphPane: splitMorphPane,
            morphProgress: splitMorphProgress,
            morphTarget: singlePageVisibleFrame(size: size)
        )
        let side: SplitPane
        if let morph = splitMorphPane, splitMorphProgress > 0 {
            side = morph
        } else {
            side = (split.firstID == activeID) == front ? .first : .second
        }
        var frame = geo.paneFrame(side)
        if sideBySide {
            // The sensor housing and home indicator lie across the outer
            // screen edges sideways: the bar keeps out of those strips as a
            // normal page's bar does.
            if side == .first {
                let leading = max(frame.minX, safeLeft)
                frame = CGRect(x: leading, y: frame.minY, width: max(0, frame.maxX - leading), height: frame.height)
            } else {
                let trailing = min(frame.maxX, size.width - safeRight)
                frame = CGRect(x: frame.minX, y: frame.minY, width: max(0, trailing - frame.minX), height: frame.height)
            }
        }
        return SplitChromeLayout(pane: side, frame: frame, size: size, sideBySide: sideBySide)
    }

    /// Air between the bar and the bottom edge of the active pane: the
    /// browser's usual bottom padding where the pane meets the screen bottom,
    /// and a small margin above the gap for the first pane.
    private func splitBarBottomPadding(for layout: SplitChromeLayout, minimized: Bool) -> CGFloat {
        splitBarBottomPadding(touchesBottom: layout.frame.maxY >= layout.size.height - 1, minimized: minimized)
    }

    /// Scrolled away the small pill tucks right in above the edge.
    private func splitBarBottomPadding(touchesBottom: Bool, minimized: Bool) -> CGFloat {
        guard touchesBottom else {
            return minimized ? MiniBrowserChromeMetrics.splitMinimizedGapPadding : 12
        }
        return minimized
            ? MiniBrowserChromeMetrics.minimizedBottomPadding(safeBottom: safeBottom)
            : chromeBottomPadding
    }

    /// Height the page in one split pane keeps clear at its bottom for the
    /// bar: the small pill where the pane is not the active one.
    private func splitPageClearance(for pageID: String, side: SplitPane) -> CGFloat {
        guard !isSettingUpSplit, activeSplit != nil else { return 0 }
        let minimized = pages.activeID != pageID || barMinimized
        let size = splitController.size.width > 0 ? splitController.size : Self.windowSize()
        guard size.width > 0, size.height > 0 else { return 0 }
        let sideBySide = size.width > size.height
        let geo = SplitGeometry(
            size: size,
            ratio: splitController.ratio,
            sideBySide: sideBySide,
            gap: SplitStyle.gap * (1 - splitController.closeShut)
        )
        let frame = geo.paneFrame(side)
        let touchesBottom = frame.maxY >= size.height - 1
        let bottom = splitBarBottomPadding(touchesBottom: touchesBottom, minimized: minimized)
        let bar: CGFloat = minimized
            ? MiniBrowserChromeMetrics.splitMinimizedBarHeight
            : MiniBrowserChromeMetrics.dockHeight
        return bottom + bar
    }

    /// Bottom to top: the page, the overview, the picture flying between them,
    /// and the chrome. The dock stays on top of it all, so a page zooming into
    /// its card passes under the buttons, never over them.
    /// The page, its card while it moves, and the menu scrim: the browser's
    /// own layer under the controls.
    private var pageLayer: some View {
        ZStack {
            if revealingNewPage {
                newPagePeek
            }

            if peeking {
                splitSwipePreviews
            }

            ZStack {
                if isSettingUpSplit || activeSplit != nil {
                    AnyView(splitStage)
                        .clipShape(PickerPullClip(
                            isActive: isSettingUpSplit && pageFloats, strip: safeTop * splitMorphProgress,
                            top: pageTopCorner, bottom: pagePose.corner
                        ))
                        .transition(.identity)
                } else {
                    webPane
                        .overlay {
                            if let error = model.pageError {
                                errorPanel(error)
                            } else if model.isPrivate, model.opensWithSearch {
                                incognitoNote
                            }
                        }
                        .transition(.identity)
                }

                if let article = model.readerArticle, activeSplit == nil {
                    ReaderView(
                        article: article,
                        scheme: scheme,
                        bottomClearance: pageBottomClearance
                    ) {
                        model.closeReader()
                    }
                    .transition(.opacity)
                }
            }
            // A grid cell is shorter than the page: on its way there the page
            // loses its bottom, the way the cell crops its picture.
            .clipShape(PageBottomCut(cut: activeSplit == nil ? pagePose.cut : 0, radius: pagePose.corner))
            // VoiceOver reads nothing of a locked page: the site, its reader
            // article and its error panel all stay under the cover.
            .accessibilityHidden(privateLocked && activeSplit == nil)
            .overlay {
                // On its way to its card the page already is the
                // card: the site never shows in the move, nor does
                // an article open in the reader over it.
                // A split covers its private half itself.
                if model.isPrivate, activeSplit == nil, pageFloats || privateCoverHolds {
                    PrivatePageCover()
                        // The page's own outline, corner for corner,
                        // so nothing shows past it.
                        .clipShape(floatingPageShape)
                        .opacity(privateCoverFade)
                        .allowsHitTesting(false)
                }
            }
            .overlay {
                // Locked: the card's cover stays on the page, eyes and name
                // where they were on the card, until Face ID opens it.
                // Under the tab switcher the deck's own card is the cover;
                // this one is the page's only while it is in front or flies.
                // A split covers only the half that is locked, in its pane.
                ZStack {
                    if privateLocked, activeSplit == nil, !showOverview || pageFloats {
                        LockedPageCover(
                            method: privateLock.methodName,
                            // On its way to or from its card it is a
                            // picture, not a button.
                            showsButton: !pageFloats
                        ) {
                            Task { await unlockFrontPage() }
                        }
                        .clipShape(floatingPageShape)
                    }
                }
                // Locking and unlocking are cuts: no frame of the site is
                // left for the app switcher's picture, and no fade lingers.
                .animation(nil, value: privateLocked)
            }
            .background(pageBackdrop)
            .background { floatingPageShadow }
            .overlay {
                // A tap on the page while it lands takes it back.
                if committingPull {
                    Color.clear
                        .contentShape(Rectangle())
                        .onTapGesture { returnPage() }
                }
            }
            .offset(x: pageSwipe)
            .scaleEffect(pagePose.scale, anchor: .bottom)
            .offset(x: pagePose.x, y: pagePose.y)
            // While the address is edited the page steps back: a
            // dimmed card with round corners, the sheet in front.
            .overlay {
                Color.black
                    .opacity(pageRecedes ? 0.18 : 0)
                    .allowsHitTesting(false)
                if pageRecedes {
                    PageDismissScrim { cancelAddressEditing() }
                        .accessibilityLabel(Text("common.cancel"))
                }
            }
            .clipShape(RecedingPageClip(radius: pageLayerCorner))
            .scaleEffect(pageRecedes ? recededScale : 1, anchor: .top)
            .offset(y: pageRecedes ? 6 : 0)

            if let arrivedSplitSwipe {
                splitSwipePreview(arrivedSplitSwipe)
                    .transition(.opacity)
            }

            // On iPhone the menu is a sheet with its own dimming and dismissal.
            if model.menuExpanded, !MiniBrowserChromeMetrics.menuInSheet {
                // UIKit scrim, not a SwiftUI tap gesture. A SwiftUI
                // gesture left on top of the web view kept eating
                // touches after the menu closed.
                PageDismissScrim {
                    withAnimation(.spring(response: 0.38, dampingFraction: 0.86)) {
                        model.collapseMenu()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .accessibilityLabel(Text("browser.close_menu"))
                .accessibilityAddTraits(.isButton)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: {
            pageFrame = $0
            paneWidth = $0.width
            // Turning the iPhone changes the home indicator's strip
            // (34pt upright, 21pt sideways); the bar follows it.
            safeBottom = linkSheet?.safeBottom() ?? Self.windowSafeBottom()
            safeTop = Self.windowSafeTop()
            safeLeft = Self.windowSafeLeft()
            safeRight = Self.windowSafeRight()
            // The sheet spans the window where the pane is only its
            // safe-area content, and the pane's own width anywhere else.
            windowWidth = MiniBrowserChromeMetrics.sheetWindowWidth(
                pane: $0, windowWidth: Self.windowWidth()
            )
        }
    }

    var body: some View {
        // No NavigationStack: the browser pushes nothing, and a stack is a
        // UIKit container that sizes itself against the window's safe area
        // wherever it stands. On the spaces drawer's card that cost the
        // strip beside the sensor housing the moment the card moved.
        Group {
            ZStack {
                // Type-erased, like the chrome and the split below: the full
                // view type grew deep enough to overflow the main thread's
                // 1 MB stack at launch, which only a real iPhone shows.
                AnyView(pageLayer)
                .modifier(DrawerCoveredLayer(drawer: spacesDrawer, covered: overviewCoversPage, reveal: overviewReveal))
                .zIndex(pageFloats ? 2 : 0)

                if showOverview {
                    overview
                        // A split runs the browser under the status bar; the
                        // deck ignores the safe area there anyway, but its
                        // Settings button keeps out of it, so it gets the
                        // strip back. The side strips the deck keeps out of,
                        // as it does over an ordinary page.
                        .safeAreaPadding(.top, splitShowing ? safeTop : 0)
                        .safeAreaPadding(.leading, splitShowing ? safeLeft : 0)
                        .safeAreaPadding(.trailing, splitShowing ? safeRight : 0)
                        .id(deckGeneration)
                        .allowsHitTesting(expandingCardID == nil && !overviewHoldsCards)
                        .zIndex(1)
                }

                // The page runs out into a soft blur at the bottom instead of
                // stopping against the controls.
                PageBottomFade()
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                    // Back before the card has finished growing, so the page
                    // does not change at the bottom when the card goes.
                    .opacity(chromeHidden || barMinimized || (showOverview && expandingCardID == nil) ? 0 : 1)
                    .animation(barMotion, value: barCollapsed)
                    .animation(.easeOut(duration: 0.12), value: showOverview)
                    .animation(.easeOut(duration: 0.3), value: expandingCardID)
                    .zIndex(4)

                // A locked page shows nothing of itself, its notices included.
                if let notice = model.pinNotice, !privateLocked {
                    pinNoticeToast(notice)
                        .frame(maxWidth: MiniBrowserChromeMetrics.maxWidth)
                        .padding(.horizontal, 20)
                        // The search and its keyboard cover the bottom, so a
                        // notice during an edit shows at the top.
                        .padding(addressEditing ? .top : .bottom, addressEditing ? noticeDrop : noticeLift)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: addressEditing ? .top : .bottom)
                        .environment(\.colorScheme, barScheme)
                        .zIndex(5)
                }

                if let notice = model.actionNotice, !privateLocked {
                    BrowserActionNoticeView(
                        notice: notice,
                        scheme: barScheme,
                        onAction: { model.runActionNotice(notice) },
                        onDismiss: { model.dismissActionNotice() }
                    )
                    .frame(maxWidth: MiniBrowserChromeMetrics.maxWidth)
                    .padding(.horizontal, 20)
                    .padding(.bottom, model.pinNotice == nil ? noticeLift : noticeLift + 64)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                    .environment(\.colorScheme, barScheme)
                    .zIndex(5)
                }

                if linkSheet == nil, let hint = inbox.hint {
                    receivedTabsToast(hint)
                        .frame(maxWidth: MiniBrowserChromeMetrics.maxWidth)
                        .padding(.horizontal, 20)
                        .padding(.bottom, model.pinNotice == nil ? noticeLift : noticeLift + 64)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                        .environment(\.colorScheme, barScheme)
                        .zIndex(5)
                }

                if let capsule = BrowserDownloadCapsule.content(for: downloads.tasks) {
                    downloadCapsule(capsule)
                        .frame(maxWidth: MiniBrowserChromeMetrics.maxWidth)
                        .padding(.horizontal, 20)
                        .padding(.bottom, noticeLift
                            + (model.pinNotice == nil ? 0 : 64)
                            + (model.actionNotice == nil ? 0 : 64))
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                        .environment(\.colorScheme, barScheme)
                        .zIndex(5)
                }

                if offersExtension {
                    ExtensionOffer(page: model.pageURL, scheme: barScheme)
                        .frame(maxWidth: MiniBrowserChromeMetrics.maxWidth)
                        .padding(.horizontal, 20)
                        .padding(.bottom, noticeLift)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                        .environment(\.colorScheme, barScheme)
                        .zIndex(5)
                }

                AnyView(chrome)
                    // Private pages wear the dark chrome, with the system's
                    // own white for its glyphs; the overview keeps the app's look.
                    .environment(\.colorScheme, privateChrome ? .dark : scheme)
                    .environment(\.browserInk, privateChrome ? .white : nil)
                    .opacity(peekOpeningFade)
                    .zIndex(6)

                // A long-pressed link previews over the browser, chrome
                // included. Once it is being opened, the bar is back on top
                // of it, so the page grows in under the bar it will have.
                LinkPeekPresenter(pages: pages, scheme: scheme)
                    // This stack runs past the bottom safe area; the card is
                    // laid out against the screen's real one.
                    .safeAreaPadding(.bottom, safeBottom)
                    .safeAreaPadding(.leading, splitShowing ? safeLeft : 0)
                    .safeAreaPadding(.trailing, splitShowing ? safeRight : 0)
                    .zIndex(pages.peekOpening ? 5.5 : 7)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
            .background {
                browserBackdrop
                    .modifier(DrawerCoveredLayer(drawer: spacesDrawer, covered: overviewCoversPage, reveal: overviewReveal))
            }
            .onChange(of: pages.peekOpening) { _, opening in
                guard opening else { return }
                // Unfolded at once, unseen, then faded in: the bar does not
                // rise from below, it appears where it will stay.
                var transaction = Transaction()
                transaction.disablesAnimations = true
                withTransaction(transaction) { peekOpeningFade = 0 }
                withAnimation(.easeOut(duration: 0.3)) { peekOpeningFade = 1 }
            }
            .onChange(of: linkPeekShowing) { _, showing in
                if showing {
                    expandingAfterPeek = true
                } else {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) {
                        if !linkPeekShowing { expandingAfterPeek = false }
                    }
                }
            }
            .modifier(lockEvents)
            .onChange(of: pageFloats) { _, floats in
                guard !floats, !privateCoverHolds else { return }
                var transaction = Transaction()
                transaction.disablesAnimations = true
                withTransaction(transaction) { privateCoverFade = 0 }
            }
            // A split runs under every edge. Out here, not only in the split:
            // shrunk on its way to its card, it would measure the side strips
            // larger by that scale, grow, and its pages would lay out anew.
            .ignoresSafeArea(edges: splitShowing ? .all : .bottom)
            .ignoresSafeArea(.keyboard)
            .modifier(DrawerAccessibility(drawer: spacesDrawer, shownWhenOpen: false))
            .presentationBackground(pages.active == nil ? Palette.background(scheme) : barBackground)
            .modifier(BrowserDialogPresenter(model: model, held: spacesDrawer?.isOpen == true))
            .modifier(BrowserArchivePresenter(
                isPresented: $historyShown,
                startsWithHistory: archiveShowsVisits,
                allSpaces: allSpaces,
                scheme: scheme,
                canSave: canSave,
                onOpen: openVisit,
                onOpenClosed: openClosedPage,
                onOpenClosedGroup: openClosedGroup,
                onRestoreClosed: restoreClosedPage,
                onRestoreClosedGroup: restoreClosedGroup,
                onOpenURL: openArchiveURL
            ))
            .modifier(BrowserDownloadsPresenter(isPresented: $downloadsShown, onOpen: openDownloadPage))
            .extensionSheets(model: model, inLinkSheet: linkSheet != nil)
            .modifier(PageTranslationTask(translator: model.translation))
            .confirmationDialog(
                Text("kept.close_all_title"),
                isPresented: $confirmCloseAll,
                titleVisibility: .visible
            ) {
                Button(role: .destructive) {
                    withAnimation(.spring(duration: 0.3, bounce: 0)) { pages.closeAll() }
                } label: {
                    Text("kept.close_all")
                }
            } message: {
                Text(pages.tabs.contains(where: \.staysOpen) ? "kept.close_all_message_kept_open" : "kept.close_all_message")
            }
            .sheet(item: $sendTabTarget) { target in
                if let provider = SendTabProviders.current() {
                    SendToDeviceSheet(provider: provider, url: target.url, title: target.title) {
                        sendTabTarget = nil
                    }
                }
            }
            .onChange(of: pageSwipe) { _, offset in
                // A quick flick can have let go by the time this runs: where
                // the page is now counts too, or the fog would stay for good.
                if offset < 0, pageSwipe < 0, pages.neighbours.next == nil, !revealingNewPage {
                    revealingNewPage = true
                }
            }
            .onChange(of: pageSwipe) { _, offset in
                if offset == 0 { switchToWaitingTab() }
            }
            .onChange(of: pages.slideTarget) { _, id in
                guard let id else { return }
                slideToNewTab(id)
            }
            .onChange(of: pages.activeID) { _, id in
                guard id != nil else {
                    // The overview stays up empty, like Safari's; its Done goes.
                    // On the spaces drawer the browser never goes: it shows
                    // the overview instead.
                    if !showOverview {
                        if spacesDrawer != nil { fadeOverviewIn() } else { onDismiss() }
                    }
                    return
                }
                activePageChanged()
            }
            .onChange(of: spacesDrawer?.pageRequests) { _, _ in
                cutToActivePage()
            }
            .onDisappear {
                // A link's preview floats over this browser only: it goes with
                // the cover first, so the page it shares data with is closed
                // after it.
                pages.endLinkPeek()
                // The cover can go without the close button, for one with the
                // session. Whatever is still open ends the same way.
                // The link sheet ends its page itself, or hands it on.
                if pages.activeID != nil, linkSheet == nil { pages.endBrowserSession() }
            }
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
                // Measured from the sheet's own bottom, which on an iPad stands
                // above the screen's.
                let overlap = max(0, Self.keyboardOverlap(from: note) - (linkSheet?.bottomGap() ?? 0))
                reportedKeyboardOverlap = overlap
                // While the address field is focused, a frame that reports the
                // keyboard gone is a transient (predictive bar, dictation, a
                // hardware keyboard taking over). Dropping the composer to the
                // dock and springing it back is what made it jump under the
                // finger while typing.
                guard !(isAddressFocused && overlap == 0 && keyboardOverlap > 0) else { return }
                if overlap > 0 || keyboardOverlap > 0 { model.setScrollHidesBar(false) }
                // The keys set off before the browser hears of them. A sheet
                // coming up from below the screen makes up for that, or it
                // would only show from behind them.
                let motion = searchBelowScreen && overlap > 0
                    ? Animation.spring(duration: 0.22, bounce: 0) : Self.keyboardAnimation(from: note)
                withAnimation(motion) {
                    keyboardOverlap = overlap
                    if overlap > 0 { searchBelowScreen = false }
                }
            }
            .animation(
                animateAddressChrome ? .spring(response: 0.35, dampingFraction: 0.85) : nil,
                value: addressEditing
            )
            .animation(barMotion, value: barCollapsed)
            .animation(barMotion, value: model.findBarShown)
            .animation(.spring(response: 0.38, dampingFraction: 0.86), value: model.pinNotice != nil)
            .animation(.spring(response: 0.38, dampingFraction: 0.86), value: model.actionNotice?.id)
            .animation(.spring(response: 0.38, dampingFraction: 0.86), value: inbox.hint)
            .animation(.spring(response: 0.38, dampingFraction: 0.86), value: downloads.tasks.isEmpty)
            .animation(.easeInOut(duration: 0.25), value: model.themeColor)
            .tint(Palette.ink(scheme))
            .onAppear(perform: browserAppeared)
            .onChange(of: model.currentURL) { _, newURL in
                model.currentURLDidChange(newURL, isAddressFocused: isAddressFocused)
            }
            .onChange(of: scheme, initial: true) { _, appearance in
                applyForceDark(deviceIsDark: appearance == .dark)
            }
            .onReceive(NotificationCenter.default.publisher(for: UserDefaults.didChangeNotification)) { _ in
                applyForceDark(deviceIsDark: scheme == .dark)
            }
            .onChange(of: model.failedURL) { _, _ in
                model.pageErrorDidChange(isAddressFocused: isAddressFocused)
            }
            .onChange(of: model.pinNotice) { _, notice in
                // The refusal toast sits above the collapsed bar. An open
                // sheet would cover it, so a notice closes the menu.
                guard notice != nil, model.menuExpanded else { return }
                withAnimation(.spring(response: 0.38, dampingFraction: 0.86)) {
                    model.collapseMenu()
                }
            }
            .onChange(of: model.actionNotice?.id) { _, notice in
                // Same as the refusal toast: an open sheet would cover it.
                guard notice != nil, model.menuExpanded else { return }
                withAnimation(.spring(response: 0.38, dampingFraction: 0.86)) {
                    model.collapseMenu()
                }
            }
            .onChange(of: isAddressFocused) { _, focused in
                if focused {
                    // A sheet that closes hands the keyboard back to the field
                    // it took it from, even when that edit has ended and the
                    // open pages are up. There is nothing to type there.
                    if showOverview, !editingAddress, !startsInSearch {
                        addressEnding = .cancelled
                        isAddressFocused = false
                        return
                    }
                    model.collapseMenu()
                } else {
                    // Resign first. Remove the field and restore the short
                    // label only after that update, so the text write cannot
                    // hit a live editor.
                    DispatchQueue.main.async {
                        guard !isAddressFocused, searchImagePick == nil else { return }
                        // The keys left while the field still had the focus (a
                        // hardware keyboard took over): no frame comes to say so
                        // again, and the bar would stay up for a keyboard that
                        // is gone.
                        if reportedKeyboardOverlap == 0, keyboardOverlap > 0 {
                            withAnimation(.easeOut(duration: 0.22)) { keyboardOverlap = 0 }
                        }
                        let ending = addressEnding
                        addressEnding = nil
                        guard ending != nil else {
                            // The keyboard left without a submit: the edit was
                            // cancelled, and a new page with nothing in it goes.
                            cancelAddressEditing()
                            return
                        }
                        finishAddressEditing()
                    }
                }
            }
        }
    }

    // MARK: - Split view

    private var splitPagesOnStage: (first: OpenPage, second: OpenPage?, split: OpenSplit?)? {
        if let start = startingSplitPage { return (start, nil, nil) }
        guard let tab = activeTab, let split = tab.split, let second = tab.secondary else { return nil }
        return (tab.primary, second, split)
    }

    @ViewBuilder
    private var splitStage: some View {
        if let stage = splitPagesOnStage {
            SplitView(
                pages: pages,
                first: stage.first,
                second: stage.second,
                split: stage.split,
                activeID: pages.activeID,
                controller: splitController,
                reduceMotion: reduceMotion,
                safeTop: safeTop,
                safeBottom: safeBottom,
                morphPane: splitMorphPane,
                morphProgress: splitMorphProgress,
                morphTarget: singlePageVisibleFrame(),
                morphBackground: pageColor(of: model),
                // The pictures lie above the lock's covers: once a half is
                // locked they are gone at once, also in the middle of the leap.
                swapSnapshot: splitStageLocked(stage.first, stage.second)
                    || splitSwapSnapshot?.splitID != stage.split?.id ? nil : splitSwapSnapshot,
                swapSlide: splitSwapSlide,
                flight: splitFlight,
                cardLayout: splitCardLayout,
                onSwapSnapshotAppear: beginSwapSlide,
                pane: { page, side, active, expanding, sideBySide, contentSize, onTouch in
                    splitPaneContent(
                        page, side: side, active: active,
                        expanding: expanding, sideBySide: sideBySide,
                        contentSize: contentSize, onTouch: onTouch
                    )
                },
                picker: {
                    SplitPagePicker(
                        pages: pages,
                        excluding: stage.first.id,
                        scheme: scheme,
                        safeBottom: safeBottom,
                        safeTop: splitPaneTopInset(side: .second),
                        pageAspect: pageCardAspect,
                        safeLeading: 0,
                        safeTrailing: safeRight,
                        splitLayout: splitCardLayout,
                        onPickPage: { completeSplit(with: $0) },
                        onSearch: beginSplitSearch,
                        onCancel: closeSplitPicker,
                        searchDrag: pickerDragTarget
                    )
                },
                onActivate: activateSplitHalf,
                onPullShut: { pullSplitPaneShut($0) },
                onRatioCommit: { ratio in
                    if let split = activeSplit { pages.setSplitRatio(ratio, for: split.id) }
                },
                onClosePicker: closeSplitPicker,
                onPickPage: completeSplit,
                onPickURL: completeSplit,
                onSwap: swapSplit,
                onEqualSize: equalizeSplit,
                onSeparate: separateSplit
            )
        }
    }

    private func splitPaneContent(
        _ page: OpenPage, side: SplitPane, active: Bool, expanding: CGFloat, sideBySide: Bool,
        contentSize: CGSize?, onTouch: @escaping () -> Void
    ) -> some View {
        let paneModel = page.model
        let isActive = pages.activeID == page.id
        let visibleActive = isActive || expanding > 0.001
        let locked = privateLock.isLocked(page: paneModel.privateLockID)
        let baseClearance = splitPageClearance(for: page.id, side: side)
        let fullClearance = singlePageBottomClearance
        let clearance = baseClearance + (fullClearance - baseClearance) * expanding
        let baseTop = splitPaneTopInset(side: side)
        let topInset = baseTop + (safeTop - baseTop) * expanding
        // Sideways the outer pane keeps clear of the sensor housing and home
        // indicator strip, as a normal page does. Growing into the whole page
        // the frame itself takes that strip over, so the inset falls away.
        let baseLeading = sideBySide && side == .first ? safeLeft : 0
        let baseTrailing = sideBySide && side == .second ? safeRight : 0
        let leading = baseLeading * max(0, 1 - expanding)
        let trailing = baseTrailing * max(0, 1 - expanding)
        return ZStack(alignment: .bottom) {
            MiniBrowserRepresentable(
                model: paneModel,
                locked: locked,
                bottomClearance: clearance,
                pullToRefreshAllowed: paneModel.readerArticle == nil && paneModel.pageError == nil,
                previous: nil,
                next: nil,
                slidingColor: nil,
                topOverflow: 0,
                currentTopOverflow: 0,
                cornerRadius: 0,
                topCornerRadius: 0,
                clipsTop: false,
                contentTopInset: topInset,
                topEdgeHidden: pageFloats,
                // The host leaves out the strips the pane's frame includes.
                contentSize: contentSize.map {
                    CGSize(width: max(1, $0.width - leading - trailing), height: $0.height)
                },
                onTouchDown: onTouch
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .padding(.leading, leading)
            .padding(.trailing, trailing)

            if let error = paneModel.pageError {
                BrowserErrorPanel(
                    error: error,
                    host: paneModel.failedURL.map(BrowserInput.displayText(for:)) ?? "",
                    onRetry: { paneModel.retryFailedLoad() },
                    onVisitAnyway: {
                        if error == .httpsUnavailable {
                            paneModel.continueOverHTTP()
                        } else {
                            paneModel.proceedToUntrustedSite()
                        }
                    }
                )
                .padding(.leading, leading)
                .padding(.trailing, trailing)
            } else if let article = paneModel.readerArticle, visibleActive {
                ReaderView(
                    article: article,
                    scheme: scheme,
                    bottomClearance: clearance
                ) {
                    paneModel.closeReader()
                }
                // Its header clears the status bar, as the web page does.
                .safeAreaPadding(.top, topInset)
                .padding(.leading, leading)
                .padding(.trailing, trailing)
                .transition(.opacity)
            }
        }
        .accessibilityLabel(Text(verbatim: page.title))
        // VoiceOver reads nothing of a locked half, its title included; its
        // button is on the cover.
        .accessibilityHidden(locked)
        .overlay {
            ZStack {
                if locked {
                    LockedPageCover(method: privateLock.methodName, showsButton: !pageFloats) {
                        unlockSplitHalf(page)
                    }
                    // The cover lies over the page that would tell of the touch.
                    .contentShape(Rectangle())
                    .simultaneousGesture(TapGesture().onEnded(onTouch))
                }
            }
            .animation(nil, value: locked)
        }
        .background(paneModel.themeColor ?? Palette.background(paneModel.isPrivate ? .dark : scheme))
    }

    /// A page card's proportions: the screen's own page rect, as in the tab
    /// switcher's deck.
    private var pageCardAspect: CGFloat {
        let window = Self.keyWindow
        let size = window?.bounds.size ?? Self.windowSize()
        let top = window?.safeAreaInsets.top ?? safeTop
        let height = max(1, size.height - top)
        return max(0.25, size.width / height)
    }

    /// The page's full visible rect when it is the only one on screen: full
    /// height, clear of the side safe-area strips sideways.
    private func singlePageVisibleFrame(size: CGSize? = nil) -> CGRect {
        let window = Self.keyWindow
        let insets = window?.safeAreaInsets ?? .zero
        let size = size ?? (splitController.size.width > 0 ? splitController.size : Self.windowSize())
        guard size.width > 0, size.height > 0 else { return .zero }
        return CGRect(
            x: insets.left, y: 0,
            width: max(0, size.width - insets.left - insets.right),
            height: size.height
        )
    }

    /// Where the page layer sits when it is one page, for the frame the swap
    /// from a split hands over to.
    private func singlePageHostFrame() -> CGRect {
        let window = Self.keyWindow
        let insets = window?.safeAreaInsets ?? .zero
        let size = window?.bounds.size ?? Self.windowSize()
        guard size.width > 0, size.height > 0 else { return pageFrame }
        return CGRect(
            x: insets.left, y: insets.top,
            width: max(0, size.width - insets.left - insets.right),
            height: max(0, size.height - insets.top)
        )
    }

    /// The bottom clearance the page lays out with when it is one page.
    private var singlePageBottomClearance: CGFloat {
        let singleMinimized = barCollapsed && pages.active != nil && !model.findBarShown && !minimalMode
        let singleHidden = (barCollapsed && !singleMinimized) || (model.findBarShown && !showOverview)
        guard !singleHidden else { return 0 }
        if singleMinimized { return chromeBottomInset + MiniBrowserChromeMetrics.minimizedBarHeight }
        let singleIsOneRow = privateLocked || ((minimalMode || compactMode) && !addressEditing)
        return MiniBrowserChromeMetrics.height(minimal: singleIsOneRow, above: chromeBottomInset)
    }

    /// The status bar's strip a split pane's page keeps clear above its
    /// content: the first pane upright and both panes sideways start at the
    /// top edge of the screen.
    private func splitPaneTopInset(side: SplitPane) -> CGFloat {
        let size = splitController.size.width > 0 ? splitController.size : Self.windowSize()
        let sideBySide = size.width > size.height
        return sideBySide || side == .first ? safeTop : 0
    }

    /// Starts a split from the page menu's Split View row. The page leaves
    /// the full screen by shrinking into the first pane while the picker is
    /// uncovered in the second.
    private func beginSplitSetup() {
        guard let page = pages.active else { return }
        guard pages.activeTab?.isSplit != true, !pages.isSettingUpSplit, splitMorphPane == nil else { return }
        model.collapseMenu()
        splitController.reset(ratio: 0.5)
        splitMorphEpoch += 1
        let epoch = splitMorphEpoch
        splitMorphPane = .first
        splitMorphProgress = 1
        // The page stays exactly where it is while the ordinary chrome tucks
        // away (on its own animation: an animated change here would slide the
        // page by the status bar's strip); the picker then comes in under it
        // as it shrinks into its pane.
        pages.beginSplitSetup(from: page.id)
        DispatchQueue.main.async {
            guard self.splitMorphEpoch == epoch, self.pages.pendingSplitFirstID == page.id,
                  self.splitMorphPane == .first else { return }
            withAnimation(
                self.morphAnimation,
                completionCriteria: .logicallyComplete
            ) {
                self.splitMorphProgress = 0
            } completion: {
                guard self.splitMorphEpoch == epoch, self.splitMorphProgress == 0 else { return }
                self.splitMorphPane = nil
            }
        }
    }

    /// The picker was closed or pulled shut: its page grows back into the
    /// whole screen over it.
    private func closeSplitPicker() {
        guard startingSplitPage != nil else {
            cancelSplitPicker()
            return
        }
        // Already on its way.
        guard splitMorphPane == nil || splitMorphProgress == 0 else { return }
        startExitMorph(remaining: .first) {
            self.pages.cancelSplitSetup()
            self.splitController.reset(ratio: 0.5)
        }
    }

    /// The picker's search field takes the address bar's drags. The stage goes
    /// with the finger, point for point.
    private func pickerDragTarget(width: CGFloat) -> PageBarDragTarget {
        let offersNewPage = pages.neighbours.next == nil && model.pageURL != nil
        return PageBarDragTarget(
            pages: pages, offersNewPage: offersNewPage, barWidth: width, scale: 1,
            swipeOffset: Binding(get: { pageSwipe }, set: { offset in
                pageSwipe = offset
                let reveals = offset < 0 && offersNewPage
                if reveals != revealingNewPage { revealingNewPage = reveals }
            }),
            onSwipeStart: beginSwipe,
            onSwipeEnd: { finishSwipe($0) },
            onPullStart: beginPickerPull,
            onPullChange: updatePagePull,
            onPullEnd: endPickerPull
        )
    }

    /// The page grows whole again while it follows the finger. The picker stays
    /// under it until the finger lets go: it holds the drag.
    private func beginPickerPull() {
        guard isSettingUpSplit, splitMorphPane == nil || splitMorphProgress == 0 else { return }
        beginPagePull(takesPicture: false)
        guard pageFloats else { return }
        splitMorphEpoch += 1
        splitMorphPane = .first
        pullsPicker = true
        pickerPullStart = .now
        withAnimation(morphAnimation) { splitMorphProgress = 1 }
    }

    private func endPickerPull(_ end: PagePullEnd) {
        endPagePull(end)
        // Let go too early, the page goes back beside the picker (`returnPage`).
        guard isSettingUpSplit, showOverview, committingPull || !pageFloats else { return }
        let epoch = splitMorphEpoch
        let rest = 0.34 - Date.now.timeIntervalSince(pickerPullStart)
        Task { @MainActor in
            if rest > 0 { try? await Task.sleep(for: .seconds(rest)) }
            guard epoch == splitMorphEpoch, let page = startingSplitPage else { return }
            pullsPicker = false
            placeWholePage {
                pages.cancelSplitSetup()
                splitController.reset(ratio: 0.5)
            }
            // Its card's picture, once the page has laid itself out whole.
            try? await Task.sleep(for: .milliseconds(250))
            await pages.capture(page)
        }
    }

    private func dropPickerPull() {
        pullsPicker = false
        splitMorphEpoch += 1
        withoutAnimation {
            splitMorphPane = nil
            splitMorphProgress = 0
        }
    }

    private func returnToPicker() {
        guard splitMorphPane == .first else { return }
        pullsPicker = false
        splitMorphEpoch += 1
        let epoch = splitMorphEpoch
        withAnimation(.spring(duration: 0.36, bounce: 0), completionCriteria: .logicallyComplete) {
            splitMorphProgress = 0
        } completion: {
            guard epoch == splitMorphEpoch, splitMorphProgress == 0 else { return }
            splitMorphPane = nil
        }
    }

    private func cancelSplitPicker() {
        splitMorphEpoch += 1
        pages.cancelSplitSetup()
        splitController.reset(ratio: 0.5)
        var placed = Transaction()
        placed.disablesAnimations = true
        withTransaction(placed) {
            splitMorphPane = nil
            splitMorphProgress = 0
        }
    }

    /// Picking an existing open page fills the second pane with it. Picking
    /// a page that is already in another split takes it from there.
    private func completeSplit(with page: OpenPage) {
        guard let first = startingSplitPage, first.id != page.id else {
            cancelSplitPicker()
            return
        }
        if let split = pages.makeSplit(firstID: first.id, secondID: page.id) {
            splitMorphEpoch += 1
            splitMorphPane = nil
            splitMorphProgress = 0
            splitController.reset(ratio: split.ratio)
        } else {
            cancelSplitPicker()
        }
    }

    /// Entering an address in the picker opens it as the second pane's page.
    private func completeSplit(with url: URL) {
        guard let first = startingSplitPage else {
            cancelSplitPicker()
            return
        }
        if let split = pages.makeSplit(firstID: first.id, adding: url) {
            splitMorphEpoch += 1
            splitMorphPane = nil
            splitMorphProgress = 0
            splitController.reset(ratio: split.ratio)
        } else {
            cancelSplitPicker()
        }
    }

    private func activateSplitHalf(_ page: OpenPage) {
        guard pages.activeID != page.id else { return }
        frontBarSlot = 1 - frontBarSlot
        pages.activate(page.id)
        // Also where the page had been scrolled: its bar opens now.
        expandFromPill()
    }

    private func swapSplit() {
        guard let split = activeSplit, splitMorphPane == nil, splitSwapSnapshot == nil else { return }
        splitSwapEpoch += 1
        let epoch = splitSwapEpoch
        let placeSwapped = {
            var placed = Transaction()
            placed.disablesAnimations = true
            withTransaction(placed) { pages.swapSplit(split.id) }
        }
        // A web view's picture would show the page behind a lock, the reader
        // or an error, so those change places without one.
        guard let first = pages.page(split.firstID)?.model, let second = pages.page(split.secondID)?.model,
              showsOnlyItsWebView(first), showsOnlyItsWebView(second)
        else {
            placeSwapped()
            return
        }
        let group = DispatchGroup()
        let box = SplitSwapCaptureBox()
        for (isFirst, model) in [(true, first), (false, second)] {
            guard let webView = model.webView, webView.bounds.width > 0, webView.bounds.height > 0 else { continue }
            group.enter()
            let config = WKSnapshotConfiguration()
            config.rect = webView.bounds
            config.afterScreenUpdates = false
            webView.takeSnapshot(with: config) { image, _ in
                DispatchQueue.main.async {
                    if isFirst { box.first = image } else { box.second = image }
                    group.leave()
                }
            }
        }
        group.notify(queue: .main) { [self] in
            guard splitSwapEpoch == epoch else { return }
            guard box.first != nil || box.second != nil,
                  activeSplit?.id == split.id, splitMorphPane == nil,
                  // Locked while the pictures were taken: swap without them.
                  showsOnlyItsWebView(first), showsOnlyItsWebView(second)
            else {
                placeSwapped()
                return
            }
            // Lay the old pictures over the panes and swap the live pages
            // under them unseen; once they are on screen they take off.
            splitSwapSnapshot = SplitSwapSnapshot(
                splitID: split.id,
                first: swapPicture(of: first, image: box.first),
                second: swapPicture(of: second, image: box.second),
                leaper: split.side(of: pages.activeID ?? "") ?? .first,
                fadesOnly: reduceMotion
            )
            splitSwapSlide = 0
            placeSwapped()
            // A leap that never got to run (locked or left at once) must not
            // keep its pictures, nor hold back the next swap.
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
                guard splitSwapEpoch == epoch, splitSwapSnapshot != nil else { return }
                splitSwapSnapshot = nil
                splitSwapSlide = 0
            }
        }
    }

    private func splitStageLocked(_ first: OpenPage, _ second: OpenPage?) -> Bool {
        privateLock.isLocked(page: first.model.privateLockID)
            || privateLock.isLocked(page: second?.model.privateLockID)
    }

    private func showsOnlyItsWebView(_ page: MiniBrowserModel) -> Bool {
        page.readerArticle == nil && page.pageError == nil
            && !privateLock.isLocked(page: page.privateLockID)
    }

    /// `shift` holds the scroll offset until the page has its new place.
    private func swapPicture(of page: MiniBrowserModel, image: UIImage?) -> SplitSwapPicture {
        let frame = page.webView.map { $0.convert($0.bounds, to: nil) } ?? .zero
        return SplitSwapPicture(
            image: image, color: pageColor(of: page), from: frame, to: frame,
            shift: page.webView?.scrollView.contentOffset.y ?? 0
        )
    }

    /// The swap pictures are on screen where the pages were: start the leap.
    private func beginSwapSlide() {
        guard splitSwapSnapshot != nil else { return }
        let epoch = splitSwapEpoch
        // One frame later, so the resting pictures are on screen before the
        // leap starts and the live pages have their new places.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.016) { [self] in
            guard splitSwapEpoch == epoch, var snapshot = splitSwapSnapshot else { return }
            // The panes have changed places, so each picture's page is now
            // in the other one.
            if let split = activeSplit {
                snapshot.first = landed(snapshot.first, page: pages.page(split.secondID)?.model)
                snapshot.second = landed(snapshot.second, page: pages.page(split.firstID)?.model)
            }
            splitSwapSnapshot = snapshot
            if !snapshot.fadesOnly {
                if let split = activeSplit {
                    picturesSettledPage(split.secondID, leaving: \.first, epoch: epoch)
                    picturesSettledPage(split.firstID, leaving: \.second, epoch: epoch)
                }
                let touchdown = SplitSwapLeap.duration * SplitSwapLeap.landing
                DispatchQueue.main.asyncAfter(deadline: .now() + touchdown) {
                    guard splitSwapEpoch == epoch, splitSwapSnapshot != nil else { return }
                    UIImpactFeedbackGenerator(style: .soft).impactOccurred()
                }
            }
            // Evenly: the leap has its own easing.
            withAnimation(snapshot.fadesOnly ? .easeOut(duration: 0.2) : .linear(duration: SplitSwapLeap.duration)) {
                splitSwapSlide = 1
            } completion: {
                guard self.splitSwapEpoch == epoch else { return }
                self.splitSwapSnapshot = nil
                self.splitSwapSlide = 0
            }
        }
    }

    /// Pictures a page in its new pane while its old picture is in the air.
    private func picturesSettledPage(
        _ id: String, leaving picture: WritableKeyPath<SplitSwapSnapshot, SplitSwapPicture>, epoch: Int
    ) {
        guard let webView = pages.page(id)?.model.webView,
              webView.bounds.width > 0, webView.bounds.height > 0 else { return }
        let config = WKSnapshotConfiguration()
        config.rect = webView.bounds
        webView.takeSnapshot(with: config) { image, _ in
            DispatchQueue.main.async {
                guard let image, splitSwapEpoch == epoch, splitSwapSnapshot != nil else { return }
                withAnimation(.easeOut(duration: 0.08)) {
                    splitSwapSnapshot?[keyPath: picture].settled = image
                }
            }
        }
    }

    /// The picture with the place its live page has after the swap.
    private func landed(_ picture: SplitSwapPicture, page: MiniBrowserModel?) -> SplitSwapPicture {
        var picture = picture
        guard let webView = page?.webView else {
            picture.shift = 0
            return picture
        }
        picture.to = webView.convert(webView.bounds, to: nil)
        picture.shift -= webView.scrollView.contentOffset.y
        return picture
    }

    private func equalizeSplit() {
        guard let split = activeSplit, splitMorphPane == nil else { return }
        let epoch = splitController.freezeContent(at: 0.5)
        withAnimation(reduceMotion ? .easeOut(duration: 0.15) : .spring(response: 0.3, dampingFraction: 0.82)) {
            splitController.ratio = 0.5
        } completion: {
            splitController.endContentFreeze(epoch)
        }
        pages.setSplitRatio(0.5, for: split.id)
    }

    /// A pane was pulled shut with the handle. The other one grows into the
    /// whole screen over it; the split ends once it fills it.
    private func pullSplitPaneShut(_ page: OpenPage, closes: Bool = SplitStyle.pullShutCloses) {
        guard let split = activeSplit, let squeezed = split.side(of: page.id),
              splitMorphPane == nil else {
            splitController.finishClosing()
            return
        }
        let remaining: SplitPane = squeezed == .first ? .second : .first
        // The bar left the squeezed pane; it comes back on the growing one.
        if pages.activeID == page.id {
            withAnimation(.easeOut(duration: 0.2)) {
                frontBarSlot = 1 - frontBarSlot
                pages.activate(split.pageID(remaining))
            }
        }
        startExitMorph(remaining: remaining) {
            if closes {
                _ = self.pages.closeSplitPane(page.id)
            } else {
                self.pages.separateSplit(split.id)
            }
            self.splitController.finishClosing()
        }
    }

    private func separateSplit() {
        guard let split = activeSplit, let id = pages.activeID, splitMorphPane == nil else {
            splitController.finishClosing()
            return
        }
        let side: SplitPane = split.firstID == id ? .first : .second
        startExitMorph(remaining: side) {
            self.pages.separateSplit(split.id)
            self.splitController.finishClosing()
        }
    }

    /// A half that goes to the background has only ever been pictured at its
    /// half's size, which its card would show cropped and far too large. It is
    /// laid out as a whole page once, behind the browser, for a new picture.
    private func pictureSeparatedPage(_ id: String) {
        Task { @MainActor in
            // The split's own host lets go of the page first.
            try? await Task.sleep(for: .milliseconds(50))
            guard let page = pages.page(id), !page.model.isPrivate, pages.activeID != id,
                  pages.split(containing: id) == nil,
                  let webView = page.model.webView, webView.window == nil,
                  let window = Self.keyWindow else { return }
            let frame = singlePageHostFrame()
            let host = PageHostView(frame: frame)
            host.isUserInteractionEnabled = false
            host.accessibilityElementsHidden = true
            window.insertSubview(host, at: 0)
            host.show(current: webView, previous: nil, next: nil, slidingColor: nil, topOverflow: frame.minY)
            // The page lays itself out for its new size.
            try? await Task.sleep(for: .milliseconds(200))
            // Opened meanwhile, it has moved to the browser's own host.
            if webView.superview === host {
                await pages.capture(page)
                if webView.superview === host { webView.removeFromSuperview() }
            }
            host.removeFromSuperview()
        }
    }

    private var morphAnimation: Animation {
        reduceMotion ? .easeOut(duration: 0.16) : .easeInOut(duration: 0.32)
    }

    /// Grows one pane of the split into the whole page and then swaps to the
    /// ordinary page stage at exactly the same geometry. The store changes
    /// only once the animation has arrived, so nothing jumps.
    private func startExitMorph(remaining side: SplitPane, then finish: @escaping () -> Void) {
        splitMorphEpoch += 1
        let epoch = splitMorphEpoch
        splitMorphPane = side
        splitMorphProgress = 0
        withAnimation(morphAnimation, completionCriteria: .logicallyComplete) {
            splitMorphProgress = 1
        } completion: {
            guard self.splitMorphEpoch == epoch, self.splitMorphProgress == 1 else { return }
            self.placeWholePage(finish)
        }
    }

    private func placeWholePage(_ finish: () -> Void) {
        let hostFrame = singlePageHostFrame()
        var placed = Transaction()
        placed.disablesAnimations = true
        withTransaction(placed) {
            pageFrame = hostFrame
            paneWidth = hostFrame.width
            // The page stage swaps unseen at the same geometry. Never
            // animated: the browser stops running under the status bar
            // here, and the whole page would slide down by that strip.
            // The bar has taken its ordinary shape during the morph.
            finish()
            splitMorphPane = nil
            splitMorphProgress = 0
        }
    }

    /// A split sliding in while the bar is swiped, and any tab beside a split:
    /// the whole tab as it will stand there, the split's two halves included.
    /// Between two ordinary pages the page's own host does this.
    @ViewBuilder
    private var splitSwipePreviews: some View {
        let around = pages.neighbourTabs
        let fromSplit = splitShowing
        let span = max(paneWidth, 1) + PageHostView.pageGap
        if let previous = around.previous, fromSplit || previous.isSplit {
            splitSwipePreview(previous).offset(x: pageSwipe - span)
        }
        if let next = around.next, fromSplit || next.isSplit {
            splitSwipePreview(next).offset(x: pageSwipe + span)
        }
    }

    /// The tab a swipe from or to a split just brought in. Its web views move
    /// into new hosts and paint nothing for a frame or two: the picture that
    /// slid in stays over them until they do.
    @State private var arrivedSplitSwipe: OpenTab?
    /// When the page began to grow whole for a pull from the split picker.
    @State private var pickerPullStart = Date.distantPast
    /// The page grows, or has grown, whole for such a pull.
    @State private var pullsPicker = false

    private func holdSplitSwipePicture(of pageID: String) {
        guard let tab = pages.tab(containing: pageID), splitShowing || tab.isSplit,
              tab.pages.allSatisfy({ $0.shot != nil || $0.model.isPrivate }) else { return }
        arrivedSplitSwipe = tab
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(180))
            guard arrivedSplitSwipe?.id == tab.id else { return }
            withAnimation(.easeOut(duration: 0.12)) { arrivedSplitSwipe = nil }
        }
    }

    private func splitSwipePreview(_ tab: OpenTab) -> some View {
        let page = splitCardLayout.page
        return Group {
            if tab.isSplit, let split = tab.split {
                SplitCardContent(
                    tab: tab, store: pages, split: split, layout: splitCardLayout,
                    corner: DisplayCorners.radius, expansion: 1
                )
            } else if tab.primary.model.isPrivate {
                PrivatePageCover()
            } else {
                OpenPageShot(page: tab.primary, store: pages)
                    .background {
                        // Its color reaches up into the status bar's strip.
                        pageColor(of: tab.primary.model).padding(.top, -safeTop)
                    }
            }
        }
        .frame(width: page.width, height: page.height)
        // The page's own place, whether the stage starts at the screen's top
        // (beside a split) or under the status bar.
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .allowsHitTesting(false)
    }

    // MARK: - Overview

    private var overview: some View {
        OpenPagesOverview(
            pages: pages,
            spaces: allSpaces,
            saveKind: allowsNormalTabs ? model.saveKind : .pinned,
            groupID: $overviewGroupID,
            selection: switcherSelection,
            hiddenCardID: hiddenCardID,
            expandingCardID: expandingCardID,
            expansion: cardExpansion,
            gridFrames: gridFrames,
            excludedCardID: overviewHoldsCards && pages.activeID != overviewHeldPageID
                ? pages.activeID.flatMap { pages.tabID(for: $0) }
                : nil,
            contentOpacity: overviewHoldsCards ? overviewContentFade : 1,
            reveal: overviewReveal,
            aheadReveal: aheadReveal,
            topInset: overviewTopInset,
            splitLayout: splitCardLayout,
            bottomClearance: MiniBrowserChromeMetrics.overviewDockHeight + MiniBrowserChromeMetrics.overviewDockLift
                + chromeBottomPadding + 10,
            onOpenSettings: onOpenSettings,
            canSendToDevice: canSave,
            onSendToDevice: { url, title in sendTabTarget = SendTabTarget(url: url, title: title) },
            onOpen: closeOverview(to:)
        )
    }

    /// The flying page's outline: its bottom corners round with the card, its
    /// top ones only as it nears the card's size, as the web view clips them.
    private var floatingPageShape: FloatingPageOutline {
        FloatingPageOutline(top: pageTopCorner, bottom: pagePose.corner, cut: pagePose.cut)
    }

    /// The same shadow the card has, there from the moment the page leaves
    /// the screen's edges. Sized up by what the page's scale will take off.
    @ViewBuilder
    private var floatingPageShadow: some View {
        // A split draws its own, around the shape it has in flight.
        if pageFloats, activeSplit == nil {
            // In the page's own color: a new page has nothing painted yet.
            floatingPageShape
                .fill(sheetBackground)
                .shadow(color: .black.opacity(0.26), radius: 20, x: -4.4, y: 0)
                .opacity(Double(overviewReveal))
                // The picker's stage runs under the status bar, the page not.
                .padding(.top, isSettingUpSplit ? safeTop : 0)
        }
    }

    /// How far the page brings its color up into the status bar. A card is
    /// the page alone: once the page flies, the strip stays where it is, in
    /// the color behind everything, and the deck's backdrop covers it.
    private var pageStrip: CGFloat {
        pageFloats ? 0 : topStrip
    }

    /// The flying page's top corners: square while it still meets the
    /// strip, its card's own curve once it has shrunk into the card. Read
    /// from the page's own scale, so it follows every flight.
    private var pageTopCorner: CGFloat {
        guard pageFloats, let card = cardPose(), card.scale < 1 else { return 0 }
        let share = (1 - pagePose.scale) / (1 - card.scale)
        return pagePose.corner * min(1, max(0, share))
    }

    private var screenSize: CGSize {
        CGSize(width: pageFrame.width, height: pageFrame.maxY)
    }

    /// The reader, an error panel and the address editor own the page's
    /// gestures, so a pull there is not a reload. The find bar is handled by
    /// the web view itself.
    private var pullToRefreshAllowed: Bool {
        // Pulled down, the link sheet closes.
        linkSheet == nil && !addressEditing && model.readerArticle == nil && model.pageError == nil
    }

    /// The page stops at the bar: the plate is opaque, so there is nothing to
    /// paint under it and no viewport inset to reserve.
    /// What a new private page shows until something loads in it.
    private var incognitoNote: some View {
        VStack(spacing: 12) {
            Image("incognito")
                .resizable()
                .scaledToFit()
                .frame(width: 48, height: 38)
            Text("browser.incognito.note")
                .zenFont(19, weight: .semibold, design: .rounded)
        }
        .foregroundStyle(.secondary)
        .environment(\.colorScheme, .dark)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding(.bottom, 160)
        .allowsHitTesting(false)
        .transition(.opacity)
    }

    private var webPane: some View {
        let neighbours = pages.neighbours
        let around = pages.neighbourTabs
        return MiniBrowserRepresentable(
            model: model,
            locked: privateLocked,
            bottomClearance: pageBottomClearance,
            pullToRefreshAllowed: pullToRefreshAllowed,
            // A split beside this page comes in whole (`splitSwipePreviews`).
            previous: peeking && around.previous?.isSplit != true ? neighbours.previous.map(peek) : nil,
            next: peeking && around.next?.isSplit != true ? neighbours.next.map(peek) : nil,
            // A new tab has no page to paint: its web view stays clear, so the
            // fog behind it flies in instead of a white sheet.
            slidingColor: (peeking || pageFloats) && !showsEmptyPage ? UIColor(sheetBackground) : nil,
            topOverflow: topStrip,
            currentTopOverflow: pageStrip,
            cornerRadius: revealingNewPage ? DisplayCorners.radius : pagePose.corner,
            // Beside a new page the one before is a sheet of its own on the fog.
            previousCornerRadius: showsEmptyPage ? DisplayCorners.radius : 0,
            topCornerRadius: pageTopCorner,
            clipsTop: pageFloats,
            returnSwipe: ReturnSwipe(
                isAvailable: { returnSwipeOpener != nil },
                onStart: beginReturnSwipe,
                onMove: { if returningPageID != nil { pageSwipe = $0 } },
                onEnd: finishReturnSwipe
            )
        )
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    /// Height the page has to keep clear at the bottom. Exactly the floating
    /// chrome while it is up, zero once it tucks away, computed from the same
    /// metrics the chrome draws with. The page stays full-bleed behind the
    /// glass; only its layout viewport ends above the bar, so cookie banners
    /// and sticky CTAs lay out in the visible strip instead of under it.
    private var pageBottomClearance: CGFloat {
        // Nothing to keep clear of while the chrome is away, the find bar's
        // turn included.
        guard !chromeHidden else { return 0 }
        if barMinimized { return chromeBottomInset + MiniBrowserChromeMetrics.minimizedBarHeight }
        return MiniBrowserChromeMetrics.height(minimal: chromeIsOneRow, above: chromeBottomInset)
    }

    /// What waits past the last page: the fog a new tab shows, already in
    /// place over the whole screen. The page slides off it, so nothing changes
    /// colour once the tab is there.
    private var newPagePeek: some View {
        NebelwaldBackground()
            .ignoresSafeArea()
            .allowsHitTesting(false)
    }

    private func peek(_ page: OpenPage) -> PeekingPage {
        // A locked private page beside this one shows nothing of its site
        // while it slides in: only its dark surface, until it is unlocked.
        if privateLock.isLocked(page: page.model.privateLockID) {
            return PeekingPage(webView: nil, shot: nil, color: UIColor(Palette.background(.dark)))
        }
        return PeekingPage(webView: page.model.webView, shot: page.shot, color: UIColor(pageColor(of: page.model)))
    }

    private static func windowSafeBottom() -> CGFloat {
        keyWindow?.safeAreaInsets.bottom ?? 0
    }

    private static func windowSafeTop() -> CGFloat {
        keyWindow?.safeAreaInsets.top ?? 0
    }

    private static func windowSafeLeft() -> CGFloat {
        keyWindow?.safeAreaInsets.left ?? 0
    }

    private static func windowSafeRight() -> CGFloat {
        keyWindow?.safeAreaInsets.right ?? 0
    }

    private static func windowSize() -> CGSize {
        keyWindow?.bounds.size ?? .zero
    }

    private static var keyWindow: UIWindow? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)
    }

    private static func windowWidth() -> CGFloat {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .bounds.width ?? 0
    }

    private static func keyboardOverlap(from note: Notification) -> CGFloat {
        guard let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else {
            return 0
        }
        let screenHeight = (note.object as? UIScreen)?.bounds.height
            ?? UIApplication.shared.connectedScenes
                .compactMap { $0 as? UIWindowScene }
                .flatMap(\.windows)
                .first(where: \.isKeyWindow)?
                .bounds.height
            ?? 0
        guard screenHeight > 0 else { return 0 }
        return max(0, screenHeight - frame.minY)
    }

    private static func keyboardAnimation(from note: Notification) -> Animation {
        let duration = note.userInfo?[UIResponder.keyboardAnimationDurationUserInfoKey] as? Double ?? 0.25
        let raw = note.userInfo?[UIResponder.keyboardAnimationCurveUserInfoKey] as? Int
            ?? UIView.AnimationCurve.easeInOut.rawValue
        switch UIView.AnimationCurve(rawValue: raw) {
        case .linear:
            return .linear(duration: duration)
        case .easeIn:
            return .easeIn(duration: duration)
        case .easeOut:
            return .easeOut(duration: duration)
        case .easeInOut:
            return .easeInOut(duration: duration)
        default:
            // The keyboard's own curve has no public name: it is this spring,
            // which sets off fast. Eased in, the field lagged behind the keys.
            return .interpolatingSpring(mass: 3, stiffness: 1000, damping: 500)
        }
    }

}

private extension MiniBrowserView {
    /// Closes the browser. What happens to each page is the store's call; the
    /// picture for the list is taken before the page goes away.
    private func leaveBrowser() {
        if let linkSheet {
            linkSheet.onClose()
            return
        }
        guard !leaving else { return }
        if spacesDrawer != nil {
            // On the spaces drawer the browser stays: the page goes, and the
            // open pages' overview takes its place.
            guard let page = pages.active else { return }
            fadeOverviewIn()
            pages.close(page.id)
            return
        }
        leaving = true
        Task { @MainActor in
            if let page = pages.active { await pages.capture(page) }
            // The session ends once the cover is gone: while it slides away
            // it keeps showing the page, not an empty browser.
            onDismiss()
        }
    }

    /// Another page came on screen: the chrome starts over for it, in one
    /// step. A new page goes straight into the address field, the same way a
    /// tap on the bar does: the bar opens up while the keyboard comes.
    private func activePageChanged() {
        // No cancel: a page change is not the user dismissing the address, and
        // the page being left keeps its own ending.
        addressEnding = .cancelled
        if isAddressFocused { isAddressFocused = false }
        keyboardOverlap = 0
        guard model.opensWithSearch else {
            holdChromeAnimation()
            searchesForSplit = false
            editingAddress = false
            startsInSearch = false
            searchBelowScreen = false
            model.restoreAddressDisplay()
            return
        }
        guard !privateLocked else { return }
        startNewPageSearch()
    }

    private func startNewPageSearch() {
        addressEnding = nil
        startsInSearch = true
        editingAddress = true
        guard !holdsKeyboard else {
            // The keyboard is late: the sheet does not wait for it.
            raiseSearchSheet(after: .milliseconds(16))
            return
        }
        DispatchQueue.main.async { isAddressFocused = true }
        // With a hardware keyboard none comes up to bring the sheet along.
        raiseSearchSheet(after: .milliseconds(450))
    }

    private func raiseSearchSheet(after delay: Duration) {
        searchBelowScreen = !reduceMotion
        Task { @MainActor in
            try? await Task.sleep(for: delay)
            // A search already going back down is not raised again.
            guard searchBelowScreen, !searchLeaves else { return }
            withAnimation(.spring(duration: 0.35, bounce: 0)) { searchBelowScreen = false }
        }
    }

    /// Holds the keyboard back while a new page comes in, if it has yet to
    /// load. Later ones come up together with the page.
    private func holdKeyboardUntilLoaded() {
        guard !NativeAddressField.hasEdited else { return }
        holdsKeyboard = true
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(350))
            holdsKeyboard = false
            // Cancelled or left in the meantime: nothing to type there.
            guard startsInSearch, !isAddressFocused else { return }
            isAddressFocused = true
        }
    }

    /// "Force dark mode", its schedule and the device's own appearance: every
    /// open page hears it at once, without a reload.
    private func applyForceDark(deviceIsDark: Bool) {
        for page in pages.pages {
            page.model.applyForceDark(deviceIsDark: deviceIsDark)
        }
    }

    /// The chrome's springs belong to the user editing the address, not to a
    /// page change: they would run the bar through a morph mid-switch.
    private func holdChromeAnimation() {
        animateAddressChrome = false
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(450))
            animateAddressChrome = true
        }
    }

    /// How far up the finger has to go for the page to reach its card's size.
    private var pullTravel: CGFloat { max(screenSize.height * 0.32, 1) }

    /// Where the overview comes up for a page: on the level the reader left it
    /// at. The page's own group before it was ever up, and once the page has no
    /// card on that level: taken out of the group, say, or the group is gone.
    private func overviewLevel(for tab: OpenTab?) -> String? {
        guard let tab else { return overviewGroupID.flatMap(pages.tabGroup)?.id }
        guard overviewSeen, pages.cards(in: overviewGroupID).contains(where: { $0.contains(tab.primary.id) })
        else { return tab.groupID }
        return overviewGroupID
    }

    /// The group the reader is in: the one the overview shows, or the one of
    /// the page on screen.
    private var openGroupID: String? { showOverview ? overviewGroupID : activeTab?.groupID }

    /// The card a tab lands on: its group's at the overview's top level.
    private func cardID(of tab: OpenTab) -> String {
        overviewGroupID == nil ? tab.groupID.flatMap(pages.tabGroup)?.id ?? tab.id : tab.id
    }

    /// The tab's place in the deck: the front, unless it was just swiped to.
    private var activeDeckIndex: Int {
        let ordered = pages.cards(in: overviewGroupID)
        guard let index = ordered.firstIndex(where: { $0.contains(pages.activeID) }) else {
            return max(0, ordered.count - 1)
        }
        return index
    }

    /// The part of the page layer's width a card is a picture of, and the width
    /// the deck lays out in. A split also covers the strips at the side.
    private var cardSpan: (minX: CGFloat, width: CGFloat) {
        guard activeSplit != nil else { return (0, screenSize.width) }
        let page = splitCardLayout.page
        return (page.minX, page.width)
    }

    /// The page layer scales around its own middle, which is not the middle
    /// of what the card shows when only one side has a strip.
    private func cardPoseX(midX: CGFloat, scale: CGFloat) -> CGFloat {
        let middle = screenSize.width / 2
        let shown = cardSpan.minX + cardSpan.width / 2
        return cardSpan.minX + midX - middle - (shown - middle) * scale
    }

    /// Where the page has to be to lie exactly on its card.
    private func cardPose() -> PageCardPose? {
        guard screenSize.width > 0, screenSize.height > 0 else { return nil }
        if TabLayout.stored(in: AppServices.preferences) == .grid { return gridCardPose() }
        let deck = PageDeckGeometry(
            screen: CGSize(width: cardSpan.width, height: screenSize.height),
            count: CGFloat(pages.cards(in: overviewGroupID).count),
            topInset: overviewTopInset
        )
        let place = CGFloat(activeDeckIndex)
        let card = deck.frame(index: place, focus: place)
        let scale = card.width / cardSpan.width
        return PageCardPose(
            x: cardPoseX(midX: card.midX, scale: scale),
            y: card.maxY - screenSize.height,
            scale: scale,
            corner: PageDeckGeometry.cornerRadius / scale,
            lift: 1
        )
    }

    /// Where the page has to be to lie exactly on its grid cell: the cell's
    /// width, its top edge, and only as much of the page as the cell shows.
    /// Nil until the grid has laid the cell out.
    private func gridCardPose() -> PageCardPose? {
        guard let tab = activeTab,
              let cell = gridFrames.frames[cardID(of: tab)], cell.width > 1 else { return nil }
        let pageHeight = max(1, screenSize.height - overviewTopInset)
        let scale = cell.width / cardSpan.width
        return PageCardPose(
            x: cardPoseX(midX: cell.midX, scale: scale),
            y: cell.minY + pageHeight * scale - screenSize.height,
            scale: scale,
            corner: OpenPagesOverview.gridCorner / scale,
            cut: max(0, pageHeight - cell.height / scale),
            lift: 1
        )
    }

    /// The finger took hold of the page: the deck goes in behind it right
    /// away, and the page's picture is taken while it is still the whole page.
    /// The menu sheet's address bar starts it with the menu still up: the
    /// sheet only goes once the pull is let go on its way to the pages, and
    /// stays if the page comes back.
    private func beginPagePull(keepsMenu: Bool = false, takesPicture: Bool = true) {
        guard let page = pages.active, let tab = activeTab, !committingPull else { return }
        transitionEpoch += 1
        arrivedSplitSwipe = nil
        // A page can pass its lifetime while the browser stays on screen: the
        // list about to come up must not hold one that has. Before the deck's
        // order and size are read below.
        pages.closeExpired()
        overviewGroupID = overviewLevel(for: tab)
        aheadReveal = activeDeckIndex < pages.cards(in: overviewGroupID).count - 1 ? 0 : 1
        // A new tab's fog lies in the page's layer, which flies over the deck:
        // left there, it would hide the other cards until the page has landed.
        revealingNewPage = false
        pullPassedPoint = false
        // A card may still be growing into this page, and that deck has its
        // focus and order from before. A page coming back keeps its deck.
        if !pageFloats {
            deckGeneration += 1
            // The new grid lays its cells out afresh; the old places are stale.
            gridFrames.frames = [:]
        }
        expandingCardID = nil
        cardExpansion = 0
        overviewHoldsCards = false
        if !keepsMenu {
            withAnimation(.spring(response: 0.38, dampingFraction: 0.86)) { model.collapseMenu() }
        }
        hiddenCardID = cardID(of: tab)
        // Round from the first point on: the display's own curve, so nothing
        // changes where the page meets the screen's edge.
        if let card = cardPose() { pagePose.corner = card.corner }
        pageFloats = true
        // A card's cover cut short on its way out is this flight's now.
        privateCoverHolds = false
        if coversPrivatePage {
            withAnimation(.easeOut(duration: 0.22)) { privateCoverFade = 1 }
        }
        showOverview = true
        // The overview's controls are there from the first point on, where
        // they will stay: the deck's buttons, not part of the page in flight.
        withAnimation(.easeOut(duration: 0.18)) { overviewControls = true }
        guard takesPicture else { return }
        Task { @MainActor in
            for member in tab.pages { await pages.capture(member) }
        }
    }

    /// The page shrinks under the finger, like an app pulled up from the home
    /// bar: bottom edge with the finger, the deck coming in around it.
    private func updatePagePull(_ translation: CGSize) {
        guard pageFloats, !committingPull, let card = cardPose() else { return }
        let progress = min(1, max(0, -translation.height / pullTravel))
        let eased = 1 - pow(1 - progress, 1.7)
        let scale = 1 - (1 - card.scale) * eased
        // The whole page under the finger, bottom edge with it, the way it
        // goes into the app switcher: a grid cell's cut, taken from the
        // bottom while the finger goes up, pulled the page down against it.
        // The landing cuts it to the cell (see `landOnCard`).
        pagePose = PageCardPose(
            x: translation.width * 0.6,
            y: min(0, translation.height),
            scale: scale,
            corner: card.corner,
            lift: eased
        )
        let appearing = min(1, max(0, (progress - 0.03) / 0.52))
        overviewReveal = appearing * appearing * (3 - 2 * appearing)
        let passed = progress > Self.pullCommitPoint
        if passed != pullPassedPoint {
            pullPassedPoint = passed
            if passed { AppServices.haptics.selectionChanged() }
        }
    }

    private static let pullCommitPoint: CGFloat = 0.16

    /// A pull past the point, or a throw upwards, goes on to the deck. A pull
    /// back down, or too short a one, gives the page back.
    private func endPagePull(_ end: PagePullEnd, closesMenu: Bool = false) {
        guard pageFloats, !committingPull else { return }
        let progress = -end.translation.height / pullTravel
        let opens = !end.cancelled && end.velocity < 250
            && (progress > Self.pullCommitPoint || end.velocity < -350)
        if opens {
            // The menu's sheet is already out of sight; it goes without a move.
            if closesMenu { model.collapseMenu() }
            landOnCard(velocity: end.velocity)
        } else {
            returnPage()
        }
    }

    /// The page lands on its card at the finger's speed. The card takes over
    /// once it is there, and the dock changes its controls while the page flies.
    /// The dock's button has no finger to follow, so it takes a shorter way.
    private func landOnCard(velocity: CGFloat, duration: Double = 0.42) {
        guard let card = cardPose() else {
            settleFloatingPage()
            fadeOverviewIn()
            return
        }
        transitionEpoch += 1
        let epoch = transitionEpoch
        committingPull = true
        let distance = card.y - pagePose.y
        let speed = distance == 0 ? 0 : min(10, max(-10, velocity / distance))
        withAnimation(.interpolatingSpring(duration: duration, bounce: 0, initialVelocity: speed)) {
            pagePose = card
            overviewReveal = 1
        } completion: {
            guard epoch == transitionEpoch else { return }
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                hiddenCardID = nil
                pageFloats = false
                pagePose = .identity
                committingPull = false
            }
            withAnimation(.spring(duration: 0.32, bounce: 0)) { aheadReveal = 1 }
        }
        // The controls are already the overview's (see `beginPagePull`).
        overviewControls = true
    }

    /// The page at once where a landing would leave it, under its card.
    private func settleFloatingPage() {
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            hiddenCardID = nil
            pageFloats = false
            pagePose = .identity
            committingPull = false
            chromeFade = 1
            overviewReveal = 1
            aheadReveal = 1
        }
    }

    private func returnPage() {
        transitionEpoch += 1
        let epoch = transitionEpoch
        committingPull = false
        if isSettingUpSplit { returnToPicker() }
        withAnimation(.easeOut(duration: 0.18)) { overviewControls = false }
        withAnimation(.spring(duration: 0.36, bounce: 0)) {
            pagePose = PageCardPose(x: 0, y: 0, scale: 1, corner: pagePose.corner)
            overviewReveal = 0
            chromeFade = 1
            privateCoverFade = 0
        } completion: {
            guard epoch == transitionEpoch else { return }
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                pagePose = .identity
                showOverview = false
                pageFloats = false
                hiddenCardID = nil
                aheadReveal = 1
            }
        }
    }

    /// The dock's button takes the same way the finger does.
    private func openOverview() {
        guard !reduceMotion, pages.active != nil else {
            withAnimation(.spring(response: 0.38, dampingFraction: 0.86)) { model.collapseMenu() }
            fadeOverviewIn()
            return
        }
        beginPagePull()
        let epoch = transitionEpoch
        Task { @MainActor in
            // The deck has to be on screen for its way in to animate, and the
            // grid has to have laid out the cell the page lands on.
            try? await Task.sleep(for: .milliseconds(30))
            for _ in 0..<15 where cardPose() == nil {
                try? await Task.sleep(for: .milliseconds(16))
            }
            guard epoch == transitionEpoch, pageFloats else { return }
            landOnCard(velocity: 0, duration: 0.32)
        }
    }

    /// A page opened from the spaces. The drawer covers the browser while it
    /// closes, so the overview goes in a cut, without its way out.
    private func cutToActivePage() {
        guard showOverview else { return }
        transitionEpoch += 1
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            showOverview = false
            overviewControls = false
            overviewReveal = 0
            overviewHoldsCards = false
            expandingCardID = nil
            cardExpansion = 0
            pageFloats = false
            // Cut off while the page was landing: left set, the tab button would
            // never open the overview again.
            committingPull = false
            pagePose = .identity
            hiddenCardID = nil
            aheadReveal = 1
            // The overview's cover over a private page goes with it: left
            // behind, it would hide the next private page for good.
            privateCoverHolds = false
            privateCoverFade = 0
        }
        activePageChanged()
    }

    private func fadeOverviewIn() {
        // Same as the finger's way in: what ran out of time goes first.
        pages.closeExpired()
        // A fade-out still running must not hide the deck coming back.
        transitionEpoch += 1
        overviewHoldsCards = false
        if !showOverview { overviewGroupID = overviewLevel(for: activeTab) }
        // The lock's own cover goes with the page in front: the plain one is
        // there whole in its place, or a locked page would show in the fade.
        if privateLocked, !showOverview {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) { privateCoverFade = 1 }
        }
        showOverview = true
        overviewControls = true
        // With no flight, a private page is covered as the deck fades in
        // over it, so the site never shows through.
        if coversPrivatePage { privateCoverHolds = true }
        withAnimation(.easeOut(duration: 0.2)) {
            overviewReveal = 1
            if coversPrivatePage { privateCoverFade = 1 }
        }
    }

    private func fadeOverviewOut() {
        transitionEpoch += 1
        let epoch = transitionEpoch
        overviewControls = false
        // The page coming back: covered under the deck, uncovered with it.
        if coversPrivatePage {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                privateCoverHolds = true
                privateCoverFade = 1
            }
        }
        withAnimation(.easeOut(duration: 0.2)) {
            overviewReveal = 0
            privateCoverFade = 0
        } completion: {
            guard epoch == transitionEpoch else { return }
            showOverview = false
            privateCoverHolds = false
        }
    }

    /// The tapped card grows to the whole screen inside the deck, so the
    /// cards lying on it run off over it instead of it jumping in front of them.
    /// In the grid it grows out of its cell while the other cells fade. The
    /// live page takes over under the finished card.
    private func closeOverview(to tab: OpenTab) {
        guard expandingCardID == nil else { return }
        let page = pages.representative(of: tab)
        // A page can come back from elsewhere, the history say, while the
        // overview shows another level: it has no card to grow out of there.
        let hasCard = pages.cards(in: overviewGroupID).contains { $0.id == tab.id }
        if pageFloats {
            // Tapped while the page was still landing.
            if tab.contains(pages.activeID) {
                returnPage()
                return
            }
            settleFloatingPage()
        }
        let asleepPages = tab.pages.filter { $0.model.webView == nil }
            .map { (page: $0, paintsBefore: $0.model.paintCount) }
        // Chosen here, it is the current tab at once. The deck's order still
        // holds for a moment, so going straight back to the deck — or swiping
        // from the page — finds the tab where it was, not already at the front.
        pages.beginSwitching()
        pages.activate(page.id)
        pages.finishSwitching(after: .seconds(1.5))
        guard !reduceMotion, hasCard else {
            fadeOverviewOut()
            return
        }
        transitionEpoch += 1
        let epoch = transitionEpoch
        overviewControls = false
        if tab.pages.contains(where: \.model.isPrivate) {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                privateCoverHolds = true
                privateCoverFade = 1
            }
        }
        let grow = {
            withAnimation(PageDeckGeometry.openMotion) {
                expandingCardID = tab.id
                cardExpansion = 1
                overviewReveal = 0
            } completion: {
                guard epoch == transitionEpoch else { return }
                Task { @MainActor in
                    // A split's halves load side by side, and are waited for so.
                    await withTaskGroup(of: Void.self) { group in
                        for member in asleepPages {
                            group.addTask { @MainActor in
                                await waitForFirstPaint(of: member.page, paintsBefore: member.paintsBefore)
                            }
                        }
                    }
                    guard epoch == transitionEpoch else { return }
                    // A cut, not a fade: the card shows this very page, and the
                    // two blended into each other dimmed for a few frames.
                    var transaction = Transaction()
                    transaction.disablesAnimations = true
                    withTransaction(transaction) {
                        showOverview = false
                        expandingCardID = nil
                        cardExpansion = 0
                    }
                    // The card's cover is the page's now, and fades into the site.
                    if privateCoverHolds { releasePrivateCover() }
                }
            }
        }
        guard TabLayout.stored(in: AppServices.preferences) == .grid else {
            grow()
            return
        }
        // The grid's growing card is a view of its own, there only while it
        // grows: it goes on screen in its cell first and grows from there on
        // the next turn. Put in and grown in one update, it would only fade in
        // where it ends.
        var placed = Transaction()
        placed.disablesAnimations = true
        withTransaction(placed) {
            expandingCardID = tab.id
            cardExpansion = 0
        }
        DispatchQueue.main.async {
            guard epoch == transitionEpoch else { return }
            grow()
        }
    }

    /// The opened card stays over a page that is still loading, and lets
    /// touches through. Going on from there, by a swipe or the plus, ends the
    /// wait: it would be cut off otherwise, with the card left on screen.
    private func settleOpenedCard() {
        guard showOverview, !overviewControls, !pageFloats, expandingCardID != nil else { return }
        transitionEpoch += 1
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            showOverview = false
            expandingCardID = nil
            cardExpansion = 0
        }
        if privateCoverHolds { releasePrivateCover() }
    }

    private func releasePrivateCover() {
        withAnimation(.easeOut(duration: 0.28)) { privateCoverFade = 0 } completion: {
            guard privateCoverFade == 0 else { return }
            privateCoverHolds = false
        }
    }

    /// The browser's own archive, opened from the overview's dock.
    private func openHistory() {
        archiveShowsVisits = false
        historyShown = true
    }

    /// The history itself, from the page menu's own entry.
    private func openVisits() {
        archiveShowsVisits = true
        historyShown = true
    }

    /// The browser's downloads, opened from the page menu.
    private func openDownloads() {
        downloadsShown = true
    }

    /// A page a download came from, picked from the downloads list. It lands
    /// in the page on screen the way a visit from the history does, or in a new
    /// page when the browser has none.
    private func openDownloadPage(_ url: URL) {
        let page: OpenPage
        if let active = pages.active {
            active.model.load(url: url)
            page = active
        } else {
            page = pages.open(url: url)
        }
        guard showOverview, let tab = pages.tab(containing: page.id) else { return }
        closeOverview(to: tab)
    }

    /// A page from the browser's history. It lands in the page on screen, the
    /// way a typed address would; with the overview opened from home there is
    /// no page yet, so a new one takes it.
    private func openVisit(_ visit: BrowserVisit) {
        guard let url = URL(string: visit.url) else { return }
        let page: OpenPage
        if let active = pages.active {
            active.model.loadVisit(visit)
            page = active
        } else {
            page = pages.open(url: url)
        }
        guard showOverview, let tab = pages.tab(containing: page.id) else { return }
        // The sheet has already closed; the deck goes with it.
        closeOverview(to: tab)
    }

    /// A page from the Zen archive. The sheet goes and the page lands in the
    /// one on screen, as a visit from this phone's history would; with the
    /// overview opened from home there is no page yet, so a new one takes it.
    private func openArchiveURL(_ url: URL) {
        historyShown = false
        let page: OpenPage
        if let active = pages.active {
            active.model.load(url: url)
            page = active
        } else {
            page = pages.open(url: url)
        }
        guard showOverview, let tab = pages.tab(containing: page.id) else { return }
        closeOverview(to: tab)
    }

    /// A page from the archive's recently closed list: it comes back as a page
    /// of its own, never a private one, and leaves the list.
    private func openClosedPage(_ closed: ClosedPage) {
        guard let url = URL(string: closed.url) else { return }
        let page: OpenPage
        if closed.originGroupID != nil {
            guard let restored = pages.restoreTab(closed) else { return }
            page = restored
        } else {
            page = pages.open(url: url, title: closed.title, groupID: openGroupID)
        }
        ClosedPagesStore.shared.remove(id: closed.id)
        guard showOverview, let tab = pages.tab(containing: page.id) else { return }
        closeOverview(to: tab)
    }

    /// A group from the archive: all its tabs come back as a group, the one
    /// used last on screen.
    private func openClosedGroup(_ entry: ClosedEntry) {
        guard let group = entry.group else { return }
        guard let page = pages.openGroup(
            name: group.name, color: group.color.flatMap(TabGroupColor.init),
            pages: entry.pages.reversed().map(\.address)
        ) else { return }
        ClosedPagesStore.shared.remove(entry)
        guard showOverview, let tab = pages.tab(containing: page.id) else { return }
        closeOverview(to: tab)
    }

    /// A page swiped back out of the archive: open again, but not on screen.
    private func restoreClosedPage(_ closed: ClosedPage) {
        guard pages.restoreTab(closed, activates: false) != nil else { return }
        ClosedPagesStore.shared.remove(id: closed.id)
    }

    private func restoreClosedGroup(_ entry: ClosedEntry) {
        guard let group = entry.group, pages.openGroup(
            name: group.name, color: group.color.flatMap(TabGroupColor.init),
            pages: entry.pages.reversed().map(\.address), activates: false
        ) != nil else { return }
        ClosedPagesStore.shared.remove(entry)
    }

    /// A page that was asleep has an empty web view at first, and fading the
    /// card away would flash it. The card stays over it until the page has
    /// drawn its first frames, briefly. It lets touches through meanwhile, so
    /// waiting blocks nothing.
    private func waitForFirstPaint(of page: OpenPage, paintsBefore: Int) async {
        var sawLoading = false
        for _ in 0..<80 {
            let model = page.model
            if model.isLoading { sawLoading = true }
            // The first drawn frame is enough: the card only has to hide an empty view.
            if model.paintCount > paintsBefore { return }
            if model.estimatedProgress >= 0.9 || (sawLoading && !model.isLoading) { return }
            try? await Task.sleep(for: .milliseconds(50))
        }
    }

    /// The overview's plus. The new page is there at once, behind the overview
    /// and on the same fog: what the overview has on it fades away, the ground
    /// stays as it is, and the new page's search comes up.
    private func openNewPage(isPrivate: Bool = false) {
        // Tapped while the page was still landing.
        if pageFloats { settleFloatingPage() }
        transitionEpoch += 1
        let epoch = transitionEpoch
        // A cover held for the page the deck faded in over is not the new page's.
        privateCoverHolds = false
        pages.releaseSwitchingOrder()
        holdKeyboardUntilLoaded()
        // The deck stays as it was while it goes: no card joins it. Said before
        // the page opens, since the screen may draw in the middle of that.
        overviewHeldPageID = pages.activeID
        overviewContentFade = 1
        overviewHoldsCards = true
        // Inside a group the plus is the group's.
        let page = pages.open(url: nil, groupID: overviewGroupID)
        page.openedFromOverview = true
        if isPrivate { page.model.setPrivate(true) }
        overviewControls = false
        withAnimation(.easeOut(duration: Self.overviewFade)) {
            overviewContentFade = 0
        } completion: {
            guard epoch == transitionEpoch else { return }
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                showOverview = false
                overviewHoldsCards = false
                overviewReveal = 0
            }
        }
    }

    /// The dock's plus on a page: the new page is there at once and its search
    /// comes up, while the page before slides off to the left. An empty page
    /// needs no new one: its search opens instead.
    private func openNewPageFromBar(isPrivate: Bool = false) {
        // The model's own rule, so a page whose first load failed counts as a page.
        guard !model.opensWithSearch else {
            if isPrivate { model.setPrivate(true) }
            startNewPageSearch()
            return
        }
        comeInFromBar { openNewPageBeside(isPrivate: isPrivate) }
    }

    /// What `open` puts on screen slides in from the right.
    private func comeInFromBar(_ open: @escaping () -> Void) {
        model.collapseMenu()
        settleOpenedCard()
        transitionEpoch += 1
        // The page on screen is the one before the new one, also right after
        // a swipe.
        pages.releaseSwitchingOrder()
        guard !reduceMotion else {
            open()
            return
        }
        AppServices.haptics.selectionChanged()
        guard activeSplit != nil else {
            slideInNewPageFromBar(open)
            return
        }
        // A split slides off as a picture, which has to show it as it is now.
        let epoch = transitionEpoch
        Task {
            await pictureActivePage()
            guard epoch == transitionEpoch else { return }
            slideInNewPageFromBar(open)
        }
    }

    private func slideInNewPageFromBar(_ open: () -> Void) {
        holdKeyboardUntilLoaded()
        // The new page starts one page to the right, which leaves the old one
        // exactly where it is.
        slideInNewPage(from: paneWidth + PageHostView.pageGap, speed: 0, open: open)
    }

    /// A new page beside the one on screen: in its group, when it is in one.
    private func openNewPageBeside(isPrivate: Bool = false) {
        let page = pages.open(url: nil, groupID: pages.active?.groupID)
        if isPrivate { page.model.setPrivate(true) }
    }

    /// The new page opens at once where it is seen, [offset] from its place,
    /// and slides the rest of the way while its search comes up: the sheet
    /// does not wait for the slide to end.
    private func slideInNewPage(from offset: CGFloat, speed: CGFloat, open: () -> Void) {
        var placed = Transaction()
        placed.disablesAnimations = true
        withTransaction(placed) {
            peeking = true
            revealingNewPage = false
            pageSwipe = offset
            open()
        }
        let arriving = pages.activeID
        // On the next turn: placed and moved in one update, nothing would move.
        DispatchQueue.main.async {
            guard pages.activeID == arriving else { return }
            withAnimation(.interpolatingSpring(duration: 0.3, bounce: 0, initialVelocity: speed)) { pageSwipe = 0 }
        }
        Task { @MainActor in
            // By the clock, well after the slide: next to the keyboard an
            // animation can report its end early, and the page sliding off
            // would be gone at once.
            try? await Task.sleep(for: .milliseconds(1200))
            guard pageSwipe == 0 else { return }
            revealingNewPage = false
            guard pages.activeID == arriving else { return }
            peeking = false
        }
    }

    /// A link's preview opened in a new tab: the page slides off to the left
    /// and the tab comes in from the right, the same as swiping the bar to
    /// it, so it is plain that the link is in a tab of its own.
    private func slideToNewTab(_ id: String) {
        pages.slideTarget = nil
        settleOpenedCard()
        guard !reduceMotion, pages.neighbours.next?.id == id else {
            pages.activate(id)
            pages.finishSwitching()
            return
        }
        transitionEpoch += 1
        let epoch = transitionEpoch
        pages.prepareNeighbours()
        peeking = true
        let span = paneWidth + PageHostView.pageGap
        withAnimation(.spring(duration: 0.38, bounce: 0), completionCriteria: .logicallyComplete) {
            pageSwipe = -span
        } completion: {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                // Another transition took over meanwhile: the tab stays open
                // where it is, and the page on screen keeps its place.
                if epoch == transitionEpoch { activateSwiped(id) }
                peeking = false
                revealingNewPage = false
                pageSwipe = 0
            }
            pages.finishSwitching()
        }
        AppServices.haptics.selectionChanged()
    }

    /// A swipe started: the neighbours wake and take their places beside the page.
    private func beginSwipe() {
        settleOpenedCard()
        arrivedSplitSwipe = nil
        pages.beginSwitching()
        pages.prepareNeighbours()
        swipeCount += 1
        peeking = true
        // Beside the picker the page has only half its height, no picture for its card.
        if !isSettingUpSplit { Task { await pictureActivePage() } }
    }

    private func pictureActivePage() async {
        guard let tab = activeTab else { return }
        // Side by side: a split's halves wait for one picture, not two.
        await withTaskGroup(of: Void.self) { group in
            for page in tab.pages { group.addTask { @MainActor in _ = await pages.capture(page) } }
        }
    }

    /// A split that was just made, resized or swapped is pictured in its new
    /// shape once it rests. A quick swipe leaves before its own picture is
    /// ready, and would show the pages at their old size for a moment.
    private func pictureSplitOnceSettled() {
        guard let split = activeSplit else { return }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(700))
            guard activeSplit == split, pageSwipe == 0, !showOverview else { return }
            await pictureActivePage()
        }
    }

    /// Back on a page a link opened, once it has no history left: it ends, and
    /// the page that opened it comes back.
    private func returnToOpener() {
        guard let page = pages.active else { return }
        pages.close(page.id)
    }

    /// The page a swipe from the left edge returns to: the same way back as
    /// the button's, once the page has no history left.
    private var returnSwipeOpener: OpenPage? {
        guard activeSplit == nil, !isSettingUpSplit, !model.canStepBack, !showOverview, !pageFloats,
              !addressEditing, !model.menuExpanded, model.readerArticle == nil, pages.peek == nil,
              !peeking, pageSwipe == 0,
              let openerID = pages.active?.openerID else { return nil }
        return pages.page(openerID)
    }

    /// The opener comes in from the left with the finger, as WebKit's own
    /// swipe brings in the page before.
    private func beginReturnSwipe() {
        guard let page = pages.active, let opener = returnSwipeOpener else { return }
        settleOpenedCard()
        arrivedSplitSwipe = nil
        returningPageID = page.id
        pages.beginReturning(from: page.id, to: opener.id)
        pages.prepareNeighbours()
        peeking = true
    }

    private func finishReturnSwipe(completes: Bool, velocity: CGFloat) {
        guard let id = returningPageID else { return }
        returningPageID = nil
        // Under the finger the page may have closed itself, or moved on and
        // have a history of its own now.
        let opener = pages.activeID == id && !model.canStepBack ? pages.active?.openerID.flatMap(pages.page) : nil
        let target: PageSwipeEnd.Target = completes ? opener.map { .page($0.id) } ?? .stay : .stay
        finishSwipe(PageSwipeEnd(target: target, direction: 1, velocity: velocity), closing: id)
    }

    /// The finger let go. The spring takes over at the finger's own speed, so
    /// the page never changes pace. Pages already sit where they end up, so
    /// the switch itself shows nothing.
    /// A swipe back to the page's opener ends the page it left (`closing`).
    private func finishSwipe(_ end: PageSwipeEnd, closing: String? = nil) {
        pages.finishSwitching()
        let span = paneWidth + PageHostView.pageGap
        guard end.target != .stay else {
            let speed = pageSwipe == 0 ? 0 : -end.velocity / pageSwipe
            withAnimation(.interpolatingSpring(duration: 0.3, bounce: 0, initialVelocity: speed)) {
                pageSwipe = 0
            } completion: {
                guard pageSwipe == 0 else { return }
                if closing != nil { pages.cancelReturning() }
                peeking = false
                revealingNewPage = false
            }
            return
        }
        // Past the last page the new one opens as the finger lets go, not
        // once the slide is over: its search comes up while it slides in.
        // From the split picker the whole stage slides off first.
        if end.target == .newPage, !reduceMotion, !isSettingUpSplit {
            transitionEpoch += 1
            holdKeyboardUntilLoaded()
            let offset = pageSwipe + span
            slideInNewPage(from: offset, speed: offset == 0 ? 0 : end.velocity / -offset) { openNewPageBeside() }
            AppServices.haptics.selectionChanged()
            return
        }
        let destination = end.direction * span
        let distance = destination - pageSwipe
        let speed = distance == 0 ? 0 : end.velocity / distance
        let swipe = swipeCount
        withAnimation(
            .interpolatingSpring(duration: 0.3, bounce: 0, initialVelocity: speed),
            completionCriteria: .logicallyComplete
        ) {
            pageSwipe = destination
        } completion: {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                switch end.target {
                case .page(let id):
                    if let closing {
                        pages.releaseSwitchingOrder()
                        // Another tab came up during the slide, or the opener
                        // is gone: nothing closes.
                        guard pages.activeID == closing, pages.page(id) != nil else { break }
                    }
                    holdSplitSwipePicture(of: id)
                    activateSwiped(id)
                    if let closing { pages.close(closing) }
                case .newPage: openNewPageBeside()
                case .stay: break
                }
                if swipe == swipeCount {
                    peeking = false
                } else {
                    pages.prepareNeighbours()
                }
                revealingNewPage = false
                pageSwipe = 0
            }
        }
        AppServices.haptics.selectionChanged()
    }

    private func beginAddressEditing() {
        // A split keeps its bar while a half is locked: its address opens
        // only once Face ID has opened the page.
        guard !privateLocked else {
            Task {
                let page = pages.active
                guard await unlockFrontPage(), pages.active === page else { return }
                beginAddressEditing()
            }
            return
        }
        // The full URL is written while the collapsed bar is still a label.
        // The text field is created afterwards, already holding that string.
        addressEnding = nil
        model.prepareAddressForEditing()
        model.collapseMenu()
        editingAddress = true
    }

    /// The edit ended and the field let go: the composer goes, and the short
    /// label comes back once the editor is gone.
    private func finishAddressEditing() {
        searchesForSplit = false
        editingAddress = false
        startsInSearch = false
        if !searchLeaves { searchBelowScreen = false }
        DispatchQueue.main.async {
            guard !isAddressFocused else { return }
            model.restoreAddressDisplay()
        }
    }

    /// The edit ends without an address. A page that never loaded one is a tab
    /// the user did not want: it goes, and what was there before comes back, the
    /// page or the open pages. A loaded page stays as it is.
    private func cancelAddressEditing() {
        // Either way an ending: the unfocus that follows is this one, not the
        // keyboard leaving on its own.
        addressEnding = .cancelled
        // The browser is closing: the page goes with the session, not back to
        // another one.
        guard !leaving else {
            finishAddressEditing()
            return
        }
        guard let page = pages.active, let ending = pages.emptyAddressEnding(of: page.id) else {
            endAddressEditing()
            return
        }
        // Already on its way down: the unfocus reports the same ending again.
        guard !searchLeaves else { return }
        switch ending {
        case .back:
            endAddressEditing()
            slideBack(from: page)
        case .overview:
            returnToOverview(from: page)
            endAddressEditing()
        }
    }

    /// The way back from a new page to the tab switcher runs the way it came:
    /// both lie on the same fog, so that stays and the cards fade in on it,
    /// while the search goes down. The page ends once the search is gone.
    private func returnToOverview(from page: OpenPage) {
        // While the field is still there, as in `slideBack`.
        AddressKeyboard.resignNow()
        pages.closeExpired()
        transitionEpoch += 1
        let epoch = transitionEpoch
        let dockTop = chromeBottomPadding + MiniBrowserChromeMetrics.overviewDockLift
            + MiniBrowserChromeMetrics.overviewDockHeight + MiniBrowserChromeMetrics.rowSpacing
        let sheetBottom = chromeBottomInset
        withoutAnimation {
            // The overview's dock takes its place under the sheet at once. The
            // sheet stays where it is and goes down over it.
            searchLeaveLift = sheetBottom - dockTop
            searchLeaves = true
            overviewControls = true
            // Cancelled before the cards were gone, they come back from there.
            if !showOverview {
                overviewContentFade = 0
                // Back to the level its plus was tapped on.
                overviewGroupID = overviewLevel(for: pages.tab(containing: page.id))
            }
            // The page leaving gets no card.
            overviewHeldPageID = nil
            overviewHoldsCards = true
            hiddenCardID = nil
            aheadReveal = 1
            overviewReveal = 1
            showOverview = true
        }
        withAnimation(.easeOut(duration: Self.overviewFade)) { overviewContentFade = 1 }
        // On the next turn: placed and moved in one update, it would not set
        // off from where it is.
        DispatchQueue.main.async {
            withAnimation(.easeOut(duration: Self.overviewFade)) { searchBelowScreen = true }
        }
        // By the clock: a completion would come early next to the keyboard, and
        // the page has to end whatever else has started by then.
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(Self.overviewFade + 0.03))
            withoutAnimation {
                pages.endEmptyAddress(page.id)
                searchLeaves = false
                searchBelowScreen = false
                guard epoch == transitionEpoch else { return }
                overviewHoldsCards = false
                // The page now under the deck: covered, so the site never shows
                // as a card grows back into it.
                if model.isPrivate {
                    privateCoverHolds = true
                    privateCoverFade = 1
                }
            }
        }
    }

    private func withoutAnimation(_ change: () -> Void) {
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction, change)
    }

    /// The way back from a new page runs the way it came: the keyboard goes
    /// down while the page before slides in from the side, live.
    private func slideBack(from page: OpenPage) {
        pages.prepareNeighbours()
        peeking = true
        NewTabCloseTransition.run(
            // Let the field go now, while it is still in the hierarchy. Only
            // clearing the focus state asks the field on the next runloop,
            // after the composer has started to leave, and the keyboard then
            // waited for the slide to finish before it dropped. Resigning here
            // starts its dismissal with the slide.
            resign: AddressKeyboard.resignNow,
            slide: { slidePageBack(from: page) }
        )
    }

    private func slidePageBack(from page: OpenPage) {
        endAddressEditing()
        withAnimation(
            .spring(duration: 0.34, bounce: 0),
            completionCriteria: .logicallyComplete
        ) {
            pageSwipe = paneWidth + PageHostView.pageGap
        } completion: {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                // The page that slid in stays; closing alone would pick by list.
                pages.endEmptyAddress(page.id)
                peeking = false
                revealingNewPage = false
                pageSwipe = 0
            }
        }
    }

    private func errorPanel(_ error: BrowserPageError) -> some View {
        BrowserErrorPanel(
            error: error,
            host: model.failedURL.map(BrowserInput.displayText(for:)) ?? "",
            onRetry: { model.retryFailedLoad() },
            onVisitAnyway: {
                if error == .httpsUnavailable {
                    model.continueOverHTTP()
                } else {
                    model.proceedToUntrustedSite()
                }
            }
        )
    }

    /// The picker's search field: the browser's own address editor with its
    /// suggestions, empty, for the split's second half.
    private func beginSplitSearch() {
        guard startingSplitPage != nil, !addressEditing else { return }
        addressEnding = nil
        model.setScrollHidesBar(false)
        model.collapseMenu()
        model.addressText = ""
        searchesForSplit = true
        editingAddress = true
    }

    /// What was typed or picked in the picker's search opens as the second
    /// half. Nothing to open just goes back to the picker.
    private func finishSplitSearch(opening url: URL?) {
        let first = model
        endAddressEditing(afterSubmit: true)
        // Once the field has let go, so its page's label is never written
        // while it is still being edited.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
            first.restoreAddressDisplay()
            if let url, startingSplitPage != nil { completeSplit(with: url) }
        }
    }

    private func submitAddress() {
        if searchesForSplit {
            finishSplitSearch(opening: BrowserInput.resolve(model.addressText, engine: AppServices.searchEngine.current))
            return
        }
        // Resolve first. Closing the field clears the "just submitted" latch,
        // and a text change in between must not start a suggest request.
        model.submitAddress()
        endAddressEditing(afterSubmit: true)
    }

    private var offersImageSearch: Bool {
        !searchesForSplit && ImageSearchEngine.offered(engineID: AppServices.searchEngine.current.id) != nil
    }

    /// Picks a picture and searches with it. Given up, the field and its
    /// keyboard are back as they were.
    private func pickSearchImage(from source: ImageSearchSource) {
        guard searchImagePick == nil else { return }
        let target = model
        let pick = UUID()
        let wasPrivate = model.isPrivate
        searchImagePick = pick
        editingAddress = true
        Task {
            let outcome = await ImageSearchPicker.pick(from: source)
            var search: ImageSearch?
            if case .picked(let jpeg) = outcome,
               let engine = ImageSearchEngine.offered(engineID: AppServices.searchEngine.current.id) {
                search = ImageSearch(engine: engine, jpeg: jpeg)
            }
            guard searchImagePick == pick else { return }
            searchImagePick = nil
            // The tab may have changed behind the picker.
            // A page that locked behind the picker sends nothing either.
            guard model === target, addressEditing, !privateLocked else { return }
            // A picture picked for a private page is never sent from a normal
            // one, nor the other way round.
            if let search, model.isPrivate == wasPrivate {
                model.searchImage(search)
                endAddressEditing(afterSubmit: true)
                return
            }
            isAddressFocused = true
            switch outcome {
            case .failed: model.showNotice(String(localized: "browser.image_search.failed"))
            case .cameraOff: model.showNotice(String(localized: "browser.permission.camera_off"))
            case .picked, .cancelled: break
            }
        }
    }

    private func pickSuggestion(_ suggestion: String) {
        if searchesForSplit {
            finishSplitSearch(opening: SearchSuggestions.target(of: suggestion, engine: AppServices.searchEngine.current))
            return
        }
        model.selectSuggestion(suggestion)
        endAddressEditing(afterSubmit: true)
    }

    /// The list's own row for what was typed runs the Return key's path, so
    /// "example.com" opens as an address and a phrase searches.
    private func pickAddress(_ text: String) {
        if searchesForSplit {
            finishSplitSearch(opening: BrowserInput.resolve(text, engine: AppServices.searchEngine.current))
            return
        }
        model.addressText = text
        model.submitAddress()
        endAddressEditing(afterSubmit: true)
    }

    private func pickVisit(_ visit: BrowserVisit) {
        if searchesForSplit {
            finishSplitSearch(opening: URL(string: visit.url))
            return
        }
        model.openVisit(visit)
        endAddressEditing(afterSubmit: true)
    }

    /// Ends the edit. The field lets go first; the composer and the short
    /// label follow once it has. A submitted address marks the ending, so the
    /// page is not taken for a new one that was cancelled: the URL reaches
    /// the page only once the load starts.
    private func endAddressEditing(afterSubmit: Bool = false) {
        if afterSubmit { addressEnding = .submitted }
        searchImagePick = nil
        if isAddressFocused {
            isAddressFocused = false
        } else {
            finishAddressEditing()
        }
    }

    // MARK: - Hardware keyboard

    private var keyboardShortcuts: some View {
        KeyboardShortcutReceiver(
            takesArrows: linkSheet == nil && overviewOnTop && !addressEditing,
            offers: offers,
            perform: perform,
            onSwitcherKey: { switcherSelection.send(.key($0)) }
        )
    }

    /// The tab switcher is up and not on its way out.
    private var overviewOnTop: Bool {
        showOverview && overviewControls && spacesDrawer?.isOpen != true
    }

    /// Whether the key has a use right now. One that has none is the page's.
    private func offers(_ shortcut: KeyboardShortcut) -> Bool {
        guard spacesDrawer?.isOpen != true, !leaving else { return false }
        // A link's preview has only its way out.
        guard pages.peek == nil else { return shortcut == .cancel }
        let hasTabs = linkSheet == nil
        let onPage = pages.active != nil && !showOverview
        let onSite = onPage && !privateLocked && !model.opensWithSearch
        switch shortcut {
        case .newTab, .newPrivateTab, .tabSwitcher, .history: return hasTabs
        case .reopenTab: return hasTabs && !ClosedPagesStore.shared.entries.isEmpty
        // Never left to the system, which would close the whole window.
        case .closeTab: return true
        case .nextTab, .previousTab: return hasTabs && onPage
        case .editAddress: return onPage && !isSettingUpSplit
        case .reload, .hardReload, .find: return onSite
        case .back: return onPage && !privateLocked && (model.canStepBack || pages.active?.openerID != nil)
        case .forward: return onSite && model.canGoForward
        case .print: return onSite && model.canPrint
        case .copyLink: return onSite && model.effectiveURL != nil
        case .cancel:
            return addressEditing || model.menuExpanded || isSettingUpSplit
                || overviewOnTop && (overviewGroupID != nil || pages.active != nil)
        }
    }

    /// Every shortcut takes the way of the control it stands for.
    private func perform(_ shortcut: KeyboardShortcut) {
        switch shortcut {
        case .newTab: openTabByKeyboard(isPrivate: false)
        case .newPrivateTab: openTabByKeyboard(isPrivate: true)
        case .reopenTab: reopenClosedTab()
        case .closeTab: closeTabByKeyboard()
        case .nextTab: switchTab(forward: true)
        case .previousTab: switchTab(forward: false)
        case .tabSwitcher: overviewOnTop ? leaveOverview() : showOverviewFromWidget()
        case .editAddress: addressEditing ? isAddressFocused = true : beginAddressEditing()
        case .reload: onLoadedPage { model.reload() }
        case .hardReload: onLoadedPage { model.hardReload() }
        case .back: onLoadedPage(stepBack)
        case .forward: onLoadedPage { model.goForward() }
        case .find: onLoadedPage { model.presentFindOnPage() }
        case .print: onLoadedPage { model.presentPrint() }
        case .history: openVisits()
        case .copyLink:
            guard model.copyCurrentLink() else { return }
            AppServices.haptics.selectionChanged()
            model.showNotice("Link Copied", symbol: "checkmark")
        case .cancel: cancelTopmost()
        }
    }

    /// Ends an edit of the address first: the page comes back with it.
    private func onLoadedPage(_ action: () -> Void) {
        if addressEditing { endAddressEditing() }
        if model.menuExpanded { withAnimation(barMotion) { model.collapseMenu() } }
        action()
    }

    private func cancelTopmost() {
        if pages.peek != nil {
            pages.peekCloseRequests += 1
        } else if addressEditing {
            cancelAddressEditing()
        } else if model.menuExpanded {
            withAnimation(.spring(response: 0.38, dampingFraction: 0.86)) { model.collapseMenu() }
        } else if overviewOnTop {
            if overviewGroupID != nil { switcherSelection.send(.leaveGroup) } else { leaveOverview() }
        } else if isSettingUpSplit {
            closeSplitPicker()
        }
    }

    private func leaveOverview() {
        guard let tab = activeTab else { return }
        closeOverview(to: tab)
    }

    private func openTabByKeyboard(isPrivate: Bool) {
        if showOverview {
            // Under the keys it was opened with the switcher is already leaving.
            if overviewOnTop { openNewPage(isPrivate: isPrivate) }
            return
        }
        guard !isSettingUpSplit, splitMorphPane == nil else { return }
        // A new tab's search is open already.
        if addressEditing, model.opensWithSearch {
            if isPrivate { model.setPrivate(true) }
            isAddressFocused = true
            return
        }
        if addressEditing { endAddressEditing() }
        openNewPageFromBar(isPrivate: isPrivate)
    }

    /// The archive's newest entry: a tab, or a group that closed as a whole.
    private func reopenClosedTab() {
        guard let entry = ClosedEntry.rows(of: ClosedPagesStore.shared.entries).first else { return }
        let open = { entry.group == nil ? openClosedPage(entry.pages[0]) : openClosedGroup(entry) }
        guard !showOverview else { return open() }
        guard !isSettingUpSplit, splitMorphPane == nil, pageSwipe == 0 else { return }
        if addressEditing {
            guard !model.opensWithSearch else {
                // The empty tab goes first, and takes its keyboard along.
                cancelAddressEditing()
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: reopenClosedTab)
                return
            }
            endAddressEditing()
        }
        let left = pages.activeID
        comeInFromBar {
            open()
            guard let left, let arrived = pages.activeID, arrived != left else { return }
            // It may belong into a group or further back: for the slide the
            // page being left still stands right before it.
            pages.beginReturning(from: arrived, to: left)
            pages.finishSwitching(after: .seconds(1.2))
        }
    }

    private func closeTabByKeyboard() {
        if showOverview {
            if overviewOnTop { switcherSelection.send(.close) }
            return
        }
        guard !isSettingUpSplit, splitMorphPane == nil, pageSwipe == 0, let page = pages.active else { return }
        if addressEditing {
            guard !model.opensWithSearch else { return cancelAddressEditing() }
            endAddressEditing()
        }
        guard linkSheet == nil else { return leaveBrowser() }
        model.collapseMenu()
        guard activeSplit == nil else {
            pullSplitPaneShut(page, closes: true)
            return
        }
        guard let next = pages.successor(of: page) else { return leaveBrowser() }
        guard !reduceMotion else {
            pages.close(page.id)
            return
        }
        // The way a swipe back to the page's opener ends it.
        settleOpenedCard()
        arrivedSplitSwipe = nil
        pages.beginReturning(from: page.id, to: next.id)
        slide(to: next, direction: 1, closing: page.id)
    }

    private func stepBack() {
        if model.canStepBack {
            model.goBack()
        } else if !reduceMotion, returnSwipeOpener != nil {
            beginReturnSwipe()
            DispatchQueue.main.async { finishReturnSwipe(completes: true, velocity: 0) }
        } else {
            returnToOpener()
        }
    }

    /// The same slide as a swipe on the address bar.
    private func switchTab(forward: Bool) {
        guard !isSettingUpSplit, splitMorphPane == nil else { return }
        // One slide after the other, however fast the keys come.
        guard pageSwipe == 0 else {
            if waitingTabSwitches.count < 3 { waitingTabSwitches.append(forward) }
            return
        }
        if addressEditing {
            // A tab with nothing in it goes, and the one before it slides in.
            guard !model.opensWithSearch else { return cancelAddressEditing() }
            endAddressEditing()
        }
        model.collapseMenu()
        settleOpenedCard()
        arrivedSplitSwipe = nil
        guard let target = pages.beginSwitching(byKeyboard: forward) else {
            pages.finishSwitching()
            return
        }
        guard !reduceMotion else {
            activateSwiped(target.page.id)
            pages.finishSwitching()
            return
        }
        Task { await pictureActivePage() }
        slide(to: target.page, direction: target.toLeft ? 1 : -1)
    }

    private func switchToWaitingTab() {
        guard !waitingTabSwitches.isEmpty else { return }
        let forward = waitingTabSwitches.removeFirst()
        // The page that slid in is the current one only after this update.
        DispatchQueue.main.async {
            guard pages.active != nil, !showOverview else {
                waitingTabSwitches = []
                return
            }
            switchTab(forward: forward)
        }
    }

    /// The neighbours take their places first, and move on the next turn.
    private func slide(to page: OpenPage, direction: CGFloat, closing: String? = nil) {
        pages.prepareNeighbours()
        swipeCount += 1
        peeking = true
        DispatchQueue.main.async {
            finishSwipe(PageSwipeEnd(target: .page(page.id), direction: direction, velocity: 0), closing: closing)
        }
    }

    // MARK: - Pin Refusal Toast

    /// Tabs another device sent here: the browser's own toast, so an arrival
    /// reads like every other short message in the browser.
    private func receivedTabsToast(_ text: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "laptopcomputer.and.iphone")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.primary)

            Text(verbatim: text)
                .zenFont(16, weight: .semibold, design: .rounded)
                .foregroundStyle(.primary)
                .lineLimit(2)
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 48)
        .liquidGlassCapsule(interactive: true)
        .floatingGlassShadow(scheme: scheme)
        .transition(.asymmetric(
            insertion: .move(edge: .bottom).combined(with: .opacity).combined(with: .scale(scale: 0.95)),
            removal: .move(edge: .bottom).combined(with: .opacity)
        ))
        .accessibilityLabel(Text(verbatim: text))
    }

    private func pinNoticeToast(_ text: String) -> some View {
        BrowserPlainNoticeView(text: text, symbol: model.pinNoticeSymbol, scheme: scheme)
    }

    // MARK: - Download Capsule

    /// A file arriving, waiting for its folder, or the answer to either: the
    /// same glass as the browser's other toasts, with the bar's colour so it
    /// reads on any page.
    private func downloadCapsule(_ capsule: BrowserDownloadCapsule.Content) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Text(downloadTitle(capsule))
                        .zenFont(15, weight: .semibold, design: .rounded)
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                    if capsule.kind == .fetching, let fraction = capsule.fraction {
                        Text(BrowserDownloadCapsule.percentLabel(fraction))
                            .zenFont(13, weight: .medium, design: .rounded)
                            .foregroundStyle(.primary.opacity(0.6))
                            .monospacedDigit()
                    }
                }

                switch capsule.kind {
                case .fetching:
                    downloadProgressBar(capsule.fraction)
                case .failed:
                    if let reason = capsule.reason {
                        Text(reason)
                            .zenFont(12, weight: .regular, design: .rounded)
                            .foregroundStyle(.primary.opacity(0.6))
                            .lineLimit(2)
                    }
                case .choosingFolder, .saved:
                    EmptyView()
                }
            }

            if capsule.kind == .fetching {
                Button {
                    BrowserDownloads.shared.cancel(taskIDs: capsule.taskIDs)
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(.primary.opacity(0.6))
                        .frame(width: 26, height: 26)
                        .background(Circle().fill(.primary.opacity(0.1)))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("browser.download.cancel"))
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .frame(minHeight: 48)
        .liquidGlassCapsule(interactive: true)
        .floatingGlassShadow(scheme: scheme)
        .transition(.asymmetric(
            insertion: .move(edge: .bottom).combined(with: .opacity).combined(with: .scale(scale: 0.95)),
            removal: .move(edge: .bottom).combined(with: .opacity)
        ))
    }

    /// A thin bar that fills as the bytes arrive; a file whose size the server
    /// never named spins instead, because the bar would be a guess.
    @ViewBuilder
    private func downloadProgressBar(_ fraction: Double?) -> some View {
        if let fraction {
            GeometryReader { space in
                ZStack(alignment: .leading) {
                    Capsule().fill(.primary.opacity(0.12))
                    Capsule()
                        .fill(.primary.opacity(0.75))
                        .frame(width: max(2, space.size.width * fraction))
                }
            }
            .frame(width: 148, height: 3)
        } else {
            ProgressView()
                .controlSize(.mini)
        }
    }

    private func downloadTitle(_ capsule: BrowserDownloadCapsule.Content) -> String {
        switch capsule.kind {
        case .fetching:
            return capsule.count == 1
                ? String(localized: "browser.download.started \(capsule.fileName)")
                : String(localized: "browser.download.started_many \(capsule.count)")
        case .choosingFolder:
            return capsule.count == 1
                ? String(localized: "browser.download.choose_folder \(capsule.fileName)")
                : String(localized: "browser.download.choose_folder_many \(capsule.count)")
        case .saved:
            return capsule.count == 1
                ? String(localized: "browser.download.finished \(capsule.fileName)")
                : String(localized: "browser.download.saved_many \(capsule.count)")
        case .failed:
            return capsule.count == 1
                ? String(localized: "browser.download.failed_name \(capsule.fileName)")
                : String(localized: "browser.download.failed_many \(capsule.count)")
        }
    }
}

/// The live page between full screen and its card. Scaled about the bottom
/// edge, the one that travels with the finger.
struct PageCardPose: Equatable {
    var x: CGFloat
    var y: CGFloat
    var scale: CGFloat
    var corner: CGFloat
    /// How much of the page's bottom is cut away, in the page's own points:
    /// a grid cell shows only the top of its page.
    var cut: CGFloat = 0
    /// 0 is the page on screen, 1 its card: a split leaves the safe area's
    /// strips behind on the way.
    var lift: CGFloat = 0

    static let identity = PageCardPose(x: 0, y: 0, scale: 1, corner: 0)
}

/// The flying page's outline: its own top and bottom corners, and its bottom
/// raised by what a grid cell cuts away.
struct FloatingPageOutline: Shape {
    var top: CGFloat
    var bottom: CGFloat
    var cut: CGFloat

    var animatableData: AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>> {
        get { AnimatablePair(top, AnimatablePair(bottom, cut)) }
        set {
            top = newValue.first
            bottom = newValue.second.first
            cut = newValue.second.second
        }
    }

    func path(in rect: CGRect) -> Path {
        var shown = rect
        shown.size.height = max(0, rect.height - cut)
        return UnevenRoundedRectangle(
            topLeadingRadius: top,
            bottomLeadingRadius: bottom,
            bottomTrailingRadius: bottom,
            topTrailingRadius: top,
            style: .continuous
        ).path(in: shown)
    }
}

/// Cuts the page's bottom off on its way into a grid cell, with the cell's
/// round corners there. Uncut, it clips nothing: the page reaches up into the
/// status bar's strip, and its own corners are drawn by the web view.
private struct PageBottomCut: Shape {
    var cut: CGFloat
    var radius: CGFloat

    var animatableData: AnimatablePair<CGFloat, CGFloat> {
        get { AnimatablePair(cut, radius) }
        set {
            cut = newValue.first
            radius = newValue.second
        }
    }

    func path(in rect: CGRect) -> Path {
        guard cut > 0.5 else { return Path(rect.insetBy(dx: -2000, dy: -2000)) }
        let shown = CGRect(x: rect.minX, y: rect.minY - 2000, width: rect.width, height: rect.height + 2000 - cut)
        return UnevenRoundedRectangle(
            topLeadingRadius: 0,
            bottomLeadingRadius: radius,
            bottomTrailingRadius: radius,
            topTrailingRadius: 0,
            style: .continuous
        ).path(in: shown)
    }
}

// MARK: - Reading view

/// The page as plain text. Covers the web pane and stops clear of the bar, so
/// the browser controls stay where they are while reading.
private struct ReaderView: View {
    let article: ReaderArticle
    let scheme: ColorScheme
    /// Height of the floating chrome the text must stay above.
    var bottomClearance: CGFloat = 0
    var onClose: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                topBar

                if !article.title.isEmpty {
                    Text(article.title)
                        .zenFont(26, weight: .bold, design: .rounded)
                        .foregroundStyle(Palette.ink(scheme))
                        .fixedSize(horizontal: false, vertical: true)
                }

                if !article.byline.isEmpty {
                    Text(article.byline)
                        .zenFont(13, weight: .medium, design: .rounded)
                        .foregroundStyle(Palette.ink(scheme).opacity(0.5))
                }

                ForEach(blocks) { block in
                    blockView(block)
                }
            }
            .padding(.horizontal, 22)
            .padding(.top, 14)
            .padding(.bottom, 36 + bottomClearance)
            .frame(maxWidth: 680, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .background(Palette.background(scheme))
        .accessibilityLabel(Text("browser.reader"))
    }

    /// The extracted body. A leading heading that just repeats the title is
    /// dropped so the title is not printed twice.
    private var blocks: [ReaderBlock] {
        var items = article.blocks
        while let first = items.first, first.kind == "h1" || first.kind == "h2" {
            guard first.text.caseInsensitiveCompare(article.title) == .orderedSame else { break }
            items.removeFirst()
        }
        return items
    }

    private var topBar: some View {
        HStack(spacing: 10) {
            Text(article.site.isEmpty ? article.title : article.site)
                .zenFont(12, weight: .semibold, design: .rounded)
                .tracking(0.6)
                .foregroundStyle(Palette.ink(scheme).opacity(0.45))
                .lineLimit(1)

            Spacer(minLength: 8)

            Button(action: onClose) {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.6))
                    .frame(width: 32, height: 32)
                    .background(Palette.lift(scheme), in: Circle())
                    .glassRim(cornerRadius: 16)
                    .contentShape(Circle())
            }
            .buttonStyle(SquircleButtonStyle())
            .accessibilityLabel(Text("common.done"))
        }
    }

    @ViewBuilder
    private func blockView(_ block: ReaderBlock) -> some View {
        switch block.kind {
        case "h1", "h2":
            Text(block.text)
                .zenFont(20, weight: .semibold, design: .rounded)
                .foregroundStyle(Palette.ink(scheme))
                .padding(.top, 8)
                .fixedSize(horizontal: false, vertical: true)
        case "h3", "h4", "h5", "h6":
            Text(block.text)
                .zenFont(17, weight: .semibold, design: .rounded)
                .foregroundStyle(Palette.ink(scheme))
                .padding(.top, 4)
                .fixedSize(horizontal: false, vertical: true)
        case "blockquote":
            Text(block.text)
                .zenFont(16, design: .rounded)
                .italic()
                .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                .padding(.leading, 14)
                .overlay(alignment: .leading) {
                    Rectangle()
                        .fill(Palette.ink(scheme).opacity(0.25))
                        .frame(width: 2)
                }
                .fixedSize(horizontal: false, vertical: true)
        case "pre":
            Text(block.text)
                .zenFont(13.5, design: .monospaced)
                .foregroundStyle(Palette.ink(scheme).opacity(0.85))
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    Palette.lift(scheme),
                    in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                )
        case "li":
            HStack(alignment: .firstTextBaseline, spacing: 9) {
                Text(verbatim: "•")
                    .zenFont(15, weight: .bold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.6))
                Text(block.text)
                    .zenFont(17, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.9))
                    .fixedSize(horizontal: false, vertical: true)
            }
        default:
            Text(block.text)
                .zenFont(17, design: .rounded)
                .foregroundStyle(Palette.ink(scheme).opacity(0.9))
                .lineSpacing(5)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// The browser's notice with one action, drawn above the bottom chrome: what
/// the page tried on its own, and a way to go there after all. A small view of
/// its own keeps the browser's body from nesting any deeper. Shared with the
/// preview card, which answers the same requests inside it.
struct BrowserActionNoticeView: View {
    let notice: BrowserActionNotice
    let scheme: ColorScheme
    let onAction: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Text(notice.message)
                .zenFont(15, weight: .semibold, design: .rounded)
                .foregroundStyle(.primary)
                .lineLimit(2)
                .fixedSize(horizontal: false, vertical: true)

            Spacer(minLength: 4)

            Button(action: onAction) {
                Text(notice.actionTitle)
                    .zenFont(14, weight: .bold, design: .rounded)
                    .foregroundStyle(.primary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Color.primary.opacity(0.12), in: Capsule())
            }
            .buttonStyle(.plain)

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(.primary.opacity(0.6))
                    .padding(6)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Dismiss"))
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 48)
        .liquidGlassCapsule(interactive: true)
        .floatingGlassShadow(scheme: scheme)
        .transition(.asymmetric(
            insertion: .move(edge: .bottom).combined(with: .opacity).combined(with: .scale(scale: 0.95)),
            removal: .move(edge: .bottom).combined(with: .opacity)
        ))
    }
}

/// The browser's plain toast, drawn above the bottom chrome: a refusal or a
/// dead end with no action to take (an app link nothing can open). Shared with
/// the preview card, which has no chrome of its own to draw one on.
struct BrowserPlainNoticeView: View {
    let text: String
    let symbol: String
    let scheme: ColorScheme

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.primary)

            Text(text)
                .zenFont(16, weight: .semibold, design: .rounded)
                .foregroundStyle(.primary)
                .lineLimit(2)
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 48)
        .liquidGlassCapsule(interactive: true)
        .floatingGlassShadow(scheme: scheme)
        .transition(.asymmetric(
            insertion: .move(edge: .bottom).combined(with: .opacity).combined(with: .scale(scale: 0.95)),
            removal: .move(edge: .bottom).combined(with: .opacity)
        ))
    }
}

/// The browser's archive, over whatever is on screen: a page or the overview.
/// One sheet with this phone's closed tabs, and the history behind its "…"
/// menu. A modifier of its own so the browser's body stays one expression the
/// type checker can still read.
private struct BrowserArchivePresenter: ViewModifier {
    @Binding var isPresented: Bool
    var startsWithHistory: Bool
    var allSpaces: [ZenSpace]
    var scheme: ColorScheme
    var canSave: Bool
    var onOpen: (BrowserVisit) -> Void
    var onOpenClosed: (ClosedPage) -> Void
    var onOpenClosedGroup: (ClosedEntry) -> Void
    var onRestoreClosed: (ClosedPage) -> Void
    var onRestoreClosedGroup: (ClosedEntry) -> Void
    var onOpenURL: (URL) -> Void

    func body(content: Content) -> some View {
        content.sheet(isPresented: $isPresented) {
            BrowserArchiveSheet(
                allSpaces: allSpaces,
                scheme: scheme,
                canSave: canSave,
                onOpen: onOpen,
                onOpenClosed: onOpenClosed,
                onOpenClosedGroup: onOpenClosedGroup,
                onRestoreClosed: onRestoreClosed,
                onRestoreClosedGroup: onRestoreClosedGroup,
                onOpenURL: { url, _ in onOpenURL(url) },
                showsHistory: startsWithHistory
            )
            .presentationDragIndicator(.visible)
        }
    }
}

/// The browser's downloads, over whatever is on screen. A modifier of its own,
/// like the history's, so the browser's body stays one expression the type
/// checker can still read.
private struct BrowserDownloadsPresenter: ViewModifier {
    @Binding var isPresented: Bool
    var onOpen: (URL) -> Void

    func body(content: Content) -> some View {
        content.sheet(isPresented: $isPresented) {
            BrowserDownloadsView(onOpen: onOpen)
        }
    }
}

/// Clips the page to a rounded card while it steps back. At radius 0 it does
/// not clip at all: the page paints its color up into the status bar, past
/// its own frame, and that must stay.
/// The picker's stage while its page is pulled to the tab switcher: the
/// page's outline, without the status bar's strip it grows out of.
private struct PickerPullClip: Shape {
    let isActive: Bool
    var strip: CGFloat
    var top: CGFloat
    var bottom: CGFloat

    var animatableData: AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>> {
        get { AnimatablePair(strip, AnimatablePair(top, bottom)) }
        set {
            strip = newValue.first
            top = newValue.second.first
            bottom = newValue.second.second
        }
    }

    func path(in rect: CGRect) -> Path {
        guard isActive else { return Path(rect.insetBy(dx: -2000, dy: -2000)) }
        let page = CGRect(x: rect.minX, y: rect.minY + strip, width: rect.width, height: max(0, rect.height - strip))
        return UnevenRoundedRectangle(
            topLeadingRadius: top, bottomLeadingRadius: bottom, bottomTrailingRadius: bottom,
            topTrailingRadius: top, style: .continuous
        ).path(in: page)
    }
}

private struct RecedingPageClip: Shape {
    var radius: CGFloat

    var animatableData: CGFloat {
        get { radius }
        set { radius = newValue }
    }

    func path(in rect: CGRect) -> Path {
        guard radius > 0.5 else { return Path(rect.insetBy(dx: -2000, dy: -2000)) }
        return Path(roundedRect: rect, cornerRadius: radius, style: .continuous)
    }
}

/// The page the device sheet was opened for. Its address and title are taken
/// when the menu row is tapped, so a later navigation cannot swap the page
/// that is being sent.
private struct SendTabTarget: Identifiable {
    let id = UUID()
    let url: URL
    let title: String
}

/// Gives up the first responder now, so the keyboard starts down in the same
/// frame as the animation that follows.
@MainActor
enum AddressKeyboard {
    static func resignNow() {
        UIApplication.shared.sendAction(
            #selector(UIResponder.resignFirstResponder),
            to: nil,
            from: nil,
            for: nil
        )
    }
}

/// The order a new tab closes in: the keyboard lets go of the field first, then
/// the page slides back. The slide is what the user sees; the resign has to
/// happen before it starts, never when the field leaves the hierarchy.
@MainActor
enum NewTabCloseTransition {
    static func run(resign: () -> Void, slide: () -> Void) {
        resign()
        slide()
    }
}
