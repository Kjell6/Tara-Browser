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

/// The cards behind a group's front one, held like a hand of cards: they turn
/// about the middle of the bottom edge, so the foot of the card stays calm and
/// the hand opens at the top. A group of one tab has none.
struct TabGroupFan: View, Animatable {
    /// How many cards a group shows, the front one included.
    static let shown = 3
    /// Degrees from one card to the next.
    private static let turn: Double = -3
    /// What each card further back loses of its size.
    private static let shrink: CGFloat = 0.025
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

    var animatableData: AnimatablePair<CGFloat, CGFloat> {
        get { AnimatablePair(offset, spread) }
        set { (offset, spread) = (newValue.first, newValue.second) }
    }

    /// Beside the focus a hand closes a little, so it keeps to its own place.
    static func spread(at offset: CGFloat) -> CGFloat { 1 - 0.5 * min(1, abs(offset)) }

    static func angle(behind: CGFloat, spread: CGFloat) -> Angle { .degrees(turn * Double(behind * spread)) }
    static func scale(behind: CGFloat) -> CGFloat { 1 - shrink * behind }

    var body: some View {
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
                    .scaleEffect(Self.scale(behind: behind), anchor: .bottom)
                    .rotationEffect(Self.angle(behind: behind, spread: spread), anchor: .bottom)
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
        let turn = TabGroupFan.angle(behind: behind, spread: spread)
        return content
            .scaleEffect(between(TabGroupFan.scale(behind: behind), 1), anchor: .bottom)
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
