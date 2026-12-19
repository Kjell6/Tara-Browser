import SwiftUI
import UIKit

/// The split view's few new user-facing texts, in one place until approved.
enum SplitViewText {
    static let splitView = "Split View"
    static let searchPlaceholder = "Search or enter address"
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
    /// Finger travel past the smallest size that arms closing.
    static let closeTravel: CGFloat = 60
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

/// The split's live state, shared by the panes, the handle and the browser's
/// chrome placement. One controller lives in the browser view.
@MainActor
@Observable
final class SplitController {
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
        contentEpoch += 1
        contentRatio = nil
    }

    var geometry: SplitGeometry {
        let gap = SplitStyle.gap * (1 - closeShut)
        return SplitGeometry(size: size, ratio: ratio, sideBySide: sideBySide, gap: gap)
    }
}

/// A picture of each pane taken just before Swap. The old pictures lie over
/// the swapped-in pages and slide out into the gap while those stay put.
struct SplitSwapSnapshot {
    var first: UIImage?
    var second: UIImage?
}

/// Both pages of a split cut into one card, on black. Used by the deck, the
/// grid and the grid's flight into the split.
struct SplitCardContent: View {
    let tab: OpenTab
    let store: OpenPagesStore
    let split: OpenSplit
    let sideBySide: Bool
    let innerCorner: CGFloat
    let gap: CGFloat

    var body: some View {
        GeometryReader { proxy in
            let size = proxy.size
            let usable = sideBySide
                ? max(0, size.width - gap)
                : max(0, size.height - gap)
            let first = usable * min(max(split.ratio, 0), 1)
            let second = max(0, usable - first)
            Group {
                if sideBySide {
                    HStack(spacing: 0) {
                        half(tab.pages[0], width: first, height: size.height, side: .first, sideBySide: true)
                        Color.black.frame(width: gap)
                        half(tab.pages[1], width: second, height: size.height, side: .second, sideBySide: true)
                    }
                } else {
                    VStack(spacing: 0) {
                        half(tab.pages[0], width: size.width, height: first, side: .first, sideBySide: false)
                        Color.black.frame(height: gap)
                        half(tab.pages[1], width: size.width, height: second, side: .second, sideBySide: false)
                    }
                }
            }
            .frame(width: size.width, height: size.height, alignment: .topLeading)
        }
        .background(Color.black)
        .task {
            for page in tab.pages { await store.loadShot(of: page) }
        }
    }

    @ViewBuilder
    private func half(
        _ page: OpenPage, width: CGFloat, height: CGFloat, side: SplitPane, sideBySide: Bool
    ) -> some View {
        let shape = cardHalfShape(side: side, sideBySide: sideBySide)
        Group {
            if page.model.isPrivate {
                PrivatePageCover()
            } else {
                OpenPageShot(page: page, store: store)
            }
        }
        .frame(width: max(0, width), height: max(0, height))
        .clipped()
        .clipShape(shape)
    }

    private func cardHalfShape(side: SplitPane, sideBySide: Bool) -> UnevenRoundedRectangle {
        let inner = innerCorner
        switch (side, sideBySide) {
        case (.first, false):
            return UnevenRoundedRectangle(
                topLeadingRadius: 0, bottomLeadingRadius: inner,
                bottomTrailingRadius: inner, topTrailingRadius: 0,
                style: .continuous
            )
        case (.second, false):
            return UnevenRoundedRectangle(
                topLeadingRadius: inner, bottomLeadingRadius: 0,
                bottomTrailingRadius: 0, topTrailingRadius: inner,
                style: .continuous
            )
        case (.first, true):
            return UnevenRoundedRectangle(
                topLeadingRadius: 0, bottomLeadingRadius: 0,
                bottomTrailingRadius: inner, topTrailingRadius: inner,
                style: .continuous
            )
        case (.second, true):
            return UnevenRoundedRectangle(
                topLeadingRadius: inner, bottomLeadingRadius: inner,
                bottomTrailingRadius: 0, topTrailingRadius: 0,
                style: .continuous
            )
        }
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
    /// Pictures of both pages just before Swap, laid over the swapped-in
    /// pages while the old ones slide out towards the handle.
    var swapSnapshot: SplitSwapSnapshot? = nil
    var swapSlide: CGFloat = 0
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
    var onClosePane: (OpenPage) -> Void
    var onRatioCommit: (CGFloat) -> Void
    var onClosePicker: () -> Void
    var onPickPage: (OpenPage) -> Void
    var onPickURL: (URL) -> Void
    var onSwap: () -> Void
    var onEqualSize: () -> Void
    var onSeparate: () -> Void

    var animatableData: AnimatablePair<CGFloat, CGFloat> {
        get { AnimatablePair(morphProgress, swapSlide) }
        set {
            morphProgress = newValue.first
            swapSlide = newValue.second
        }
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
                Color.black
                if morphPane != nil, morphProgress > 0 {
                    morphBackground.opacity(Double(min(1, max(0, morphProgress))))
                }
                if let second {
                    // Keyed by the page, not its slot: swapping the panes moves
                    // each page's own live web view to the other side, so no
                    // web view is ever handed between two hosts.
                    ForEach(paneEntries(second: second)) { entry in
                        paneView(
                            entry.side, page: entry.page, geo: geo, sideBySide: sideBySide,
                            contentSize: pageContentSize(entry.side, proxy: proxy, geo: geo)
                        )
                        .zIndex(morphPane == entry.side ? 2 : 0)
                    }
                } else {
                    paneView(.first, page: first, geo: geo, sideBySide: sideBySide, contentSize: nil)
                        .zIndex(morphPane == .first ? 2 : 0)
                    pickerPane(geo)
                }
                if let swapSnapshot {
                    swapSnapshotView(swapSnapshot, geo: geo, sideBySide: sideBySide)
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
        .ignoresSafeArea()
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

    private func paneEntries(second: OpenPage) -> [PaneEntry] {
        [
            PaneEntry(page: first, side: .first),
            PaneEntry(page: second, side: .second),
        ]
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
        let frame = geo.paneFrame(side)
        let morphing = morphPane == side
        let expanding = morphing ? morphProgress : 0
        let shape = SplitStyle.paneRadii(side: side, sideBySide: sideBySide, expansion: expanding).shape
        let active = activeID == page.id && second != nil
        let closing = controller.closingPane == side
        let progress = controller.closeProgress
        let armed = controller.armed
        let dim = armed ? SplitStyle.closeArmedDim : SplitStyle.closeDim * Double(progress)
        let blur = closing ? (armed ? SplitStyle.closeArmedBlur : SplitStyle.closeBlur * progress) : 0
        let scale = closing ? (armed ? SplitStyle.closeArmedScale : 1 - SplitStyle.closeScale * progress) : 1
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
        .blur(radius: reduceMotion ? 0 : blur)
        .overlay {
            if closing {
                shape.fill(Color.black.opacity(dim)).allowsHitTesting(false)
            }
        }
        .clipShape(shape)
        .overlay {
            if active && controller.closingPane == nil && morphPane == nil {
                shape
                    .stroke(Color.white.opacity(SplitStyle.outlineOpacity), lineWidth: SplitStyle.outlineWidth)
                    .allowsHitTesting(false)
            }
        }
        .scaleEffect(scale, anchor: anchor)
        .animation(reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.62), value: armed)
        .contentShape(shape)
        .position(x: frame.midX, y: frame.midY)
        .allowsHitTesting(morphPane == nil || morphing)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text(verbatim: page.title))
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func pickerPane(_ geo: SplitGeometry) -> some View {
        let frame = geo.paneFrame(.second)
        let shape = SplitStyle.paneRadii(side: .second, sideBySide: geo.sideBySide).shape
        return picker()
            .frame(width: max(0, frame.width), height: max(0, frame.height))
            .clipShape(shape)
            .contentShape(shape)
            .position(x: frame.midX, y: frame.midY)
            .accessibilityElement(children: .contain)
    }

    // MARK: - Handle

    @ViewBuilder
    private func swapSnapshotView(
        _ snapshots: SplitSwapSnapshot, geo: SplitGeometry, sideBySide: Bool
    ) -> some View {
        if let image = snapshots.first {
            swapSnapshotPane(image, side: .first, geo: geo, sideBySide: sideBySide)
        }
        if let image = snapshots.second {
            swapSnapshotPane(image, side: .second, geo: geo, sideBySide: sideBySide)
        }
    }

    /// One old page picture clipped to its pane and sliding into the gap,
    /// uncovering the page already swapped in underneath.
    private func swapSnapshotPane(
        _ image: UIImage, side: SplitPane, geo: SplitGeometry, sideBySide: Bool
    ) -> some View {
        let frame = geo.paneFrame(side)
        let shape = SplitStyle.paneRadii(side: side, sideBySide: sideBySide).shape
        let travel = (sideBySide ? frame.width : frame.height) + geo.gap
        let direction: CGFloat = side == .first ? 1 : -1
        let dx = sideBySide ? direction * travel * swapSlide : 0
        let dy = sideBySide ? 0 : direction * travel * swapSlide
        return ZStack {
            Image(uiImage: image)
                .resizable()
                .frame(width: max(0, frame.width), height: max(0, frame.height))
                .offset(x: dx, y: dy)
        }
        .frame(width: max(0, frame.width), height: max(0, frame.height))
        .clipShape(shape)
        .position(x: frame.midX, y: frame.midY)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func handleView(_ geo: SplitGeometry) -> some View {
        handle(geo)
    }

    private func handle(_ geo: SplitGeometry) -> some View {
        let frame = geo.handleHitFrame
        let gapFrame = geo.handleFrame
        let sideBySide = geo.sideBySide
        let dragging = controller.dragging
        let armed = controller.armed
        let length: CGFloat = dragging ? SplitStyle.handleDragLength : SplitStyle.handleRestLength
        let width = sideBySide ? SplitStyle.handleThickness : length
        let height = sideBySide ? length : SplitStyle.handleThickness
        return ZStack {
            Color.black
                .frame(width: max(0, gapFrame.width), height: max(0, gapFrame.height))
            Capsule()
                .fill(Color.white.opacity(armed ? 1 : dragging ? 0.85 : 0.5))
                .frame(width: width, height: height)
        }
        .frame(width: max(0, frame.width), height: max(0, frame.height))
        .contentShape(Rectangle())
        .opacity(controller.closing ? 0 : (morphPane != nil ? max(0, 1 - morphProgress) : (controller.closeShut > 0.01 ? 0 : 1)))
        .position(x: frame.midX, y: frame.midY)
        .animation(.snappy, value: dragging)
        .allowsHitTesting(morphPane == nil && !controller.closing)
        .gesture(handleGesture(geo))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: SplitViewText.handle))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(named: Text(verbatim: SplitViewText.swap)) { if second != nil { onSwap() } }
        .accessibilityAction(named: Text(verbatim: SplitViewText.equalSize)) { if second != nil { onEqualSize() } }
        .accessibilityAction(named: Text(verbatim: SplitViewText.separateTabs)) { if second != nil { onSeparate() } }
    }

    private func handleGesture(_ geo: SplitGeometry) -> some Gesture {
        // The whole 44 pt strip belongs to the handle, so a drag that begins
        // there never reaches the page underneath.
        DragGesture(minimumDistance: 0, coordinateSpace: .global)
            .onChanged { value in
                guard !controller.closing else { return }
                let move = geo.sideBySide ? value.translation.width : value.translation.height
                if !controller.dragging {
                    guard move != 0 else { return }
                    controller.beginDrag()
                }
                let usable = geo.usable
                let raw = controller.dragStartRatio + move / max(usable, 1)
                if second == nil {
                    // While picking there is no pane to close: the picker just resizes.
                    controller.ratio = min(max(raw, SplitStyle.minRatio), 1 - SplitStyle.minRatio)
                    controller.closingPane = nil
                    controller.closeProgress = 0
                    controller.armed = false
                    return
                }
                controller.apply(SplitHandleDrag.compute(rawRatio: raw, usable: usable))
            }
            .onEnded { _ in
                guard controller.dragging, !controller.closing else { return }
                if controller.armed, let side = controller.closingPane, second != nil {
                    let page = side == .first ? first : second
                    controller.beginClosing()
                    // The browser grows the other pane over this one and
                    // closes this page once it fills the screen.
                    if let page { onClosePane(page) }
                    return
                }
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
}

/// The picker for a split's second pane: other open pages as picture cards,
/// newest first, and a field for a new address or search. The cards are the
/// tab switcher's cards: the page's own proportions, top-cropped picture,
/// rounded corners and its icon and name below.
struct SplitPagePicker: View {
    let pages: OpenPagesStore
    let excluding: String
    let scheme: ColorScheme
    let safeBottom: CGFloat
    /// The page shape of the screen the split sits on (width / height).
    let pageAspect: CGFloat
    /// The side safe-area strip where the pane meets the screen edge.
    var safeLeading: CGFloat = 0
    var safeTrailing: CGFloat = 0
    var onPickPage: (OpenPage) -> Void
    var onPickURL: (URL) -> Void
    var onCancel: () -> Void

    @State private var query = ""
    @FocusState private var searchFocused: Bool

    private var ink: Color { Palette.ink(scheme) }

    private var choices: [OpenPage] {
        pages.pages
            .filter { $0.id != excluding && $0.url != nil }
            .sorted { $0.lastUsedAt > $1.lastUsedAt }
    }

    var body: some View {
        GeometryReader { proxy in
            let bottom = max(16, safeBottom > 0 ? safeBottom - 8 : 20)
            let searchHeight: CGFloat = 46
            let topPadding: CGFloat = 24
            let titleHeight: CGFloat = 18
            let titleGap: CGFloat = 8
            let aspect = max(0.25, min(3, pageAspect))
            let contentWidth = max(0, proxy.size.width - safeLeading - safeTrailing)
            let maxImageHeight = max(72, proxy.size.height - searchHeight - 12 - bottom - topPadding - 4 - titleGap - titleHeight)
            let widthLimit = min(280, max(96, (contentWidth - 48) * 0.72))
            let imageHeight = max(72, min(maxImageHeight, widthLimit / aspect))
            let imageWidth = max(72, imageHeight * aspect)
            VStack(spacing: 12) {
                if choices.isEmpty {
                    Spacer(minLength: 0)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(alignment: .top, spacing: 14) {
                            ForEach(choices) { page in
                                card(page, width: imageWidth, height: imageHeight)
                            }
                        }
                        .padding(.leading, 18 + safeLeading)
                        .padding(.trailing, 18 + safeTrailing)
                        .padding(.top, topPadding)
                        .padding(.bottom, 4)
                    }
                    .frame(maxHeight: .infinity, alignment: .top)
                }

                HStack(spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 15, weight: .semibold))
                            .opacity(0.6)
                        TextField("", text: $query, prompt: Text(verbatim: SplitViewText.searchPlaceholder))
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.webSearch)
                            .submitLabel(.go)
                            .focused($searchFocused)
                            .onSubmit { submit() }
                            .foregroundStyle(ink)
                    }
                    .foregroundStyle(ink)
                    .padding(.horizontal, 16)
                    .frame(height: 46)
                    .floatingGlassCapsule()
                    .accessibilityLabel(Text(verbatim: SplitViewText.searchPlaceholder))

                    Button(action: onCancel) {
                        Image(systemName: "xmark")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(ink)
                            .frame(width: 46, height: 46)
                            .contentShape(Capsule())
                            .floatingGlassCapsule()
                    }
                    .buttonStyle(GlassPressStyle())
                    .accessibilityLabel(Text("common.cancel"))
                }
                .padding(.leading, 18 + safeLeading)
                .padding(.trailing, 18 + safeTrailing)
                .padding(.bottom, bottom)
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
        }
        .background(
            LinearGradient(
                colors: [Palette.background(scheme), Palette.paper(scheme)],
                startPoint: .top,
                endPoint: .bottom
            )
        )
    }

    private func card(_ page: OpenPage, width: CGFloat, height: CGFloat) -> some View {
        Button {
            onPickPage(page)
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                OpenPageShot(page: page, store: pages)
                    .frame(width: width, height: height)
                    .clipShape(RoundedRectangle(cornerRadius: OpenPagesOverview.gridCorner, style: .continuous))
                    .overlay {
                        RoundedRectangle(cornerRadius: OpenPagesOverview.gridCorner, style: .continuous)
                            .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5)
                    }
                    .shadow(color: .black.opacity(0.2), radius: 10, y: 4)
                HStack(spacing: 6) {
                    if page.model.isPrivate {
                        Image("incognito")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 14, height: 11)
                    } else if let url = page.url {
                        Favicon(urlString: url.absoluteString, size: 14)
                    }
                    Text(verbatim: page.title)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(ink)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .frame(width: width)
            }
        }
        .buttonStyle(GlassPressStyle())
        .task { await pages.loadShot(of: page) }
    }

    private func submit() {
        guard let url = BrowserInput.resolve(query, engine: AppServices.searchEngine.current) else { return }
        onPickURL(url)
    }
}
