import SwiftUI
import UIKit

/// How round this display's corners are. Apple has no public API for it, so
/// the values come by panel height; only home-button phones and unknown panels
/// fall through to square.
///
/// Read from the scene's current screen every time: iPhone Duo moves the app
/// between its outer and inner display while it runs, and the two panels are
/// rounded differently.
@MainActor
enum DisplayCorners {
    static var radius: CGFloat {
        guard let screen = currentScreen else { return 0 }
        if screen.traitCollection.userInterfaceIdiom == .pad { return 18 }
        switch Int(max(screen.nativeBounds.width, screen.nativeBounds.height)) {
        case 2622, 2736, 2868: return 62
        case 2556, 2796: return 55
        // iPhone Duo inner display. Its outer display rounds only the
        // camera side this much (the hinge side barely at all); the larger
        // value is used, since a card has one radius for all four corners.
        case 2853: return 44.8
        case 2034: return 49.5
        case 2778: return 53.33
        case 2532: return 47.33
        case 2340: return 44
        case 1792: return 41.5
        case 2436, 2688: return 39
        default: return 0
        }
    }

    /// The screen the foreground scene is on, not `UIScreen.main`, which a
    /// two-display iPhone cannot answer.
    private static var currentScreen: UIScreen? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return (scenes.first { $0.activationState == .foregroundActive } ?? scenes.first)?.screen
    }
}

/// Where the iPhone's app switcher puts its cards, as one pure calculation, so
/// the page can land exactly on its card without measuring anything.
///
/// A card is the page alone, without the status bar's strip above it, in the
/// page's own proportions. The focused card sits right of
/// the middle; each card further right lies on top and runs away quickly,
/// each card further left tucks in behind with less and less showing.
struct PageDeckGeometry {
    let screen: CGSize
    /// How many cards the deck holds. A card on its way out already counts as
    /// gone, so the cards sliding into its place do not move a second time
    /// when it is removed.
    let count: CGFloat
    /// The status bar's height: the page starts below it, and so does a card
    /// grown back to the page.
    var topInset: CGFloat = 0

    /// The part of the screen the page fills.
    var pageHeight: CGFloat { max(0, screen.height - topInset) }

    /// Gentler than the display's own curve scaled down with the card: a
    /// page's header sits right in the top corners and would be cut off.
    @MainActor static var cornerRadius: CGFloat { max(14, DisplayCorners.radius * focusScale * cornerShare) }
    private static let cornerShare: CGFloat = 0.8
    /// A tapped card growing back into its page, and the deck parting around it.
    static let openMotion = Animation.spring(duration: 0.3, bounce: 0)

    private static let focusScale: CGFloat = 0.6875
    private static let scaleStep: CGFloat = 0.0105
    /// The focused card's left edge, as a share of the width.
    private static let restingLeft: CGFloat = 0.29
    /// Left edges grow as `spread * (growth^offset - 1)` from there. Two curves
    /// that meet without a kink: one tucks the cards behind, one throws them off.
    private static let behindSpread: CGFloat = 0.369
    private static let behindGrowth: CGFloat = 2.39
    private static let aheadSpread: CGFloat = 0.3876
    private static let aheadGrowth: CGFloat = 2.29
    /// A card's middle, as a share of the height. A little below the
    /// screen's own: a card is the page alone, shorter than the screen.
    private static let middle: CGFloat = 0.52

    /// Kept clear above the focused card for its icon and name.
    private static let headerReserve: CGFloat = 44
    /// Kept clear below it for the overview's buttons.
    private static let dockReserve: CGFloat = 100

    /// The largest scale at which the card still fits between its name and
    /// the buttons. Only a short screen needs it: an iPhone held sideways,
    /// where the usual scale ran the card under the buttons.
    private var fitScale: CGFloat {
        guard pageHeight > 0 else { return Self.focusScale }
        return max(0.3, (screen.height - Self.headerReserve - Self.dockReserve) / pageHeight)
    }

    private var focusScale: CGFloat { min(Self.focusScale, fitScale) }

    /// How far the cards behind tuck in, as a share of the design's own
    /// spread. Measured in fractions of the width, the fan puts a card far
    /// past the one in front on a short screen: sideways an iPhone left two
    /// thirds of the neighbour visible, and a dark page behind a dark one read
    /// as the focused card drawn twice. There the tuck keeps to a share of the
    /// card's *height* instead, which is what the eye reads as the card's
    /// size. Upright the two agree and this is 1, so the deck looks as before.
    ///
    /// Only the cards behind use it. Compressed, the cards ahead of the focus
    /// sat on top of it: on an iPad on its side the focused card was a narrow
    /// strip under them, the next card was cut by the right edge, and the card
    /// in the middle of the screen was not the one in focus. The cards ahead
    /// have the whole screen's width to run off into, so they keep the spread
    /// the design gives them, as they do on the iPhone upright.
    private var spreadScale: CGFloat {
        let naturalTuck = Self.behindSpread * screen.width * (1 - pow(Self.behindGrowth, -1))
        let wantedTuck = cardSize.height * Self.behindSliver
        guard naturalTuck > 0 else { return 1 }
        return min(1, max(0.18, wantedTuck / naturalTuck))
    }

    /// The strip of a card behind that stays visible under the one in front.
    private static let behindSliver: CGFloat = 0.145

    /// The focused card's middle: the usual place while the card clears its
    /// name and the buttons there, otherwise the middle of the room between
    /// them. A short window can need the move before the card has to shrink.
    private var middleY: CGFloat {
        let usual = screen.height * Self.middle
        let half = pageHeight * focusScale / 2
        let clears = usual - half >= Self.headerReserve
            && usual + half <= screen.height - Self.dockReserve
        guard !clears else { return usual }
        return (Self.headerReserve + screen.height - Self.dockReserve) / 2
    }

    var cardSize: CGSize {
        CGSize(width: screen.width * focusScale, height: pageHeight * focusScale)
    }

    func frame(index: CGFloat, focus: CGFloat) -> CGRect {
        let offset = index - focus
        let scale = focusScale + Self.scaleStep * min(2, max(-4, offset))
        let size = CGSize(width: screen.width * scale, height: pageHeight * scale)
        // Cards behind tuck in (`spreadScale`); the ones ahead keep the full
        // spread, so they clear the middle of the focused card instead of
        // lying on top of it (see `spreadScale`).
        let spread = offset < 0 ? spreadScale : 1
        let left = screen.width * Self.left(at: min(3, offset), spread: spread)
        return CGRect(
            x: left + endShift(focus: focus),
            y: middleY - size.height / 2,
            width: size.width,
            height: size.height
        )
    }

    /// With nothing on top of it the last card moves to the true middle.
    private func endShift(focus: CGFloat) -> CGFloat {
        let last = max(0, count - 1)
        let near = min(1, max(0, 1 - (last - focus)))
        let eased = near * near * (3 - 2 * near)
        let centered = (screen.width - cardSize.width) / 2
        return (centered - screen.width * Self.restingLeft) * eased
    }

    private static func left(at offset: CGFloat, spread: CGFloat = 1) -> CGFloat {
        offset < 0
            ? restingLeft + behindSpread * spread * (pow(behindGrowth, offset) - 1)
            : restingLeft + aheadSpread * spread * (pow(aheadGrowth, offset) - 1)
    }
}

/// One card's place in the deck. The focus is interpolated here, frame by
/// frame, so a card follows the deck's curve while it settles instead of
/// cutting straight across to where it ends.
private struct DeckCardPlacement: ViewModifier, Animatable {
    let deck: PageDeckGeometry
    var index: CGFloat
    var focus: CGFloat
    var reveal: CGFloat
    var lift: CGFloat
    /// 1 is this card grown to the whole screen.
    var expansion: CGFloat
    /// The cards the deck holds. Fractional while one leaves, and animated
    /// with the rest, so the deck's end moves along the same curve.
    var count: CGFloat
    /// The card the others make way for, all the way off the screen. Nil for
    /// the one in focus, whose page covers what is left of them.
    var opening: CGFloat?

    var animatableData: AnimatablePair<AnimatablePair<CGFloat, CGFloat>, AnimatablePair<CGFloat, AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>>>> {
        get { AnimatablePair(AnimatablePair(index, focus), AnimatablePair(reveal, AnimatablePair(lift, AnimatablePair(expansion, count)))) }
        set {
            index = newValue.first.first
            focus = newValue.first.second
            reveal = newValue.second.first
            lift = newValue.second.second.first
            expansion = newValue.second.second.second.first
            count = newValue.second.second.second.second
        }
    }

    func body(content: Content) -> some View {
        let deck = PageDeckGeometry(screen: self.deck.screen, count: count, topInset: self.deck.topInset)
        let resting = deck.frame(index: index, focus: focus)
        // Grown all the way, the card is the page: below the status bar.
        let frame = CGRect(
            x: resting.minX * (1 - expansion),
            y: resting.minY + (deck.topInset - resting.minY) * expansion,
            width: resting.width + (deck.screen.width - resting.width) * expansion,
            height: resting.height + (deck.pageHeight - resting.height) * expansion
        )
        let offset = index - focus
        // The neighbours come in from the sides as the page shrinks.
        let side = opening.map { index - $0 } ?? offset
        let aside = abs(side) < 0.01 || expansion > 0
            ? 0
            : (side < 0 ? -1 : 1) * deck.screen.width * (opening == nil ? 0.75 : 1.1) * (1 - reveal)
        return content
            .scaleEffect(frame.width / max(deck.cardSize.width, 1))
            .position(x: frame.midX + aside, y: frame.midY + lift)
    }
}

/// Cards the deck is not resting on sit a little in the dark, the ones behind
/// more than the one lying on top, so the focused card stands out. On a dark
/// background the shadows hardly show, so the dimming does more of the work.
struct DeckCardDim: ViewModifier, Animatable {
    var offset: CGFloat
    let isDark: Bool

    var animatableData: CGFloat {
        get { offset }
        set { offset = newValue }
    }

    func body(content: Content) -> some View {
        let dim = isDark
            ? (offset < 0 ? min(0.45, -offset * 0.3) : min(0.26, offset * 0.22))
            : (offset < 0 ? min(0.3, -offset * 0.2) : min(0.16, offset * 0.14))
        return content.opacity(Double(dim))
    }
}

/// Fades a card's icon and name with its place in the deck.
private struct DeckHeaderFade: ViewModifier, Animatable {
    var offset: CGFloat
    var reveal: CGFloat
    /// Only the focused card has room for its name.
    let isName: Bool

    var animatableData: AnimatablePair<CGFloat, CGFloat> {
        get { AnimatablePair(offset, reveal) }
        set {
            offset = newValue.first
            reveal = newValue.second
        }
    }

    func body(content: Content) -> some View {
        let place = isName
            ? 1 - min(1, abs(offset) * 2.5)
            : 1 - min(1, max(0, -offset - 1.5) * 2)
        return content.opacity(Double(place * reveal))
    }
}

/// Every open page as a card, the way the iPhone shows its running apps. The
/// deck slides sideways under the finger and comes to rest on a card. A card
/// opens with a tap and closes when it is pulled up; long press has the rest.
/// It sits between the page and the browser's dock, which stays on screen and
/// changes its controls, so the two never stack.
struct OpenPagesOverview: View {
    let pages: OpenPagesStore
    let spaces: [ZenSpace]
    /// How a pin from here is written; folders are offered only for pins.
    let saveKind: SaveKind
    /// The group whose tabs are shown; nil at the top level.
    @Binding var groupID: String?
    /// The card the arrow keys marked, and what the keyboard asks for.
    let selection: TabSwitcherSelection
    /// The card the page itself stands in for right now.
    var hiddenCardID: String?
    /// The card growing back into its page, and how far it has got.
    var expandingCardID: String?
    var expansion: CGFloat
    /// Where each grid card's picture is, in the overview's own space. The
    /// browser reads it to fly the page into its cell and back out of it.
    let gridFrames: GridCardFrames
    /// A page that is not part of the deck yet.
    var excludedCardID: String?
    /// Everything the overview has on its ground, the ground itself left out.
    /// It fades when a new page takes over: that one lies on the same fog.
    var contentOpacity: Double
    /// 0 with only the page on screen, 1 with the deck fully there.
    var reveal: CGFloat
    /// Cards that lie on top of the page's own card wait until it has landed:
    /// the page flies above the deck and could not pass under them.
    var aheadReveal: CGFloat
    /// Status bar height: the page, and so each card, starts below it.
    var topInset: CGFloat
    /// Where a split's card cuts its pages (see `SplitCardLayout`).
    let splitLayout: SplitCardLayout
    /// Height of the browser's dock, which stays over the overview.
    var bottomClearance: CGFloat
    /// Settings, from the deck's top trailing corner. Nil hides the button:
    /// screens without a settings sheet (the browser's own previews) keep none.
    var onOpenSettings: (() -> Void)?
    /// Signed in to Mozilla: a page's menu can send it to another device.
    var canSendToDevice = false
    /// Opens the device list for a page's address and title. Nil offers no row.
    var onSendToDevice: ((URL, String) -> Void)?
    var onOpen: (OpenTab) -> Void

    @Environment(\.colorScheme) private var scheme
    @Environment(\.spacesDrawer) private var spacesDrawer
    /// A pull into the spaces is under way (see `DrawerDragCancellation`).
    @GestureState private var pullingDrawer = false
    @State private var pinError: String?
    /// The group being renamed, and what is typed for it.
    @State private var renamedGroup: OpenTabGroup?
    @State private var newGroupName = ""
    /// The group "Add tabs" picks tabs for.
    @State private var fillingGroup: OpenTabGroup?
    /// The group the reader just came out of, or its front tab where that was
    /// the group's end: the grid comes back on its card.
    @State private var leftGroupID: String?
    /// A group opening or closing, and how far it is open.
    @State private var groupFlight: TabGroupFlight?
    @State private var groupProgress: CGFloat = 0
    /// How far the finger had gone when its swipe ran past the group's first
    /// card and began to close the group; 0 for a swipe from the edge.
    @State private var groupBackOrigin: CGFloat = 0
    /// The bookmark sheet a card's menu opened, with the page it saves.
    @State private var bookmarkTarget: BookmarkTarget?
    /// The card in focus; between two whole numbers while the deck moves.
    @State private var focus: CGFloat
    /// Tab ids in the order from Settings, the newest last, fixed when the deck comes up: like
    /// the running apps, the deck reorders only the next time it opens, never
    /// under the finger or under a card that was just tapped.
    @State private var order: [String]
    @State private var dragStartFocus: CGFloat?
    @State private var dragAxis: DragAxis?
    /// The card being pulled up, and how far.
    @State private var liftedID: String?
    @State private var lift: CGFloat = 0
    /// How the other cards have closed the gap the lifted one will leave.
    @State private var gap: CGFloat = 0
    /// The tab layout from Settings, live: switching it reorders the very
    /// overview that is on screen.
    @AppStorage(PreferenceKeys.tabLayout) private var storedLayout = ""

    /// The sort order from Settings, live as well: the settings open over
    /// this very overview.
    @AppStorage(PreferenceKeys.tabSortOrder) private var storedSortOrder = ""

    private var layout: TabLayout {
        TabLayout(rawValue: storedLayout) ?? TabLayout.stored(in: AppServices.preferences)
    }

    private enum DragAxis { case sideways, up, back, ignored }

    // The pinch between the app switcher and the grid (see `TabLayoutPinch`).

    private enum PinchPhase {
        case idle
        /// The fingers have the cards; letting go now takes them back.
        case tracking
        /// Snapped: the cards are on their way into the other layout.
        case snapping
    }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var pinchPhase: PinchPhase = .idle
    /// This pinch has done its work, or may not start any: the fingers have to
    /// leave the screen before the next one.
    @State private var pinchSpent = false
    /// The cards' size under the fingers, and the point that stays put.
    @State private var zoom: CGFloat = 1
    @State private var zoomAnchor: UnitPoint = .center
    /// Where the fingers came down.
    @State private var pinchStart: CGPoint = .zero
    @State private var morph: TabLayoutMorph?
    /// 0 is the app switcher, 1 the grid.
    @State private var morphProgress: CGFloat = 0
    @State private var touch = OverviewTouch()
    @State private var gridScroll = GridScroll()
    /// A finger moves the deck; falls back to false when the system ends it.
    @GestureState private var deckDragging = false

    /// The grid's one decision per finger: a swipe that sets off to the left
    /// beside the cards is the spaces drawer's pull, one on a card is the
    /// card's, and up and down belong to the scroll view. Nil until the
    /// finger has moved far enough to tell, and nil again the moment the
    /// gesture ends — even when it is cancelled, which never reaches
    /// `onEnded` and would leave a plain state stuck on the last answer.
    @GestureState private var gridDragIsSideways: Bool?
    /// A grid card being swiped aside to close it, and how far. Gesture
    /// state, so a swipe that is cancelled springs the card back as well.
    @GestureState(resetTransaction: Transaction(animation: .spring(duration: 0.3, bounce: 0.15)))
    private var gridSwipe: GridSwipe?
    /// The same from iOS 18 on, where one pan serves the whole grid.
    @State private var gridPan: GridPan?
    /// The grid card on its way off to the side after a swipe that closes it.
    @State private var thrownGridCard: ThrownGridCard?

    private struct ThrownGridCard: Equatable {
        let id: String
        let toLeft: Bool
    }

    /// What a sideways swipe over the grid moves.
    private enum GridPan: Equatable {
        case card(id: String, x: CGFloat)
        case drawer
        /// To the right beside the cards, or in from the left edge: out of the group.
        case back
    }

    /// One finger on a grid card: up and down is the scroll's, to either side
    /// moves the card.
    private struct GridSwipe {
        let id: String
        let sideways: Bool
        var x: CGFloat = 0
    }

    init(
        pages: OpenPagesStore,
        spaces: [ZenSpace],
        saveKind: SaveKind,
        groupID: Binding<String?>,
        selection: TabSwitcherSelection,
        hiddenCardID: String?,
        expandingCardID: String?,
        expansion: CGFloat,
        gridFrames: GridCardFrames,
        excludedCardID: String?,
        contentOpacity: Double = 1,
        reveal: CGFloat,
        aheadReveal: CGFloat,
        topInset: CGFloat,
        splitLayout: SplitCardLayout,
        bottomClearance: CGFloat,
        onOpenSettings: (() -> Void)? = nil,
        canSendToDevice: Bool = false,
        onSendToDevice: ((URL, String) -> Void)? = nil,
        onOpen: @escaping (OpenTab) -> Void
    ) {
        self.pages = pages
        self.spaces = spaces
        self.saveKind = saveKind
        _groupID = groupID
        self.selection = selection
        self.hiddenCardID = hiddenCardID
        self.expandingCardID = expandingCardID
        self.expansion = expansion
        self.gridFrames = gridFrames
        self.excludedCardID = excludedCardID
        self.contentOpacity = contentOpacity
        self.reveal = reveal
        self.aheadReveal = aheadReveal
        self.topInset = topInset
        self.splitLayout = splitLayout
        self.bottomClearance = bottomClearance
        self.onOpenSettings = onOpenSettings
        self.canSendToDevice = canSendToDevice
        self.onSendToDevice = onSendToDevice
        self.onOpen = onOpen
        let ordered = pages.cards(in: groupID.wrappedValue).filter { $0.id != excludedCardID }
        _order = State(initialValue: ordered.map(\.id))
        // Right after a swipe the page on screen need not be the front card.
        let start = ordered.firstIndex { $0.contains(pages.activeID) }
            ?? max(0, ordered.count - 1)
        _focus = State(initialValue: CGFloat(start))
    }

    /// Another sort order was chosen: the cards take their new places, and the
    /// deck rests on the tab on screen, or on the newest.
    private func resort() {
        pages.releaseSwitchingOrder()
        order = pages.cards(in: shownGroup?.id).map(\.id).filter { $0 != excludedCardID }
        let cards = visibleTabs
        let active = cards.firstIndex { $0.contains(pages.activeID) }
        focus = CGFloat(active ?? max(0, cards.count - 1))
    }

    /// A group that lost its last tab is none any more.
    private var shownGroup: OpenTabGroup? { groupID.flatMap(pages.tabGroup) }

    private var visibleTabs: [OpenTab] {
        // Asked for on every frame of a drag, so it takes one pass.
        let open = pages.cards(in: shownGroup?.id).filter { $0.id != excludedCardID }
        let byID = Dictionary(open.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let ordered = Set(order)
        // A popup or split can arrive while the deck is up; it is the newest.
        return order.compactMap { byID[$0] } + open.filter { !ordered.contains($0.id) }
    }

    var body: some View {
        GeometryReader { proxy in
            let deck = PageDeckGeometry(screen: proxy.size, count: CGFloat(visibleTabs.count), topInset: topInset)
            // The gestures sit on the screen-filling container, so a swipe may
            // start above, below or beside a card and still page the deck or
            // pull the spaces over it. One container for both layouts: a pinch
            // changes the layout while its fingers are still down.
            stack(deck)
                // The deck's own moves; the grid scrolls instead.
                .simultaneousGesture(deckGesture(deck), including: layout == .grid ? .subviews : .all)
                .simultaneousGesture(drawerPullGesture(deck), including: layout == .grid ? .subviews : .all)
                // No deck moves in the grid, but the spaces drawer is still
                // pulled over the browser by a sideways swipe beside the cards.
                .dragBeforeIOS18(
                    gridDrawerPullGesture(origin: { proxy.frame(in: .global).origin }),
                    including: layout == .grid ? .all : .subviews
                )
                .dragBeforeIOS18(gridBackGesture(deck), including: layout == .grid ? .all : .subviews)
                .gridSidewaysPan(
                    isEnabled: layout == .grid && pinchPhase == .idle && reveal > 0.99,
                    touch: touch,
                    action: { gridPanned($0, screenWidth: deck.screen.width) }
                )
                .tabLayoutPinch(
                    touch: touch,
                    onChange: { pinchChanged($0, start: $1, in: deck) },
                    onEnd: { pinchEnded($0, velocity: $1, in: deck) }
                )
            .onChange(of: deckDragging) { _, dragging in
                if dragging { selection.cardID = nil } else { deckDragCancelled() }
            }
            .onChange(of: gridPan) { _, pan in
                if pan != nil { selection.cardID = nil }
            }
            .onAppear { selection.cardID = nil }
            .onChange(of: selection.request.number) { _, _ in keyboardAsked(selection.request.what) }
            // A card grows into its page: whatever layout was still on its way
            // is there at once, so the card starts from its place.
            .onChange(of: expandingCardID) { _, id in
                if id != nil {
                    finishMorph()
                    finishGroupFlight()
                }
            }
            // A card is the page at the size the window gives it now. Turning
            // the iPhone changes that size, so the pages still on screen have
            // their picture taken again; a card left with the other
            // orientation's picture showed a crop of the page. Pages with no
            // live view keep the picture they have.
            .task(id: proxy.size) {
                // The web view lays out at the new size first, after the
                // rotation's own animation: a picture asked for sooner is the
                // page still laid out for the old width, white to one side.
                try? await Task.sleep(for: .milliseconds(500))
                guard !Task.isCancelled else { return }
                await pages.refreshShots()
            }
            .modifier(OptionalDrawerDragCancellation(drawer: spacesDrawer, dragging: pullingDrawer))
            // A flick can still be settling when the drawer is grabbed: the
            // deck ends it at once, so it does not glide on inside the card
            // while the card moves aside.
            .onChange(of: spacesDrawer?.isTracking ?? false) { _, tracking in
                if tracking { stopDeckSettle() }
            }
            .onChange(of: spacesDrawer?.isOpen ?? false) { _, open in
                if open { stopDeckSettle() }
            }
            // On the spaces drawer, the spaces open from here and only here.
            .overlay(alignment: .trailing) {
                if let spacesDrawer, reveal > 0.99 {
                    DrawerGrip(drawer: spacesDrawer)
                        .padding(.bottom, bottomClearance / 2)
                        .opacity(contentOpacity)
                }
            }
        }
        // The cards are laid out from the reader's origin, so the finger is
        // read from there too. In global space it would be off by the side
        // strip on iPhone Duo.
        .coordinateSpace(.named(Self.deckSpace))
        // Top to bottom like the page, but not into a safe area at the side:
        // iPhone Duo keeps its status bar and camera in a strip there, and the
        // page ends before it. Measured over the full width, every card would
        // be a little wider than its page, and the page would jump sideways
        // and resize as it turns into its card.
        .ignoresSafeArea(edges: .vertical)
        // Settings sits in the deck's top corner, under the status bar. Only
        // once the deck has come to rest, so it never rides a transition.
        .overlay(alignment: .topTrailing) {
            if let onOpenSettings, reveal > 0.99 {
                // The overlay already keeps out of the status bar's safe area.
                settingsButton(onOpenSettings)
                    .padding(.top, 8)
                    .padding(.trailing, 20)
                    .opacity(contentOpacity)
            }
        }
        .overlay(alignment: .topLeading) {
            if let group = shownGroup {
                TabGroupBar(
                    name: group.name,
                    color: group.color,
                    onBack: { closeGroup() },
                    onAddTabs: { fillingGroup = group },
                    onRename: { beginRename(group) },
                    onColor: { setColor($0, of: group) },
                    pin: groupPin(group, members: pages.cards(in: group.id)),
                    onUngroup: { ungroupFromInside(group) },
                    onClose: { closeFromInside(group) }
                )
                    .padding(.top, 8)
                    .padding(.horizontal, 20)
                    .opacity(reveal > 0.99 ? contentOpacity : 0)
                    .allowsHitTesting(reveal > 0.99)
                    .accessibilityHidden(reveal <= 0.99 || spacesDrawer?.isOpen == true)
                    .transition(.opacity)
            } else if let label = Self.testLabel, reveal > 0.99 {
                testLabelPill(label)
                    .padding(.top, 8)
                    .padding(.leading, 20)
                    // Clear of the gear, however long the label is.
                    .padding(.trailing, 20 + MiniBrowserChromeMetrics.overviewDockHeight + 12)
                    .opacity(contentOpacity)
            }
        }
        .onChange(of: pages.tabs.map(\.id)) { _, _ in
            // A page can go without passing through `close`: a popup that
            // closes itself, a page that expires. The deck must rest on a
            // card that still exists: the cards it shows, which leave out the
            // one the page on screen stands in for.
            if groupID != nil, shownGroup == nil {
                finishGroupFlight()
                showTopLevel()
            }
            let last = CGFloat(max(0, visibleTabs.count - 1))
            if focus > last { focus = last }
        }
        .onChange(of: storedSortOrder) { _, _ in resort() }
        .alert(
            Text("browser.pin_failed"),
            isPresented: Binding(get: { pinError != nil }, set: { if !$0 { pinError = nil } })
        ) {
            Button("common.done", role: .cancel) {}
        } message: {
            Text(pinError ?? "")
        }
        .alert(
            Text("group.rename"),
            isPresented: Binding(get: { renamedGroup != nil }, set: { if !$0 { renamedGroup = nil } }),
            presenting: renamedGroup
        ) { group in
            TextField("group.name", text: $newGroupName)
            Button("common.cancel", role: .cancel) {}
            Button("common.done") { pages.renameGroup(group.id, to: newGroupName) }
        }
        .sheet(item: $fillingGroup) { group in
            AddTabsSheet(
                group: group, store: pages, splitLayout: splitLayout, excludedCardID: excludedCardID
            ) { add($0, to: group) }
        }
        .sheet(item: $bookmarkTarget) { target in
            BrowserBookmarkSheet(draft: target.draft, model: target.model, scheme: scheme)
        }
        // A private page that locks takes its bookmark sheet along, as the
        // browser's own Save does.
        .onReceive(NotificationCenter.default.publisher(for: PrivateTabLock.didLock)) { _ in
            if let target = bookmarkTarget, PrivateTabLock.shared.isLocked(page: target.model.privateLockID) {
                bookmarkTarget = nil
            }
        }
    }

    /// How far the deck has stepped back for a new page: 1 at rest, a tenth
    /// smaller once it has faded.
    private var recedeScale: CGFloat {
        1 - 0.1 * CGFloat(1 - contentOpacity)
    }

    /// Everything the overview draws, deck or grid. One screen-filling view,
    /// so the gestures attached to it answer a touch anywhere on the screen.
    private func stack(_ deck: PageDeckGeometry) -> some View {
        ZStack {
            backdrop
                .ignoresSafeArea()

            if pages.tabs.isEmpty {
                emptyState
                    .padding(.bottom, bottomClearance)
                    .opacity(Double(reveal) * contentOpacity)
            } else {
                ZStack {
                    // Under a pinch that may lead to it the grid is there
                    // already, unseen: its cells say where the cards will go.
                    if layout == .grid || pinchPhase == .tracking {
                        let shown = layout == .grid && morph == nil && groupFlight == nil
                        ZStack {
                            grid(deck)
                                // Another level is another grid, with its own
                                // place to start from.
                                .id(shownGroup?.id ?? "")
                                .transition(.opacity)
                        }
                            // Around both levels' grids: while a group's cards
                            // fly, the one that goes is not seen either.
                            .opacity(shown ? 1 : 0)
                            .animation(nil, value: shown)
                            .allowsHitTesting(shown)
                            .accessibilityHidden(!shown)
                    }
                    // Under a swipe back it stays, unseen: its cards have the
                    // finger that moves the flight.
                    if layout == .appSwitcher, morph == nil, groupFlight == nil || dragAxis == .back {
                        cards(deck)
                            .opacity(groupFlight == nil ? 1 : 0)
                    }
                    if let groupFlight {
                        if let grid = groupFlight.grid {
                            flyingGridCards(groupFlight, grid: grid, screen: deck.screen)
                        } else {
                            flyingCards(groupFlight, deck: deck)
                        }
                    }
                    if let morph {
                        morphingCards(morph, deck: deck)
                    }
                }
                // Inside the zoom, so a cell's place reads the same however
                // far the fingers have taken it.
                .coordinateSpace(.named(Self.cardSpace))
                .scaleEffect(zoom, anchor: zoomAnchor)
                // A new page takes over: the deck steps back as it fades, the
                // way a page does behind the address sheet.
                .scaleEffect(recedeScale, anchor: .top)
                // Fading for a new page: the fog the deck lies on comes up
                // over it, so the cards go as one picture and never show
                // through each other. Only then: a compositing group around
                // the deck would cost every frame of a pull and cut the cards'
                // shadows and glass off from the fog under them.
                .overlay {
                    if contentOpacity < 1 {
                        NebelwaldBackground()
                            .ignoresSafeArea()
                            .opacity(1 - contentOpacity)
                            .allowsHitTesting(false)
                    }
                }

                if layout == .grid,
                   let id = expandingCardID,
                   let tab = visibleTabs.first(where: { $0.id == id }),
                   let cell = gridFrames.frames[id] {
                    GridCardFlight(
                        tab: tab.face,
                        store: pages,
                        cell: cell,
                        target: CGRect(
                            x: 0,
                            y: deck.topInset,
                            width: deck.screen.width,
                            height: deck.pageHeight
                        ),
                        expansion: expansion,
                        splitLayout: splitLayout
                    )
                    .transition(.identity)
                    .allowsHitTesting(false)
                }
            }
        }
    }

    // MARK: - Pinch

    private func pinchChanged(_ magnification: CGFloat, start: CGPoint, in deck: PageDeckGeometry) {
        guard !pinchSpent else { return }
        if pinchPhase != .tracking {
            guard beginPinch(at: start, in: deck) else {
                pinchSpent = true
                return
            }
        }
        // Read once: the snap itself changes it.
        let from = layout
        if !reduceMotion { zoom = TabLayoutPinch.zoom(from: from, magnification: magnification) }
        if TabLayoutPinch.snaps(from: from, magnification: magnification) { snapLayout(in: deck) }
    }

    /// Velocity nil: the system took the touches away.
    private func pinchEnded(_ magnification: CGFloat, velocity: CGFloat?, in deck: PageDeckGeometry) {
        defer { pinchSpent = false }
        guard pinchPhase == .tracking else { return }
        if let velocity,
           TabLayoutPinch.snapsOnRelease(from: layout, magnification: magnification, velocity: velocity) {
            snapLayout(in: deck)
            return
        }
        pinchPhase = .idle
        withAnimation(TabLayoutPinch.motion) { zoom = 1 }
        // The grid that waited unseen loaded its cells' pictures; the deck's
        // far cards have no use for them.
        if layout == .appSwitcher {
            for (index, tab) in visibleTabs.enumerated() {
                let offset = CGFloat(index) - focus
                if offset <= -pictureCardsBehind || offset >= pictureCardsAhead {
                    for page in tab.pages { pages.dropShot(of: page) }
                }
            }
        }
    }

    private func beginPinch(at start: CGPoint, in deck: PageDeckGeometry) -> Bool {
        guard pinchPhase == .idle, reveal > 0.99, expandingCardID == nil, hiddenCardID == nil,
              thrownGridCard == nil, groupFlight == nil, gridPan != .back, !visibleTabs.isEmpty,
              spacesDrawer.map({ !$0.isTracking && !$0.isOpen && $0.progress == 0 }) ?? true
        else { return false }
        pinchPhase = .tracking
        pinchStart = start
        // The deck shrinks on the spot. The grid grows out from between the
        // fingers, so the card under them stays under them.
        zoomAnchor = layout == .appSwitcher ? .center : UnitPoint(
            x: start.x / max(deck.screen.width, 1),
            y: start.y / max(deck.screen.height, 1)
        )
        // The first finger may have moved the deck or lifted a card already.
        dragAxis = nil
        dragStartFocus = nil
        restDeck()
        return true
    }

    /// The other layout takes over, fingers still down or just up. Every card
    /// goes from its place in the one to its place in the other while the
    /// zoom comes back to rest.
    private func snapLayout(in deck: PageDeckGeometry) {
        let target: TabLayout = layout == .grid ? .appSwitcher : .grid
        let cards = visibleTabs
        pinchSpent = true
        AppServices.haptics.mediumImpact()

        let slots = target == .grid ? scrollGridToFocus(width: deck.screen.width) : gridSlots(width: deck.screen.width)
        // The deck comes up on the card between the fingers.
        let picked = target == .appSwitcher ? PageGridGeometry.nearest(to: pinchStart, in: slots) : nil
        let rest = picked.map { CGFloat($0) } ?? focus.rounded()

        var cut = Transaction()
        cut.disablesAnimations = true
        withTransaction(cut) {
            focus = rest
            pinchPhase = .snapping
            storedLayout = target.rawValue
            if reduceMotion {
                zoom = 1
                pinchPhase = .idle
            } else {
                morph = TabLayoutMorph(
                    focus: rest,
                    slots: Dictionary(uniqueKeysWithValues: zip(cards.map(\.id), slots))
                )
                morphProgress = target == .grid ? 0 : 1
            }
        }
        guard !reduceMotion else { return }
        // The cards are on screen where they were first, and go from there.
        DispatchQueue.main.async {
            guard morph != nil else { return }
            withAnimation(TabLayoutPinch.motion, completionCriteria: .removed) {
                zoom = 1
                morphProgress = target == .grid ? 1 : 0
            } completion: {
                finishMorph()
            }
        }
        if target == .grid { followGridScroll(width: deck.screen.width) }
    }

    /// SwiftUI may still shift the grid by a few points while it builds the
    /// rows it was scrolled to. The flying cards' goals go along, whenever that
    /// is, so they land where the grid is and not where it was.
    private func followGridScroll(width: CGFloat) {
        Task { @MainActor in
            let unscrolled = unscrolledGridSlots(width: width)
            let ids = visibleTabs.map(\.id)
            var followed = gridScroll.offset
            while pinchPhase == .snapping, layout == .grid, let flight = morph {
                if let offset = gridScroll.offset, abs(offset - (followed ?? .infinity)) > 0.4 {
                    followed = offset
                    var cut = Transaction()
                    cut.disablesAnimations = true
                    withTransaction(cut) {
                        morph = TabLayoutMorph(
                            focus: flight.focus,
                            slots: Dictionary(uniqueKeysWithValues: zip(
                                ids, unscrolled.map { $0.offsetBy(dx: 0, dy: -offset) }
                            ))
                        )
                    }
                }
                try? await Task.sleep(for: .milliseconds(8))
            }
        }
    }

    /// Where the cards are in the grid on screen.
    private func gridSlots(width: CGFloat) -> [CGRect] {
        var known: [Int: CGRect] = [:]
        for (index, tab) in visibleTabs.enumerated() {
            if let frame = gridFrames.frames[tab.id], frame.width > 1 { known[index] = frame }
        }
        return PageGridGeometry(width: width, top: topInset + Self.gridTopPadding)
            .slots(count: visibleTabs.count, known: known, aspects: visibleTabs.map(gridAspect(of:)))
    }

    /// Scrolls the grid waiting under the app switcher to the card in focus,
    /// and says where that puts every card.
    @discardableResult
    private func scrollGridToFocus(width: CGFloat) -> [CGRect] {
        let unscrolled = unscrolledGridSlots(width: width)
        let inFocus = Int(focus.rounded())
        guard unscrolled.indices.contains(inFocus), let offset = gridScroll.center(unscrolled[inFocus])
        else { return gridSlots(width: width) }
        return unscrolled.map { $0.offsetBy(dx: 0, dy: -offset) }
    }

    /// Every card's place with the grid at its top. A cell's size follows
    /// from its tab, so this holds for rows that were never built, too.
    private func unscrolledGridSlots(width: CGFloat) -> [CGRect] {
        PageGridGeometry(width: width, top: topInset + Self.gridTopPadding)
            .slots(count: visibleTabs.count, known: [:], aspects: visibleTabs.map(gridAspect(of:)))
    }

    /// The layout itself takes over from the cards that flew into it.
    private func finishMorph() {
        guard pinchPhase != .idle || morph != nil else { return }
        var cut = Transaction()
        cut.disablesAnimations = true
        withTransaction(cut) {
            morph = nil
            zoom = 1
            pinchPhase = .idle
        }
    }

    private func morphingCards(_ morph: TabLayoutMorph, deck: PageDeckGeometry) -> some View {
        let cards = visibleTabs
        let screen = CGRect(origin: .zero, size: deck.screen).insetBy(dx: 0, dy: -deck.screen.height * 0.25)
        return ZStack {
            ForEach(Array(cards.enumerated()), id: \.element.id) { index, tab in
                let offset = CGFloat(index) - morph.focus
                if let slot = morph.slots[tab.id],
                   MorphingPageCard.showsInDeck(offset: offset) || slot.intersects(screen) {
                    MorphingPageCard(
                        tab: tab,
                        store: pages,
                        splitLayout: splitLayout,
                        deckFrame: deck.frame(index: CGFloat(index), focus: morph.focus),
                        slot: slot,
                        cardSize: deck.cardSize,
                        offset: offset,
                        isFrontCard: index == cards.count - 1,
                        progress: morphProgress
                    )
                    .zIndex(Double(index))
                    .task { for page in tab.shownPages where !Task.isCancelled { await pages.loadShot(of: page) } }
                }
            }
        }
        .opacity(Double(reveal))
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    // MARK: - Deck

    private func cards(_ deck: PageDeckGeometry) -> some View {
        ZStack {
            let cards = visibleTabs
            let lifted = liftedID.flatMap { id in cards.firstIndex { $0.id == id } }
            let closedFocus = lifted.map { focusAfterClosing($0, count: cards.count) } ?? focus
            ForEach(Array(cards.enumerated()), id: \.element.id) { index, tab in
                // Where the lifted card is going to leave a hole, the others
                // are already on their way into it. The card itself stays.
                let closing = lifted != nil && index != lifted
                let place = closing && index > lifted! ? CGFloat(index) - gap : CGFloat(index)
                let deckFocus = closing ? focus + (closedFocus - focus) * gap : focus
                let isHeld = tab.id == liftedID || tab.id == hiddenCardID || tab.id == expandingCardID
                // A stack, not a group: the card keeps its place, and the move it
                // is in, when it goes from one to the other.
                ZStack {
                    if isHeld || DeckWindow.draws(offset: place - deckFocus) {
                        OpenPageCard(
                            tab: tab,
                            store: pages,
                            isCurrent: tab.contains(pages.activeID),
                            isMarked: tab.id == selection.cardID,
                            hidesPicture: tab.id == hiddenCardID,
                            isFrontCard: index == cards.count - 1,
                            size: deck.cardSize,
                            offset: place - deckFocus,
                            reveal: reveal,
                            isExpanding: tab.id == expandingCardID,
                            expansion: tab.id == expandingCardID ? expansion : 0,
                            splitLayout: splitLayout,
                            keepsPictures: { groupFlight != nil },
                            onOpen: { openCard(tab, at: index) },
                            onClose: { closeByHand(tab) }
                        ) {
                            menu(for: tab)
                        }
                        .transition(.identity)
                    } else {
                        FarPageCard(
                            tab: tab,
                            store: pages,
                            isCurrent: tab.contains(pages.activeID),
                            size: deck.cardSize,
                            keepsPictures: { groupFlight != nil },
                            onOpen: { openCard(tab, at: index) },
                            onClose: { closeByHand(tab) }
                        )
                        .transition(.identity)
                    }
                }
                .modifier(DeckCardPlacement(
                    deck: deck,
                    index: place,
                    focus: deckFocus,
                    reveal: place > deckFocus ? min(reveal, aheadReveal) : reveal,
                    lift: tab.id == liftedID ? lift : 0,
                    expansion: tab.id == expandingCardID ? expansion : 0,
                    // A lifted card already counts as gone for the deck's end, so
                    // the others settle once instead of moving again when it goes.
                    count: max(1, deck.count - gap)
                ))
                // Further right is further on top, as with the running apps.
                .zIndex(Double(index))
            }
        }
        .allowsHitTesting(reveal > 0.99)
    }

    private func openCard(_ tab: OpenTab, at index: Int) {
        guard !touch.hadTwoFingers else { return }
        guard tab.group == nil else {
            openGroup(tab)
            return
        }
        // The deck parts around the card in the same move: the cards on top of
        // it run off, it never jumps in front of them.
        withAnimation(PageDeckGeometry.openMotion) { focus = CGFloat(index) }
        onOpen(tab)
    }

    // MARK: - Grid

    /// The tab grid: two columns of page cards, top to bottom, the way Safari
    /// lays its tabs out. The same cards as the deck — picture and name —
    /// and the same long-press menu, only arranged in a list instead.
    private func grid(_ deck: PageDeckGeometry) -> some View {
        let width = deck.screen.width
        return ScrollViewReader { proxy in
            ScrollView {
                LazyVGrid(
                    columns: [
                        GridItem(.flexible(), spacing: PageGridGeometry.columnSpacing, alignment: .top),
                        GridItem(.flexible(), spacing: PageGridGeometry.columnSpacing, alignment: .top)
                    ],
                    alignment: .center,
                    spacing: PageGridGeometry.rowSpacing
                ) {
                    ForEach(visibleTabs) { tab in
                        gridCard(tab, screenWidth: width)
                            .opacity(Double(reveal))
                            .id(tab.id)
                    }
                }
                .padding(.horizontal, PageGridGeometry.margin)
                // The gear floats in the top corner over this scroll view: the
                // first row starts under it, not behind it.
                .padding(.top, topInset + Self.gridTopPadding)
                // Room for the dock at the end of the scroll, with air under
                // the last row's title.
                .padding(.bottom, bottomClearance + Self.gridBottomPadding)
                .background {
                    // Scrolled before the snap already, so the cells the cards
                    // will land in are built and have their pictures.
                    GridScrollFinder(scroll: gridScroll) {
                        if pinchPhase == .tracking, layout == .appSwitcher { scrollGridToFocus(width: width) }
                        gridScroll.takeStart()
                    }
                }
            }
            .scrollIndicators(.hidden)
            // Only while the fingers zoom it.
            .scrollDisabled(layout == .grid && pinchPhase == .tracking)
            .onChange(of: width, initial: true) { gridScroll.width = $1 }
            .onChange(of: selection.cardID) { _, id in
                guard layout == .grid, groupFlight == nil, let id else { return }
                // A card well in view stays where it is.
                let room = (topInset + Self.gridTopPadding - 8)...(deck.screen.height - bottomClearance)
                if let frame = gridFrames.frames[id], frame.minY >= room.lowerBound, frame.maxY <= room.upperBound {
                    return
                }
                withAnimation(reduceMotion ? nil : .spring(duration: 0.3, bounce: 0)) {
                    proxy.scrollTo(id, anchor: .center)
                }
            }
            .allowsHitTesting(reveal > 0.99)
            // Like Safari's tab grid, it opens on the tab the reader came
            // from, even when that is not one of the first cells. Under a
            // pinch the grid is scrolled by `scrollGridToFocus` instead, and
            // for a group's flight by `GridScroll.takeStart`.
            .onAppear {
                guard pinchPhase != .tracking, groupFlight == nil,
                      let current = visibleTabs.first(where: { $0.id == leftGroupID })
                      ?? visibleTabs.first(where: { $0.contains(pages.activeID) }) else { return }
                proxy.scrollTo(current.id, anchor: .center)
            }
        }
    }

    private func gridAspect(of tab: OpenTab) -> CGFloat {
        PageGridGeometry.aspect(of: tab, splitLayout: splitLayout)
    }

    @ViewBuilder
    private func gridPicture(_ tab: OpenTab) -> some View {
        let isAway = tab.id == hiddenCardID || tab.id == expandingCardID
        if tab.group != nil {
            Color.clear
                .aspectRatio(gridAspect(of: tab), contentMode: .fit)
                .overlay { GridGroupPicture(tab: tab, store: pages, splitLayout: splitLayout, hidesFront: isAway) }
        } else {
            TabPicture(tab: tab, store: pages, splitLayout: splitLayout, corner: Self.gridCorner)
                .aspectRatio(gridAspect(of: tab), contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: Self.gridCorner, style: .continuous))
                .overlay {
                    RoundedRectangle(cornerRadius: Self.gridCorner, style: .continuous)
                        .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5)
                }
                .opacity(isAway ? 0 : 1)
        }
    }

    private func gridCard(_ tab: OpenTab, screenWidth: CGFloat) -> some View {
        let swipe = gridSwipeOffset(of: tab, screenWidth: screenWidth)
        let level = shownGroup?.id
        return VStack(alignment: .leading, spacing: PageGridGeometry.labelGap) {
            gridPicture(tab)
                .overlay {
                    MarkedCardRing(
                        isShown: tab.id == selection.cardID && tab.id != expandingCardID, corner: Self.gridCorner
                    )
                }
                // The page flies into this picture and grows back out of it, so
                // the browser has to know where it is; the page itself stands
                // in for it while it is on its way.
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(Self.cardSpace)) } action: {
                    gridFrames.frames[tab.id] = $0
                }

            GridPageLabel(tab: tab)
        }
        // The whole card opens its page: picture, title row and the gap
        // between them. Closing is a swipe, or the long-press menu.
        .contentShape(Rectangle())
        .modifier(StillCardMenu(menu: { menu(for: tab) }))
        .onTapGesture {
            guard !touch.hadTwoFingers else { return }
            openGridCard(tab)
        }
        // A swipe to either side throws the card away. It fades as it goes.
        .offset(x: swipe)
        .opacity(1 - Double(min(0.7, abs(swipe) / max(screenWidth, 1))))
        .dragBeforeIOS18(gridSwipeGesture(tab, screenWidth: screenWidth))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text(verbatim: tab.spokenTitle))
        .accessibilityValue(tab.staysOpen ? Text("kept.kept_open") : Text(verbatim: ""))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(.default) { openGridCard(tab) }
        .accessibilityAction(named: Text("kept.close_page")) { closeByHand(tab) }
        .accessibilityHidden(spacesDrawer?.isOpen == true)
        // Every page counts, not only those shown: one that joins at the back
        // has a picture to let go of.
        .task(id: tab.pages.map(\.id)) {
            for page in tab.shownPages where !Task.isCancelled { await pages.loadShot(of: page) }
            await pages.dropHiddenShots(of: tab)
        }
        .onAppear { gridFrames.cells.appeared(tab.id) }
        // A cell the scroll leaves behind lets go of its picture, the way the
        // deck's cards far from the focus do (see `pages.dropShot`): the store
        // keeps it only when the page is the active one, lives in a web view or
        // is not kept, and the file can give it back. A layout switch to the
        // deck takes every cell with it, and there the deck wants the pictures
        // its cards need: only a cell the grid itself leaves behind lets go.
        .onDisappear {
            guard gridFrames.cells.disappeared(tab.id) else { return }
            gridFrames.frames[tab.id] = nil
            // Under a flight both levels' cards still show; `dropGridShots`
            // tidies up after it.
            guard TabLayout.stored(in: AppServices.preferences) == .grid, groupFlight == nil else { return }
            // Gone into a group, out of one or to another level: the card that
            // shows the page from now on needs its picture.
            let cards = visibleTabs
            let scrolledAway = shownGroup?.id == level && cards.contains { $0.id == tab.id }
            let shown = scrolledAway ? [] : Set(cards.flatMap(\.shownPages).map(\.id))
            for page in tab.pages where !shown.contains(page.id) { pages.dropShot(of: page) }
        }
    }

    private func openGridCard(_ tab: OpenTab) {
        if tab.group != nil { openGroup(tab) } else { onOpen(tab) }
    }

    /// How far a grid card has been swiped, positive to the right.
    private func gridSwipeOffset(of tab: OpenTab, screenWidth: CGFloat) -> CGFloat {
        if let thrownGridCard, thrownGridCard.id == tab.id {
            return thrownGridCard.toLeft ? -screenWidth : screenWidth
        }
        if case let .card(id, x) = gridPan, id == tab.id { return x }
        guard let gridSwipe, gridSwipe.id == tab.id, !touch.hadTwoFingers else { return 0 }
        return gridSwipe.x
    }

    /// Either side closes the card: far enough, or flicked, and it flies off
    /// and the grid closes the gap; short of that it springs back. The spaces
    /// are pulled in from beside the cards (see `gridDrawerPullGesture`).
    private func gridSwipeGesture(_ tab: OpenTab, screenWidth: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 12, coordinateSpace: .named(Self.deckSpace))
            .updating($gridSwipe) { value, swipe, _ in
                if swipe == nil {
                    touch.swipeStartedOnCard = startsOnCard(tab, at: value.startLocation)
                    touch.swipeCell = gridFrames.frames[tab.id]
                    swipe = GridSwipe(
                        id: tab.id,
                        sideways: touch.swipeStartedOnCard
                            && !startsGroupBack(at: value.startLocation, translation: value.translation)
                            && abs(value.translation.width) > abs(value.translation.height) * 1.2
                    )
                }
                guard swipe?.sideways == true, spacesDrawer?.isTracking != true else { return }
                swipe?.x = value.translation.width
            }
            .onEnded { value in
                guard thrownGridCard == nil, spacesDrawer?.isTracking != true,
                      touch.swipeStartedOnCard, !touch.hadTwoFingers,
                      !startsGroupBack(at: value.startLocation, translation: value.translation)
                else { return }
                let width = value.translation.width
                guard abs(width) > abs(value.translation.height) * 1.2 else { return }
                throwGridCard(
                    tab, swiped: width, heading: value.predictedEndTranslation.width,
                    startX: value.startLocation.x, screenWidth: screenWidth
                )
            }
    }

    /// Closes a card let go of far enough out, or with enough speed. False if
    /// it stays.
    @discardableResult
    private func throwGridCard(
        _ tab: OpenTab, swiped: CGFloat, heading: CGFloat, startX: CGFloat, screenWidth: CGFloat
    ) -> Bool {
        let toLeft = swiped < 0
        let needed = touch.swipeCell.map {
            GridCardThrow.distance(cell: $0, startX: startX, toLeft: toLeft, screenWidth: screenWidth)
        } ?? screenWidth * 0.3
        // Only speed in the swipe's own direction: a card thrown back toward
        // its cell stays.
        let ahead = heading * (toLeft ? -1 : 1)
        let flicked = abs(swiped) > 30 && ahead > screenWidth * 0.6
        guard abs(swiped) > needed || flicked else { return false }
        AppServices.haptics.mediumImpact()
        withAnimation(.easeOut(duration: 0.2)) {
            thrownGridCard = ThrownGridCard(id: tab.id, toLeft: toLeft)
        }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(200))
            close(tab)
            thrownGridCard = nil
        }
        return true
    }

    /// iOS 18 on: one sideways swipe, decided once where it starts. On a card
    /// it is the card's, either way; beside the cards and to the left it pulls
    /// the spaces in.
    private func gridPanned(_ pan: GridSidewaysPan, screenWidth: CGFloat) {
        if pan.phase == .began {
            if groupFlight != nil {
                gridPan = nil
            } else if startsGroupBack(at: pan.start, translation: pan.translation) {
                gridPan = .back
            } else if let tab = visibleTabs.first(where: { tab in
                gridFrames.frames[tab.id].map { PageGridGeometry.isOnCard(pan.start, cells: CollectionOfOne($0)) } ?? false
            }) {
                touch.swipeCell = gridFrames.frames[tab.id]
                gridPan = thrownGridCard == nil && spacesDrawer?.isTracking != true ? .card(id: tab.id, x: 0) : nil
            } else {
                if pan.translation.width > 0 {
                    gridPan = canSwipeOutOfGroup ? .back : nil
                } else {
                    gridPan = spacesDrawer != nil ? .drawer : nil
                }
            }
            if gridPan == .back { beginGroupBack() }
        }
        let ends = pan.phase == .ended || pan.phase == .cancelled
        // A second finger makes it a pinch's: nothing is thrown or pulled far.
        let counts = pan.phase != .cancelled && !touch.hadTwoFingers
        switch gridPan {
        case let .card(id, _):
            if counts, !ends {
                gridPan = .card(id: id, x: pan.translation.width)
                return
            }
            if counts, let tab = visibleTabs.first(where: { $0.id == id }),
               throwGridCard(
                   tab,
                   swiped: pan.translation.width,
                   heading: pan.translation.width + pan.velocity * 0.25,
                   startX: pan.start.x,
                   screenWidth: screenWidth
               ) {
                gridPan = nil
                return
            }
            withAnimation(.spring(duration: 0.3, bounce: 0.15)) { gridPan = nil }
        case .drawer:
            guard let drawer = spacesDrawer else { return }
            if counts, !ends {
                let pull = -pan.translation.width
                if pull > 0 || drawer.isTracking { drawer.track(max(0, pull)) }
                return
            }
            gridPan = nil
            if drawer.isTracking { drawer.endTracking(velocity: counts ? -pan.velocity : 0) }
        case .back:
            if counts, !ends {
                followGroupBack(travel: pan.translation.width, width: screenWidth)
                return
            }
            gridPan = nil
            endGroupBack(
                closes: counts && TabGroupBackSwipe.closes(
                    travel: pan.translation.width, velocity: pan.velocity, width: screenWidth
                ),
                velocity: pan.velocity / max(screenWidth, 1)
            )
        case nil:
            break
        }
    }

    /// iOS 17: the swipe back is only read as the finger leaves.
    private func gridBackGesture(_ deck: PageDeckGeometry) -> some Gesture {
        DragGesture(minimumDistance: 12, coordinateSpace: .named(Self.deckSpace))
            .onChanged { value in
                guard touch.groupBack?.start != value.startLocation else { return }
                let besideCards = !PageGridGeometry.isOnCard(value.startLocation, cells: gridFrames.frames.values)
                    && value.translation.width > abs(value.translation.height)
                touch.groupBack = (
                    value.startLocation,
                    besideCards || startsGroupBack(at: value.startLocation, translation: value.translation)
                )
            }
            .onEnded { value in
                let leadsOut = touch.groupBack?.leadsOut == true
                touch.groupBack = nil
                guard leadsOut, !touch.hadTwoFingers, canSwipeOutOfGroup, spacesDrawer?.isTracking != true,
                      TabGroupBackSwipe.closes(
                          travel: value.translation.width, velocity: value.velocity.width, width: deck.screen.width
                      )
                else { return }
                closeGroup()
            }
    }

    /// Read before the swipe has moved the card: its frame goes with it.
    private func startsOnCard(_ tab: OpenTab, at point: CGPoint) -> Bool {
        guard let frame = gridFrames.frames[tab.id] else { return true }
        return PageGridGeometry.isOnCard(point, cells: CollectionOfOne(frame))
    }

    private static let deckSpace = "OpenPagesOverview.deck"
    /// The cards' own space, inside the pinch's zoom. At rest it is the same
    /// as `deckSpace`.
    private static let cardSpace = "OpenPagesOverview.cards"
    /// From the status bar to the grid's first row.
    private static let gridTopPadding: CGFloat = 68
    /// From the last row's names to the dock.
    private static let gridBottomPadding: CGFloat = 32
    /// A grid card's corner on screen.
    static let gridCorner: CGFloat = 16

    /// One finger, one decision: sideways moves the deck, up lifts the card
    /// under the finger. Both follow the finger exactly and hand its speed on.
    private func deckGesture(_ deck: PageDeckGeometry) -> some Gesture {
        DragGesture(minimumDistance: 8, coordinateSpace: .named(Self.deckSpace))
            .updating($deckDragging) { _, dragging, _ in
                dragging = true
            }
            .onChanged { value in
                // Two fingers have the cards.
                guard !touch.hadTwoFingers, pinchPhase == .idle,
                      groupFlight == nil || dragAxis == .back else { return }
                // Once the drawer moves, the swipe is the drawer's: a flick's
                // settle must not carry the deck on, and the pull's own first
                // points must not page the deck behind an already moving card.
                if let spacesDrawer, spacesDrawer.isTracking || spacesDrawer.progress > 0 {
                    if dragAxis == .sideways { dragAxis = .ignored }
                    return
                }
                if dragAxis == nil { chooseAxis(for: value, in: deck) }
                switch dragAxis {
                case .sideways:
                    let start = dragStartFocus ?? focus
                    let position = start - value.translation.width / span(deck)
                    let last = CGFloat(max(0, visibleTabs.count - 1))
                    // On the spaces drawer, past the last card the browser
                    // moves aside instead (see `drawerPullGesture`) and the
                    // deck holds. While the card moves, this space moves with
                    // it, so the drawer's own pull decides, not this one.
                    if let spacesDrawer, position > last {
                        focus = last
                        return
                    }
                    // Past a group's first card the same move goes on to close
                    // the group, as it goes on into the spaces past the last.
                    if position < 0, canSwipeOutOfGroup {
                        focus = 0
                        beginGroupBack(origin: start * span(deck))
                        followGroupBack(value, in: deck)
                        return
                    }
                    focus = rubberBanded(position)
                case .up:
                    let height = value.translation.height
                    // Up is one to one. Down gives a little and comes back.
                    lift = height < 0 ? height : 70 * (1 - exp(-height / 140))
                    gap = min(0.4, max(0, -lift) / max(deck.cardSize.height * 0.75, 1))
                case .back:
                    followGroupBack(value, in: deck)
                default:
                    break
                }
            }
            .onEnded { value in
                let axis = dragAxis
                dragAxis = nil
                dragStartFocus = nil
                if axis == .back {
                    endGroupBack(
                        closes: !touch.hadTwoFingers && TabGroupBackSwipe.closes(
                            travel: value.translation.width - groupBackOrigin,
                            velocity: value.velocity.width, width: deck.screen.width
                        ),
                        velocity: value.velocity.width / max(deck.screen.width, 1)
                    )
                    return
                }
                // The drawer settles the swipe it took over, from the card
                // the deck was stopped on.
                if let spacesDrawer, spacesDrawer.isTracking || spacesDrawer.progress > 0 { return }
                // Two fingers were down: nothing is paged far or thrown away.
                guard !touch.hadTwoFingers else {
                    if axis != nil { restDeck() }
                    return
                }
                switch axis {
                case .sideways:
                    settle(velocity: value.velocity.width, in: deck)
                case .up: releaseLift(value, in: deck)
                default: break
                }
            }
    }

    /// The system took the finger away (a second finger, a sheet): the deck
    /// goes back to rest. A drag that ended has already let go of its axis.
    private func deckDragCancelled() {
        guard let axis = dragAxis else { return }
        dragAxis = nil
        if axis == .back { return endGroupBack(closes: false, velocity: 0) }
        dragStartFocus = nil
        restDeck()
    }

    /// The nearest card in focus and none of them lifted.
    private func restDeck() {
        let last = CGFloat(max(0, visibleTabs.count - 1))
        withAnimation(.spring(duration: 0.3, bounce: 0)) {
            focus = min(last, max(0, focus.rounded()))
            lift = 0
            gap = 0
        } completion: {
            if lift == 0 { liftedID = nil }
        }
    }

    /// The deck and the spaces are one row: a swipe to the left that runs
    /// past the last card goes on to pull the browser aside, in the same
    /// move. Measured on the screen, since the deck's own space moves with
    /// the browser card and in it the finger would seem to stand still.
    private func drawerPullGesture(_ deck: PageDeckGeometry) -> some Gesture {
        DragGesture(minimumDistance: 8, coordinateSpace: .global)
            .updating($pullingDrawer) { _, pulling, _ in pulling = true }
            .onChanged { value in
                // The deck steps aside once the drawer is the one moving, but
                // its finger is still the drawer's pull.
                guard let drawer = spacesDrawer, let start = dragStartFocus,
                      dragAxis == .sideways || drawer.isTracking else { return }
                let last = CGFloat(max(0, visibleTabs.count - 1))
                // Points the finger has gone past the place where the deck
                // reached its last card.
                let pull = (start - last) * span(deck) - value.translation.width
                if pull > 0 || drawer.isTracking { drawer.track(max(0, pull)) }
            }
            .onEnded { value in
                guard let drawer = spacesDrawer, drawer.isTracking else { return }
                drawer.endTracking(velocity: -value.velocity.width)
            }
    }

    /// The grid's share of the deck's pull: a swipe to the left that starts
    /// beside the cards pulls the spaces drawer over the browser, the way a
    /// swipe past the deck's last card does. On a card it is the card's.
    /// `origin` is the overview's place on the screen, read at the start.
    private func gridDrawerPullGesture(origin: @escaping () -> CGPoint) -> some Gesture {
        DragGesture(minimumDistance: 8, coordinateSpace: .global)
            .updating($pullingDrawer) { _, pulling, _ in pulling = true }
            // The one decision is latched here, in the gesture's own state:
            // SwiftUI drops it when the finger lifts or the gesture is
            // cancelled, so the next pull starts from nothing.
            .updating($gridDragIsSideways) { value, sideways, _ in
                if sideways == nil {
                    sideways = startsDrawerPull(value, origin: origin())
                }
            }
            .onChanged { value in
                guard let drawer = spacesDrawer, !touch.hadTwoFingers else { return }
                // The latched answer, or the same rule on the travel so far if
                // this is the very first event and it has not landed yet.
                let sideways = gridDragIsSideways ?? startsDrawerPull(value, origin: origin())
                guard sideways || drawer.isTracking else { return }
                // The grid sits where the deck's last card is, so the pull is
                // the finger's travel alone.
                let pull = -value.translation.width
                if pull > 0 || drawer.isTracking { drawer.track(max(0, pull)) }
            }
            .onEnded { value in
                guard let drawer = spacesDrawer, drawer.isTracking else { return }
                drawer.endTracking(velocity: -value.velocity.width)
            }
    }

    /// Only a swipe that sets off to the left, beside the cards, pulls the
    /// drawer: in the margins, between the columns or in an empty cell.
    private func startsDrawerPull(_ value: DragGesture.Value, origin: CGPoint) -> Bool {
        let translation = value.translation
        guard translation.width < 0, abs(translation.width) > abs(translation.height) else { return false }
        let start = CGPoint(x: value.startLocation.x - origin.x, y: value.startLocation.y - origin.y)
        return !PageGridGeometry.isOnCard(start, cells: gridFrames.frames.values)
    }

    /// How far the finger travels to move the deck by one card.
    private func span(_ deck: PageDeckGeometry) -> CGFloat {
        max(deck.screen.width * 0.5, 1)
    }

    private func chooseAxis(for value: DragGesture.Value, in deck: PageDeckGeometry) {
        let width = abs(value.translation.width)
        let height = abs(value.translation.height)
        if startsGroupBack(at: value.startLocation, translation: value.translation) {
            beginGroupBack()
        } else if width > height {
            dragAxis = .sideways
            dragStartFocus = focus
        } else if let id = cardID(at: value.startLocation, in: deck) {
            dragAxis = .up
            liftedID = id
            lift = 0
        } else {
            dragAxis = .ignored
        }
    }

    /// The topmost card under the finger.
    private func cardID(at point: CGPoint, in deck: PageDeckGeometry) -> String? {
        let cards = visibleTabs
        for index in cards.indices.reversed()
        where deck.frame(index: CGFloat(index), focus: focus).contains(point) {
            return cards[index].id
        }
        return nil
    }

    private func rubberBanded(_ position: CGFloat) -> CGFloat {
        let last = CGFloat(max(0, visibleTabs.count - 1))
        if position < 0 { return position * 0.3 }
        if position > last { return last + (position - last) * 0.3 }
        return position
    }

    /// Ends a settle still on its way, on the card it was going to. While the
    /// drawer moves, the deck has to move as one piece with it; a spring that
    /// went on would read as the cards scrolling inside the moving card.
    private func stopDeckSettle() {
        let rest = focus.rounded()
        // The state already holds where the spring ends, so setting it again
        // changes nothing. A hair past it, with animations off, is a real
        // change: that update ends the spring at once, on its card. The exact
        // card goes back on the next turn, unseen.
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            focus = rest + 0.0001
        }
        DispatchQueue.main.async {
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                focus = rest
            }
        }
    }

    /// The deck coasts on at the finger's speed and comes to rest on a card.
    private func settle(velocity: CGFloat, in deck: PageDeckGeometry) {
        let last = CGFloat(max(0, visibleTabs.count - 1))
        let cardsPerSecond = -velocity / span(deck)
        let coasted = focus + cardsPerSecond * 0.18
        let reach = max(focus.rounded() - 4, min(focus.rounded() + 4, coasted.rounded()))
        let target = min(last, max(0, reach))
        let distance = target - focus
        let speed = distance == 0 ? 0 : min(12, max(-12, cardsPerSecond / distance))
        withAnimation(.interpolatingSpring(duration: 0.42, bounce: 0, initialVelocity: speed)) {
            focus = target
        }
    }

    /// Thrown or pulled far enough the card leaves over the top; otherwise it
    /// drops back into the deck.
    private func releaseLift(_ value: DragGesture.Value, in deck: PageDeckGeometry) {
        guard let id = liftedID, let tab = visibleTabs.first(where: { $0.id == id }) else {
            liftedID = nil
            lift = 0
            return
        }
        let thrown = value.velocity.height < -700
        guard lift < 0, thrown || lift < -deck.cardSize.height * 0.22 else {
            let speed = lift == 0 ? 0 : min(12, max(-12, -value.velocity.height / lift))
            withAnimation(.interpolatingSpring(duration: 0.46, bounce: 0.32, initialVelocity: speed)) {
                lift = 0
                gap = 0
            } completion: {
                if lift == 0 { liftedID = nil }
            }
            return
        }
        AppServices.haptics.mediumImpact()
        let destination = -deck.screen.height
        let distance = destination - lift
        let speed = distance == 0 ? 0 : min(8, max(0, value.velocity.height / distance))
        withAnimation(
            .interpolatingSpring(duration: 0.3, bounce: 0, initialVelocity: speed),
            completionCriteria: .logicallyComplete
        ) {
            lift = destination
            gap = 1
        } completion: {
            close(tab)
        }
    }

    // MARK: - Backdrop

    /// The app's own background, the one the overview always had. While a
    /// card grows into its page the page stays hidden behind it: only the
    /// status bar's strip, which is no part of a card, lets the page's own
    /// show through as the deck goes.
    private var backdrop: some View {
        // One fog, whole, behind both parts: the status bar's strip and the
        // deck are windows onto it, so the artwork never squeezes into a
        // strip and never restarts halfway down the screen.
        let holds = expandingCardID != nil
        // A page's card grows up to the strip, which takes the page's color
        // beneath it. A split's card runs on over it, so the fog stays there.
        let holdsStrip = visibleTabs.contains { $0.id == expandingCardID && $0.isSplit }
        return ZStack {
            NebelwaldBackground()
            // An open group's own fog comes and goes over the app's green.
            if let color = shownGroup?.color {
                NebelwaldBackground(tint: color.tint)
                    .id(color)
                    .transition(.opacity)
            }
        }
            .mask {
                VStack(spacing: 0) {
                    Color.black
                        .frame(height: topInset)
                        .opacity(holdsStrip ? 1 : Double(reveal))
                    Color.black
                        .opacity(holds ? 1 : Double(reveal))
                }
            }
        // Nothing reaches the browser underneath.
        .contentShape(Rectangle())
        .onTapGesture {}
        .task(id: pages.activeID ?? pages.pages.first?.id) {
            if let page = pages.active ?? pages.pages.first { await pages.loadShot(of: page) }
        }
    }

    // MARK: - Settings

    /// The dock's own round glass control, in the deck's top corner. It is the
    /// only way into Settings from the browser now that the spaces carry no
    /// action bar.
    private func settingsButton(_ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: "gearshape")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(Palette.ink(scheme))
                .frame(
                    width: MiniBrowserChromeMetrics.overviewDockHeight,
                    height: MiniBrowserChromeMetrics.overviewDockHeight
                )
                .contentShape(Capsule())
                .floatingGlassCapsule()
        }
        .buttonStyle(PressedButtonStyle())
        .accessibilityLabel(Text("Settings"))
        .accessibilityHidden(spacesDrawer?.isOpen == true)
    }

    // MARK: - Test label

    /// The feature this build is for, from `test-label.xcconfig`. Archives
    /// never carry one, so store builds show nothing.
    static let testLabel: String? = {
        #if DEBUG
        if StoreScreenshots.scene != nil { return nil }
        #endif
        return testLabel(from: Bundle.main.object(forInfoDictionaryKey: "TestLabel"))
    }()

    /// Without a label an archive has an empty one.
    static func testLabel(from value: Any?) -> String? {
        guard let label = value as? String, !label.isEmpty else { return nil }
        return label
    }

    /// Across from the gear and centred on it.
    @ViewBuilder
    private func testLabelPill(_ label: String) -> some View {
        #if TARA_TEST
        TaraTestBuildMenu(label: label)
            .frame(height: MiniBrowserChromeMetrics.overviewDockHeight)
        #else
        Text(verbatim: label)
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(Palette.ink(scheme))
            .lineLimit(1)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .floatingGlassCapsule()
            .frame(height: MiniBrowserChromeMetrics.overviewDockHeight)
            .allowsHitTesting(false)
        #endif
    }

    // MARK: - Empty

    private var emptyState: some View {
        EmptyStateText("kept.empty_message", scheme: scheme)
            .padding(.horizontal, 8)
    }

    // MARK: - Menu

    private func menu(for tab: OpenTab) -> UIMenu {
        tab.group.map { groupMenu(for: tab, group: $0) } ?? tabMenu(for: tab)
    }

    /// What fills or names the group sits side by side on top, as in a tab's
    /// menu; the rest is a list below.
    private func groupMenu(for tab: OpenTab, group: OpenTabGroup) -> UIMenu {
        let addTabs = UIAction(
            title: String(localized: "group.add_tabs_title"),
            image: UIImage(systemName: "plus")
        ) { _ in fillingGroup = group }
        let rename = UIAction(
            title: String(localized: "group.rename_short"),
            image: UIImage(systemName: "pencil")
        ) { _ in beginRename(group) }
        let ungroupAll = UIAction(
            title: String(localized: "group.ungroup"),
            image: UIImage(systemName: "rectangle.stack.badge.minus")
        ) { _ in ungroup(tab) }
        let close = UIAction(
            title: String(localized: "group.close"),
            image: UIImage(systemName: "xmark"),
            attributes: .destructive
        ) { _ in closeByHand(tab) }
        // No folders: the group becomes one itself.
        let pin = groupPin(group, members: tab.members).map { pin in
            pinMenu(as: pin.kind, folders: { _ in [] }, pin.action)
        }
        let topRow = UIMenu(options: .displayInline, children: [addTabs, rename])
        topRow.preferredElementSize = .medium
        let list = [[pin, colorMenu(for: group), ungroupAll].compactMap { $0 }, [close]].map { UIMenu(options: .displayInline, children: $0) }
        return UIMenu(children: [topRow] + list)
    }

    /// Nil without a space to save to, or without a tab that can go there.
    private func groupPin(_ group: OpenTabGroup, members: [OpenTab]) -> TabGroupPin? {
        guard !spaces.isEmpty, let save = TabsToSave(group: group, members: members) else { return nil }
        let takesNormal = DesktopSync.browser.savesNormalGroups
        return TabGroupPin(kind: takesNormal ? saveKind : .pinned, spaces: spaces) { destination in
            pin(
                save, of: members.flatMap(\.pages), to: destination,
                kind: takesNormal ? saveKind(in: destination.spaceId) : .pinned
            )
        }
    }

    private func colorMenu(for group: OpenTabGroup) -> UIMenu {
        let none = UIAction(
            title: String(localized: "group.color.none"), image: UIImage(systemName: "circle.slash"),
            state: group.color == nil ? .on : .off
        ) { _ in setColor(nil, of: group) }
        let colors = TabGroupColor.allCases.map { color in
            UIAction(title: color.title, image: color.dot, state: group.color == color ? .on : .off) { _ in
                setColor(color, of: group)
            }
        }
        return UIMenu(
            title: String(localized: "group.color"), image: UIImage(systemName: "paintpalette"),
            options: .singleSelection, children: [none] + colors
        )
    }

    private func setColor(_ color: TabGroupColor?, of group: OpenTabGroup) {
        AppServices.haptics.selectionChanged()
        withAnimation(.easeOut(duration: 0.2)) { pages.setGroupColor(group.id, to: color) }
    }

    /// The one entry a tab has for groups: into one, or out of its own.
    private func groupEntry(for tab: OpenTab) -> UIMenuElement {
        guard tab.groupID == nil else {
            return UIAction(
                title: String(localized: "group.remove"),
                image: UIImage(systemName: "rectangle.stack.badge.minus")
            ) { _ in removeFromGroup(tab) }
        }
        let new = UIAction(
            title: String(localized: "group.new"),
            image: UIImage(systemName: "plus")
        ) { _ in addToNewGroup(tab) }
        let existing = visibleTabs.reversed().compactMap { card in
            card.group.map { group in
                UIAction(title: group.name) { _ in add(tab, to: card) }
            }
        }
        return UIMenu(
            title: String(localized: "group.add_to"),
            image: UIImage(systemName: "rectangle.stack.badge.plus"),
            children: [new] + (existing.isEmpty ? [] : [UIMenu(options: .displayInline, children: existing)])
        )
    }

    /// Long press. What saves or shares the page sits side by side on top, the
    /// rest is a list below. Pin offers each space and, for a pin, its folders:
    /// the choice the browser's Pin offers.
    private func tabMenu(for tab: OpenTab) -> UIMenu {
        let page = tab.primary
        // A locked private card gives nothing away, its address included, and
        // keeps its page under the cover: no share and no sheet for it.
        let isLocked = PrivateTabLock.shared.isLocked(page: page.model.privateLockID)
        var top: [UIMenuElement] = []
        var rows: [UIMenuElement] = []

        // A split is pinned as one. The rest acts on one page, so its menu goes
        // without them.
        if !spaces.isEmpty, let save = TabsToSave(split: tab) {
            top.append(pinMenu(as: saveKind, folders: foldersToPinInto) {
                pin(save, of: tab.pages, to: $0, kind: saveKind(in: $0.spaceId))
            })
        }
        if !tab.isSplit, let url = page.url {
            if !spaces.isEmpty {
                top.append(pinMenu(as: saveKind, folders: foldersToPinInto) { pin(page, url: url, to: $0) })
            }
            if page.model.canBookmarkPage, !BookmarksSaving.effectiveSources().isEmpty, !isLocked {
                top.append(UIAction(
                    title: String(localized: "bookmark.short"),
                    image: UIImage(systemName: "bookmark")
                ) { _ in beginBookmark(page) })
            }
            if !isLocked {
                top.append(UIAction(
                    title: String(localized: "browser.share"),
                    image: UIImage(systemName: "square.and.arrow.up")
                ) { _ in page.model.presentShare(link: url) })
            }
            if let onSendToDevice,
               SendToDeviceMenu.isVisible(signedIn: canSendToDevice, isPrivate: page.model.isPrivate, url: url) {
                rows.append(UIAction(
                    title: String(localized: "send_tab.title"),
                    image: UIImage(systemName: "laptopcomputer.and.iphone")
                ) { _ in onSendToDevice(url, page.model.pageTitle) })
            }
        }

        rows.append(groupEntry(for: tab))
        if pages.offersKeepOpen(for: tab) {
            let staysOpen = tab.staysOpen
            rows.append(UIAction(
                title: String(localized: "kept.keep_open"),
                image: UIImage(named: "anchor"),
                state: staysOpen ? .on : .off
            ) { _ in
                AppServices.haptics.selectionChanged()
                withAnimation(.easeOut(duration: 0.2)) { pages.setStaysOpen(!staysOpen, tab: tab) }
            })
        }

        let close = UIAction(
            title: String(localized: "kept.close_page"),
            image: UIImage(systemName: "xmark"),
            attributes: .destructive
        ) { _ in closeByHand(tab) }

        let topRow = UIMenu(options: .displayInline, children: top)
        topRow.preferredElementSize = .medium
        let list = [rows, [close]].map { UIMenu(options: .displayInline, children: $0) }
        return UIMenu(children: ([topRow] + list).filter { !$0.children.isEmpty })
    }

    /// Normal tabs are never placed in a folder.
    private func foldersToPinInto(in space: ZenSpace) -> [PinDestinationModel.FolderEntry] {
        saveKind(in: space.id) == .pinned ? PinDestinationModel.folderEntries(in: space) : []
    }

    private func pinMenu(
        as kind: SaveKind,
        folders foldersOf: (ZenSpace) -> [PinDestinationModel.FolderEntry],
        _ pin: @escaping (PinDestination) -> Void
    ) -> UIMenu {
        func row(_ title: String, _ destination: PinDestination) -> UIAction {
            UIAction(title: title) { _ in pin(destination) }
        }
        return UIMenu(
            title: kind.pinTitle,
            image: UIImage(systemName: "pin"),
            children: spaces.map { space in
                let whole = row(space.name, PinDestination(spaceId: space.id))
                let folders = foldersOf(space)
                guard !folders.isEmpty else { return whole }
                return UIMenu(title: space.name, children: [whole] + folders.map { folder in
                    row(
                        String(repeating: "   ", count: folder.depth) + folder.name,
                        PinDestination(spaceId: space.id, folderId: folder.folderId)
                    )
                })
            }
        )
    }

    // MARK: - Actions

    /// Closed with a tap: the same knock a card thrown away gives.
    private func closeByHand(_ tab: OpenTab) {
        AppServices.haptics.mediumImpact()
        close(tab)
    }

    /// The cards close the gap: the next one slides in from the right, the
    /// last one hands the focus to the card before it.
    private func close(_ tab: OpenTab) {
        let cards = visibleTabs
        guard let index = cards.firstIndex(where: { $0.id == tab.id }) else { return }
        let target = focusAfterClosing(index, count: cards.count)
        withAnimation(.spring(duration: 0.34, bounce: 0)) {
            _ = pages.closeTab(tab.id)
            // The group's last tab takes the group with it.
            if groupID != nil, shownGroup == nil { showTopLevel() } else { focus = target }
            if liftedID == tab.id {
                liftedID = nil
                lift = 0
                gap = 0
            }
        }
    }

    // MARK: - Hardware keyboard

    private func keyboardAsked(_ request: TabSwitcherSelection.Request) {
        guard reveal > 0.99, groupFlight == nil, pinchPhase == .idle, expandingCardID == nil else { return }
        let cards = visibleTabs
        let marked = cards.firstIndex { $0.id == selection.cardID }
        switch request {
        case .key(.open):
            guard let marked else { return }
            let card = cards[marked]
            selection.cardID = nil
            if layout == .grid { openGridCard(card) } else { openCard(card, at: marked) }
            // Inside the group the keys go on from its tab used last.
            if card.group != nil { mark(at: restingCard, in: visibleTabs) }
        case .key(let key):
            // The first arrow only shows where the keys are.
            mark(at: marked.map {
                key.next(from: $0, count: cards.count, columns: layout == .grid ? 2 : nil)
            } ?? restingCard, in: cards)
        case .close:
            guard let marked else { return }
            closeByHand(cards[marked])
            let left = visibleTabs
            // The card that moves into the gap, or the one before the last.
            mark(at: min(marked, left.count - 1), in: left)
        case .leaveGroup:
            let group = shownGroup?.id
            let hadMark = selection.cardID != nil
            closeGroup()
            selection.cardID = hadMark ? group : nil
        }
    }

    /// The card of the tab on screen, or the newest one.
    private var restingCard: Int {
        visibleTabs.firstIndex { $0.contains(pages.activeID) } ?? visibleTabs.count - 1
    }

    private func mark(at index: Int, in cards: [OpenTab]) {
        guard cards.indices.contains(index) else {
            selection.cardID = nil
            return
        }
        selection.cardID = cards[index].id
        guard layout == .appSwitcher, focus != CGFloat(index), groupFlight == nil else { return }
        withAnimation(.interpolatingSpring(duration: reduceMotion ? 0 : 0.34, bounce: 0)) { focus = CGFloat(index) }
    }

    // MARK: - Groups

    /// The group's tabs leave its card and take their places as a deck of
    /// their own.
    private func openGroup(_ card: OpenTab) {
        guard groupFlight == nil, pinchPhase == .idle, let group = card.group else { return }
        let inner = pages.cards(in: group.id)
        let rest = CGFloat(inner.firstIndex { $0.contains(pages.activeID) } ?? max(0, inner.count - 1))
        changeLevel(
            to: group.id, order: inner.map(\.id), focus: rest,
            flight: TabGroupFlight(
                groupID: group.id, outer: visibleTabs, outerFocus: focus, inner: inner, innerFocus: rest,
                grid: openingGrid(inner: inner, rest: Int(rest))
            )
        )
    }

    /// Back to the deck the group is a card in, on that card. After a swipe
    /// the cards go on from where the finger left them, at its speed.
    private func closeGroup(from progress: CGFloat = 1, speed: CGFloat = 0) {
        guard pinchPhase == .idle else { return }
        // Still on the way in: the same cards turn round where they are.
        if progress == 1, var turning = groupFlight, turning.groupID == shownGroup?.id {
            turning.id = UUID()
            changeLevel(
                to: nil, order: turning.outer.map(\.id), focus: turning.outerFocus, flight: turning, from: nil
            )
            return
        }
        guard let flight = closingFlight() else { return }
        finishGroupFlight()
        changeLevel(
            to: nil, order: flight.outer.map(\.id), focus: flight.outerFocus, flight: flight,
            from: progress, speed: speed
        )
    }

    private func closingFlight() -> TabGroupFlight? {
        guard let group = shownGroup else { return nil }
        let outer = pages.cards().filter { $0.id != excludedCardID }
        let place = CGFloat(outer.firstIndex { $0.id == group.id } ?? max(0, outer.count - 1))
        return TabGroupFlight(
            groupID: group.id, outer: outer, outerFocus: place, inner: visibleTabs, innerFocus: focus,
            grid: closingGrid(outer: outer, rest: Int(place))
        )
    }

    /// From the grid as it is scrolled now into the group's, which comes up on
    /// the tab in use or the newest.
    private func openingGrid(inner: [OpenTab], rest: Int) -> TabGroupFlight.Grid? {
        guard let outer = gridLevelOnScreen() else { return nil }
        gridScroll.outerOffset = outer.offset
        return gridLevel(of: inner, showing: rest).map { TabGroupFlight.Grid(outer: outer, inner: $0) }
    }

    /// Back to the grid outside, scrolled the way it was left.
    private func closingGrid(outer: [OpenTab], rest: Int) -> TabGroupFlight.Grid? {
        guard let inner = gridLevelOnScreen() else { return nil }
        return gridLevel(of: outer, showing: rest, near: gridScroll.outerOffset)
            .map { TabGroupFlight.Grid(outer: $0, inner: inner) }
    }

    private func gridLevelOnScreen() -> TabGroupFlight.Grid.Level? {
        guard layout == .grid, gridScroll.width > 1, let offset = gridScroll.offset else { return nil }
        // The cells as measured, taken back to where they are unscrolled.
        let slots = gridSlots(width: gridScroll.width).map { $0.offsetBy(dx: 0, dy: offset) }
        return TabGroupFlight.Grid.Level(unscrolled: slots, offset: offset)
    }

    /// A grid that is not there yet, scrolled to one of its cards: where it
    /// was before if that shows the card, else with the card in the middle.
    private func gridLevel(
        of tabs: [OpenTab], showing index: Int, near known: CGFloat? = nil
    ) -> TabGroupFlight.Grid.Level? {
        guard let height = gridScroll.visibleHeight, height > 0 else { return nil }
        let slots = PageGridGeometry(width: gridScroll.width, top: topInset + Self.gridTopPadding)
            .slots(count: tabs.count, known: [:], aspects: tabs.map(gridAspect(of:)))
        guard slots.indices.contains(index) else { return nil }
        let end = (slots.map(\.maxY).max() ?? 0) + PageGridGeometry.labelGap + PageGridGeometry.labelHeight
            + bottomClearance + Self.gridBottomPadding
        let range = 0...max(0, end - height)
        if let known {
            let offset = min(range.upperBound, max(0, known))
            let slot = slots[index].offsetBy(dx: 0, dy: -offset)
            if slot.minY >= topInset, slot.maxY <= height - bottomClearance {
                return TabGroupFlight.Grid.Level(unscrolled: slots, offset: offset)
            }
        }
        return TabGroupFlight.Grid.Level(
            unscrolled: slots, offset: PageGridGeometry.offset(centering: slots[index], in: range, viewHeight: height)
        )
    }

    private var canSwipeOutOfGroup: Bool {
        shownGroup != nil && reveal > 0.99 && expandingCardID == nil
    }

    private func startsGroupBack(at start: CGPoint, translation: CGSize) -> Bool {
        canSwipeOutOfGroup && TabGroupBackSwipe.starts(at: start.x, translation: translation)
    }

    /// The group's cards are on their way back into its card, held by the
    /// finger. The level itself changes only once it lets go.
    private func beginGroupBack(origin: CGFloat = 0) {
        restDeckAtOnce()
        groupBackOrigin = origin
        // The grid has a finger of its own (see `gridPanned`).
        if layout == .appSwitcher { dragAxis = .back }
        // With reduced motion nothing follows; letting go decides.
        guard !reduceMotion, let flight = closingFlight() else { return }
        var cut = Transaction()
        cut.disablesAnimations = true
        withTransaction(cut) {
            groupFlight = flight
            groupProgress = 1
        }
    }

    private func followGroupBack(_ value: DragGesture.Value, in deck: PageDeckGeometry) {
        followGroupBack(travel: value.translation.width - groupBackOrigin, width: deck.screen.width)
    }

    private func followGroupBack(travel: CGFloat, width: CGFloat) {
        guard groupFlight != nil else { return }
        groupProgress = TabGroupBackSwipe.openShare(travel: travel, width: width)
    }

    private func endGroupBack(closes: Bool, velocity: CGFloat) {
        // The group can have gone under the finger.
        guard shownGroup != nil else { return finishGroupFlight() }
        if closes, pinchPhase == .idle {
            let progress = groupFlight == nil ? 1 : groupProgress
            closeGroup(from: progress, speed: min(12, max(0, velocity / max(progress, 0.01))))
            return
        }
        guard groupFlight != nil else { return }
        withAnimation(TabGroupFlight.closing, completionCriteria: .logicallyComplete) {
            groupProgress = 1
        } completion: {
            if groupProgress == 1, dragAxis != .back, gridPan != .back { finishGroupFlight() }
        }
    }

    private func changeLevel(
        to id: String?, order cards: [String], focus rest: CGFloat, flight: TabGroupFlight,
        from start: CGFloat? = 1, speed: CGFloat = 0
    ) {
        restDeckAtOnce()
        leftGroupID = id == nil ? flight.groupID : nil
        guard layout == .appSwitcher || flight.grid != nil, !reduceMotion else {
            withAnimation(.easeInOut(duration: 0.22)) {
                groupID = id
                order = cards
                focus = rest
            }
            return
        }
        let opens = id != nil
        var cut = Transaction()
        cut.disablesAnimations = true
        withTransaction(cut) {
            groupFlight = flight
            // Nil goes on from where the cards are.
            if let start { groupProgress = opens ? 0 : start }
            order = cards
            focus = rest
        }
        if let grid = flight.grid {
            gridScroll.start = opens ? grid.inner.offset : grid.outer.offset
            followGridStart(of: flight.id, opens: opens)
        }
        withAnimation(.easeOut(duration: 0.2)) { groupID = id }
        // The cards are on screen where they were first, and go from there.
        DispatchQueue.main.async {
            guard groupFlight != nil else { return }
            withAnimation(
                opens ? TabGroupFlight.opening : TabGroupFlight.closing(speed: speed),
                completionCriteria: .logicallyComplete
            ) {
                groupProgress = opens ? 1 : 0
            } completion: {
                // Not a later flight's: that one ends somewhere else.
                if groupProgress == (opens ? 1 : 0) { finishGroupFlight() }
            }
        }
    }

    /// The deck itself takes over from the cards that flew into it.
    private func finishGroupFlight() {
        guard groupFlight != nil else { return }
        var cut = Transaction()
        cut.disablesAnimations = true
        if groupFlight?.grid != nil { dropGridShots() }
        withTransaction(cut) { groupFlight = nil }
    }

    /// The new grid can come to rest a few points off its start while it
    /// builds its rows. The flying cards' goals go along, as in a pinch (see
    /// `followGridScroll`).
    private func followGridStart(of id: UUID, opens: Bool) {
        Task { @MainActor in
            while let grid = groupFlight?.grid, groupFlight?.id == id {
                if gridScroll.start == nil, let offset = gridScroll.offset,
                   abs(offset - (opens ? grid.inner.offset : grid.outer.offset)) > 0.4 {
                    var cut = Transaction()
                    cut.disablesAnimations = true
                    withTransaction(cut) {
                        if opens { groupFlight?.grid?.inner.offset = offset } else { groupFlight?.grid?.outer.offset = offset }
                    }
                }
                try? await Task.sleep(for: .milliseconds(8))
            }
        }
    }

    /// After a flight both levels' cards had their pictures. Only those of the
    /// cells that are there keep them, once no other flight needs them.
    private func dropGridShots() {
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(400))
            guard groupFlight == nil, morph == nil, layout == .grid else { return }
            let cells = gridFrames.cells
            let shown = Set(visibleTabs.filter { cells.isMounted($0.id) }.flatMap(\.shownPages).map(\.id))
            for page in pages.cards().flatMap(\.pages) where !shown.contains(page.id) { pages.dropShot(of: page) }
        }
    }

    /// A card half lifted has no place in the other level.
    private func restDeckAtOnce() {
        dragAxis = nil
        dragStartFocus = nil
        liftedID = nil
        lift = 0
        gap = 0
    }

    private func showTopLevel() {
        groupID = nil
        order = pages.cards().map(\.id).filter { $0 != excludedCardID }
        focus = CGFloat(max(0, visibleTabs.count - 1))
    }

    /// The group's cards between its hand and their cells, over the grid's
    /// other cards on their way aside.
    private func flyingGridCards(
        _ flight: TabGroupFlight, grid: TabGroupFlight.Grid, screen: CGSize
    ) -> some View {
        let near = CGRect(origin: .zero, size: screen).insetBy(dx: 0, dy: -screen.height * 0.25)
        let home = min(Int(flight.place), grid.outer.unscrolled.count - 1)
        let place = home >= 0 ? grid.outer.slot(home) : .zero
        let card = flight.outer.first { $0.id == flight.groupID }
        return ZStack {
            ForEach(Array(flight.outer.enumerated()), id: \.element.id) { index, tab in
                if tab.id != flight.groupID, index < grid.outer.unscrolled.count,
                   case let slot = grid.outer.slot(index), slot.intersects(near) {
                    TabGroupGridNeighbour(
                        tab: tab, store: pages, splitLayout: splitLayout, place: place, slot: slot,
                        progress: groupProgress
                    )
                    .task { for page in tab.shownPages where !Task.isCancelled { await pages.loadShot(of: page) } }
                }
            }
            if let card {
                Color.clear
                    .frame(width: place.width, height: place.height)
                    .gridLabel(card, width: place.width, opacity: 1 - 2 * groupProgress)
                    .position(x: place.midX, y: place.midY)
            }
            ForEach(Array(flight.inner.enumerated()), id: \.element.id) { index, tab in
                // Under the hand's last card and off the group's grid alike: never seen.
                if index < grid.inner.unscrolled.count, case let slot = grid.inner.slot(index),
                   index >= flight.inner.count - TabGroupHand.shown || slot.intersects(near) {
                    TabGroupGridCard(
                        tab: tab, store: pages, splitLayout: splitLayout, place: place,
                        count: flight.inner.count, behind: flight.behind(index), color: card?.group?.color,
                        rest: slot, progress: groupProgress
                    )
                    .zIndex(Double(index + 1))
                    .task { for page in tab.shownPages where !Task.isCancelled { await pages.loadShot(of: page) } }
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func flyingCards(_ flight: TabGroupFlight, deck: PageDeckGeometry) -> some View {
        let outerDeck = PageDeckGeometry(
            screen: deck.screen, count: CGFloat(flight.outer.count), topInset: deck.topInset
        )
        let innerDeck = PageDeckGeometry(
            screen: deck.screen, count: CGFloat(flight.inner.count), topInset: deck.topInset
        )
        let place = flight.place
        let cell = outerDeck.frame(index: place, focus: flight.outerFocus)
        let color = flight.outer.first { $0.id == flight.groupID }?.group?.color
        let hand = TabGroupHand(
            size: deck.cardSize, corner: PageDeckGeometry.cornerRadius, count: flight.inner.count
        )
        let handOffset = place - flight.outerFocus
        return ZStack {
            ForEach(Array(flight.outer.enumerated()), id: \.element.id) { index, tab in
                if tab.id != flight.groupID {
                    flyingCard(
                        tab, size: deck.cardSize, offset: CGFloat(index) - flight.outerFocus,
                        isFrontCard: index == flight.outer.count - 1, reveal: 1
                    )
                    .modifier(DeckCardPlacement(
                        deck: outerDeck, index: CGFloat(index), focus: flight.outerFocus,
                        reveal: 1 - groupProgress, lift: 0, expansion: 0, count: outerDeck.count, opening: place
                    ))
                    .opacity(1 - Double(groupProgress))
                    // Those that lie on the group's card go on lying on it.
                    .zIndex(CGFloat(index) < place ? Double(index) : Double(index + flight.inner.count))
                }
            }
            ForEach(Array(flight.inner.enumerated()), id: \.element.id) { index, tab in
                let behind = flight.behind(index)
                let rest = CGFloat(index) - flight.innerFocus
                let start = handOffset - CGFloat(behind) * TabGroupHand.depth
                flyingCard(
                    tab, size: deck.cardSize, offset: start + (rest - start) * groupProgress,
                    isFrontCard: index == flight.inner.count - 1, reveal: 2 * groupProgress - 1,
                    pose: HandPose(
                        width: hand.width + (hand.size.width - hand.width) * groupProgress,
                        color: color, ring: 1 - Double(groupProgress)
                    )
                )
                .modifier(TabGroupFlightPlacement(
                    place: cell, hand: hand, behind: behind,
                    rest: innerDeck.frame(index: CGFloat(index), focus: flight.innerFocus),
                    progress: groupProgress
                ))
                .zIndex(Double(place) + Double(index))
            }
            // The names change places: the group's goes in the first half of
            // the way in, its tabs' come in the second.
            if let card = flight.outer.first(where: { $0.id == flight.groupID }) {
                Color.clear
                    .frame(width: deck.cardSize.width, height: deck.cardSize.height)
                    .overlay(alignment: .topLeading) {
                        OpenPageHeader(
                            tab: card, cardWidth: deck.cardSize.width,
                            isFrontCard: flight.outer.last?.id == card.id, offset: handOffset,
                            reveal: 1 - 2 * groupProgress
                        )
                    }
                    .scaleEffect(cell.width / max(deck.cardSize.width, 1))
                    .position(x: cell.midX, y: cell.midY)
                    .zIndex(Double(flight.outer.count + flight.inner.count))
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func flyingCard(
        _ tab: OpenTab, size: CGSize, offset: CGFloat, isFrontCard: Bool, reveal: CGFloat,
        pose: HandPose? = nil
    ) -> some View {
        OpenPageCard(
            tab: tab, store: pages, isCurrent: false, hidesPicture: false, isFrontCard: isFrontCard,
            size: size, offset: offset, reveal: reveal, isExpanding: false, expansion: 0,
            splitLayout: splitLayout, pose: pose, onOpen: {}, onClose: {}
        ) { UIMenu() }
    }

    /// The card stays where it is and is a group's from now on.
    private func addToNewGroup(_ tab: OpenTab) {
        AppServices.haptics.selectionChanged()
        var cut = Transaction()
        cut.disablesAnimations = true
        withTransaction(cut) {
            settleOrder()
            let group = pages.makeGroup(with: tab)
            if let index = order.firstIndex(of: tab.id) { order[index] = group.id }
        }
    }

    /// The card goes into the group's, and the deck closes its gap.
    private func add(_ tab: OpenTab, to card: OpenTab) {
        // The group can have gone while the menu was open: the tab stays.
        guard pages.tabGroup(card.id) != nil else { return }
        AppServices.haptics.selectionChanged()
        leaveDeck(tab) { pages.add(tab, toGroup: card.id) }
    }

    /// The tabs picked in "Add tabs". Inside the group the deck comes to rest
    /// on the newest of them, outside on the group's card.
    private func add(_ tabs: [OpenTab], to group: OpenTabGroup) {
        guard !tabs.isEmpty, pages.tabGroup(group.id) != nil else { return }
        AppServices.haptics.selectionChanged()
        restDeckAtOnce()
        let added = Set(tabs.map(\.id))
        withAnimation(.spring(duration: 0.34, bounce: 0)) {
            if groupID == nil { settleOrder() }
            pages.add(tabs, toGroup: group.id)
            if groupID != nil { order = pages.cards(in: group.id).map(\.id) }
            let rest = groupID == nil
                ? visibleTabs.firstIndex { $0.id == group.id }
                : visibleTabs.lastIndex { added.contains($0.id) }
            focus = CGFloat(rest ?? max(0, visibleTabs.count - 1))
        }
    }

    private func beginRename(_ group: OpenTabGroup) {
        newGroupName = group.name
        renamedGroup = group
    }

    /// Its tabs are the top level's from now on; the deck stays on the one
    /// that was in front.
    private func ungroupFromInside(_ group: OpenTabGroup) {
        AppServices.haptics.selectionChanged()
        finishGroupFlight()
        restDeckAtOnce()
        let cards = visibleTabs
        let front = cards.indices.contains(Int(focus.rounded())) ? cards[Int(focus.rounded())].id : nil
        withAnimation(.easeInOut(duration: 0.22)) {
            pages.ungroup(group.id)
            showTopLevel()
            leftGroupID = front
            if let index = visibleTabs.firstIndex(where: { $0.id == front }) { focus = CGFloat(index) }
        }
    }

    private func closeFromInside(_ group: OpenTabGroup) {
        AppServices.haptics.mediumImpact()
        finishGroupFlight()
        restDeckAtOnce()
        withAnimation(.easeInOut(duration: 0.22)) {
            _ = pages.closeTab(group.id)
            showTopLevel()
        }
    }

    private func removeFromGroup(_ tab: OpenTab) {
        AppServices.haptics.selectionChanged()
        leaveDeck(tab) { pages.removeFromGroup(tab) }
    }

    /// A card leaves this level without closing.
    private func leaveDeck(_ tab: OpenTab, _ change: () -> Void) {
        let cards = visibleTabs
        guard let index = cards.firstIndex(where: { $0.id == tab.id }) else { return }
        let target = focusAfterClosing(index, count: cards.count)
        withAnimation(.spring(duration: 0.34, bounce: 0)) {
            change()
            if groupID != nil, shownGroup == nil { showTopLevel() } else { focus = target }
        }
    }

    /// The group's tabs take its card's place in the deck.
    private func ungroup(_ card: OpenTab) {
        AppServices.haptics.selectionChanged()
        withAnimation(.spring(duration: 0.34, bounce: 0)) {
            settleOrder()
            if let index = order.firstIndex(of: card.id) {
                order.replaceSubrange(index...index, with: card.members.map(\.id))
                focus = CGFloat(index + card.members.count - 1)
            }
            pages.ungroup(card.id)
        }
    }

    /// Cards that joined while the deck was up get their place in the order.
    private func settleOrder() { order = visibleTabs.map(\.id) }

    private func focusAfterClosing(_ index: Int, count: Int) -> CGFloat {
        var target = focus.rounded()
        if CGFloat(index) < target { target -= 1 }
        return min(CGFloat(max(0, count - 2)), max(0, target))
    }

    /// The bookmark sheet for a card's page, as the page's own Save opens it.
    private func beginBookmark(_ page: OpenPage) {
        Task { @MainActor in
            guard let draft = await page.model.prepareBookmarkDraft(),
                  !PrivateTabLock.shared.isLocked(page: page.model.privateLockID) else { return }
            bookmarkTarget = BookmarkTarget(draft: draft, model: page.model)
        }
    }

    /// The setting, unless this space takes pinned tabs only.
    private func saveKind(in spaceId: String) -> SaveKind {
        spaces.first { $0.id == spaceId }?.takesNormalTabs == false ? .pinned : saveKind
    }

    /// A group or a Split View, whose tabs stay open beside their pins.
    private func pin(_ save: TabsToSave, of tabs: [OpenPage], to destination: PinDestination, kind: SaveKind) {
        let folderId = kind == .normal ? nil : destination.folderId
        let place = FailedSaves.Destination(spaceId: destination.spaceId, folderId: folderId, kind: kind)
        let save = pages.failedSaves.resuming(save, to: place)
        tabs.forEach { pages.pageWillBePinned($0.model) }
        Task { @MainActor in
            do {
                try await AppServices.pinWriter.saveTabs(save, to: destination.spaceId, folderId: folderId, kind: kind)
                pages.failedSaves.remove(save)
                AppServices.haptics.pinSucceeded()
            } catch {
                pages.failedSaves.add(save, to: place)
                pinError = error.zenUserMessage
            }
        }
    }

    /// The tab stays open beside its pin.
    private func pin(_ page: OpenPage, url: URL, to destination: PinDestination) {
        let kind = saveKind(in: destination.spaceId)
        pages.pageWillBePinned(page.model)
        Task { @MainActor in
            do {
                try await AppServices.pinWriter.addTab(
                    url: url,
                    title: page.title,
                    to: destination.spaceId,
                    // Normal tabs are never placed in a folder.
                    folderId: kind == .normal ? nil : destination.folderId,
                    kind: kind
                )
                AppServices.haptics.pinSucceeded()
            } catch {
                pinError = error.zenUserMessage
            }
        }
    }
}

/// Cards this far from the deck's focus hold their picture; the others let go
/// of it once the disk can give it back. A card ahead is off screen past about
/// 1.4 cards (`PageDeckGeometry.frame`); cards behind tuck in with a sliver of
/// at least a few points up to about 5 cards back. One card of margin on top.
private let pictureCardsAhead: CGFloat = 3
private let pictureCardsBehind: CGFloat = 6
/// `focus` jumps to where an animation ends, so a card can still be crossing
/// the screen after it left the window: it lets go only once the deck's
/// longest move (0.42 s) is over.
private let pictureDropDelay: Duration = .milliseconds(600)

/// The cards the deck draws. The others are off its edge or deep under its
/// pile, and drawing a hundred of them, each with its shadow and menu, is what
/// every frame of a swipe used to wait for.
private enum DeckWindow {
    /// `focus` jumps to where an animation ends. The longest move is about five
    /// cards, so one that shows when it starts (up to 1.4 ahead, about 5 behind)
    /// is still inside when it ends, and never goes while it can be seen.
    static func draws(offset: CGFloat) -> Bool { offset > -12 && offset < 7 }
}

/// What a card tells VoiceOver, drawn or not.
private struct PageCardAccessibility: ViewModifier {
    let tab: OpenTab
    let isCurrent: Bool
    let isHidden: Bool
    let onOpen: () -> Void
    let onClose: () -> Void

    func body(content: Content) -> some View {
        content
            .accessibilityElement(children: .contain)
            .accessibilityLabel(isCurrent ? Text(verbatim: "\(tab.spokenTitle), \(String(localized: "kept.current_page"))") : Text(verbatim: tab.spokenTitle))
            .accessibilityValue(tab.staysOpen ? Text("kept.kept_open") : Text(verbatim: ""))
            .accessibilityAddTraits(.isButton)
            .accessibilityAction(.default, onOpen)
            .accessibilityAction(named: Text("kept.close_page")) { onClose() }
            .accessibilityHidden(isHidden)
    }
}

/// The place of a card the deck does not draw: nothing to see, but VoiceOver
/// still finds the tab there.
private struct FarPageCard: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let isCurrent: Bool
    let size: CGSize
    /// The cards of a group on its way out show the same pages.
    let keepsPictures: () -> Bool
    let onOpen: () -> Void
    let onClose: () -> Void

    @Environment(\.spacesDrawer) private var spacesDrawer

    var body: some View {
        Color.clear
            .frame(width: size.width, height: size.height)
            .modifier(PageCardAccessibility(
                tab: tab, isCurrent: isCurrent, isHidden: spacesDrawer?.isOpen == true,
                onOpen: onOpen, onClose: onClose
            ))
            .allowsHitTesting(false)
            .task {
                // The drawn card may have gone before it let go of its picture.
                try? await Task.sleep(for: pictureDropDelay)
                guard !Task.isCancelled, !keepsPictures() else { return }
                for page in tab.pages { store.dropShot(of: page) }
            }
    }
}

/// A card's long-press menu. The system lifts the view a menu belongs to and
/// moves it until the menu fits beside it, which pushed a deck card down the
/// screen. Here the menu belongs to a clear layer over the card, so the card
/// stays in its place and only steps back a little while the menu is up.
private struct StillCardMenu: ViewModifier {
    let menu: () -> UIMenu

    @State private var isOpen = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .scaleEffect(isOpen && !reduceMotion ? 0.94 : 1)
            .animation(.spring(duration: 0.35, bounce: 0.2), value: isOpen)
            .overlay { CardMenuLayer(menu: menu, isOpen: $isOpen) }
    }
}

/// The clear layer: UIKit's own menu interaction, because SwiftUI's says too
/// late that its menu closes and always shows a preview. Taps and swipes go on
/// to the card's own gestures.
private struct CardMenuLayer: UIViewRepresentable {
    let menu: () -> UIMenu
    @Binding var isOpen: Bool

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.backgroundColor = .clear
        view.addInteraction(UIContextMenuInteraction(delegate: context.coordinator))
        return view
    }

    func updateUIView(_ view: UIView, context: Context) {
        context.coordinator.layer = self
    }

    final class Coordinator: NSObject, UIContextMenuInteractionDelegate {
        var layer: CardMenuLayer

        init(_ layer: CardMenuLayer) { self.layer = layer }

        func contextMenuInteraction(
            _ interaction: UIContextMenuInteraction,
            configurationForMenuAtLocation location: CGPoint
        ) -> UIContextMenuConfiguration? {
            let configuration = UIContextMenuConfiguration(actionProvider: { [weak self] _ in self?.layer.menu() })
            // Close stays at the bottom when the menu opens upward.
            configuration.preferredMenuElementOrder = .fixed
            return configuration
        }

        func contextMenuInteraction(
            _ interaction: UIContextMenuInteraction,
            configuration: UIContextMenuConfiguration,
            highlightPreviewForItemWithIdentifier identifier: any NSCopying
        ) -> UITargetedPreview? {
            clearPoint(in: interaction.view)
        }

        func contextMenuInteraction(
            _ interaction: UIContextMenuInteraction,
            configuration: UIContextMenuConfiguration,
            dismissalPreviewForItemWithIdentifier identifier: any NSCopying
        ) -> UITargetedPreview? {
            clearPoint(in: interaction.view)
        }

        func contextMenuInteraction(
            _ interaction: UIContextMenuInteraction,
            willDisplayMenuFor configuration: UIContextMenuConfiguration,
            animator: (any UIContextMenuInteractionAnimating)?
        ) {
            layer.isOpen = true
        }

        func contextMenuInteraction(
            _ interaction: UIContextMenuInteraction,
            willEndFor configuration: UIContextMenuConfiguration,
            animator: (any UIContextMenuInteractionAnimating)?
        ) {
            layer.isOpen = false
        }

        /// Nothing to see in the card's middle, for the menu to open from.
        private func clearPoint(in view: UIView?) -> UITargetedPreview? {
            guard let view, view.window != nil else { return nil }
            let point = UIView(frame: CGRect(x: 0, y: 0, width: 1, height: 1))
            point.backgroundColor = .clear
            let parameters = UIPreviewParameters()
            parameters.backgroundColor = .clear
            parameters.shadowPath = UIBezierPath()
            let center = CGPoint(x: view.bounds.midX, y: view.bounds.midY)
            return UITargetedPreview(
                view: point, parameters: parameters,
                target: UIPreviewTarget(container: view, center: center)
            )
        }
    }
}

/// How a card on its way out of a group's hand still looks like one in it.
private struct HandPose {
    let width: CGFloat
    let color: TabGroupColor?
    /// How much of the ring shows.
    let ring: Double
}

/// One page, or one split: the whole screen in small, its icon and name above
/// it.
private struct OpenPageCard: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let isCurrent: Bool
    /// The arrow keys are on this card.
    var isMarked = false
    let hidesPicture: Bool
    /// Nothing lies on top of this card, so its name has the whole width.
    let isFrontCard: Bool
    let size: CGSize
    let offset: CGFloat
    let reveal: CGFloat
    /// Growing to the whole screen: it casts nothing that could show through
    /// when it fades into the live page.
    let isExpanding: Bool
    /// 1 is grown to the whole page.
    let expansion: CGFloat
    let splitLayout: SplitCardLayout
    var pose: HandPose?
    /// The cards of a group on its way out show the same pages.
    var keepsPictures: () -> Bool = { false }
    var onOpen: () -> Void
    var onClose: () -> Void
    var menu: () -> UIMenu

    @Environment(\.colorScheme) private var scheme
    @Environment(\.spacesDrawer) private var spacesDrawer

    private var shape: RoundedRectangle {
        RoundedRectangle(cornerRadius: PageDeckGeometry.cornerRadius, style: .continuous)
    }

    /// The tab the card shows, a group's front one.
    private var face: OpenTab { tab.face }

    /// The part of the tab's place the picture takes: a group's front card
    /// leaves the left of it to those behind. It takes the whole place while
    /// the page stands in for it or it grows into the page.
    private var pictureWidth: CGFloat {
        if let pose { return pose.width }
        guard tab.group != nil, !hidesPicture else { return size.width }
        let hand = TabGroupHand(size: size, corner: PageDeckGeometry.cornerRadius, count: tab.members.count)
        return hand.width + (size.width - hand.width) * expansion
    }

    /// Near enough the deck's focus to hold its picture.
    private var isNear: Bool {
        offset > -pictureCardsBehind && offset < pictureCardsAhead
    }

    var body: some View {
        Group {
            if let split = face.split {
                SplitCardContent(
                    tab: face,
                    store: store,
                    split: split,
                    layout: splitLayout,
                    corner: PageDeckGeometry.cornerRadius,
                    expansion: expansion,
                    loadsPictures: false
                )
            } else if face.primary.model.isPrivate {
                PrivatePageCover()
            } else {
                OpenPageShot(page: face.primary, store: store)
            }
        }
            .modifier(HandCrop(
                fits: face.fitsHand, size: size, width: pictureWidth
            ))
            .animation(.easeOut(duration: 0.2), value: hidesPicture)
            .overlay {
                Color.black
                    .modifier(DeckCardDim(offset: offset, isDark: scheme == .dark))
                    .clipShape(shape)
                    .allowsHitTesting(false)
            }
            // A split cuts itself out, since it grows past the card's bounds.
            .clipShape(CardOutline(
                radius: PageDeckGeometry.cornerRadius, expansion: expansion, open: face.isSplit,
                cutsSide: pose != nil || tab.group != nil
            ))
            .overlay {
                TabGroupRing(color: pose?.color ?? tab.group?.color, shape: shape)
                    .opacity(pose?.ring ?? 1 - Double(expansion))
            }
            // Dark: the shadow is lost on the background, so a faint light rim
            // draws each card's edge over the one below.
            .overlay {
                if scheme == .dark && !isExpanding {
                    shape
                        .strokeBorder(Color.white.opacity(0.14), lineWidth: 0.75)
                        .allowsHitTesting(false)
                }
            }
            // One picture, so the page's color under it never shows through
            // while the card fades.
            .compositingGroup()
            // Light: every card in the pile adds its own to the one below.
            .shadow(color: .black.opacity(isExpanding ? 0 : 0.26), radius: 14, x: -3, y: 0)
            .opacity(hidesPicture ? 0 : 1)
            .frame(width: size.width, height: size.height, alignment: .trailing)
            .overlay(alignment: .topLeading) {
                OpenPageHeader(
                    tab: tab, cardWidth: size.width, isFrontCard: isFrontCard, offset: offset,
                    // A split's card grows up over its own name, so the name
                    // is gone before it would lie on the page.
                    reveal: face.isSplit && isExpanding ? reveal - 3 : reveal
                )
            }
            .background {
                if tab.group != nil {
                    TabGroupFan(
                        tab: tab, store: store, splitLayout: splitLayout, size: size,
                        corner: PageDeckGeometry.cornerRadius, offset: offset
                    )
                    // Under a card grown into its page nothing may stick out.
                    .opacity(1 - Double(expansion))
                }
            }
            .overlay { MarkedCardRing(isShown: isMarked && !isExpanding, corner: PageDeckGeometry.cornerRadius) }
            .contentShape(shape)
            .modifier(StillCardMenu(menu: menu))
            .onTapGesture(perform: onOpen)
            .modifier(PageCardAccessibility(
                tab: tab, isCurrent: isCurrent, isHidden: hidesPicture || spacesDrawer?.isOpen == true,
                onOpen: onOpen, onClose: onClose
            ))
            .task(id: NearCard(isNear: isNear, pageIDs: tab.pages.map(\.id))) {
                if isNear {
                    for page in tab.shownPages where !Task.isCancelled { await store.loadShot(of: page) }
                    await store.dropHiddenShots(of: tab)
                } else {
                    // Cancelled when the card comes back before the deck has settled.
                    try? await Task.sleep(for: pictureDropDelay)
                    guard !Task.isCancelled, !keepsPictures() else { return }
                    for page in tab.shownPages { store.dropShot(of: page) }
                }
            }
    }
}

/// What a card's pictures depend on: a group shows other tabs once it changes.
private struct NearCard: Equatable {
    let isNear: Bool
    let pageIDs: [String]
}

extension OpenPage {
    /// A private page keeps its site to itself: one name for all of them.
    var cardTitle: String {
        model.isPrivate ? String(localized: "kept.private_tab") : title
    }
}

@MainActor
extension OpenTab {
    /// A split's two names, a private one's kept to itself; one name when
    /// there is nothing to tell.
    var cardTitle: String {
        if let group { return group.name }
        guard isSplit, !pages.allSatisfy(\.model.isPrivate) else { return primary.cardTitle }
        return pages.map { $0.cardTitle }.joined(separator: " · ")
    }

    /// The name VoiceOver reads: it cannot see how many cards a group holds.
    var spokenTitle: String {
        group == nil ? cardTitle : "\(cardTitle) · \(members.count)"
    }
}

/// A deck card's icon and name, above the card. Laid on the card's top
/// leading corner.
struct OpenPageHeader: View {
    let tab: OpenTab
    let cardWidth: CGFloat
    /// Nothing lies on top of this card, so its name has the whole width.
    let isFrontCard: Bool
    let offset: CGFloat
    let reveal: CGFloat

    @Environment(\.colorScheme) private var scheme

    /// The card's first page, which carries its icon.
    private var page: OpenPage { tab.primary }

    private let iconSide: CGFloat = 22
    private let headerInset: CGFloat = 20
    private let iconGap: CGFloat = 8

    /// Up to the icon of the card lying on top.
    private var nameWidth: CGFloat {
        let room = isFrontCard ? cardWidth - headerInset * 2 : cardWidth * 0.727 - 12
        let anchor = tab.staysOpen ? KeptOpenGroup<EmptyView>.extraWidth(iconSide: iconSide) : 0
        return max(0, room - iconSide - anchor - iconGap)
    }

    var body: some View {
        HStack(spacing: iconGap) {
            KeptOpenGroup(staysOpen: tab.staysOpen, iconSide: iconSide) { icon }
                .modifier(DeckHeaderFade(offset: offset, reveal: reveal, isName: false))
            Text(tab.cardTitle)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(tab.group?.color?.ink(scheme) ?? Color.primary)
                .lineLimit(1)
                .frame(maxWidth: nameWidth, alignment: .leading)
                .modifier(DeckHeaderFade(offset: offset, reveal: reveal, isName: true))
        }
        .offset(x: headerInset, y: -(iconSide + 8))
        .allowsHitTesting(false)
    }

    @ViewBuilder
    private var icon: some View {
        if tab.group != nil {
            TabGroupIcon(side: iconSide, color: tab.group?.color)
        } else if page.model.isPrivate {
            Image("incognito")
                .resizable()
                .scaledToFit()
                .foregroundStyle(Color.primary)
                .frame(width: iconSide, height: iconSide)
        } else if let url = page.url {
            Favicon(urlString: url.absoluteString, size: iconSide)
                .shadow(color: .black.opacity(0.28), radius: 4, y: 2)
        } else {
            RoundedRectangle(cornerRadius: 5.5, style: .continuous)
                .fill(Color.secondary.opacity(0.25))
                .frame(width: iconSide, height: iconSide)
                .overlay {
                    Image(systemName: "globe")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(Color.secondary)
                }
        }
    }
}

/// A group's icon beside its name, drawn as tall as a tab's favicon.
struct TabGroupIcon: View {
    let side: CGFloat
    let color: TabGroupColor?

    @Environment(\.colorScheme) private var scheme

    /// The symbol's height as a share of its font size.
    private static let inkHeight: CGFloat = 1.125

    var body: some View {
        Image(systemName: "rectangle.stack.fill")
            .font(.system(size: side / Self.inkHeight, weight: .semibold))
            .foregroundStyle(color?.ink(scheme) ?? Color.primary)
            .frame(width: side, height: side)
            // The symbol sits a little high in its line.
            .offset(y: side * 0.036)
    }
}

/// A tab's icon, and for a tab that is kept open an anchor beside it, the two
/// held together by a tinted shape. The shape reaches out past the icon, which
/// stays exactly where it is on every other tab.
struct KeptOpenGroup<Icon: View>: View {
    let staysOpen: Bool
    let iconSide: CGFloat
    @ViewBuilder let icon: Icon

    /// Between the icon's edge and the shape's.
    private static func inset(_ iconSide: CGFloat) -> CGFloat { iconSide > 16 ? 3 : 2 }

    /// What the anchor adds to the icon's width.
    static func extraWidth(iconSide: CGFloat) -> CGFloat {
        (iconSide * 1.05).rounded() + inset(iconSide)
    }

    var body: some View {
        if staysOpen {
            let inset = Self.inset(iconSide)
            icon
                .padding(.trailing, Self.extraWidth(iconSide: iconSide) - inset)
                .overlay(alignment: .trailing) {
                    Image("anchor")
                        .resizable()
                        .scaledToFit()
                        .foregroundStyle(Color.primary)
                        .frame(width: iconSide * 0.7, height: iconSide * 0.7)
                        .padding(.trailing, iconSide * 0.12)
                }
                .background {
                    // The icon's own corner, carried outwards by the inset:
                    // the two curves run parallel.
                    RoundedRectangle(cornerRadius: iconSide * 0.22 + inset, style: .continuous)
                        .fill(Color.primary.opacity(0.13))
                        .padding(-inset)
                }
                .padding(.trailing, inset)
        } else {
            icon
        }
    }
}

/// A grid card's icon and name, under its picture.
struct GridPageLabel: View {
    let tab: OpenTab

    @Environment(\.colorScheme) private var scheme

    private var page: OpenPage { tab.primary }

    var body: some View {
        HStack(spacing: 6) {
            if tab.group != nil {
                TabGroupIcon(side: 13, color: tab.group?.color)
            } else if page.model.isPrivate {
                KeptOpenGroup(staysOpen: tab.staysOpen, iconSide: 13) {
                    Image("incognito")
                        .resizable()
                        .scaledToFit()
                        .foregroundStyle(Color.secondary)
                        .frame(width: 14, height: 11)
                        .frame(height: 13)
                }
            } else if let url = page.url {
                KeptOpenGroup(staysOpen: tab.staysOpen, iconSide: 13) {
                    Favicon(urlString: url.absoluteString, size: 13)
                }
            }
            Text(tab.cardTitle)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(tab.group?.color?.ink(scheme) ?? Color.primary)
                .lineLimit(1)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 2)
        // The same for every name, so the grid's rows are all equally far
        // apart and a pinch knows where each card goes.
        .frame(height: PageGridGeometry.labelHeight)
    }
}

/// Where the grid's cards are, in the overview's space, for the browser to
/// fly its page into and out of. A plain reference, not observed: the cells
/// write it on every scroll, and only a flight's start reads it.
@MainActor
final class GridCardFrames {
    var frames: [String: CGRect] = [:]
    let cells = MountedCells()
}

/// Which cards of a lazy grid are there. A grid that opens scrolled down
/// builds its first cells twice, and the first one can go after the second
/// has come: what it lets go of then is still needed.
@MainActor
final class MountedCells {
    private var counts: [String: Int] = [:]

    func appeared(_ id: String) { counts[id, default: 0] += 1 }

    func isMounted(_ id: String) -> Bool { counts[id] != nil }

    /// True when that was the card's last cell.
    func disappeared(_ id: String) -> Bool {
        let left = (counts[id] ?? 1) - 1
        counts[id] = left > 0 ? left : nil
        return left <= 0
    }
}

/// A tapped grid card growing out of its cell into the whole page. The
/// picture keeps the page's width-to-height and its top edge, so the cell's
/// crop opens up into the full page as the card grows; the live page takes
/// over under it once it is there.
private struct GridCardFlight: View, Animatable {
    let tab: OpenTab
    let store: OpenPagesStore
    let cell: CGRect
    let target: CGRect
    var expansion: CGFloat
    let splitLayout: SplitCardLayout

    var animatableData: CGFloat {
        get { expansion }
        set { expansion = newValue }
    }

    var body: some View {
        let t = expansion
        let rect = CGRect(
            x: cell.minX + (target.minX - cell.minX) * t,
            y: cell.minY + (target.minY - cell.minY) * t,
            width: cell.width + (target.width - cell.width) * t,
            height: cell.height + (target.height - cell.height) * t
        )
        // The page's own shape at this width: never shorter than the cell.
        let pictureHeight = max(rect.height, rect.width * target.height / max(target.width, 1))
        let late = min(1, max(0, (t - 0.7) / 0.3))
        let top = OpenPagesOverview.gridCorner * (1 - late * late * (3 - 2 * late))
        let bottom = OpenPagesOverview.gridCorner
            + (max(OpenPagesOverview.gridCorner, DisplayCorners.radius) - OpenPagesOverview.gridCorner) * t
        let outline = UnevenRoundedRectangle(
            topLeadingRadius: top,
            bottomLeadingRadius: bottom,
            bottomTrailingRadius: bottom,
            topTrailingRadius: top,
            style: .continuous
        )
        Group {
            if tab.isSplit, let split = tab.split {
                // Grows on past this frame into the status bar's strip.
                SplitCardContent(
                    tab: tab,
                    store: store,
                    split: split,
                    layout: splitLayout,
                    corner: OpenPagesOverview.gridCorner,
                    expansion: t
                )
                .frame(width: rect.width, height: rect.height)
            } else {
                let page = tab.primary
                Group {
                    if page.model.isPrivate {
                        PrivatePageCover()
                    } else {
                        OpenPageShot(page: page, store: store)
                    }
                }
                .frame(width: rect.width, height: pictureHeight)
                .frame(width: rect.width, height: rect.height, alignment: .top)
                .clipShape(outline)
            }
        }
        .position(x: rect.midX, y: rect.midY)
    }
}

/// A card's outline. Grown back into its page, the card meets the status
/// bar's strip with a straight edge, so its top corners square off, but only
/// over the last stretch: until then it is a card like the others.
private struct CardOutline: Shape {
    let radius: CGFloat
    var expansion: CGFloat
    /// Clips nothing.
    var open = false
    /// A card in a group's hand is narrower than its picture: its side is cut
    /// even where the rest is open.
    var cutsSide = false

    var animatableData: CGFloat {
        get { expansion }
        set { expansion = newValue }
    }

    func path(in rect: CGRect) -> Path {
        if open, !cutsSide { return Path(rect.insetBy(dx: -2000, dy: -2000)) }
        if open, expansion > 0 {
            return Path(CGRect(x: rect.minX - 2000, y: rect.minY - 2000, width: rect.width + 2000, height: rect.height + 4000))
        }
        let late = min(1, max(0, (expansion - 0.7) / 0.3))
        let top = radius * (1 - late * late * (3 - 2 * late))
        return UnevenRoundedRectangle(
            topLeadingRadius: top,
            bottomLeadingRadius: radius,
            bottomTrailingRadius: radius,
            topTrailingRadius: top,
            style: .continuous
        ).path(in: rect)
    }
}

/// The page as it looked when it was last on screen, on its own color; its
/// favicon until then. Only the page: the status bar's strip is not part of
/// a card. The card loads and lets go of the picture.
struct OpenPageShot: View {
    let page: OpenPage
    let store: OpenPagesStore
    /// Half a split has a half's picture: in a whole page's card it keeps the
    /// card's width instead of being filled up to its height, far too large.
    var fitsWidth = false

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        ZStack {
            (page.model.themeColor ?? Palette.background(scheme))
            if let image = page.shot {
                Color.clear
                    .overlay(alignment: .top) {
                        Image(uiImage: image)
                            .resizable()
                            .aspectRatio(contentMode: fitsWidth ? .fit : .fill)
                            .fixedSize(horizontal: false, vertical: fitsWidth)
                    }
                    .clipped()
            } else if let url = page.url {
                Favicon(urlString: url.absoluteString, size: 36)
            }
        }
    }
}

/// The outline of the card the arrow keys are on. Wider than a group's own
/// ring and outside of it, so a marked group shows both.
private struct MarkedCardRing: View {
    let isShown: Bool
    let corner: CGFloat

    @Environment(\.colorScheme) private var scheme
    private let gap: CGFloat = 6
    private let width: CGFloat = 4

    var body: some View {
        RoundedRectangle(cornerRadius: corner + gap, style: .continuous)
            .stroke(scheme == .dark ? Nebelwald.light : Nebelwald.accent, lineWidth: width)
            .padding(-gap)
            .opacity(isShown ? 1 : 0)
            .animation(.easeOut(duration: 0.12), value: isShown)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

/// The page count in a rounded square, the way Safari shows open tabs.
struct PageCountBadge: View {
    let count: Int
    var side: CGFloat = 22

    var body: some View {
        Text(verbatim: count > 99 ? "99+" : "\(count)")
            .font(.system(size: side > 22 ? 14 : 13, weight: .heavy, design: .rounded))
            .lineLimit(1)
            .padding(.horizontal, 4)
            .frame(minWidth: side, minHeight: side)
            .overlay(
                RoundedRectangle(cornerRadius: side * 0.32, style: .continuous)
                    .strokeBorder(lineWidth: 2)
            )
    }
}

/// A private page in the overview, and on its way there: no picture of the
/// site, only the private page's dark surface, its eyes and its name, in the
/// system's own white.
///
/// Laid out at a card's size and only scaled to the size it is shown at: the
/// flying page is the whole screen, and type set at that size takes other
/// letter widths than the card's, so the name would shift as the card takes over.
struct PrivatePageCover: View {
    /// A focused card's width on a phone, where the layout below is set.
    private static let cardWidth: CGFloat = 276

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                Palette.background(.dark)
                VStack(spacing: 10) {
                    Image("incognito")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 44, height: 35)
                    Text("browser.incognito")
                        .zenFont(17, weight: .semibold, design: .rounded)
                }
                .foregroundStyle(.secondary)
                .fixedSize()
                .scaleEffect(geometry.size.width / Self.cardWidth)
            }
            .frame(width: geometry.size.width, height: geometry.size.height)
        }
        .environment(\.colorScheme, .dark)
    }
}

/// `DrawerDragCancellation` for a view that may not sit on a drawer.
private struct OptionalDrawerDragCancellation: ViewModifier {
    let drawer: SpacesDrawer?
    let dragging: Bool

    func body(content: Content) -> some View {
        if let drawer {
            content.modifier(DrawerDragCancellation(drawer: drawer, dragging: dragging))
        } else {
            content
        }
    }
}

/// A card's page and the bookmark sheet's starting point for it.
private struct BookmarkTarget: Identifiable {
    let draft: MiniBrowserModel.BookmarkDraft
    let model: MiniBrowserModel
    var id: UUID { draft.id }
}
