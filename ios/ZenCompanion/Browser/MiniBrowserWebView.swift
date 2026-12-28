import GameController
import WebKit
import UIKit

/// One finger's press on the page, and whether it is a long press.
///
/// WebKit asks for a link's menu about 0.17 s into a touch, long before the
/// system's own long press is through. A finger that rests briefly before it
/// scrolls gets asked about too, so the question alone must not open a preview.
struct LinkPress: Equatable {
    /// How long a finger has to rest on a link, as for the system's long press.
    static let holdDuration: TimeInterval = 0.5
    /// How far it may wander meanwhile, as for the system's long press.
    static let allowableMovement: CGFloat = 10

    let startedAt: TimeInterval
    let start: CGPoint
    /// When it was seen to be lifted, moved away or joined by a second finger.
    private(set) var overAt: TimeInterval?
    /// From then on it can never be a long press.
    var isOver: Bool { overAt != nil }

    init(startedAt: TimeInterval, start: CGPoint) {
        self.startedAt = startedAt
        self.start = start
    }

    mutating func move(to point: CGPoint, at now: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        if hypot(point.x - start.x, point.y - start.y) > Self.allowableMovement { end(at: now) }
    }

    mutating func end(at now: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        if overAt == nil { overAt = now }
    }

    /// Whether WebKit's question at `now` can still be about this press. On a
    /// busy phone it arrives late, well after the finger scrolled away or
    /// left. Only much later is it from something else, such as VoiceOver.
    func isAsked(at now: TimeInterval) -> Bool {
        guard let overAt else { return true }
        return now - overAt < 5
    }

    func remainingHold(at now: TimeInterval) -> TimeInterval {
        max(0, Self.holdDuration - (now - startedAt))
    }
}

/// Watches the finger on the page without ever taking a touch from it.
private final class LinkPressRecognizer: UIGestureRecognizer {
    /// The latest finger press, kept after its end. Nil for a mouse or
    /// trackpad, whose secondary click asks for the menu on purpose.
    private(set) var press: LinkPress? {
        didSet {
            guard press?.isOver != false, let ended = onOver else { return }
            onOver = nil
            ended()
        }
    }
    /// Runs once, as soon as the current press cannot be a long one any more
    /// or, after it was one, when the finger is gone.
    var onOver: (() -> Void)?

    init() {
        super.init(target: nil, action: nil)
        cancelsTouchesInView = false
        delaysTouchesEnded = false
    }

    override func canPrevent(_ other: UIGestureRecognizer) -> Bool { false }
    override func canBePrevented(by other: UIGestureRecognizer) -> Bool { false }

    // A hit test may pass through the page while an overlay takes the
    // touch. Only a touch delivered to this recognizer can offer an app.
    private(set) var lastPageTouchAt: CFTimeInterval = 0

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        guard let touch = touches.first else { return }
        lastPageTouchAt = CACurrentMediaTime()
        if numberOfTouches > 1 || touches.count > 1 {
            press?.end()
        } else if touch.type == .indirectPointer {
            press = nil
        } else {
            press = LinkPress(startedAt: touch.timestamp, start: touch.location(in: nil))
        }
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        guard let touch = touches.first else { return }
        press?.move(to: touch.location(in: nil))
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        press?.end()
        state = .failed
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        press?.end()
        state = .failed
    }
}

/// WKWebView for the mini-browser: the web content, nothing else.
///
/// The web view stays full-bleed: the glass bar floats over it and media keeps
/// running underneath. What must not run underneath is page *layout* — cookie
/// banners, sticky CTAs, consent bars with "Allow all" pinned to the bottom.
/// `obscuredContentInsets` (iOS 26) shrinks the layout viewport from the
/// bottom, so fixed and sticky page elements lay out above the bar while the
/// page's background still paints behind it. That is the same mechanism Safari
/// uses for its floating toolbar; plain `contentInset` would only add scroll
/// range and leave fixed banners under the glass.
///
/// The obscured inset adds no scroll range, so `contentInset.bottom` follows
/// the same clearance, or the end of a page would stay behind the bar.
///
/// On iOS 26 the top works the same way, as in Safari: the web view runs up
/// to the screen's edge, and `topClearance` keeps the page's layout viewport
/// below the status bar and the Dynamic Island. The page starts there and
/// fixed headers and banners sit there; only what scrolls past runs on under
/// the status bar, behind the system's soft scroll-edge blur.
///
/// What is left is WebKit's own chrome: the bottom scroll-edge pocket on
/// iOS 26, and the keyboard accessory, which is replaced by our own bar
/// (arrows plus Done) so it cannot stack under the floating toolbar.
@MainActor
final class MiniBrowserWebView: WKWebView {
    /// When a finger last came down on the page. A page that sends you
    /// elsewhere right after a touch is answering it; one that does so on its
    /// own is not (see `PopupBlocking`).
    private(set) var lastTouchAt: CFTimeInterval = 0
    /// Where that finger came down, in window coordinates. A long-pressed
    /// link's preview grows out of this point, so it reads as that link.
    private(set) var lastTouchPoint: CGPoint?
    private let linkPress = LinkPressRecognizer()
    var lastPageTouchAt: CFTimeInterval { linkPress.lastPageTouchAt }

    /// The pressed link, lifted off the page or grown into its preview.
    private var linkLift: LinkLiftView?
    /// Counts WebKit's questions, so only the latest one lifts and opens.
    private var linkQuestion = 0
    /// The press that has already opened its preview.
    private var openedPress: LinkPress?

    /// Follows a press on a link, from the moment WebKit asks for its menu.
    ///
    /// The link lifts off the page while the finger rests, and `open` gets the
    /// lifted link once the press is a long one. It says whether a preview
    /// grows out of it: the page then keeps the link's place empty until
    /// `endLinkLift`. A finger that lifts or scrolls first lays the link back
    /// down. Without a finger (a trackpad click, VoiceOver) it opens at once.
    ///
    /// `answer` gives WebKit its menu, and only when the finger is gone: an
    /// earlier answer makes the system lift the link a second time.
    func followLinkPress(
        on url: URL,
        answer: @escaping () -> Void,
        open: @escaping @MainActor (LinkLift?) -> Bool
    ) {
        let now = ProcessInfo.processInfo.systemUptime
        guard let press = linkPress.press, press.isAsked(at: now) else {
            answer()
            _ = open(nil)
            return
        }
        guard !press.isOver else {
            answer()
            return
        }
        let earlier = linkPress.onOver
        if openedPress == press {
            // Its preview is there already: nothing more to do but answer.
            linkPress.onOver = {
                earlier?()
                answer()
            }
            return
        }
        // Asked twice in one press: the later question takes over, and the
        // earlier one lifts or opens nothing any more. Its answer waits for
        // the finger too.
        linkQuestion += 1
        let question = linkQuestion
        endLinkLift()
        // The page's other long presses (selecting the text, dragging the
        // link) would go on under the preview: they sit this press out.
        let paused = pageLongPresses.filter(\.isEnabled)
        paused.forEach { $0.isEnabled = false }
        var opened = false
        linkPress.onOver = { [weak self] in
            earlier?()
            paused.forEach { $0.isEnabled = true }
            answer()
            if !opened, self?.linkQuestion == question { self?.linkLift?.layDown() }
        }
        // The same finger, still resting.
        let isResting: @MainActor () -> Bool = { [weak self] in
            guard let self, !opened, let current = self.linkPress.press else { return false }
            return self.linkQuestion == question && current == press && !self.scrollView.isDragging
        }
        if !UIAccessibility.isReduceMotionEnabled {
            let point = convert(press.start, from: nil)
            Task { @MainActor [weak self] in
                guard let self, let lift = await LinkLift.capture(url, at: point, in: self), isResting() else { return }
                let view = LinkLiftView(lift: lift, in: self)
                self.linkLift = view
                self.addSubview(view)
                view.liftUp(over: max(0.12, press.remainingHold(at: ProcessInfo.processInfo.systemUptime)))
            }
        }
        let hold = press.remainingHold(at: now)
        Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(hold))
            // After a stall the finger's moves may still be waiting in line:
            // they get to say first that it has scrolled away.
            if ProcessInfo.processInfo.systemUptime - now > hold + 0.05 {
                try? await Task.sleep(for: .milliseconds(50))
            }
            guard let self, isResting() else { return }
            opened = true
            self.openedPress = press
            // The system's own long press never completes here, so neither
            // does its haptic.
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            if open(self.linkLift?.lift) {
                self.linkLift?.handOver()
            } else {
                self.linkLift?.layDown()
            }
        }
    }

    /// The long presses WebKit keeps on its content, but not its quick ones
    /// (highlighting, looking at pictures), which a tap needs too.
    private var pageLongPresses: [UILongPressGestureRecognizer] {
        scrollView.subviews
            .flatMap { $0.gestureRecognizers ?? [] }
            .compactMap { $0 as? UILongPressGestureRecognizer }
            .filter { $0.minimumPressDuration >= 0.3 }
    }

    /// Another document is on screen: a press still waiting for its hold
    /// belongs to the one before, and opens nothing.
    func abandonLinkPress() {
        linkQuestion += 1
        endLinkLift()
    }

    /// The preview is gone: the page shows its link again.
    func endLinkLift() {
        linkLift?.removeFromSuperview()
        linkLift = nil
    }

    override init(frame: CGRect, configuration: WKWebViewConfiguration) {
        super.init(frame: frame, configuration: configuration)
        _ = OnScreenKeyboard.shared
        if #available(iOS 26.0, *) {
            NotificationCenter.default.addObserver(
                self,
                selector: #selector(keyboardWillChangeFrame),
                name: UIResponder.keyboardWillChangeFrameNotification,
                object: nil
            )
        }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError() }

    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        if event?.type == .touches {
            lastTouchAt = CACurrentMediaTime()
            lastTouchPoint = convert(point, to: nil)
        }
        return super.hitTest(point, with: event)
    }

    /// How far the page's layout viewport is pushed up from the bottom. Zero
    /// while the bar is tucked away, so the page uses the full height again.
    private(set) var bottomClearance: CGFloat = 0

    /// How far the page's layout viewport starts below the web view's top:
    /// the status bar's strip the web view runs under on iOS 26. Zero where
    /// the web view starts below it.
    private(set) var topClearance: CGFloat = 0

    /// True while a clearance change is settling. WebKit may clamp the scroll
    /// offset as part of it; the scroll observer must not read that as a scroll.
    private(set) var scrollClearanceIsChanging = false

    /// Runs after a clearance change has been applied and WebKit has had its
    /// say about the scroll offset. A smaller inset raises the maximum offset,
    /// a larger one can clamp the page; both move `contentOffset` without a
    /// finger, so the scroll observer has to re-base on it.
    var clearanceDidSettle: (() -> Void)?

    /// The page's pull-to-refresh control, held here so it can leave the
    /// scroll view while something covers the page and come back after.
    var refreshControl: UIRefreshControl? {
        didSet { syncRefreshControl() }
    }

    /// Whether the chrome allows a pull right now. The reader, the address
    /// editor and the error panel take it away; the find bar does too.
    private(set) var pullToRefreshAllowed = true

    /// Watches the find bar while it is up, since it goes away without a
    /// callback of its own.
    private var findBarWatcher: Task<Void, Never>?
    /// When the bar was asked to open. It gets a moment to appear before its
    /// absence counts, so a slow animation cannot bring the control back.
    private var findBarOpenedAt: Date?

    /// Runs after a refresh was ended by taking the control away. Ending it
    /// moves the offset without a finger, like the end of a pull does.
    var refreshWasEnded: (() -> Void)?
    /// The system find bar is gone again.
    var findBarDidClose: (() -> Void)?

    override var inputAccessoryView: UIView? { nil }

    func setPullToRefreshAllowed(_ allowed: Bool) {
        guard pullToRefreshAllowed != allowed else { return }
        pullToRefreshAllowed = allowed
        syncRefreshControl()
    }

    /// The system find bar was just asked to open. The refresh control leaves
    /// the top edge with it and comes back once the bar is dismissed.
    func findNavigatorDidPresent() {
        guard refreshControl != nil else { return }
        findBarOpenedAt = Date()
        if scrollView.refreshControl != nil {
            endRefresh()
            scrollView.refreshControl = nil
        }
        watchFindBar()
    }

    /// Puts the refresh control in the scroll view only while the page is
    /// clear to pull. The find bar sits at the same top edge, so it wins
    /// while it is visible.
    func syncRefreshControl() {
        guard let refreshControl else { return }
        let findBarIsUp = findBarIsOpening || findInteraction?.isFindNavigatorVisible == true
        let wanted = pullToRefreshAllowed && !findBarIsUp
        if wanted {
            if scrollView.refreshControl !== refreshControl {
                scrollView.refreshControl = refreshControl
            }
            stopWatchingFindBar()
            return
        }
        if scrollView.refreshControl != nil {
            // Leaving the spinner behind would keep the page's top inset.
            endRefresh()
            scrollView.refreshControl = nil
        }
        guard findBarIsUp else { return }
        watchFindBar()
    }

    /// True while the bar has just been asked to open and may still be on its
    /// way in.
    private var findBarIsOpening: Bool {
        guard let findBarOpenedAt else { return false }
        return Date().timeIntervalSince(findBarOpenedAt) < 2
    }

    /// Ends a pull that the chrome took away, and lets the bar re-base on the
    /// offset move that follows.
    private func endRefresh() {
        guard let refreshControl, refreshControl.isRefreshing else { return }
        refreshControl.endRefreshing()
        refreshWasEnded?()
    }

    /// The find interaction has no dismissal callback, so its visibility is
    /// read until it is gone, then the control comes back.
    private func watchFindBar() {
        guard findBarWatcher == nil else { return }
        findBarWatcher = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(400))
                guard !Task.isCancelled, let self else { return }
                if self.findInteraction?.isFindNavigatorVisible == true {
                    // Seen: from here on only its dismissal matters.
                    self.findBarOpenedAt = nil
                    continue
                }
                guard !self.findBarIsOpening else { continue }
                // Done: the next bar starts a watcher of its own.
                self.syncRefreshControl()
                self.stopWatchingFindBar()
                return
            }
        }
    }

    /// The bar is gone, whichever way that was noticed: by the watcher, or
    /// by a layout pass that found it closed first. Either way the browser's
    /// own bar hears of it, or it would stay hidden.
    private func stopWatchingFindBar() {
        findBarOpenedAt = nil
        guard let watcher = findBarWatcher else { return }
        watcher.cancel()
        findBarWatcher = nil
        findBarDidClose?()
    }

    /// The page's own bottom edge stays clear of the chrome. Values are
    /// clamped and de-duplicated so a re-layout of the view does not make
    /// WebKit reflow the page for nothing.
    func setBottomClearance(_ clearance: CGFloat) {
        let target = max(0, clearance.rounded())
        guard abs(target - bottomClearance) > 0.5 else { return }
        bottomClearance = target
        pauseScrollAnchoring()
        applyClearances()
    }

    /// WebKit keeps the first element it finds on screen in place when the
    /// page's layout changes, by scrolling the page along. An element that is
    /// centred in the viewport (often an invisible loading spinner) moves when
    /// the viewport grows or shrinks with the bar, and WebKit would scroll the
    /// whole page after it: a visible jump each time the bar folds or opens.
    /// So the page goes without that correction while the bar changes size.
    ///
    /// Not waited for: WebKit hands the page its messages in order, so the
    /// script has run before the new viewport arrives.
    private func pauseScrollAnchoring() {
        guard url != nil else { return }
        evaluateJavaScript(Self.pauseScrollAnchoringScript, in: nil, in: .defaultClient)
    }

    /// A style sheet of its own, so the page's elements stay untouched. Each
    /// call starts the wait over; the page is then as it was.
    private static let pauseScrollAnchoringScript = """
    (() => {
      if (!CSS.supports("overflow-anchor", "none")) return;
      const state = window.__taraScrollAnchoring ??= { sheet: new CSSStyleSheet(), timer: 0 };
      if (!state.sheet.cssRules.length) state.sheet.replaceSync(":root, body { overflow-anchor: none !important; }");
      if (!document.adoptedStyleSheets.includes(state.sheet)) document.adoptedStyleSheets.push(state.sheet);
      clearTimeout(state.timer);
      state.timer = setTimeout(() => {
        document.adoptedStyleSheets = document.adoptedStyleSheets.filter((sheet) => sheet !== state.sheet);
      }, 600);
    })()
    """

    /// The page's top edge stays clear of the status bar the web view runs
    /// under. Set by the view that lays the web view out, together with its
    /// frame, so the page never starts lower or higher than the screen it is on.
    func setTopClearance(_ clearance: CGFloat) {
        let target = max(0, clearance.rounded())
        guard abs(target - topClearance) > 0.5 else { return }
        topClearance = target
        configureScrollEdgeEffects()
        applyClearances()
    }

    /// The soft blur under the status bar goes while the page flies as a
    /// card, or it would blur the page's first lines, in its picture too.
    func setTopEdgeHidden(_ hidden: Bool) {
        guard hidden != topEdgeHidden else { return }
        topEdgeHidden = hidden
        configureScrollEdgeEffects()
    }

    private var topEdgeHidden = false

    private var fullscreenObservation: NSKeyValueObservation?

    /// In fullscreen the web view belongs to WebKit; once back, it goes to
    /// the host that shows it and takes on what changed meanwhile.
    private func observeFullscreen() {
        guard fullscreenObservation == nil else { return }
        fullscreenObservation = observe(\.fullscreenState) { [weak self] _, _ in
            // WebKit restores its own state in the same turn, so ours follows.
            DispatchQueue.main.async {
                guard let self, self.fullscreenState == .notInFullscreen else { return }
                PageHostView.fullscreenEnded(self)
                self.applyClearances()
            }
        }
    }

    /// iOS 26 no longer adds the keyboard to a scroll view whose
    /// `contentInsetAdjustmentBehavior` is `.never`, so the page does it here.
    private(set) var keyboardOverlap: CGFloat = 0

    func setKeyboardOverlap(_ overlap: CGFloat) {
        let target = max(0, overlap.rounded())
        guard abs(target - keyboardOverlap) > 0.5 else { return }
        keyboardOverlap = target
        applyClearances()
    }

    /// The keyboard in screen coordinates while a field of this page has it.
    private var keyboardFrame: CGRect?

    @available(iOS 26.0, *)
    @objc private func keyboardWillChangeFrame(_ note: Notification) {
        guard !isRefreshingSuggestions else { return }
        let isOurs = scrollView.subviews.contains(where: \.isFirstResponder)
        keyboardFrame = isOurs ? note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect : nil
        updateKeyboardOverlap()
    }

    /// Also runs on layout: turning the device or resizing the page moves its
    /// bottom edge, and the keyboard may have been reported before that.
    private func updateKeyboardOverlap() {
        guard let keyboardFrame, let screen = window?.screen else { return setKeyboardOverlap(0) }
        setKeyboardOverlap(Self.keyboardOverlap(
            page: convert(bounds, to: screen.coordinateSpace),
            keyboard: keyboardFrame,
            screen: screen.bounds
        ))
    }

    /// How much of the page's bottom the keyboard covers. A floating iPad
    /// keyboard ends above the screen's bottom edge: the page shows below it
    /// and it can be moved away, so it takes no room.
    static func keyboardOverlap(page: CGRect, keyboard: CGRect, screen: CGRect) -> CGFloat {
        guard keyboard.maxY >= screen.maxY - 0.5 else { return 0 }
        return max(0, page.maxY - keyboard.minY)
    }

    /// The page is moving from the link sheet into a tab, where it reaches up
    /// behind the status bar: the line the reader is on moves along with the
    /// clearance, once.
    var keepsLineOnNewTop = false

    private func applyClearances() {
        // A fullscreen player has no chrome over it to stay clear of.
        guard fullscreenState == .notInFullscreen else { return }
        scrollClearanceIsChanging = true
        if #available(iOS 26.0, *) { applyObscuredInsets() }
        // The keyboard covers the bar, so the two do not add up.
        let bottomInset = max(bottomClearance, keyboardOverlap)
        if abs(scrollView.contentInset.bottom - bottomInset) > 0.5 {
            let growth = bottomInset - scrollView.contentInset.bottom
            let insets = scrollView.adjustedContentInset
            let offset = scrollView.contentOffset.y
            let endOffset = scrollView.contentSize.height + insets.bottom - scrollView.bounds.height
            let atEnd = offset > -insets.top + 0.5 && offset >= endOffset - 0.5
            scrollView.contentInset.bottom = bottomInset
            scrollView.verticalScrollIndicatorInsets.bottom = bottomInset
            // Scrolling the last lines clear of an open bar would fold it again,
            // so a page at its end moves up with it, timed like `barMotion`.
            // With the keyboard, WebKit scrolls to the field itself.
            if atEnd, growth > 0, keyboardOverlap == 0 {
                let follow = { self.scrollView.contentOffset.y = endOffset + growth }
                if UIAccessibility.isReduceMotionEnabled {
                    UIView.animate(withDuration: 0.15, delay: 0, options: [.curveEaseOut, .allowUserInteraction], animations: follow)
                } else {
                    UIView.animate(springDuration: 0.35, bounce: 0.14, options: .allowUserInteraction, animations: follow)
                }
            }
        }

        // The offset WebKit settles on is not known synchronously: it may
        // clamp during the next layout pass instead.
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.clearanceDidSettle?()
            DispatchQueue.main.async { [weak self] in
                guard let self else { return }
                self.clearanceDidSettle?()
                self.scrollClearanceIsChanging = false
            }
        }
    }

    @available(iOS 26.0, *)
    private func applyObscuredInsets() {
        var insets = obscuredContentInsets
        insets.top = topClearance
        insets.bottom = bottomClearance
        obscuredContentInsets = insets
        // The obscured inset keeps fixed elements out from under the status
        // bar, but does not let the page scroll down past its top: the
        // content inset gives the page's first line its place below the bar.
        if abs(scrollView.contentInset.top - topClearance) > 0.5 {
            let atTop = scrollView.contentOffset.y <= -scrollView.adjustedContentInset.top + 0.5
            let line = scrollView.contentOffset.y + scrollView.contentInset.top
            scrollView.contentInset.top = topClearance
            scrollView.verticalScrollIndicatorInsets.top = topClearance
            // A page resting at its top stays there, below the bar.
            if atTop {
                scrollView.contentOffset.y = -scrollView.adjustedContentInset.top
            } else if keepsLineOnNewTop {
                scrollView.contentOffset.y = line - topClearance
            }
            keepsLineOnNewTop = false
        }
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        if linkPress.view == nil { addGestureRecognizer(linkPress) }
        observeFullscreen()
        configureScrollEdgeEffects()
        installKeyboardAccessory()
        syncRefreshControl()
    }

    /// The bar is a floating panel, not a scroll edge: no pocket below it.
    /// The top gets the system's soft blur while the page runs under the
    /// status bar, and nothing where it starts below it.
    private func configureScrollEdgeEffects() {
        if #available(iOS 26.0, *) {
            scrollView.bottomEdgeEffect.isHidden = true
            scrollView.topEdgeEffect.isHidden = topClearance <= 0 || topEdgeHidden
            scrollView.topEdgeEffect.style = .soft
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        installKeyboardAccessory()
        updateKeyboardOverlap()
        // The find bar can appear and go without a callback; every layout pass
        // checks whether the refresh control belongs in the scroll view now.
        syncRefreshControl()
    }

    /// With a hardware keyboard, iOS goes on offering what belongs in the field
    /// the page has just left. Giving the input away and taking it back makes it
    /// look again; reloading the input views does not. A field of our own holds
    /// it in between, so that the bar above the keyboard stays.
    ///
    /// Never with the keyboard on screen: iOS gets the new field right there by
    /// itself, and WebKit would not open that keyboard again.
    /// Returns whether it did.
    func refreshSuggestionsForHardwareKeyboard() -> Bool {
        // VoiceOver would announce the field a second time.
        guard Self.hasHardwareKeyboard, !showsKeyboardOnScreen, !UIAccessibility.isVoiceOverRunning,
              let content = scrollView.subviews.first(where: { $0.isFirstResponder }),
              // Half a Japanese word would be lost.
              (content as? UITextInput)?.markedTextRange == nil else { return false }
        let holder = UITextField(frame: CGRect(x: 0, y: 0, width: 1, height: 1))
        holder.alpha = 0.01
        holder.isAccessibilityElement = false
        holder.autocorrectionType = .no
        holder.inputAccessoryView = content.inputAccessoryView
        isRefreshingSuggestions = true
        defer { isRefreshingSuggestions = false }
        addSubview(holder)
        UIView.performWithoutAnimation {
            if holder.becomeFirstResponder() { content.becomeFirstResponder() }
        }
        holder.removeFromSuperview()
        return true
    }

    private var isRefreshingSuggestions = false

    private static var hasHardwareKeyboard: Bool {
        #if targetEnvironment(simulator)
        // The simulator types with one, but does not list it.
        true
        #else
        GCKeyboard.coalesced != nil
        #endif
    }

    /// With a hardware keyboard, only the bar above the keyboard is left of it.
    private var showsKeyboardOnScreen: Bool {
        guard let screen = window?.screen else { return true }
        let bar = scrollView.subviews.first { $0.isFirstResponder }?.inputAccessoryView?.frame.height ?? 0
        return OnScreenKeyboard.shared.frame.intersection(screen.bounds).height > bar + 120
    }

    /// WKContentView (not WKWebView) owns the keyboard accessory. It is given
    /// our own bar, with arrows to move between the page's fields and a
    /// checkmark to finish, so a page field can always be closed.
    private func installKeyboardAccessory() {
        for view in scrollView.subviews {
            let name = NSStringFromClass(type(of: view))
            guard name.contains("WKContent") else { continue }
            view.inputAssistantItem.leadingBarButtonGroups = []
            view.inputAssistantItem.trailingBarButtonGroups = []
            WebKitFormAccessoryInstaller.install(
                on: view,
                accessory: WebKeyboardAccessory(webView: self)
            )
        }
    }
}

/// Where the keyboard is, whoever has it. A page cannot tell by itself: with a
/// hardware keyboard, iOS reports the frame before the page's field has focus.
@MainActor
private final class OnScreenKeyboard {
    static let shared = OnScreenKeyboard()
    private(set) var frame = CGRect.zero

    private init() {
        // Asked early: the system looks for keyboards from the first question on.
        DispatchQueue.main.async { _ = GCKeyboard.coalesced }
        NotificationCenter.default.addObserver(
            self, selector: #selector(changed), name: UIResponder.keyboardWillChangeFrameNotification, object: nil
        )
    }

    @objc private func changed(_ note: Notification) {
        frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect ?? .zero
    }
}

/// Overrides `inputAccessoryView` on WebKit's internal content view so the
/// page's keyboard gets our bar instead of the system one.
///
/// The getter is replaced once on WebKit's own `WKContentView` class. The
/// content view keeps its class: swapping it (`object_setClass`) threw away a
/// key-value observer's class that was on the view at that moment, and
/// removing that observer later crashed the app. Content views without a bar
/// of ours (other web views) still get WebKit's own accessory.
@MainActor
private enum WebKitFormAccessoryInstaller {
    private static let lock = NSLock()
    /// One key per content view; associated objects keep the bar alive.
    private static let accessoryKey = UnsafeMutablePointer<UInt8>.allocate(capacity: 1)
    private static var patchedClass: AnyClass?

    static func install(on contentView: UIView, accessory: UIView) {
        lock.lock()
        defer { lock.unlock() }

        // Layout runs often; the bar is installed once per content view.
        guard objc_getAssociatedObject(contentView, accessoryKey) == nil else { return }
        guard patchGetter(for: contentView) else { return }
        objc_setAssociatedObject(
            contentView,
            accessoryKey,
            accessory,
            .OBJC_ASSOCIATION_RETAIN_NONATOMIC
        )
    }

    /// Replaces the getter on `WKContentView` the first time. False when the
    /// view is not one (a future WebKit may rename it).
    private static func patchGetter(for contentView: UIView) -> Bool {
        if let patchedClass { return contentView.isKind(of: patchedClass) }
        guard let target = NSClassFromString("WKContentView"),
              contentView.isKind(of: target) else { return false }

        let selector = #selector(getter: UIResponder.inputAccessoryView)
        guard let method = class_getInstanceMethod(target, selector) else { return false }
        typealias Getter = @convention(c) (AnyObject, Selector) -> UIView?
        let original = unsafeBitCast(method_getImplementation(method), to: Getter.self)
        let block: @convention(block) (AnyObject) -> UIView? = { view in
            if let ours = objc_getAssociatedObject(view, accessoryKey) as? UIView {
                return ours
            }
            return original(view, selector)
        }
        let replacement = imp_implementationWithBlock(block)
        // Adds the override when only a superclass has the getter; otherwise
        // replaces WebKit's own implementation (kept as `original`).
        if !class_addMethod(target, selector, replacement, method_getTypeEncoding(method)) {
            method_setImplementation(method, replacement)
        }
        patchedClass = target
        return true
    }
}
