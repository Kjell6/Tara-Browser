import SwiftUI
import UIKit

/// The reader's "links from other apps open in a sheet" setting. Off by default.
@MainActor
enum LinkSheetSetting {
    static func enabled(in preferences: PreferencesStoring) -> Bool {
        preferences.bool(PreferenceKeys.openLinksInSheet, scope: .standard)
    }
}

/// What the browser does differently inside the link sheet.
struct LinkSheetControls {
    /// The strip above the page, where the sheet's grabber lies.
    static let topInset: CGFloat = 16

    /// The sheet's page becomes a tab of the browser.
    var onKeep: () -> Void
    var onClose: () -> Void
    /// The home indicator's strip inside the sheet: none on an iPad, where the
    /// sheet ends above the screen's edge.
    var safeBottom: () -> CGFloat = { 0 }
    /// From the sheet's bottom down to the window's.
    var bottomGap: () -> CGFloat = { 0 }
}

/// A link another app handed over, in a sheet above whatever the app shows.
///
/// The sheet is the browser itself on a page store of its own, so its page is
/// never a tab: it closes into the archive, or moves with its live web view
/// into the browser ("Keep tab").
///
/// UIKit presents it, not SwiftUI: a link can arrive while any screen has a
/// sheet up, and only UIKit can put this one above that.
@MainActor
@Observable
final class LinkSheet: NSObject {
    static let shared = LinkSheet(pages: .linkSheet)

    /// How long the sheet waits for the reader while another app is in front.
    nonisolated static let lifetime: TimeInterval = 60 * 60

    let pages: OpenPagesStore
    private(set) var isShown = false

    @ObservationIgnored private var controller: UIViewController?
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private var leftAt: Date?
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    init(pages: OpenPagesStore, now: @escaping () -> Date = Date.init) {
        self.pages = pages
        self.now = now
        super.init()
        // The app was ended with the sheet up: its page is in the archive now.
        pages.closeEverything(as: .automatic)
        let center = NotificationCenter.default
        observers.append(center.addObserver(
            forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.appLeft() }
        })
        observers.append(center.addObserver(
            forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.appReturned() }
        })
    }

    /// Opens `url` in the sheet. A link already there goes to the archive.
    ///
    /// Nothing here is about the page below: whatever the app shows stays.
    func open(_ url: URL, content: (OpenPagesStore, LinkSheetControls) -> AnyView, onKeep: @escaping () -> Void) {
        pages.openAlone(url: url)
        if let controller, controller.presentingViewController != nil, !controller.isBeingDismissed {
            // A sheet of the page before (its menu, its bookmark) goes with it.
            controller.presentedViewController?.dismiss(animated: true)
            return
        }
        let controls = LinkSheetControls(
            onKeep: { [weak self] in self?.keep(onKeep) },
            onClose: { [weak self] in self?.close() },
            safeBottom: { [weak self] in self?.controller?.view.safeAreaInsets.bottom ?? 0 },
            bottomGap: { [weak self] in
                guard let view = self?.controller?.viewIfLoaded, let window = view.window else { return 0 }
                return max(0, window.bounds.maxY - view.convert(view.bounds, to: window).maxY)
            }
        )
        let sheet = UIHostingController(rootView: content(pages, controls))
        sheet.additionalSafeAreaInsets.top = LinkSheetControls.topInset
        controller = sheet
        isShown = true
        present(sheet)
    }

    /// Takes the sheet down. Its page goes to the archive.
    func close(animated: Bool = true, as reason: ClosedPageReason = .manual) {
        guard isShown else { return }
        guard let controller, let presenter = controller.presentingViewController else {
            finish(as: reason)
            return
        }
        guard !controller.isBeingDismissed else { return }
        presenter.dismiss(animated: animated) { [weak self] in self?.finish(controller, as: reason) }
    }

    func appLeft() {
        leftAt = isShown ? now() : nil
    }

    func appReturned() {
        defer { leftAt = nil }
        guard let leftAt, now().timeIntervalSince(leftAt) >= Self.lifetime else { return }
        close(animated: false, as: .automatic)
    }

    // MARK: - Presenting

    private func present(_ sheet: UIViewController, attempt: Int = 0) {
        guard controller === sheet else { return }
        guard let window = Self.window, let top = Self.topController(in: window) else {
            // A cold start by the link: the window is not up yet, or a screen
            // is still on its way in or out.
            guard attempt < 40 else { return finish(sheet) }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) { [weak self] in
                self?.present(sheet, attempt: attempt + 1)
            }
            return
        }
        // A question or a share panel gives way: nothing can lie above it.
        if top is UIAlertController || top is UIActivityViewController, let below = top.presentingViewController {
            below.dismiss(animated: false) { [weak self] in self?.present(sheet, attempt: attempt + 1) }
            return
        }
        if window.traitCollection.horizontalSizeClass == .regular {
            // A card in the middle, as large as the system lets it be.
            sheet.modalPresentationStyle = .formSheet
            sheet.preferredContentSize = CGSize(
                width: window.bounds.width * 0.88, height: window.bounds.height * 0.92
            )
        } else {
            sheet.modalPresentationStyle = .pageSheet
        }
        if let presentation = sheet.sheetPresentationController {
            presentation.detents = [.large()]
            presentation.prefersGrabberVisible = true
            // Sideways too it stays a sheet that can be pulled down.
            presentation.prefersEdgeAttachedInCompactHeight = true
            presentation.delegate = self
        }
        top.present(sheet, animated: true)
    }

    private static var window: UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.flatMap(\.windows).first(where: \.isKeyWindow)
    }

    private static func topController(in window: UIWindow) -> UIViewController? {
        var top = window.rootViewController
        while let next = top?.presentedViewController { top = next }
        guard let top, !top.isBeingDismissed, !top.isBeingPresented else { return nil }
        return top
    }

    // MARK: - Ending

    /// The sheet is gone, by the finger or by its button.
    private func finish(_ gone: UIViewController? = nil, as reason: ClosedPageReason = .manual) {
        guard gone == nil || gone === controller else { return }
        controller = nil
        isShown = false
        leftAt = nil
        pages.closeEverything(as: reason)
    }

    /// The page moves into the browser with its live web view, below a picture
    /// that carries the eye from the sheet to the tab.
    private func keep(_ onKeep: () -> Void) {
        guard let controller, let sheet = controller.view, let window = sheet.window,
              pages.active != nil, !controller.isBeingDismissed else { return }
        let cover = LinkSheetMorph(window: window, sheet: sheet.convert(sheet.bounds, to: window))
        window.addSubview(cover)
        pages.handOver(to: .shared)
        self.controller = nil
        isShown = false
        leftAt = nil
        controller.presentingViewController?.dismiss(animated: false)
        // The sheet's container came down; the cover stays above what is left.
        window.bringSubviewToFront(cover)
        onKeep()
        AppServices.haptics.selectionChanged()
        // The browser lays the page out first.
        DispatchQueue.main.async { cover.run() }
    }
}

/// The sheet becomes the tab. The tab is already there, below pictures of the
/// window from just before. In them the sheet opens to the whole screen, the
/// page glides to the very place it has in the tab, and only then they go. At
/// the bottom nothing moves: the sheet's buttons fade into the tab's.
private final class LinkSheetMorph: UIView {
    /// Android uses the same curve and times.
    private static let duration = 0.48
    private static let curve = (CGPoint(x: 0.32, y: 0.72), CGPoint(x: 0, y: 1))
    private static let corner: CGFloat = 40
    /// The address row and the dock, with their shadow, above the sheet's foot.
    private static let barHeight: CGFloat = 130

    private let sheet: CGRect
    /// The strip above the page, drawn out upwards as the sheet grows.
    private let ground: UIView?
    private let page: UIView?
    private let grabber: UIView?
    private let bar: UIView?
    /// Everything around the sheet, with a hole where the sheet is.
    private let around = UIView()
    private let hole = CAShapeLayer()
    private let whole: UIView?

    init(window: UIWindow, sheet: CGRect) {
        self.sheet = sheet
        let pageTop = sheet.minY + LinkSheetControls.topInset
        let barTop = max(pageTop, sheet.maxY - Self.barHeight)
        let still = UIAccessibility.isReduceMotionEnabled
        func picture(_ rect: CGRect) -> UIView? {
            guard !still else { return nil }
            let view = window.resizableSnapshotView(from: rect, afterScreenUpdates: false, withCapInsets: .zero)
            view?.frame = rect
            return view
        }
        // Between the sheet's round corners, so nothing from behind it is in there.
        ground = picture(CGRect(x: sheet.minX + 60, y: pageTop - 4, width: sheet.width - 120, height: 3))
        // On below the bar, so nothing opens up between them as the page glides.
        let pageBottom = min(sheet.maxY, barTop + LinkSheetControls.topInset * 2)
        page = picture(CGRect(x: sheet.minX, y: pageTop, width: sheet.width, height: pageBottom - pageTop))
        if let page {
            // The corners reach down into the page.
            let corners = CAShapeLayer()
            corners.path = CGPath(
                roundedRect: CGRect(
                    x: 0, y: -LinkSheetControls.topInset,
                    width: page.bounds.width, height: page.bounds.height + LinkSheetControls.topInset + Self.corner
                ),
                cornerWidth: Self.corner + 6, cornerHeight: Self.corner + 6, transform: nil
            )
            page.layer.mask = corners
        }
        grabber = picture(CGRect(x: sheet.midX - 30, y: sheet.minY + 3, width: 60, height: 9))
        bar = picture(CGRect(x: sheet.minX, y: barTop, width: sheet.width, height: sheet.maxY - barTop))
        whole = window.snapshotView(afterScreenUpdates: false)
        super.init(frame: window.bounds)
        // It takes the touches: "New tab" lies where "Keep tab" was, and a
        // second tap would land there.
        accessibilityElementsHidden = true
        ground?.frame = CGRect(x: sheet.minX, y: sheet.minY, width: sheet.width, height: pageTop - sheet.minY + Self.corner)
        for part in [ground, page, grabber, bar].compactMap({ $0 }) { addSubview(part) }
        around.frame = bounds
        addSubview(around)
        guard let whole else { return }
        whole.frame = bounds
        around.addSubview(whole)
        guard !still else { return }
        hole.frame = bounds
        hole.fillRule = .evenOdd
        hole.path = Self.path(around: sheet, in: bounds)
        around.layer.mask = hole
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    private static func path(around hole: CGRect, in bounds: CGRect) -> CGPath {
        let path = CGMutablePath()
        path.addRect(bounds.insetBy(dx: -corner, dy: -corner))
        path.addRoundedRect(in: hole, cornerWidth: corner, cornerHeight: corner)
        return path
    }

    func run() {
        guard !UIAccessibility.isReduceMotionEnabled, let window else {
            UIView.animate(withDuration: 0.2) { self.alpha = 0 } completion: { _ in self.removeFromSuperview() }
            return
        }
        let scale = bounds.width / sheet.width
        let pageTop = window.safeAreaInsets.top
        // It ends just off the screen, so its corners leave with it.
        let end = Self.path(around: bounds.insetBy(dx: -Self.corner, dy: -Self.corner), in: bounds)
        let opening = CABasicAnimation(keyPath: "path")
        opening.fromValue = hole.path
        opening.toValue = end
        opening.duration = Self.duration
        opening.timingFunction = CAMediaTimingFunction(
            controlPoints: Float(Self.curve.0.x), Float(Self.curve.0.y), Float(Self.curve.1.x), Float(Self.curve.1.y)
        )
        hole.path = end
        hole.add(opening, forKey: "path")

        let glide = UIViewPropertyAnimator(
            duration: Self.duration, controlPoint1: Self.curve.0, controlPoint2: Self.curve.1
        ) { [self] in
            if let page {
                page.transform = CGAffineTransform(scaleX: scale, y: scale)
                page.center = CGPoint(x: bounds.midX, y: pageTop + page.bounds.height * scale / 2)
            }
            if let bar {
                bar.transform = CGAffineTransform(scaleX: scale, y: scale)
                bar.center = CGPoint(x: bounds.midX, y: bounds.maxY - bar.bounds.height * scale / 2)
            }
            ground?.frame = CGRect(x: 0, y: -Self.corner, width: bounds.width, height: pageTop + Self.corner * 2)
            grabber?.frame.origin.y = -Self.corner
        }
        glide.addCompletion { [weak self] _ in self?.removeFromSuperview() }
        glide.startAnimation()

        UIView.animate(withDuration: 0.12) { [grabber] in grabber?.alpha = 0 }
        // The tab's own bar takes a moment to show the page's address.
        UIView.animate(withDuration: 0.22, delay: 0.2, options: .curveEaseInOut) { [bar] in bar?.alpha = 0 }
        // On an iPad the page takes on new lines: it goes sooner.
        UIView.animate(withDuration: 0.18, delay: scale > 1.01 ? 0.09 : 0.3, options: .curveEaseInOut) { [page, ground] in
            page?.alpha = 0
            ground?.alpha = 0
        }
    }
}

extension LinkSheet: UISheetPresentationControllerDelegate {
    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) {
        finish(presentationController.presentedViewController)
    }
}
