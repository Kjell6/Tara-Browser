import UIKit
import WebKit

/// An open page as extensions see it. One object per page for as long as it is
/// open: WebKit tells tabs apart by identity.
@available(iOS 18.4, *)
@MainActor
final class ExtensionTab: NSObject, WKWebExtensionTab {
    private weak var representedModel: MiniBrowserModel?
    var model: MiniBrowserModel? {
        guard let representedModel, !representedModel.isPrivate else { return nil }
        return representedModel
    }

    func invalidate() { representedModel = nil }
    private weak var center: ExtensionCenter?

    init(model: MiniBrowserModel, center: ExtensionCenter) {
        self.representedModel = model
        self.center = center
    }

    private var pages: OpenPagesStore? {
        guard let sheet = center?.linkSheetPages,
              sheet.peek === model || sheet.pages.contains(where: { $0.model === model }) else { return center?.pages }
        return sheet
    }
    private var page: OpenPage? { pages?.pages.first { $0.model === model } }

    func window(for context: WKWebExtensionContext) -> (any WKWebExtensionWindow)? { center?.window }

    func indexInWindow(for context: WKWebExtensionContext) -> Int {
        center?.tabs.firstIndex { $0 === self } ?? NSNotFound
    }

    func parentTab(for context: WKWebExtensionContext) -> (any WKWebExtensionTab)? {
        guard let opener = page?.openerID.flatMap({ pages?.page($0) }) else { return nil }
        return center?.tab(for: opener.model)
    }

    /// Nil while the page sleeps.
    func webView(for context: WKWebExtensionContext) -> WKWebView? { model?.webView }

    func title(for context: WKWebExtensionContext) -> String? { model?.pageTitle }

    func url(for context: WKWebExtensionContext) -> URL? { model?.webView?.url ?? model?.pageURL }

    func isLoadingComplete(for context: WKWebExtensionContext) -> Bool { model?.webView?.isLoading != true }

    func isSelected(for context: WKWebExtensionContext) -> Bool { center?.activeTab === self }

    func shouldGrantPermissionsOnUserGesture(for context: WKWebExtensionContext) -> Bool { true }

    func loadURL(_ url: URL, for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void) {
        if ExtensionCenter.isExtensionPage(url) {
            center?.showPage(url, of: context)
        } else if let sameTab = BrowserNavigationPolicy.sameTabURL(url), let model {
            if model.webView == nil {
                guard let page, let pages else { return completionHandler(URLError(.cancelled)) }
                pages.wakeForExtension(page, navigation: .navigate(sameTab))
            } else {
                do {
                    let queued = try model.queueDuringWake(.navigate(sameTab))
                    model.protectExtensionLoad()
                    if !queued { model.load(url: sameTab) }
                } catch { return completionHandler(error) }
            }
        }
        completionHandler(nil)
    }

    func reload(
        fromOrigin: Bool, for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void
    ) {
        guard let model else { return completionHandler(URLError(.cancelled)) }
        if model.webView == nil {
            guard let page, let pages else { return completionHandler(URLError(.cancelled)) }
            pages.wakeForExtension(page, navigation: .reload(fromOrigin: fromOrigin))
        } else {
            do {
                let queued = try model.queueDuringWake(.reload(fromOrigin: fromOrigin))
                model.protectExtensionLoad()
                if queued { return completionHandler(nil) }
            } catch { return completionHandler(error) }
            if fromOrigin { model.hardReload() } else { model.reload() }
        }
        completionHandler(nil)
    }

    func activate(for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void) {
        if let page, let pages {
            // A tab brought to the front shows: the sheet makes way.
            if !pages.isLinkSheet { LinkSheet.shared.close() }
            pages.activate(page.id)
        }
        completionHandler(nil)
    }

    func close(for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void) {
        guard let model, let pages else { return completionHandler(URLError(.cancelled)) }
        pages.pageRequestedClose(model)
        completionHandler(nil)
    }
}

/// The browser as extensions see it: one window with every tab that is not
/// private.
@available(iOS 18.4, *)
@MainActor
final class ExtensionWindow: NSObject, WKWebExtensionWindow {
    private weak var center: ExtensionCenter?

    init(center: ExtensionCenter) {
        self.center = center
    }

    func tabs(for context: WKWebExtensionContext) -> [any WKWebExtensionTab] { center?.tabs ?? [] }
    func activeTab(for context: WKWebExtensionContext) -> (any WKWebExtensionTab)? { center?.activeTab }
    func windowType(for context: WKWebExtensionContext) -> WKWebExtension.WindowType { .normal }
    func windowState(for context: WKWebExtensionContext) -> WKWebExtension.WindowState { .normal }
    func isPrivate(for context: WKWebExtensionContext) -> Bool { false }
    func frame(for context: WKWebExtensionContext) -> CGRect { UIScreen.main.bounds }
    func screenFrame(for context: WKWebExtensionContext) -> CGRect { UIScreen.main.bounds }

    func focus(for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void) {
        completionHandler(nil)
    }
}

/// A page of the extension's own, its options or a welcome page, in a sheet
/// over the browser. It never becomes one of the reader's tabs: WebKit only
/// loads it in a web view made for that extension.
@available(iOS 18.4, *)
@MainActor
final class ExtensionPage: NSObject, WKWebExtensionTab, WKUIDelegate, WKNavigationDelegate, Identifiable {
    let title: String
    let webView: WKWebView
    private weak var center: ExtensionCenter?

    private let origin: URL

    static func belongs(_ url: URL, to origin: URL) -> Bool {
        ExtensionCenter.isExtensionPage(url) && url.host != nil && url.host == origin.host
            && url.port == origin.port && url.user == nil && url.password == nil
    }

    init?(url: URL, context: WKWebExtensionContext, center: ExtensionCenter) {
        origin = context.baseURL
        guard Self.belongs(url, to: context.baseURL), let configuration = context.webViewConfiguration else { return nil }
        title = context.webExtension.displayName ?? ""
        webView = WKWebView(frame: .zero, configuration: configuration)
        self.center = center
        super.init()
        webView.uiDelegate = self
        webView.navigationDelegate = self
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.load(URLRequest(url: url))
    }

    func webView(for context: WKWebExtensionContext) -> WKWebView? { webView }

    func activate(for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void) {
        completionHandler(nil)
    }

    func close(for context: WKWebExtensionContext, completionHandler: @escaping ((any Error)?) -> Void) {
        center?.close(self)
        completionHandler(nil)
    }

    // MARK: - Web view

    /// A link to the web leaves the sheet and opens as a tab.
    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping @MainActor (WKNavigationActionPolicy) -> Void
    ) {
        guard navigationAction.targetFrame?.isMainFrame == true else { return decisionHandler(.allow) }
        guard let url = navigationAction.request.url else { return decisionHandler(.cancel) }
        if Self.belongs(url, to: origin) || url.absoluteString == "about:blank" {
            return decisionHandler(.allow)
        }
        decisionHandler(.cancel)
        if let page = BrowserNavigationPolicy.sameTabURL(url) { center?.leave(self, for: page) }
    }

    func webView(
        _ webView: WKWebView,
        createWebViewWith configuration: WKWebViewConfiguration,
        for navigationAction: WKNavigationAction,
        windowFeatures: WKWindowFeatures
    ) -> WKWebView? {
        if let url = BrowserNavigationPolicy.sameTabURL(navigationAction.request.url) {
            center?.leave(self, for: url)
        } else if let url = navigationAction.request.url, Self.belongs(url, to: origin) {
            webView.load(navigationAction.request)
        }
        return nil
    }

    func webViewDidClose(_ webView: WKWebView) { center?.close(self) }

    func webView(
        _ webView: WKWebView,
        runJavaScriptAlertPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping @MainActor () -> Void
    ) {
        ExtensionQuestion.ask(title: title, message: message, yes: nil) { _ in completionHandler() }
    }

    func webView(
        _ webView: WKWebView,
        runJavaScriptConfirmPanelWithMessage message: String,
        initiatedByFrame frame: WKFrameInfo,
        completionHandler: @escaping @MainActor (Bool) -> Void
    ) {
        ExtensionQuestion.ask(title: title, message: message, yes: "OK", no: "Cancel", completionHandler)
    }
}

/// A system alert with one or two answers, over whatever is on screen.
@MainActor
enum ExtensionQuestion {
    /// Answers with no when there is nothing to show the question on.
    static func ask(
        title: String, message: String, yes: String?, no: String = "OK",
        _ answer: @escaping @MainActor (Bool) -> Void
    ) {
        // Answers by itself when the alert goes away with what is under it.
        let reply = DialogAnswer<Bool>(fallback: false) { said in MainActor.assumeIsolated { answer(said) } }
        guard let presenter = BrowserDownloads.topViewController() else { return }
        let alert = UIAlertController(title: title, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: no, style: .cancel) { _ in reply.send(false) })
        if let yes {
            alert.addAction(UIAlertAction(title: yes, style: .default) { _ in reply.send(true) })
        }
        presenter.present(alert, animated: true)
    }
}
