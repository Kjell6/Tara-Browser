import SwiftUI
import UIKit

/// The split view's few new user-facing texts, in one place until approved.
enum SplitViewText {
    static let splitView = "Split View"
    static let searchPlaceholder = "Search…"
    static let swap = "Swap"
    static let equalSize = "Equal Size"
    static let separateTabs = "Separate Tabs"
    static let openInSplitView = "Open in Split View"
    static let handle = "Split handle"
}

/// The split's measurements and motion values, kept apart from the views.
enum SplitStyle {
    /// Black between the two pages.
    static let gap: CGFloat = 14
    /// Where the two pages meet, before scaling to a card.
    static let innerCorner: CGFloat = 36
    /// The handle's pill while resting and under a finger.
    static let handleThickness: CGFloat = 5
    static let handleRestLength: CGFloat = 40
    static let handleDragLength: CGFloat = 56
    /// How far the handle's touch target reaches across the split line, into
    /// both pages, and along the screen's full span. 52 pt leaves a touch
    /// starting 15 pt beyond the 14 pt gap comfortably inside the target.
    static let handleHitSpan: CGFloat = 52
    /// Past this share the squeezed pane resists and counts towards closing.
    static let minRatio: CGFloat = 0.2
    /// Finger travel past the smallest size that arms the pull shut.
    static let closeTravel: CGFloat = 60
    /// What pulling a pane shut does: separate the two tabs, or close the
    /// squeezed one.
    static let pullShutCloses = false
    /// Finger travel before a touch on the handle counts as a drag, and how
    /// much more it must run along the gap than across it to pull the tabs
    /// apart instead of resizing them.
    static let dragSlop: CGFloat = 6
    static let sideDominance: CGFloat = 1.3
    /// Finger travel along the gap that arms separating the tabs.
    static let sideTravel: CGFloat = 70
    static let sideArmedScale: CGFloat = 0.96
    /// Only this share of extra travel moves the handle, up to the cap.
    static let overshootGive: CGFloat = 0.25
    static let overshootCap: CGFloat = 40
    /// Where the handle settles on release when close enough.
    static let snapStops: [CGFloat] = [1 / 3, 0.5, 2 / 3]
    static let snapDistance: CGFloat = 0.05
    /// The active pane's outline.
    static let outlineWidth: CGFloat = 1.5
    static let outlineOpacity: Double = 0.22
    /// How the squeezed pane darkens, blurs and shrinks.
    static let closeDim: Double = 0.4
    static let closeArmedDim: Double = 0.62
    static let closeBlur: CGFloat = 4
    static let closeArmedBlur: CGFloat = 10
    static let closeScale: CGFloat = 0.04
    static let closeArmedScale: CGFloat = 0.9
    /// The corner a grid card has.
    static let cardOuterCorner: CGFloat = 16

    /// The panes' corners in a split: the display's where a pane meets the
    /// screen edge, `innerCorner` where the two panes meet. A pane growing
    /// into the whole screen gives all four corners up to square.
    @MainActor
    static func paneRadii(side: SplitPane, sideBySide: Bool, expansion: CGFloat = 0) -> SplitPaneRadii {
        let screen = DisplayCorners.radius
        let inner = innerCorner
        let base: SplitPaneRadii
        switch (side, sideBySide) {
        case (.first, false):
            base = SplitPaneRadii(
                topLeading: screen, bottomLeading: inner,
                bottomTrailing: inner, topTrailing: screen
            )
        case (.second, false):
            base = SplitPaneRadii(
                topLeading: inner, bottomLeading: screen,
                bottomTrailing: screen, topTrailing: inner
            )
        case (.first, true):
            base = SplitPaneRadii(
                topLeading: screen, bottomLeading: screen,
                bottomTrailing: inner, topTrailing: inner
            )
        case (.second, true):
            base = SplitPaneRadii(
                topLeading: inner, bottomLeading: inner,
                bottomTrailing: screen, topTrailing: screen
            )
        }
        let t = min(1, max(0, expansion))
        guard t > 0 else { return base }
        return SplitPaneRadii(
            topLeading: base.topLeading * (1 - t),
            bottomLeading: base.bottomLeading * (1 - t),
            bottomTrailing: base.bottomTrailing * (1 - t),
            topTrailing: base.topTrailing * (1 - t)
        )
    }
}

/// A pane's four corners, interpolated on its way into the whole screen.
struct SplitPaneRadii: Equatable {
    var topLeading: CGFloat
    var bottomLeading: CGFloat
    var bottomTrailing: CGFloat
    var topTrailing: CGFloat

    func mixed(with other: SplitPaneRadii, _ t: CGFloat) -> SplitPaneRadii {
        SplitPaneRadii(
            topLeading: topLeading + (other.topLeading - topLeading) * t,
            bottomLeading: bottomLeading + (other.bottomLeading - bottomLeading) * t,
            bottomTrailing: bottomTrailing + (other.bottomTrailing - bottomTrailing) * t,
            topTrailing: topTrailing + (other.topTrailing - topTrailing) * t
        )
    }

    var shape: SplitPaneOutline {
        SplitPaneOutline(
            topLeading: topLeading, bottomLeading: bottomLeading,
            bottomTrailing: bottomTrailing, topTrailing: topTrailing
        )
    }
}

struct SplitPaneOutline: Shape {
    var topLeading: CGFloat
    var bottomLeading: CGFloat
    var bottomTrailing: CGFloat
    var topTrailing: CGFloat

    func path(in rect: CGRect) -> Path {
        UnevenRoundedRectangle(
            topLeadingRadius: topLeading, bottomLeadingRadius: bottomLeading,
            bottomTrailingRadius: bottomTrailing, topTrailingRadius: topTrailing,
            style: .continuous
        ).path(in: rect)
    }
}

/// One step of the handle's drag, as plain numbers.
struct SplitHandleDrag: Equatable {
    var ratio: CGFloat
    var closingPane: SplitPane?
    var closeProgress: CGFloat
    var armed: Bool

    /// Between the smallest shares the handle follows the finger. Past them
    /// the squeezed pane resists, and the pull counts towards closing it.
    static func compute(rawRatio: CGFloat, usable: CGFloat) -> SplitHandleDrag {
        guard usable > 0 else {
            return SplitHandleDrag(
                ratio: min(max(rawRatio, SplitStyle.minRatio), 1 - SplitStyle.minRatio),
                closingPane: nil, closeProgress: 0, armed: false
            )
        }
        let minR = SplitStyle.minRatio
        let maxR = 1 - minR
        var side: SplitPane?
        var overshoot: CGFloat = 0
        if rawRatio < minR {
            side = .first
            overshoot = (minR - rawRatio) * usable
        } else if rawRatio > maxR {
            side = .second
            overshoot = (rawRatio - maxR) * usable
        }
        let give = min(overshoot * SplitStyle.overshootGive, SplitStyle.overshootCap) / usable
        let ratio: CGFloat
        if side == .first {
            ratio = minR - give
        } else if side == .second {
            ratio = maxR + give
        } else {
            ratio = rawRatio
        }
        let progress = min(overshoot / SplitStyle.closeTravel, 1)
        return SplitHandleDrag(
            ratio: ratio,
            closingPane: side,
            closeProgress: progress,
            armed: progress >= 1
        )
    }

    /// Clamps to the pane's shares and lands on a third, a half or two thirds
    /// when the handle is close enough.
    static func snap(_ ratio: CGFloat) -> CGFloat {
        let clamped = min(max(ratio, SplitStyle.minRatio), 1 - SplitStyle.minRatio)
        let near = SplitStyle.snapStops.min {
            abs($0 - clamped) < abs($1 - clamped)
        } ?? clamped
        return abs(near - clamped) < SplitStyle.snapDistance ? near : clamped
    }
}

/// Which way a drag on the handle goes, settled once it leaves the slop.
enum SplitHandleAxis: Equatable {
    /// Across the gap, from pane to pane: resizes.
    case resize
    /// Along the gap: pulls the two tabs apart.
    case pullApart

    /// Nil while the finger has not moved far enough to tell.
    static func of(_ translation: CGSize, sideBySide: Bool) -> SplitHandleAxis? {
        guard hypot(translation.width, translation.height) >= SplitStyle.dragSlop else { return nil }
        let across = abs(sideBySide ? translation.width : translation.height)
        let along = abs(sideBySide ? translation.height : translation.width)
        return along > across * SplitStyle.sideDominance ? .pullApart : .resize
    }

    /// Where the drag takes hold: the point its slop was used up. The first
    /// step to get here can be long, a quick flick or a frame that came late,
    /// and the handle follows all of it.
    static func origin(of translation: CGSize) -> CGSize {
        let reach = hypot(translation.width, translation.height)
        guard reach > SplitStyle.dragSlop else { return translation }
        let share = SplitStyle.dragSlop / reach
        return CGSize(width: translation.width * share, height: translation.height * share)
    }
}

/// One step of pulling the two tabs apart along the gap.
struct SplitSidePull: Equatable {
    /// How far the handle goes with the finger. Each pane moves half of it,
    /// the first with the finger and the second against it.
    var distance: CGFloat
    var armed: Bool

    static func compute(travel: CGFloat) -> SplitSidePull {
        let reach = abs(travel)
        let extra = max(0, reach - SplitStyle.sideTravel)
        let give = min(extra * SplitStyle.overshootGive, SplitStyle.overshootCap)
        let distance = min(reach, SplitStyle.sideTravel) + give
        return SplitSidePull(
            distance: travel < 0 ? -distance : distance,
            armed: reach >= SplitStyle.sideTravel
        )
    }
}

/// The split's geometry at one moment: where the two panes, the gap and the
/// handle sit in the screen's own coordinates.
struct SplitGeometry {
    let size: CGSize
    let ratio: CGFloat
    let sideBySide: Bool
    let gap: CGFloat
    /// The pane on its way into (or out of) the whole screen, and how far.
    var morphPane: SplitPane? = nil
    var morphProgress: CGFloat = 0
    /// Where a pane sits when it is the whole page: the page's full visible
    /// rect, inside the side safe-area strips sideways.
    var morphTarget: CGRect = .zero

    var usable: CGFloat { max(0, (sideBySide ? size.width : size.height) - gap) }
    var firstLength: CGFloat { usable * min(max(ratio, 0), 1) }
    var secondLength: CGFloat { max(0, usable - firstLength) }

    private func splitFrame(_ side: SplitPane) -> CGRect {
        if sideBySide {
            return side == .first
                ? CGRect(x: 0, y: 0, width: firstLength, height: size.height)
                : CGRect(x: firstLength + gap, y: 0, width: secondLength, height: size.height)
        }
        return side == .first
            ? CGRect(x: 0, y: 0, width: size.width, height: firstLength)
            : CGRect(x: 0, y: firstLength + gap, width: size.width, height: secondLength)
    }

    func paneFrame(_ side: SplitPane) -> CGRect {
        let base = splitFrame(side)
        guard let morphPane, side == morphPane, morphTarget.width > 0, morphProgress > 0 else {
            return base
        }
        let t = min(1, max(0, morphProgress))
        return CGRect(
            x: base.minX + (morphTarget.minX - base.minX) * t,
            y: base.minY + (morphTarget.minY - base.minY) * t,
            width: base.width + (morphTarget.width - base.width) * t,
            height: base.height + (morphTarget.height - base.height) * t
        )
    }

    /// The gap between the two pages.
    var handleFrame: CGRect {
        sideBySide
            ? CGRect(x: firstLength, y: 0, width: gap, height: size.height)
            : CGRect(x: 0, y: firstLength, width: size.width, height: gap)
    }

    /// The handle's touch target: at least 44 pt across the split line and
    /// the full span of the screen, reaching a little way into both pages.
    var handleHitFrame: CGRect {
        let span = max(gap, SplitStyle.handleHitSpan)
        if sideBySide {
            let center = firstLength + gap / 2
            return CGRect(x: center - span / 2, y: 0, width: span, height: size.height)
        }
        let center = firstLength + gap / 2
        return CGRect(x: 0, y: center - span / 2, width: size.width, height: span)
    }

    func pane(at point: CGPoint) -> SplitPane? {
        let first = paneFrame(.first)
        let second = paneFrame(.second)
        if first.contains(point) { return .first }
        if second.contains(point) { return .second }
        return nil
    }
}

/// A drag on the address pill beside the gap, handed on to the handle.
enum SplitPillDrag: Equatable {
    /// How far the finger is from where it came down.
    case moved(CGSize)
    /// Lifted there: the last stretch can come together with the lift.
    case ended(CGSize)
    case cancelled
}

/// The split's live state, shared by the panes, the handle and the browser's
/// chrome placement. One controller lives in the browser view.
@MainActor
@Observable
final class SplitController {
    /// A drag under way on the upper half's pill; the handle follows it.
    var pillDrag: SplitPillDrag?
    /// The handle's current place. During a drag this includes the resisted
    /// overshoot; otherwise it is the split's saved ratio.
    var ratio: CGFloat = 0.5
    var dragging = false
    var dragStartRatio: CGFloat = 0.5
    var closingPane: SplitPane?
    var closeProgress: CGFloat = 0
    var armed = false
    /// The release has gone past arming: the squeezed pane slides shut.
    var closing = false
    var closeShut: CGFloat = 0
    /// What the drag in progress does; nil until the finger leaves the slop.
    @ObservationIgnored var axis: SplitHandleAxis?
    /// Where the finger was when the axis was settled, so nothing jumps.
    @ObservationIgnored var dragOrigin: CGSize = .zero
    /// The handle's way along the gap while the tabs are pulled apart.
    private(set) var sidePull: CGFloat = 0
    private(set) var sideArmed = false
    /// Full-screen size the split covers, in screen points.
    var size: CGSize = .zero
    var sideBySide = false
    /// The ratio the pages keep their layout size at while the handle is
    /// dragged or settling. Nil when the pages fill their live pane frames.
    private(set) var contentRatio: CGFloat?
    private var contentEpoch = 0

    func reset(ratio: CGFloat) {
        self.ratio = ratio
        dragging = false
        dragStartRatio = ratio
        closingPane = nil
        closeProgress = 0
        armed = false
        closing = false
        closeShut = 0
        axis = nil
        endSidePull()
        contentEpoch += 1
        contentRatio = nil
    }

    func beginDrag() {
        dragStartRatio = ratio
        dragging = true
        closingPane = nil
        closeProgress = 0
        armed = false
        closing = false
        closeShut = 0
        contentEpoch += 1
        contentRatio = dragStartRatio
    }

    /// Keeps the pages laid out at this ratio while the split settles onto it.
    @discardableResult
    func freezeContent(at ratio: CGFloat) -> Int {
        contentEpoch += 1
        contentRatio = ratio
        return contentEpoch
    }

    func endContentFreeze(_ epoch: Int) {
        guard contentEpoch == epoch else { return }
        contentRatio = nil
    }

    func apply(_ state: SplitHandleDrag) {
        ratio = state.ratio
        closingPane = state.closingPane
        closeProgress = state.closeProgress
        let wasArmed = armed
        armed = state.armed
        if armed != wasArmed {
            UIImpactFeedbackGenerator(style: armed ? .rigid : .light).impactOccurred()
        }
    }

    func apply(_ pull: SplitSidePull) {
        sidePull = pull.distance
        guard sideArmed != pull.armed else { return }
        sideArmed = pull.armed
        UIImpactFeedbackGenerator(style: sideArmed ? .rigid : .light).impactOccurred()
    }

    func endSidePull() {
        sidePull = 0
        sideArmed = false
    }

    /// How far a pane has moved along the gap. While the tabs separate, the
    /// pane that stays comes back into place and the other leaves the screen.
    func pullOffset(_ side: SplitPane, staying: SplitPane?, progress: CGFloat) -> CGSize {
        guard sidePull != 0 else { return .zero }
        let pulled = (side == .first ? sidePull : -sidePull) / 2
        let offset: CGFloat
        if let staying, side != staying {
            let span = sideBySide ? size.height : size.width
            offset = pulled + ((pulled < 0 ? -span : span) - pulled) * progress
        } else {
            offset = pulled * (1 - (staying == nil ? 0 : progress))
        }
        return sideBySide ? CGSize(width: 0, height: offset) : CGSize(width: offset, height: 0)
    }

    /// How far a pane being pulled shut has darkened, blurred and shrunk.
    func squeeze(_ side: SplitPane) -> (dim: Double, blur: CGFloat, scale: CGFloat)? {
        guard closingPane == side else { return nil }
        return armed
            ? (SplitStyle.closeArmedDim, SplitStyle.closeArmedBlur, SplitStyle.closeArmedScale)
            : (
                SplitStyle.closeDim * Double(closeProgress), SplitStyle.closeBlur * closeProgress,
                1 - SplitStyle.closeScale * closeProgress
            )
    }

    func beginClosing() {
        guard let pane = closingPane else { return }
        closing = true
        dragging = false
        contentEpoch += 1
        contentRatio = nil
        // Keep `closingPane` so its dim and blur stay through the slide.
        _ = pane
    }

    func finishClosing() {
        closing = false
        dragging = false
        closingPane = nil
        closeProgress = 0
        armed = false
        closeShut = 0
        endSidePull()
        contentEpoch += 1
        contentRatio = nil
    }

    var geometry: SplitGeometry {
        let gap = SplitStyle.gap * (1 - closeShut)
        return SplitGeometry(size: size, ratio: ratio, sideBySide: sideBySide, gap: gap)
    }
}

/// One page as it looked just before Swap.
struct SplitSwapPicture {
    var image: UIImage?
    /// The page in its new pane, taking over in flight: another height can
    /// lay a page out anew, and that must not show after the landing.
    var settled: UIImage?
    /// The page's own color, for where the picture does not reach.
    var color: Color
    /// Where its web view was on screen, and where it is after the swap.
    var from: CGRect
    var to: CGRect
    /// How far the swap moved the page's content inside its web view: a page
    /// at its top starts below the status bar only in the upper pane.
    var shift: CGFloat = 0
}

/// Both pages just before Swap, by the pane each one leaves. The pictures
/// fly; the live pages change places unseen underneath.
struct SplitSwapSnapshot {
    /// The pictures belong to this split and show over no other.
    let splitID: String
    var first: SplitSwapPicture
    var second: SplitSwapPicture
    /// The pane whose page leaps over the other one.
    var leaper: SplitPane
    /// Reduce Motion: the old pictures only fade out where they are.
    var fadesOnly = false
}

/// Swap's choreography at one moment, `t` running evenly from 0 to 1: the
/// leaping page ducks, jumps over the other one and lands with a bounce,
/// while the other one shrinks back and slides through underneath.
struct SplitSwapLeap: Equatable {
    static let duration: TimeInterval = 0.44
    /// When the page touches down.
    static let landing: Double = 0.57

    struct Pose: Equatable {
        /// The way from the old pane to the new one, 0 to 1.
        var travel: CGFloat = 0
        /// Landing bounce along the travel, as a share of the screen.
        var bounce: CGFloat = 0
        /// The arc out to the side, 0 to 1.
        var arc: CGFloat = 0
        var scale: CGFloat = 1
        /// Degrees in the screen's plane and into its depth.
        var tilt: Double = 0
        var pitch: Double = 0
        var dim: Double = 0
    }

    var leaper: Pose
    var other: Pose
    var handleScale: CGFloat
    /// The pictures give way to the live pages once everything is at rest.
    var opacity: Double

    init(_ time: CGFloat) {
        let t = min(1, max(0, Double(time)))
        func smooth(_ x: Double) -> Double {
            let x = min(1, max(0, x))
            return x * x * (3 - 2 * x)
        }
        func bump(_ from: Double, _ to: Double) -> Double {
            t <= from || t >= to ? 0 : sin(.pi * (t - from) / (to - from))
        }
        let run = min(1, max(0, (t - 0.05) / 0.55))
        let air = bump(0.05, 0.62)
        let since = t - Self.landing
        let land = since > 0 ? exp(-since * 12) * sin(since * 22) : 0
        let behind = bump(0, 0.64)
        leaper = Pose(
            travel: smooth(run), bounce: land * 0.016, arc: air,
            scale: 1 - 0.05 * bump(0, 0.14) + 0.07 * air - 0.05 * land,
            tilt: 5 * air, pitch: 13 * sin(run * .pi * 2)
        )
        other = Pose(
            travel: smooth((t - 0.03) / 0.55), bounce: land * 0.012,
            scale: 1 - 0.2 * behind - 0.03 * land, dim: 0.5 * behind
        )
        handleScale = max(0, (1 - 1.6 * air) * (1 + 0.35 * land))
        opacity = 1 - smooth((t - 0.86) / 0.14)
    }
}

/// The split between the whole screen and its card, in the screen's own
/// points. One calculation for the live pages in flight and for the card's
/// picture, so the two lie exactly on each other where one takes over.
struct SplitCardLayout: Equatable {
    /// The whole screen, safe areas included: what the split covers.
    let screen: CGSize
    /// The strips a page keeps out of and a card does not show.
    var top: CGFloat
    var leading: CGFloat
    var trailing: CGFloat
    /// The screen decides; a card narrowed to a group's hand keeps it.
    let sideBySide: Bool

    init(screen: CGSize, top: CGFloat, leading: CGFloat, trailing: CGFloat, sideBySide: Bool? = nil) {
        self.screen = screen
        self.top = top
        self.leading = leading
        self.trailing = trailing
        self.sideBySide = sideBySide ?? (screen.width > screen.height)
    }

    /// The part of the screen a card is a picture of.
    var page: CGRect {
        CGRect(
            x: leading, y: top,
            width: max(1, screen.width - leading - trailing),
            height: max(1, screen.height - top)
        )
    }

    /// The same layout for a card narrower than the page, as in a group's
    /// hand: both halves give up width, so the split still fills the card's
    /// height and none of it is cut off.
    func narrowed(to cardSize: CGSize) -> SplitCardLayout {
        let strips = leading + trailing
        let width = max(1, page.height * cardSize.width / max(cardSize.height, 1))
        guard width < page.width else { return self }
        return SplitCardLayout(
            screen: CGSize(width: width + strips, height: screen.height),
            top: top, leading: leading, trailing: trailing, sideBySide: sideBySide
        )
    }

    struct Frames: Equatable {
        var visible: CGRect
        var first: CGRect
        var second: CGRect
    }

    /// `lift` 0 is the whole screen, 1 the card, which leaves the safe-area
    /// strips out. `cut` is what a grid cell takes off the bottom: both halves
    /// give up the same share, so the second one never vanishes.
    func frames(ratio: CGFloat, lift: CGFloat, cut: CGFloat = 0) -> Frames {
        let gap = SplitStyle.gap
        let x = leading * lift
        let y = top * lift
        let maxX = screen.width - trailing * lift
        let maxY = max(y, screen.height - cut)
        let visible = CGRect(x: x, y: y, width: max(0, maxX - x), height: maxY - y)
        if sideBySide {
            let middle = (screen.width - gap) * ratio
            return Frames(
                visible: visible,
                first: CGRect(x: x, y: y, width: max(0, middle - x), height: visible.height),
                second: CGRect(x: middle + gap, y: y, width: max(0, maxX - middle - gap), height: visible.height)
            )
        }
        let whole = max(1, page.height - gap)
        let share = max(0, whole - cut) / whole
        let middle = top + max(0, (screen.height - gap) * ratio - top) * share
        return Frames(
            visible: visible,
            first: CGRect(x: x, y: y, width: visible.width, height: max(0, middle - y)),
            second: CGRect(x: x, y: middle + gap, width: visible.width, height: max(0, maxY - middle - gap))
        )
    }

    /// The outer corners meet the display on screen and the card's own curve
    /// once lifted; the inner ones stay.
    func radii(side: SplitPane, outer: CGFloat, inner: CGFloat) -> SplitPaneRadii {
        switch (side, sideBySide) {
        case (.first, false):
            SplitPaneRadii(topLeading: outer, bottomLeading: inner, bottomTrailing: inner, topTrailing: outer)
        case (.second, false):
            SplitPaneRadii(topLeading: inner, bottomLeading: outer, bottomTrailing: outer, topTrailing: inner)
        case (.first, true):
            SplitPaneRadii(topLeading: outer, bottomLeading: outer, bottomTrailing: inner, topTrailing: inner)
        case (.second, true):
            SplitPaneRadii(topLeading: inner, bottomLeading: inner, bottomTrailing: outer, topTrailing: outer)
        }
    }
}

/// Both pages of a split as one card, on black: in the deck, in the grid, on
/// the way back to the screen, and beside another tab while the bar is swiped.
struct SplitCardContent: View, Animatable {
    let tab: OpenTab
    let store: OpenPagesStore
    let split: OpenSplit
    let layout: SplitCardLayout
    /// The card's corner, in the card's own points.
    let corner: CGFloat
    /// 1 is the card grown back to the whole screen. It then reaches past its
    /// own bounds into the safe-area strips, as the live split does.
    var expansion: CGFloat = 0
    /// False where the caller loads and drops the pictures itself, as the deck does.
    var loadsPictures = true

    var animatableData: CGFloat {
        get { expansion }
        set { expansion = newValue }
    }

    var body: some View {
        GeometryReader { proxy in
            let layout = layout.narrowed(to: proxy.size)
            let page = layout.page
            let scale = proxy.size.width / page.width
            let grown = min(1, max(0, expansion))
            let cut = max(0, page.height - proxy.size.height / max(scale, 0.01))
            let frames = layout.frames(ratio: split.ratio, lift: 1 - grown, cut: cut)
            let outer = corner + (DisplayCorners.radius * scale - corner) * grown
            let inner = SplitStyle.innerCorner * scale
            let place = { (rect: CGRect) in
                CGRect(
                    x: (rect.minX - page.minX) * scale, y: (rect.minY - page.minY) * scale,
                    width: rect.width * scale, height: rect.height * scale
                )
            }
            let whole = place(frames.visible)
            let gap = CGRect(
                x: layout.sideBySide ? frames.first.maxX : frames.visible.minX,
                y: layout.sideBySide ? frames.visible.minY : frames.first.maxY,
                width: layout.sideBySide ? SplitStyle.gap : frames.visible.width,
                height: layout.sideBySide ? frames.visible.height : SplitStyle.gap
            )
            let handle = place(gap)
            ZStack(alignment: .topLeading) {
                RoundedRectangle(cornerRadius: outer, style: .continuous)
                    .fill(Color.black)
                    .frame(width: whole.width, height: whole.height)
                    .offset(x: whole.minX, y: whole.minY)
                half(
                    tab.pages[0], frame: place(frames.first), side: .first,
                    outer: outer, inner: inner,
                    top: layout.top * grown * scale,
                    leading: layout.sideBySide ? layout.leading * grown * scale : 0,
                    trailing: 0
                )
                half(
                    tab.pages[1], frame: place(frames.second), side: .second,
                    outer: outer, inner: inner,
                    top: layout.sideBySide ? layout.top * grown * scale : 0,
                    leading: 0,
                    trailing: layout.sideBySide ? layout.trailing * grown * scale : 0
                )
                Capsule()
                    .fill(Color.white.opacity(0.5 * Double(grown)))
                    .frame(
                        width: (layout.sideBySide ? SplitStyle.handleThickness : SplitStyle.handleRestLength) * scale,
                        height: (layout.sideBySide ? SplitStyle.handleRestLength : SplitStyle.handleThickness) * scale
                    )
                    .position(x: handle.midX, y: handle.midY)
            }
        }
        .task {
            guard loadsPictures else { return }
            for page in tab.pages where !Task.isCancelled { await store.loadShot(of: page) }
        }
    }

    /// One page's picture at the top of its pane, under the strip its color
    /// fills. A pane shorter than the picture shows its top.
    private func half(
        _ page: OpenPage, frame: CGRect, side: SplitPane, outer: CGFloat, inner: CGFloat,
        top: CGFloat, leading: CGFloat, trailing: CGFloat
    ) -> some View {
        ZStack {
            if page.model.isPrivate {
                PrivatePageCover()
            } else {
                SplitPaneColor(page: page)
                OpenPageShot(page: page, store: store)
                    .padding(.top, top)
                    .padding(.leading, leading)
                    .padding(.trailing, trailing)
            }
        }
        .frame(width: max(0, frame.width), height: max(0, frame.height))
        .clipShape(layout.radii(side: side, outer: outer, inner: inner).shape)
        .offset(x: frame.minX, y: frame.minY)
    }
}

/// A page's own color, as its split pane wears it.
private struct SplitPaneColor: View {
    let page: OpenPage
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        page.model.themeColor ?? Palette.background(page.model.isPrivate ? .dark : scheme)
    }
}

/// The live split on its way to its card (see `PageCardPose`).
struct SplitFlight: Equatable {
    /// 0 is the whole screen, 1 the card.
    var lift: CGFloat
    /// What a grid cell cuts off the bottom, in screen points.
    var cut: CGFloat
    /// The card's corner, in screen points.
    var corner: CGFloat
    /// How far a private page's cover has come over it.
    var cover: Double
}

/// A pane's outline inside its own, unchanged frame: in flight the pane shows
/// less of its page, and the page itself is never laid out again.
private struct SplitPaneWindow: Shape {
    var rect: CGRect?
    var radii: SplitPaneRadii

    func path(in bounds: CGRect) -> Path {
        radii.shape.path(in: rect ?? bounds)
    }
}

/// Swap on screen: the two page pictures change places over the live pages,
/// which have already done so. A view of its own, so that only the pictures
/// are laid out anew on each frame.
private struct SplitSwapFlight: View, Animatable {
    let snapshot: SplitSwapSnapshot
    let size: CGSize
    let geo: SplitGeometry
    var progress: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        // Standing still, the old pictures just fade.
        let leap = SplitSwapLeap(snapshot.fadesOnly ? 0 : progress)
        ZStack(alignment: .topLeading) {
            Color.black
            Capsule()
                .fill(Color.white.opacity(0.5))
                .frame(
                    width: geo.sideBySide ? SplitStyle.handleThickness : SplitStyle.handleRestLength,
                    height: geo.sideBySide ? SplitStyle.handleRestLength : SplitStyle.handleThickness
                )
                .scaleEffect(leap.handleScale)
                .position(x: geo.handleFrame.midX, y: geo.handleFrame.midY)
            picture(snapshot.leaper == .first ? .second : .first, pose: leap.other)
            picture(snapshot.leaper, pose: leap.leaper)
        }
        .frame(width: size.width, height: size.height)
        .compositingGroup()
        .opacity(snapshot.fadesOnly ? 1 - Double(progress) : leap.opacity)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func picture(_ side: SplitPane, pose: SplitSwapLeap.Pose) -> some View {
        let page = side == .first ? snapshot.first : snapshot.second
        let target: SplitPane = side == .first ? .second : .first
        let old = geo.paneFrame(side)
        let new = geo.paneFrame(target)
        let t = pose.travel
        func mix(_ a: CGFloat, _ b: CGFloat) -> CGFloat { a + (b - a) * t }
        let width = max(0, mix(old.width, new.width))
        let height = max(0, mix(old.height, new.height))
        let shape = SplitStyle.paneRadii(side: side, sideBySide: geo.sideBySide)
            .mixed(with: SplitStyle.paneRadii(side: target, sideBySide: geo.sideBySide), t)
            .shape
        let along: CGFloat = (side == .first ? 1 : -1) * pose.bounce
        let x = mix(old.midX, new.midX)
            + (geo.sideBySide ? along * size.width : pose.arc * size.width * 0.08)
        let y = mix(old.midY, new.midY)
            + (geo.sideBySide ? -pose.arc * size.height * 0.09 : along * size.height)
        // The other way round the page leans and pitches the other way.
        let way: Double = (side == .first ? 1 : -1) * (geo.sideBySide ? -1 : 1)
        return ZStack(alignment: .topLeading) {
            page.color
            if let image = page.image {
                Image(uiImage: image)
                    .resizable()
                    .frame(
                        width: max(0, mix(page.from.width, page.to.width)),
                        height: max(0, page.from.height * mix(1, page.to.width / max(1, page.from.width)))
                    )
                    .offset(
                        x: mix(page.from.minX - old.minX, page.to.minX - new.minX),
                        y: mix(page.from.minY - old.minY, page.to.minY - new.minY + page.shift)
                    )
            }
            if let settled = page.settled {
                Image(uiImage: settled)
                    .resizable()
                    .frame(
                        width: max(0, mix(page.from.width, page.to.width)),
                        height: max(0, page.to.height * mix(page.from.width / max(1, page.to.width), 1))
                    )
                    .offset(
                        x: mix(page.from.minX - old.minX, page.to.minX - new.minX),
                        y: page.to.minY - new.minY
                    )
                    .transition(.opacity)
            }
            Color.black.opacity(pose.dim)
        }
        .frame(width: width, height: height, alignment: .topLeading)
        .clipShape(shape)
        .background {
            shape.fill(Color.black)
                .shadow(color: .black.opacity(0.6 * Double(pose.arc)), radius: 26 * pose.arc, y: 18 * pose.arc)
        }
        .scaleEffect(pose.scale)
        .rotation3DEffect(
            .degrees(-pose.pitch * way),
            axis: geo.sideBySide ? (x: 0, y: 1, z: 0) : (x: 1, y: 0, z: 0),
            perspective: 0.3
        )
        .rotationEffect(.degrees(pose.tilt * way))
        .position(x: x, y: y)
    }
}

/// The real split: two real pages, the gap and its handle, the drag that
/// resizes or closes a pane, and (for a split being started) the picker in
/// the second pane. It fills the screen; the browser's chrome sits over the
/// active pane from outside.
struct SplitView<Pane: View, Picker: View>: View, Animatable {
    let pages: OpenPagesStore
    let first: OpenPage
    let second: OpenPage?
    let split: OpenSplit?
    let activeID: String?
    let controller: SplitController
    let reduceMotion: Bool
    let safeTop: CGFloat
    let safeBottom: CGFloat
    /// The pane growing into (or out of) the whole page while a split is
    /// entered or left, and how far it has got. Animated by `Animatable`.
    var morphPane: SplitPane? = nil
    var morphProgress: CGFloat = 0
    /// Where the whole page sits on screen.
    var morphTarget: CGRect = .zero
    /// The page's own color, taking over the split's black as a pane fills
    /// the screen.
    var morphBackground: Color = .black
    /// Pictures of both pages just before Swap, flying over the swapped-in
    /// pages while the old ones slide out towards the handle.
    var swapSnapshot: SplitSwapSnapshot? = nil
    var swapSlide: CGFloat = 0
    /// Set while the split flies to its card or back.
    var flight: SplitFlight?
    let cardLayout: SplitCardLayout
    /// The picture laid over the pages just appeared at rest; start sliding.
    var onSwapSnapshotAppear: () -> Void = {}
    /// The page view for one pane: real web view, its own overlays. The
    /// last number is how far this pane has grown into the whole page; the
    /// size is the stable page layout while the handle is dragged, and the
    /// closure reports a finger landing on the page.
    @ViewBuilder var pane: (
        OpenPage, SplitPane, Bool, CGFloat, Bool, CGSize?, @escaping () -> Void
    ) -> Pane
    /// What the second pane shows while a new split waits for its page.
    @ViewBuilder var picker: () -> Picker
    var onActivate: (OpenPage) -> Void
    /// A pane was pulled shut with the handle.
    var onPullShut: (OpenPage) -> Void
    var onRatioCommit: (CGFloat) -> Void
    var onClosePicker: () -> Void
    var onPickPage: (OpenPage) -> Void
    var onPickURL: (URL) -> Void
    var onSwap: () -> Void
    var onEqualSize: () -> Void
    var onSeparate: () -> Void
    /// True while a finger is on the handle, also when the drag is cancelled.
    @GestureState private var handleHeld = false

    var animatableData: AnimatablePair<CGFloat, AnimatablePair<CGFloat, AnimatablePair<CGFloat, Double>>> {
        get {
            AnimatablePair(
                morphProgress,
                AnimatablePair(flight?.lift ?? 0, AnimatablePair(flight?.cut ?? 0, flight?.cover ?? 0))
            )
        }
        set {
            morphProgress = newValue.first
            flight?.lift = newValue.second.first
            flight?.cut = newValue.second.second.first
            flight?.cover = newValue.second.second.second
        }
    }

    /// Where the panes are in flight, and the outer corner they share there.
    private func flightFrames() -> (frames: SplitCardLayout.Frames, outer: CGFloat)? {
        guard let flight, morphPane == nil else { return nil }
        let screen = DisplayCorners.radius
        return (
            cardLayout.frames(ratio: controller.ratio, lift: flight.lift, cut: flight.cut),
            screen + (flight.corner - screen) * min(1, max(0, flight.lift))
        )
    }

    var body: some View {
        GeometryReader { proxy in
            let sideBySide = proxy.size.width > proxy.size.height
            let geo = SplitGeometry(
                size: proxy.size,
                ratio: controller.ratio,
                sideBySide: sideBySide,
                gap: StyleGap.current(controller),
                morphPane: morphPane,
                morphProgress: morphProgress,
                morphTarget: morphTarget
            )
            ZStack(alignment: .topLeading) {
                if let flying = flightFrames() {
                    // Only the card's own shape is black, with the card's shadow.
                    RoundedRectangle(cornerRadius: flying.outer, style: .continuous)
                        .fill(Color.black)
                        .shadow(color: .black.opacity(0.26 * Double(flight?.lift ?? 0)), radius: 20, x: -4.4, y: 0)
                        .frame(width: flying.frames.visible.width, height: flying.frames.visible.height)
                        .offset(x: flying.frames.visible.minX, y: flying.frames.visible.minY)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                } else {
                    Color.black
                }
                if morphPane != nil, morphProgress > 0 {
                    morphBackground.opacity(Double(min(1, max(0, morphProgress))))
                }
                // Keyed by the page, not its slot: swapping the panes moves
                // each page's own live web view to the other side, so no web
                // view is ever handed between two hosts. The first page keeps
                // its host, too, when the picker makes way for the second.
                ForEach(paneEntries) { entry in
                    paneView(
                        entry.side, page: entry.page, geo: geo, sideBySide: sideBySide,
                        contentSize: second == nil ? nil : pageContentSize(entry.side, proxy: proxy, geo: geo)
                    )
                    .zIndex(morphPane == entry.side ? 2 : 0)
                    // Never faded: that would show the black behind it.
                    .transition(.identity)
                }
                if second == nil {
                    pickerPane(geo)
                        .transition(.identity)
                }
                if let swapSnapshot {
                    SplitSwapFlight(
                        snapshot: swapSnapshot, size: proxy.size, geo: geo, progress: swapSlide
                    )
                    .zIndex(3)
                    .transition(.identity)
                    .onAppear { onSwapSnapshotAppear() }
                }
                handleView(geo)
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
            .onAppear {
                controller.size = proxy.size
                controller.sideBySide = sideBySide
                if let split, !controller.dragging, !controller.closing {
                    controller.ratio = split.ratio
                }
            }
            .onChange(of: proxy.size) { _, size in
                controller.size = size
                controller.sideBySide = size.width > size.height
            }
        }
        // The browser's root runs under every edge for a split. Not again in
        // here: on the way to the card this is scaled, and the safe area would
        // grow by it.
        .onChange(of: split?.id, initial: true) { _, _ in
            if !controller.dragging, !controller.closing {
                controller.reset(ratio: split?.ratio ?? 0.5)
            }
        }
        .onChange(of: split?.ratio) { _, ratio in
            guard let ratio, !controller.dragging, !controller.closing else { return }
            controller.ratio = ratio
        }
    }

    private enum StyleGap {
        @MainActor
        static func current(_ controller: SplitController) -> CGFloat {
            SplitStyle.gap * (1 - controller.closeShut)
        }
    }

    // MARK: - Panes

    private struct PaneEntry: Identifiable {
        let page: OpenPage
        let side: SplitPane
        var id: String { page.id }
    }

    private var paneEntries: [PaneEntry] {
        [PaneEntry(page: first, side: .first)]
            + (second.map { [PaneEntry(page: $0, side: .second)] } ?? [])
    }

    /// The stable size a pane's page keeps while the handle is dragged. In a
    /// portrait stack the height may grow to the largest pane share, so
    /// widening one pane reveals content instead of an empty strip; sideways
    /// the width stays at the drag's start because changing it would rewrap
    /// the document on every frame. Once the finger lifts the pages take
    /// their final size and the snap only moves the clipping edges.
    private func pageContentSize(
        _ side: SplitPane, proxy: GeometryProxy, geo: SplitGeometry
    ) -> CGSize? {
        guard let ratio = controller.contentRatio, morphPane == nil, !controller.closing else {
            return nil
        }
        if geo.sideBySide {
            let frozen = SplitGeometry(
                size: proxy.size, ratio: ratio, sideBySide: true, gap: geo.gap
            )
            return frozen.paneFrame(side).size
        }
        let height: CGFloat
        if controller.dragging {
            height = geo.usable * (1 - SplitStyle.minRatio)
        } else {
            let settled = SplitGeometry(
                size: proxy.size, ratio: ratio, sideBySide: false, gap: geo.gap
            )
            height = settled.paneFrame(side).height
        }
        return CGSize(width: proxy.size.width, height: height)
    }

    @ViewBuilder
    private func paneView(
        _ side: SplitPane, page: OpenPage, geo: SplitGeometry, sideBySide: Bool,
        contentSize: CGSize?
    ) -> some View {
        let flying = flightFrames()
        let flown = flying.map { side == .first ? $0.frames.first : $0.frames.second }
        let resting = geo.paneFrame(side)
        // In flight the pane keeps its size and only its window closes in. The
        // second pane's content starts where its window does, so it moves along.
        let frame = flown.map { flown in
            guard side == .second else { return resting }
            return CGRect(
                x: sideBySide ? flown.minX : resting.minX, y: sideBySide ? resting.minY : flown.minY,
                width: resting.width, height: resting.height
            )
        } ?? resting
        let window = flown.map { $0.offsetBy(dx: -frame.minX, dy: -frame.minY) }
        let morphing = morphPane == side
        let expanding = morphing ? morphProgress : 0
        let shape = SplitPaneWindow(
            rect: window,
            radii: flying.map { cardLayout.radii(side: side, outer: $0.outer, inner: SplitStyle.innerCorner) }
                ?? SplitStyle.paneRadii(side: side, sideBySide: sideBySide, expansion: expanding)
        )
        let active = activeID == page.id && second != nil
        let squeeze = controller.squeeze(side)
        let armed = controller.armed
        let pulled = controller.pullOffset(side, staying: morphPane, progress: morphProgress)
        let pullScale = controller.sideArmed
            ? 1 - (1 - SplitStyle.sideArmedScale) * (morphing ? 1 - morphProgress : 1)
            : 1
        let anchor: UnitPoint = sideBySide
            ? (side == .first ? .trailing : .leading)
            : (side == .first ? .bottom : .top)

        ZStack {
            pane(page, side, active, expanding, geo.sideBySide, contentSize) {
                guard controller.closingPane == nil, morphPane == nil, !controller.closing else {
                    return
                }
                onActivate(page)
            }
        }
        .frame(width: max(0, frame.width), height: max(0, frame.height))
        .overlay {
            // On its way to its card a private page already is the card.
            if page.model.isPrivate, let flight, flight.cover > 0 {
                PrivatePageCover()
                    .opacity(flight.cover)
                    .allowsHitTesting(false)
            }
        }
        .blur(radius: reduceMotion ? 0 : squeeze?.blur ?? 0)
        .overlay {
            if let squeeze {
                shape.fill(Color.black.opacity(squeeze.dim)).allowsHitTesting(false)
            }
        }
        .clipShape(shape)
        .overlay {
            if active && controller.closingPane == nil && morphPane == nil && flying == nil {
                shape
                    .stroke(Color.white.opacity(SplitStyle.outlineOpacity), lineWidth: SplitStyle.outlineWidth)
                    .allowsHitTesting(false)
            }
        }
        .scaleEffect(squeeze?.scale ?? 1, anchor: anchor)
        .animation(reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.62), value: armed)
        .scaleEffect(reduceMotion ? 1 : pullScale)
        .animation(reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.62), value: controller.sideArmed)
        .contentShape(shape)
        .position(x: frame.midX + pulled.width, y: frame.midY + pulled.height)
        .allowsHitTesting(morphPane == nil || morphing)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text(verbatim: PrivateTabLock.shared.isLocked(page: page.model.privateLockID)
            ? String(localized: "kept.private_tab") : page.title))
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func pickerPane(_ geo: SplitGeometry) -> some View {
        let frame = geo.paneFrame(.second)
        let shape = SplitStyle.paneRadii(side: .second, sideBySide: geo.sideBySide).shape
        let squeeze = controller.squeeze(.second)
        return picker()
            .frame(width: max(0, frame.width), height: max(0, frame.height))
            .blur(radius: reduceMotion ? 0 : squeeze?.blur ?? 0)
            .overlay {
                if let squeeze {
                    shape.fill(Color.black.opacity(squeeze.dim)).allowsHitTesting(false)
                }
            }
            .clipShape(shape)
            .scaleEffect(squeeze?.scale ?? 1, anchor: geo.sideBySide ? .leading : .top)
            .animation(
                reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.62), value: controller.armed
            )
            .contentShape(shape)
            .position(x: frame.midX, y: frame.midY)
            .accessibilityElement(children: .contain)
    }

    // MARK: - Handle

    @ViewBuilder
    private func handleView(_ geo: SplitGeometry) -> some View {
        handle(geo)
    }

    private func handle(_ geo: SplitGeometry) -> some View {
        let flying = flightFrames()
        let frame = flying.map { flying in
            let first = flying.frames.first
            return geo.sideBySide
                ? CGRect(x: first.maxX, y: first.minY, width: geo.gap, height: first.height)
                : CGRect(x: first.minX, y: first.maxY, width: first.width, height: geo.gap)
        } ?? geo.handleHitFrame
        let gapFrame = flying == nil ? geo.handleFrame : .zero
        let sideBySide = geo.sideBySide
        let pull = controller.sidePull
        let dragging = controller.dragging || pull != 0
        let armed = controller.armed || controller.sideArmed
        let length: CGFloat = dragging ? SplitStyle.handleDragLength : SplitStyle.handleRestLength
        let width = sideBySide ? SplitStyle.handleThickness : length
        let height = sideBySide ? length : SplitStyle.handleThickness
        return ZStack {
            Color.black
                .frame(width: max(0, gapFrame.width), height: max(0, gapFrame.height))
            Capsule()
                .fill(Color.white.opacity(armed ? 1 : dragging ? 0.85 : 0.5))
                .frame(width: width, height: height)
                .offset(x: sideBySide ? 0 : pull, y: sideBySide ? pull : 0)
        }
        .frame(width: max(0, frame.width), height: max(0, frame.height))
        .contentShape(Rectangle())
        .opacity(flight.map { 1 - Double($0.lift) } ?? 1)
        .opacity(controller.closing ? 0 : (morphPane != nil ? max(0, 1 - morphProgress) : (controller.closeShut > 0.01 ? 0 : 1)))
        .position(x: frame.midX, y: frame.midY)
        .animation(.snappy, value: dragging)
        .allowsHitTesting(morphPane == nil && !controller.closing && flight == nil)
        .gesture(handleGesture(geo))
        .simultaneousGesture(TapGesture(count: 2).onEnded {
            guard second != nil, controller.axis == nil else { return }
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            onSwap()
        })
        .onChange(of: controller.pillDrag) { _, drag in
            switch drag {
            case .moved(let translation): dragHandle(translation, geo: geo)
            case .ended(let translation):
                dragHandle(translation, geo: geo)
                releaseHandle()
            case .cancelled: if controller.axis != nil { settleHandle() }
            case nil: break
            }
        }
        .onChange(of: handleHeld) { _, held in
            guard !held else { return }
            // The system can take a drag away without ending it. After a
            // normal end there is nothing left to settle.
            DispatchQueue.main.async {
                if !handleHeld, controller.axis != nil { settleHandle() }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: SplitViewText.handle))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(named: Text(verbatim: SplitViewText.swap)) { if second != nil { onSwap() } }
        .accessibilityAction(named: Text(verbatim: SplitViewText.equalSize)) { if second != nil { onEqualSize() } }
        .accessibilityAction(named: Text(verbatim: SplitViewText.separateTabs)) { if second != nil { onSeparate() } }
    }

    /// Dragging the handle: a drag from pane to pane resizes and, past
    /// the end, pulls a pane shut; a drag along the gap pulls the tabs apart.
    private func handleGesture(_ geo: SplitGeometry) -> some Gesture {
        // The whole 52 pt strip belongs to the handle, so a drag that begins
        // there never reaches the page underneath.
        DragGesture(minimumDistance: 0, coordinateSpace: .global)
            .updating($handleHeld) { _, held, _ in held = true }
            .onChanged { dragHandle($0.translation, geo: geo) }
            .onEnded {
                // The last stretch can come together with the lift.
                dragHandle($0.translation, geo: geo)
                releaseHandle()
            }
    }

    private func dragHandle(_ translation: CGSize, geo: SplitGeometry) {
        guard !controller.closing, morphPane == nil else { return }
        if controller.axis == nil {
            guard let axis = SplitHandleAxis.of(translation, sideBySide: geo.sideBySide) else { return }
            // While picking there is only one tab: nothing to pull apart.
            controller.axis = second == nil ? .resize : axis
            controller.dragOrigin = SplitHandleAxis.origin(of: translation)
            if controller.axis == .resize { controller.beginDrag() }
        }
        let dx = translation.width - controller.dragOrigin.width
        let dy = translation.height - controller.dragOrigin.height
        if controller.axis == .pullApart {
            controller.apply(SplitSidePull.compute(travel: geo.sideBySide ? dy : dx))
        } else {
            resize(by: geo.sideBySide ? dx : dy, geo: geo)
        }
    }

    private func releaseHandle() {
        guard controller.axis != nil, !controller.closing else { return }
        if controller.sideArmed {
            controller.axis = nil
            // The active page comes back into place and grows into the
            // whole screen while the other leaves it.
            onSeparate()
        } else if controller.armed, let side = controller.closingPane {
            controller.axis = nil
            controller.beginClosing()
            // The browser grows the other pane over this one.
            if let second {
                onPullShut(side == .first ? first : second)
            } else {
                onClosePicker()
            }
        } else {
            settleHandle()
        }
    }

    private func resize(by move: CGFloat, geo: SplitGeometry) {
        let usable = geo.usable
        let raw = controller.dragStartRatio + move / max(usable, 1)
        // While picking only the picker can be pulled shut: the page stays.
        controller.apply(SplitHandleDrag.compute(
            rawRatio: second == nil ? max(raw, SplitStyle.minRatio) : raw, usable: usable
        ))
    }

    /// The finger let go without separating anything: back to rest.
    private func settleHandle() {
        let axis = controller.axis
        controller.axis = nil
        if axis == .pullApart {
            withAnimation(
                reduceMotion ? .easeOut(duration: 0.15) : .spring(response: 0.32, dampingFraction: 0.78)
            ) {
                controller.endSidePull()
            }
            return
        }
        guard controller.dragging else { return }
        let snapped = SplitHandleDrag.snap(controller.ratio)
        // Give the pages their final layout size once, as the finger
        // lifts; the snap then only moves the panes' clipping edges.
        let epoch = controller.freezeContent(at: snapped)
        withAnimation(
            reduceMotion
                ? .easeOut(duration: 0.15)
                : .spring(response: 0.3, dampingFraction: 0.82)
        ) {
            controller.ratio = snapped
            controller.dragging = false
            controller.closingPane = nil
            controller.closeProgress = 0
            controller.armed = false
        } completion: {
            controller.endContentFreeze(epoch)
        }
        if split != nil { onRatioCommit(snapped) }
    }
}

/// The picker for a split's second pane: the other open pages as picture
/// cards in the tab switcher's order, the newest at the right where the row
/// starts, and a field for a new address or search. The cards are the tab
/// switcher's cards: the page's own proportions, top-cropped picture, rounded
/// corners and its icon and name below. A tab group is one card, which opens
/// to its tabs.
struct SplitPagePicker: View {
    let pages: OpenPagesStore
    let excluding: String
    let scheme: ColorScheme
    let safeBottom: CGFloat
    /// The status bar over this half: an iPad held sideways has one there.
    let safeTop: CGFloat
    /// The page shape of the screen the split sits on (width / height).
    let pageAspect: CGFloat
    /// The side safe-area strip where the pane meets the screen edge.
    let safeLeading: CGFloat
    let safeTrailing: CGFloat
    let splitLayout: SplitCardLayout
    var onPickPage: (OpenPage) -> Void
    /// Opens the browser's address editor for this half.
    var onSearch: () -> Void
    var onCancel: () -> Void
    /// The address bar's drags, for a search field of this width.
    var searchDrag: (CGFloat) -> PageBarDragTarget

    /// The group whose tabs show. As in the tab switcher, a page in a group
    /// starts among that group's tabs.
    @State private var groupID: String?
    /// The group's tabs on their way between its card and their own places.
    @State private var flight: Flight?
    /// 0 with the tabs in the group's hand, 1 with them in their places.
    @State private var progress: CGFloat = 0
    /// By page: a tab can show in both rows at once.
    @State private var cells = MountedCells()
    @State private var frames = CardFrames()
    @State private var drag = PageBarDrag()
    @State private var searchWidth: CGFloat = 0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private struct Flight {
        let card: OpenTab
        let place: CGRect
        let tabs: [OpenTab]
        let rests: [CGRect]

        var pictures: [String] { tabs.flatMap(\.pages).map(\.id) }
    }

    /// Where the mounted cards' pictures are. Read when a flight starts only.
    private final class CardFrames {
        var outer: [String: CGRect] = [:]
        var inner: [String: CGRect] = [:]
    }

    /// The row's measures for the room it has.
    private struct Metrics {
        let room: CGSize
        let card: CGSize
        let top: CGFloat
        let leading: CGFloat
        let trailing: CGFloat

        /// Where a card stands before the row has been scrolled.
        func rest(_ index: Int, of count: Int) -> CGRect {
            let step = card.width + SplitPagePicker.spacing
            let row = step * CGFloat(count) - SplitPagePicker.spacing
            let fits = row + leading + trailing <= room.width
            let start = fits
                ? leading + (room.width - leading - trailing - row) / 2
                : room.width - trailing - row
            return CGRect(x: start + step * CGFloat(index), y: top, width: card.width, height: card.height)
        }
    }

    private static let controlSide: CGFloat = 46
    private static let spacing: CGFloat = 14
    private static let space = "split-picker"

    init(
        pages: OpenPagesStore, excluding: String, scheme: ColorScheme, safeBottom: CGFloat, safeTop: CGFloat,
        pageAspect: CGFloat, safeLeading: CGFloat, safeTrailing: CGFloat, splitLayout: SplitCardLayout,
        onPickPage: @escaping (OpenPage) -> Void, onSearch: @escaping () -> Void, onCancel: @escaping () -> Void,
        searchDrag: @escaping (CGFloat) -> PageBarDragTarget
    ) {
        self.pages = pages
        self.excluding = excluding
        self.scheme = scheme
        self.safeBottom = safeBottom
        self.safeTop = safeTop
        self.pageAspect = pageAspect
        self.safeLeading = safeLeading
        self.safeTrailing = safeTrailing
        self.splitLayout = splitLayout
        self.onPickPage = onPickPage
        self.onSearch = onSearch
        self.onCancel = onCancel
        self.searchDrag = searchDrag
        _groupID = State(initialValue: pages.page(excluding)?.groupID)
    }

    private var ink: Color { Palette.ink(scheme) }
    private var corner: CGFloat { OpenPagesOverview.gridCorner }

    /// Nil at the top, and once the group has nothing left to offer.
    private var shownGroup: OpenTabGroup? {
        guard let groupID, !pages.splitChoices(besides: excluding, in: groupID).isEmpty else { return nil }
        return pages.tabGroup(groupID)
    }

    var body: some View {
        let group = shownGroup
        GeometryReader { proxy in
            let bottom = max(16, safeBottom > 0 ? safeBottom - 8 : 20)
            VStack(spacing: 0) {
                GeometryReader { room in
                    cards(group, metrics: metrics(room.size))
                }
                controls(group)
                    .padding(.leading, 18 + safeLeading)
                    .padding(.trailing, 18 + safeTrailing)
                    .padding(.bottom, bottom)
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
        }
        .background {
            LinearGradient(
                colors: [Palette.background(scheme), Palette.paper(scheme)],
                startPoint: .top,
                endPoint: .bottom
            )
        }
    }

    private func metrics(_ room: CGSize) -> Metrics {
        let top = max(28, safeTop + 16)
        let aspect = max(0.25, min(3, pageAspect))
        // Below the picture its icon and name, and air to the controls.
        let tallest = max(72, room.height - top - 16 - 8 - 18)
        let widest = min(280, max(96, (room.width - safeLeading - safeTrailing - 48) * 0.72))
        let height = max(72, min(tallest, widest / aspect))
        return Metrics(
            room: room, card: CGSize(width: max(72, height * aspect), height: height), top: top,
            leading: 18 + safeLeading, trailing: 18 + safeTrailing
        )
    }

    /// Both levels in one place: the row outside stays where it was scrolled
    /// to while a group is open.
    private func cards(_ group: OpenTabGroup?, metrics: Metrics) -> some View {
        ZStack(alignment: .topLeading) {
            row(pages.splitChoices(besides: excluding), inside: false, metrics: metrics)
                .opacity(flight == nil ? (group == nil ? 1 : 0) : 1 - Double(min(1, max(0, progress))))
                .allowsHitTesting(group == nil && flight == nil)
                .accessibilityHidden(group != nil)
            if let group {
                row(pages.splitChoices(besides: excluding, in: group.id), inside: true, metrics: metrics)
                    .id(group.id)
                    .opacity(flight == nil ? 1 : 0)
                    .allowsHitTesting(flight == nil)
                    .transition(.opacity)
            }
            if let flight { flyingCards(flight, metrics: metrics) }
            if let group {
                groupName(group)
                    .frame(width: metrics.room.width, height: metrics.top)
                    .transition(.opacity)
            }
        }
        .frame(width: metrics.room.width, height: metrics.room.height, alignment: .topLeading)
        .coordinateSpace(.named(Self.space))
    }

    /// The open group, in the air above its cards.
    private func groupName(_ group: OpenTabGroup) -> some View {
        HStack(spacing: 6) {
            TabGroupIcon(side: 13, color: group.color)
            Text(verbatim: group.name)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
        }
        .foregroundStyle(group.color?.ink(scheme) ?? ink)
        .padding(.horizontal, 18)
        .padding(.top, safeTop > 0 ? safeTop - 6 : 0)
        .allowsHitTesting(false)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }

    private func controls(_ group: OpenTabGroup?) -> some View {
        HStack(spacing: 10) {
            if group != nil {
                roundButton("chevron.left", action: closeGroup)
                    .accessibilityLabel(Text("common.back"))
                    .transition(.scale(scale: 0.6).combined(with: .opacity))
            }
            searchField
            roundButton("xmark", action: onCancel)
                .accessibilityLabel(Text("common.cancel"))
        }
        .animation(reduceMotion ? .easeOut(duration: 0.14) : TabGroupFlight.closing, value: group == nil)
    }

    private var searchField: some View {
        Button {
            guard !drag.isActive else { return }
            onSearch()
        } label: {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 15, weight: .semibold))
                    .opacity(0.6)
                Text(verbatim: SplitViewText.searchPlaceholder)
                    .lineLimit(1)
                    .opacity(0.6)
                Spacer(minLength: 0)
            }
            .foregroundStyle(ink)
            .padding(.horizontal, 16)
            .frame(height: Self.controlSide)
            .contentShape(Capsule())
            .floatingGlassCapsule()
        }
        .buttonStyle(GlassPressStyle())
        .accessibilityLabel(Text(verbatim: SplitViewText.searchPlaceholder))
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { searchWidth = $0 }
        .modifier(PageBarDragGesture(drag: drag, target: searchDrag(searchWidth)))
    }

    private func roundButton(_ symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(ink)
                .frame(width: Self.controlSide, height: Self.controlSide)
                .contentShape(Capsule())
                .floatingGlassCapsule()
        }
        .buttonStyle(GlassPressStyle())
    }

    // MARK: - Groups

    private func open(_ tab: OpenTab, metrics: Metrics) {
        guard tab.group != nil else {
            onPickPage(tab.primary)
            return
        }
        guard flight == nil else { return }
        frames.inner = [:]
        let inner = pages.splitChoices(besides: excluding, in: tab.id)
        let place = frames.outer[tab.id]
        changeLevel(to: tab.id, flight: place.map { place in
            Flight(
                card: tab, place: place, tabs: inner,
                rests: inner.indices.map { metrics.rest($0, of: inner.count) }
            )
        })
    }

    private func closeGroup() {
        guard let group = shownGroup else { return }
        // Still on the way in: the same cards turn round.
        if let flight {
            changeLevel(to: nil, flight: flight)
            return
        }
        let inner = pages.splitChoices(besides: excluding, in: group.id)
        guard let card = pages.splitChoices(besides: excluding).first(where: { $0.id == group.id }),
              let place = frames.outer[group.id],
              // The row may be scrolled: one card's place gives the others'.
              let known = inner.indices.first(where: { frames.inner[inner[$0].id] != nil }),
              let frame = frames.inner[inner[known].id] else {
            changeLevel(to: nil, flight: nil)
            return
        }
        let step = frame.width + Self.spacing
        changeLevel(to: nil, flight: Flight(
            card: card, place: place, tabs: inner,
            rests: inner.indices.map { frame.offsetBy(dx: step * CGFloat($0 - known), dy: 0) }
        ))
    }

    private func changeLevel(to id: String?, flight next: Flight?) {
        guard let next, !reduceMotion else {
            withAnimation(.easeInOut(duration: 0.2)) {
                flight = nil
                groupID = id
            }
            return
        }
        let opens = id != nil
        let turnsRound = flight != nil
        var cut = Transaction()
        cut.disablesAnimations = true
        // In the air they show their pictures too, whatever row goes meanwhile.
        if !turnsRound { show(next.pictures) }
        withTransaction(cut) {
            flight = next
            if !turnsRound { progress = opens ? 0 : 1 }
        }
        withAnimation(.easeOut(duration: 0.2)) { groupID = id }
        // The cards are on screen where they were first, and go from there.
        DispatchQueue.main.async {
            guard flight != nil else { return }
            withAnimation(
                opens ? TabGroupFlight.opening : TabGroupFlight.closing, completionCriteria: .logicallyComplete
            ) {
                progress = opens ? 1 : 0
            } completion: {
                // Not after the way back has begun: that one ends elsewhere.
                guard progress == (opens ? 1 : 0) else { return }
                var cut = Transaction()
                cut.disablesAnimations = true
                withTransaction(cut) { flight = nil }
                drop(next.pictures)
            }
        }
    }

    private func flyingCards(_ flight: Flight, metrics: Metrics) -> some View {
        let size = metrics.card
        let hand = TabGroupHand(size: size, corner: corner, count: flight.card.members.count, gridShare: 1)
        let last = max(0, min(TabGroupHand.shown, flight.card.members.count) - 1)
        let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)
        return ZStack(alignment: .topLeading) {
            ForEach(Array(flight.tabs.enumerated()), id: \.element.id) { index, tab in
                let rest = flight.rests[index]
                page(tab)
                    .modifier(HandCrop(
                        fits: tab.fitsHand, size: size, width: hand.width + (size.width - hand.width) * progress
                    ))
                    .clipShape(shape)
                    .overlay {
                        TabGroupRing(color: flight.card.group?.color, shape: shape)
                            .opacity(1 - Double(min(1, max(0, progress))))
                    }
                    .overlay { shape.strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5) }
                    .compositingGroup()
                    .shadow(color: .black.opacity(0.2), radius: 10, y: 4)
                    .frame(width: size.width, height: size.height, alignment: .trailing)
                    .modifier(TabGroupFlightPlacement(
                        place: flight.place, hand: hand, behind: min(last, flight.tabs.count - 1 - index),
                        rest: rest, progress: progress
                    ))
                    .zIndex(Double(index))
                // The names change places: the group's goes in the first half
                // of the way in, its tabs' come in the second.
                label(tab)
                    .frame(width: size.width)
                    .opacity(Double(min(1, max(0, 2 * progress - 1))))
                    .offset(x: rest.minX, y: rest.maxY + 8)
            }
            label(flight.card)
                .frame(width: size.width)
                .opacity(Double(min(1, max(0, 1 - 2 * progress))))
                .offset(x: flight.place.minX, y: flight.place.maxY + 8)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    // MARK: - Cards

    private func row(_ choices: [OpenTab], inside: Bool, metrics: Metrics) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: Self.spacing) {
                ForEach(choices) { tab in card(tab, inside: inside, metrics: metrics) }
            }
            .padding(.leading, metrics.leading)
            .padding(.trailing, metrics.trailing)
            .padding(.top, metrics.top)
            .padding(.bottom, 16)
            // Few cards stand in the middle.
            .frame(minWidth: metrics.room.width)
        }
        // The newest tabs are the last ones, as in the tab switcher.
        .defaultScrollAnchor(.trailing)
    }

    private func card(_ tab: OpenTab, inside: Bool, metrics: Metrics) -> some View {
        let shown = tab.shownPages.map(\.id)
        return Button { open(tab, metrics: metrics) } label: {
            VStack(alignment: .leading, spacing: 8) {
                picture(tab)
                    .frame(width: metrics.card.width, height: metrics.card.height)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(Self.space)) } action: { frame in
                        if inside { frames.inner[tab.id] = frame } else { frames.outer[tab.id] = frame }
                    }
                label(tab)
            }
            .frame(width: metrics.card.width)
            .contentShape(Rectangle())
        }
        .buttonStyle(GlassPressStyle())
        // Its hand is in the air.
        .opacity(flight?.card.id == tab.id ? 0 : 1)
        .accessibilityLabel(Text(verbatim: tab.spokenTitle))
        .accessibilityValue(tab.staysOpen ? Text("kept.kept_open") : Text(verbatim: ""))
        .task(id: tab.pages.map(\.id)) {
            for page in tab.shownPages where !Task.isCancelled { await pages.loadShot(of: page) }
        }
        .onAppear { show(shown) }
        .onChange(of: shown) { old, new in
            show(new)
            drop(old)
        }
        .onDisappear {
            if inside { frames.inner[tab.id] = nil } else { frames.outer[tab.id] = nil }
            // Scrolled away: its pictures go, unless the other row shows them.
            drop(shown)
        }
    }

    private func show(_ ids: [String]) { ids.forEach(cells.appeared) }

    private func drop(_ ids: [String]) {
        for id in ids where cells.disappeared(id) { pages.page(id).map(pages.dropShot) }
    }

    @ViewBuilder
    private func picture(_ tab: OpenTab) -> some View {
        if tab.group != nil {
            GridGroupPicture(tab: tab, store: pages, splitLayout: splitLayout, hidesFront: false)
        } else {
            let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)
            page(tab)
                .clipShape(shape)
                .overlay { shape.strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5) }
                .shadow(color: .black.opacity(0.2), radius: 10, y: 4)
        }
    }

    /// A private page keeps its site to itself, as in the tab switcher.
    @ViewBuilder
    private func page(_ tab: OpenTab) -> some View {
        if tab.primary.model.isPrivate {
            PrivatePageCover()
        } else {
            OpenPageShot(page: tab.primary, store: pages, fitsWidth: pages.split(containing: tab.id) != nil)
        }
    }

    private func label(_ tab: OpenTab) -> some View {
        HStack(spacing: 6) {
            if let group = tab.group {
                TabGroupIcon(side: 14, color: group.color)
            } else {
                KeptOpenGroup(staysOpen: tab.staysOpen, iconSide: 14) {
                    if tab.primary.model.isPrivate {
                        Image("incognito")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 14, height: 11)
                    } else if let url = tab.primary.url {
                        Favicon(urlString: url.absoluteString, size: 14)
                    }
                }
            }
            Text(verbatim: tab.cardTitle)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
            Spacer(minLength: 0)
        }
        .foregroundStyle(tab.group?.color?.ink(scheme) ?? ink)
        .frame(height: 18)
    }
}
