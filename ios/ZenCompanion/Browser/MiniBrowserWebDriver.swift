import CryptoKit
import SwiftUI
import WebKit

/// Website data for private pages: every private page has a store of its own,
/// so nothing it signs into reaches another page, private or not. A popup a
/// page opens shares its store, or a sign-in in the popup would never reach
/// the page that asked for it. A store stays with its page through a restart
/// and is deleted once the page has closed.
@MainActor
enum PrivateBrowsing {
    private static var stores: [UUID: WKWebsiteDataStore] = [:]
    /// The stores of the private pages read back as the app started.
    private static var stayed: Set<UUID> = []
    private static var leftoversChecked = false

    static func dataStore(_ id: UUID) -> WKWebsiteDataStore {
        if let store = stores[id] { return store }
        let fresh = WKWebsiteDataStore(forIdentifier: id)
        stores[id] = fresh
        // Not before WebKit is up: asked at launch, it crashes. A moment
        // later the page's web view exists.
        if !leftoversChecked {
            leftoversChecked = true
            Task { @MainActor in discardLeftovers() }
        }
        return fresh
    }

    /// The pages were read back as the app starts: their stores keep their sign-ins.
    static func startUp(keeping ids: Set<UUID>) {
        stayed = ids
    }

    /// A store is still held for a page, or for a preview sharing it. Its data
    /// is only gone once nothing holds it.
    static func holds(_ id: UUID) -> Bool {
        stores[id] != nil
    }

    /// No open page uses the store any more: everything in it goes.
    static func discard(_ id: UUID) {
        stayed.remove(id)
        let store = stores.removeValue(forKey: id) ?? WKWebsiteDataStore(forIdentifier: id)
        store.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) {
            Task { @MainActor in
                // The web view may still be on its way out; the store itself
                // goes once it has. Should it still be held, the next start
                // finds it without a page and removes it then.
                try? await Task.sleep(for: .seconds(2))
                guard stores[id] == nil else { return }
                WKWebsiteDataStore.remove(forIdentifier: id) { _ in }
            }
        }
    }

    /// Stores an earlier run left behind without a page go. The browser keeps
    /// no other stores of its own, so every one but the pages' is a leftover.
    private static func discardLeftovers() {
        WKWebsiteDataStore.fetchAllDataStoreIdentifiers { ids in
            Task { @MainActor in
                for id in ids where !stayed.contains(id) && stores[id] == nil {
                    WKWebsiteDataStore.remove(forIdentifier: id) { _ in }
                }
            }
        }
    }
}

/// The image actions WebKit puts in its own menu for a link that wraps an
/// image ("Save to Photos", "Copy Subject", "Show Text", "Look Up Image").
/// The previews-off link menu takes the place of that menu, so it keeps these
/// alongside its own, and nothing else: the link actions would only repeat
/// "Open in New Tab", "Copy Link" and "Share". Matched by identifier, never
/// by title, so the menu reads the same whatever the phone's language; the
/// raw values are WebKit's (`_WKElementAction.mm`).
enum BrowserImageMenuActions {
    static let identifiers: Set<String> = [
        "WKElementActionTypeSaveImage",
        "WKElementActionTypeCopySubject",
        "WKElementActionTypeImageExtraction",
        "WKElementActionTypeRevealImage",
        "WKElementActionTypeViewSpatial",
        "WKElementActionPlayAnimation",
        "WKElementActionPauseAnimation"
    ]

    /// The image actions in [suggested], the element's own menu WebKit hands
    /// over when the app builds the menu instead.
    static func kept(from suggested: [UIMenuElement]) -> [UIMenuElement] {
        suggested.filter { element in
            guard let action = element as? UIAction else { return false }
            return identifiers.contains(action.identifier.rawValue)
        }
    }
}

/// One page's WebKit side: builds its web view, feeds its model through KVO and
/// answers the navigation and UI delegates. It lives as long as the web view
/// and has no tie to the view hierarchy, so a page keeps running while another
/// one is on screen.
final class MiniBrowserWebDriver: NSObject, WKNavigationDelegate, WKUIDelegate {
    /// Weak: the model owns this driver and its web view.
    private weak var model: MiniBrowserModel?
    /// The link a long press just peeked, so the press's release does not
    /// follow it as well.
    private var peekedLink: (url: URL, at: Date)?
    private var progressObservation: NSKeyValueObservation?
    /// A page load (and its server redirects) is under way. Redirects while
    /// a page loads are part of reaching it, never blocked.
    private var navigationInFlight = false
    private var appOffers = BrowserNavigationPolicy.AppOfferWindow()
    /// The last trusted click in the main page, so a link activated by the
    /// keyboard or an assistive technology counts as the reader's action too.
    private var lastLinkClick: (url: URL?, at: CFTimeInterval)?
    /// The cleaned or HTTPS address this driver loads in place of a link. It is
    /// the link's own navigation, which the redirect rule already let through.
    private var cleanedLoad: URL?
    /// Counts the main page's loads and app offers, so a link whose app turned
    /// it down does not load over one that came later. A navigation that was
    /// blocked or cancelled does not count.
    private var mainNavigations = 0
    /// Whether the document that committed came in under the reader's
    /// certificate exception, as its own trust said at the commit.
    private var committedDocumentUnderCertificateException = false
    /// When the page on screen finished loading.
    private var pageFinishedAt: CFTimeInterval = 0
    private var loadingObservation: NSKeyValueObservation?
    private var urlObservation: NSKeyValueObservation?
    private var titleObservation: NSKeyValueObservation?
    private var backObservation: NSKeyValueObservation?
    private var forwardObservation: NSKeyValueObservation?
    private var themeColorObservation: NSKeyValueObservation?
    private var scrollObservation: NSKeyValueObservation?
    /// For re-basing the scroll origin after the chrome's clearance moves.
    private weak var webView: WKWebView?
    /// Last vertical offset, to read the scroll direction.
    private var lastScrollY: CGFloat = 0
    /// Downward travel since the last direction change. Hides the bar only
    /// after a committed scroll, not on the first jitter.
    private var scrollDownRun: CGFloat = 0
    /// The document the chrome last started over for, so one page resets once.
    private var currentDocumentURL: URL?
    /// The last address taken as a same-document route, so one change is
    /// handled once.
    private var lastRouteURL: URL?
    /// Counts the documents the page colour was asked of, so an answer about an
    /// older page cannot paint the one on screen.
    private var pageGeneration = 0
    /// The pull-to-refresh's own limit: a load that never reports back cannot
    /// leave the spinner going.
    private var refreshDeadline: Task<Void, Never>?
    /// A colour read already waiting while the page scrolls: a header that
    /// scrolls away changes the colour at the top, but one read per pause is
    /// enough.
    private var colorReadPending = false
    /// The last control the app's own banner handling clicked on this page.
    /// A confirm() that follows within `CookieBannerConfirm.window` belongs to
    /// that choice, not to the reader.
    private var lastConsentClick: CookieBannerConfirm.Click?

    init(model: MiniBrowserModel) {
        self.model = model
    }

    /// A new web view for [model], wired up and handed to it. A popup passes
    /// WebKit's own configuration, which ties the window to its opener.
    @MainActor
    @discardableResult
    static func attach(to model: MiniBrowserModel, configuration: WKWebViewConfiguration = WKWebViewConfiguration()) -> WKWebView {
        // A popup's configuration carries the opener's content controller. The
        // lists and scripts are swapped per site, so each page needs its own.
        configuration.userContentController = WKUserContentController()
        // Inline and PiP playback, plus the page always seeing itself in front,
        // so sound and video continue when the app is not.
        BackgroundPlayback.apply(to: configuration)
        NativeVideoFullscreen.install(on: configuration.userContentController)
        configuration.applicationNameForUserAgent = BrowserNavigationPolicy.safariApplicationName(
            systemVersion: UIDevice.current.systemVersion
        )
        // A player's own fullscreen button then fills the screen, as it does
        // in Safari.
        configuration.preferences.isElementFullscreenEnabled = true
        // Two fingers zoom every page, also one that forbids it in its viewport
        // (`user-scalable=no`, `maximum-scale=1`), as in Safari.
        configuration.ignoresViewportScaleLimits = true
        // A script's window reaches `createWebViewWith`, where the popup
        // blocker decides and shows its notice. Off, WebKit drops it silently.
        configuration.preferences.javaScriptCanOpenWindowsAutomatically = true
        // A popup already carries its opener's store, which must stay.
        if let id = model.privateDataID {
            let store = PrivateBrowsing.dataStore(id)
            if configuration.websiteDataStore !== store { configuration.websiteDataStore = store }
        }
        BrowserExtensions.prepare(configuration, for: model)
        let driver = MiniBrowserWebDriver(model: model)
        // Cookie banner clicks by the app's own handling, so a confirm() that
        // follows can be answered without a dialog.
        configuration.userContentController.add(
            CookieBannerClickHandler(driver: driver),
            contentWorld: .page,
            name: CookieBannerClicks.handlerName
        )
        configuration.userContentController.addScriptMessageHandler(
            BrowserGeolocation.Handler(model: model),
            contentWorld: .page,
            name: BrowserGeolocation.handlerName
        )
        BrowserGeolocation.addScript(to: configuration.userContentController)
        // Page translation reports back from its own world. The script itself
        // is injected on demand, when the reader asks for a translation.
        configuration.userContentController.add(
            PageTranslationHandler(translator: model.translation),
            contentWorld: PageTranslationScriptRunner.world,
            name: PageTranslationMessage.handlerName
        )
        // The blocked count's reports. The lists and scripts themselves go on
        // per page, in `decidePolicyFor`.
        configuration.userContentController.add(
            BlockedResourceReport.Handler(model: model),
            contentWorld: BlockedResourceReport.world,
            name: BlockedResourceReport.handlerName
        )
        // A page restored from WebKit's back/forward cache answers none of the
        // load callbacks, so it reports its own `pageshow` instead.
        configuration.userContentController.add(
            BrowserPageShow.Handler(driver: driver),
            name: BrowserPageShow.handlerName
        )
        BrowserPageShow.addScript(to: configuration.userContentController)
        let formFields = FormFieldHints.Handler()
        configuration.userContentController.addScriptMessageHandler(
            formFields,
            contentWorld: FormFieldHints.world,
            name: FormFieldHints.handlerName
        )
        FormFieldHints.addScript(to: configuration.userContentController)
        KeyboardViewportScroll.addScript(to: configuration.userContentController)
        // A trusted link click in the main page, with no touch needed so the
        // keyboard and VoiceOver can activate mailto:, tel: and app links.
        configuration.userContentController.add(
            BrowserLinkClicks.Handler(driver: driver),
            contentWorld: BrowserLinkClicks.world,
            name: BrowserLinkClicks.handlerName
        )
        BrowserLinkClicks.addScript(to: configuration.userContentController)

        let webView = MiniBrowserWebView(frame: .zero, configuration: configuration)
        formFields.webView = webView
        webView.navigationDelegate = driver
        webView.uiDelegate = driver
        webView.allowsBackForwardNavigationGestures = true
        webView.isFindInteractionEnabled = true
        webView.isOpaque = false
        // Sites with a dark look show it in private pages, like the chrome, and
        // while "Force dark mode" darkens regardless of the device.
        webView.overrideUserInterfaceStyle = model.webInterfaceStyle
        webView.backgroundColor = .clear
        webView.scrollView.backgroundColor = .clear
        // Selection highlight, handles and the text caret sit on the page, not on
        // the app's chrome. The browser view is tinted with the app's ink (black
        // in light mode, white in dark), which vanished on pages of the same
        // colour, so the page keeps Safari's blue, readable on light and dark pages.
        webView.tintColor = .systemBlue

        // No auto-insets: the page fills the web view exactly, and the web
        // view itself reserves the chrome's space (see MiniBrowserWebView).
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.contentInset = .zero
        webView.scrollView.automaticallyAdjustsScrollIndicatorInsets = false
        webView.scrollView.scrollIndicatorInsets = .zero

        // Pulling down at the top reloads, with the system's own control. Its
        // tint follows the page's own colour, since the spinner sits on the
        // page and not on the app's chrome (see `MiniBrowserModel.setThemeColor`).
        let refresh = UIRefreshControl()
        refresh.tintColor = MiniBrowserRefresh.spinnerTint(pageIsDark: nil)
        refresh.accessibilityLabel = String(localized: "browser.reload")
        refresh.addTarget(driver, action: #selector(MiniBrowserWebDriver.refreshPulled(_:)), for: .valueChanged)
        webView.refreshControl = refresh

        driver.setupObservers(for: webView)
        model.adopt(webView, driver: driver)
        return webView
    }

    @MainActor
    private func takeAppOffer(_ action: WKNavigationAction, in webView: WKWebView, allowLoad: Bool) -> Bool {
        guard let model, ownsUnlockedPage(webView) else { return false }
        let visible = isVisible(webView)
        let now = CACurrentMediaTime()
        return appOffers.take(
            now: now, touchAt: (webView as? MiniBrowserWebView)?.lastPageTouchAt ?? 0,
            actionAt: recentLinkClick(now: now)?.at ?? 0,
            loadAt: max(model.appLoadAt, model.appOfferAt), loading: allowLoad && navigationInFlight,
            visible: visible,
            sourceMain: action.sourceFrame.isMainFrame, targetMain: action.targetFrame?.isMainFrame ?? true
        )
    }

    /// Whether [webView] is this driver's page, not a preview and not locked:
    /// only such a page may send the reader to another app.
    @MainActor
    private func ownsUnlockedPage(_ webView: WKWebView) -> Bool {
        guard let model else { return false }
        return !model.isPreview && model.webView === webView &&
            !PrivateTabLock.shared.isLocked(page: model.privateLockID)
    }

    @MainActor
    private func isVisible(_ webView: WKWebView) -> Bool {
        guard let model else { return false }
        return webView.window?.windowScene?.activationState == .foregroundActive &&
            !webView.isHidden && (model.host?.canOfferApp(from: model) ?? true)
    }

    @MainActor
    private func recentLinkClick(now: CFTimeInterval) -> (url: URL?, at: CFTimeInterval)? {
        guard let click = lastLinkClick, now - click.at >= 0,
              now - click.at < PopupBlocking.touchWindow else { return nil }
        return click
    }

    /// Whether [action] is the reader's own click on a link of the main page.
    /// A script that goes to the clicked address itself is not.
    @MainActor
    private func isTrustedLinkActivation(_ action: WKNavigationAction, now: CFTimeInterval) -> Bool {
        guard action.navigationType == .linkActivated, action.sourceFrame.isMainFrame,
              let url = action.request.url else { return false }
        return wasClicked(url, now: now)
    }

    /// Whether the page reported a trusted click on the link that [url] names.
    @MainActor
    private func wasClicked(_ url: URL, now: CFTimeInterval) -> Bool {
        guard let clicked = recentLinkClick(now: now)?.url else { return false }
        return clicked == url || clicked.absoluteString == url.absoluteString
    }

    @MainActor
    func linkClicked(href: String?) {
        let trimmed = href?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        lastLinkClick = (URL(string: trimmed), CACurrentMediaTime())
    }

    /// Loads [target] in place of the link [action] followed. A link the reader
    /// tapped goes to the app that claims it when one is installed, as WebKit
    /// would have done had the tap not been cancelled for this load.
    @MainActor
    private func loadInPlace(
        _ target: URL,
        of action: WKNavigationAction,
        in webView: WKWebView,
        load: @MainActor @escaping () -> Void
    ) {
        let trusted = isTrustedLinkActivation(action, now: CACurrentMediaTime())
        guard let model, ownsUnlockedPage(webView), isVisible(webView),
              BrowserNavigationPolicy.offersUniversalLink(trusted: trusted, from: webView.url, to: target) else {
            load()
            return
        }
        mainNavigations += 1
        let navigation = mainNavigations
        // A cleaned link may still move to HTTPS: the app gets the address
        // that would load in the end.
        let offered = model.httpsUpgrade(for: target) ?? target
        let replaced = model.takeReplacedLink()
        ExternalBrowser.openUniversalLink(offered) { [weak self] opened in
            DispatchQueue.main.async {
                guard let self, !opened, self.mainNavigations == navigation else { return }
                self.model?.restoreReplacedLink(replaced)
                load()
            }
        }
    }

    @MainActor
    private func handleAppLink(_ url: URL, action: WKNavigationAction, in webView: WKWebView) {
        let now = CACurrentMediaTime()
        let touchAt = (webView as? MiniBrowserWebView)?.lastPageTouchAt ?? 0
        let settled = max(model?.appLoadAt ?? 0, model?.appOfferAt ?? 0)
        // Keyboard and assistive activations are trusted link clicks without a
        // touch; a page script's `.click()` never reaches the trusted report.
        let trusted = isTrustedLinkActivation(action, now: now)
        let tapped = wasClicked(url, now: now) || (action.navigationType == .linkActivated && touchAt > settled)
        guard takeAppOffer(action, in: webView, allowLoad: true) else { return }
        switch BrowserNavigationPolicy.externalSchemeAction(
            url, tapped: tapped, trusted: trusted, fromReader: true, mainFrame: true
        ) {
        case .openNow: model?.openExternally(url)
        case .ask(let appName): model?.confirmExternalOpen(url, appName: appName)
        case .block: break
        }
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        guard navigationAction.targetFrame == nil else { return nil }
        let url = navigationAction.request.url
        if let url, !BrowserNavigationPolicy.loadsInWebView(url) {
            MainActor.assumeIsolated { handleAppLink(url, action: navigationAction, in: webView) }
            return nil
        }
        if let url, PopupBlocking.blocksPopup(
            linkTapped: navigationAction.navigationType == .linkActivated,
            from: webView.url,
            to: url,
            sized: windowFeatures.width != nil || windowFeatures.height != nil
        ) {
            MainActor.assumeIsolated { model?.showBlockedNavigation(to: url, popup: true) }
            return nil
        }
        return MainActor.assumeIsolated {
            if let model, let host = model.host {
                // A real window: the page keeps its `window.opener`, and a
                // blank popup can still be given its address afterwards.
                let userInitiated = takeAppOffer(navigationAction, in: webView, allowLoad: false)
                // Only a link: a window a script opens (a sign-in) still needs
                // the page behind it.
                if host.keepsLinksInPage, navigationAction.navigationType == .linkActivated,
                   windowFeatures.width == nil, windowFeatures.height == nil,
                   let sameTab = BrowserNavigationPolicy.sameTabURL(url) {
                    model.load(url: sameTab)
                    return nil
                }
                return host.openPopup(from: model, url: url, configuration: configuration, userInitiated: userInitiated)
            }
            if let sameTab = BrowserNavigationPolicy.sameTabURL(url) {
                webView.load(URLRequest(url: sameTab))
            }
            return nil
        }
    }

    /// `window.close()`: the page that opened the window asks for it back.
    func webViewDidClose(_ webView: WKWebView) {
        MainActor.assumeIsolated {
            guard let model else { return }
            model.host?.pageRequestedClose(model)
        }
    }

    /// Long press on a link. A web link opens as a preview over the browser
    /// instead of offering a menu; anything else keeps the system's own
    /// behaviour. The empty configuration is what stops WebKit's own link
    /// menu from coming up with the peek.
    func webView(
        _ webView: WKWebView,
        contextMenuConfigurationForElement elementInfo: WKContextMenuElementInfo,
        completionHandler: @escaping (UIContextMenuConfiguration?) -> Void
    ) {
        // Previews off: no card over the page, but the link still answers with
        // its own actions, and a linked image keeps the image actions WebKit's
        // own menu would offer. Anything but a web link keeps WebKit's
        // behaviour.
        guard let model else {
            completionHandler(nil)
            return
        }
        if !model.linkPreviewsEnabled {
            guard let url = BrowserNavigationPolicy.sameTabURL(elementInfo.linkURL) else {
                completionHandler(nil)
                return
            }
            completionHandler(
                UIContextMenuConfiguration(identifier: nil, previewProvider: nil) { suggested in
                    let open = UIAction(
                        title: String(localized: "browser.open_in_new_tab"),
                        image: UIImage(systemName: "plus.square.on.square")
                    ) { _ in
                        MainActor.assumeIsolated {
                            model.host?.openInNewPage(url, from: model)
                        }
                    }
                    let share = UIAction(
                        title: String(localized: "browser.share"),
                        image: UIImage(systemName: "square.and.arrow.up")
                    ) { _ in
                        MainActor.assumeIsolated {
                            model.presentShare(link: url)
                        }
                    }
                    return UIMenu(
                        children: (model.host?.keepsLinksInPage == true ? [share] : [open, share])
                            + BrowserImageMenuActions.kept(from: suggested)
                    )
                }
            )
            return
        }
        guard let url = BrowserNavigationPolicy.sameTabURL(elementInfo.linkURL),
              let host = model.host else {
            completionHandler(nil)
            return
        }
        // The empty configuration keeps the system's preview and menu away.
        let answer = {
            completionHandler(
                UIContextMenuConfiguration(identifier: nil, previewProvider: nil, actionProvider: { _ in nil })
            )
        }
        // WebKit asks early in the touch, when the finger may be about to
        // scroll: the preview waits for the press to be a long one.
        MainActor.assumeIsolated {
            let pageView = webView as? MiniBrowserWebView
            let point = pageView?.lastTouchPoint
            let peek: @MainActor (LinkLift?) -> Bool = { [weak self, weak model, weak host] lift in
                guard let self, let model, let host else { return false }
                // WebKit may treat the finger's lift as a tap: the link it
                // peeked must not be followed in the page under the card.
                self.peekedLink = (url, Date())
                return host.peekLink(url, from: model, at: point, lift: lift)
            }
            if let pageView {
                pageView.followLinkPress(on: elementInfo.linkURL ?? url, answer: answer, open: peek)
            } else {
                answer()
                _ = peek(nil)
            }
        }
    }

    // MARK: - What a page asks of the reader

    /// The peek the last long press raised is gone: nothing is left to cancel,
    /// so the next tap on that link follows it as any other.
    func peekEnded() {
        peekedLink = nil
    }

    /// The browser's question comes first. Granting here is what lets WebKit
    /// raise the system's camera or microphone dialog.
    func webView(
        _ webView: WKWebView,
        requestMediaCapturePermissionFor origin: WKSecurityOrigin,
        initiatedByFrame frame: WKFrameInfo,
        type: WKMediaCaptureType,
        decisionHandler: @escaping (WKPermissionDecision) -> Void
    ) {
        let kinds: [SitePermission] = switch type {
        case .camera: [.camera]
        case .microphone: [.microphone]
        case .cameraAndMicrophone: [.camera, .microphone]
        @unknown default: []
        }
        MainActor.assumeIsolated {
            guard let model, !kinds.isEmpty else {
                decisionHandler(.deny)
                return
            }
            model.requestPermission(kinds, host: origin.host) { granted in
                decisionHandler(granted ? .grant : .deny)
            }
        }
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptAlertPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping () -> Void
    ) {
        MainActor.assumeIsolated {
            guard let model else {
                completionHandler()
                return
            }
            let answer = DialogAnswer<Void>(fallback: (), completionHandler)
            model.present(.alert(host: frame.securityOrigin.host, message: message, answer))
        }
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptConfirmPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping (Bool) -> Void
    ) {
        MainActor.assumeIsolated {
            guard let model else {
                completionHandler(false)
                return
            }
            // The page is confirming the banner choice the app just made:
            // answer it here, so the reader never sees a dialog they did not
            // cause. Any other confirm stays their question.
            let mode = ContentBlocker.shared.settings.cookieBannerMode
            if CookieBannerConfirm.shouldAnswer(
                mode: mode,
                click: lastConsentClick,
                origin: frame.securityOrigin.consentKey,
                now: Date()
            ) {
                lastConsentClick = nil
                completionHandler(true)
                return
            }
            let answer = DialogAnswer<Bool>(fallback: false, completionHandler)
            model.present(.confirm(host: frame.securityOrigin.host, message: message, answer))
        }
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptTextInputPanelWithPrompt prompt: String,
        defaultText: String?,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping (String?) -> Void
    ) {
        MainActor.assumeIsolated {
            guard let model else {
                completionHandler(nil)
                return
            }
            let answer = DialogAnswer<String?>(fallback: nil, completionHandler)
            model.present(.prompt(
                host: frame.securityOrigin.host,
                message: prompt,
                defaultText: defaultText ?? "",
                answer
            ))
        }
    }

    /// HTTP login, as on a router's page. A certificate the reader chose to go
    /// past is trusted by their own exception while the host presents that same
    /// certificate; every other certificate keeps WebKit's own handling.
    func webView(
        _ webView: WKWebView,
        didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        let method = challenge.protectionSpace.authenticationMethod
        if method == NSURLAuthenticationMethodServerTrust,
           let trust = challenge.protectionSpace.serverTrust {
            let host = challenge.protectionSpace.host
            let fingerprint = leafCertificateFingerprint(trust)
            let trusted = MainActor.assumeIsolated {
                guard let model else { return false }
                return fingerprint.map {
                    model.sitePermissions.isCertificateTrusted(host: host, fingerprint: $0)
                } ?? false
            }
            guard trusted else {
                // The insecure page is about to show: keep the certificate it
                // presented, so accepting it stores that one and not another
                // the same host might serve later.
                if let fingerprint {
                    MainActor.assumeIsolated {
                        model?.rememberCertificateFingerprint(fingerprint, host: host)
                    }
                }
                completionHandler(.performDefaultHandling, nil)
                return
            }
            // The trust is the reader's exception, not the system's. The
            // document this loads says so for itself at its own commit, from
            // the certificate it actually has: WebKit reuses TLS sessions, so
            // a reload or a later page on this host often asks nothing at all.
            completionHandler(.useCredential, URLCredential(trust: trust))
            return
        }
        let asksForLogin = method == NSURLAuthenticationMethodHTTPBasic
            || method == NSURLAuthenticationMethodHTTPDigest
            || method == NSURLAuthenticationMethodNTLM
        MainActor.assumeIsolated {
            guard asksForLogin, let model else {
                completionHandler(.performDefaultHandling, nil)
                return
            }
            let answer = DialogAnswer<BrowserLogin?>(fallback: nil) { login in
                guard let login else {
                    // The server's own 401 page stays, as in Safari.
                    completionHandler(.rejectProtectionSpace, nil)
                    return
                }
                let credential = URLCredential(user: login.user, password: login.password, persistence: .forSession)
                completionHandler(.useCredential, credential)
            }
            model.present(.login(
                host: challenge.protectionSpace.host,
                failedBefore: challenge.previousFailureCount > 0,
                answer
            ))
        }
    }

    // MARK: - Downloads

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationResponse: WKNavigationResponse,
        decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void
    ) {
        let disposition = (navigationResponse.response as? HTTPURLResponse)?
            .value(forHTTPHeaderField: "Content-Disposition")
        let downloads = BrowserDownloadPolicy.shouldDownload(
            isMainFrame: navigationResponse.isForMainFrame,
            canShowMIMEType: navigationResponse.canShowMIMEType,
            contentDisposition: disposition
        )
        decisionHandler(downloads ? .download : .allow)
    }

    func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
        startDownload(download, in: webView)
    }

    func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
        startDownload(download, in: webView)
    }

    private func startDownload(_ download: WKDownload, in webView: WKWebView) {
        MainActor.assumeIsolated {
            // A link that opened a window only for its file leaves nothing to
            // show. The window closes once the file's question is answered, so
            // the reader still sees that question on the page that asked it.
            let closesPage = webView.url == nil && !webView.canGoBack
            BrowserDownloads.shared.adopt(
                download,
                from: model,
                closingPageWhenAnswered: closesPage
            )
        }
    }

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        preferences: WKWebpagePreferences,
        decisionHandler: @escaping (WKNavigationActionPolicy, WKWebpagePreferences) -> Void
    ) {
        preferences.preferredContentMode = (model?.showsDesktopSite ?? false) ? .desktop : .mobile
        // `<a download>`, `blob:` files included.
        if navigationAction.shouldPerformDownload {
            decisionHandler(.download, preferences)
            return
        }
        // A long-pressed link already shows as a preview: the lift that ends
        // the press must not follow it in the page behind the card too. Only
        // that release, the peek's end, or age consumes the guard: an ad
        // frame loading between the press and its lift must not.
        if let peekedLink {
            let age = Date().timeIntervalSince(peekedLink.at)
            let target = navigationAction.request.url
            // While the card still shows the pressed link, the guard holds
            // however long the finger stays down; only its own release, the
            // peek's end or, after the card is gone, age consumes it.
            var stillPeeking = false
            if let peeking = MainActor.assumeIsolated({ model?.peekingLink }) {
                stillPeeking = PageTitle.sameDocument(peeking, peekedLink.url)
            }
            let isRelease = navigationAction.navigationType == .linkActivated
                && target.map { PageTitle.sameDocument(peekedLink.url, $0) } == true
            if isRelease, stillPeeking || age < 0.6 {
                self.peekedLink = nil
                // The press is over: a preview's own press guard goes with it.
                MainActor.assumeIsolated { model?.peekingLink = nil }
                decisionHandler(.cancel, preferences)
                return
            }
            if age >= 0.6, !stillPeeking {
                self.peekedLink = nil
                MainActor.assumeIsolated { model?.peekingLink = nil }
            }
        }
        let ownCleanedLoad = cleanedLoad.map { own in
            navigationAction.request.url.map { LinkCleaner.sameAddress(own.absoluteString, $0.absoluteString) } ?? false
        } ?? false
        if ownCleanedLoad { cleanedLoad = nil }
        let blocksRedirect = { (target: URL) in
            PopupBlocking.blocksRedirect(
                from: webView.url,
                to: target,
                navigationInFlight: self.navigationInFlight,
                pageFinishedAt: self.pageFinishedAt,
                lastTouchAt: MainActor.assumeIsolated { (webView as? MiniBrowserWebView)?.lastTouchAt ?? 0 },
                appLoadAt: MainActor.assumeIsolated { self.model?.appLoadAt ?? 0 },
                now: CACurrentMediaTime()
            )
        }
        if !ownCleanedLoad,
           navigationAction.targetFrame?.isMainFrame == true,
           navigationAction.navigationType == .other,
           let url = navigationAction.request.url,
           BrowserNavigationPolicy.loadsInWebView(url),
           blocksRedirect(url) {
            MainActor.assumeIsolated { model?.showBlockedNavigation(to: url, popup: false) }
            decisionHandler(.cancel, preferences)
            return
        }
        // Tracking parameters, redirect links and AMP viewers come off before
        // the page loads; the cleaned address comes back through here, so
        // HTTPS-only mode still sees it. Loaded here for the same reason as
        // the upgrade below.
        if navigationAction.targetFrame?.isMainFrame == true,
           navigationAction.navigationType == .linkActivated || navigationAction.navigationType == .other,
           navigationAction.request.httpMethod == nil || navigationAction.request.httpMethod == "GET",
           let url = navigationAction.request.url,
           BrowserNavigationPolicy.loadsInWebView(url),
           let cleaned = MainActor.assumeIsolated({ model?.cleanedLink(for: url) }) {
            decisionHandler(.cancel, preferences)
            // A redirect link the page followed on its own is judged by where
            // it leads, as if the page went there itself.
            if navigationAction.navigationType == .other, blocksRedirect(cleaned) {
                MainActor.assumeIsolated {
                    model?.cleanedLinkBlocked()
                    model?.showBlockedNavigation(to: cleaned, popup: false)
                }
                return
            }
            MainActor.assumeIsolated {
                loadInPlace(cleaned, of: navigationAction, in: webView) { [weak self, weak webView] in
                    self?.cleanedLoad = cleaned
                    webView?.load(URLRequest(url: cleaned))
                }
            }
            return
        }
        // HTTPS-only mode: the page loads anew over HTTPS. Loaded here, not
        // through the model, so the popup and redirect rules still see it as
        // the page's own navigation. A POST can't be replayed, and stays.
        if navigationAction.targetFrame?.isMainFrame == true,
           navigationAction.request.httpMethod == nil || navigationAction.request.httpMethod == "GET",
           let url = navigationAction.request.url,
           let secure = MainActor.assumeIsolated({ model?.httpsUpgrade(for: url) }) {
            decisionHandler(.cancel, preferences)
            // The link's own load keeps its standing over HTTPS.
            MainActor.assumeIsolated {
                loadInPlace(secure, of: navigationAction, in: webView) { [weak self, weak webView] in
                    self?.cleanedLoad = secure
                    webView?.load(URLRequest(url: secure))
                }
            }
            return
        }
        // Not for a link that opens a window: that one has no frame yet, and its
        // site's lists are the new page's, not this one's.
        if navigationAction.targetFrame?.isMainFrame == true,
           let url = navigationAction.request.url,
           BrowserNavigationPolicy.loadsInWebView(url) {
            mainNavigations += 1
            // Before the page starts loading, so its first requests already
            // see the site's lists and the cookie banner script.
            MainActor.assumeIsolated { model?.prepareBlocking(for: url) }
            // The address may need the desktop site by itself.
            preferences.preferredContentMode = (model?.showsDesktopSite ?? false) ? .desktop : .mobile
        }
        // An extension's own frame inside the page. WebKit only loads what the
        // extension made available to websites.
        if navigationAction.targetFrame?.isMainFrame == false,
           navigationAction.request.url?.scheme?.lowercased() == "webkit-extension" {
            decisionHandler(.allow, preferences)
            return
        }
        guard let url = navigationAction.request.url, !BrowserNavigationPolicy.loadsInWebView(url) else {
            decisionHandler(.allow, preferences)
            return
        }
        MainActor.assumeIsolated { handleAppLink(url, action: navigationAction, in: webView) }
        decisionHandler(.cancel, preferences)
    }

    func setupObservers(for webView: WKWebView) {
        self.webView = webView
        if let miniWebView = webView as? MiniBrowserWebView {
            miniWebView.clearanceDidSettle = { [weak self] in
                self?.rebaseScrollOrigin()
            }
            miniWebView.refreshWasEnded = { [weak self] in
                self?.rebaseAfterRefreshEnds()
            }
        }

        progressObservation = webView.observe(\.estimatedProgress, options: [.new]) { [weak self] wv, _ in
            DispatchQueue.main.async {
                guard let model = self?.model, model.estimatedProgress != wv.estimatedProgress else { return }
                model.estimatedProgress = wv.estimatedProgress
            }
        }

        loadingObservation = webView.observe(\.isLoading, options: [.new]) { [weak self] wv, _ in
            DispatchQueue.main.async {
                guard let model = self?.model, model.isLoading != wv.isLoading else { return }
                model.isLoading = wv.isLoading
                BrowserExtensions.pageDidChange(model, .loading)
            }
        }

        urlObservation = webView.observe(\.url, options: [.new]) { [weak self] wv, _ in
            let url = wv.url
            // Read now: a page that gives itself a new address (pushState, a
            // SPA route) changes its URL with no load on the way, while every
            // new document's address arrives with one.
            let sameDocument = !wv.isLoading && self?.navigationInFlight != true
            DispatchQueue.main.async {
                // A step back or forward, or a fresh load, is a new document
                // for the chrome even when WebKit answers it from its cache.
                self?.startOver(for: url)
                self?.model?.updateCurrentURL(url)
                self?.model?.historyDidChange()
                if sameDocument { self?.routeDidChange(url) }
                BrowserExtensions.pageDidChange(self?.model, .url)
            }
        }

        titleObservation = webView.observe(\.title, options: [.new]) { [weak self] wv, _ in
            DispatchQueue.main.async {
                self?.model?.adoptPageTitle(wv.title ?? "")
                self?.model?.historyDidChange()
                BrowserExtensions.pageDidChange(self?.model, .title)
            }
        }

        backObservation = webView.observe(\.canGoBack, options: [.new]) { [weak self] wv, _ in
            DispatchQueue.main.async {
                guard let model = self?.model else { return }
                model.historyDidChange()
                if model.canGoBack != wv.canGoBack { model.canGoBack = wv.canGoBack }
            }
        }

        forwardObservation = webView.observe(\.canGoForward, options: [.new]) { [weak self] wv, _ in
            DispatchQueue.main.async {
                guard let model = self?.model else { return }
                model.historyDidChange()
                if model.canGoForward != wv.canGoForward { model.canGoForward = wv.canGoForward }
            }
        }

        if #available(iOS 15.0, *) {
            // The tag's own colour is not used, as in Safari: a change to it
            // only says the page may look different now.
            themeColorObservation = webView.observe(\.themeColor, options: [.new]) { [weak self] _, _ in
                DispatchQueue.main.async {
                    self?.readPageColor()
                }
            }
        }

        // KVO, not `scrollView.delegate`: WebKit owns that delegate and
        // replacing it breaks its own scrolling.
        scrollObservation = webView.scrollView.observe(\.contentOffset, options: [.new]) { [weak self, weak webView] scrollView, _ in
            // Reserving or releasing the chrome's space moves the offset
            // without a finger. Those moves must not drive the bar.
            guard (webView as? MiniBrowserWebView)?.scrollClearanceIsChanging != true else { return }
            let y = Self.pageScrollY(scrollView)
            let viewport = scrollView.bounds.height
            let content = scrollView.contentSize.height
            let offset = scrollView.contentOffset.y
            // Read here: the drag has ended by the time the hop below runs.
            let byReader = MiniBrowserBarScroll.isReaderScroll(
                isDragging: scrollView.isDragging,
                isDecelerating: scrollView.isDecelerating
            )
            DispatchQueue.main.async {
                if byReader { self?.model?.readerDidScroll(to: offset) }
                self?.updateBarVisibility(
                    scrollY: y,
                    viewport: viewport,
                    contentHeight: content,
                    isUserDriven: byReader
                )
                self?.scheduleScrollColorRead()
            }
        }
    }

    /// Pushes the chrome's height into the page's layout viewport.
    func applyBottomClearance(_ clearance: CGFloat, to webView: WKWebView) {
        (webView as? MiniBrowserWebView)?.setBottomClearance(clearance)
    }

    /// The clearance change may have clamped the offset. Take whatever the
    /// page sits at now as the baseline, so the clamp is not read as the
    /// user scrolling up (which would bring the bar straight back).
    /// The minimized bar was tapped open. A page still rolling on from the
    /// swipe that folded the bar would fold it straight back, since its
    /// deceleration counts as the reader's scroll. The page stops where it
    /// is, as it does when a finger touches it, and its offset becomes the
    /// new baseline.
    func stopScrollForBar() {
        guard let scrollView = webView?.scrollView else { return }
        if scrollView.isDecelerating {
            scrollView.setContentOffset(scrollView.contentOffset, animated: false)
        }
        rebaseScrollOrigin()
    }

    private func rebaseScrollOrigin() {
        guard let scrollView = webView?.scrollView else { return }
        lastScrollY = Self.pageScrollY(scrollView)
        scrollDownRun = 0
    }

    // MARK: - Pull to refresh

    /// The reader pulled the page down at its top.
    @objc private func refreshPulled(_ sender: UIRefreshControl) {
        MainActor.assumeIsolated {
            guard let model else {
                sender.endRefreshing()
                return
            }
            // Two fingers closing at the top of a page drag it down as well.
            // That is a zoom, not a pull.
            if let scrollView = webView?.scrollView, scrollView.panGestureRecognizer.numberOfTouches > 1 {
                finishRefresh()
                return
            }
            // A pull starts at the top: the page is reloaded from there.
            model.reload(fromTop: true)
            startRefreshDeadline()
        }
    }

    /// The spinner ends with the load, and at the latest after ten seconds.
    private func startRefreshDeadline() {
        refreshDeadline?.cancel()
        refreshDeadline = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(10))
            guard !Task.isCancelled else { return }
            self?.finishRefresh()
        }
    }

    /// Ends the pull's spinner. The control's own collapse moves the scroll
    /// offset without a finger, so the bar's origin follows where it settles
    /// instead of reading the change as a scroll.
    private func finishRefresh() {
        refreshDeadline?.cancel()
        refreshDeadline = nil
        guard let control = (webView as? MiniBrowserWebView)?.refreshControl,
              control.isRefreshing else { return }
        control.endRefreshing()
        rebaseAfterRefreshEnds()
    }

    /// The control is still animating its inset away; its offset move is not
    /// the reader scrolling.
    private func rebaseAfterRefreshEnds() {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { [weak self] in
            self?.rebaseScrollOrigin()
        }
    }

    /// Tucks the bottom bar away once the page has scrolled down and
    /// brings it back as soon as the page scrolls up again. A short page,
    /// or the very top of a long one, always keeps the bar. The rule itself
    /// lives in `MiniBrowserBarScroll`; a move without a finger only becomes
    /// the new baseline.
    /// How far the page is scrolled from its top edge. A top inset (the
    /// status bar the page runs under on iOS 26) puts that edge below zero
    /// in the scroll view's own offset.
    private static func pageScrollY(_ scrollView: UIScrollView) -> CGFloat {
        MiniBrowserBarScroll.pageScrollY(
            offset: scrollView.contentOffset.y,
            insets: scrollView.adjustedContentInset,
            viewportHeight: scrollView.bounds.height,
            contentHeight: scrollView.contentSize.height
        )
    }

    private func updateBarVisibility(scrollY: CGFloat, viewport: CGFloat, contentHeight: CGFloat, isUserDriven: Bool) {
        let delta = scrollY - lastScrollY
        let (decision, downRun) = MiniBrowserBarScroll.decision(
            delta: delta,
            scrollY: scrollY,
            viewportHeight: viewport,
            contentHeight: contentHeight,
            downRun: scrollDownRun,
            isUserDriven: isUserDriven
        )
        lastScrollY = scrollY
        scrollDownRun = downRun
        switch decision {
        case .keep: break
        case .show: model?.setScrollHidesBar(false)
        case .hide: model?.setScrollHidesBar(true)
        }
    }

    // MARK: - A page coming on screen

    /// The chrome starts over for the page [url] names: the bar is in place,
    /// the page's own offset is the scroll baseline, and its colour is read
    /// again. A back or a forward may put a page on screen with none of the
    /// load callbacks that used to carry this, so every signal lands here.
    private func startOver(for url: URL?) {
        // One document resets once, however many signals announce it.
        guard !PageTitle.sameDocument(url, currentDocumentURL) else { return }
        currentDocumentURL = url
        pageGeneration += 1
        lastScrollY = webView.map { Self.pageScrollY($0.scrollView) } ?? 0
        scrollDownRun = 0
        model?.setScrollHidesBar(false)
        // The answer replaces the previous page's colour, with the default
        // when this page has none. Not cleared first: a page that keeps its
        // address (a script changing the URL) would flash the default. Asked
        // again a moment later: on a step back the address changes before the
        // restored page is the one that answers scripts.
        readPageColor()
        let generation = pageGeneration
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { [weak self] in
            guard let self, generation == self.pageGeneration else { return }
            self.readPageColor()
        }
    }

    /// A page came back from the back/forward cache: its address is already
    /// known, so the reset is taken even though the URL did not change. A
    /// first show is left to the load callbacks.
    func pageShownAgain(persisted: Bool) {
        guard persisted, let webView else { return }
        currentDocumentURL = nil
        startOver(for: webView.url)
        // The restored document's own trust names the certificate its
        // connection used, exactly as the commit read it. The flag the page
        // that replaced it left behind is not this document's, so it is read
        // again on the way back in: a document held under the reader's
        // exception comes back still saying so, a secure one comes back secure.
        let restoredUnderCertificateException = documentCameInUnderCertificateException(webView)
        committedDocumentUnderCertificateException = restoredUnderCertificateException
        // The document came back translated, with the script state that
        // translated it: the tab starts it over and puts its own text back, and
        // the rules decide whether to translate it again.
        model?.pageDidRestoreFromCache(
            loadedUnderCertificateException: restoredUnderCertificateException
        )
    }

    /// The page gave itself a new address without loading a new document: a
    /// SPA route. Its content is new, so the translation rules are asked again.
    private func routeDidChange(_ url: URL?) {
        // A fragment-only move shows the same text; the rest is a new route.
        guard !PageTitle.sameDocument(url, lastRouteURL) else { return }
        lastRouteURL = url
        model?.pageRouteDidChange(url)
    }

    /// The colour at the top of the page may change as it scrolls, when a
    /// header scrolls away or a sticky one takes its place.
    private func scheduleScrollColorRead() {
        guard !colorReadPending else { return }
        colorReadPending = true
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in
            guard let self else { return }
            self.colorReadPending = false
            self.readPageColor()
        }
    }

    /// An extension such as Dark Reader recolours the page after it has
    /// loaded, without anything the app is told about.
    private func readPageColorAfterExtensions() {
        guard MainActor.assumeIsolated({ BrowserExtensions.hasRunning && model?.isPrivate == false }) else { return }
        let generation = pageGeneration
        for delay in [0.5, 1.5, 3.5] {
            DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
                guard let self, generation == self.pageGeneration else { return }
                self.readPageColor()
            }
        }
    }

    /// The colour the page shows at its top edge, as Safari tints its bar.
    /// Every answer is checked against the document it was asked of: an older
    /// page answering late must not paint the page the reader is on now.
    private func readPageColor() {
        guard let webView else { return }
        let generation = pageGeneration
        let url = webView.url
        webView.evaluateJavaScript(Self.pageColorScript) { [weak self] result, _ in
            guard let self else { return }
            DispatchQueue.main.async {
                guard generation == self.pageGeneration,
                      PageTitle.sameDocument(url, self.webView?.url) else { return }
                self.model?.updateThemeColor(from: result as? String)
            }
        }
    }

    /// The colour at the page's top edge, the way Safari picks its tint:
    /// `theme-color` is ignored, since a site's brand colour often has nothing
    /// to do with what the page shows. Three points along the top edge are
    /// sampled, each walking up to the first element with a solid background;
    /// when two agree, that is the colour. Otherwise the body's or the
    /// document's own background, else the page's canvas colour, which
    /// follows its own `color-scheme`. Every CSS colour form is read through a
    /// one-pixel canvas. Nil while the page is still loading.
    ///
    /// Android port: `PAGE_COLOR_SCRIPT` in `ui/screens/MiniBrowserWebView.kt`.
    static let pageColorScript = """
    (function() {
        var pixel = document.createElement('canvas');
        pixel.width = 1;
        pixel.height = 1;
        var ctx = pixel.getContext('2d', { willReadFrequently: true });
        function solid(c) {
            if (!c || !ctx) return null;
            ctx.clearRect(0, 0, 1, 1);
            ctx.fillStyle = 'rgba(0, 0, 0, 0)';
            ctx.fillStyle = c;
            ctx.fillRect(0, 0, 1, 1);
            var d = ctx.getImageData(0, 0, 1, 1).data;
            if (d[3] < 230) return null;
            return 'rgb(' + d[0] + ', ' + d[1] + ', ' + d[2] + ')';
        }
        function backgroundOf(el) {
            for (; el && el.nodeType === 1; el = el.parentElement) {
                var c = solid(window.getComputedStyle(el).backgroundColor);
                if (c) return c;
            }
            return null;
        }
        if (!document.body) return null;
        var w = window.innerWidth;
        var xs = [w * 0.1, w * 0.5, w * 0.9];
        var seen = {};
        for (var i = 0; i < xs.length; i++) {
            var c = backgroundOf(document.elementFromPoint(xs[i], 1));
            if (c) {
                seen[c] = (seen[c] || 0) + 1;
                if (seen[c] >= 2) return c;
            }
        }
        var page = solid(window.getComputedStyle(document.body).backgroundColor)
            || solid(window.getComputedStyle(document.documentElement).backgroundColor);
        if (page) return page;
        if (document.readyState === 'loading') return null;
        var probe = document.createElement('zc-canvas-probe');
        probe.style.cssText = 'position:absolute!important;width:0!important;height:0!important;'
            + 'background:none!important;background-color:Canvas!important';
        document.documentElement.appendChild(probe);
        var canvas = solid(window.getComputedStyle(probe).backgroundColor);
        probe.remove();
        return canvas;
    })()
    """

    /// The app's banner handling clicked a control in a frame of `origin`.
    func cookieBannerClicked(origin: String?) {
        lastConsentClick = origin.map { CookieBannerConfirm.Click(at: Date(), origin: $0) }
    }

    /// The reader touched the page after that click: what follows is theirs.
    func readerTookOverFromCookieBanner() {
        lastConsentClick = nil
    }

    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        navigationInFlight = true
        // A click from the page before this document is gone.
        lastConsentClick = nil
        DispatchQueue.main.async {
            self.model?.isLoading = true
            if let model = self.model { model.host?.pageDidStartLoading(model) }
        }
        // A new document starts at the top: drop the previous page's
        // scroll history so the bar's first decision is not carried over.
        lastScrollY = 0
        scrollDownRun = 0
        // A page that cannot scroll - an error page, a dead link - must not
        // leave the chrome tucked away with no way to bring it back.
        DispatchQueue.main.async {
            self.model?.setScrollHidesBar(false)
        }
    }

    func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
        // A committed document is on screen: the chrome starts over for it,
        // even when it is the previous page coming back. Every commit counts
        // as a new document for the colour, so a reload of the same address
        // cannot take the previous document's late answer.
        pageGeneration += 1
        (webView as? MiniBrowserWebView)?.abandonLinkPress()
        // The address arrives with the document; whatever the page asked of
        // itself before this belongs to the document that is gone.
        lastRouteURL = webView.url
        startOver(for: webView.url)
        if let url = webView.url { MainActor.assumeIsolated { model?.linkCleanerPageDidCommit(url) } }
        // This document's own trust names the certificate its connection used:
        // not secure when that is the one the reader accepted. Read here, so a
        // reload served from the cached TLS session - with no challenge to
        // watch - says the same as the first load did.
        let loadedUnderCertificateException = documentCameInUnderCertificateException(webView)
        committedDocumentUnderCertificateException = loadedUnderCertificateException
        DispatchQueue.main.async {
            self.model?.pageDidCommit(loadedUnderCertificateException: loadedUnderCertificateException)
            self.model?.historyDidChange()
            // A new document starts at 100%: this lands before the page is
            // painted, so the zoom never jumps in front of the reader.
            self.model?.applyPageZoom(force: true)
        }
        reportFirstPaint(of: webView)
    }

    /// The document's first frames, once its body is parsed: the earliest point
    /// a card can give way to the page without showing an empty view. Runs in
    /// the app's own world, so the page never sees it.
    private func reportFirstPaint(of webView: WKWebView) {
        let generation = pageGeneration
        webView.callAsyncJavaScript(
            """
            if (document.readyState === "loading") {
                await new Promise(r => document.addEventListener("DOMContentLoaded", r, { once: true }));
            }
            await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)));
            return true;
            """,
            in: nil,
            in: .defaultClient
        ) { [weak self] result in
            guard let self, generation == self.pageGeneration, case .success = result else { return }
            self.model?.paintCount += 1
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        navigationInFlight = false
        pageFinishedAt = CACurrentMediaTime()
        // The commit may have read the page's trust before WebKit settled it:
        // the finished document has it now, so its state is read once more.
        let settled = documentCameInUnderCertificateException(webView)
        if settled != committedDocumentUnderCertificateException {
            committedDocumentUnderCertificateException = settled
            DispatchQueue.main.async {
                self.model?.documentCertificateDidResolve(loadedUnderCertificateException: settled)
            }
        }
        // The reloaded document is laid out, but WebKit may still settle the
        // offset against the chrome's clearance; put the reader back after it.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { [weak self] in
            self?.model?.restoreScrollAfterReload()
            // A link opened from its preview: settle the reader at the spot
            // they had read to, now that late content has laid out too.
            Task { @MainActor [weak self] in
                await self?.model?.applyPendingScrollAnchor(final: true)
            }
        }
        // The document the reader sees is settled: read its colour once more,
        // since a page can set its theme after its first paint.
        startOver(for: webView.url)
        readPageColor()
        readPageColorAfterExtensions()
        DispatchQueue.main.async {
            self.model?.isLoading = false
            self.finishRefresh()
            self.model?.updateCurrentURL(webView.url)
            if let model = self.model { model.host?.pageDidFinishLoading(model) }
            self.model?.adoptPageTitle(webView.title ?? "")
            self.model?.recordVisit()
            // The document is settled: the reader's own rules may translate it.
            self.model?.translatePageIfNeeded()
            // A page whose own scripts rewrote the root style gets the
            // zoom back once it has settled.
            self.model?.applyPageZoom(force: true)
        }
    }

    /// The document in the web view came in under the reader's certificate
    /// exception: the leaf certificate its connection actually used is the one
    /// the reader accepted for that host. Read from the page's own server trust
    /// rather than from the challenge, which a reused TLS session skips.
    private func documentCameInUnderCertificateException(_ webView: WKWebView) -> Bool {
        guard let host = webView.url?.host,
              let trust = webView.serverTrust,
              let fingerprint = leafCertificateFingerprint(trust) else { return false }
        return MainActor.assumeIsolated {
            model?.isPageCertificateTrusted(host: host, fingerprint: fingerprint) ?? false
        }
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        navigationInFlight = false
        DispatchQueue.main.async {
            self.model?.isLoading = false
            self.finishRefresh()
            // The page may now be an error page that cannot scroll.
            self.model?.setScrollHidesBar(false)
        }
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        navigationInFlight = false
        DispatchQueue.main.async {
            self.model?.isLoading = false
            self.finishRefresh()
            self.model?.setScrollHidesBar(false)
            self.model?.loadDidFail(error)
        }
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        navigationInFlight = false
        DispatchQueue.main.async {
            self.model?.isLoading = false
            self.finishRefresh()
            guard let model = self.model else { return }
            // A page out of sight just reloads when it comes back.
            if model.host?.pageProcessDidTerminate(model) != true {
                model.webContentProcessDidTerminate()
            }
        }
    }
}

/// The page script behind WebKit's back/forward cache, and its handler.
///
/// A page taken from the cache is put back with its scroll position and its
/// old theme colour, and WebKit runs none of the callbacks a load would. The
/// page says so itself instead, so the chrome can start over for it.
enum BrowserPageShow {
    static let handlerName = "zenPageShow"

    static func addScript(to controller: WKUserContentController) {
        controller.addUserScript(WKUserScript(
            source: script,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true
        ))
    }

    static let script = """
    (function () {
      if (window.__zenPageShow) return;
      window.__zenPageShow = true;
      window.addEventListener('pageshow', function (event) {
        try {
          window.webkit.messageHandlers.\(handlerName).postMessage({ persisted: event.persisted });
        } catch (e) {}
      });
    })();
    """

    /// Weak to the driver, which owns the web view holding this handler.
    final class Handler: NSObject, WKScriptMessageHandler {
        private weak var driver: MiniBrowserWebDriver?

        init(driver: MiniBrowserWebDriver) {
            self.driver = driver
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard message.frameInfo.isMainFrame else { return }
            let persisted = (message.body as? [String: Any])?["persisted"] as? Bool ?? false
            MainActor.assumeIsolated {
                driver?.pageShownAgain(persisted: persisted)
            }
        }
    }
}

/// The main page reports a trusted click on a link, so a keyboard or assistive
/// activation counts as the reader's own action, while a script's `.click()` or
/// a forged message never does. Runs in an isolated world the page cannot reach.
enum BrowserLinkClicks {
    static let handlerName = "zenLinkClick"
    static let world = WKContentWorld.world(name: "TaraLinkClicks")

    static func addScript(to controller: WKUserContentController) {
        controller.addUserScript(WKUserScript(
            source: script,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true,
            in: world
        ))
    }

    static let script = """
    (function () {
      if (window.__zenLinkClick) return;
      window.__zenLinkClick = true;
      window.addEventListener('click', function (event) {
        if (!event.isTrusted) return;
        var href = '';
        try {
          var path = event.composedPath();
          for (var i = 0; i < path.length; i++) {
            var node = path[i];
            if (node && node.matches && node.matches('a[href], area[href]')) {
              var raw = node.href;
              href = typeof raw === 'string'
                ? raw
                : new URL(raw.baseVal, document.baseURI).href;
              break;
            }
          }
        } catch (e) {}
        try {
          window.webkit.messageHandlers.\(handlerName).postMessage({ href: href });
        } catch (e) {}
      }, true);
    })();
    """

    /// Weak to the driver, which owns the web view holding this handler.
    final class Handler: NSObject, WKScriptMessageHandler {
        private weak var driver: MiniBrowserWebDriver?

        init(driver: MiniBrowserWebDriver) {
            self.driver = driver
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard message.frameInfo.isMainFrame else { return }
            let href = (message.body as? [String: Any])?["href"] as? String
            MainActor.assumeIsolated {
                driver?.linkClicked(href: href)
            }
        }
    }
}

private extension WKSecurityOrigin {
    /// Names the origin, or nil for a frame that has none of its own.
    var consentKey: String? {
        host.isEmpty ? nil : "\(`protocol`)://\(host):\(port)"
    }
}

/// The page reports the app's own banner clicks: see `CookieBannerClicks`.
final class CookieBannerClickHandler: NSObject, WKScriptMessageHandler {
    private weak var driver: MiniBrowserWebDriver?

    init(driver: MiniBrowserWebDriver) {
        self.driver = driver
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        MainActor.assumeIsolated {
            if (message.body as? [String: Any])?["type"] as? String == "click" {
                driver?.cookieBannerClicked(origin: message.frameInfo.securityOrigin.consentKey)
            } else {
                driver?.readerTookOverFromCookieBanner()
            }
        }
    }
}

/// The SHA-256 of the leaf certificate a server trust presents, as lowercase
/// hex: the name the reader's certificate exception is pinned to.
private func leafCertificateFingerprint(_ trust: SecTrust) -> String? {
    guard let chain = SecTrustCopyCertificateChain(trust) as? [SecCertificate],
          let leaf = chain.first else { return nil }
    return SHA256.hash(data: SecCertificateCopyData(leaf) as Data)
        .map { String(format: "%02x", $0) }
        .joined()
}

enum NativeVideoFullscreen {
    @MainActor static func install(on controller: WKUserContentController) {
        controller.addUserScript(WKUserScript(
            source: script, injectionTime: .atDocumentStart, forMainFrameOnly: false, in: .page
        ))
    }

    // Keep the original user gesture and media element, including streams and playback position.
    static let script = """
    (() => {
      const enter = HTMLVideoElement.prototype.webkitEnterFullscreen;
      if (typeof enter !== 'function') return;
      let session;
      function exitDocument() {
        if (!session) return Promise.reject(new TypeError('Document is not in fullscreen'));
        return session.exit();
      }
      function exitLegacy() {
        if (session) void session.exit().catch(() => {});
      }
      function visible(video) {
        const rect = video.getBoundingClientRect();
        if (!rect.width || !rect.height || getComputedStyle(video).visibility !== 'visible') return false;
        for (let node = video; node; node = node.parentElement) {
          if (getComputedStyle(node).opacity === '0') return false;
        }
        return true;
      }

      // Native video presentation has its own lifecycle. Expose the requesting
      // element only while WebKit is actually presenting the video.
      function present(target, video, standard) {
        let active = false, timer, resolveEnter, rejectEnter, resolveExit, exiting;
        const entered = standard && new Promise((resolve, reject) => {
          resolveEnter = resolve;
          rejectEnter = reject;
        });
        const restore = [];
        const current = {
          video,
          exit() {
            if (!active) return Promise.reject(new TypeError('Document is not in fullscreen'));
            if (exiting) return exiting;
            exiting = new Promise(resolve => { resolveExit = resolve; });
            try { video.webkitExitFullscreen(); }
            catch (error) {
              exiting = null;
              resolveExit = null;
              return Promise.reject(error);
            }
            return exiting;
          }
        };
        function override(key, value) {
          const original = document[key];
          const previous = Object.getOwnPropertyDescriptor(document, key);
          Object.defineProperty(document, key, { configurable: true, get: () => active ? value : original });
          restore.push(() => {
            if (previous) Object.defineProperty(document, key, previous);
            else delete document[key];
          });
        }
        function change() {
          const source = target.isConnected ? target : document;
          for (const type of ['fullscreenchange', 'webkitfullscreenchange']) {
            source.dispatchEvent(new Event(type, { bubbles: true, composed: true }));
          }
        }
        function begin() {
          if (active || session !== current) return;
          clearTimeout(timer);
          active = true;
          resolveEnter?.();
          change();
        }
        function cleanup() {
          clearTimeout(timer);
          video.removeEventListener('webkitbeginfullscreen', begin);
          video.removeEventListener('webkitendfullscreen', end);
          for (const undo of restore) undo();
          if (session === current) session = null;
        }
        function end() {
          const wasActive = active;
          cleanup();
          active = false;
          if (!wasActive) {
            rejectEnter?.(new TypeError('Video did not enter fullscreen'));
            return;
          }
          resolveExit?.();
          change();
        }
        session = current;
        try {
          for (const key of ['fullscreenElement', 'webkitFullscreenElement', 'webkitCurrentFullScreenElement']) {
            if (key in document || key === 'fullscreenElement') override(key, target);
          }
          if ('webkitIsFullScreen' in document) override('webkitIsFullScreen', true);
          override('exitFullscreen', exitDocument);
          for (const key of ['webkitExitFullscreen', 'webkitCancelFullScreen']) {
            if (key in document) override(key, exitLegacy);
          }
          video.addEventListener('webkitbeginfullscreen', begin);
          video.addEventListener('webkitendfullscreen', end);
          // A slow stream can begin after this timeout. Keep the lifecycle
          // listeners and document overrides until WebKit actually begins or ends.
          timer = setTimeout(() => {
            if (video.webkitDisplayingFullscreen) begin();
          }, 3000);
          enter.call(video);
          return standard ? entered : undefined;
        } catch (error) {
          cleanup();
          throw error;
        }
      }
      for (const key of ['requestFullscreen', 'webkitRequestFullscreen', 'webkitRequestFullScreen']) {
        const original = Element.prototype[key];
        if (typeof original !== 'function') continue;
        Element.prototype[key] = function(...args) {
          let video = this instanceof HTMLVideoElement ? this : null;
          if (!video && this instanceof Element && this !== document.body && this !== document.documentElement) {
            const videos = this.querySelectorAll('video');
            if (videos.length === 1) video = videos[0];
          }
          if (!session && !document.fullscreenElement && !document.webkitFullscreenElement &&
              video && video.webkitSupportsFullscreen && video.videoWidth && visible(video)) {
            try {
              return present(this, video, key === 'requestFullscreen');
            } catch {
              // WebKit can decline a particular presentation even after metadata loaded.
            }
          }
          return original.apply(this, args);
        };
      }
    })();
    """
}
