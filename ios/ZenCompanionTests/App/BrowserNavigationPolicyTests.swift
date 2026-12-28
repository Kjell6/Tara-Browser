import XCTest

@testable import ZenCompanion

final class BrowserNavigationPolicyTests: XCTestCase {
    func testWebSchemesLoadInWebView() {
        let urls = [
            "https://example.com",
            "http://example.com",
            "about:blank",
            "data:text/plain,hi",
            "blob:https://example.com/1234",
            "file:///tmp/index.html",
            "javascript:void(0)",
        ]
        for raw in urls {
            XCTAssertTrue(
                BrowserNavigationPolicy.loadsInWebView(URL(string: raw)!),
                raw
            )
        }
    }

    func testAppSchemesOpenExternally() {
        let urls = [
            "mailto:test@example.com",
            "tel:+491234567",
            "sms:+491234567",
            "facetime:+491234567",
            "youtube://watch?v=abc",
            "intent://watch?v=abc#Intent;scheme=youtube;end",
        ]
        for raw in urls {
            XCTAssertFalse(
                BrowserNavigationPolicy.loadsInWebView(URL(string: raw)!),
                raw
            )
        }
    }

    func testSchemeMatchingIsCaseInsensitive() {
        XCTAssertTrue(BrowserNavigationPolicy.loadsInWebView(URL(string: "HTTPS://EXAMPLE.COM")!))
    }

    func testUrlWithoutSchemeStaysInWebView() {
        XCTAssertTrue(BrowserNavigationPolicy.loadsInWebView(URL(string: "example.com")!))
    }

    func testNewWindowKeepsHttpAndHttpsInTheSameTab() {
        XCTAssertEqual(
            BrowserNavigationPolicy.sameTabURL(URL(string: "http://www.org.chemie.uni-muenchen.de/ac/kornath/flusssaeure-hf/"))?.absoluteString,
            "http://www.org.chemie.uni-muenchen.de/ac/kornath/flusssaeure-hf/"
        )
        XCTAssertEqual(
            BrowserNavigationPolicy.sameTabURL(URL(string: "https://www.google.com/goto?url=abc"))?.absoluteString,
            "https://www.google.com/goto?url=abc"
        )
    }

    func testBlankNewWindowDoesNotReplaceThePage() {
        XCTAssertNil(BrowserNavigationPolicy.sameTabURL(URL(string: "about:blank")))
        XCTAssertNil(BrowserNavigationPolicy.sameTabURL(URL(string: "about:blank/")))
        XCTAssertNil(BrowserNavigationPolicy.sameTabURL(URL(string: "javascript:void(0)")))
        XCTAssertNil(BrowserNavigationPolicy.sameTabURL(nil))
    }

    /// Another app opens only from a tap in the main page; script, redirect
    /// and iframe navigations are dropped (matches Android `BLOCK`).
    func testOtherAppsOpenOnlyFromATapInTheMainPage() {
        XCTAssertTrue(BrowserNavigationPolicy.opensExternally(userTapped: true, isMainFrame: true))
        XCTAssertFalse(BrowserNavigationPolicy.opensExternally(userTapped: false, isMainFrame: true))
        XCTAssertFalse(BrowserNavigationPolicy.opensExternally(userTapped: true, isMainFrame: false))
        XCTAssertFalse(BrowserNavigationPolicy.opensExternally(userTapped: false, isMainFrame: false))
    }

    /// A message app is what the reader meant: no question in between.
    func testMessageAppsOpenAtOnce() {
        let urls = [
            "mailto:test@example.com",
            "tel:+491234567",
            "sms:+491234567",
            "facetime:+491234567",
            "facetime-audio:+491234567",
        ]
        for raw in urls {
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(
                    URL(string: raw)!, tapped: true, mainFrame: true
                ),
                .openNow,
                raw
            )
        }
    }

    /// A link the reader certainly tapped opens any app at once: iOS asks the
    /// first time by itself. Never from a frame.
    func testATrustedLinkClickOpensAnyAppAtOnce() {
        for raw in ["spotify://track/1", "someapp://open", "itms-appss://apps.apple.com/app/id1", "mailto:a@example.com"] {
            let url = URL(string: raw)!
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(url, tapped: true, trusted: true, fromReader: true, mainFrame: true),
                .openNow,
                raw
            )
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(url, tapped: true, trusted: true, fromReader: true, mainFrame: false),
                .block,
                raw
            )
        }
    }

    /// A link this browser loads under another address still goes to its app,
    /// but only from a real tap that leads to another site.
    func testRewrittenLinksAreOfferedToTheirAppOnlyFromATapToAnotherSite() {
        let video = URL(string: "https://www.youtube.com/watch?v=abc")!
        func offers(_ trusted: Bool, _ page: String?) -> Bool {
            BrowserNavigationPolicy.offersUniversalLink(trusted: trusted, from: page.flatMap { URL(string: $0) }, to: video)
        }
        XCTAssertTrue(offers(true, "https://www.google.com/search?q=a"))
        XCTAssertTrue(offers(true, nil))
        XCTAssertFalse(offers(true, "https://m.youtube.com/"))
        XCTAssertFalse(offers(false, "https://www.google.com/search?q=a"))
    }

    /// Without a certain tap, every other app is named in the question the
    /// reader answers.
    func testOtherAppsAreAskedAboutFirst() {
        let known = [
            ("instagram://app", "Instagram"),
            ("whatsapp://send?text=hi", "WhatsApp"),
            ("spotify://track/1", "Spotify"),
            ("youtube://watch?v=abc", "YouTube"),
            ("twitter://user?screen_name=abc", "X"),
            ("x://user?screen_name=abc", "X"),
            ("fb://profile/1", "Facebook"),
            ("facebook://profile/1", "Facebook"),
            ("maps://?q=Berlin", "Maps"),
            ("comgooglemaps://?q=Berlin", "Maps"),
            ("itms-appss://apps.apple.com/app/id1", "App Store"),
        ]
        for (raw, app) in known {
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(
                    URL(string: raw)!, tapped: true, mainFrame: true
                ),
                .ask(appName: app),
                raw
            )
            XCTAssertEqual(BrowserNavigationPolicy.appName(forScheme: URL(string: raw)!.scheme), app, raw)
        }
        XCTAssertEqual(
            BrowserNavigationPolicy.externalSchemeAction(
                URL(string: "someapp://open")!, tapped: true, mainFrame: true
            ),
            .ask(appName: nil)
        )
        XCTAssertNil(BrowserNavigationPolicy.appName(forScheme: "someapp"))
        XCTAssertNil(BrowserNavigationPolicy.appName(forScheme: nil))
    }

    func testAppOffersRequireOneRecentActionOnAVisibleMainPage() {
        var offers = BrowserNavigationPolicy.AppOfferWindow()
        func take(
            now: Double, touch: Double = 0, action: Double = 0, load: Double = 0, loading: Bool = true,
            visible: Bool = true, source: Bool = true, target: Bool = true
        ) -> Bool {
            offers.take(now: now, touchAt: touch, actionAt: action, loadAt: load, loading: loading,
                        visible: visible, sourceMain: source, targetMain: target)
        }
        XCTAssertFalse(take(now: 1))
        XCTAssertFalse(take(now: 11, load: 10, visible: false))
        XCTAssertFalse(take(now: 11, load: 10, source: false))
        XCTAssertFalse(take(now: 11, load: 10, target: false))
        XCTAssertFalse(take(now: 11, load: 10, loading: false))
        XCTAssertTrue(take(now: 11, load: 10))
        XCTAssertFalse(take(now: 12, load: 10))
        XCTAssertTrue(take(now: 14, touch: 13, loading: false))
        XCTAssertFalse(take(now: 15, touch: 13, load: 10))
        XCTAssertFalse(take(now: 25, load: 20))
        XCTAssertTrue(take(now: 31, load: 30))
        // A trusted keyboard or assistive link activation needs no touch.
        XCTAssertTrue(take(now: 41, action: 40, loading: false))
        XCTAssertFalse(take(now: 42, action: 40, loading: false))
        XCTAssertTrue(take(now: 47, action: 46, loading: false))
    }

    /// A button's script or a redirect asks, also for a message app: only a
    /// tapped link is certain.
    func testAppLinksThatFollowFromTheReaderAreAskedAbout() {
        for (raw, app) in [("itms-appss://apps.apple.com/app/id1", "App Store"), ("mailto:test@example.com", nil), ("tel:123", nil)] {
            let url = URL(string: raw)!
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(url, tapped: false, fromReader: true, mainFrame: true),
                .ask(appName: app),
                raw
            )
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(url, tapped: false, fromReader: true, mainFrame: false),
                .block,
                raw
            )
        }
    }

    /// Without a tap, or from a subframe, nothing is asked and nothing opens.
    func testAppLinksWithoutATapInTheMainFrameStayPut() {
        let url = URL(string: "instagram://app")!
        XCTAssertEqual(
            BrowserNavigationPolicy.externalSchemeAction(url, tapped: false, mainFrame: true),
            .block
        )
        XCTAssertEqual(
            BrowserNavigationPolicy.externalSchemeAction(url, tapped: true, mainFrame: false),
            .block
        )
        XCTAssertEqual(
            BrowserNavigationPolicy.externalSchemeAction(url, tapped: false, mainFrame: false),
            .block
        )
    }

    /// http(s) never leaves the app on its own: it always stays in the web
    /// view, so no undocumented navigation policy is needed.
    func testWebAddressesNeverOpenAnotherApp() {
        for raw in ["https://example.com", "http://example.com", "about:blank"] {
            XCTAssertEqual(
                BrowserNavigationPolicy.externalSchemeAction(
                    URL(string: raw)!, tapped: true, mainFrame: true
                ),
                .block,
                raw
            )
        }
    }

    /// Sites such as X send a user agent without Safari's ending to
    /// `x-safari-https://`, which leaves the page blank.
    func testUserAgentEndsLikeSafari() {
        XCTAssertEqual(
            BrowserNavigationPolicy.safariApplicationName(systemVersion: "26.1"),
            "Version/26.1 Mobile/15E148 Safari/604.1"
        )
        XCTAssertEqual(
            BrowserNavigationPolicy.safariApplicationName(systemVersion: "26"),
            "Version/26.0 Mobile/15E148 Safari/604.1"
        )
        XCTAssertEqual(
            BrowserNavigationPolicy.safariApplicationName(systemVersion: "18.6.2"),
            "Version/18.6 Mobile/15E148 Safari/604.1"
        )
    }

    /// Desktop mode must not carry the `Mobile` token, or sites keep serving
    /// the mobile version.
    func testDesktopUserAgentIsSafariOnAMac() {
        let agent = BrowserNavigationPolicy.desktopUserAgent(systemVersion: "26.1")
        XCTAssertEqual(
            agent,
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.1 Safari/605.1.15"
        )
        XCTAssertFalse(agent.contains("Mobile"))
    }

    // MARK: - HTTPS-only mode

    func testHTTPSOnlyUpgradesPlainHTTP() {
        let upgraded = HTTPSOnly.upgrade(URL(string: "http://example.com/a?b=1#c")!, except: [])
        XCTAssertEqual(upgraded?.absoluteString, "https://example.com/a?b=1#c")
        XCTAssertEqual(
            HTTPSOnly.upgrade(URL(string: "http://example.com:80/")!, except: [])?.absoluteString,
            "https://example.com/"
        )
    }

    func testHTTPSOnlyLeavesOtherAddressesAlone() {
        let untouched = [
            "https://example.com",
            "about:blank",
            "http://localhost/",
            "http://intranet/",
            "http://printer.local/",
            "http://192.168.1.1/",
            "http://[::1]/",
            "http://example.com:8080/",
        ]
        for raw in untouched {
            XCTAssertNil(HTTPSOnly.upgrade(URL(string: raw)!, except: []), raw)
        }
    }

    func testHTTPSOnlyHonoursTheReadersException() {
        let url = URL(string: "http://Example.com./page")!
        XCTAssertNil(HTTPSOnly.upgrade(url, except: [HTTPSOnly.exceptionKey("example.com")]))
        XCTAssertNotNil(HTTPSOnly.upgrade(url, except: [HTTPSOnly.exceptionKey("other.com")]))
    }

    func testHTTPSOnlyDowngradeIsTheSameAddressOverHTTP() {
        XCTAssertEqual(
            HTTPSOnly.downgrade(URL(string: "https://example.com/a?b=1")!)?.absoluteString,
            "http://example.com/a?b=1"
        )
        XCTAssertNil(HTTPSOnly.downgrade(URL(string: "http://example.com")!))
    }
}
