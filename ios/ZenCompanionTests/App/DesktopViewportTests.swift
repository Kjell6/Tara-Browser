import WebKit
import XCTest

@testable import ZenCompanion

/// "Request Desktop Site" must also widen pages that size themselves to the
/// screen, or responsive sites keep their mobile version.
@MainActor
final class DesktopViewportTests: XCTestCase {
    private let site = URL(string: "https://example.com/")!

    private func hasViewportScript(_ webView: WKWebView) -> Bool {
        webView.configuration.userContentController.userScripts
            .contains { $0.source == DesktopViewportScript.source }
    }

    func testDesktopSiteAddsTheViewportScriptAndTakesItAwayAgain() throws {
        try XCTSkipUnless(DesktopViewportScript.isNeeded(on: UIDevice.current.userInterfaceIdiom), "phone only")
        let model = MiniBrowserModel(initialURL: nil, preferences: FakePreferences())
        let webView = MiniBrowserWebDriver.attach(to: model)
        defer { model.sleep() }

        model.prepareBlocking(for: site)
        XCTAssertFalse(hasViewportScript(webView))

        model.toggleDesktopSite()
        model.prepareBlocking(for: site)
        XCTAssertTrue(hasViewportScript(webView))

        model.toggleDesktopSite()
        model.prepareBlocking(for: site)
        XCTAssertFalse(hasViewportScript(webView))
    }

    /// On iPad a responsive page keeps the window's own width; only a phone
    /// gets the widened one.
    func testOnlyAPhoneNeedsTheViewportScript() {
        XCTAssertTrue(DesktopViewportScript.isNeeded(on: .phone))
        XCTAssertFalse(DesktopViewportScript.isNeeded(on: .pad))
    }

    /// The script itself, in a plain web view: a `width=device-width` page
    /// lays out at the desktop width, also when the tag comes in later.
    func testScriptLaysAResponsivePageOutAtDesktopWidth() async throws {
        try XCTSkipUnless(DesktopViewportScript.isNeeded(on: UIDevice.current.userInterfaceIdiom), "phone only")
        let configuration = WKWebViewConfiguration()
        configuration.userContentController.addUserScript(WKUserScript(
            source: DesktopViewportScript.source,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true
        ))
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 402, height: 874), configuration: configuration)
        let window = UIWindow(frame: webView.frame)
        window.addSubview(webView)
        window.isHidden = false
        defer {
            window.isHidden = true
            webView.removeFromSuperview()
        }
        webView.loadHTMLString("""
        <html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
        <body><script>
        var late = document.createElement('meta');
        late.name = 'viewport';
        late.content = 'width=device-width';
        document.head.appendChild(late);
        </script></body></html>
        """, baseURL: site)

        var width: Int?
        for _ in 0..<50 {
            guard !webView.isLoading else {
                try await Task.sleep(for: .milliseconds(100))
                continue
            }
            width = try? await webView.evaluateJavaScript("window.innerWidth") as? Int
            if width == DesktopViewportScript.width { break }
            try await Task.sleep(for: .milliseconds(100))
        }
        XCTAssertEqual(width, DesktopViewportScript.width)
        let contents = try await webView.evaluateJavaScript(
            "Array.from(document.querySelectorAll('meta[name=viewport]')).map(function (m) { return m.content; }).join(',')"
        ) as? String
        XCTAssertEqual(contents, "width=980,width=980")
    }

    /// A page that swaps in a whole new head brings its viewport tag inside
    /// it, as one inserted node.
    func testScriptRewritesATagInsideAReplacedHead() async throws {
        try XCTSkipUnless(DesktopViewportScript.isNeeded(on: UIDevice.current.userInterfaceIdiom), "phone only")
        let configuration = WKWebViewConfiguration()
        configuration.userContentController.addUserScript(WKUserScript(
            source: DesktopViewportScript.source,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true
        ))
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 402, height: 874), configuration: configuration)
        let window = UIWindow(frame: webView.frame)
        window.addSubview(webView)
        window.isHidden = false
        defer {
            window.isHidden = true
            webView.removeFromSuperview()
        }
        webView.loadHTMLString("""
        <html><head></head><body><script>
        var head = document.createElement('head');
        head.innerHTML = '<meta name="viewport" content="width=device-width">';
        document.documentElement.replaceChild(head, document.head);
        </script></body></html>
        """, baseURL: site)

        var contents: String?
        for _ in 0..<50 {
            guard !webView.isLoading else {
                try await Task.sleep(for: .milliseconds(100))
                continue
            }
            contents = try? await webView.evaluateJavaScript(
                "Array.from(document.querySelectorAll('meta[name=viewport]')).map(function (m) { return m.content; }).join(',')"
            ) as? String
            if contents == "width=980" { break }
            try await Task.sleep(for: .milliseconds(100))
        }
        XCTAssertEqual(contents, "width=980")
    }

    /// Two fingers zoom a page that forbids it, as in Safari.
    func testAPageThatForbidsZoomingCanStillBeZoomed() async throws {
        for lock in ["user-scalable=no", "maximum-scale=1"] {
            let model = MiniBrowserModel(initialURL: nil, preferences: FakePreferences())
            let webView = MiniBrowserWebDriver.attach(to: model)
            defer { model.sleep() }
            webView.frame = CGRect(x: 0, y: 0, width: 402, height: 874)
            let window = UIWindow(frame: webView.frame)
            window.addSubview(webView)
            window.isHidden = false
            defer { window.isHidden = true }
            webView.loadHTMLString("""
            <html><head><meta name="viewport" content="width=device-width, initial-scale=1, \(lock)">
            <title>Locked</title></head><body><div style="height:2000px">Text</div></body></html>
            """, baseURL: site)

            // The page's own height tells that its viewport is in force; an
            // empty web view can be zoomed anyway.
            for _ in 0..<50 where webView.scrollView.contentSize.height < 2000 {
                try await Task.sleep(for: .milliseconds(100))
            }
            XCTAssertGreaterThanOrEqual(webView.scrollView.contentSize.height, 2000, lock)
            XCTAssertGreaterThan(webView.scrollView.maximumZoomScale, 1, lock)
            XCTAssertEqual(webView.scrollView.zoomScale, 1, accuracy: 0.001, lock)
            XCTAssertEqual(webView.scrollView.pinchGestureRecognizer?.isEnabled, true, lock)
        }
    }
}
