import XCTest

@testable import ZenCompanion

/// URL/search resolution parity for the address field: an explicit scheme
/// wins, `dot-and-no-space` is a host, everything else searches — with
/// `dots and a space` deliberately searching (never treated as a host).
final class BrowserInputTests: XCTestCase {
    func testEmptyQueryResolvesToNil() {
        XCTAssertNil(BrowserInput.resolve("", engine: .duckDuckGo))
        XCTAssertNil(BrowserInput.resolve("   \n\t ", engine: .google))
    }

    func testWhitespaceIsTrimmedBeforeResolving() {
        XCTAssertEqual(
            BrowserInput.resolve("  example.com \n", engine: .duckDuckGo),
            URL(string: "https://example.com")
        )
    }

    func testExplicitSchemeIsPassedThrough() {
        XCTAssertEqual(
            BrowserInput.resolve("https://example.com/path?q=1", engine: .duckDuckGo),
            URL(string: "https://example.com/path?q=1")
        )
        XCTAssertEqual(
            BrowserInput.resolve("mailto:support@kjell.cc", engine: .duckDuckGo),
            URL(string: "mailto:support@kjell.cc")
        )
    }

    func testDotWithoutSpaceBecomesHTTPS() {
        XCTAssertEqual(
            BrowserInput.resolve("example.com", engine: .duckDuckGo),
            URL(string: "https://example.com")
        )
        XCTAssertEqual(
            BrowserInput.resolve("192.168.0.1:8080", engine: .duckDuckGo),
            URL(string: "http://192.168.0.1:8080"),
            "IP addresses and localhost use http, like Safari and Chrome"
        )
    }

    /// Same table as Android `BrowserInputTests`: page addresses resolve.
    func testPageAddressesResolve() {
        let cases: [(String, String)] = [
            ("example.com", "https://example.com"),
            ("github.com/torvalds/linux", "https://github.com/torvalds/linux"),
            ("example.com:8080/x", "https://example.com:8080/x"),
            ("localhost", "http://localhost"),
            ("localhost:3000/api", "http://localhost:3000/api"),
            ("192.168.0.1:8080", "http://192.168.0.1:8080"),
            ("https://example.com/path?q=1", "https://example.com/path?q=1"),
            ("HTTP://Example.com", "HTTP://Example.com"),
            ("mailto:support@kjell.cc", "mailto:support@kjell.cc"),
            ("tel:+391234567", "tel:+391234567"),
            ("about:blank", "about:blank"),
        ]
        for (input, expected) in cases {
            XCTAssertEqual(BrowserInput.typedURL(input)?.absoluteString, expected, input)
        }
    }

    /// Same table as Android: anything that isn't a page address searches,
    /// including script and file URLs.
    func testEverythingElseSearches() {
        let searches = [
            "site:example.com",
            "javascript:alert(1)",
            "file:///etc/hosts",
            "intent://scan#Intent;scheme=zxing;end",
            "data:text/html,hi",
            "3.14",
            "hello.world foo",
            "zen companion",
        ]
        for input in searches {
            XCTAssertNil(BrowserInput.typedURL(input), input)
            XCTAssertEqual(
                BrowserInput.resolve(input, engine: .duckDuckGo),
                SearchEngine.duckDuckGo.searchURL(for: input),
                input
            )
        }
    }

    func testDotWithSpaceSearches() {
        let resolved = BrowserInput.resolve("hello.world foo", engine: .duckDuckGo)
        XCTAssertEqual(resolved, SearchEngine.duckDuckGo.searchURL(for: "hello.world foo"))
        XCTAssertTrue(resolved?.absoluteString.contains("duckduckgo.com") == true)
    }

    func testPlainQuerySearchesWithSelectedEngine() {
        for engine in ZenCompanion.SearchEngines.builtIn {
            XCTAssertEqual(
                BrowserInput.resolve("zen companion", engine: engine),
                engine.searchURL(for: "zen companion"),
                "resolution must use the selected engine \(engine.id)"
            )
        }
    }

    func testDisplayTextPrefersHost() {
        XCTAssertEqual(
            BrowserInput.displayText(for: URL(string: "https://example.com/some/path")!),
            "example.com"
        )
        XCTAssertEqual(
            BrowserInput.displayText(for: URL(string: "about:config")!),
            "about:config"
        )
    }

    /// Links from other apps may only be web addresses: anything else would
    /// reach the browser as script, a file or another app's data.
    func testOnlyWebAddressesAreAcceptedFromOtherApps() {
        XCTAssertTrue(BrowserInput.isWebAddress(URL(string: "https://example.com/a?b=1")!))
        XCTAssertTrue(BrowserInput.isWebAddress(URL(string: "http://localhost:8765/x")!))
        XCTAssertTrue(BrowserInput.isWebAddress(URL(string: "HTTPS://Example.com")!))
        for raw in [
            "file:///etc/hosts",
            "javascript:alert(1)",
            "data:text/html,hi",
            "mailto:nobody@example.com",
            "tel:+391234567",
            "about:blank",
        ] {
            XCTAssertFalse(BrowserInput.isWebAddress(URL(string: raw)!), raw)
        }
    }

    // MARK: - tara:// and zsync:// links

    /// Both spellings of the app's own link are accepted: `tara://` is the
    /// current one, `zsync://` shipped first and existing Shortcuts use it.
    func testOwnLinkSchemesAreTaraAndZsync() {
        XCTAssertEqual(BrowserInput.ownLinkSchemes, ["tara", "zsync"])
    }

    /// Every case below is written with `zsync` and run once per own scheme.
    private func ownLinkVariants(_ raw: String) -> [String] {
        BrowserInput.ownLinkSchemes.sorted().map {
            raw.replacingOccurrences(of: "zsync", with: $0, options: .caseInsensitive)
        }
    }

    /// The app's own `tara://open?url=` form opens a page in Tara Browser before
    /// Apple grants the browser role, so a Shortcut can hand one over.
    func testOwnOpenLinkNamesItsTargetPage() {
        let cases: [(String, String)] = [
            (
                "zsync://open?url=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1%26c%3D2",
                "https://example.com/a?b=1&c=2"
            ),
            // Encoded parameters inside the target survive exactly one decode.
            (
                "zsync://open?url=https%3A%2F%2Fexample.com%2Fsearch%3Fq%3Da%2520b%26page%3D2",
                "https://example.com/search?q=a%20b&page=2"
            ),
            // An http target, and a plus that is part of the address.
            (
                "zsync://open?url=http%3A%2F%2Flocalhost%3A8765%2Fx",
                "http://localhost:8765/x"
            ),
            (
                "zsync://open?url=https%3A%2F%2Fexample.com%2Fa+b",
                "https://example.com/a+b"
            ),
            // Scheme and host match like any URI; a bare slash is the same
            // host.
            (
                "ZSYNC://OPEN/?url=https%3A%2F%2Fexample.com%2F",
                "https://example.com/"
            ),
        ]
        for (template, expected) in cases {
            for raw in ownLinkVariants(template) {
                XCTAssertEqual(
                    BrowserInput.incomingWebAddress(URL(string: raw)!)?.absoluteString,
                    expected,
                    raw
                )
            }
        }
    }

    /// An own link is ignored silently unless it is exactly
    /// `tara://open?url=<http(s) address with a host>` (or `zsync://`).
    func testOwnOpenLinkAcceptsNothingElse() {
        for raw in [
            "zsync://other?url=https%3A%2F%2Fexample.com",
            "zsync://open/elsewhere?url=https%3A%2F%2Fexample.com",
            "zsync://open",
            "zsync://open?url=",
            "zsync://open?target=https%3A%2F%2Fexample.com",
            "zsync://open?url=https%3A%2F%2Fexample.com&x=1",
            "zsync://open?url=https%3A%2F%2F",
            "zsync:open?url=https%3A%2F%2Fexample.com",
        ].flatMap(ownLinkVariants) {
            XCTAssertNil(BrowserInput.incomingWebAddress(URL(string: raw)!), raw)
        }
        for encoded in [
            "javascript%3Aalert(1)",
            "file%3A%2F%2F%2Fetc%2Fhosts",
            "data%3Atext%2Fhtml%2Chi",
            "intent%3A%2F%2Fscan%2F%23Intent%3Bscheme%3Dzxing%3Bend",
            "mailto%3Anobody%40example.com",
        ] {
            for raw in ownLinkVariants("zsync://open?url=\(encoded)") {
                XCTAssertNil(BrowserInput.incomingWebAddress(URL(string: raw)!), raw)
            }
        }
    }

    /// A plain web link from another app still passes through untouched, and
    /// a web address without a host does not.
    func testIncomingWebAddressPassesPlainWebLinks() {
        XCTAssertEqual(
            BrowserInput.incomingWebAddress(URL(string: "https://example.com/a?b=1")!)?.absoluteString,
            "https://example.com/a?b=1"
        )
        XCTAssertNil(BrowserInput.incomingWebAddress(URL(string: "https://")!))
    }
}

/// A preview opens for a resting finger only, never for one that scrolls.
final class LinkPressTests: XCTestCase {
    private let press = LinkPress(startedAt: 100, start: CGPoint(x: 50, y: 300))

    func testWaitsForTheRestOfTheHold() {
        XCTAssertEqual(press.remainingHold(at: 100.17), 0.33, accuracy: 0.001)
        XCTAssertEqual(press.remainingHold(at: 101), 0)
    }

    func testASmallWobbleIsStillALongPress() {
        var press = press
        press.move(to: CGPoint(x: 53, y: 305))
        XCTAssertFalse(press.isOver)
    }

    func testScrollingAwayEndsItEvenWhenTheFingerComesBack() {
        var press = press
        press.move(to: CGPoint(x: 50, y: 285))
        press.move(to: press.start)
        XCTAssertTrue(press.isOver)
    }

    func testLiftingEndsIt() {
        var press = press
        press.end()
        XCTAssertTrue(press.isOver)
    }

    /// A busy phone asks about a link long after the finger scrolled on: that
    /// is still that finger's question, and opens nothing.
    func testALateQuestionStillBelongsToTheFinger() {
        var press = press
        press.move(to: CGPoint(x: 50, y: 285), at: 100.4)
        press.end(at: 100.9)
        XCTAssertEqual(press.overAt, 100.4)
        XCTAssertTrue(press.isAsked(at: 102.5))
        XCTAssertFalse(press.isAsked(at: 130))
    }
}

/// The link a preview grows out of.
final class LinkLiftTests: XCTestCase {
    private func picture(_ draw: (UIGraphicsImageRendererContext) -> Void) -> UIImage {
        UIGraphicsImageRenderer(size: CGSize(width: 100, height: 40)).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 100, height: 40))
            draw(context)
        }
    }

    func testAPlainPageGivesItsColorEvenWithWordsCrossingTheEdge() {
        let image = picture { context in
            UIColor.black.setFill()
            context.fill(CGRect(x: 0, y: 10, width: 6, height: 12))
        }
        var white: CGFloat = 0
        LinkLift.edgeColor(of: image)?.getWhite(&white, alpha: nil)
        XCTAssertEqual(white, 1, accuracy: 0.01)
    }

    func testAPhotoBehindTheLinkHasNoEdgeColor() {
        let image = picture { context in
            for x in 0..<100 {
                UIColor(hue: CGFloat(x) / 100, saturation: 1, brightness: 1, alpha: 1).setFill()
                context.fill(CGRect(x: x, y: 0, width: 1, height: 40))
            }
        }
        XCTAssertNil(LinkLift.edgeColor(of: image))
    }

    /// A link that ends one line and starts the next: two plates around the
    /// words, nothing beside them.
    func testThePlateKeepsToTheTextOfEachLine() {
        let size = CGSize(width: 416, height: 66)
        let rows = LinkOutline.rows(
            of: [CGRect(x: 288, y: 8, width: 120, height: 22), CGRect(x: 8, y: 38, width: 150, height: 22)],
            in: size
        )
        XCTAssertEqual(rows, [
            CGRect(x: 282, y: 4, width: 132, height: 30), CGRect(x: 2, y: 34, width: 162, height: 30)
        ])
        let plate = LinkOutline.path(rows: rows, corner: 8)
        XCTAssertTrue(plate.contains(CGPoint(x: 340, y: 19)))
        XCTAssertTrue(plate.contains(CGPoint(x: 80, y: 49)))
        XCTAssertFalse(plate.contains(CGPoint(x: 100, y: 15)))
        XCTAssertFalse(plate.contains(CGPoint(x: 250, y: 50)))
        XCTAssertFalse(plate.contains(CGPoint(x: 282.5, y: 4.5)), "corners are round")
    }

    func testLinesUnderEachOtherShareOnePlate() {
        let rows = LinkOutline.rows(
            of: [CGRect(x: 100, y: 8, width: 200, height: 20), CGRect(x: 8, y: 44, width: 292, height: 20)],
            in: CGSize(width: 308, height: 72)
        )
        let plate = LinkOutline.path(rows: rows, corner: 8)
        XCTAssertTrue(plate.contains(CGPoint(x: 200, y: 36)), "no gap between the lines")
        XCTAssertFalse(plate.contains(CGPoint(x: 40, y: 18)))
    }

    func testPiecesOfOneLineAreOneRow() {
        let rows = LinkOutline.rows(
            of: [CGRect(x: 10, y: 10, width: 40, height: 20), CGRect(x: 50, y: 12, width: 60, height: 18)],
            in: CGSize(width: 200, height: 60)
        )
        XCTAssertEqual(rows, [CGRect(x: 4, y: 6, width: 112, height: 28)])
    }

    func testThePlateFillsOutIntoTheWholeCard() {
        let rows = [CGRect(x: 282, y: 4, width: 132, height: 30), CGRect(x: 2, y: 34, width: 162, height: 30)]
        let size = CGSize(width: 370, height: 500)
        XCTAssertEqual(LinkOutline.spread(rows, over: size, by: 0), rows)
        let full = LinkOutline.spread(rows, over: size, by: 1)
        XCTAssertEqual(full[0].union(full[1]), CGRect(origin: .zero, size: size))
        XCTAssertEqual(full[0].maxY, full[1].minY)
    }

    func testTheMorphStartsAsTheLinkAndEndsAsTheCard() {
        let link = CGSize(width: 120, height: 40), card = CGSize(width: 370, height: 560)
        XCTAssertEqual(LinkMorphCurve.size(0, from: link, to: card), link)
        XCTAssertEqual(LinkMorphCurve.size(1, from: link, to: card), card)
        XCTAssertEqual(LinkMorphCurve.ease(0.2, from: 0.3, to: 0.75), 0)
        XCTAssertEqual(LinkMorphCurve.ease(1.02, from: 0.3, to: 0.75), 1)
    }
}
