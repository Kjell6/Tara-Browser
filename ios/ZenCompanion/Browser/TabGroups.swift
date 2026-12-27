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

/// How the cards behind a group's front one lie.
enum TabGroupLook: String {
    /// Held like a hand of cards: they turn about the middle of the bottom
    /// edge, so the foot of the card stays calm and the hand opens at the top.
    case hand
    /// The hand, all but closed beside the deck's focus: it unfolds as its
    /// card comes to the front.
    case unfold
    /// Straight behind it, only their top edges showing.
    case stack

    static let key = "tabGroupLookComparison"

    /// Test builds start with the stack and switch between all of them, to
    /// compare. Every other build has the hand, whatever was chosen before.
    static var current: TabGroupLook {
        shown(testLabel: OpenPagesOverview.testLabel, chosen: UserDefaults.standard.string(forKey: key))
    }

    static func shown(testLabel: String?, chosen: String?) -> TabGroupLook {
        guard testLabel != nil else { return .hand }
        return chosen.flatMap(TabGroupLook.init) ?? .stack
    }

    /// The one a tap on the test label leads to.
    var next: TabGroupLook {
        switch self {
        case .stack: .hand
        case .hand: .unfold
        case .unfold: .stack
        }
    }

    func angle(behind: CGFloat, spread: CGFloat) -> Angle {
        self == .stack ? .zero : .degrees(-3 * Double(behind * spread))
    }

    /// Beside the focus a hand closes a little, so it keeps to its own place.
    func spread(at offset: CGFloat) -> CGFloat { 1 - (self == .unfold ? 0.75 : 0.5) * min(1, abs(offset)) }

    func scale(behind: CGFloat) -> CGFloat { 1 - (self == .stack ? 0.05 : 0.025) * behind }

    /// What a card is scaled and turned about. For the stack a point above it,
    /// so the smaller card comes out over the edge of the one before it.
    var anchor: UnitPoint { self == .stack ? UnitPoint(x: 0.5, y: -Self.rise / 0.05) : .bottom }

    /// How far each card of the stack shows over the next, as a share of its height.
    private static let rise: CGFloat = 0.014

    /// The same for the whole stack: its name moves up by it.
    func rise(of tab: OpenTab) -> CGFloat {
        guard self == .stack else { return 0 }
        return Self.rise * CGFloat(max(0, min(TabGroupFan.shown, tab.members.count) - 1))
    }
}

/// The cards behind a group's front one. A group of one tab has none.
struct TabGroupFan: View, Animatable {
    /// How many cards a group shows, the front one included.
    static let shown = 3
    /// Two layers of a hand are as far apart in the dark as this share of a
    /// step from one card of the deck to the next.
    static let depth: CGFloat = 0.5

    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    let corner: CGFloat
    /// The front card's place in the deck, from its focus.
    var offset: CGFloat = 0
    /// How far the hand is open: 1 in the deck's focus.
    var spread: CGFloat = 1

    @Environment(\.colorScheme) private var scheme
    /// Only so a test build's switch draws the cards anew.
    @AppStorage(TabGroupLook.key) private var chosenLook = ""

    var animatableData: AnimatablePair<CGFloat, CGFloat> {
        get { AnimatablePair(offset, spread) }
        set { (offset, spread) = (newValue.first, newValue.second) }
    }

    static func spread(at offset: CGFloat) -> CGFloat { TabGroupLook.current.spread(at: offset) }

    var body: some View {
        let _ = chosenLook
        let look = TabGroupLook.current
        let cards = tab.members.dropLast().suffix(Self.shown - 1)
        let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)
        ZStack {
            ForEach(Array(cards.enumerated()), id: \.element.id) { index, member in
                let behind = CGFloat(cards.count - index)
                TabPicture(tab: member, store: store, splitLayout: splitLayout, corner: corner, loadsPictures: false)
                    .overlay {
                        Color.black.modifier(DeckCardDim(offset: offset - behind * Self.depth, isDark: scheme == .dark))
                    }
                    .clipShape(shape)
                    .overlay {
                        if scheme == .dark { shape.strokeBorder(Color.white.opacity(0.14), lineWidth: 0.75) }
                    }
                    .compositingGroup()
                    .shadow(color: .black.opacity(0.26), radius: 14, x: -3, y: 0)
                    .scaleEffect(look.scale(behind: behind), anchor: look.anchor)
                    .rotationEffect(look.angle(behind: behind, spread: spread), anchor: .bottom)
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

extension OpenTab {
    /// The pages whose pictures this card shows. A big group shows only its
    /// front ones.
    var shownPages: [OpenPage] {
        group == nil ? pages : members.suffix(TabGroupFan.shown).flatMap(\.pages)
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

    /// Where the group's card is in the deck.
    var place: CGFloat { CGFloat(outer.firstIndex { $0.id == groupID } ?? 0) }

    /// How many cards lie on this one in the group's hand. Those further back
    /// than it shows lie under its last one.
    func behind(_ index: Int) -> CGFloat {
        CGFloat(min(TabGroupFan.shown - 1, inner.count - 1 - index))
    }

    static let opening = Animation.spring(duration: 0.42, bounce: 0.08)
    static let closing = Animation.spring(duration: 0.36, bounce: 0)
}

/// One of a group's tabs between its hand and its place in the group's deck.
struct TabGroupFlightPlacement: ViewModifier, Animatable {
    /// The group's card in the deck outside.
    let hand: CGRect
    let behind: CGFloat
    /// How far the hand is open there.
    let spread: CGFloat
    let rest: CGRect
    /// A card's own size, before the deck scales it.
    let cardSize: CGSize
    /// 0 in the hand, 1 in the group's deck.
    var progress: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    func body(content: Content) -> some View {
        let p = progress
        func between(_ from: CGFloat, _ to: CGFloat) -> CGFloat { from + (to - from) * p }
        let look = TabGroupLook.current
        let turn = look.angle(behind: behind, spread: spread)
        return content
            .scaleEffect(between(look.scale(behind: behind), 1), anchor: look.anchor)
            .rotationEffect(turn * Double(1 - p), anchor: .bottom)
            .scaleEffect(between(hand.width, rest.width) / max(cardSize.width, 1))
            .position(x: between(hand.midX, rest.midX), y: between(hand.midY, rest.midY))
    }
}

/// The way back out of a group, and its name, which opens the group's menu.
struct TabGroupBar: View {
    let name: String
    var onBack: () -> Void
    var onAddTabs: () -> Void
    var onRename: () -> Void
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
