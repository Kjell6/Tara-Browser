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
    /// Straight behind it, only their top edges showing.
    case stack

    static let key = "tabGroupLookTest"

    /// Test builds can switch to the stack, to compare. Every other build has
    /// the hand, whatever was chosen before.
    static var current: TabGroupLook {
        guard OpenPagesOverview.testLabel != nil else { return .hand }
        return UserDefaults.standard.string(forKey: key).flatMap(TabGroupLook.init) ?? .hand
    }

    func angle(behind: CGFloat, spread: CGFloat) -> Angle {
        self == .hand ? .degrees(-3 * Double(behind * spread)) : .zero
    }

    func scale(behind: CGFloat) -> CGFloat { 1 - (self == .hand ? 0.025 : 0.05) * behind }

    /// What a card is scaled and turned about. For the stack a point above it,
    /// so the smaller card comes out over the edge of the one before it.
    var anchor: UnitPoint { self == .hand ? .bottom : UnitPoint(x: 0.5, y: -Self.rise / 0.05) }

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

    /// Beside the focus a hand closes a little, so it keeps to its own place.
    static func spread(at offset: CGFloat) -> CGFloat { 1 - 0.5 * min(1, abs(offset)) }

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

/// The way back out of a group, and its name.
struct TabGroupBar: View {
    let name: String
    var onBack: () -> Void

    @Environment(\.colorScheme) private var scheme

    private var side: CGFloat { MiniBrowserChromeMetrics.overviewDockHeight }

    var body: some View {
        Text(verbatim: name)
            .font(.system(size: 17, weight: .semibold))
            .foregroundStyle(Color.primary)
            .lineLimit(1)
            .accessibilityAddTraits(.isHeader)
            .frame(maxWidth: .infinity)
            .frame(height: side)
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
