import SwiftUI
import UIKit
import UIKit.UIGestureRecognizerSubclass

/// How far a grid card has to be swiped to close. A card beside the screen's
/// edge has little room that way: there it is enough to push it about half
/// out, or most of the way the finger has left.
enum GridCardThrow {
    static func distance(cell: CGRect, startX: CGFloat, toLeft: Bool, screenWidth: CGFloat) -> CGFloat {
        let full = screenWidth * 0.3
        let edge = toLeft ? cell.minX : screenWidth - cell.maxX
        let halfOut = max(0, edge) + cell.width * 0.45
        let fingerRoom = max(0, toLeft ? startX : screenWidth - startX)
        return min(full, halfOut, max(40, fingerRoom * 0.7))
    }
}

/// The pinch that turns the app switcher into the grid and back, as plain
/// numbers: how far the cards follow the fingers, and when they snap over.
enum TabLayoutPinch {
    /// Fingers together this far turns the app switcher into the grid. The
    /// cards are then about as wide as a grid cell.
    static let snapIn: CGFloat = 0.68
    /// Fingers apart this far turns the grid into the app switcher.
    static let snapOut: CGFloat = 1.4
    /// The least a quick pinch has to cover to snap on its speed alone.
    private static let flickTravel: CGFloat = 0.1
    /// How far ahead a release looks, in seconds at the fingers' speed.
    private static let flickReach: CGFloat = 0.16

    /// The way from one layout to the other, and the cards' zoom on it: no
    /// overshoot, like the app switcher's other moves.
    static let motion = Animation.spring(duration: 0.42, bounce: 0)

    /// The cards' size under the fingers: one to one toward the other layout,
    /// a little give the other way, where nothing waits.
    static func zoom(from layout: TabLayout, magnification: CGFloat) -> CGFloat {
        let past = magnification - 1
        switch layout {
        case .appSwitcher: return past <= 0 ? max(0.4, magnification) : 1 + give(past)
        case .grid: return past >= 0 ? min(2.2, magnification) : 1 - give(-past)
        }
    }

    private static func give(_ past: CGFloat) -> CGFloat { 0.08 * (1 - exp(-past * 2)) }

    /// Far enough to snap while the fingers are still down.
    static func snaps(from layout: TabLayout, magnification: CGFloat) -> Bool {
        layout == .appSwitcher ? magnification <= snapIn : magnification >= snapOut
    }

    /// A short, quick pinch that lets go early counts by where it was heading.
    static func snapsOnRelease(from layout: TabLayout, magnification: CGFloat, velocity: CGFloat) -> Bool {
        let travelled = layout == .appSwitcher ? 1 - magnification : magnification - 1
        guard travelled >= flickTravel else { return false }
        return snaps(from: layout, magnification: magnification + velocity * flickReach)
    }
}

/// Where the grid puts its cards. The grid itself is laid out with these
/// numbers; here they also answer for cells it has not built.
struct PageGridGeometry {
    static let columns = 2
    static let margin: CGFloat = 28
    static let columnSpacing: CGFloat = 18
    static let rowSpacing: CGFloat = 20
    /// Between a picture and the name under it.
    static let labelGap: CGFloat = 7
    static let labelHeight: CGFloat = 15
    /// A card's shape: the top of the page, shorter than the page itself, so
    /// more rows fit on the screen.
    static let aspect: CGFloat = 0.8

    /// Side by side a split is wider than a cell is tall, and neither half may
    /// be cropped away: its cell is only as tall as the split.
    @MainActor
    static func aspect(of tab: OpenTab, splitLayout: SplitCardLayout) -> CGFloat {
        guard tab.face.isSplit else { return aspect }
        let page = splitLayout.page
        return max(aspect, page.width / page.height)
    }

    let width: CGFloat
    /// Where the first row starts with the grid scrolled to its top.
    var top: CGFloat = 0

    var cell: CGSize {
        let free = width - Self.margin * 2 - Self.columnSpacing * CGFloat(Self.columns - 1)
        let side = max(1, free / CGFloat(Self.columns))
        return CGSize(width: side, height: side / Self.aspect)
    }

    /// Every card's picture, the cells on screen as measured and the others
    /// carried on from them in the same rhythm. `aspects` are the cards' own
    /// shapes: a sideways split's cell is lower than a page's.
    func slots(count: Int, known: [Int: CGRect], aspects: [CGFloat] = []) -> [CGRect] {
        func height(_ index: Int) -> CGFloat {
            cell.width / (aspects.indices.contains(index) ? aspects[index] : Self.aspect)
        }
        let rowCount = (max(0, count) + Self.columns - 1) / Self.columns
        let rowHeights = (0..<rowCount).map { row in
            (row * Self.columns..<min(count, (row + 1) * Self.columns)).map(height).max() ?? cell.height
        }
        let anchor = known.min { $0.key < $1.key }
        let anchorRow = (anchor?.key ?? 0) / Self.columns
        let anchorTop = anchor?.value.minY ?? top
        // Two measured rows give the true distance between rows; large type
        // makes the names taller.
        let otherRow = (known.max { $0.key < $1.key }?.key ?? 0) / Self.columns
        var between = Self.labelGap + Self.labelHeight + Self.rowSpacing
        if otherRow > anchorRow, otherRow < rowCount, let other = known.max(by: { $0.key < $1.key }) {
            let pictures = rowHeights[anchorRow..<otherRow].reduce(0, +)
            between = (other.value.minY - anchorTop - pictures) / CGFloat(otherRow - anchorRow)
        }
        func rowTop(_ row: Int) -> CGFloat {
            row >= anchorRow
                ? rowHeights[anchorRow..<row].reduce(anchorTop) { $0 + $1 + between }
                : rowHeights[row..<anchorRow].reduce(anchorTop) { $0 - $1 - between }
        }
        return (0..<max(0, count)).map { index in
            if let measured = known[index] { return measured }
            return CGRect(
                x: Self.margin + CGFloat(index % Self.columns) * (cell.width + Self.columnSpacing),
                y: rowTop(index / Self.columns),
                width: cell.width,
                height: height(index)
            )
        }
    }

    /// How far the grid is scrolled with one card in the middle of the screen,
    /// or as near to it as the content goes. `slots` are the unscrolled ones.
    static func offset(centering slot: CGRect, in range: ClosedRange<CGFloat>, viewHeight: CGFloat) -> CGFloat {
        min(range.upperBound, max(range.lowerBound, slot.midY - viewHeight / 2))
    }

    /// The slot under a point, or the one closest to it.
    static func nearest(to point: CGPoint, in slots: [CGRect]) -> Int? {
        func distance(_ rect: CGRect) -> CGFloat {
            let dx = max(rect.minX - point.x, 0, point.x - rect.maxX)
            let dy = max(rect.minY - point.y, 0, point.y - rect.maxY)
            return dx * dx + dy * dy
        }
        return slots.indices.min { distance(slots[$0]) < distance(slots[$1]) }
    }

    /// Whether a point is on a card, its picture or the name under it.
    static func isOnCard(_ point: CGPoint, cells: some Sequence<CGRect>) -> Bool {
        cells.contains { cell in
            var card = cell
            card.size.height += labelGap + labelHeight + 2
            return card.contains(point)
        }
    }
}

/// One turn from one layout into the other: where each card is in the grid,
/// and the deck's focus, both fixed for the length of the move.
struct TabLayoutMorph {
    let focus: CGFloat
    let slots: [String: CGRect]
}

/// The grid's scroll view. A pinch sets its position itself: SwiftUI scrolls a
/// grid that nobody sees yet only once it shows, and the cards would fly to
/// where the grid no longer is.
@MainActor
final class GridScroll {
    fileprivate(set) weak var view: UIScrollView?

    /// How far the content is scrolled right now. Under the pinch's zoom
    /// SwiftUI lets the view grow into the screen's safe areas and takes the
    /// same back in insets; the content stays where it is, and so does this.
    var offset: CGFloat? { view.map { $0.contentOffset.y + $0.adjustedContentInset.top } }

    /// The width the grid is laid out for.
    var width: CGFloat = 0
    /// Where the grid that is about to come up starts. It has not taken its
    /// place before this is nil again.
    var start: CGFloat?
    /// Where the top level was when a group was opened from it.
    var outerOffset: CGFloat?

    /// How much of the content shows at once.
    var visibleHeight: CGFloat? {
        view.map { $0.bounds.height - $0.adjustedContentInset.top - $0.adjustedContentInset.bottom }
    }

    /// The new grid is there: it goes to its start.
    func takeStart() {
        guard let start else { return }
        self.start = nil
        guard let view else { return }
        view.layoutIfNeeded()
        let highest = max(0, view.contentSize.height - (visibleHeight ?? 0))
        view.setContentOffset(
            CGPoint(x: view.contentOffset.x, y: min(highest, max(0, start)) - view.adjustedContentInset.top),
            animated: false
        )
    }

    /// Scrolls a card to the middle and says where the content now is. Nil
    /// while there is no scroll view to ask.
    func center(_ slot: CGRect) -> CGFloat? {
        guard let view, view.window != nil, view.bounds.height > 0 else { return nil }
        view.layoutIfNeeded()
        let insets = view.adjustedContentInset
        let height = view.bounds.height - insets.top - insets.bottom
        let highest = max(0, view.contentSize.height - height)
        let offset = PageGridGeometry.offset(centering: slot, in: 0...highest, viewHeight: height)
        view.setContentOffset(CGPoint(x: view.contentOffset.x, y: offset - insets.top), animated: false)
        return offset
    }
}

/// Finds the scroll view around the content it is the background of.
struct GridScrollFinder: UIViewRepresentable {
    let scroll: GridScroll
    /// The scroll view is there, with the content in it.
    let onFound: () -> Void

    func makeUIView(context: Context) -> Finder {
        let finder = Finder()
        finder.scroll = scroll
        finder.onFound = onFound
        finder.isUserInteractionEnabled = false
        return finder
    }

    func updateUIView(_ finder: Finder, context: Context) {}

    final class Finder: UIView {
        weak var scroll: GridScroll?
        var onFound: (() -> Void)?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil else { return }
            var parent = superview
            while let view = parent, !(view is UIScrollView) { parent = view.superview }
            scroll?.view = parent as? UIScrollView
            // Once this layout pass has given the content its size.
            DispatchQueue.main.async { [weak self] in self?.onFound?() }
        }
    }
}

/// What the touch on screen may still do, shared by the overview's gestures.
/// A plain reference: gestures read it, no view draws it.
@MainActor
final class OverviewTouch {
    /// Two fingers were down together: whatever they do, neither of them may
    /// tap, throw or pull anything, not even once the other has left. Holds
    /// until the next touch on an empty screen.
    var hadTwoFingers = false
    /// The card swipe under way set off on the card. SwiftUI hands a card
    /// touches from just beside it too, and those belong to the spaces.
    var swipeStartedOnCard = false
    /// The swiped card's cell where it rested when the swipe began: the
    /// close distance is read from it, not from the card on its way out.
    var swipeCell: CGRect?
    /// iOS 17: where the grid's swipe came down and whether that leads out of
    /// a group, read before the swipe has moved the card.
    var groupBack: (start: CGPoint, leadsOut: Bool)?
}

/// A card between the two layouts. Both its places are fixed; only the share
/// of the way is animated, so every card arrives in the same moment.
struct MorphingPageCard: View, Animatable {
    let tab: OpenTab
    let store: OpenPagesStore
    let splitLayout: SplitCardLayout
    let deckFrame: CGRect
    let slot: CGRect
    let cardSize: CGSize
    /// Cards from the deck's focus.
    let offset: CGFloat
    let isFrontCard: Bool
    /// 0 in the app switcher, 1 in the grid.
    var progress: CGFloat

    @Environment(\.colorScheme) private var scheme

    private var face: OpenTab { tab.face }

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    /// Off the deck's edge or under its pile, a card shows in the grid alone
    /// and comes and goes in its own cell.
    static func showsInDeck(offset: CGFloat) -> Bool { offset > -4.5 && offset < 2.5 }

    var body: some View {
        let t = progress
        let inDeck = Self.showsInDeck(offset: offset)
        let start = inDeck ? deckFrame : slot
        let rect = CGRect(
            x: start.minX + (slot.minX - start.minX) * t,
            y: start.minY + (slot.minY - start.minY) * t,
            width: start.width + (slot.width - start.width) * t,
            height: start.height + (slot.height - start.height) * t
        )
        // The page keeps its own shape; the cell only cuts off its foot. A
        // private page's eyes stay in the middle of what the card shows, and
        // both halves of a split fit into it.
        let pictureHeight = face.primary.model.isPrivate || face.isSplit
            ? rect.height
            : max(rect.height, rect.width * cardSize.height / max(cardSize.width, 1))
        let deckCorner = PageDeckGeometry.cornerRadius
        let corner = deckCorner + (OpenPagesOverview.gridCorner - deckCorner) * t
        let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)
        let deckShare = Double(min(1, max(0, 1 - t)))
        let gridShare = Double(min(1, max(0, t)))
        let place = CGSize(width: max(1, rect.width), height: max(1, rect.height))
        let width = tab.group == nil
            ? place.width
            : TabGroupHand(size: place, corner: corner, count: tab.members.count, gridShare: t).width
        return TabPicture(tab: face, store: store, splitLayout: splitLayout, corner: corner)
        .frame(width: face.fitsHand ? width : place.width, height: max(1, pictureHeight))
        .frame(height: place.height, alignment: .top)
        .frame(width: width, alignment: .leading)
        .overlay {
            Color.black
                .modifier(DeckCardDim(offset: offset, isDark: scheme == .dark))
                .opacity(deckShare)
        }
        .clipShape(shape)
        .overlay { TabGroupRing(color: tab.group?.color, shape: shape) }
        .overlay {
            if scheme == .dark {
                shape.strokeBorder(Color.white.opacity(0.14 * deckShare), lineWidth: 0.75)
            }
            shape.strokeBorder(Color.primary.opacity(0.08 * gridShare), lineWidth: 0.5)
        }
        .compositingGroup()
        .shadow(
            color: .black.opacity(0.26 * (tab.group == nil ? deckShare : 1)),
            radius: 14 - 8 * gridShare, x: -3 + gridShare, y: 0
        )
        .frame(width: place.width, height: place.height, alignment: .trailing)
        .background {
            if tab.group != nil {
                TabGroupFan(
                    tab: tab, store: store, splitLayout: splitLayout, size: place, corner: corner,
                    offset: offset * (1 - t), gridShare: t
                )
            }
        }
        // The names change places: the deck's above the card goes in the first
        // half of the way, the grid's below it comes in the second.
        .overlay(alignment: .topLeading) {
            if inDeck {
                OpenPageHeader(
                    tab: tab, cardWidth: cardSize.width, isFrontCard: isFrontCard, offset: offset, reveal: 1
                )
                    .scaleEffect(rect.width / max(cardSize.width, 1), anchor: .topLeading)
                    .opacity(max(0, 1 - Double(t) * 2.5))
            }
        }
        .overlay(alignment: .bottomLeading) {
            GridPageLabel(tab: tab)
                .frame(width: max(1, rect.width), alignment: .leading)
                .alignmentGuide(.bottom) { $0[.top] - PageGridGeometry.labelGap }
                .opacity(max(0, Double(t) * 2 - 1))
        }
        .position(x: rect.midX, y: rect.midY)
        .opacity(inDeck ? 1 : gridShare)
    }
}

extension View {
    /// Two fingers anywhere on the overview. `onChange` gets the fingers'
    /// spread and where they started; `onEnd` the spread and its speed, with a
    /// speed of nil when the system took the touches away.
    @ViewBuilder
    func tabLayoutPinch(
        touch: OverviewTouch,
        onChange: @escaping (_ magnification: CGFloat, _ start: CGPoint) -> Void,
        onEnd: @escaping (_ magnification: CGFloat, _ velocity: CGFloat?) -> Void
    ) -> some View {
        if #available(iOS 18.0, *) {
            gesture(TabLayoutPinchRecognizer(touch: touch, onChange: onChange, onEnd: onEnd))
        } else {
            modifier(TabLayoutMagnify(touch: touch, onChange: onChange, onEnd: onEnd))
        }
    }
}

/// A UIKit pinch, so it can run beside the grid's scrolling: a scroll view that
/// starts to scroll ends SwiftUI's own pinch.
@available(iOS 18.0, *)
private struct TabLayoutPinchRecognizer: UIGestureRecognizerRepresentable {
    let touch: OverviewTouch
    let onChange: (CGFloat, CGPoint) -> Void
    let onEnd: (CGFloat, CGFloat?) -> Void

    func makeUIGestureRecognizer(context: Context) -> FingerCountingPinch {
        let pinch = FingerCountingPinch()
        pinch.touch = touch
        pinch.delegate = context.coordinator
        return pinch
    }

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func handleUIGestureRecognizerAction(_ pinch: FingerCountingPinch, context: Context) {
        switch pinch.state {
        case .began:
            context.coordinator.start = context.converter.localLocation
            onChange(pinch.scale, context.coordinator.start)
        case .changed:
            // One finger left: its moves are no pinch any more.
            guard pinch.numberOfTouches > 1 else { return }
            onChange(pinch.scale, context.coordinator.start)
        case .ended: onEnd(pinch.scale, pinch.velocity.isFinite ? pinch.velocity : 0)
        case .cancelled, .failed: onEnd(pinch.scale, nil)
        default: break
        }
    }

    @MainActor
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var start: CGPoint = .zero

        func gestureRecognizer(
            _ gesture: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
        ) -> Bool { true }
    }
}

/// A pinch that also says when a second finger is down, long before the two
/// have moved far enough to be a pinch.
private final class FingerCountingPinch: UIPinchGestureRecognizer {
    weak var touch: OverviewTouch?

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        let down = event.allTouches?.filter { $0.phase != .ended && $0.phase != .cancelled } ?? touches
        touch?.hadTwoFingers = down.count > 1
        super.touchesBegan(touches, with: event)
    }
}

/// One finger moving sideways over the grid: where it came down, how far it
/// has gone since, and its speed, all on the screen's scale.
struct GridSidewaysPan {
    enum Phase { case began, moved, ended, cancelled }
    let phase: Phase
    let start: CGPoint
    let translation: CGSize
    let velocity: CGFloat
}

extension View {
    /// Sideways swipes over the grid. Nothing before iOS 18, where SwiftUI's
    /// own drags do it (see `dragBeforeIOS18`).
    @ViewBuilder
    func gridSidewaysPan(
        isEnabled: Bool,
        touch: OverviewTouch,
        action: @escaping (GridSidewaysPan) -> Void
    ) -> some View {
        if #available(iOS 18.0, *) {
            gesture(GridSidewaysPanRecognizer(isEnabled: isEnabled, touch: touch, action: action))
        } else {
            self
        }
    }

    /// A SwiftUI drag has no direction: one long first step of a quick flick
    /// up or down, and it has the touch before the grid can scroll. iOS 17 has
    /// nothing better.
    @ViewBuilder
    func dragBeforeIOS18(_ drag: some Gesture, including mask: GestureMask = .all) -> some View {
        if #available(iOS 18.0, *) {
            self
        } else {
            simultaneousGesture(drag, including: mask)
        }
    }
}

/// A UIKit pan that only ever begins sideways, so up and down stay the grid's,
/// however quick.
@available(iOS 18.0, *)
private struct GridSidewaysPanRecognizer: UIGestureRecognizerRepresentable {
    let isEnabled: Bool
    let touch: OverviewTouch
    let action: (GridSidewaysPan) -> Void

    func makeUIGestureRecognizer(context: Context) -> SidewaysPan {
        let pan = SidewaysPan()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        pan.isEnabled = isEnabled
        context.coordinator.touch = touch
        return pan
    }

    func updateUIGestureRecognizer(_ pan: SidewaysPan, context: Context) {
        if pan.isEnabled != isEnabled { pan.isEnabled = isEnabled }
    }

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func handleUIGestureRecognizerAction(_ pan: SidewaysPan, context: Context) {
        let phase: GridSidewaysPan.Phase
        switch pan.state {
        case .began: phase = .began
        case .changed: phase = .moved
        case .ended: phase = .ended
        case .cancelled: phase = .cancelled
        default: return
        }
        let travel = pan.travel
        if phase == .began {
            let now = context.converter.localLocation
            context.coordinator.start = CGPoint(x: now.x - travel.width, y: now.y - travel.height)
        }
        action(GridSidewaysPan(
            phase: phase,
            start: context.coordinator.start,
            translation: travel,
            velocity: pan.velocity(in: nil).x
        ))
    }

    @MainActor
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var start: CGPoint = .zero
        weak var touch: OverviewTouch?

        func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
            guard let pan = gesture as? SidewaysPan, touch?.hadTwoFingers != true else { return false }
            let travel = pan.travel
            return abs(travel.width) > abs(travel.height) * 1.2
        }

        /// Either this or the scrolling, never both.
        func gestureRecognizer(
            _ gesture: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
        ) -> Bool { !(other is UIPanGestureRecognizer) }
    }
}

/// A pan that knows where its finger came down, before any of the way a pan
/// needs to begin. Read in the window: the browser card moves under the finger
/// while the spaces come in.
private final class SidewaysPan: UIPanGestureRecognizer {
    private var down: CGPoint = .zero

    var travel: CGSize {
        let now = location(in: nil)
        return CGSize(width: now.x - down.x, height: now.y - down.y)
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        if numberOfTouches == 0, let first = touches.first { down = first.location(in: nil) }
        super.touchesBegan(touches, with: event)
    }
}

/// iOS 17: SwiftUI's own pinch. It only tells of two fingers once they pinch.
private struct TabLayoutMagnify: ViewModifier {
    let touch: OverviewTouch
    let onChange: (CGFloat, CGPoint) -> Void
    let onEnd: (CGFloat, CGFloat?) -> Void
    @GestureState private var pinching = false
    @State private var ended = true
    @State private var last: CGFloat = 1

    func body(content: Content) -> some View {
        content
            .simultaneousGesture(
                MagnifyGesture()
                    .updating($pinching) { _, pinching, _ in pinching = true }
                    .onChanged { value in
                        ended = false
                        touch.hadTwoFingers = true
                        last = value.magnification
                        onChange(value.magnification, value.startLocation)
                    }
                    .onEnded { value in
                        ended = true
                        release()
                        onEnd(value.magnification, value.velocity)
                    }
            )
            // A cancelled pinch only resets its gesture state.
            .onChange(of: pinching) { _, pinching in
                guard !pinching, !ended else { return }
                ended = true
                release()
                onEnd(last, nil)
            }
    }

    /// The fingers leave one after the other; the last one is off by then.
    private func release() {
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(350))
            if ended { touch.hadTwoFingers = false }
        }
    }
}
