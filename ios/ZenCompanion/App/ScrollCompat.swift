import SwiftUI

/// Where a sideways pager goes when the finger lets go of it.
enum PagerRelease {
    /// Points per millisecond from which a swipe turns the page, however short.
    static let flickVelocity: CGFloat = 0.2
    /// How far a scroll view glides per point per millisecond: the sum of its
    /// normal deceleration, 0.998 for every millisecond.
    static let glide: CGFloat = 499

    /// The page a swipe turns to, or nil when it is too slow to turn one by
    /// itself. `proposed` is where the glide would end without any snap,
    /// `start` the page the swipe began on.
    static func flickedPage(
        proposed: CGFloat, velocity: CGFloat, start: Int, lastPage: Int, pageWidth: CGFloat
    ) -> Int? {
        guard pageWidth > 0, abs(velocity) >= flickVelocity else { return nil }
        // A glide that would run past the last or first page says nothing
        // about where the finger let go: go by the page it began on.
        if velocity < 0, proposed <= 0 { return max(start - 1, 0) }
        if velocity > 0, proposed >= CGFloat(lastPage) * pageWidth { return min(start + 1, lastPage) }
        let position = (proposed - velocity * glide) / pageWidth
        // A tenth of a page on top: a flick that has barely moved the page
        // still leaves it. The snap allows one page per swipe at most.
        return Int((position + (velocity > 0 ? 0.1 : -0.1)).rounded(velocity > 0 ? .up : .down))
    }

    /// The nearest page, or nil when the pager already rests on one.
    static func nearestPage(offset: CGFloat, pageWidth: CGFloat) -> Int? {
        guard pageWidth > 0 else { return nil }
        let nearest = (offset / pageWidth).rounded()
        guard abs(offset - nearest * pageWidth) > 2 else { return nil }
        return Int(nearest)
    }
}

/// Snaps a sideways pager to its pages, one at a time, and turns the page for
/// any quick swipe: an iPad page is so wide that a flick rarely reaches half.
struct PagerSnapBehavior: ScrollTargetBehavior {
    /// Keeps the chosen page for `onPagerReleaseCompat`.
    final class Choice {
        var page: Int?
    }

    let choice: Choice

    func updateTarget(_ target: inout ScrollTarget, context: TargetContext) {
        let width = context.containerSize.width
        guard width > 0 else { return }
        if let page = PagerRelease.flickedPage(
            proposed: target.rect.minX,
            velocity: context.velocity.dx,
            start: Int((context.originalTarget.rect.minX / width).rounded()),
            lastPage: max(Int((context.contentSize.width / width).rounded()) - 1, 0),
            pageWidth: width
        ) {
            target.rect.origin.x = CGFloat(page) * width
        }
        ViewAlignedScrollTargetBehavior(limitBehavior: .always).updateTarget(&target, context: context)
        choice.page = Int((target.rect.minX / width).rounded())
    }
}

struct ScrollAnchorPreferenceKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = nextValue()
    }
}

struct ContentHeightPreferenceKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

extension View {
    /// Asks for a page as soon as a swipe on a sideways pager is let go: the
    /// one `PagerSnapBehavior` chose. Left alone, the system's glide there
    /// crawls and can end halfway, where the page it reports changes under
    /// it. `onTurning` follows once the turn is running: the moment to tell
    /// the model, because a new page any earlier makes SwiftUI drop the turn
    /// for the slow glide. Pages count from the first one. iOS 18+, like the
    /// phases.
    @ViewBuilder
    func onPagerReleaseCompat(
        pageWidth: CGFloat,
        choice: PagerSnapBehavior.Choice,
        turn: @escaping (_ page: Int) -> Void,
        onTurning: @escaping (_ page: Int) -> Void
    ) -> some View {
        if #available(iOS 18.0, *) {
            self.onScrollPhaseChange { oldPhase, newPhase, context in
                let offset = context.geometry.contentOffset.x + context.geometry.contentInsets.leading
                if oldPhase == .interacting, newPhase == .decelerating, let page = choice.page {
                    turn(page)
                } else if oldPhase == .decelerating, newPhase == .animating,
                          let page = choice.page {
                    onTurning(page)
                } else if newPhase == .idle,
                          let page = PagerRelease.nearestPage(offset: offset, pageWidth: pageWidth) {
                    onTurning(page)
                    turn(page)
                }
            }
        } else {
            self
        }
    }

    /// Reports pager phase changes as (wasIdle, isIdle). iOS 18+: exact
    /// scroll-phase tracking. iOS 17: no phase API — never called, so the
    /// pager counts as always settled (previous behavior; the swipe
    /// fixes apply on iOS 18+).
    @ViewBuilder
    func onPagerSettleCompat(onPhase: @escaping (_ wasIdle: Bool, _ isIdle: Bool) -> Void) -> some View {
        if #available(iOS 18.0, *) {
            self.onScrollPhaseChange { oldPhase, newPhase, _ in
                onPhase(oldPhase == .idle, newPhase == .idle)
            }
        } else {
            self
        }
    }

    @ViewBuilder
    func onScrollGeometryChangeCompat(
        onOffsetChange: @escaping (CGFloat) -> Void,
        onContentHeightChange: @escaping (CGFloat) -> Void,
        onContainerHeightChange: @escaping (CGFloat) -> Void
    ) -> some View {
        if #available(iOS 18.0, *) {
            self
                .onScrollGeometryChange(for: CGFloat.self) { geo in
                    geo.contentOffset.y
                } action: { _, newOffset in
                    onOffsetChange(newOffset)
                }
                .onScrollGeometryChange(for: CGFloat.self) { geo in
                    geo.contentSize.height
                } action: { _, newHeight in
                    onContentHeightChange(newHeight)
                }
                .onScrollGeometryChange(for: CGFloat.self) { geo in
                    geo.containerSize.height
                } action: { _, newContainerHeight in
                    onContainerHeightChange(newContainerHeight)
                }
        } else {
            self
        }
    }
}
