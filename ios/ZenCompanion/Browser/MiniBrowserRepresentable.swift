import SwiftUI
import WebKit

/// A page beside the one on screen while the address bar is being swiped.
struct PeekingPage {
    let webView: WKWebView?
    let shot: UIImage?
    /// The page's own color, for what the web view does not paint.
    let color: UIColor
}

/// Shows the active page's web view. The web view belongs to the page, not to
/// this view: switching pages moves another live web view in, with its
/// scroll position, form text and running scripts untouched.
///
/// During a swipe the neighbours' live web views sit right beside it, past the
/// edges. The whole host follows the finger, so at the end of a swipe the next
/// page is already exactly where it belongs and nothing has to be swapped.
struct MiniBrowserRepresentable: UIViewRepresentable {
    var model: MiniBrowserModel
    /// The page is private and locked. Not read here: the host asks the lock
    /// itself (`isLocked`), the moment it locks. Passed so SwiftUI updates
    /// the host when the page is unlocked, which shows the site again.
    var locked = false
    /// Height of the floating chrome over the bottom of the page. The page's
    /// layout viewport is pushed up by this much, so its bottom-most content
    /// and fixed banners stay clear of the glass. Zero while the bar is away.
    var bottomClearance: CGFloat = 0
    /// Whether the page may be pulled to refresh right now. The reader, the
    /// address editor and the error panel take the pull away.
    var pullToRefreshAllowed = true
    var previous: PeekingPage?
    var next: PeekingPage?
    /// The current page's color while it is sliding; nil while it sits still.
    var slidingColor: UIColor?
    /// How far above the host the screen goes on: each sliding page brings its
    /// color for the status bar along.
    var topOverflow: CGFloat = 0
    /// The same for the current page, which loses the strip on its way into
    /// its card: a card is the page alone.
    var currentTopOverflow: CGFloat = 0
    /// Rounded like the screen while the page slides off towards a new one.
    var cornerRadius: CGFloat = 0
    /// The same for the page before, sliding off beside a new one.
    var previousCornerRadius: CGFloat = 0
    /// While the page flies as a card, with no strip above it, the host
    /// clips its own top corners to this curve.
    var topCornerRadius: CGFloat = 0
    var clipsTop = false
    /// Extra top inset the page lays out below while its host already starts
    /// at the screen's top edge (a split pane).
    var contentTopInset: CGFloat = 0
    /// The page is on its way to or from its card.
    var topEdgeHidden = false
    /// While the split's handle is dragged the pane changes size every frame.
    /// Giving the page this fixed size instead and clipping it to the pane
    /// keeps WebKit from laying the document out again on every frame.
    var contentSize: CGSize?
    /// A finger came down on this page. The split moves its active pane and
    /// bar here alongside the touch, never instead of it.
    var onTouchDown: (() -> Void)?
    /// The swipe from the left edge on a page a link opened. WebKit's own one
    /// only knows the page's history, and that page has none yet.
    var returnSwipe: ReturnSwipe?

    func makeUIView(context: Context) -> PageHostView {
        PageHostView()
    }

    func updateUIView(_ host: PageHostView, context: Context) {
        // Read again on every lock, without waiting for SwiftUI.
        host.isLocked = { [weak model] in
            PrivateTabLock.shared.isLocked(page: model?.privateLockID)
        }
        // Before the layout `show` forces, which hands it to the web view.
        host.contentTopInset = contentTopInset
        host.contentSize = contentSize
        host.onTouch = onTouchDown
        host.returnSwipe = returnSwipe
        host.show(
            current: model.webView,
            previous: previous,
            next: next,
            slidingColor: slidingColor,
            topOverflow: topOverflow
        )
        host.setPreviousCornerRadius(previousCornerRadius)
        // Carried by the SwiftUI animation that changed it, so the corners
        // round, and the strip goes, in step with the page shrinking into its card.
        if #available(iOS 18.0, *) {
            context.animate {
                host.setCornerRadius(cornerRadius)
                host.setTopClip(clipsTop ? topCornerRadius : nil)
                host.setCurrentTopOverflow(currentTopOverflow)
            }
        } else {
            host.setCornerRadius(cornerRadius)
            host.setTopClip(clipsTop ? topCornerRadius : nil)
            host.setCurrentTopOverflow(currentTopOverflow)
        }
        for peek in [previous, next] {
            let view = peek?.webView as? MiniBrowserWebView
            view?.setBottomClearance(bottomClearance)
            view?.setPullToRefreshAllowed(pullToRefreshAllowed)
        }
        guard let webView = model.webView as? MiniBrowserWebView else { return }
        // The page lays out at `width / zoom`: a new width (the phone turned,
        // the window resized) has to reach the zoom, and it is only known once
        // the web views have been laid out.
        host.pageWidthDidChange = { [weak model] width in
            model?.pageWidthDidChange(width)
        }
        if !webView.isUserInteractionEnabled {
            webView.isUserInteractionEnabled = true
        }
        webView.setBottomClearance(bottomClearance)
        webView.setTopEdgeHidden(topEdgeHidden)
        webView.setPullToRefreshAllowed(pullToRefreshAllowed)
        model.applyWebpagePreferences()
        // Zoomed for the page's own place, not for the fullscreen window.
        if webView.fullscreenState == .notInFullscreen { model.applyPageZoom() }
    }

    static func dismantleUIView(_ host: PageHostView, coordinator: ()) {
        host.isLocked = nil
        host.abandonReturnSwipe()
        host.show(current: nil, previous: nil, next: nil, slidingColor: nil, topOverflow: 0)
        host.setCornerRadius(0)
        host.setTopClip(nil)
        host.setCurrentTopOverflow(0)
    }
}

/// What the left edge does on a page that has no history of its own.
struct ReturnSwipe {
    /// Whether there is a page to go back to. Asked as the finger comes down.
    var isAvailable: () -> Bool
    var onStart: () -> Void
    /// How far the finger has travelled from the edge.
    var onMove: (CGFloat) -> Void
    /// Whether the swipe goes through, and the finger's speed at release.
    var onEnd: (_ completes: Bool, _ velocity: CGFloat) -> Void

    /// Past half the page, or thrown that far.
    static func completes(translation: CGFloat, velocity: CGFloat, width: CGFloat) -> Bool {
        guard translation > 0, velocity > -100 else { return false }
        return translation + velocity * 0.25 > width * 0.5
    }
}

/// Holds the web view on screen and, during a swipe, its neighbours. All of
/// them are direct subviews: finishing a swipe only changes frames, so the
/// incoming page never leaves the view tree and cannot flash.
final class PageHostView: UIView {
    /// Space between two pages while they slide past each other.
    static let pageGap: CGFloat = 12

    /// A split pane's page starts below the status bar while its host fills
    /// the screen from the top edge.
    var contentTopInset: CGFloat = 0 {
        didSet { if contentTopInset != oldValue { setNeedsLayout() } }
    }

    /// Fixed size the current page lays out at while a split handle drags.
    /// The host keeps its own (moving) bounds and clips the page, so dragging
    /// never relayouts the document frame by frame.
    var contentSize: CGSize? {
        didSet {
            guard contentSize != oldValue else { return }
            clipsToBounds = contentSize != nil || hasTopClip
            setNeedsLayout()
            layoutIfNeeded()
        }
    }

    /// The host rounds its own top corners while a page flies as a card.
    private var hasTopClip = false

    /// The finger came down on this host's page.
    var onTouch: (() -> Void)? {
        didSet {
            touchObserver.onTouch = onTouch
            // Only a split listens: an ordinary page keeps its touches to itself.
            touchObserver.isEnabled = onTouch != nil
        }
    }

    private let touchObserver = PaneTouchRecognizer()

    var returnSwipe: ReturnSwipe?
    /// Not the system's edge pan: in landscape that one never begins in the
    /// strip beside the page.
    private let returnPan = UIPanGestureRecognizer()
    /// How far into the page a swipe from its edge may start.
    private static let returnEdge: CGFloat = 20

    private var current: WKWebView?
    private var previousPeek: PeekingPage?
    private var nextPeek: PeekingPage?
    private let previousShot = UIImageView()
    private let nextShot = UIImageView()
    /// Each page's color, from the top of the screen to the bottom. A page is
    /// a whole screen while it slides, not just the part the web view fills.
    private let currentBacking = UIView()
    private let previousBacking = UIView()
    private let nextBacking = UIView()
    private var topOverflow: CGFloat = 0
    private var currentTopOverflow: CGFloat = 0
    /// Told the width the page's web views were last laid out at, once it has
    /// changed. The page's zoom lays the document out at `width / zoom`, so a
    /// rotation or a resize asks the model for it again.
    var pageWidthDidChange: ((CGFloat) -> Void)?
    private var laidOutWidth: CGFloat = 0
    /// Whether the page shown is a locked private one.
    var isLocked: (() -> Bool)?
    /// Over the page's own place only, never the rest of the browser: the
    /// dark of its cover, laid the moment the page locks. SwiftUI draws the
    /// cover itself on its next pass; this one is already there when the
    /// system takes the app switcher's picture as the app leaves.
    private let lockCover = UIView()
    private var lockObserver: NSObjectProtocol?

    override init(frame: CGRect) {
        super.init(frame: frame)
        clipsToBounds = false
        touchObserver.isEnabled = false
        addGestureRecognizer(touchObserver)
        returnPan.maximumNumberOfTouches = 1
        returnPan.delegate = self
        returnPan.addTarget(self, action: #selector(returnPanned))
        lockCover.backgroundColor = UIColor(Palette.background(.dark))
        lockCover.isHidden = true
        lockCover.isUserInteractionEnabled = false
        lockObserver = NotificationCenter.default.addObserver(
            forName: PrivateTabLock.didLock, object: nil, queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.applyLock() }
        }
        for backing in [currentBacking, previousBacking, nextBacking] {
            backing.isHidden = true
            addSubview(backing)
        }
        for shot in [previousShot, nextShot] {
            shot.contentMode = .scaleAspectFill
            shot.clipsToBounds = true
            shot.isHidden = true
            addSubview(shot)
        }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    deinit {
        if let lockObserver { NotificationCenter.default.removeObserver(lockObserver) }
    }

    /// The swipe is the window's: in landscape the screen's edge lies beside
    /// the page, in the strip the sensor housing keeps clear.
    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard returnPan.view !== window else { return }
        returnPan.view?.removeGestureRecognizer(returnPan)
        window?.addGestureRecognizer(returnPan)
    }

    /// At the page's left edge or in the strip beside it, with nothing in front.
    private func startsAtEdge(_ touch: UITouch) -> Bool {
        guard let touched = touch.view else { return false }
        let point = touch.location(in: self)
        guard point.x < Self.returnEdge, point.y >= 0, point.y < bounds.height else { return false }
        return touched.isDescendant(of: self) || (point.x < 0 && isDescendant(of: touched))
    }

    /// Only a sideways pull to the right is the swipe; anything else scrolls.
    override func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer === returnPan else { return super.gestureRecognizerShouldBegin(recognizer) }
        let velocity = returnPan.velocity(in: window)
        return velocity.x > abs(velocity.y)
    }

    /// The host goes while the finger is still down: the swipe ends without
    /// the page. A turn later, as this comes in the middle of a view update.
    func abandonReturnSwipe() {
        let swipe = returnSwipe
        returnSwipe = nil
        guard returnPan.state == .began || returnPan.state == .changed else { return }
        DispatchQueue.main.async { swipe?.onEnd(false, 0) }
    }

    @objc private func returnPanned() {
        // In the window: the host itself moves with the finger.
        let translation = returnPan.translation(in: window).x
        let velocity = returnPan.velocity(in: window).x
        switch returnPan.state {
        case .began:
            returnSwipe?.onStart()
            returnSwipe?.onMove(max(0, translation))
        case .changed:
            returnSwipe?.onMove(max(0, translation))
        case .ended:
            returnSwipe?.onEnd(
                ReturnSwipe.completes(translation: translation, velocity: velocity, width: bounds.width),
                velocity
            )
        case .cancelled, .failed:
            returnSwipe?.onEnd(false, 0)
        default:
            break
        }
    }

    /// Hides the site of a locked page, or shows it again once unlocked.
    private func applyLock() {
        let locked = current != nil && (isLocked?() ?? false)
        current?.isHidden = locked
        lockCover.isHidden = !locked
        if locked {
            if lockCover.superview !== self { addSubview(lockCover) }
            bringSubviewToFront(lockCover)
            lockCover.frame = Self.screen(bounds, overflow: currentTopOverflow)
        }
    }

    func show(
        current: WKWebView?,
        previous: PeekingPage?,
        next: PeekingPage?,
        slidingColor: UIColor?,
        topOverflow: CGFloat
    ) {
        let wanted = [current, previous?.webView, next?.webView].compactMap { $0 }
        var released: [WKWebView] = []
        for case let view as WKWebView in subviews where !wanted.contains(where: { $0 === view }) {
            view.removeFromSuperview()
            // Hidden only while this host covered it; the next host decides.
            view.isHidden = false
            released.append(view)
        }
        // A web view showing a player in fullscreen sits in WebKit's own
        // window, with a placeholder here. Taken back, it would leave that
        // window black, so it stays until `fullscreenEnded`.
        for view in wanted where view.superview !== self && !Self.isInFullscreen(view) {
            view.autoresizingMask = []
            addSubview(view)
        }
        self.current = current
        Self.hosts.add(self)
        // A web view can be wanted by two hosts for a moment: a link preview
        // that becomes a tab hands its live web view to the page's host, and
        // the card's host may update once more and take it back before it is
        // dismantled. Whatever this host lets go returns to a host that still
        // shows it, so the page never stays blank.
        for view in released where view.superview == nil {
            Self.hosts.allObjects
                .first { $0 !== self && $0.shows(view) }?
                .reattach(view)
        }
        previousPeek = previous
        nextPeek = next
        self.topOverflow = topOverflow
        currentBacking.backgroundColor = slidingColor
        currentBacking.isHidden = slidingColor == nil
        previousBacking.backgroundColor = previous?.color
        previousBacking.isHidden = previous == nil
        nextBacking.backgroundColor = next?.color
        nextBacking.isHidden = next == nil
        previousShot.image = previous?.shot
        nextShot.image = next?.shot
        previousShot.isHidden = previous?.shot == nil
        nextShot.isHidden = next?.shot == nil
        // A web view that was hidden for a lock and moved on shows again.
        for case let view as WKWebView in subviews where view !== current && view.isHidden {
            view.isHidden = false
        }
        applyLock()
        // A neighbour appears at its place. Laid out only inside the slide that
        // shows it, its strip of color would travel there across the screen.
        UIView.performWithoutAnimation { placeNeighbours() }
        setNeedsLayout()
        layoutIfNeeded()
    }

    /// Every live host, so a released web view can find the one showing it.
    private static let hosts = NSHashTable<PageHostView>.weakObjects()

    private static func isInFullscreen(_ view: WKWebView) -> Bool {
        view.fullscreenState != .notInFullscreen
    }

    /// WebKit put the web view back where it took it from. The browser may
    /// have moved on meanwhile: it goes to the host that shows it now, or
    /// away if none does.
    static func fullscreenEnded(_ view: WKWebView) {
        if let host = hosts.allObjects.first(where: { $0.shows(view) }) {
            host.reattach(view)
        } else if view.superview is PageHostView {
            view.removeFromSuperview()
        }
    }

    private func shows(_ view: WKWebView) -> Bool {
        current === view || previousPeek?.webView === view || nextPeek?.webView === view
    }

    private func reattach(_ view: WKWebView) {
        view.autoresizingMask = []
        addSubview(view)
        // A page locked meanwhile keeps its site hidden here too.
        applyLock()
        // A page that loaded elsewhere, in fullscreen above all, was zoomed
        // for that width: the next layout reports this one again.
        laidOutWidth = 0
        setNeedsLayout()
        layoutIfNeeded()
    }

    /// The backing carries the top corners, which sit above the web view; the
    /// web view rounds only the bottom ones. It keeps masking at zero, so the
    /// corners can still animate on their way back to square.
    func setCornerRadius(_ radius: CGFloat) {
        currentBacking.layer.cornerRadius = radius
        currentBacking.layer.cornerCurve = .continuous
        lockCover.layer.cornerRadius = radius
        lockCover.layer.cornerCurve = .continuous
        current?.layer.cornerCurve = .continuous
        current?.layer.maskedCorners = [.layerMinXMaxYCorner, .layerMaxXMaxYCorner]
        current?.layer.masksToBounds = true
        current?.layer.cornerRadius = radius
    }

    /// Corners as `setCornerRadius` gives them, for the page before. Once it is
    /// the current one again, it gets that one's.
    func setPreviousCornerRadius(_ radius: CGFloat) {
        previousBacking.layer.cornerRadius = radius
        previousBacking.layer.cornerCurve = .continuous
        guard let web = previousPeek?.webView, web !== current else { return }
        web.layer.cornerCurve = .continuous
        web.layer.maskedCorners = [.layerMinXMaxYCorner, .layerMaxXMaxYCorner]
        web.layer.masksToBounds = true
        web.layer.cornerRadius = radius
    }

    /// A flying page has no strip above it, so the host rounds its top
    /// corners itself; nil lets the page and its neighbours reach past it again.
    func setTopClip(_ radius: CGFloat?) {
        hasTopClip = radius != nil
        layer.maskedCorners = [.layerMinXMinYCorner, .layerMaxXMinYCorner]
        layer.cornerCurve = .continuous
        layer.cornerRadius = radius ?? 0
        clipsToBounds = hasTopClip || contentSize != nil
    }

    /// How far the current page's color reaches up into the status bar.
    /// Called inside the SwiftUI animation, so the strip shrinks with the page.
    func setCurrentTopOverflow(_ overflow: CGFloat) {
        guard overflow != currentTopOverflow else { return }
        currentTopOverflow = overflow
        currentBacking.frame = Self.screen(bounds, overflow: overflow)
        lockCover.frame = currentBacking.frame
    }

    private static func screen(_ bounds: CGRect, overflow: CGFloat) -> CGRect {
        CGRect(x: 0, y: -overflow, width: bounds.width, height: bounds.height + overflow)
    }

    /// How far each web view reaches up past the host: on iOS 26 a page runs
    /// on under the status bar, as in Safari, with its layout viewport kept
    /// below it. Earlier systems have no inset for that, so the page stops
    /// at the host's top and only its color goes on up.
    private var webViewOverflow: CGFloat {
        if #available(iOS 26.0, *) { return topOverflow }
        return 0
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        // A fixed content size keeps the page anchored at the host's top-left
        // while the pane's moving edge clips or reveals the rest.
        let pageSize = contentSize ?? bounds.size
        // A new host takes over a live page before it has a size of its own.
        // The page keeps its last one until then: laid out at no width, it
        // would show itself wrapped into a narrow column for a moment.
        guard pageSize.width > 0, pageSize.height > 0 else { return }
        var page = Self.screen(CGRect(origin: .zero, size: pageSize), overflow: webViewOverflow)
        if #unavailable(iOS 26.0), contentTopInset > 0 {
            // No inset inside the web view before iOS 26: a split pane's page
            // itself starts below the status bar.
            page.origin.y += contentTopInset
            page.size.height = max(1, page.height - contentTopInset)
        }
        let isInFullscreen = current.map(Self.isInFullscreen) ?? false
        if !isInFullscreen { current?.frame = page }
        placeNeighbours()
        // Before iOS 26 the frame itself stays clear of the status bar, so
        // there is nothing to clear inside it, nor to cut off its picture.
        var clearance = webViewOverflow
        if #available(iOS 26.0, *) { clearance = max(clearance, contentTopInset) }
        for view in [current, previousPeek?.webView, nextPeek?.webView] {
            (view as? MiniBrowserWebView)?.setTopClearance(clearance)
        }
        currentBacking.frame = Self.screen(bounds, overflow: currentTopOverflow)
        lockCover.frame = currentBacking.frame
        // The web views now hold their new width: a page zoom is laid out
        // against it, so a rotation has to reach the page's model.
        if !isInFullscreen, abs(pageSize.width - laidOutWidth) > 0.5 {
            laidOutWidth = pageSize.width
            pageWidthDidChange?(pageSize.width)
        }
    }

    private func placeNeighbours() {
        let step = bounds.width + Self.pageGap
        let page = Self.screen(bounds, overflow: webViewOverflow)
        previousPeek?.webView?.frame = page.offsetBy(dx: -step, dy: 0)
        nextPeek?.webView?.frame = page.offsetBy(dx: step, dy: 0)
        let screen = Self.screen(bounds, overflow: topOverflow)
        previousBacking.frame = screen.offsetBy(dx: -step, dy: 0)
        nextBacking.frame = screen.offsetBy(dx: step, dy: 0)
        // Under the live page, which paints over it once it has loaded. Sized
        // by its own proportions, so the picture is not cropped from the top.
        for (shot, dx) in [(previousShot, -step), (nextShot, step)] {
            let ratio = shot.image.map { $0.size.height / max($0.size.width, 1) } ?? 0
            shot.frame = CGRect(x: dx, y: 0, width: bounds.width, height: bounds.width * ratio)
        }
    }
}

extension PageHostView: UIGestureRecognizerDelegate {
    /// Without a page to return to the touch is the page's and WebKit's alone.
    func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        recognizer !== returnPan || (startsAtEdge(touch) && returnSwipe?.isAvailable() == true)
    }

    /// The page scrolls only once the swipe is ruled out, or a page that
    /// scrolls sideways would take it.
    func gestureRecognizer(
        _ recognizer: UIGestureRecognizer,
        shouldBeRequiredToFailBy other: UIGestureRecognizer
    ) -> Bool {
        guard recognizer === returnPan, other is UIPanGestureRecognizer,
              let scrollView = other.view as? UIScrollView else { return false }
        return scrollView.isDescendant(of: self)
    }
}

/// Reports the first finger down on a page without taking anything from the
/// page. It recognizes alongside WebKit's own tap, pan and pinch gestures and
/// never cancels touches, so the first touch in an inactive split pane both
/// reaches the page and moves the active pane there.
private final class PaneTouchRecognizer: UIGestureRecognizer, UIGestureRecognizerDelegate {
    var onTouch: (() -> Void)?
    private var fired = false

    init() {
        super.init(target: nil, action: nil)
        cancelsTouchesInView = false
        delaysTouchesBegan = false
        delaysTouchesEnded = false
        delegate = self
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        guard !fired else { return }
        fired = true
        state = .began
        onTouch?()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        state = .ended
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        state = .cancelled
    }

    override func reset() {
        super.reset()
        fired = false
    }

    func gestureRecognizer(
        _ gestureRecognizer: UIGestureRecognizer,
        shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
    ) -> Bool {
        true
    }

    func gestureRecognizer(
        _ gestureRecognizer: UIGestureRecognizer,
        shouldBeRequiredToFailBy other: UIGestureRecognizer
    ) -> Bool {
        false
    }
}

/// Tap catcher above the page while the menu is open. A plain UIKit view,
/// removed with the menu, so it cannot leave a SwiftUI gesture on the web view.
struct PageDismissScrim: UIViewRepresentable {
    var onTap: () -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onTap: onTap)
    }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.backgroundColor = .clear
        view.isAccessibilityElement = true
        view.accessibilityTraits = .button
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tapped))
        view.addGestureRecognizer(tap)
        return view
    }

    func updateUIView(_ uiView: UIView, context: Context) {
        context.coordinator.onTap = onTap
    }

    final class Coordinator: NSObject {
        var onTap: () -> Void

        init(onTap: @escaping () -> Void) {
            self.onTap = onTap
        }

        @objc func tapped() {
            onTap()
        }
    }
}

/// The touch surface of the minimized address pill. UIKit, like
/// `PageDismissScrim`: a SwiftUI gesture over the web view let a long press
/// reach the page behind the pill. This view owns every touch that starts on
/// it, reports the press so the pill can give under the finger, and counts
/// only a short press as a tap. Held longer, the press lets go and does
/// nothing, so a long press is never a tap and never the page's either.
///
/// A finger that travels instead is the full bar's swipe (`onSwipe`): sideways
/// to the next tab, upwards to the tab switcher.
struct PillPressTarget: UIViewRepresentable {
    enum Swipe: Equatable {
        /// How far the finger is from where it came down.
        case moved(CGSize)
        /// Lifted there, at this speed in points per second.
        case ended(CGSize, velocity: CGSize)
        case cancelled
    }

    /// Longer than this, a press is no tap.
    static let tapLimit: CFTimeInterval = 0.55
    /// How far the finger moves before a press is no tap any more: it is a
    /// drag, or a swipe for the home indicator right below the pill.
    static let dragThreshold: CGFloat = 10

    var onPressChange: (Bool) -> Void
    var onTap: () -> Void
    /// Set on a pill beside a split's gap: the pill covers part of the
    /// handle's strip there, so a drag that starts on it moves the handle.
    var onDrag: ((SplitPillDrag) -> Void)?
    /// The bar's swipes, where the pill has no handle to move.
    var onSwipe: ((Swipe) -> Void)?
    /// How much of the target's bottom lies under the pill's glass. A pull up
    /// from there is meant for the home indicator, not for the tab switcher.
    var homeStrip: CGFloat = 0

    func makeCoordinator() -> Coordinator {
        Coordinator(onPressChange: onPressChange, onTap: onTap, onDrag: onDrag)
    }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.backgroundColor = .clear
        view.isExclusiveTouch = true
        let press = UILongPressGestureRecognizer(
            target: context.coordinator, action: #selector(Coordinator.pressed(_:))
        )
        press.minimumPressDuration = 0
        press.allowableMovement = .greatestFiniteMagnitude
        press.cancelsTouchesInView = true
        view.addGestureRecognizer(press)
        return view
    }

    func updateUIView(_ uiView: UIView, context: Context) {
        context.coordinator.onPressChange = onPressChange
        context.coordinator.onTap = onTap
        context.coordinator.onDrag = onDrag
        context.coordinator.onSwipe = onSwipe
        context.coordinator.homeStrip = homeStrip
    }

    static func dismantleUIView(_ uiView: UIView, coordinator: Coordinator) {
        coordinator.cancel()
    }

    final class Coordinator: NSObject {
        var onPressChange: (Bool) -> Void
        var onTap: () -> Void
        var onSwipe: ((Swipe) -> Void)?
        var homeStrip: CGFloat = 0
        private var swiping = false
        /// The finger came down under the glass, on the home indicator's side.
        private var startedOnHomeStrip = false
        /// The swipe's last stretch, for the speed it is let go at.
        private var trail: [(time: CFTimeInterval, point: CGPoint)] = []
        var onDrag: ((SplitPillDrag) -> Void)?
        /// On the screen, not on the pill: the pill moves along with the handle.
        private var startPoint: CGPoint = .zero
        private var dragging = false
        private var startedAt: CFTimeInterval = 0
        /// Still a candidate for a tap: short enough and on the pill.
        private var live = false
        private var timeout: DispatchWorkItem?

        init(
            onPressChange: @escaping (Bool) -> Void, onTap: @escaping () -> Void,
            onDrag: ((SplitPillDrag) -> Void)?
        ) {
            self.onPressChange = onPressChange
            self.onTap = onTap
            self.onDrag = onDrag
        }

        @objc func pressed(_ recognizer: UILongPressGestureRecognizer) {
            switch recognizer.state {
            case .began:
                startedAt = CACurrentMediaTime()
                startPoint = recognizer.location(in: nil)
                trail = [(startedAt, startPoint)]
                startedOnHomeStrip = recognizer.view.map {
                    recognizer.location(in: $0).y > $0.bounds.maxY - homeStrip
                } ?? false
                setLive(true)
                let work = DispatchWorkItem { [weak self] in self?.setLive(false) }
                timeout = work
                DispatchQueue.main.asyncAfter(deadline: .now() + PillPressTarget.tapLimit, execute: work)
            case .changed:
                if let onDrag {
                    let point = recognizer.location(in: nil)
                    let move = CGSize(width: point.x - startPoint.x, height: point.y - startPoint.y)
                    if !dragging, hasMoved(to: point) {
                        dragging = true
                        setLive(false)
                    }
                    if dragging {
                        onDrag(.moved(move))
                        return
                    }
                }
                let point = recognizer.location(in: nil)
                follow(point)
                if hasMoved(to: point) { setLive(false) }
                swipe(to: point)
            case .ended:
                let point = recognizer.location(in: nil)
                let move = CGSize(width: point.x - startPoint.x, height: point.y - startPoint.y)
                // A quick drag can come in one piece with the lift: no tap.
                if hasMoved(to: point) {
                    dragging = onDrag != nil
                    setLive(false)
                }
                follow(point)
                swipe(to: point)
                let tapped = live && CACurrentMediaTime() - startedAt <= PillPressTarget.tapLimit
                if dragging {
                    dragging = false
                    onDrag?(.ended(move))
                }
                if swiping {
                    swiping = false
                    onSwipe?(.ended(move, velocity: velocity))
                }
                cancel()
                if tapped { onTap() }
            default:
                cancel()
            }
        }

        func cancel() {
            timeout?.cancel()
            timeout = nil
            setLive(false)
            if dragging {
                dragging = false
                onDrag?(.cancelled)
            }
            if swiping {
                swiping = false
                onSwipe?(.cancelled)
            }
        }

        private func swipe(to point: CGPoint) {
            guard onDrag == nil, let onSwipe else { return }
            let move = CGSize(width: point.x - startPoint.x, height: point.y - startPoint.y)
            if !swiping {
                guard hasMoved(to: point) else { return }
                switch BrowserChromeGestures.classify(move, allowsUp: true) {
                case .none: return
                case .up where startedOnHomeStrip: return
                case .up, .sideways: swiping = true
                }
            }
            onSwipe(.moved(move))
        }

        private func follow(_ point: CGPoint) {
            let now = CACurrentMediaTime()
            trail.append((now, point))
            trail.removeAll { now - $0.time > 0.1 }
        }

        private var velocity: CGSize {
            guard let first = trail.first, let last = trail.last, last.time - first.time > 0.005 else { return .zero }
            let time = last.time - first.time
            return CGSize(width: (last.point.x - first.point.x) / time, height: (last.point.y - first.point.y) / time)
        }

        private func hasMoved(to point: CGPoint) -> Bool {
            hypot(point.x - startPoint.x, point.y - startPoint.y) >= PillPressTarget.dragThreshold
        }

        private func setLive(_ value: Bool) {
            guard live != value else { return }
            live = value
            onPressChange(value)
        }
    }
}

// MARK: - Color Parsing Helpers

extension Color {
    init?(hex: String) {
        var hexSanitized = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        hexSanitized = hexSanitized.replacingOccurrences(of: "#", with: "")

        var rgb: UInt64 = 0
        guard Scanner(string: hexSanitized).scanHexInt64(&rgb) else { return nil }

        let length = hexSanitized.count
        guard length == 6 || length == 8 || length == 3 else { return nil }

        if length == 6 {
            let r = Double((rgb & 0xFF0000) >> 16) / 255.0
            let g = Double((rgb & 0x00FF00) >> 8) / 255.0
            let b = Double(rgb & 0x0000FF) / 255.0
            self.init(red: r, green: g, blue: b)
        } else if length == 8 {
            let r = Double((rgb & 0xFF000000) >> 24) / 255.0
            let g = Double((rgb & 0x00FF0000) >> 16) / 255.0
            let b = Double((rgb & 0x0000FF00) >> 8) / 255.0
            let a = Double(rgb & 0x000000FF) / 255.0
            self.init(red: r, green: g, blue: b, opacity: a)
        } else {
            let r = Double((rgb & 0xF00) >> 8) / 15.0
            let g = Double((rgb & 0x0F0) >> 4) / 15.0
            let b = Double(rgb & 0x00F) / 15.0
            self.init(red: r, green: g, blue: b)
        }
    }

    init?(cssRGB: String) {
        let pattern = "rgba?\\(\\s*([0-9.]+)\\s*,\\s*([0-9.]+)\\s*,\\s*([0-9.]+)(?:\\s*,\\s*([0-9.]+))?\\s*\\)"
        guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive),
              let match = regex.firstMatch(in: cssRGB, options: [], range: NSRange(location: 0, length: cssRGB.utf16.count)) else {
            return nil
        }
        guard let rRange = Range(match.range(at: 1), in: cssRGB),
              let gRange = Range(match.range(at: 2), in: cssRGB),
              let bRange = Range(match.range(at: 3), in: cssRGB),
              let r = Double(cssRGB[rRange]),
              let g = Double(cssRGB[gRange]),
              let b = Double(cssRGB[bRange]) else {
            return nil
        }
        var a = 1.0
        if match.numberOfRanges > 4, let aRange = Range(match.range(at: 4), in: cssRGB), let parsedA = Double(cssRGB[aRange]) {
            a = parsedA
        }
        self.init(red: r / 255.0, green: g / 255.0, blue: b / 255.0, opacity: a)
    }
}

/// A dock button with a long-press menu, as UIKit's own `UIButton` with a
/// menu (Safari's tab button): a tap is its action, a hold opens the menu with
/// the system's timing and haptic. SwiftUI's `Menu` with a primary action sat
/// behind the dock's swipe gesture: it took too long and gave no haptic.
struct DockMenuButton: UIViewRepresentable {
    var systemImage: String
    var pointSize: CGFloat
    var ink: Color
    var accessibilityLabel: String
    var menuTitle: String
    var menuImage: String
    var menuEnabled: Bool
    var onTap: () -> Void
    var onMenuAction: () -> Void

    func makeUIView(context: Context) -> UIButton {
        let button = UIButton(configuration: .plain())
        button.showsMenuAsPrimaryAction = false
        button.setContentHuggingPriority(.defaultLow, for: .horizontal)
        button.setContentHuggingPriority(.defaultLow, for: .vertical)
        button.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        button.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
        update(button)
        return button
    }

    func updateUIView(_ button: UIButton, context: Context) {
        update(button)
    }

    private func update(_ button: UIButton) {
        var configuration = button.configuration ?? .plain()
        configuration.image = UIImage(systemName: systemImage)
        configuration.preferredSymbolConfigurationForImage = UIImage.SymbolConfiguration(
            pointSize: pointSize, weight: .semibold
        )
        configuration.baseForegroundColor = UIColor(ink)
        configuration.contentInsets = .zero
        button.configuration = configuration
        button.accessibilityLabel = accessibilityLabel

        let tap = onTap
        let menuAction = onMenuAction
        // Replacing the action keeps the button; only its closure changes.
        button.removeAction(identifiedBy: .init("dock.tap"), for: .primaryActionTriggered)
        button.addAction(UIAction(identifier: .init("dock.tap")) { _ in tap() }, for: .primaryActionTriggered)
        // Off, a hold opens nothing at all rather than a menu of one dead item.
        button.menu = menuEnabled ? UIMenu(children: [
            UIAction(
                title: menuTitle,
                image: UIImage(systemName: menuImage),
                attributes: .destructive
            ) { _ in menuAction() },
        ]) : nil
    }
}
