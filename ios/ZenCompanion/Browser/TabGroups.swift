import SwiftUI

/// A tab as its cards show it: the page's picture, both halves of a split, or
/// a private page's cover.
struct TabPicture: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    /// The card's corner, for a split's own outline.
    let corner: CGFloat
    /// False where the caller loads and drops the pictures itself.
    var loadsPictures = true

    var body: some View {
        if let split = tab.split {
            SplitCardContent(
                tab: tab, store: store, split: split, layout: splitLayout, corner: corner,
                loadsPictures: loadsPictures
            )
        } else if tab.primary.model.isPrivate {
            PrivatePageCover()
        } else {
            OpenPageShot(page: tab.primary, store: store)
        }
    }
}

/// A colour the reader gives a tab group. Without one a group looks as the
/// rest of the switcher does.
enum TabGroupColor: String, CaseIterable, Identifiable {
    case red, orange, green, blue, purple, pink

    var id: String { rawValue }

    var title: String {
        switch self {
        case .red: String(localized: "group.color.red")
        case .orange: String(localized: "group.color.orange")
        case .green: String(localized: "group.color.green")
        case .blue: String(localized: "group.color.blue")
        case .purple: String(localized: "group.color.purple")
        case .pink: String(localized: "group.color.pink")
        }
    }

    /// The ring around the group's cards.
    func ring(_ scheme: ColorScheme) -> Color { Color(fogHex: scheme == .dark ? swatch.dark : swatch.light) }

    /// The group's icon and name: readable anywhere on the switcher's fog, at
    /// 4.5 to 1 or better.
    func ink(_ scheme: ColorScheme) -> Color { Color(fogHex: scheme == .dark ? inks.dark : inks.light) }

    /// The dot in the menu.
    var dot: UIImage {
        let color = UIColor { UIColor(self.ring($0.userInterfaceStyle == .dark ? .dark : .light)) }
        return UIImage(systemName: "circle.fill")!.withTintColor(color, renderingMode: .alwaysOriginal)
    }

    private var swatch: (light: UInt32, dark: UInt32) {
        switch self {
        case .red: (0xD8504A, 0xB8433E)
        case .orange: (0xE08A3C, 0xB96B26)
        case .green: (0x4F9D68, 0x3D7F53)
        case .blue: (0x4688CF, 0x386FAB)
        case .purple: (0x9168C6, 0x7551A5)
        case .pink: (0xD05F92, 0xA94A74)
        }
    }

    private var inks: (light: UInt32, dark: UInt32) {
        switch self {
        case .red: (0x9E000D, 0xFDB6AD)
        case .orange: (0x7D3400, 0xFDB883)
        case .green: (0x005C27, 0x72DC8C)
        case .blue: (0x004D98, 0x94CCFD)
        case .purple: (0x6800B7, 0xD8B9FE)
        case .pink: (0x9B005A, 0xFDB1CE)
        }
    }

    /// The open group's own fog: this one colour, never stronger than the
    /// app's green, which has the same lightness and saturation.
    var tint: FogTint {
        let fog: UInt32 = switch self {
        case .red: 0xB07D77
        case .orange: 0xAA8364
        case .green: 0x6E9879
        case .blue: 0x6F8FB3
        case .purple: 0x9383AD
        case .pink: 0xAC7C8F
        }
        return FogTint(
            fog: Color(fogHex: fog), near: Color(fogHex: fog, white: 0.45), warm: Color(fogHex: fog, white: 0.7),
            baseLight: Color(fogHex: fog, white: 0.95), baseDark: Color(fogHex: fog, white: -0.87),
            lightShare: FogTint.nebelwald.lightShare, darkShare: FogTint.nebelwald.darkShare
        )
    }
}

/// How a group's cards are held: like a hand of cards, in exactly the place of
/// one tab. The front card has its full height at the right edge, those behind
/// lean out to the left of it, and all are just so much narrower that the last
/// one ends at the tab's left edge.
struct TabGroupHand {
    /// How many cards a group shows, the front one included.
    static let shown = 3
    /// Two layers of a hand are as far apart in the dark as this share of a
    /// step from one card of the deck to the next.
    static let depth: CGFloat = 0.5

    /// Radians from one card to the next. A grid's cards are small: spread
    /// like the deck's, hardly any of those behind would show.
    private static func turn(_ gridShare: CGFloat) -> CGFloat { (2.25 + 2.75 * gridShare) * .pi / 180 }
    /// What each card further back loses of its size.
    private static let shrink: CGFloat = 0.025

    /// The tab's own place.
    let size: CGSize
    let corner: CGFloat
    /// The width all its cards have.
    let width: CGFloat
    private let turn: CGFloat

    /// `gridShare` is 0 for the deck's hand and 1 for the grid's wider one.
    init(size: CGSize, corner: CGFloat, count: Int, gridShare: CGFloat = 0) {
        self.size = size
        self.corner = corner
        turn = Self.turn(gridShare)
        let last = max(0, min(Self.shown, count) - 1)
        let angle = turn * CGFloat(last)
        let scale = Self.scale(behind: last, turn: turn, size: size, corner: corner)
        // The last card's top left corner touches the tab's left edge.
        let lean = scale * ((size.height - corner) * sin(angle) + corner * (1 - cos(angle)))
        let fitted = (size.width - lean) / (0.5 + 0.5 * scale * cos(angle))
        width = max(size.width * 0.5, min(fitted, size.width / (1 + 0.03 * CGFloat(last))))
    }

    /// Smaller with every card, and never taller than the tab once it leans.
    private static func scale(behind: Int, turn: CGFloat, size: CGSize, corner: CGFloat) -> CGFloat {
        let angle = turn * CGFloat(behind)
        let height = max(0, size.width - 2 * corner) * sin(angle)
            + max(0, size.height - 2 * corner) * cos(angle) + 2 * corner
        return min(1 - shrink * CGFloat(behind), size.height / max(height, 1))
    }

    func scale(behind: Int) -> CGFloat { Self.scale(behind: behind, turn: turn, size: size, corner: corner) }
    func angle(behind: Int) -> Angle { .radians(-Double(turn) * Double(behind)) }

    /// How far a card is raised, so its low corner stands on the tab's foot.
    func lift(behind: Int) -> CGFloat {
        let angle = turn * CGFloat(behind)
        return scale(behind: behind) * ((width / 2 - corner) * sin(angle) + corner * (1 - cos(angle)))
    }

    /// On wide cards the reduction in height needed for rotation can hide
    /// the entire rear card. Slide it out to show at least 3% per layer.
    func shift(behind: Int) -> CGFloat {
        let angle = turn * CGFloat(behind)
        let lean = (size.height - corner) * sin(angle) + corner * (1 - cos(angle))
        let visible = scale(behind: behind) * (lean + width / 2 * cos(angle)) - width / 2
        return min(0, visible - width * 0.03 * CGFloat(behind))
    }

    /// The middle of the cards' foot, which they turn about.
    var anchor: UnitPoint { UnitPoint(x: 1 - width / 2 / max(size.width, 1), y: 1) }
}

/// A card's picture cut to the width it has in a hand, from the page's left
/// edge. A private page's eyes stay in the middle of what shows, and both
/// halves of a split fit into it.
struct HandCrop: ViewModifier {
    let fits: Bool
    let size: CGSize
    let width: CGFloat

    func body(content: Content) -> some View {
        content
            .frame(width: fits ? width : size.width, height: size.height)
            .frame(width: width, alignment: .leading)
    }
}

/// One card of a group's hand, on its way out of it or in it.
struct TabGroupHandCard: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    let hand: TabGroupHand
    /// How many cards lie on this one.
    let behind: Int
    let color: TabGroupColor?
    /// The front card's place in the deck, from its focus.
    var offset: CGFloat = 0
    /// 0 for the deck's look, 1 for the grid's.
    var gridShare: CGFloat = 1
    /// 0 in the hand, 1 a card of its own that fills the tab's place.
    var spread: CGFloat = 0
    var loadsPictures = false

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: hand.corner, style: .continuous)
        // An opening spring runs a little past its end; the card's cut must not.
        let share = min(1, max(0, spread))
        let held = 1 - share
        TabPicture(
            tab: tab, store: store, splitLayout: splitLayout, corner: hand.corner, loadsPictures: loadsPictures
        )
        .modifier(HandCrop(
            fits: tab.fitsHand, size: hand.size, width: hand.width + (hand.size.width - hand.width) * share
        ))
        .clipShape(shape)
        .overlay { TabGroupRing(color: color, shape: shape).opacity(Double(held)) }
        .overlay {
            Color.black
                .modifier(DeckCardDim(
                    offset: (offset - CGFloat(behind) * TabGroupHand.depth) * held, isDark: scheme == .dark
                ))
                .clipShape(shape)
        }
        .overlay {
            if scheme == .dark, behind > 0 {
                shape.strokeBorder(Color.white.opacity(0.14 * Double(held)), lineWidth: 0.75)
            }
            shape.strokeBorder(Color.primary.opacity(0.08 * Double(gridShare)), lineWidth: 0.5)
        }
        .compositingGroup()
        .shadow(color: .black.opacity(0.26 * Double(held)), radius: 14 - 8 * gridShare, x: -3 + gridShare, y: 0)
        .frame(width: hand.size.width, height: hand.size.height, alignment: .trailing)
        .scaleEffect(1 + (hand.scale(behind: behind) - 1) * held, anchor: hand.anchor)
        .rotationEffect(hand.angle(behind: behind) * Double(held), anchor: hand.anchor)
        .offset(x: hand.shift(behind: behind) * held, y: -hand.lift(behind: behind) * held)
    }
}

/// The cards behind a group's front one. A group of one tab has none.
struct TabGroupFan: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    /// The tab's own place, which the whole hand fills.
    let size: CGSize
    let corner: CGFloat
    /// The front card's place in the deck, from its focus.
    var offset: CGFloat = 0
    /// 0 for the deck's look, 1 for the grid's.
    var gridShare: CGFloat = 0

    var body: some View {
        let cards = tab.members.dropLast().suffix(TabGroupHand.shown - 1)
        let hand = TabGroupHand(size: size, corner: corner, count: tab.members.count, gridShare: gridShare)
        ZStack {
            ForEach(Array(cards.enumerated()), id: \.element.id) { index, member in
                TabGroupHandCard(
                    tab: member, store: store, splitLayout: splitLayout, hand: hand,
                    behind: cards.count - index, color: tab.group?.color, offset: offset, gridShare: gridShare
                )
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// A coloured group's ring on one of its cards.
struct TabGroupRing: View {
    let color: TabGroupColor?
    private let width: CGFloat = 3
    let shape: RoundedRectangle

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        if let color {
            shape.inset(by: -width / 2)
                .stroke(color.ring(scheme), lineWidth: width)
                .allowsHitTesting(false)
        }
    }
}

/// A grid cell's group: the whole hand in the place of one card.
struct GridGroupPicture: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    /// The page itself stands in for the front card.
    let hidesFront: Bool

    var body: some View {
        GeometryReader { geometry in
            let size = geometry.size
            let corner = OpenPagesOverview.gridCorner
            TabGroupHandCard(
                tab: tab.face, store: store, splitLayout: splitLayout,
                hand: TabGroupHand(size: size, corner: corner, count: tab.members.count, gridShare: 1),
                behind: 0, color: tab.group?.color, spread: hidesFront ? 1 : 0, loadsPictures: true
            )
            .animation(.easeOut(duration: 0.2), value: hidesFront)
            .opacity(hidesFront ? 0 : 1)
            .background {
                TabGroupFan(
                    tab: tab, store: store, splitLayout: splitLayout, size: size, corner: corner, gridShare: 1
                )
            }
            // One picture: swiped aside, the hand fades without its front card
            // letting those behind show through.
            .compositingGroup()
        }
    }
}

extension OpenTab {
    /// Its picture takes the shape a hand gives it instead of being cut.
    @MainActor var fitsHand: Bool { isSplit || primary.model.isPrivate }

    /// The pages whose pictures this card shows. A big group shows only its
    /// front ones.
    var shownPages: [OpenPage] {
        group == nil ? pages : members.suffix(TabGroupHand.shown).flatMap(\.pages)
    }
}

/// The way between the deck and a group's own deck: both as they stood when it
/// began. The group's tabs leave its card for their places and gather there
/// again; the other cards make room.
struct TabGroupFlight {
    let groupID: String
    let outer: [OpenTab]
    let outerFocus: CGFloat
    let inner: [OpenTab]
    let innerFocus: CGFloat
    /// The same way in the grid; nil in the deck.
    var grid: Grid?
    /// One way, there or back.
    var id = UUID()

    /// Where every card's picture is in the two grids, and how far each of
    /// them is scrolled there.
    struct Grid {
        var outer: Level
        var inner: Level

        struct Level {
            /// The cards' places with the grid scrolled to its top.
            let unscrolled: [CGRect]
            var offset: CGFloat

            func slot(_ index: Int) -> CGRect { unscrolled[index].offsetBy(dx: 0, dy: -offset) }
        }
    }

    /// Where the group's card is in the deck.
    var place: CGFloat { CGFloat(outer.firstIndex { $0.id == groupID } ?? 0) }

    /// How many cards lie on this one in the group's hand. Those further back
    /// than it shows lie under its last one.
    func behind(_ index: Int) -> Int { min(TabGroupHand.shown - 1, inner.count - 1 - index) }

    static let opening = Animation.spring(duration: 0.42, bounce: 0.08)
    static let closing = Animation.spring(duration: 0.36, bounce: 0)

    /// Closing at a finger's speed, in shares of the way still to go.
    static func closing(speed: CGFloat) -> Animation {
        speed == 0 ? closing : .interpolatingSpring(duration: 0.36, bounce: 0, initialVelocity: speed)
    }
}

/// A swipe to the right leads out of a group the way one to the left leads
/// into the spaces: always from the screen's edge, and elsewhere once there is
/// no further card to go to, or beside the grid's cards.
enum TabGroupBackSwipe {
    /// How far in from the edge the finger may come down.
    static let edge: CGFloat = 28

    static func starts(at x: CGFloat, translation: CGSize) -> Bool {
        x <= edge && translation.width > abs(translation.height)
    }

    /// How far the group is still open under the finger.
    static func openShare(travel: CGFloat, width: CGFloat) -> CGFloat {
        1 - min(1, max(0, travel / max(width, 1)))
    }

    /// Whether the group closes once the finger lets go, by the drawer's rule.
    static func closes(travel: CGFloat, velocity: CGFloat, width: CGFloat) -> Bool {
        travel > 0 && DrawerMotion.settlesOpen(
            restingOpen: false, progress: travel / max(width, 1), velocity: velocity
        )
    }
}

/// One of a group's tabs between its hand and its place in the group's deck.
struct TabGroupFlightPlacement: ViewModifier, Animatable {
    /// The group's card in the deck outside, and how its cards lie in it.
    let place: CGRect
    let hand: TabGroupHand
    let behind: Int
    let rest: CGRect
    /// 0 in the hand, 1 in the group's deck.
    var progress: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    func body(content: Content) -> some View {
        let p = progress
        func between(_ from: CGFloat, _ to: CGFloat) -> CGFloat { from + (to - from) * p }
        return content
            .scaleEffect(between(hand.scale(behind: behind), 1), anchor: hand.anchor)
            .rotationEffect(hand.angle(behind: behind) * Double(1 - p), anchor: hand.anchor)
            .offset(x: between(hand.shift(behind: behind), 0), y: between(-hand.lift(behind: behind), 0))
            .scaleEffect(between(place.width, rest.width) / max(hand.size.width, 1))
            .position(x: between(place.midX, rest.midX), y: between(place.midY, rest.midY))
    }
}

/// One of a group's tabs between its hand in the grid and its own cell in the
/// group's grid.
struct TabGroupGridCard: View, Animatable {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    /// The group's cell in the grid outside.
    let place: CGRect
    let count: Int
    let behind: Int
    let color: TabGroupColor?
    let rest: CGRect
    /// 0 in the hand, 1 in the group's grid.
    var progress: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        let p = progress
        func between(_ from: CGFloat, _ to: CGFloat) -> CGFloat { from + (to - from) * p }
        let size = CGSize(
            width: max(1, between(place.width, rest.width)), height: max(1, between(place.height, rest.height))
        )
        return TabGroupHandCard(
            tab: tab, store: store, splitLayout: splitLayout,
            hand: TabGroupHand(size: size, corner: OpenPagesOverview.gridCorner, count: count, gridShare: 1),
            behind: behind, color: color, spread: p
        )
        // The names change places: the tabs' come in the second half.
        .gridLabel(tab, width: size.width, opacity: 2 * p - 1)
        .position(x: between(place.midX, rest.midX), y: between(place.midY, rest.midY))
    }
}

/// One of the other cards around a group in the grid. It makes room: away from
/// the group's card and out of sight while the group opens.
struct TabGroupGridNeighbour: View, Animatable {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    /// The group's cell, and this card's own.
    let place: CGRect
    let slot: CGRect
    /// 0 with the group closed, 1 with it open.
    var progress: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        let p = min(1, max(0, progress))
        let corner = OpenPagesOverview.gridCorner
        let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)
        return Group {
            if tab.group != nil {
                GridGroupPicture(tab: tab, store: store, splitLayout: splitLayout, hidesFront: false)
            } else {
                TabPicture(tab: tab, store: store, splitLayout: splitLayout, corner: corner, loadsPictures: false)
                    .clipShape(shape)
                    .overlay { shape.strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5) }
            }
        }
        .frame(width: slot.width, height: slot.height)
        .gridLabel(tab, width: slot.width, opacity: 1)
        .compositingGroup()
        .scaleEffect(1 - 0.08 * p)
        // Gone before the group's cards lie where it was.
        .opacity(Double(max(0, 1 - 1.6 * p)))
        .position(
            x: slot.midX + (slot.midX - place.midX) * 0.4 * p,
            y: slot.midY + (slot.midY - place.midY) * 0.4 * p
        )
    }
}

extension View {
    /// A grid card's icon and name where the grid itself has them.
    func gridLabel(_ tab: OpenTab, width: CGFloat, opacity: CGFloat) -> some View {
        overlay(alignment: .bottomLeading) {
            GridPageLabel(tab: tab)
                .frame(width: max(1, width), alignment: .leading)
                .alignmentGuide(.bottom) { $0[.top] - PageGridGeometry.labelGap }
                .opacity(Double(min(1, max(0, opacity))))
        }
    }
}

/// A group's Pin: the spaces it offers, and what a tap on one does.
struct TabGroupPin {
    /// The setting, pinned where the browser has no normal groups.
    let kind: SaveKind
    let spaces: [ZenSpace]
    let action: (PinDestination) -> Void
}

extension SaveKind {
    /// Pin's title: a save as a normal tab reads as one, as the browser's own Save does.
    var pinTitle: String {
        self == .normal ? String(localized: "browser.save_short") : String(localized: "browser.pin_short")
    }
}

/// The way back out of a group, and its name, which opens the group's menu.
struct TabGroupBar: View {
    let name: String
    let color: TabGroupColor?
    var onBack: () -> Void
    var onAddTabs: () -> Void
    var onRename: () -> Void
    var onColor: (TabGroupColor?) -> Void
    /// Nil without a space to save to, or without a tab that can go there.
    var pin: TabGroupPin?
    var onUngroup: () -> Void
    var onClose: () -> Void

    @Environment(\.colorScheme) private var scheme

    private var side: CGFloat { MiniBrowserChromeMetrics.overviewDockHeight }

    var body: some View {
        Menu {
            // Side by side on top, as on the group's card.
            ControlGroup {
                Button(action: onAddTabs) { Label("group.add_tabs_title", systemImage: "plus") }
                Button(action: onRename) { Label("group.rename_short", systemImage: "pencil") }
            }
            .controlGroupStyle(.menu)
            if let pin {
                Menu {
                    ForEach(pin.spaces) { space in
                        Button { pin.action(PinDestination(spaceId: space.id)) } label: { Text(verbatim: space.name) }
                    }
                } label: {
                    Label { Text(verbatim: pin.kind.pinTitle) } icon: { Image(systemName: "pin") }
                }
            }
            Menu {
                Picker("group.color", selection: Binding(get: { color }, set: onColor)) {
                    Label("group.color.none", systemImage: "circle.slash").tag(TabGroupColor?.none)
                    ForEach(TabGroupColor.allCases) { color in
                        Label {
                            Text(verbatim: color.title)
                        } icon: {
                            Image(uiImage: color.dot)
                        }
                        .tag(Optional(color))
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } label: {
                Label("group.color", systemImage: "paintpalette")
            }
            Button(action: onUngroup) { Label("group.ungroup", systemImage: "rectangle.stack.badge.minus") }
            Section {
                Button(role: .destructive, action: onClose) { Label("group.close", systemImage: "xmark") }
            }
        } label: {
            HStack(spacing: 5) {
                Text(verbatim: name)
                    .font(.system(size: 17, weight: .semibold))
                    .lineLimit(1)
                Image(systemName: "chevron.down")
                    .font(.system(size: 12, weight: .bold))
                    .accessibilityHidden(true)
            }
            .foregroundStyle(Palette.ink(scheme))
            .frame(height: side)
            .contentShape(Rectangle())
        }
        // Its rows from top to bottom, wherever the menu opens.
        .menuOrder(.fixed)
        .accessibilityAddTraits(.isHeader)
        .frame(maxWidth: .infinity)
        // Clear of the back button, and of the gear across from it.
        .padding(.horizontal, side + 12)
        .overlay(alignment: .leading) {
            Button(action: onBack) {
                Image(systemName: "chevron.left")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(Palette.ink(scheme))
                    .frame(width: side, height: side)
                    .contentShape(Capsule())
                    .floatingGlassCapsule()
            }
            .buttonStyle(PressedButtonStyle())
            .accessibilityLabel(Text("common.back"))
        }
    }
}

/// "Add tabs": the open tabs in no group as the tab switcher's own grid. A
/// tap picks a card instead of opening it.
struct AddTabsSheet: View {
    let group: OpenTabGroup
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    /// The card of a page still on its way into the deck.
    var excludedCardID: String?
    var onAdd: ([OpenTab]) -> Void

    @State private var chosen: Set<String> = []
    @State private var pictures = PickerPictures()
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme

    private var tabs: [OpenTab] { store.ungroupedTabs.filter { $0.id != excludedCardID } }

    var body: some View {
        let tabs = tabs
        // A page can close itself while the sheet is up.
        let picked = tabs.filter { chosen.contains($0.id) }
        NavigationStack {
            Group {
                if tabs.isEmpty { emptyState } else { grid(tabs) }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            // The switcher's own: white pages would be lost on a white sheet.
            .background { NebelwaldBackground().ignoresSafeArea() }
            .navigationBarTitleDisplayMode(.inline)
            .navigationTitle(Text("group.add_tabs_title"))
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    ToolbarIconButton(systemName: "xmark", accessibilityKey: "common.cancel") { dismiss() }
                }
                if !tabs.isEmpty {
                    ToolbarItem(placement: .confirmationAction) { addButton(picked) }
                }
            }
        }
        .presentationDragIndicator(.visible)
        // The group can go while the sheet is up, with its last tab.
        .onChange(of: store.tabGroup(group.id) == nil) { _, gone in if gone { dismiss() } }
    }

    @ViewBuilder
    private func addButton(_ picked: [OpenTab]) -> some View {
        let button = Button {
            onAdd(picked)
            dismiss()
        } label: {
            Text(picked.isEmpty ? "group.add" : "group.add_count \(picked.count)")
                .font(.system(size: 16, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(picked.isEmpty ? Color.secondary : Palette.onAccent(scheme))
        }
        .disabled(picked.isEmpty)
        .tint(Palette.accent(scheme))
        if #available(iOS 26.0, *) {
            button.buttonStyle(.glassProminent)
        } else {
            button.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
        }
    }

    private func grid(_ tabs: [OpenTab]) -> some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVGrid(
                    columns: Array(
                        repeating: GridItem(.flexible(), spacing: PageGridGeometry.columnSpacing, alignment: .top),
                        count: PageGridGeometry.columns
                    ),
                    spacing: PageGridGeometry.rowSpacing
                ) {
                    ForEach(tabs) { tab in
                        PickableTabCard(
                            tab: tab, store: store, splitLayout: splitLayout, pictures: pictures,
                            isChosen: chosen.contains(tab.id)
                        ) {
                            AppServices.haptics.selectionChanged()
                            chosen.formSymmetricDifference([tab.id])
                        }
                        .id(tab.id)
                    }
                }
                .padding(.horizontal, PageGridGeometry.margin)
                .padding(.vertical, PageGridGeometry.rowSpacing)
            }
            // The newest tabs are the last ones, as in the switcher.
            .onAppear { if let last = tabs.last { proxy.scrollTo(last.id, anchor: .bottom) } }
        }
    }

    private var emptyState: some View {
        VStack(spacing: 8) {
            Text("group.add_empty_title")
                .font(.system(size: 20, weight: .semibold))
            Text("group.add_empty_message")
                .font(.system(size: 16))
                .multilineTextAlignment(.center)
        }
        .foregroundStyle(Palette.ink(scheme))
        .padding(.horizontal, 40)
    }
}

/// The pictures the sheet's cards brought into memory. Others belong to the
/// switcher under the sheet, which shows them still.
@MainActor
private final class PickerPictures {
    var loaded: Set<String> = []
    let cells = MountedCells()
}

/// A grid card that is picked with a tap.
private struct PickableTabCard: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    let pictures: PickerPictures
    let isChosen: Bool
    var onTap: () -> Void

    @Environment(\.colorScheme) private var scheme

    /// The ring lies around the picture with a gap, so it shows on every page.
    private static let ringGap: CGFloat = 3
    private static let ringWidth: CGFloat = 3

    var body: some View {
        let corner = OpenPagesOverview.gridCorner
        let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)
        let reach = Self.ringGap + Self.ringWidth
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: PageGridGeometry.labelGap) {
                TabPicture(tab: tab, store: store, splitLayout: splitLayout, corner: corner, loadsPictures: false)
                    .aspectRatio(PageGridGeometry.aspect(of: tab, splitLayout: splitLayout), contentMode: .fit)
                    .clipShape(shape)
                    .overlay { shape.strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5) }
                    .overlay {
                        if isChosen {
                            RoundedRectangle(cornerRadius: corner + reach, style: .continuous)
                                .strokeBorder(Palette.accent(scheme), lineWidth: Self.ringWidth)
                                .padding(-reach)
                        }
                    }
                    .overlay(alignment: .topTrailing) { mark.padding(8) }
                GridPageLabel(tab: tab)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(PressedButtonStyle())
        .animation(.easeOut(duration: 0.15), value: isChosen)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: tab.cardTitle))
        .accessibilityAddTraits(isChosen ? [.isButton, .isSelected] : .isButton)
        .accessibilityAction { onTap() }
        .task(id: tab.pages.map(\.id)) {
            for page in tab.pages where page.shot == nil {
                guard !Task.isCancelled else { return }
                pictures.loaded.insert(page.id)
                await store.loadShot(of: page)
            }
        }
        .onAppear { pictures.cells.appeared(tab.id) }
        .onDisappear {
            guard pictures.cells.disappeared(tab.id) else { return }
            for page in tab.pages where pictures.loaded.remove(page.id) != nil {
                // A tab that was added is the group's card to show now.
                if page.groupID == nil { store.dropShot(of: page) }
            }
        }
    }

    private var mark: some View {
        ZStack {
            // Light with a dark edge while empty: on a white page a dark one
            // would look like a filled dot.
            Circle().fill(isChosen ? Palette.accent(scheme) : Color.white.opacity(0.75))
            Circle().strokeBorder(isChosen ? Palette.onAccent(scheme) : Color.black.opacity(0.45), lineWidth: 2)
            if isChosen {
                Image(systemName: "checkmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(Palette.onAccent(scheme))
            }
        }
        .frame(width: 28, height: 28)
    }
}

extension TabsToSave {
    /// A group as it can go to the desktop: private tabs and those without a
    /// web address stay behind. Nil when nothing is left.
    @MainActor
    init?(group: OpenTabGroup, members: [OpenTab]) {
        let entries = members.compactMap { Entry(pages: $0.pages) }
        guard !entries.isEmpty else { return nil }
        self.init(folder: Folder(name: group.name), entries: entries)
    }

    /// A Split View on its own; nil unless both halves can be saved.
    @MainActor
    init?(split tab: OpenTab) {
        guard tab.isSplit, let entry = Entry(pages: tab.pages), entry.tabs.count == tab.pages.count else { return nil }
        self.init(folder: nil, entries: [entry])
    }
}

private extension TabsToSave.Entry {
    @MainActor
    init?(pages: [OpenPage]) {
        let tabs = pages.compactMap { page -> TabsToSave.Tab? in
            guard !page.model.isPrivate, let url = page.url,
                  let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https"
            else { return nil }
            return TabsToSave.Tab(url: url, title: PageTitle.headline(page.title, url: url))
        }
        guard !tabs.isEmpty else { return nil }
        self.init(tabs: tabs)
    }
}
