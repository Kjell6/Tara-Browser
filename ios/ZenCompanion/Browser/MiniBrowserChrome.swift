import SwiftUI

extension EnvironmentValues {
    /// Overrides the chrome's ink: a private page's dark chrome uses the
    /// system's white, not the app's warm paper tone.
    @Entry var browserInk: Color?
    /// The corner of the page menu's cards and tiles. The menu's own sheet
    /// sets it to sit concentric with the sheet's corner.
    @Entry var menuCardRadius: CGFloat = 20
}

/// How tall the floating chrome is. One source of truth: the rows draw with
/// these values and the page keeps exactly this much clear at the bottom
/// (`MiniBrowserWebView.obscuredContentInsets`), so the two cannot drift.
enum MiniBrowserChromeMetrics {
    /// The navigation bar row (back, address, reload).
    static let navBarHeight: CGFloat = 44
    /// Air between the navigation bar and the dock.
    static let rowSpacing: CGFloat = 8
    /// The dock row. The side buttons are square at this size.
    static let dockHeight: CGFloat = 44
    /// The menu's nav row in minimal mode: a touch taller than the bar
    /// itself, so the pill has the air the rows around it have.
    static let menuNavBarHeight: CGFloat = 50
    /// How far the menu's rows reach past the nav row's glass: the pill sits
    /// a little narrower than the options, so it reads as its own row.
    static let menuNavBarSpread: CGFloat = 2
    /// The same row over the overview, where the buttons are all there is.
    static let overviewDockHeight: CGFloat = 48
    /// How much further up the dock sits over the overview.
    static let overviewDockLift: CGFloat = 16
    /// The pill the address bar shrinks into while the page scrolls down
    /// (two-row layout only): just the domain, small, as in Safari.
    static let minimizedBarHeight: CGFloat = 36
    /// Air on each side of the domain inside that pill.
    static let minimizedBarPadding: CGFloat = 16
    /// How far the pill's touch area reaches past its glass on each side
    /// (three quarters of it above and below): 36pt of pill becomes a 60pt
    /// target.
    static let minimizedHitOutset: CGFloat = 16
    /// The same pill in a split's pane, where every point counts: flatter,
    /// tighter around a slightly smaller domain.
    static let splitMinimizedBarHeight: CGFloat = 24
    static let splitMinimizedBarPadding: CGFloat = 10
    /// Between that pill and the split's gap. Its touch area ends there too,
    /// so the handle under it keeps its own.
    static let splitMinimizedGapPadding: CGFloat = 6
    /// The address in the middle of a split's dock.
    static let splitBarPadding: CGFloat = 16
    static let splitBarMinWidth: CGFloat = 96
    static let splitBarMaxWidth: CGFloat = 220
    /// The new-page button: in the dock, and over the overview.
    static let newPageWidth: CGFloat = 92
    static let overviewNewPageSize = CGSize(width: 100, height: 46)
    /// In minimal mode the dock's swipes start this far above its glass too:
    /// the thumb reaches for where the top bar would be.
    static let dockSwipeReach: CGFloat = 24

    /// The minimized pill sits lower than the full chrome, just above the
    /// home indicator: it reaches into the safe area, leaving the indicator
    /// its own strip. An iPad's safe area (20pt) is hardly more than that
    /// strip, so there the pill stays above nearly all of it.
    @MainActor
    static func minimizedBottomPadding(safeBottom: CGFloat) -> CGFloat {
        max(10, safeBottom - (UIDevice.current.userInterfaceIdiom == .pad ? 3 : 17))
    }

    /// The widest the chrome gets. Wider than any iPhone, narrower than the
    /// open iPhone Duo held upright, so on iPad and the Duo it stays a bar
    /// rather than a strip across the screen.
    static let maxWidth: CGFloat = 560
    /// Air above the first row of the search sheet, inside its glass.
    static let searchSheetTopInset: CGFloat = 14
    /// The search sheet's round top while it holds rows or essentials.
    static let searchSheetCornerRadius: CGFloat = 44
    /// The page menu as a sheet on iPhone: the inset of its content from the
    /// sheet's sides, from its top edge, and above the navigation row.
    static let menuSheetSideInset: CGFloat = 16
    static let menuSheetTopInset: CGFloat = 20
    static let menuSheetNavSpacing: CGFloat = 16
    /// Every row of the page menu and Site Settings: the air above and below
    /// its text, and the height of a one-line row. A row with a second line
    /// grows by that line and keeps the same air.
    static let menuRowTextInset: CGFloat = 12
    static let menuRowMinHeight: CGFloat = 44
    /// Downloads and Extensions on top of the menu: a touch taller than a row,
    /// well below the quick actions.
    static let menuDestinationTileHeight: CGFloat = 48
    /// The quick actions at the bottom of the menu.
    static let menuTileHeight: CGFloat = 60
    /// The sheet's cards: its top corner less the inset, so the first card
    /// is concentric with it, and every other card takes the same corner.
    static let menuSheetCardRadius: CGFloat = 26
    /// On iPhone the page menu is a system sheet: it opens, drags and closes
    /// the way every sheet does. iPad keeps the panel over the bar, where a
    /// sheet would be a form in the middle of the screen.
    @MainActor static var menuInSheet: Bool { UIDevice.current.userInterfaceIdiom == .phone }

    /// How far the address sheet runs past the bar on each side to reach the
    /// window's edges: the bar's own margin upright, and the sensor housing's
    /// side insets too when the phone lies sideways, where the sheet covers
    /// them as the keyboard does.
    struct SheetReach: Equatable {
        var leading: CGFloat
        var trailing: CGFloat
    }

    /// Nothing measured yet (or a bar already against both edges) reaches
    /// nowhere, so the sheet is never narrower than the bar it sits under.
    static func sheetReach(barFrame: CGRect, windowWidth: CGFloat) -> SheetReach {
        guard windowWidth > 0, barFrame.width > 0 else { return SheetReach(leading: 0, trailing: 0) }
        return SheetReach(
            leading: max(0, barFrame.minX),
            trailing: max(0, windowWidth - barFrame.maxX)
        )
    }

    /// The width the address sheet has to span. The whole window when the
    /// browser is the window's safe-area content: sideways on an iPhone the
    /// pane is a strip narrower than the window, and the sheet reaches the
    /// glass on both sides. Any other pane (a sheet narrower than the window)
    /// keeps its own width, so the sheet never spills past it.
    static func sheetWindowWidth(pane: CGRect, windowWidth: CGFloat) -> CGFloat {
        guard pane.width > 0, windowWidth > 0, windowWidth >= pane.width else { return pane.width }
        let centred = abs((windowWidth - pane.width) / 2 - pane.minX) <= 1
        return centred ? windowWidth : pane.width
    }

    /// Dock bottom to navigation bar top.
    static var height: CGFloat { height(minimal: false) }

    /// Dock bottom to the top of the chrome on screen. Minimal mode shows the
    /// dock alone, so the navigation bar's row and the air above it are gone.
    static func height(minimal: Bool) -> CGFloat {
        minimal ? dockHeight : navBarHeight + rowSpacing + dockHeight
    }

    /// Screen bottom to navigation bar top, given the bar's bottom padding.
    static func height(above bottomPadding: CGFloat) -> CGFloat {
        height(minimal: false, above: bottomPadding)
    }

    /// The same, with the chrome on screen now.
    static func height(minimal: Bool, above bottomPadding: CGFloat) -> CGFloat {
        bottomPadding + height(minimal: minimal)
    }

    /// Air a toast keeps above the chrome's top edge.
    static let toastAir: CGFloat = 16
    /// Where a toast sits over the two-row chrome. Kept at its old fixed value
    /// so the normal chrome does not move.
    static let toastLift: CGFloat = 132

    /// How far a toast or pill sits above the screen bottom: over the dock
    /// alone in minimal mode, at its old fixed height otherwise.
    static func toastLift(minimal: Bool, bottomPadding: CGFloat) -> CGFloat {
        guard minimal else { return toastLift }
        return bottomPadding + height(minimal: true) + toastAir
    }
}

/// How a pull upwards on the address bar ended.
struct PagePullEnd {
    let translation: CGSize
    /// Points per second; negative is upwards.
    let velocity: CGFloat
    /// A system gesture or a call took the finger away.
    let cancelled: Bool
}

/// What a drag on the chrome means: nothing yet, a sideways page switch, or a
/// pull upwards to the pages. The top bar reads both, and so does the dock in
/// minimal mode, where it is the whole chrome.
enum BrowserChromeDrag: Equatable {
    case none
    case sideways
    case up
}

/// The chrome's drag classification, kept apart from the gesture so the top
/// bar and the dock read a finger the same way.
enum BrowserChromeGestures {
    /// The bar keeps its old minimum, so a tap is not swallowed by a drag.
    static let minimumDistance: CGFloat = 10
    /// Sideways needs to lead clearly, or a slightly slanted tap becomes a swipe.
    static let sidewaysRatio: CGFloat = 1.2

    static func classify(_ translation: CGSize, allowsUp: Bool) -> BrowserChromeDrag {
        let width = abs(translation.width)
        let height = abs(translation.height)
        if allowsUp, translation.height < 0, height > width {
            return .up
        }
        if width > height * sidewaysRatio {
            return .sideways
        }
        return .none
    }
}

/// What a drag on a bar that stands for the page moves, and how far.
@MainActor
struct PageBarDragTarget {
    let pages: OpenPagesStore
    /// Past the last page there is a new one.
    let offersNewPage: Bool
    let barWidth: CGFloat
    /// The page's way for each point of the finger's.
    let scale: CGFloat
    let swipeOffset: Binding<CGFloat>
    let onSwipeStart: () -> Void
    let onSwipeEnd: (PageSwipeEnd) -> Void
    let onPullStart: () -> Void
    let onPullChange: (CGSize) -> Void
    let onPullEnd: (PagePullEnd) -> Void
}

/// One finger on such a bar: sideways it switches pages, upwards it pulls the
/// page to the tab switcher. The address bar and the split picker's search
/// field share it.
@MainActor
final class PageBarDrag {
    /// A swipe is under way; what lies under the finger must not open.
    private var swiping = false
    /// A pull upwards is under way.
    private var pulling = false
    /// Where the pull took over, so the page does not jump by the distance
    /// the gesture needed to recognise itself.
    private var pullOrigin: CGSize = .zero
    var isActive: Bool { swiping || pulling }

    func moved(_ translation: CGSize, on target: PageBarDragTarget) {
        if !isActive {
            // Up with the bar belongs to the pages, the way the home
            // bar opens the app switcher. Sideways switches pages.
            switch BrowserChromeGestures.classify(translation, allowsUp: true) {
            case .up:
                pulling = true
                pullOrigin = translation
                target.onPullStart()
            case .sideways:
                swiping = true
                target.onSwipeStart()
            case .none:
                return
            }
        }
        let width = translation.width
        if pulling {
            target.onPullChange(pullDistance(translation))
            return
        }
        let neighbours = target.pages.neighbours
        let hasTarget = width < 0
            ? neighbours.next != nil || target.offersNewPage
            : neighbours.previous != nil
        // Page and finger move as one. With nothing that way the page
        // gives a little and comes back.
        target.swipeOffset.wrappedValue = width * (hasTarget ? target.scale : 0.2)
    }

    func ended(_ translation: CGSize, flung: CGFloat, velocity: CGSize, on target: PageBarDragTarget) {
        if pulling {
            // A beat later: the bar travels with the finger, so the
            // address button still sees this as a tap on itself.
            DispatchQueue.main.async { self.pulling = false }
            target.onPullEnd(PagePullEnd(
                translation: pullDistance(translation), velocity: velocity.height, cancelled: false
            ))
            return
        }
        guard swiping else { return }
        let neighbours = target.pages.neighbours
        let width = translation.width
        let end: PageSwipeEnd.Target = width < 0
            ? neighbours.next.map { .page($0.id) } ?? (target.offersNewPage ? .newPage : .stay)
            : neighbours.previous.map { .page($0.id) } ?? .stay
        let half = target.barWidth * 0.5
        let passedHalf = abs(width) > half
        let thrownThatWay = abs(flung) > half && (flung < 0) == (width < 0)
        target.onSwipeEnd(PageSwipeEnd(
            target: passedHalf || thrownThatWay ? end : .stay,
            direction: width < 0 ? -1 : 1,
            velocity: velocity.width
        ))
        DispatchQueue.main.async { self.swiping = false }
    }

    /// The system took the finger away: the page goes back to its place.
    func cancelled(on target: PageBarDragTarget) {
        if pulling {
            pulling = false
            target.onPullEnd(PagePullEnd(translation: .zero, velocity: 0, cancelled: true))
        }
        guard swiping else { return }
        swiping = false
        target.onSwipeEnd(PageSwipeEnd(
            target: .stay, direction: target.swipeOffset.wrappedValue < 0 ? -1 : 1, velocity: 0
        ))
    }

    private func pullDistance(_ translation: CGSize) -> CGSize {
        CGSize(width: translation.width - pullOrigin.width, height: translation.height - pullOrigin.height)
    }
}

/// Reads the finger for a `PageBarDrag`, beside the bar's own buttons.
struct PageBarDragGesture: ViewModifier {
    let drag: PageBarDrag
    let target: PageBarDragTarget
    var mask: GestureMask = .all

    /// Resets when the drag ends in any way. A system gesture or a call ends
    /// it without `onEnded`, and the page must not stay where it was left.
    @GestureState private var fingerDown = false
    @State private var letGo = false

    func body(content: Content) -> some View {
        content
            .simultaneousGesture(gesture, including: mask)
            .onChange(of: fingerDown) { _, down in
                guard !down else {
                    letGo = false
                    return
                }
                guard !letGo else { return }
                drag.cancelled(on: target)
            }
    }

    private var gesture: some Gesture {
        // Global: the bar itself moves and shrinks under the finger.
        DragGesture(minimumDistance: BrowserChromeGestures.minimumDistance, coordinateSpace: .global)
            .updating($fingerDown) { _, down, _ in down = true }
            .onChanged { drag.moved($0.translation, on: target) }
            .onEnded { value in
                guard drag.isActive else { return }
                letGo = true
                drag.ended(
                    value.translation, flung: value.predictedEndTranslation.width, velocity: value.velocity, on: target
                )
            }
    }
}

/// Bottom browser chrome: two rows of floating Liquid Glass, bottom to top.
///
///   [pages] [+] [⋯]    the dock: the open pages, a new page, the page menu
///   [history] [+] [spaces]  the same dock over the overview: history, a new
///                           page and the way to the spaces
///   [navigation bar]   the full-width address bar, handed in as `navBar`
///   [menu panel]       only while the page menu is open: it grows above the bar
///
/// Minimal mode (`hidesTopBar`) drops the navigation bar and shows the dock
/// alone; the bar's controls move to the menu's last row and its swipe to the
/// dock. Nothing spans the screen edge to edge and nothing has a hard edge:
/// the page stays visible behind the glass.
struct MiniBrowserChrome<NavBar: View>: View {
    var model: MiniBrowserModel
    var pages: OpenPagesStore
    let space: ZenSpace
    let allSpaces: [ZenSpace]
    /// Whether saving into a space is offered. Signed out the pin tile and its
    /// saved-to row are gone, and the row of page tools closes up.
    var canSave = true
    /// Closes the mini-browser. The dock's middle control used to be a
    /// placeholder; it is the way out now that there is no sheet to swipe down.
    var onClose: () -> Void
    /// Set in the link sheet, where the page is no tab yet: the dock is the
    /// way out, "Keep tab" and the page menu.
    var onKeepTab: (() -> Void)?
    /// While the address is being typed the bar rides on the keyboard, and the
    /// dock would only sit under the keys: it is dropped then.
    var addressEditing = false
    /// A new page's search sheet waits under the screen's edge and rises from there.
    var sheetBelowScreen = false
    /// It goes there in view, over the overview's dock, from `sheetLift` above it.
    var sheetLeaves = false
    var sheetLift: CGFloat = 0
    /// A tapped suggestion goes through the same submit path as typed text.
    var onPickSuggestion: (String) -> Void
    /// The row that acts on what was typed opens it the way Return does.
    var onPickAddress: (String) -> Void = { _ in }
    /// A page from the history, picked from the list.
    var onPickVisit: (BrowserVisit) -> Void
    /// Opens the overview of the open pages.
    var onOpenPages: () -> Void
    /// The overview is up. The dock stays in place and its outer controls turn
    /// into the overview's: one set of buttons, never two stacked on each other.
    var overviewShown = false
    /// Whether the page's share sheet offers "Send to Device": signed in, on a web
    /// page, never in private browsing.
    var canSendToDevice = false
    /// Opens the list of devices for the page, from the menu's own entry.
    var onSendToDevice: () -> Void = {}
    /// Whether a page is open behind the overview, so there is a browser to leave.
    var onNewPage: () -> Void = {}
    /// Opens the browser's own history from the overview.
    var onOpenHistory: () -> Void = {}
    /// Opens the history itself, from the page menu's own entry.
    var onOpenVisits: () -> Void = {}
    /// Opens the list of downloads from the page menu.
    var onOpenDownloads: () -> Void = {}
    var onCloseAll: () -> Void = {}
    /// Opens or closes the page menu from the dock's ellipsis.
    var onToggleMenu: () -> Void = {}
    /// The top bar is away (minimal mode on a page): the dock alone stays,
    /// the menu ends with the navigation row and the dock swipes pages.
    var hidesTopBar = false
    /// Scrolled away in the two-row layout: the dock leaves and the address
    /// bar (drawn by `navBar`) shrinks into a small pill.
    var minimized = false
    /// The pill was tapped open: the dock fades in under the bar once it has
    /// grown, instead of rising with it as on a scroll up.
    var expandsFromTap = false
    /// Starts editing the address, from the menu's navigation row.
    var onBeginAddressEdit: () -> Void = {}
    /// Gives the address field the keyboard if editing is on but the field
    /// is not focused: a field cannot take it while a sheet is still up.
    var onFocusAddress: () -> Void = {}
    /// Back with nothing left to go back to, on a page a link opened.
    var onReturnToOpener: () -> Void = {}
    /// A sideways swipe on the dock: the page follows, the dock stays still.
    var onSwipeStart: () -> Void = {}
    var onSwipeMove: (CGFloat) -> Void = { _ in }
    var onSwipeEnd: (PageSwipeEnd) -> Void = { _ in }
    /// A pull up on the dock in minimal mode: the top bar's gesture to the
    /// pages, with the page following the finger.
    var onDockPullStart: () -> Void = {}
    var onDockPullChange: (CGSize) -> Void = { _ in }
    var onDockPullEnd: (PagePullEnd) -> Void = { _ in }
    /// A pull up on the menu sheet's address bar: the page follows the finger
    /// as from the top bar, with the sheet out of sight but still up.
    var onSheetPullStart: () -> Void = {}
    var onSheetPullChange: (CGSize) -> Void = { _ in }
    var onSheetPullEnd: (PagePullEnd) -> Void = { _ in }
    /// The navigation bar sits small in the dock's middle, in place of the
    /// new-page button: in a split, and always with the compact controls.
    var splitBar = false
    /// Drawn for the page in front, not for a split's resting half.
    var isFront = true
    /// The page menu's Split View row was tapped.
    var onSplitView: () -> Void = {}
    /// The page menu's split rows while the active tab is a split.
    var onSwapSplit: () -> Void = {}
    var onSeparateSplit: () -> Void = {}
    /// The navigation bar. It stays in place while the menu grows above it.
    @ViewBuilder var navBar: () -> NavBar
    /// The address sheet's width: the window's, so it reaches both edges even
    /// where the bar sits inside the safe area's side insets. In a split it is
    /// the active pane's, starting at `screenMinX`.
    var screenWidth: CGFloat = 0
    var screenMinX: CGFloat = 0
    /// The essentials row of the search layer, already resolved from its
    /// source. Empty when the row is off or the source has none.
    var essentials: [SearchEssential] = []

    @Environment(\.colorScheme) private var scheme
    @Environment(\.browserInk) private var inkOverride
    /// The app's ink, or the system's white on a private page.
    private var ink: Color { inkOverride ?? Palette.ink(scheme) }
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.spacesDrawer) private var spacesDrawer
    /// What the menu leaves to do once its sheet is gone: a sheet or the
    /// find bar cannot come up while the menu's sheet still is.
    @State private var afterMenuSheet: (() -> Void)?
    /// Where the menu's entries stand, as set under Settings → Page Menu.
    @AppStorage(PreferenceKeys.pageMenuLayout) private var storedMenuLayout = ""
    /// Settings' own switch: the browser hears every change of it at once.
    @AppStorage(PreferenceKeys.forceDark) private var forceDark = false
    /// The bookmark sheet, open over the page.
    @State private var bookmarkDraft: MiniBrowserModel.BookmarkDraft?
    /// The sheet's two pages, measured, so the sheet is exactly the height
    /// of the one on screen. Keyed by whether it is Site Settings.
    @State private var menuSheetPageHeights: [MiniBrowserModel.MenuPage: CGFloat] = [:]
    /// The sheet's detent, and the heights it may sit at. Normally that is
    /// one; while the sheet moves from one page's height to the other it
    /// holds both, because the system only animates a sheet between detents
    /// it already has.
    @State private var menuSheetDetent: PresentationDetent = .medium
    @State private var menuSheetDetents: Set<PresentationDetent> = [.medium]
    @State private var menuSheetResize = 0
    /// The spaces are open over the browser. An explicit `accessibilityHidden`
    /// overrides one from further out, so each one here folds this in.
    private var coveredByDrawer: Bool { spacesDrawer?.isOpen == true }
    /// Where the suggestions and the bar sit on screen.
    @State private var sheetFrame: CGRect = .zero
    /// The menu's navigation row, measured so its domain is laid out the same
    /// way as the top bar's.
    @State private var menuNavigationWidth: CGFloat = 0
    /// A sideways swipe on the dock is under way, and how the last one pointed.
    @State private var dockSwiping = false
    @State private var dockSwipeDirection: CGFloat = 1
    /// Where the finger was lost, so an interrupted swipe still settles.
    @GestureState private var dockFingerDown = false
    @State private var dockSwipeLetGo = false
    /// A pull upwards on the dock is under way, and where it took over.
    @State private var dockPulling = false
    @State private var dockPullOrigin: CGSize = .zero
    /// The dock's width: the threshold for a committed swipe.
    @State private var dockWidth: CGFloat = 0
    /// The finger is dragging on the menu sheet's row, any way: the address
    /// under it must not open when it lifts.
    @State private var sheetBarDragging = false
    /// The row is pulling the page up to the pages. The sheet is out of
    /// sight meanwhile, so the page under it is what the finger moves.
    @State private var sheetBarPulling = false
    /// Where the pull took over, so the page does not jump by the distance
    /// the gesture needed to recognise itself.
    @State private var sheetBarPullOrigin: CGSize = .zero
    /// Resets however the drag ends: a system gesture or a call ends it
    /// without `onEnded`, and the page must not stay where it was left.
    @GestureState private var sheetBarFingerDown = false
    @State private var sheetBarLetGo = false

    private var controlSide: CGFloat {
        overviewShown ? MiniBrowserChromeMetrics.overviewDockHeight : MiniBrowserChromeMetrics.dockHeight
    }
    /// The glyphs grow with their buttons.
    private var glyphSize: CGFloat { overviewShown ? 19 : 18 }

    private var motion: Animation {
        reduceMotion ? .easeOut(duration: 0.12) : .spring(response: 0.24, dampingFraction: 0.82)
    }

    /// The suggestion list's motion: short and ease-out, with no bounce, so a
    /// row arriving does not kick the panel. Reduce Motion keeps a quicker
    /// fade and drops the travel.
    private var suggestionMotion: Animation {
        reduceMotion ? .easeOut(duration: 0.12) : .easeOut(duration: 0.26)
    }

    private var menuOpen: Bool { model.menuExpanded }

    /// The sheet is up for as long as the address is edited. Without
    /// suggestions it folds down to the bar.
    private var showsSuggestions: Bool { addressEditing }
    /// Air above the first suggestion, inside the sheet.
    static var suggestionTopInset: CGFloat { MiniBrowserChromeMetrics.searchSheetTopInset }
    /// How far the sheet runs on below the bar: past the keyboard and off the
    /// screen, so it never shows a bottom edge.
    static var sheetRunout: CGFloat { 700 }
    /// A sheet's round top, well past the keyboard's own corners. Folded
    /// down to the bar it rounds less (concentric with the bar: its 22pt end
    /// plus the 14pt inset), and opens to the full curve in the same move as
    /// the list.
    private var sheetCornerRadius: CGFloat { model.suggestionRows.isEmpty && !showsEssentials ? 36 : MiniBrowserChromeMetrics.searchSheetCornerRadius }

    /// The essentials take the place of the suggestions while nothing has been
    /// typed: the field is empty, or still holds the page's own address. The
    /// first keystroke hands the space to the suggestions. A private page
    /// shows none: they belong to the normal profile.
    private var showsEssentials: Bool {
        addressEditing && !essentials.isEmpty && !model.isPrivate && addressUntyped
    }

    private var addressUntyped: Bool {
        let text = model.addressText.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return true }
        // The editor opens on the effective address (see
        // `prepareAddressForEditing`); the page's own one counts as well.
        return text == model.effectiveURL?.absoluteString
            || text == model.pageURL?.absoluteString
            || text == model.failedURL?.absoluteString
    }

    /// The essentials store, read here so the menu's tile and the search
    /// layer follow the settings page live.
    private var essentialsStore: SearchEssentialsStore { .shared }

    /// The page menu offers "Add to Essentials": the row is on and shows the
    /// custom set, and this is a normal page with a web address.
    private var offersAddToEssentials: Bool {
        essentialsStore.acceptsAdditions(signedIn: canSave)
            && !model.isPrivate
            && model.pageError == nil
            && isWebAddress(model.pageURL)
    }

    private func isWebAddress(_ url: URL?) -> Bool {
        guard let scheme = url?.scheme?.lowercased() else { return false }
        return scheme == "http" || scheme == "https"
    }

    /// The glass the suggestions and the bar sit on. The bar keeps its own
    /// glass on top.
    private var suggestionGlass: some View {
        SearchSheetGlass(cornerRadius: sheetCornerRadius)
    }

    var body: some View {
        VStack(spacing: MiniBrowserChromeMetrics.rowSpacing) {
            if menuOpen, !MiniBrowserChromeMetrics.menuInSheet {
                // The menu opens from the bar under the thumb, so when it has
                // to scroll (an iPhone held sideways) it starts at the bottom.
                ScrollsWhenTall(anchor: .bottom) {
                    menuPanel
                        .frame(maxWidth: .infinity)
                }
                .floatingGlassPanel(cornerRadius: 26)
                    // Grows out of the bar it sits on: quick, and with enough
                    // travel to read as a card unfolding rather than a fade.
                    .transition(
                        .asymmetric(
                            insertion: .scale(scale: 0.88, anchor: .bottom)
                                .combined(with: .opacity),
                            removal: .opacity
                                .combined(with: .scale(scale: 0.95, anchor: .bottom))
                        )
                    )
            }

            // Only while the address field is open. The suggestions and the
            // bar sit on one sheet of glass that runs from edge to edge and on
            // under the keyboard. The bar keeps its place in the tree, so the
            // field never loses the keyboard.
            if !hidesTopBar {
                VStack(spacing: 4) {
                    if showsEssentials {
                        ScrollsWhenTall(anchor: .bottom) {
                            essentialsRow
                                .frame(maxWidth: .infinity)
                        }
                        .scrollDismissesKeyboard(.never)
                        .transition(.opacity)
                    } else if addressEditing, !model.suggestionRows.isEmpty {
                        // The best match is the row above the bar: a list that has to
                        // scroll shows it first, and scrolling never drops the keyboard.
                        // On an iPhone held sideways the screen is shorter than the
                        // list, so it scrolls there instead of running off the top.
                        ScrollsWhenTall(anchor: .bottom) {
                            suggestionList
                                .frame(maxWidth: .infinity)
                        }
                        .scrollDismissesKeyboard(.never)
                        .transition(.opacity)
                    }

                    navBar()
                        .opacity(overviewShown && !splitBar && !sheetLeaves ? 0 : 1)
                        .allowsHitTesting(!overviewShown)
                        .accessibilityHidden(overviewShown || coveredByDrawer)
                }
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { sheetFrame = $0 }
                .background {
                    if showsSuggestions {
                        // A sheet from edge to edge that runs on under the
                        // keyboard, so the keyboard sits in it like in a system
                        // sheet instead of the list floating above the keys.
                        let reach = MiniBrowserChromeMetrics.sheetReach(
                            barFrame: sheetFrame.offsetBy(dx: -screenMinX, dy: 0),
                            windowWidth: screenWidth
                        )
                        suggestionGlass
                            .padding(.top, -Self.suggestionTopInset)
                            .padding(.leading, -reach.leading)
                            .padding(.trailing, -reach.trailing)
                            .padding(.bottom, -Self.sheetRunout)
                            .transition(.opacity)
                    }
                }
                // The small bar moves down into the dock's row. Under it:
                // over the overview the plus is printed on the bar's glass.
                .offset(y: barInDock ? barDrop : 0)
                // Out of sight under the screen's edge, home indicator and all.
                // At first the height is still that of the bar it opens from.
                .offset(y: sheetBelowScreen
                    ? max(sheetFrame.height, 170) + Self.suggestionTopInset + (sheetLeaves ? 100 : 60)
                    : sheetLeaves ? -sheetLift : 0)
                // There at once and whole: what shows is only the way up.
                .transaction(value: sheetBelowScreen) { if sheetBelowScreen, !sheetLeaves { $0.animation = nil } }
                // Over the dock only as the search sheet, which goes down past it.
                .zIndex(addressEditing ? 1 : -1)
            }

            if !addressEditing || sheetLeaves, !minimized {
                dockRow
                    // Sinks and fades under the bar that shrinks into its place.
                    .transition(dockTransition)
            }
        }
        // No `GlassEffectContainer` around the chrome on purpose. A container
        // merges neighbouring glass into one effect, so as soon as the menu or
        // the suggestion list grows in, the bar and dock that were already on
        // screen change their look. Each control keeps its own `.glassEffect`
        // so the chrome looks the same whatever is open.
        .onChange(of: model.addressText) { _, _ in
            model.refreshSuggestions(isEditing: addressEditing)
        }
        .onChange(of: addressEditing) { _, editing in
            model.refreshSuggestions(isEditing: editing)
        }
        .sheet(isPresented: menuSheetShown, onDismiss: runAfterMenuSheet) {
            menuSheet
        }
        .sheet(item: $bookmarkDraft) { draft in
            BrowserBookmarkSheet(draft: draft, model: model, scheme: scheme)
        }
        // A private page that locks takes its bookmark sheet along: its
        // title and address stay under the cover.
        .onReceive(NotificationCenter.default.publisher(for: PrivateTabLock.didLock)) { _ in
            if PrivateTabLock.shared.isLocked(page: model.privateLockID) { bookmarkDraft = nil }
        }
        .animation(motion, value: overviewShown)
        .animation(motion, value: model.menuExpanded)
        .animation(motion, value: model.menuPage)
        // The list arrives on its own, so its own motion is what carries it:
        // the column's height and the rows' opacity together.
        .animation(suggestionMotion, value: model.suggestionRows)
        .animation(suggestionMotion, value: showsEssentials)
        // Chrome, not content: the rows have fixed 44pt metrics, so type stops
        // at the first accessibility size instead of overflowing the bar.
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        // This chrome's appearance, a switch of tabs and, in a split, taking
        // over from the other half's tell a page it is the one in front now.
        .onChange(of: isFront ? ObjectIdentifier(model) : nil, initial: true) { _, front in
            if front != nil { model.pageDidBecomeActive() }
        }
    }

    // MARK: - Dock

    /// The navigation bar is the dock's middle (a split, the compact controls).
    private var barInDock: Bool { splitBar && !addressEditing && !minimized }
    /// From the bar's own row down to the dock's, middle on middle.
    private var barDrop: CGFloat {
        let bar = overviewShown
            ? MiniBrowserChromeMetrics.overviewNewPageSize.height : MiniBrowserChromeMetrics.navBarHeight
        return MiniBrowserChromeMetrics.rowSpacing + (controlSide + bar) / 2
    }

    private var dockTransition: AnyTransition {
        let slide = AnyTransition.opacity.combined(with: .scale(scale: 0.85, anchor: .bottom))
        guard expandsFromTap, !reduceMotion else { return slide }
        return .asymmetric(
            insertion: .opacity.animation(.easeOut(duration: 0.22).delay(0.1)),
            removal: slide
        )
    }

    /// The loading pill over the dock in minimal mode, and its gap to it.
    private static var loadingPillHeight: CGFloat { 6 }
    private static var loadingPillGap: CGFloat { 8 }

    /// The dock: the open pages, a new page and the page menu. In minimal mode
    /// it is the whole chrome, so it carries the loading line and the sideways
    /// swipe that the top bar has otherwise.
    private var dockContent: some View {
        HStack(spacing: 10) {
            leadingControl
            Spacer(minLength: 0)
            // A new page, on a page and over the overview alike: the dock
            // reads the same in both, so nothing trades places.
            middleControl
            Spacer(minLength: 0)
            // The way out on a page; over the overview, the way to
            // the spaces behind the browser.
            trailingControl
        }
        .overlay(alignment: .top) {
            if hidesTopBar {
                // The bar's whole fill has no bar to sit in: the same progress
                // as a pill of glass that floats a little above the dock and
                // grows from the left as the page loads.
                LoadingFill(
                    isLoading: model.isLoading,
                    progress: model.estimatedProgress,
                    // Darker on a light page, lighter on a dark one: plain
                    // glass alone is hard to see that thin.
                    tint: ink.opacity(0.12),
                    glassPill: true
                )
                .frame(height: Self.loadingPillHeight)
                .offset(y: -(Self.loadingPillHeight + Self.loadingPillGap))
                .id(pages.active?.id)
                .allowsHitTesting(false)
            }
        }
        // Pulls the outer buttons inwards. The navigation bar above keeps its
        // full width. The loading pill sits on the buttons' own width.
        .padding(.horizontal, 7)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { dockWidth = $0 }
    }

    @ViewBuilder
    private var dockRow: some View {
        Group {
            if hidesTopBar {
                dockContent
                    // The gaps between the buttons must count too, or a swipe
                    // that starts there never reaches the row's gesture; and
                    // so must a strip above the glass, where the bar would be.
                    .contentShape(TopReachingRectangle(
                        // Not over the overview's cards, nor over the menu's
                        // last row right above the dock.
                        reach: overviewShown || menuOpen ? 0 : MiniBrowserChromeMetrics.dockSwipeReach
                    ))
                    // The link sheet has no other tabs to swipe or pull to.
                    .simultaneousGesture(dockSwipeGesture, including: onKeepTab == nil ? .all : .subviews)
            } else {
                dockContent
            }
        }
        .onChange(of: dockFingerDown) { _, down in
            guard !down else {
                dockSwipeLetGo = false
                return
            }
            if dockPulling, !dockSwipeLetGo {
                dockPulling = false
                onDockPullEnd(PagePullEnd(translation: .zero, velocity: 0, cancelled: true))
            }
            guard dockSwiping, !dockSwipeLetGo else { return }
            dockSwiping = false
            onSwipeEnd(PageSwipeEnd(target: .stay, direction: dockSwipeDirection, velocity: 0))
        }
        .transition(.opacity)
    }

    /// Past the last page there is a new one, as in Safari. Not from a page
    /// that is itself still empty.
    private var offersNewPage: Bool { pages.neighbours.next == nil && model.pageURL != nil }

    /// A dock button's action, unless the finger was swiping or pulling on
    /// the dock: a button the drag started on still sees its lift as a tap.
    private func dockTap(_ action: @escaping () -> Void) -> () -> Void {
        { guard !dockSwiping, !dockPulling else { return }; action() }
    }

    /// The top bar's gestures, on the dock that stays still: sideways only
    /// the page follows the finger; upwards the page is pulled to the pages.
    private var dockSwipeGesture: some Gesture {
        DragGesture(minimumDistance: BrowserChromeGestures.minimumDistance, coordinateSpace: .global)
            .updating($dockFingerDown) { _, down, _ in down = true }
            .onChanged { value in
                if !dockSwiping, !dockPulling {
                    // Over the overview the page is already on its card.
                    switch BrowserChromeGestures.classify(value.translation, allowsUp: !overviewShown) {
                    case .up:
                        dockPulling = true
                        dockPullOrigin = value.translation
                        onDockPullStart()
                    case .sideways:
                        dockSwiping = true
                        dockSwipeDirection = value.translation.width < 0 ? -1 : 1
                        onSwipeStart()
                    case .none:
                        return
                    }
                }
                if dockPulling {
                    onDockPullChange(CGSize(
                        width: value.translation.width - dockPullOrigin.width,
                        height: value.translation.height - dockPullOrigin.height
                    ))
                    return
                }
                let width = value.translation.width
                dockSwipeDirection = width < 0 ? -1 : 1
                let neighbours = pages.neighbours
                let hasTarget = width < 0
                    ? neighbours.next != nil || offersNewPage
                    : neighbours.previous != nil
                // The page moves as one with the finger; the dock does not move.
                onSwipeMove(width * (hasTarget ? 1 : 0.2))
            }
            .onEnded { value in
                if dockPulling {
                    dockSwipeLetGo = true
                    // A beat later: the lifted finger must not count as a tap
                    // on the button under it.
                    DispatchQueue.main.async { dockPulling = false }
                    onDockPullEnd(PagePullEnd(
                        translation: CGSize(
                            width: value.translation.width - dockPullOrigin.width,
                            height: value.translation.height - dockPullOrigin.height
                        ),
                        velocity: value.velocity.height,
                        cancelled: false
                    ))
                    return
                }
                guard dockSwiping else { return }
                dockSwipeLetGo = true
                let neighbours = pages.neighbours
                let width = value.translation.width
                let flung = value.predictedEndTranslation.width
                let target: PageSwipeEnd.Target
                switch width < 0 {
                case true: target = neighbours.next.map { .page($0.id) } ?? (offersNewPage ? .newPage : .stay)
                case false: target = neighbours.previous.map { .page($0.id) } ?? .stay
                }
                let passedHalf = abs(width) > dockWidth * 0.5
                let thrownThatWay = abs(flung) > dockWidth * 0.5 && (flung < 0) == (width < 0)
                onSwipeEnd(PageSwipeEnd(
                    target: passedHalf || thrownThatWay ? target : .stay,
                    direction: width < 0 ? -1 : 1,
                    velocity: value.velocity.width
                ))
                DispatchQueue.main.async { dockSwiping = false }
            }
    }


    // MARK: - Essentials

    /// The essentials in the search layer: tiles above the field, opened like
    /// a typed address. A custom tile can be removed with a long press.
    private var essentialsRow: some View {
        SearchEssentialsGrid(
            essentials: essentials,
            tileHeight: 50,
            onOpen: { onPickAddress($0.url) },
            onRemove: { essential in
                guard let id = essential.customID else { return }
                essentialsStore.removeCustom(id: id)
            }
        )
        .searchEssentialsInsets()
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text("essentials.title"))
    }

    // MARK: - Suggestions

    /// Part of the address editing state, not a new layer: the rows sit on the
    /// same glass as the bar and use the menu's ink and row height.
    ///
    /// One list, keyed by what each row says. The model merges the history and
    /// the answer, and a row that stays is not rebuilt when the rows around it
    /// change.
    ///
    /// The model's order is best first. Drawn from the bar upwards, so the best
    /// match is right above the field, nearest to the thumb.
    private var suggestionList: some View {
        let rows = model.suggestionRows
        return VStack(spacing: 0) {
            ForEach(rows.reversed()) { row in
                suggestionRow(row, last: row.id == rows.first?.id)
                    // Only the rows that come or go fade; the rest stay still.
                    .transition(.opacity)
            }
        }
        .modifier(SuggestionSwipes())
        .padding(.top, 4)
        .accessibilityElement(children: .contain)
    }

    /// One line per row: a page prints only its name, a search its phrase.
    /// The arrow on the right puts the row into the field without opening it,
    /// as in most browsers.
    private func suggestionRow(_ row: AddressSuggestion, last: Bool) -> some View {
        Button {
            if let submit = row.submit {
                onPickAddress(submit)
            } else if let visit = row.visit {
                onPickVisit(visit)
            } else {
                onPickSuggestion(row.text)
            }
        } label: {
            AddressSuggestionRowLabel(row: row, typed: model.addressText, ink: ink)
        }
        .buttonStyle(SuggestionPressStyle())
        // On top of the row, so its own tap wins.
        .overlay(alignment: .trailing) {
            Button {
                model.addressText = row.visit?.displayAddress ?? row.text
            } label: {
                Image(systemName: "arrow.up.right")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(ink.opacity(0.5))
                    .frame(width: 44, height: 44)
                    .contentShape(Circle())
            }
            .buttonStyle(SuggestionPressStyle())
            .accessibilityLabel(Text("browser.complete_suggestion"))
        }
        .overlay(alignment: .bottom) {
            if !last { AddressSuggestionDivider() }
        }
        .modifier(StopSuggestingAction(action: row.visit.map { visit in { model.stopSuggesting(visit) } }))
    }

    /// The open pages, or the archive once the overview is up. One piece of
    /// glass: only what is printed on it changes.
    @ViewBuilder
    private var leadingControl: some View {
        if onKeepTab == nil { pagesControl } else { closeButton }
    }

    private var pagesControl: some View {
        let count = pages.pages.count
        return pageOrOverview {
            Button(action: dockTap(onOpenPages)) {
                PageCountBadge(count: count)
                    .foregroundStyle(ink)
                    .frame(width: controlSide, height: controlSide)
                    .contentShape(Capsule())
            }
            .buttonStyle(GlassPressStyle())
            .accessibilityLabel(Text("browser.page_count \(count)"))
        } overview: {
            // A tap opens the archive, a long press closes everything.
            DockMenuButton(
                systemImage: "archivebox",
                pointSize: glyphSize,
                ink: ink,
                accessibilityLabel: String(localized: "archive.title"),
                menuTitle: String(localized: "kept.close_all"),
                menuImage: "xmark",
                // Tabs kept open are closed one by one.
                menuEnabled: pages.tabs.contains { !$0.staysOpen },
                onTap: dockTap(onOpenHistory),
                onMenuAction: onCloseAll
            )
            .frame(width: controlSide, height: controlSide)
        }
        .floatingGlassCapsule()
    }

    /// A new page, the middle of the dock: a wide capsule, on a page and over
    /// the overview alike.
    private var newPageButton: some View {
        Button(action: dockTap {
            AppServices.haptics.mediumImpact()
            onNewPage()
        }) {
            Image(systemName: "plus")
                .font(.system(size: overviewShown ? 20 : 19, weight: .semibold))
                .foregroundStyle(ink)
                .frame(
                    width: overviewShown
                        ? MiniBrowserChromeMetrics.overviewNewPageSize.width : MiniBrowserChromeMetrics.newPageWidth,
                    height: overviewShown ? MiniBrowserChromeMetrics.overviewNewPageSize.height : 42
                )
                .contentShape(Capsule())
        }
        .buttonStyle(GlassPressStyle())
        .accessibilityLabel(Text("kept.new_page"))
    }

    /// The link sheet's page becomes a tab. In the new-page button's place.
    private func keepTabButton(_ action: @escaping () -> Void) -> some View {
        Button(action: dockTap(action)) {
            Text("kept.keep_tab")
                .zenFont(16, weight: .semibold, design: .rounded)
                .foregroundStyle(ink)
                .lineLimit(1)
                .padding(.horizontal, 22)
                .frame(minWidth: MiniBrowserChromeMetrics.newPageWidth, minHeight: 42)
                .contentShape(Capsule())
        }
        .buttonStyle(GlassPressStyle())
        .floatingGlassCapsule()
    }

    /// One piece of glass that prints the page's control or the overview's.
    /// Only the one in use exists: VoiceOver does not honour
    /// `accessibilityHidden` on controls inside glass, so a faded-out twin
    /// would still be read out.
    private func pageOrOverview<Page: View, Overview: View>(
        @ViewBuilder page: () -> Page,
        @ViewBuilder overview: () -> Overview
    ) -> some View {
        ZStack {
            if overviewShown {
                overview().transition(.opacity)
            } else {
                page().transition(.opacity)
            }
        }
        // The dock moves down from a split's upper half with the overview:
        // the control coming in rides along instead of waiting at the bottom.
        .geometryGroup()
    }

    /// The middle of the dock. Without a drawer it is the way out. With the
    /// spaces behind the browser it opens a new page, the same in both modes.
    @ViewBuilder
    private var middleControl: some View {
        if let onKeepTab {
            keepTabButton(onKeepTab)
        } else if splitBar {
            // Only the glyph: the glass under it is the address bar's. On the
            // page it is not there at all, or VoiceOver would still find it.
            ZStack {
                if overviewShown, addressEditing {
                    // The bar is still the search sheet going down over the
                    // dock: the button needs a glass of its own until then.
                    newPageButton.floatingGlassCapsule()
                } else if overviewShown {
                    newPageButton.transition(.opacity)
                } else {
                    Color.clear
                        .frame(width: MiniBrowserChromeMetrics.newPageWidth, height: 42)
                        .allowsHitTesting(false)
                }
            }
            .geometryGroup()
        } else if spacesDrawer != nil {
            newPageButton
                .floatingGlassCapsule()
        } else {
            closeButton
        }
    }

    /// The trailing control: the page's menu on a page, the way to the spaces
    /// over the overview. One piece of glass, balanced with the leading one,
    /// so the plus stays centred in the row.
    @ViewBuilder
    private var trailingControl: some View {
        pageOrOverview {
            if spacesDrawer != nil || splitBar || onKeepTab != nil {
                pageMenuButton
            } else {
                closeButton
            }
        } overview: {
            if spacesDrawer != nil {
                spacesButton
            } else {
                closeButton
            }
        }
    }

    /// The way to the spaces from the overview.
    private var spacesButton: some View {
        Button(action: dockTap { spacesDrawer?.open() }) {
            Image(systemName: "laptopcomputer")
                .font(.system(size: glyphSize, weight: .semibold))
                .foregroundStyle(ink)
                .frame(width: controlSide, height: controlSide)
                .contentShape(Capsule())
                .floatingGlassCapsule()
        }
        .buttonStyle(GlassPressStyle())
        .accessibilityLabel(Text("Show spaces"))
    }

    /// The page's own menu, the ellipsis.
    private var pageMenuButton: some View {
        Button(action: dockTap { withAnimation(motion) { onToggleMenu() } }) {
            Image(systemName: "ellipsis")
                .font(.system(size: glyphSize, weight: .semibold))
                .foregroundStyle(ink)
                .frame(width: controlSide, height: controlSide)
                .contentShape(Capsule())
                .floatingGlassCapsule()
        }
        .buttonStyle(GlassPressStyle())
        .accessibilityLabel(Text(menuOpen ? "browser.close_menu" : "browser.more"))
    }

    /// Closes the mini-browser. As big as the other side button.
    private var closeButton: some View {
        Button(action: dockTap(onClose)) {
            Image(systemName: "xmark")
                .font(.system(size: glyphSize - 1, weight: .semibold))
                .foregroundStyle(ink)
                .frame(width: controlSide, height: controlSide)
                .contentShape(Capsule())
                // Inside the label on purpose: the pressed state has to move
                // the whole pill, not only the glyph on it.
                .floatingGlassCapsule()
        }
        .buttonStyle(GlassPressStyle())
        .accessibilityLabel(Text("browser.close"))
    }

    // MARK: - Expanded menu

    /// Site Settings and Extensions share the menu's glass panel and navigation row.
    private var menuPanel: some View {
        VStack(spacing: 0) {
            menuPage
            // The bar in the dock's middle has room for the address only.
            if hidesTopBar || splitBar {
                menuNavigationRow
                    .padding(.top, 14)
            }
        }
        .padding(14)
    }

    @ViewBuilder
    private var menuPage: some View {
        if model.menuPage == .siteSettings, let host = model.blockingHost {
            siteSettingsPage(host: host)
        } else if #available(iOS 18.4, *), model.menuPage == .extensions {
            VStack(spacing: 8) {
                menuPageHeader(Text(verbatim: "Extensions"))
                ExtensionActionRows(closeMenu: closeMenu(then:))
            }
        } else {
            expandedContent
        }
    }

    // MARK: - Menu sheet (iPhone)

    private var menuSheetShown: Binding<Bool> {
        Binding(
            get: { MiniBrowserChromeMetrics.menuInSheet && model.menuExpanded },
            set: { shown in
                if !shown, model.menuExpanded { model.collapseMenu() }
            }
        )
    }

    /// The menu's page over its navigation row. The row is there in both
    /// modes: the sheet covers the bar it would otherwise stand in for. The
    /// page scrolls only when it is taller than the screen (an iPhone held
    /// sideways); the row stays at the bottom.
    private var menuSheet: some View {
        ScrollView(.vertical) {
            // Each subpage pushes in from the side like a navigation page,
            // and the sheet follows to the new page's height in the same
            // move. The pages overlap while they pass, so the column is never
            // both of them stacked.
            ZStack(alignment: .top) {
                menuSheetPage(model.menuPage) { menuPage }
                    .id(model.menuPage)
                    .transition(.move(edge: model.menuPage == .main ? .leading : .trailing))
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .bottom, spacing: MiniBrowserChromeMetrics.menuSheetNavSpacing) {
            menuNavigationRow
                // The row stands in for the top bar: pulled up, it takes
                // the page along to the pages.
                .contentShape(Rectangle())
                .simultaneousGesture(sheetBarGesture, including: onKeepTab == nil ? .all : .subviews)
                .onChange(of: sheetBarFingerDown) { _, down in
                    guard !down else {
                        sheetBarLetGo = false
                        return
                    }
                    // A system gesture took the finger: no `onEnded` comes,
                    // so the address takes taps again and the page goes back.
                    guard !sheetBarLetGo else { return }
                    sheetBarDragging = false
                    guard sheetBarPulling else { return }
                    endSheetBarPull(PagePullEnd(translation: .zero, velocity: 0, cancelled: true))
                }
                .padding(.horizontal, MiniBrowserChromeMetrics.menuSheetSideInset)
        }
        .environment(\.menuCardRadius, MiniBrowserChromeMetrics.menuSheetCardRadius)
        // The chrome is light or dark with the page under it, not with the
        // system. The sheet's glass is drawn by the system, so it is told the
        // same appearance; otherwise a dark page's white ink and switches sat
        // on light glass.
        .preferredColorScheme(scheme)
        // While the row pulls the page, the sheet and its dimming are out of
        // sight but still up, so the finger keeps its hold on the row.
        .background(SheetContainerFader(hidden: sheetBarPulling))
        .onChange(of: menuSheetHeight, initial: true) { old, new in
            resizeMenuSheet(from: old, to: new)
        }
        .presentationDetents(menuSheetDetents, selection: $menuSheetDetent)
        .presentationDragIndicator(.hidden)
    }

    /// One of the sheet's pages in its inset, measured. A new height moves
    /// the sheet with the menu's motion instead of snapping it there.
    private func menuSheetPage<Page: View>(
        _ key: MiniBrowserModel.MenuPage,
        @ViewBuilder page: () -> Page
    ) -> some View {
        page()
            .padding(.horizontal, MiniBrowserChromeMetrics.menuSheetSideInset)
            .padding(.top, MiniBrowserChromeMetrics.menuSheetTopInset)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height in
                menuSheetPageHeights[key] = height
            }
    }

    /// The page, the air above the row and the row. Below it the sheet keeps
    /// its own safe area.
    private var menuSheetHeight: CGFloat {
        let page = menuSheetPageHeights[model.menuPage] ?? menuSheetPageHeights[.main] ?? 0
        return page
            + MiniBrowserChromeMetrics.menuSheetNavSpacing
            + MiniBrowserChromeMetrics.menuNavBarHeight
    }

    /// Moves the sheet to a page's height. The first height is simply set;
    /// a later one is added next to the current, selected with animation so
    /// the system moves the sheet there, and the old one is dropped once it
    /// has.
    private func resizeMenuSheet(from old: CGFloat, to new: CGFloat) {
        guard new > 0 else { return }
        let target = PresentationDetent.height(new)
        guard old > 0, menuSheetDetents != [target] else {
            menuSheetDetents = [target]
            menuSheetDetent = target
            return
        }
        menuSheetResize += 1
        let resize = menuSheetResize
        menuSheetDetents = [menuSheetDetent, target]
        withAnimation(motion) { menuSheetDetent = target }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
            guard resize == menuSheetResize else { return }
            menuSheetDetents = [target]
        }
    }

    /// Closes the menu, then does what the row asked for. With the menu in a
    /// sheet that waits for the sheet to be gone; the panel goes at once.
    private func closeMenu(then action: @escaping () -> Void) {
        guard MiniBrowserChromeMetrics.menuInSheet, model.menuExpanded else {
            withAnimation(motion) { model.collapseMenu() }
            action()
            return
        }
        afterMenuSheet = action
        model.collapseMenu()
    }

    private func runAfterMenuSheet() {
        // The sheet can go while a finger is still on its row, and then the
        // row's gesture never ends: nothing of it may outlive the sheet.
        if sheetBarPulling, !sheetBarLetGo {
            onSheetPullEnd(PagePullEnd(translation: .zero, velocity: 0, cancelled: true))
        }
        sheetBarDragging = false
        sheetBarPulling = false
        let action = afterMenuSheet
        afterMenuSheet = nil
        action?()
    }

    /// A pull up on the sheet's navigation row, the top bar's own gesture:
    /// the sheet goes out of sight and the page follows the finger from the
    /// first point on, shrinking towards its card. Let go far enough up, the
    /// page lands on its card and the sheet is gone; pulled back, the page
    /// returns and the sheet with it. Sideways means nothing here: the page
    /// switch stays with the bar and the dock.
    private var sheetBarGesture: some Gesture {
        DragGesture(minimumDistance: BrowserChromeGestures.minimumDistance, coordinateSpace: .global)
            .updating($sheetBarFingerDown) { _, down, _ in down = true }
            .onChanged { value in
                sheetBarDragging = true
                if !sheetBarPulling {
                    guard BrowserChromeGestures.classify(value.translation, allowsUp: true) == .up else { return }
                    sheetBarPulling = true
                    sheetBarPullOrigin = value.translation
                    onSheetPullStart()
                }
                onSheetPullChange(CGSize(
                    width: value.translation.width - sheetBarPullOrigin.width,
                    height: value.translation.height - sheetBarPullOrigin.height
                ))
            }
            .onEnded { value in
                defer {
                    // A beat later: the address button may still take the
                    // lifted finger as a tap on itself.
                    DispatchQueue.main.async { sheetBarDragging = false }
                }
                sheetBarLetGo = true
                guard sheetBarPulling else { return }
                endSheetBarPull(PagePullEnd(
                    translation: CGSize(
                        width: value.translation.width - sheetBarPullOrigin.width,
                        height: value.translation.height - sheetBarPullOrigin.height
                    ),
                    velocity: value.velocity.height,
                    cancelled: false
                ))
            }
    }

    /// Hands the end of the pull to the page. If the page went to the pages
    /// the menu is closed by now and its sheet goes unseen; if the page came
    /// back, so does the sheet.
    private func endSheetBarPull(_ end: PagePullEnd) {
        onSheetPullEnd(end)
        if model.menuExpanded { sheetBarPulling = false }
    }

    /// The page menu's last row in minimal mode: the same navigation row the
    /// top bar would show, a touch taller and sitting a little narrower than
    /// the menu's rows, so the pill reads as its own row rather than one of
    /// the options. Back, forward and reload do their thing and close the
    /// menu; the address closes it and opens the editor in its usual place,
    /// where the suggestions are anchored, never inside the panel.
    private var menuNavigationRow: some View {
        let back = model.canStepBack || pages.active?.openerID != nil
        return BrowserNavigationBar(
            canGoBack: back,
            canGoForward: model.canGoForward,
            isLoading: model.isLoading,
            progress: model.estimatedProgress,
            addressText: MiniBrowserTopBar.addressText(for: model),
            addressSymbol: MiniBrowserTopBar.symbol(
                for: model.pageError == nil ? model.effectiveURL : nil,
                notSecure: model.loadedUnderCertificateException
            ),
            addressTitle: MiniBrowserTopBar.accessibilityTitle(for: model),
            connectionLabel: MiniBrowserTopBar.connectionLabel(for: model),
            addressDimmed: model.pageHost.isEmpty,
            pageID: pages.active?.id,
            width: $menuNavigationWidth,
            onBack: {
                if model.canStepBack { model.goBack() } else { onReturnToOpener() }
                withAnimation(motion) { model.collapseMenu() }
            },
            onForward: {
                model.goForward()
                withAnimation(motion) { model.collapseMenu() }
            },
            history: .menu(for: pages.active, model: model, in: pages) { entry in
                if entry.target == .opener, let page = pages.active { pages.closeToOpener(page.id) } else { model.go(to: entry) }
                withAnimation(motion) { model.collapseMenu() }
            },
            onAddress: {
                guard !sheetBarDragging else { return }
                guard MiniBrowserChromeMetrics.menuInSheet, model.menuExpanded else {
                    closeMenu(then: onBeginAddressEdit)
                    return
                }
                // The editor and its suggestions come up while the sheet goes
                // down, not after it: one move instead of two in a row. The
                // keyboard follows as soon as the field can take it.
                afterMenuSheet = onFocusAddress
                onBeginAddressEdit()
            },
            onReload: {
                if model.isLoading { model.stopLoading() } else { model.reload() }
                withAnimation(motion) { model.collapseMenu() }
            },
            onHardReload: {
                model.hardReload()
                withAnimation(motion) { model.collapseMenu() }
            },
            onReloadWithoutBlocking: {
                model.reloadWithoutBlocking()
                withAnimation(motion) { model.collapseMenu() }
            },
            offersReloadWithoutBlocking: model.offersReloadWithoutBlocking,
            onCopy: model.effectiveURL == nil ? nil : CopyLinkAction(
                copy: model.copyCurrentLink,
                done: { withAnimation(motion) { model.collapseMenu() } }
            ),
            height: MiniBrowserChromeMetrics.menuNavBarHeight
        )
        // Inside the panel's inset, so the pill sits a little narrower than
        // the menu's rows while keeping the taller height.
        .padding(.horizontal, MiniBrowserChromeMetrics.menuNavBarSpread)
    }

    /// The menu's second page. Its header is a quiet inline nav bar: the
    /// chevron at the leading edge, title and site centred, both a touch
    /// smaller so the row still belongs to the panel. Its groups are the
    /// menu's own flat cards.
    private func siteSettingsPage(host: String) -> some View {
        VStack(spacing: 8) {
            menuPageHeader(Text("browser.site_settings"), site: blockingSiteKey(host))
            menuCards(.site)
            SiteSettingsControls(host: host, permissions: model.sitePermissions, scheme: scheme)
            pinSavedCard
        }
    }

    /// A moved switch ends a page loaded without blocking, so the switch never
    /// reads on over an unblocked page.
    private func siteBlockingChanged() {
        model.endBlockingBypass()
        model.blockingSettingsDidChange()
    }

    private func menuPageHeader(_ title: Text, site: String? = nil) -> some View {
        ZStack {
            VStack(spacing: 0) {
                title
                    .zenFont(16, weight: .semibold, design: .rounded)
                    .foregroundStyle(Color.primary)
                if let site {
                    Text(site)
                        .zenFont(12, design: .rounded)
                        .foregroundStyle(Color.primary.opacity(0.55))
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
            }
            // Clear of the chevron on both sides, so a long site name shrinks
            // in the middle instead of running under the button.
            .padding(.horizontal, 52)
            .frame(maxWidth: .infinity)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)

            HStack(spacing: 0) {
                Button {
                    withAnimation(motion) { model.closeMenuPage() }
                } label: {
                    Image(systemName: "chevron.backward")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(Color.primary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(GlyphPressStyle())
                .accessibilityLabel(Text("browser.back"))

                Spacer(minLength: 0)
            }
        }
        .frame(minHeight: 44)
    }

    /// The menu's first page: tiles, cards of rows and tiles again, each entry where `menuLayout` has it. Everything inside shares the
    /// panel's single outer inset, so rows, tiles and the pin row start on the
    /// same edge on every side. Copy Link is in the navigation row, beside the
    /// reload.
    private var expandedContent: some View {
        VStack(spacing: 8) {
            menuTiles(.top)
            menuCards(.main)
            menuTiles(.bottom)
            pinSavedCard
        }
    }

    // MARK: - Menu entries

    private var menuLayout: PageMenuLayout { PageMenuLayout(stored: storedMenuLayout) }

    private var menuNames: PageMenuNames {
        // Without the capability every save lands as a pin, whatever the
        // setting says.
        PageMenuNames(
            tabKind: model.allowsNormalTabs ? model.saveKind : .pinned,
            bookmarks: model.offersBookmarks, essentials: offersAddToEssentials,
            isEssential: isEssential
        )
    }

    /// The tab's own entries. The link sheet's page is no tab yet.
    private var offersTabEntries: Bool { onKeepTab == nil }

    /// Whether an entry has something to do on this page. What is false here
    /// takes no room, wherever the layout has it.
    private func isOffered(_ item: PageMenuItem) -> Bool {
        switch item {
        case .downloads, .desktopSite, .pageZoom, .reader, .find, .share: return true
        case .extensions: return BrowserExtensions.hasRunning && !model.isPrivate
        // A page without a web host, as a blob: document, has no settings of
        // its own. With every entry moved to the menu, the page is there only
        // for what this site was granted.
        case .siteSettings:
            guard let host = model.blockingHost else { return false }
            return menuLayout.items(.site).contains(where: isOffered)
                || SiteSettingsControls.hasContent(host: host, permissions: model.sitePermissions)
        case .translatePage: return model.canTranslatePage
        case .keepOpen: return offersTabEntries && keepableTab != nil
        case .splitView: return offersTabEntries
        case .save: return model.offersBookmarks || offersAddToEssentials
        case .pin: return canSave
        case .pinOther: return canSave && model.allowsNormalTabs
        case .blockAds, .cookieBanners: return model.blockingHost != nil
        case .translateSite: return model.blockingHost != nil && model.canTranslatePage
        case .sendToDevice: return canSendToDevice
        case .tabGroup: return offersTabEntries && pages.activeTab != nil
        case .history: return offersTabEntries
        case .forceDark, .print: return true
        case .webExtension(let id): return BrowserExtensions.isRunning(id) && !model.isPrivate
        }
    }

    private var keepableTab: OpenTab? {
        pages.activeTab.flatMap { pages.offersKeepOpen(for: $0) ? $0 : nil }
    }

    /// The zone's cards, without the entries this page has no use for.
    @ViewBuilder
    private func menuCards(_ zone: PageMenuLayout.Zone) -> some View {
        let cards = menuLayout.groups(zone).map { $0.filter(isOffered) }.filter { !$0.isEmpty }
        ForEach(cards, id: \.first) { items in
            VStack(spacing: 0) {
                ForEach(items) { item in
                    if item != items.first { rowDivider }
                    menuRow(item)
                }
            }
            .padding(.horizontal, 14)
            .menuCard(scheme)
        }
    }

    @ViewBuilder
    private func menuTiles(_ zone: PageMenuLayout.Zone) -> some View {
        let items = menuLayout.items(zone).filter(isOffered)
        let wide = PageMenuLayout.tilesAreWide(items.count)
        let rows = PageMenuLayout.tileRows(items.count)
        ForEach(rows.indices, id: \.self) { row in
            HStack(spacing: 8) {
                ForEach(items.dropFirst(rows[..<row].reduce(0, +)).prefix(rows[row])) { menuTile($0, wide: wide) }
            }
        }
    }

    /// An entry as a row. Type-erased: sixteen kinds of rows would otherwise
    /// add up in the browser's view type, which is close to what the system
    /// can take.
    private func menuRow(_ item: PageMenuItem) -> AnyView {
        switch item {
        case .downloads: return AnyView(actionRow(item) { closeMenu(then: onOpenDownloads) })
        case .extensions: return AnyView(actionRow(item, trailing: .chevron, action: openExtensionsPage))
        case .siteSettings: return AnyView(actionRow(item, trailing: .chevron, action: openSiteSettingsPage))
        case .desktopSite:
            return AnyView(switchRow(
                item,
                isOn: Binding(get: { model.showsDesktopSite }, set: { _ in model.toggleDesktopSite() }),
                enabled: !model.needsDesktopSite
            ))
        case .pageZoom: return AnyView(zoomRow)
        case .reader:
            return AnyView(actionRow(item, trailing: readerTrailing, enabled: readerEnabled, action: toggleReader))
        case .translatePage:
            return AnyView(actionRow(item, title: translateLabel, trailing: translateTrailing, action: translatePage))
        case .keepOpen:
            return AnyView(
                actionRow(item, trailing: staysOpen ? .check : .none, action: toggleKeepOpen)
                    .accessibilityAddTraits(staysOpen ? .isSelected : [])
            )
        case .splitView: return AnyView(splitRows)
        case .find: return AnyView(actionRow(item, enabled: model.effectiveURL != nil, action: findOnPage))
        case .share: return AnyView(actionRow(item, enabled: model.effectiveURL != nil, action: sharePage))
        case .save: return AnyView(saveControl { actionRowLabel(item) })
        case .pin, .pinOther: return AnyView(actionRow(item, enabled: canPin) { pinPage(item) })
        case .blockAds:
            return AnyView(SiteBlockingRow(
                host: model.blockingHost ?? "", blockedCount: model.blockedCount, onChange: siteBlockingChanged
            ))
        case .cookieBanners:
            return AnyView(SiteCookieBannerRow(host: model.blockingHost ?? "", onChange: siteBlockingChanged))
        case .translateSite:
            return AnyView(SiteTranslationRow(
                host: model.blockingHost ?? "", rules: model.siteTranslationRules,
                onRuleChange: { model.siteTranslationRuleChanged($0) }
            ))
        case .sendToDevice: return AnyView(actionRow(item) { closeMenu(then: onSendToDevice) })
        case .tabGroup:
            guard activeTabGroup == nil else {
                return AnyView(actionRow(item, title: Text(verbatim: "Remove from Tab Group"), action: leaveTabGroup))
            }
            return AnyView(Menu { tabGroupChoices } label: { actionRowLabel(item) })
        case .forceDark: return AnyView(switchRow(item, isOn: $forceDark))
        case .history: return AnyView(actionRow(item) { closeMenu(then: onOpenVisits) })
        case .print: return AnyView(actionRow(item, enabled: model.canPrint, action: printPage))
        case .webExtension(let id):
            return AnyView(
                actionRow(item, trailing: .badge(BrowserExtensions.badge(of: id)), enabled: BrowserExtensions.canPerform(id)) {
                    closeMenu { BrowserExtensions.perform(id) }
                }
            )
        }
    }

    /// An entry as a tile. The layout never puts an entry here that needs a row's width.
    private func menuTile(_ item: PageMenuItem, wide: Bool) -> AnyView {
        func tile(
            title: Text? = nil, spoken: Text? = nil, isOn: Bool = false, enabled: Bool = true, action: @escaping () -> Void
        ) -> AnyView {
            AnyView(
                Button(action: action) {
                    tileLabel(item, title: title, wide: wide, isOn: isOn)
                }
                .buttonStyle(TilePressStyle())
                .disabled(!enabled)
                .accessibilityLabel(spoken ?? title ?? menuNames.title(item))
                .accessibilityAddTraits(isOn ? .isSelected : [])
            )
        }
        switch item {
        case .downloads: return tile { closeMenu(then: onOpenDownloads) }
        case .extensions: return tile(action: openExtensionsPage)
        case .siteSettings: return tile(action: openSiteSettingsPage)
        case .desktopSite:
            return tile(isOn: model.showsDesktopSite, enabled: !model.needsDesktopSite) { model.toggleDesktopSite() }
        case .reader: return tile(isOn: model.readerArticle != nil, enabled: readerEnabled, action: toggleReader)
        case .translatePage:
            let translated = model.translation.state == .translated
            return tile(
                title: wide ? translateLabel : translateShortLabel, spoken: translateLabel,
                isOn: translated || model.translation.isWorking, action: translatePage
            )
        case .keepOpen: return tile(isOn: staysOpen, action: toggleKeepOpen)
        case .splitView:
            guard activePageAlreadySplit else {
                return tile(enabled: model.effectiveURL != nil) { closeMenu(then: onSplitView) }
            }
            return AnyView(
                Menu {
                    Button { closeMenu(then: onSwapSplit) } label: {
                        Label(SplitViewText.swap, systemImage: "arrow.up.arrow.down")
                    }
                    Button { closeMenu(then: onSeparateSplit) } label: {
                        Label(SplitViewText.separateTabs, systemImage: "rectangle.split.2x1")
                    }
                } label: {
                    tileLabel(item, wide: wide, isOn: true)
                }
                .accessibilityLabel(menuNames.title(item))
            )
        case .find: return tile(enabled: model.effectiveURL != nil, action: findOnPage)
        case .share: return tile(enabled: model.effectiveURL != nil, action: sharePage)
        case .save: return AnyView(saveControl { tileLabel(item, wide: wide) })
        case .pin, .pinOther: return tile(enabled: canPin) { pinPage(item) }
        case .blockAds:
            return tile(
                isOn: ContentBlocker.shared.blocksAdsOrTrackers(host: model.blockingHost ?? ""),
                enabled: ContentBlocker.shared.canBlockAdsOrTrackers
            ) {
                ContentBlocker.shared.toggleAdsAndTrackers(host: model.blockingHost ?? "")
                siteBlockingChanged()
            }
        case .sendToDevice: return tile { closeMenu(then: onSendToDevice) }
        case .tabGroup:
            return AnyView(
                Menu {
                    if activeTabGroup == nil {
                        tabGroupChoices
                    } else {
                        Button(action: leaveTabGroup) {
                            Label("group.remove", systemImage: "rectangle.stack.badge.minus")
                        }
                    }
                } label: {
                    tileLabel(item, wide: wide, isOn: activeTabGroup != nil)
                }
                .accessibilityLabel(menuNames.title(item))
                .accessibilityAddTraits(activeTabGroup != nil ? .isSelected : [])
            )
        case .forceDark: return tile(isOn: forceDark) { forceDark.toggle() }
        case .history: return tile { closeMenu(then: onOpenVisits) }
        case .print: return tile(enabled: model.canPrint, action: printPage)
        case .webExtension(let id):
            return tile(enabled: BrowserExtensions.canPerform(id)) { closeMenu { BrowserExtensions.perform(id) } }
        case .pageZoom, .cookieBanners, .translateSite: return AnyView(EmptyView())
        }
    }

    private func openSiteSettingsPage() {
        withAnimation(motion) { model.openSiteSettings() }
    }

    private func openExtensionsPage() {
        withAnimation(motion) { model.menuPage = .extensions }
    }

    /// Lifts the article out of the page.
    private func toggleReader() {
        model.toggleReader()
        withAnimation(motion) { model.collapseMenu() }
    }

    private var readerEnabled: Bool { model.effectiveURL != nil && !model.readerLoading }

    private var readerTrailing: RowTrailing {
        model.readerLoading ? .busy : model.readerArticle != nil ? .check : .none
    }

    /// Translates the page on the device, and back. A second tap while it works
    /// takes the page back as it was written. The action belongs to the document
    /// on screen at the tap: the model drops it if another one commits before it
    /// runs.
    private func translatePage() {
        model.translationRowTapped()
        withAnimation(motion) { model.collapseMenu() }
    }

    private var translateTrailing: RowTrailing {
        model.translation.isWorking ? .busy : model.translation.state == .translated ? .check : .none
    }

    private var staysOpen: Bool { keepableTab?.staysOpen == true }

    /// The tab switcher's "Keep tab open", for the tab on screen: a check while
    /// it is on, and another tap turns it off.
    private func toggleKeepOpen() {
        guard let tab = keepableTab else { return }
        closeMenu {
            AppServices.haptics.selectionChanged()
            pages.setStaysOpen(!tab.staysOpen, tab: tab)
        }
    }

    private var activeTabGroup: OpenTabGroup? { pages.activeTab?.groupID.flatMap(pages.tabGroup) }

    /// Where the tab can go: a group of its own, or one there is, the newest first.
    @ViewBuilder
    private var tabGroupChoices: some View {
        Button {
            joinTabGroup { pages.makeGroup(with: $0) }
        } label: {
            Label("group.new", systemImage: "plus")
        }
        let groups = pages.cards().reversed().compactMap(\.group)
        if !groups.isEmpty {
            Divider()
            ForEach(groups) { group in
                Button(group.name) {
                    joinTabGroup { tab in
                        // The group can have gone while the menu was open: the tab stays.
                        guard pages.tabGroup(group.id) != nil else { return nil }
                        pages.add(tab, toGroup: group.id)
                        return group
                    }
                }
            }
        }
    }

    /// The page shows nothing of its group, so a notice says where it went.
    private func joinTabGroup(_ join: @escaping (OpenTab) -> OpenTabGroup?) {
        closeMenu {
            guard let tab = pages.activeTab, let group = join(tab) else { return }
            AppServices.haptics.selectionChanged()
            model.showActionNotice(BrowserActionNotice(message: "Added to \(group.name)", actionTitle: "Undo") {
                if let page = pages.tab(containing: tab.primary.id), page.groupID == group.id {
                    pages.removeFromGroup(page)
                }
            })
        }
    }

    private func leaveTabGroup() {
        closeMenu {
            guard let tab = pages.activeTab else { return }
            AppServices.haptics.selectionChanged()
            pages.removeFromGroup(tab)
        }
    }

    private func printPage() { closeMenu(then: model.presentPrint) }

    private func findOnPage() { closeMenu(then: model.presentFindOnPage) }

    /// The system share sheet, which also carries Print for the page, as in
    /// Safari, and Send to Device.
    private func sharePage() { model.presentShare(offersSendToDevice: canSendToDevice) }

    /// A page that failed to load has nothing worth pinning.
    private var canPin: Bool { model.effectiveURL != nil && model.pageError == nil }

    /// The menu stays open: the saved-to card grows it instead of a banner.
    private func pinPage(_ item: PageMenuItem) {
        model.triggerPinBanner(spaces: allSpaces, fallbackSpace: space, as: menuNames.tabKind(of: item))
    }

    /// Where the page was saved, under whichever page of the menu has Pin.
    @ViewBuilder
    private var pinSavedCard: some View {
        if model.showPinBanner, canSave {
            // No opacity transition. The sheet just grows by this card.
            pinSavedSection
                .transition(.identity)
        }
    }

    /// The page is in the custom essentials.
    private var isEssential: Bool { essentialsStore.containsCustom(url: model.pageURL) }

    /// Save, as a tile or a row: bookmarks and essentials only. It only saves:
    /// its icon never shows whether the page is saved already. A bookmark opens
    /// the bookmark sheet (a saved page opens on its current place). With both
    /// on it opens a menu; with one, a tap saves.
    @ViewBuilder
    private func saveControl(@ViewBuilder label: () -> some View) -> some View {
        // A page with nothing to save reads dimmed, like Share without a link.
        let label = label().opacity(model.canBookmarkPage ? 1 : 0.4)
        if model.offersBookmarks && offersAddToEssentials {
            Menu {
                Button {
                    beginBookmark()
                } label: {
                    Label("bookmark.add", systemImage: "bookmark")
                }
                .disabled(model.bookmarkBusy)

                essentialMenuButton
            } label: {
                label
            }
            .disabled(!model.canBookmarkPage)
            .accessibilityLabel(Text("browser.save_short"))
        } else if model.offersBookmarks {
            Button {
                beginBookmark()
            } label: {
                label
            }
            .buttonStyle(TilePressStyle())
            .disabled(!model.canBookmarkPage || model.bookmarkBusy)
            .accessibilityLabel(Text("bookmark.add"))
        } else {
            Button {
                toggleEssential()
            } label: {
                label
            }
            .buttonStyle(TilePressStyle())
            .disabled(!model.canBookmarkPage || (!isEssential && essentialsFull))
            .accessibilityLabel(Text(isEssential ? "essentials.remove" : "essentials.add_page"))
        }
    }

    /// Closes the menu, then opens the bookmark sheet over the page.
    private func beginBookmark() {
        Task { @MainActor in
            guard let draft = await model.prepareBookmarkDraft() else { return }
            closeMenu {
                // Locked while the draft was made: it is not shown.
                guard !PrivateTabLock.shared.isLocked(page: model.privateLockID) else { return }
                bookmarkDraft = draft
            }
        }
    }

    private var essentialsFull: Bool {
        essentialsStore.custom.count >= SearchEssentialsStore.customLimit
    }

    private func toggleEssential() {
        guard let url = model.pageURL else { return }
        if isEssential {
            essentialsStore.removeCustom(url: url)
        } else {
            essentialsStore.addCustom(url: url, title: model.pageTitle)
        }
        AppServices.haptics.selectionChanged()
    }

    /// Adds the page to the custom essentials, or takes it out again. Shown
    /// in the Save menu only while the custom set is what the search shows.
    private var essentialMenuButton: some View {
        let added = isEssential
        return Button {
            toggleEssential()
        } label: {
            Label(
                added ? "essentials.remove" : "essentials.add_page",
                systemImage: added ? "minus.square" : "plus.square"
            )
        }
        .disabled(!added && essentialsFull)
    }

    /// Where the page was saved, and the control that changes that place.
    /// Sits under the quick actions so the open sheet grows upward.
    private var pinSavedSection: some View {
        HStack(spacing: 10) {
            if model.offersNormalSave {
                // Same choice as the share sheet, in the row's own scale:
                // small enough to belong, raised enough to read as a button.
                SaveKindMenuButton(
                    kind: model.pinSaveKind,
                    scheme: scheme,
                    style: .compact,
                    onOpen: { model.pinMenuWillOpen() },
                    onMenuDidDismiss: { model.pinMenuDidDismiss() }
                ) { kind in
                    model.selectPinSaveKind(kind)
                }
            } else {
                Image(systemName: "pin.fill")
                    .font(.system(size: 16, weight: .semibold))
                    .frame(width: 24)
                    .foregroundStyle(Color.primary)
            }
            Text(model.pinSaveKind == .pinned ? "browser.pinned" : "browser.saved_as_normal")
                .zenFont(16, weight: .medium, design: .rounded)
                .foregroundStyle(Color.primary)
                .lineLimit(1)
            Spacer(minLength: 8)
            PinDestinationMenuButton(
                destination: model.pinnedDestination,
                spaces: allSpaces,
                scheme: scheme,
                titleSize: 15,
                allowsFolders: model.pinSaveKind == .pinned,
                onSelect: { chosen in
                    model.selectPinDestination(chosen)
                },
                onMenuWillOpen: {
                    model.pinMenuWillOpen()
                },
                onMenuDidDismiss: {
                    model.pinMenuDidDismiss()
                }
            )
        }
        .frame(minHeight: 44)
        // Room above and below: the row reads as its own card, not a strip.
        .padding(.vertical, 6)
        .padding(.horizontal, 14)
        .menuCard(scheme)
    }

    /// A tile's face. One that is a switch is filled while it is on.
    private func tileLabel(_ item: PageMenuItem, title: Text? = nil, wide: Bool, isOn: Bool = false) -> some View {
        PageMenuTileLabel(item: item, names: menuNames, title: title, wide: wide, tint: wide ? Color.primary : ink.opacity(0.85))
            .menuCard(scheme, isOn: isOn)
            .contentShape(Rectangle())
    }

    private enum RowTrailing { case none, chevron, check, busy, badge(String) }

    /// A row that does one thing when tapped.
    private func actionRow(
        _ item: PageMenuItem,
        title: Text? = nil,
        trailing: RowTrailing = .none,
        enabled: Bool = true,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) { actionRowLabel(item, title: title, trailing: trailing) }
            .buttonStyle(CardPressStyle())
            .disabled(!enabled)
    }

    private func actionRowLabel(
        _ item: PageMenuItem, title: Text? = nil, trailing: RowTrailing = .none
    ) -> some View {
        HStack(spacing: 12) {
            PageMenuIcon(item: item, names: menuNames)
            (title ?? menuNames.title(item))
                .zenFont(16, weight: .medium, design: .rounded)
                .lineLimit(item.isExtension ? 1 : nil)
                .menuRowText()
            Spacer(minLength: 8)
            switch trailing {
            case .none: EmptyView()
            case .chevron:
                Image(systemName: "chevron.right")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Color.primary.opacity(0.35))
            case .check:
                Image(systemName: "checkmark")
                    .font(.system(size: 14, weight: .semibold))
            case .busy: ProgressView().controlSize(.small)
            case .badge(let text):
                if !text.isEmpty {
                    Text(verbatim: text)
                        .zenFont(13, weight: .semibold, design: .rounded)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Color.primary.opacity(0.1), in: Capsule())
                }
            }
        }
        .foregroundStyle(Color.primary)
        .frame(minHeight: 44)
        .contentShape(Rectangle())
    }

    /// A row that is a switch. Desktop site is per tab and session-only; Force
    /// dark mode is the one in Settings.
    private func switchRow(_ item: PageMenuItem, isOn: Binding<Bool>, enabled: Bool = true) -> some View {
        HStack(spacing: 12) {
            PageMenuIcon(item: item, names: menuNames)
            menuNames.title(item)
                .zenFont(16, weight: .medium, design: .rounded)
                .menuRowText()
                .lineLimit(2)
            Spacer(minLength: 8)
            Toggle("", isOn: isOn)
                .labelsHidden()
                .disabled(!enabled)
                // The system's switch colour, not the browser's ink around it.
                .tint(Palette.switchOn)
        }
        .frame(minHeight: 44)
        .accessibilityElement(children: .combine)
    }

    /// The page's own zoom. Per tab and session-only.
    private var zoomRow: some View {
        HStack(spacing: 12) {
            PageMenuIcon(item: .pageZoom)
            menuNames.title(.pageZoom)
                .zenFont(16, weight: .medium, design: .rounded)
                .menuRowText()
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Spacer(minLength: 8)
            HStack(spacing: 0) {
                zoomStepButton(systemName: "minus", label: "browser.zoom_out", enabled: model.canZoomOut) {
                    model.zoomOut()
                }
                Button(action: { model.resetPageZoom() }) {
                    Text(MiniBrowserTools.zoomPercentLabel(model.pageZoom))
                        .zenFont(15, weight: .semibold, design: .rounded)
                        .monospacedDigit()
                        .fixedSize()
                        .frame(minWidth: 52)
                        .frame(height: 32)
                        .contentShape(Rectangle())
                }
                .buttonStyle(CardPressStyle())
                .disabled(!model.canResetZoom)
                .accessibilityLabel(
                    model.canResetZoom
                        ? Text("browser.zoom_reset")
                        : Text(verbatim: MiniBrowserTools.zoomPercentLabel(model.pageZoom))
                )
                zoomStepButton(systemName: "plus", label: "browser.zoom_in", enabled: model.canZoomIn) {
                    model.zoomIn()
                }
            }
            .padding(2)
            .background(
                Color.primary.opacity(scheme == .dark ? 0.12 : 0.06),
                in: Capsule()
            )
        }
        .frame(minHeight: 44)
    }

    /// One row to start a split, with this page in the first pane and the picker
    /// in the second, or Swap and Separate Tabs while the active tab is one.
    @ViewBuilder
    private var splitRows: some View {
        if activePageAlreadySplit {
            splitRow(SplitViewText.swap, systemImage: "arrow.up.arrow.down") {
                onSwapSplit()
            }
            rowDivider
            splitRow(SplitViewText.separateTabs, systemImage: "rectangle.split.2x1") {
                onSeparateSplit()
            }
        } else {
            actionRow(.splitView, enabled: model.effectiveURL != nil) { closeMenu(then: onSplitView) }
        }
    }

    /// One row of the split card. Closes the menu, then runs its action.
    private func splitRow(
        _ title: String, systemImage: String, action: @escaping () -> Void
    ) -> some View {
        Button {
            closeMenu(then: action)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: systemImage)
                    .font(.system(size: 16, weight: .semibold))
                    .frame(width: 24)
                    .foregroundStyle(Color.primary)
                Text(verbatim: title)
                    .zenFont(16, weight: .medium, design: .rounded)
                    .menuRowText()
                    .foregroundStyle(Color.primary)
                Spacer(minLength: 0)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(CardPressStyle())
    }

    private var activePageAlreadySplit: Bool {
        guard let id = pages.activeID else { return false }
        return pages.split(containing: id) != nil
    }

    private func zoomStepButton(
        systemName: String,
        label: LocalizedStringKey,
        enabled: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 14, weight: .bold))
                .frame(width: 36, height: 32)
                .foregroundStyle(enabled ? Color.primary : Color.secondary.opacity(0.4))
                .contentShape(Rectangle())
        }
        .buttonStyle(CardPressStyle())
        .disabled(!enabled)
        .accessibilityLabel(Text(label))
    }

    /// `translateLabel` for a small tile; nil for the entry's own short name.
    private var translateShortLabel: Text? {
        switch model.translation.state {
        case .preparing, .translating: Text(verbatim: "Cancel")
        case .translated: Text(verbatim: "Original")
        case .idle, .failed: nil
        }
    }

    private var translateLabel: Text {
        switch model.translation.state {
        // A tap while it works cancels the run and puts the page back, so the
        // row says what it does rather than what is happening.
        case .preparing, .translating: Text("browser.translate.cancel")
        case .translated: Text("browser.translate.original")
        case .idle, .failed: Text("browser.translate.page")
        }
    }

    private var rowDivider: some View {
        Rectangle()
            .fill(Color.primary.opacity(0.08))
            .frame(height: 0.5)
            .padding(.leading, 36)
    }
}

/// Press feedback for the address area: no fill of its own, which read as a
/// second shape inside the pill. It reports the press instead, and the whole
/// bar answers it the way a glass button does (see `BrowserNavigationBar`).
private struct AddressPressStyle: ButtonStyle {
    var onPressChange: (Bool) -> Void

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .onChange(of: configuration.isPressed) { _, pressed in
                onPressChange(pressed)
            }
    }
}

/// Press feedback for a glass control: the whole pill answers the finger, not
/// only the glyph printed on it. Same values as the app's other buttons.
struct GlassPressStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label.pressedFeedback(
            isPressed: configuration.isPressed,
            reduceMotion: reduceMotion
        )
    }
}

/// Press feedback for a control with no surface of its own: the glyph dims and
/// shrinks a touch, without a fill of its own. A small rounded-square fill in
/// the middle of the bar's capsule read as a second, wrong shape; on a glass
/// bar the glyph answering the finger is enough.
private struct GlyphPressStyle: ButtonStyle {
    /// The finger went down on the glyph, or let go.
    var onPressChange: (Bool) -> Void = { _ in }
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label.pressedFeedback(
            isPressed: configuration.isPressed,
            reduceMotion: reduceMotion
        )
        .onChange(of: configuration.isPressed) { _, pressed in onPressChange(pressed) }
    }
}

/// Press feedback for a tile that is its own card. The fill sits inside the
/// tile's 20-pt continuous corner, so no rectangle shows behind the rounded
/// tile, and the card brightens as one piece under the finger.
private struct TilePressStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.menuCardRadius) private var radius

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .overlay {
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .fill(Color.primary.opacity(configuration.isPressed ? 0.07 : 0))
                    .allowsHitTesting(false)
            }
            .scaleEffect(!reduceMotion && configuration.isPressed ? 0.98 : 1)
            .opacity(configuration.isPressed ? 0.6 : 1)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.08), value: configuration.isPressed)
    }
}

/// Press feedback for rows inside the bar: a soft fill and a small dim, since
/// the row already sits on the panel's own surface. Shared with Site Settings,
/// which the menu draws as rows of its own.
struct CardPressStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .background(configuration.isPressed ? Color.primary.opacity(0.08) : Color.clear)
            .scaleEffect(!reduceMotion && configuration.isPressed ? 0.98 : 1)
            .opacity(configuration.isPressed ? 0.6 : 1)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.08), value: configuration.isPressed)
    }
}

/// Lets the suggestion rows take the system's swipe actions, which outside a
/// `List` came with iOS 27.
private struct SuggestionSwipes: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 27.0, *) {
            content.swipeActionsContainer()
        } else {
            content
        }
    }
}

/// "Don't Suggest" on a page from the history: a swipe, and before iOS 27 a
/// long press. Nothing on the other rows.
private struct StopSuggestingAction: ViewModifier {
    var action: (() -> Void)?

    func body(content: Content) -> some View {
        if let action {
            if #available(iOS 27.0, *) {
                // The eye alone: with its words the button is so wide that it
                // covers the row's arrow and asks for a very long swipe.
                content.swipeActions(edge: .trailing, allowsFullSwipe: true) {
                    button(action).labelStyle(.iconOnly).tint(.gray)
                }
            } else {
                content.contextMenu { button(action) }
            }
        } else {
            content
        }
    }

    private func button(_ action: @escaping () -> Void) -> some View {
        Button(action: action) { Label("browser.dont_suggest", systemImage: "eye.slash") }
    }
}

/// No pressed look at all: a tapped suggestion or arrow looks the same until
/// it acts.
private struct SuggestionPressStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
    }
}

/// A rectangle that reaches past its frame's top edge: a touch area that
/// starts above the glass it belongs to.
struct TopReachingRectangle: Shape {
    let reach: CGFloat

    func path(in rect: CGRect) -> Path {
        Path(CGRect(x: rect.minX, y: rect.minY - reach, width: rect.width, height: rect.height + reach))
    }
}

/// How a swipe on the address bar ended.
struct PageSwipeEnd {
    enum Target: Equatable {
        case stay
        case page(String)
        case newPage
    }

    let target: Target
    /// Where the current page leaves to: -1 left, 1 right.
    let direction: CGFloat
    /// The finger's speed at release, in points per second.
    let velocity: CGFloat
}

/// Loading fills the whole bar from the left. A line on its edge would never
/// sit right against the capsule's curve. However the load ends, the fill first
/// reaches the end of the bar and only then fades away.
private struct LoadingFill: View {
    let isLoading: Bool
    let progress: Double
    let tint: Color
    /// The progress is itself a pill of glass that grows from the left, for
    /// progress that floats on its own instead of filling a bar, lightly
    /// tinted with `tint`.
    var glassPill = false

    @State private var shown: Double = 0
    @State private var opacity: Double = 0
    /// Tells a finish apart from a load that started while it was running.
    @State private var run = 0

    /// How long the fill's soft front is.
    private static let frontLength: CGFloat = 56

    /// The same strength everywhere up to the front. The front falls along an
    /// S-curve that starts and ends level: a straight ramp has a kink where it
    /// begins, and the eye reads that as an edge of its own.
    private func fillStops(width: CGFloat) -> [Gradient.Stop] {
        let span = max(width + Self.frontLength, 1)
        let steps = 16
        return [.init(color: tint, location: 0)] + (0...steps).map { step in
            let t = Double(step) / Double(steps)
            let fall = t * t * t * (t * (t * 6 - 15) + 10)
            return .init(
                color: tint.opacity(1 - fall),
                location: (width + Self.frontLength * t) / span
            )
        }
    }

    var body: some View {
        GeometryReader { proxy in
            if glassPill {
                // Never narrower than it is tall, so it starts as a round dot.
                Color.clear
                    .frame(width: max(proxy.size.height, proxy.size.width * shown))
                    .tintedGlassCapsule(tint)
            } else {
                // One piece that slides in from the left. At the end of a load
                // the front has left the bar.
                let span = proxy.size.width + Self.frontLength
                LinearGradient(
                    stops: fillStops(width: proxy.size.width),
                    startPoint: .leading,
                    endPoint: .trailing
                )
                .frame(width: span)
                .offset(x: -span * (1 - shown))
            }
        }
        // The glass pill is its own capsule: clipping it again would cut off
        // the soft edge of the glass and darken its ends.
        .clipShape(Capsule().inset(by: glassPill ? -4 : 0))
        .opacity(opacity)
        .allowsHitTesting(false)
        .onChange(of: isLoading, initial: true) { _, loading in
            if loading {
                start()
            } else if opacity > 0 {
                finish()
            }
        }
        .onChange(of: progress) { _, next in
            guard isLoading, next > shown else { return }
            withAnimation(.easeOut(duration: 0.25)) { shown = next }
        }
    }

    private func start() {
        run += 1
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            shown = 0
            opacity = 1
        }
        withAnimation(.easeOut(duration: 0.25)) { shown = progress < 1 ? progress : 0 }
    }

    private func finish() {
        run += 1
        let current = run
        withAnimation(.easeOut(duration: 0.28)) {
            shown = 1
        } completion: {
            guard current == run else { return }
            withAnimation(.easeOut(duration: 0.3)) {
                opacity = 0
            } completion: {
                guard current == run else { return }
                shown = 0
            }
        }
    }
}

// MARK: - Navigation row

/// Copy Link in the navigation row: `copy` puts the address on the clipboard,
/// `done` closes the menu once the button has shown that it did.
struct CopyLinkAction {
    var copy: () -> Bool
    var done: () -> Void
}

/// The link turns into a check, the phone taps as the check stands, and only
/// then the menu goes: closing at once would hide that anything happened.
private struct CopyLinkButton<Glyph: View>: View {
    var action: CopyLinkAction
    @ViewBuilder var glyph: (Bool) -> Glyph

    @State private var copied = false

    static var morph: Duration { .milliseconds(150) }
    static var hold: Duration { .milliseconds(100) }

    var body: some View {
        Button {
            guard !copied, action.copy() else { return }
            withAnimation(.snappy(duration: 0.15)) { copied = true }
        } label: {
            glyph(copied)
                .contentTransition(.symbolEffect(.replace, options: .speed(2.5)))
        }
        .buttonStyle(GlyphPressStyle())
        .accessibilityLabel(Text("browser.copy_link"))
        // Ends with the button: a menu closed by hand meanwhile stays the
        // reader's own business.
        .task(id: copied) {
            guard copied else { return }
            do {
                try await Task.sleep(for: Self.morph)
                AppServices.haptics.pinSucceeded()
                try await Task.sleep(for: Self.hold)
            } catch { return }
            action.done()
        }
    }
}

/// Back, forward, the address and reload: the row the top bar shows, and the
/// last row of the page menu when minimal mode takes the top bar away. One
/// implementation, so the two can never drift apart.
struct BrowserNavigationControls: View {
    /// Only while they lead somewhere.
    var canGoBack: Bool
    var canGoForward: Bool
    var isLoading: Bool
    /// What VoiceOver reads on the address: the page's title, else the host.
    var addressTitle: String
    var connectionLabel: String?
    /// Back or Forward is under a finger. Their touch targets lie over the
    /// bar's glass (`BrowserHistoryButtons`); here are only the glyphs.
    var pressedStep: BrowserHistoryButtons.Step?
    var onAddress: () -> Void
    /// A finger went down on the address, or let go.
    var onAddressPressChange: (Bool) -> Void = { _ in }
    var onReload: () -> Void
    /// A long press on the reload opens the two reloads a tap does not offer:
    /// past the cache, and past this site's blocking.
    var onHardReload: () -> Void = {}
    var onReloadWithoutBlocking: () -> Void = {}
    /// Whether this site has blocking on, so the second reload has something
    /// to lift. Hidden when it does not.
    var offersReloadWithoutBlocking = false
    /// Copy Link, left of the reload. Only while the page menu is open.
    var onCopy: CopyLinkAction?
    /// The row's height: the bar's own, or taller in the menu, where the
    /// buttons fill the row instead of sitting in a fixed slot.
    var height: CGFloat = MiniBrowserChromeMetrics.navBarHeight

    @Environment(\.colorScheme) private var scheme
    @Environment(\.browserInk) private var inkOverride
    /// The app's ink, or the system's white on a private page.
    private var ink: Color { inkOverride ?? Palette.ink(scheme) }
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// The same slots as the bar always had, so the peek bars line up.
    static let barPadding: CGFloat = 8
    static let glyphSpacing: CGFloat = 2
    static let glyphSlot: CGFloat = 44

    private var barHeight: CGFloat { height }

    /// Back and forward, each only when it is shown.
    static func leadingInset(back: Bool, forward: Bool) -> CGFloat {
        barPadding + CGFloat((back ? 1 : 0) + (forward ? 1 : 0)) * (glyphSlot + glyphSpacing)
    }

    /// The reload, and Copy Link while it shows; the menu lives in the dock.
    static func trailingInset(copy: Bool = false) -> CGFloat {
        barPadding + (copy ? 2 : 1) * (glyphSlot + glyphSpacing)
    }

    var body: some View {
        HStack(spacing: Self.glyphSpacing) {
            if canGoBack {
                stepGlyph(systemName: "chevron.backward", pressed: pressedStep == .back)
                    .transition(.opacity)
            }
            if canGoForward {
                stepGlyph(systemName: "chevron.forward", pressed: pressedStep == .forward)
                    .transition(.opacity)
            }

            Button(action: onAddress) {
                // The label itself is drawn over the bar by the caller.
                Color.clear
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .contentShape(Rectangle())
            }
            // An open padlock is the only sign of an unencrypted page, so
            // VoiceOver hears the connection too.
            .accessibilityValue(Text(connectionLabel ?? ""))
            .buttonStyle(AddressPressStyle(onPressChange: onAddressPressChange))
            // The page's own title for VoiceOver, so the bar does not hide
            // where the reader is, while the eye gets the domain.
            .accessibilityLabel(Text(addressTitle))

            if let onCopy {
                CopyLinkButton(action: onCopy) { copied in
                    glyphLabel(systemName: copied ? "checkmark" : "link")
                }
                .transition(.opacity)
            }

            // A long press on the reload opens its two alternatives; a tap,
            // the system's primary action, reloads as it always did. While a
            // load runs the slot is Stop, a plain button with no menu.
            if isLoading {
                iconButton(systemName: "xmark", label: "browser.stop", action: onReload)
            } else {
                reloadMenu
            }
        }
        .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: canGoBack)
        .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: canGoForward)
        .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: onCopy != nil)
    }

    /// Tap reloads, long press offers Hard Reload and Reload without Blocking.
    /// The native menu keeps the usual iOS behaviour, so nothing has to time
    /// the press by hand.
    private var reloadMenu: some View {
        Menu {
            Button {
                onHardReload()
            } label: {
                Label("browser.reload.hard", systemImage: "arrow.clockwise.circle")
            }
            if offersReloadWithoutBlocking {
                Button {
                    onReloadWithoutBlocking()
                } label: {
                    Label("browser.reload.without_blocking", systemImage: "shield.slash")
                }
            }
        } label: {
            glyphLabel(systemName: "arrow.clockwise")
        } primaryAction: {
            onReload()
        }
        .menuStyle(.button)
        .buttonStyle(GlyphPressStyle())
        .accessibilityLabel(Text("browser.reload"))
    }

    private func stepGlyph(systemName: String, pressed: Bool) -> some View {
        glyphLabel(systemName: systemName)
            .pressedFeedback(isPressed: pressed, reduceMotion: reduceMotion)
            .accessibilityHidden(true)
    }

    private func iconButton(
        systemName: String,
        label: LocalizedStringKey,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            glyphLabel(systemName: systemName)
        }
        .buttonStyle(GlyphPressStyle())
        .accessibilityLabel(Text(label))
    }

    /// One glyph in the bar's own slot: the platform's least touch target,
    /// filling the bar's height.
    private func glyphLabel(systemName: String) -> some View {
        Image(systemName: systemName)
            .font(.system(size: 18, weight: .semibold))
            .foregroundStyle(ink.opacity(0.85))
            .frame(width: 32, height: barHeight - 8)
            .frame(minWidth: 44, minHeight: barHeight)
            .contentShape(Rectangle())
    }
}

/// The touch targets of Back and Forward, laid over the bar's glass at their
/// glyphs' slots: a tap goes one step, a long press lists the pages that way.
struct BrowserHistoryButtons: View {
    enum Step { case back, forward }

    var canGoBack: Bool
    var canGoForward: Bool
    var history: PageHistoryMenu
    var onBack: () -> Void
    var onForward: () -> Void
    @Binding var pressed: Step?

    @State private var icons = PageHistoryIcons()

    var body: some View {
        HStack(spacing: BrowserNavigationControls.glyphSpacing) {
            if canGoBack {
                button(.back, label: String(localized: "browser.back"), entries: history.back, action: onBack)
            }
            if canGoForward {
                button(
                    .forward, label: String(localized: "browser.forward"), entries: history.forward, action: onForward
                )
            }
        }
        .padding(.leading, BrowserNavigationControls.barPadding)
        .onDisappear { pressed = nil }
    }

    private func button(
        _ step: Step, label: String, entries: [PageHistoryEntry], action: @escaping () -> Void
    ) -> some View {
        PageHistoryButton(
            entries: entries, isPrivate: history.isPrivate, icons: icons, label: label,
            onPressChange: { down in
                guard down else {
                    if pressed == step { pressed = nil }
                    return
                }
                pressed = step
                history.onPress()
                if !history.isPrivate { icons.load(entries) }
            },
            onTap: action, onPick: history.onPick
        )
        .frame(width: BrowserNavigationControls.glyphSlot)
        .frame(maxHeight: .infinity)
        // A button that goes takes its press with it.
        .onDisappear { if pressed == step { pressed = nil } }
    }
}

// MARK: - Navigation bar

/// What the navigation bar's glass is while it sits in the dock's middle: in a
/// split, or with the compact controls.
enum SplitBarPlace {
    /// The address of the page, or of a split's active half.
    case address
    /// Over the overview: the glass under the new-page button.
    case newPage
}

/// The whole navigation bar as one piece: the controls, the address printed
/// over them, the loading fill inside and the floating glass around. The top
/// bar and the page menu's last row both use it, so the two cannot drift.
struct BrowserNavigationBar: View {
    var canGoBack: Bool
    var canGoForward: Bool
    var isLoading: Bool
    var progress: Double
    /// The domain (or the prompt on an empty page) the caller draws over the
    /// buttons, so the label knows where they end.
    var addressText: String
    var addressSymbol: String?
    var addressTitle: String
    var connectionLabel: String?
    var addressDimmed: Bool
    /// The page a load belongs to: a switch starts the fill afresh.
    var pageID: AnyHashable?
    /// The measured width the label is laid out against.
    @Binding var width: CGFloat
    var onBack: () -> Void
    var onForward: () -> Void
    var history = PageHistoryMenu()
    var onAddress: () -> Void
    var onReload: () -> Void
    var onHardReload: () -> Void = {}
    var onReloadWithoutBlocking: () -> Void = {}
    var offersReloadWithoutBlocking = false
    /// Copy Link, left of the reload. Only while the page menu is open.
    var onCopy: CopyLinkAction?
    /// The pill's height: the bar's own 44, or a touch taller as the page
    /// menu's last row in minimal mode, where the pill should read as its
    /// own row rather than a copy of the bar above.
    var height: CGFloat = MiniBrowserChromeMetrics.navBarHeight
    /// Scrolled away: the same glass shrinks into a small pill that shows
    /// the domain only, and a tap on it calls `onExpand`. The controls stay
    /// laid out at full width under the pill and fade, so the glass morphs
    /// between the two instead of one bar replacing the other.
    var minimized = false
    var onExpand: () -> Void = {}
    /// A drag that starts on the pill moves the split's handle (beside its gap).
    var onPillDrag: ((SplitPillDrag) -> Void)?
    /// The bar's swipes, on the pill.
    var onPillSwipe: ((PillPressTarget.Swipe) -> Void)?
    /// The pill was tapped open: the controls wait for the glass to grow
    /// before they show. A scroll keeps the bar's own motion for them.
    var expandsFromTap = false
    /// In a split and with the compact controls the same glass is the middle
    /// of the dock's row.
    var splitPlace: SplitBarPlace?

    @Environment(\.colorScheme) private var scheme
    @Environment(\.browserInk) private var inkOverride
    /// The app's ink, or the system's white on a private page.
    private var ink: Color { inkOverride ?? Palette.ink(scheme) }
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// The width the full bar has, measured outside the glass, so the pill
    /// can morph between two numbers rather than from a flexible frame.
    @State private var fullWidth: CGFloat = 0
    /// The minimized domain's own width.
    @State private var compactLabelWidth: CGFloat = 0
    /// A finger is on the minimized pill: it swells a little under it, the
    /// way the system's glass buttons do.
    @State private var pillPressed = false
    /// A swipe that started on the pill. A pull up brings the overview, which
    /// ends the pill: its touch target has to outlive that until the lift.
    @State private var pillSwiping = false
    /// A finger is on the address: the full bar is one glass button then and
    /// swells under it as a whole. Back, forward and reload keep their own
    /// feedback; only the address between them presses the bar.
    @State private var addressPressed = false
    /// Back or Forward is under a finger.
    @State private var pressedStep: BrowserHistoryButtons.Step?

    /// How far the full bar swells under the finger: a few points, like a
    /// glass button, not the pill's share, which would be far too much on
    /// a bar this wide.
    private var barPressScale: CGFloat {
        guard let glassWidth else { return 1.03 }
        return 1 + 10 / glassWidth
    }

    private var pressScale: CGFloat {
        if minimized { return pillPressed ? 1.12 : 1 }
        return addressPressed ? barPressScale : 1
    }

    private var pressed: Bool { minimized ? pillPressed : addressPressed }

    private var barHeight: CGFloat {
        if splitPlace == .newPage { return MiniBrowserChromeMetrics.overviewNewPageSize.height }
        guard minimized else { return height }
        return splitPlace == nil
            ? MiniBrowserChromeMetrics.minimizedBarHeight : MiniBrowserChromeMetrics.splitMinimizedBarHeight
    }

    /// The buttons are put away and the domain stands alone in the middle.
    private var labelOnly: Bool { minimized || splitPlace != nil }

    private var labelScale: CGFloat {
        guard minimized else { return splitPlace == nil ? 1 : Self.splitTextScale }
        return splitPlace == nil ? Self.minimizedTextScale : Self.splitMinimizedTextScale
    }

    /// What the domain keeps clear on each side of the full width: in a split
    /// a long one fades out inside the small glass.
    private var labelInset: CGFloat {
        guard splitPlace != nil, let glassWidth else { return 0 }
        let padding = minimized
            ? MiniBrowserChromeMetrics.splitMinimizedBarPadding : MiniBrowserChromeMetrics.splitBarPadding
        return max(0, (fullWidth - (glassWidth - 2 * padding + 1) / labelScale) / 2)
    }

    /// The domain in the pill is the bar's own label, scaled down from 16pt
    /// to about 13pt: one piece of text that shrinks with the glass, never
    /// a second one swapped in.
    static let minimizedTextScale: CGFloat = 13.0 / 16.0
    /// In a split: 15pt in the dock, about 11.5pt scrolled away.
    static let splitTextScale: CGFloat = 15.0 / 16.0
    static let splitMinimizedTextScale: CGFloat = 11.5 / 16.0

    /// The glass's width now: the full bar, or the pill around the domain.
    private var glassWidth: CGFloat? {
        // Needs no measuring: right from the first frame under the plus.
        if splitPlace == .newPage { return MiniBrowserChromeMetrics.overviewNewPageSize.width }
        guard fullWidth > 0 else { return nil }
        if splitPlace != nil {
            let room = fullWidth - 2 * (7 + MiniBrowserChromeMetrics.dockHeight + 10)
            let text = compactLabelWidth * labelScale
            if minimized {
                return min(room, text + 2 * MiniBrowserChromeMetrics.splitMinimizedBarPadding)
            }
            return min(room, MiniBrowserChromeMetrics.splitBarMaxWidth, max(
                MiniBrowserChromeMetrics.splitBarMinWidth, text + 2 * MiniBrowserChromeMetrics.splitBarPadding
            ))
        }
        guard minimized else { return fullWidth }
        let pill = compactLabelWidth * Self.minimizedTextScale
            + 2 * MiniBrowserChromeMetrics.minimizedBarPadding
        return min(fullWidth, max(MiniBrowserChromeMetrics.minimizedBarHeight * 2, pill))
    }

    var body: some View {
        ZStack {
            fullBar
                .frame(width: fullWidth > 0 ? fullWidth : nil)
                .allowsHitTesting(!labelOnly)
                .accessibilityHidden(labelOnly)
            // Only measures the pill and speaks for it; the visible domain
            // is the bar's label.
            if minimized || splitPlace == nil {
                compactLabel
                    .opacity(0)
                    .accessibilityHidden(!minimized)
            } else {
                // The split's pill has a button of its own to speak for it,
                // and glass does not honour `accessibilityHidden`.
                compactLabel.hidden()
            }
        }
        // The pill and the full bar are one piece of geometry: without this
        // the controls, laid out at full width, jump to the pill's edge and
        // slide back in sideways while the glass grows (seen when a link
        // preview hands the folded bar back).
        .geometryGroup()
        .frame(width: glassWidth, height: barHeight)
        .background {
            LoadingFill(
                isLoading: isLoading,
                progress: progress,
                tint: ink.opacity(0.18)
            )
            // A page brings its own load: nothing carries over a switch.
            .id(pageID)
            .opacity(splitPlace == .newPage ? 0 : 1)
        }
        .floatingGlassCapsule()
        .overlay(alignment: .leading) {
            if !labelOnly {
                BrowserHistoryButtons(
                    canGoBack: canGoBack, canGoForward: canGoForward, history: history,
                    onBack: onBack, onForward: onForward, pressed: $pressedStep
                )
            }
        }
        // Minimized, the pill is a glass button: it swells under the finger
        // and a short tap brings the full bar back. A long press does
        // nothing, and never reaches the page behind.
        // Full size, a press on the address swells the whole bar the same way.
        .scaleEffect(pressScale)
        // Springy going in; calm coming out, since letting go of a tap is
        // when the bar opens, and a rebound there reads as a wobble.
        .animation(
            reduceMotion ? nil : pressed
                ? .spring(response: 0.28, dampingFraction: 0.6)
                : .spring(response: 0.3, dampingFraction: 1),
            value: pressed
        )
        .overlay {
            if minimized || pillSwiping {
                // Larger than the pill, invisibly: the pill is small and sits
                // low, and a finger landing just beside it should still hit.
                PillPressTarget(
                    onPressChange: { pillPressed = $0 },
                    onTap: onExpand,
                    onDrag: onPillDrag,
                    onSwipe: onPillSwipe.map { forward in
                        { swipe in
                            if case .moved = swipe { pillSwiping = true } else { pillSwiping = false }
                            forward(swipe)
                        }
                    },
                    homeStrip: splitPlace == nil
                        ? MiniBrowserChromeMetrics.minimizedHitOutset * 0.75
                        : MiniBrowserChromeMetrics.splitMinimizedGapPadding
                )
                .padding(.horizontal, -MiniBrowserChromeMetrics.minimizedHitOutset)
                .padding(.top, -MiniBrowserChromeMetrics.minimizedHitOutset * (splitPlace == nil ? 0.75 : 1))
                .padding(.bottom, splitPlace == nil
                    ? -MiniBrowserChromeMetrics.minimizedHitOutset * 0.75
                    : -MiniBrowserChromeMetrics.splitMinimizedGapPadding)
                .accessibilityHidden(true)
            } else if splitPlace == .address {
                Button(action: onAddress) {
                    Color.clear.contentShape(Capsule())
                }
                .buttonStyle(AddressPressStyle { addressPressed = $0 })
                .accessibilityLabel(Text(addressTitle))
                .accessibilityValue(Text(connectionLabel ?? ""))
            }
        }
        .onChange(of: minimized) { _, _ in
            pillPressed = false
            addressPressed = false
        }
        // `minWidth: 0` makes the measured width the room the bar is given,
        // never the full bar's last width: without it, a bar laid out wide
        // (an iPhone held sideways) keeps that width when the room shrinks
        // (turned upright) and runs off both edges, the dock beside it too.
        .frame(minWidth: 0, maxWidth: .infinity)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: {
            fullWidth = $0
            width = $0
        }
    }

    /// The domain alone, small, for the minimized pill.
    private var compactLabel: some View {
        // Laid out exactly like `AddressLabel`, so its width is the label's.
        HStack(spacing: 5) {
            if let addressSymbol {
                Image(systemName: addressSymbol)
                    .font(.system(size: 13, weight: .semibold))
            }
            Text(verbatim: addressText)
                .zenFont(16, weight: .semibold, design: .rounded)
                .lineLimit(1)
        }
        .fixedSize()
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { compactLabelWidth = $0 }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: addressTitle))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { onExpand() }
    }

    /// The bar at full size: controls, the domain over them.
    private var fullBar: some View {
        ZStack {
            // Not there at all in a split: faded out, VoiceOver would still find
            // the address button, next to the pill's own.
            if splitPlace == nil {
                BrowserNavigationControls(
                    canGoBack: canGoBack,
                    canGoForward: canGoForward,
                    isLoading: isLoading,
                    addressTitle: addressTitle,
                    connectionLabel: connectionLabel,
                    pressedStep: pressedStep,
                    onAddress: onAddress,
                    onAddressPressChange: { addressPressed = $0 },
                    onReload: onReload,
                    onHardReload: onHardReload,
                    onReloadWithoutBlocking: onReloadWithoutBlocking,
                    offersReloadWithoutBlocking: offersReloadWithoutBlocking,
                    onCopy: onCopy,
                    height: height
                )
                .transition(.opacity)
            } else {
                Color.clear
            }
        }
        .padding(.horizontal, BrowserNavigationControls.barPadding)
        .frame(height: height)
        // Coming back, the controls wait until the glass has grown most of
        // the way, so they appear in the bar rather than being uncovered by
        // it. Going, they leave at once.
        .opacity(labelOnly ? 0 : 1)
        .transaction(value: minimized) { transaction in
            guard expandsFromTap, !minimized else { return }
            transaction.animation = reduceMotion
                ? .easeOut(duration: 0.15)
                : .easeOut(duration: 0.2).delay(0.12)
        }
        // Drawn over the whole bar, not inside the address button: the
        // button's frame jumps when back or forward come and go, the label's
        // place on the bar does not. Minimized, the same label centres and
        // shrinks into the pill with the glass.
        .overlay(alignment: .leading) {
            AddressLabel(
                text: addressText,
                symbol: addressSymbol,
                barWidth: width,
                leadingInset: labelOnly ? labelInset : BrowserNavigationControls.leadingInset(
                    back: canGoBack, forward: canGoForward
                ),
                trailingInset: labelOnly ? labelInset : BrowserNavigationControls.trailingInset(copy: onCopy != nil),
                dimmed: addressDimmed
            )
            // The text answers the finger too, a touch paler while pressed.
            .opacity(addressPressed && !minimized ? 0.7 : 1)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.12), value: addressPressed)
            .scaleEffect(labelScale)
            .opacity(splitPlace == .newPage ? 0 : 1)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: canGoBack)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: canGoForward)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: onCopy != nil)
        }
    }
}

// MARK: - Top bar

/// Full-width navigation bar over the page, as in Safari: back and forward
/// only while they go somewhere, the domain centred, then the page menu and
/// the reload. Same glass as the dock below.
struct MiniBrowserTopBar: View {
    var model: MiniBrowserModel
    var page: OpenPage?
    var pages: OpenPagesStore
    var addressEditing: Bool
    /// Whether the page menu is open above the bar.
    var menuOpen = false
    /// Set where the bar sits small in the dock's middle: in a split and with
    /// the compact controls.
    var splitPlace: SplitBarPlace?
    /// The page waits for Face ID: its address stays to itself.
    var privateLocked = false
    /// A blank page is sliding in (the dock's plus): the bar beside this one is
    /// the new page's, even when a next page exists.
    var revealsNewPage = false
    /// Scrolled away: the bar is a small pill with the domain only.
    var minimized = false
    /// A tap on the minimized pill brings the full bar back.
    var onExpand: () -> Void = {}
    /// A drag that starts on the pill moves the split's handle (beside its gap).
    var onPillDrag: ((SplitPillDrag) -> Void)?
    /// Whether the pill takes the bar's swipes: not on a split's resting half.
    var swipesPill = true
    /// The bar is opening from a tap on the pill, not from a scroll.
    var expandsFromTap = false
    var onToggleMenu: () -> Void = {}
    @Binding var isAddressFocused: Bool
    /// How far the swipe between pages has moved the page.
    @Binding var swipeOffset: CGFloat
    /// One page plus the gap: the distance the page travels in a full swipe.
    var pageSpan: CGFloat
    var onBeginAddressEdit: () -> Void
    var onCancel: () -> Void
    var onSubmit: () -> Void
    /// Searches with a picture. Nil where only an address is asked for.
    var onImageSearch: ((ImageSearchSource) -> Void)?
    /// Back with nothing left to go back to, on a page a link opened.
    var onReturnToOpener: () -> Void
    var onSwipeStart: () -> Void
    var onSwipeEnd: (PageSwipeEnd) -> Void
    /// A pull upwards on the bar, the home-bar gesture that opens the pages.
    /// The page follows the finger from the first point on.
    var onPullStart: () -> Void = {}
    var onPullChange: (CGSize) -> Void = { _ in }
    var onPullEnd: (PagePullEnd) -> Void = { _ in }

    @Environment(\.colorScheme) private var scheme
    @Environment(\.browserInk) private var inkOverride
    /// The app's ink, or the system's white on a private page.
    private var ink: Color { inkOverride ?? Palette.ink(scheme) }
    @State private var drag = PageBarDrag()
    @State private var barWidth: CGFloat = 0

    private let barHeight: CGFloat = MiniBrowserChromeMetrics.navBarHeight
    /// Space between the bar and the next page's bar while swiping.
    private let peekGap: CGFloat = 12

    var body: some View {
        if addressEditing {
            // Safari's editing state: the field is one capsule and the close
            // control is its own circle beside it, not a glyph inside the field.
            // A long address grows the field upwards; the close control stays
            // the same circle, level with the last line.
            HStack(alignment: .bottom, spacing: 8) {
                editor
                closeCircle
            }
            .fixedSize(horizontal: false, vertical: true)
        } else {
            BrowserNavigationBar(
                canGoBack: canGoBack,
                canGoForward: model.canGoForward,
                isLoading: model.isLoading,
                progress: model.estimatedProgress,
                addressText: addressText,
                addressSymbol: Self.symbol(
                    for: model.pageError == nil ? model.effectiveURL : nil,
                    notSecure: model.loadedUnderCertificateException
                ),
                addressTitle: accessibilityTitle,
                connectionLabel: connectionLabel,
                addressDimmed: model.pageHost.isEmpty,
                pageID: page?.id,
                width: $barWidth,
                onBack: {
                    if model.canStepBack { model.goBack() } else { onReturnToOpener() }
                },
                onForward: { model.goForward() },
                history: .menu(for: page, model: model, in: pages, locked: privateLocked) { entry in
                    if entry.target == .opener, let page { pages.closeToOpener(page.id) } else { model.go(to: entry) }
                },
                onAddress: {
                    guard !drag.isActive else { return }
                    onBeginAddressEdit()
                },
                onReload: {
                    if model.isLoading { model.stopLoading() } else { model.reload() }
                },
                onHardReload: { model.hardReload() },
                onReloadWithoutBlocking: { model.reloadWithoutBlocking() },
                offersReloadWithoutBlocking: model.offersReloadWithoutBlocking,
                // iPad: the menu opens over the bar, which stays in reach. On
                // iPhone the sheet covers it and brings a row of its own.
                onCopy: menuOpen && !MiniBrowserChromeMetrics.menuInSheet && model.effectiveURL != nil
                    ? CopyLinkAction(copy: model.copyCurrentLink, done: model.collapseMenu) : nil,
                minimized: minimized,
                onExpand: onExpand,
                onPillDrag: onPillDrag,
                onPillSwipe: swipesPill && !pages.isLinkSheet ? pillSwiped : nil,
                expandsFromTap: expandsFromTap,
                splitPlace: splitPlace
            )
            // Between a split's dock buttons there is little room: the pill
            // goes with the finger and fades before it reaches them.
            .opacity(splitPlace == nil ? 1 : splitShare(at: barOffset))
            .offset(x: barOffset)
            .opacity(floatsInPage ? 1 - swipeProgress : 1)
            .background { peekBars }
            .background {
                // A split's pill is small: a swipe or a pull may start anywhere
                // in the row between the dock's buttons, as on the full bar.
                if splitPlace == .address, !minimized {
                    Color.clear.contentShape(Rectangle())
                }
            }
            // The link sheet has no other tabs to swipe or pull to; there a
            // pull down on the bar moves the sheet.
            .modifier(PageBarDragGesture(
                drag: drag, target: dragTarget,
                mask: minimized ? .none : pages.isLinkSheet ? .subviews : .all
            ))
        }
    }

    // MARK: - Swipe between pages

    /// The bar and the page travel the same share of their own width, so they
    /// reach the end together while the bar stays under the finger.
    private var barSpan: CGFloat { splitPlace == nil ? barWidth + peekGap : barWidth * 0.62 }
    /// The pill stays where it is, as the dock does in minimal mode: only the
    /// page follows the finger.
    private var barOffset: CGFloat {
        guard !minimized else { return 0 }
        return pageSpan > 0 ? swipeOffset * barSpan / pageSpan : swipeOffset
    }

    /// Past the last page there is a new one, as in Safari. Not from a page
    /// that is itself still empty.
    private var offersNewPage: Bool { pages.neighbours.next == nil && model.pageURL != nil }

    /// How much of a split's pill shows this far from the middle.
    private func splitShare(at offset: CGFloat) -> Double {
        Double(max(0, 1 - abs(offset) / max(barWidth * 0.3, 1)))
    }

    /// The pill that comes in beside a split's: the neighbour's address, or
    /// the plus of a new page.
    private func splitPeekPill(_ page: OpenPage?, at offset: CGFloat) -> some View {
        let locked = page.map { PrivateTabLock.shared.isLocked(page: $0.model.privateLockID) } ?? false
        return Group {
            if let page {
                Text(verbatim: locked ? String(localized: "kept.private_tab")
                    : page.url.map(Self.domain(of:)) ?? String(localized: "browser.search_placeholder"))
                    .zenFont(15, weight: .semibold, design: .rounded)
                    .lineLimit(1)
            } else {
                Image(systemName: "plus").font(.system(size: 18, weight: .semibold))
            }
        }
        .foregroundStyle(ink)
        .padding(.horizontal, MiniBrowserChromeMetrics.splitBarPadding)
        .frame(minWidth: MiniBrowserChromeMetrics.splitBarMinWidth, maxWidth: MiniBrowserChromeMetrics.splitBarMaxWidth)
        .fixedSize(horizontal: true, vertical: false)
        .frame(height: barHeight)
        .floatingGlassCapsule()
        .opacity(splitShare(at: offset))
        .offset(x: offset)
        .allowsHitTesting(false)
    }

    /// How much of a whole swipe to the next page is done, 0 to 1.
    private var swipeProgress: Double {
        pageSpan > 0 ? min(1, Double(abs(swipeOffset) / pageSpan)) : 0
    }

    /// On a wide screen (iPad, an iPhone held sideways) the bar ends far from
    /// the screen's edges. What waits beside it would pop up in the middle of
    /// the page and vanish there again, so there the bars fade into each other
    /// and a new page brings no pill.
    private var floatsInPage: Bool { Self.floatsInPage(barWidth: barWidth, pageSpan: pageSpan) }

    static func floatsInPage(barWidth: CGFloat, pageSpan: CGFloat) -> Bool {
        barWidth > 0 && pageSpan - barWidth > 120
    }

    /// The neighbours' bars wait just off the edges and follow the finger.
    @ViewBuilder
    private var peekBars: some View {
        if swipeOffset != 0, !minimized {
            let neighbours = pages.neighbours
            ZStack {
                if splitPlace != nil {
                    if barOffset > 0, let previous = neighbours.previous {
                        splitPeekPill(previous, at: barOffset - barSpan)
                    } else if barOffset < 0, !revealsNewPage, let next = neighbours.next {
                        splitPeekPill(next, at: barOffset + barSpan)
                    } else if barOffset < 0, offersNewPage || revealsNewPage {
                        splitPeekPill(nil, at: barOffset + barSpan)
                    }
                } else if let previous = neighbours.previous {
                    peekBar(previous).offset(x: barOffset - barSpan)
                }
                if splitPlace != nil {
                    EmptyView()
                } else if let next = neighbours.next, !revealsNewPage {
                    peekBar(next).offset(x: barOffset + barSpan)
                } else if offersNewPage || revealsNewPage, barOffset < 0, !floatsInPage {
                    newPagePill
                }
            }
            .opacity(floatsInPage ? swipeProgress : 1)
        }
    }

    /// Past the last page there is nothing to show an address for: a pill opens
    /// in the space the bar leaves behind, as wide as the finger has pulled it.
    private var newPagePill: some View {
        let width = max(0, -barOffset - peekGap)
        return Image(systemName: "plus")
            .font(.system(size: 18, weight: .semibold))
            .foregroundStyle(ink.opacity(0.85))
            .opacity(min(1, width / 90))
            .frame(width: width, height: barHeight)
            .floatingGlassCapsule()
            .offset(x: barWidth / 2 + peekGap + barOffset + width / 2)
            .allowsHitTesting(false)
    }

    /// The whole bar of the page coming in, drawn exactly like the real one:
    /// when the swipe ends, the real bar takes over without a visible change.
    private func peekBar(_ page: OpenPage) -> some View {
        let peek = page.model
        // A locked private page keeps its address to itself as it slides in.
        let locked = PrivateTabLock.shared.isLocked(page: peek.privateLockID)
        let url = locked ? nil : page.url
        let back = peek.canStepBack || page.openerID != nil
        return HStack(spacing: Self.glyphSpacing) {
            if back {
                peekGlyph("chevron.backward")
            }
            if peek.canGoForward {
                peekGlyph("chevron.forward")
            }
            Spacer(minLength: 0)
            peekGlyph("arrow.clockwise")
        }
        .padding(.horizontal, Self.barPadding)
        .frame(width: barWidth, height: barHeight)
        .overlay(alignment: .leading) {
            AddressLabel(
                text: locked ? String(localized: "kept.private_tab")
                    : url.map(Self.domain(of:)) ?? String(localized: "browser.search_placeholder"),
                symbol: Self.symbol(for: url, notSecure: peek.loadedUnderCertificateException),
                barWidth: barWidth,
                leadingInset: Self.leadingInset(back: back, forward: peek.canGoForward),
                trailingInset: Self.trailingInset,
                dimmed: url == nil
            )
        }
        .floatingGlassCapsule()
        .allowsHitTesting(false)
    }

    private func peekGlyph(_ systemName: String, upright: Bool = false) -> some View {
        Image(systemName: systemName)
            .font(.system(size: 18, weight: .semibold))
            .rotationEffect(.degrees(upright ? 90 : 0))
            .foregroundStyle(ink.opacity(0.85))
            .frame(width: 32, height: barHeight - 8)
            // The same 44pt slot the real bar's glyphs take, so the bar that
            // slides in matches the one it replaces.
            .frame(minWidth: 44, minHeight: 44)
    }

    private var dragTarget: PageBarDragTarget {
        PageBarDragTarget(
            pages: pages,
            offersNewPage: offersNewPage,
            barWidth: barWidth,
            scale: barWidth > 0 && !minimized ? pageSpan / (barWidth + peekGap) : 1,
            swipeOffset: $swipeOffset,
            onSwipeStart: onSwipeStart, onSwipeEnd: onSwipeEnd,
            onPullStart: onPullStart, onPullChange: onPullChange, onPullEnd: onPullEnd
        )
    }

    /// The same swipes from the pill, whose touches UIKit owns.
    private func pillSwiped(_ swipe: PillPressTarget.Swipe) {
        switch swipe {
        case .moved(let translation):
            drag.moved(translation, on: dragTarget)
        case .ended(let translation, let velocity):
            // SwiftUI's own prediction: a quarter second at this speed.
            drag.ended(translation, flung: translation.width + velocity.width / 4, velocity: velocity, on: dragTarget)
        case .cancelled:
            drag.cancelled(on: dragTarget)
        }
    }

    private var canGoBack: Bool { model.canStepBack || page?.openerID != nil }

    /// The bar's layout, so the label can know where the buttons end without
    /// measuring them: a measured frame arrives a frame late and the label
    /// would jump while back or forward fade.
    static let barPadding = BrowserNavigationControls.barPadding
    static let glyphSpacing = BrowserNavigationControls.glyphSpacing
    static let glyphSlot = BrowserNavigationControls.glyphSlot
    /// Back and forward, each only when it is shown.
    static func leadingInset(back: Bool, forward: Bool) -> CGFloat {
        BrowserNavigationControls.leadingInset(back: back, forward: forward)
    }
    /// The reload; the menu lives in the dock.
    static let trailingInset = BrowserNavigationControls.trailingInset()

    /// The domain, the way Safari prints it, or the prompt on an empty page.
    private var addressText: String {
        privateLocked ? String(localized: "kept.private_tab") : Self.addressText(for: model)
    }

    static func addressText(for model: MiniBrowserModel) -> String {
        guard let url = model.effectiveURL, !model.pageHost.isEmpty else {
            return String(localized: "browser.search_placeholder")
        }
        return domain(of: url)
    }

    private var accessibilityTitle: String {
        privateLocked ? String(localized: "kept.private_tab") : Self.accessibilityTitle(for: model)
    }

    static func accessibilityTitle(for model: MiniBrowserModel) -> String {
        let title = model.pageTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        // Under an error panel the title is that of the page underneath.
        if !title.isEmpty, model.pageError == nil { return title }
        let host = model.pageHost
        return host.isEmpty ? String(localized: "browser.search_placeholder") : host
    }

    /// The host without a leading "www.", as Safari shows it.
    static func domain(of url: URL) -> String {
        guard let host = url.host, !host.isEmpty else { return url.absoluteString }
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }

    /// An open padlock for an unencrypted page, the magnifier for an empty one,
    /// nothing for an encrypted page: the domain alone says enough there. A page
    /// that only loaded past a certificate error says so instead.
    static func symbol(for url: URL?, notSecure: Bool = false) -> String? {
        switch url?.scheme?.lowercased() {
        case "https": return notSecure ? "exclamationmark.triangle.fill" : nil
        case "http": return "lock.open"
        case nil: return "magnifyingglass"
        default: return nil
        }
    }

    /// Whether the page came over an encrypted connection, for VoiceOver.
    /// An error page (a bad certificate among them) made no connection to
    /// vouch for, so it says nothing. A page that only loaded past the reader's
    /// certificate exception is not secure, however encrypted it is.
    private var connectionLabel: String? { Self.connectionLabel(for: model) }

    static func connectionLabel(for model: MiniBrowserModel) -> String? {
        guard model.pageError == nil else { return nil }
        switch model.effectiveURL?.scheme?.lowercased() {
        case "https":
            return model.loadedUnderCertificateException
                ? String(localized: "browser.connection_insecure")
                : String(localized: "browser.connection_secure")
        case "http": return String(localized: "browser.connection_insecure")
        default: return nil
        }
    }

    private var editor: some View {
        // The clear button stays at the bottom of the field, level with the
        // close circle, however many lines the address runs to.
        HStack(alignment: .bottom, spacing: 0) {
            NativeAddressField(
                text: Binding(get: { model.addressText }, set: { model.addressText = $0 }),
                placeholder: String(localized: "browser.search_placeholder"),
                ink: UIColor(ink),
                // The system tint, so caret and selection use the usual iOS accent.
                caret: UIColor.tintColor,
                isFocused: isAddressFocused && !pages.keepsKeyboardAway,
                onSubmit: onSubmit,
                onFocusChange: { focused in
                    if !pages.keepsKeyboardAway { isAddressFocused = focused }
                }
            )
            if !model.addressText.isEmpty {
                clearButton
            } else {
                if let onImageSearch {
                    imageSearchButton(onImageSearch)
                }
                if model.opensWithSearch, page != nil {
                    // Nothing typed into a new page yet: the slot of the clear
                    // button chooses whether the page opens private.
                    incognitoButton
                }
            }
        }
        .padding(.leading, 16)
        // The clear glyph ends on the same inset the text starts on. The
        // button fills the pill's end, so the target stays large without the
        // air that made the right side look wider.
        .padding(.trailing, 2)
        .frame(minHeight: barHeight)
        .floatingGlassField()
        // Named as a group, so the buttons inside keep their own names.
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text("browser.search_placeholder"))
        .onAppear {
            // The field is created before it can become first responder.
            DispatchQueue.main.async {
                guard addressEditing else { return }
                isAddressFocused = true
            }
        }
    }

    /// Clears the address while typing. Drawn here rather than by the text
    /// field: the system button brings its own trailing inset inside the
    /// field, which left a wider gap on that side than the text has on the
    /// other, and its touch area is only as big as its glyph.
    private var clearButton: some View {
        Button {
            model.addressText = ""
        } label: {
            Image(systemName: "xmark.circle.fill")
                .font(.system(size: 17, weight: .semibold))
                // Full ink, like the system's clear button on glass.
                .foregroundStyle(ink)
                // A full-height slot in the capsule's round end: 44pt of
                // target, with the glyph in the middle of it.
                .frame(width: barHeight, height: barHeight)
                .contentShape(Circle())
        }
        .buttonStyle(GlyphPressStyle())
        .accessibilityLabel(Text("browser.clear_search"))
    }

    /// A picture in place of words. Only in the empty field: the first letter
    /// gives the room back to the text.
    private func imageSearchButton(_ search: @escaping (ImageSearchSource) -> Void) -> some View {
        ImageSearchButton(ink: ink, onPick: search)
            .frame(width: 40, height: barHeight)
            .accessibilityLabel(Text("browser.image_search"))
    }

    /// Open eyes for a normal page; lowered lids once it is private. The
    /// field is short, so no label: the private page says so behind it.
    private var incognitoButton: some View {
        Button {
            withAnimation(.easeInOut(duration: 0.25)) {
                model.setPrivate(!model.isPrivate)
            }
            AppServices.haptics.selectionChanged()
        } label: {
            Group {
                if model.isPrivate {
                    Image("incognito")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 22, height: 18)
                } else {
                    Image(systemName: "eyes")
                        .font(.system(size: 17, weight: .semibold))
                }
            }
            .foregroundStyle(ink.opacity(model.isPrivate ? 0.8 : 0.4))
            .transition(.opacity)
            .frame(width: barHeight, height: barHeight)
            .contentShape(Circle())
        }
        .buttonStyle(GlyphPressStyle())
        .accessibilityLabel(Text("browser.incognito"))
        .accessibilityAddTraits(model.isPrivate ? .isSelected : [])
        .accessibilityHint(Text("browser.incognito.hint"))
    }

    /// The way out of editing. Safari keeps it outside the field, as a circle.
    private var closeCircle: some View {
        AddressCloseCircle(ink: ink, action: onCancel)
    }
}

/// The domain in the navigation bar, drawn over the whole bar. It sits in the
/// middle of the bar, as in Safari, so back appearing beside it does not push
/// it around; only when the buttons leave too little room does it slide
/// aside. A domain too long for the space fades out at its end instead of
/// breaking off with "…". Its space comes in as insets from the bar's edges,
/// worked out from which buttons show, so it moves in the same animation as
/// the buttons rather than a frame after them.
struct AddressLabel: View {
    let text: String
    let symbol: String?
    let barWidth: CGFloat
    /// Where the buttons on either side end, from the bar's edges.
    let leadingInset: CGFloat
    let trailingInset: CGFloat
    /// The prompt on an empty page is quieter than a real domain.
    var dimmed = false

    @Environment(\.colorScheme) private var scheme
    @State private var contentWidth: CGFloat = 0

    /// How long the fade at the end is.
    private let fadeLength: CGFloat = 28

    private var areaWidth: CGFloat { max(0, barWidth - leadingInset - trailingInset) }
    private var overflows: Bool { contentWidth > areaWidth + 0.5 }

    /// Where the text starts on the bar: centred while it fits there, else as
    /// close to that as its space allows.
    private var x: CGFloat {
        guard !overflows else { return leadingInset }
        let centred = (barWidth - contentWidth) / 2
        return min(max(centred, leadingInset), barWidth - trailingInset - contentWidth)
    }

    var body: some View {
        HStack(spacing: 5) {
            if let symbol {
                Image(systemName: symbol)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.6))
            }
            Text(verbatim: text)
                .zenFont(16, weight: .semibold, design: .rounded)
                .foregroundStyle(Palette.ink(scheme).opacity(dimmed ? 0.55 : 1))
                .lineLimit(1)
        }
        .fixedSize()
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { contentWidth = $0 }
        .offset(x: x)
        .frame(width: barWidth, alignment: .leading)
        // Only the space between the buttons shows text; past its end it fades.
        .mask(alignment: .leading) {
            LinearGradient(
                stops: overflows
                    ? [
                        .init(color: .black, location: 0),
                        .init(color: .black, location: max(0, 1 - fadeLength / max(areaWidth, 1))),
                        .init(color: .clear, location: 1),
                    ]
                    : [.init(color: .black, location: 0), .init(color: .black, location: 1)],
                startPoint: .leading,
                endPoint: .trailing
            )
            .frame(width: areaWidth)
            .offset(x: leadingInset)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Its content at its own height while it fits above the bar, a scroll view
/// of the height that is left once it does not. In portrait the menu and the
/// suggestions always fit; on an iPhone held sideways, more so with the
/// keyboard up, the screen is shorter than either, and without this they ran
/// off its top edge.
private struct ScrollsWhenTall<Content: View>: View {
    var anchor: UnitPoint
    @ViewBuilder var content: () -> Content

    var body: some View {
        ViewThatFits(in: .vertical) {
            content()
                .fixedSize(horizontal: false, vertical: true)
            ScrollView(.vertical) {
                content()
            }
            .scrollBounceBehavior(.basedOnSize)
            .defaultScrollAnchor(anchor)
        }
    }
}


/// A card or tile inside the page menu: a flat grey fill on a big continuous
/// corner, with no rim, over the menu's glass. Site Settings is drawn by the
/// same cards, so its groups use it too. The content is clipped to the card's
/// shape, so a pressed row's fill follows the card's rounded ends instead of
/// squaring them off.
extension View {
    /// `isOn` fills it more strongly: a tile that is a switch, turned on.
    func menuCard(_ scheme: ColorScheme, isOn: Bool = false) -> some View {
        modifier(MenuCard(scheme: scheme, isOn: isOn))
    }
}

extension View {
    /// A menu row's text, with the air every row keeps above and below it.
    /// On the text, not the row: a switch or a stepper beside it is taller
    /// than one line and would add its own height to the air.
    func menuRowText() -> some View {
        padding(.vertical, MiniBrowserChromeMetrics.menuRowTextInset)
    }
}

private struct MenuCard: ViewModifier {
    var scheme: ColorScheme
    var isOn = false
    @Environment(\.menuCardRadius) private var radius

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        return content
            .background(
                scheme == .dark ? Color.white.opacity(isOn ? 0.26 : 0.10) : Color.black.opacity(isOn ? 0.18 : 0.05),
                in: shape
            )
            .clipShape(shape)
    }
}

/// Hides a sheet, its dimming included, without dismissing it: the sheet's
/// container fades out and back in, and so does the dimming the system lays
/// over the screen under it. A finger already on the sheet keeps its hold,
/// which a dismissal would take away.
private struct SheetContainerFader: UIViewRepresentable {
    var hidden: Bool

    final class Coordinator {
        /// What was faded out, to fade back in.
        var faded: [UIView] = []
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.isUserInteractionEnabled = false
        return view
    }

    func updateUIView(_ view: UIView, context: Context) {
        let coordinator = context.coordinator
        if hidden {
            guard coordinator.faded.isEmpty, let container = Self.container(of: view) else { return }
            var views = [container]
            if let window = container.window { views += Self.dimmingViews(in: window, depth: 3) }
            coordinator.faded = views
            UIView.animate(withDuration: 0.12, delay: 0, options: [.beginFromCurrentState, .allowUserInteraction]) {
                views.forEach { $0.alpha = 0 }
            }
        } else {
            guard !coordinator.faded.isEmpty else { return }
            let views = coordinator.faded
            coordinator.faded = []
            UIView.animate(withDuration: 0.2, delay: 0, options: [.beginFromCurrentState, .allowUserInteraction]) {
                views.forEach { $0.alpha = 1 }
            }
        }
    }

    static func dismantleUIView(_ view: UIView, coordinator: Coordinator) {
        // The sheet went while hidden. Its container goes with it, but the
        // dimming under it belongs to the screen below and must come back.
        coordinator.faded.forEach { $0.alpha = 1 }
        coordinator.faded = []
    }

    /// The presentation's container: from the view, up to its view
    /// controller, up to the one that was presented.
    private static func container(of view: UIView) -> UIView? {
        var responder: UIResponder? = view
        while let next = responder?.next, !(next is UIViewController) { responder = next }
        guard var controller = responder?.next as? UIViewController else { return nil }
        while let parent = controller.parent { controller = parent }
        return controller.presentationController?.containerView
    }

    /// The system's dimming layers near the top of the window: the sheet's
    /// own and the one it lays over the screen it was presented from.
    private static func dimmingViews(in view: UIView, depth: Int) -> [UIView] {
        guard depth > 0 else { return [] }
        return view.subviews.flatMap { sub -> [UIView] in
            let dims = String(describing: type(of: sub)).hasSuffix("DimmingView")
            return (dims ? [sub] : []) + dimmingViews(in: sub, depth: depth - 1)
        }
    }
}

private extension View {
    /// A capsule of glass with a light tint, so a thin one still shows.
    @ViewBuilder
    func tintedGlassCapsule(_ tint: Color) -> some View {
        if #available(iOS 26.0, *) {
            glassEffect(.regular.tint(tint), in: Capsule())
        } else {
            background(.ultraThinMaterial, in: Capsule())
                .background(tint, in: Capsule())
        }
    }
}
