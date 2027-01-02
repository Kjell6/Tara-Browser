import WebKit
import XCTest

@testable import ZenCompanion

/// Forms that do not say what their fields are for get that said for them, so
/// iOS can offer the reader's contact data above the keyboard.
@MainActor
final class FormFieldHintsTests: XCTestCase {
    /// One web view for every form: each load is a fresh document, and a new
    /// web process per form took most of this suite's time.
    private static var sharedWebView: WKWebView?
    private static var loads = 0

    override class func tearDown() {
        MainActor.assumeIsolated { sharedWebView = nil }
        super.tearDown()
    }

    /// Loads a form, puts a finger on the first field and reads every field's
    /// `autocomplete` by id (an empty string where there is none).
    private func hints(_ form: String) async throws -> [String: String] {
        let webView = Self.sharedWebView ?? {
            let configuration = WKWebViewConfiguration()
            FormFieldHints.addScript(to: configuration.userContentController)
            return WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 600), configuration: configuration)
        }()
        Self.sharedWebView = webView
        // The form before this one is still there until the new one commits.
        Self.loads += 1
        let ready = "ready\(Self.loads)"
        webView.loadHTMLString("<!doctype html><body>\(form)<p id=\(ready)></p>", baseURL: URL(string: "https://example.com"))
        var isThere = false
        for _ in 0 ..< 100 where !isThere {
            isThere = (try? await webView.evaluateJavaScript("!!document.getElementById('\(ready)')")) as? Bool == true
            if !isThere { try await Task.sleep(for: .milliseconds(50)) }
        }
        _ = try XCTUnwrap(isThere ? ready : nil, "The form did not load")
        let result = try await webView.evaluateJavaScript("""
        (function () {
          var fields = document.querySelectorAll('input');
          fields[0].dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, composed: true }));
          var out = {};
          fields.forEach(function (f) { out[f.id] = f.getAttribute('autocomplete') || ''; });
          return out;
        })()
        """)
        return try XCTUnwrap(result as? [String: String])
    }

    func testFieldsAreNamedFromTypeNameAndLabel() async throws {
        let found = try await hints("""
        <form><input id=a type=email name=x1><input id=b type=tel name=phone>
        <label>Vorname *<input id=c name=f3></label><label for=d>Last name:</label><input id=d>
        <input id=e name=plz><input id=f placeholder="City"><input id=g name=name>
        <input id=h name=comment></form>
        """)
        XCTAssertEqual(found, [
            "a": "email", "b": "tel", "c": "given-name", "d": "family-name",
            "e": "postal-code", "f": "address-level2", "g": "name", "h": "",
        ])
    }

    func testJoinedFieldNamesAreSplit() async throws {
        let found = try await hints("<form><input id=a name=billing_city><input id=b name=shippingZip><input id=c name='address[first_name]'></form>")
        XCTAssertEqual(found, ["a": "address-level2", "b": "postal-code", "c": "given-name"])
    }

    func testStreetFieldsAskForTheStreetOnly() async throws {
        let named = try await hints("<form><input id=a name=street><input id=b name=address2><input id=c name=x placeholder='Straße und Hausnummer'><input id=d name=email_address></form>")
        XCTAssertEqual(named, ["a": "address-line1", "b": "", "c": "address-line1", "d": "email"])
        let besideCity = try await hints("<form><input id=a autocomplete='shipping street-address'><input id=b autocomplete=address-level2></form>")
        XCTAssertEqual(besideCity, ["a": "shipping address-line1", "b": "address-level2"])
        let alone = try await hints("<form><input id=a autocomplete=street-address></form>")
        XCTAssertEqual(alone, ["a": "street-address"])
    }

    func testWhatThePageSaysStays() async throws {
        let found = try await hints("<form><input id=a type=email autocomplete=off><input id=b name=phone autocomplete=tel-national></form>")
        XCTAssertEqual(found, ["a": "off", "b": "tel-national"])
        let wholeForm = try await hints("<form autocomplete=off><input id=a type=email><input id=b name=phone autocomplete=tel></form>")
        XCTAssertEqual(wholeForm, ["a": "", "b": "tel"])
    }

    func testLoginsStayWithThePasswordSuggestions() async throws {
        let withPassword = try await hints("<form><input id=a type=email name=email><input id=b type=password></form>")
        XCTAssertEqual(withPassword, ["a": "", "b": ""])
        let nameFirst = try await hints("<form action='/login'><input id=a type=email name=email></form>")
        XCTAssertEqual(nameFirst, ["a": ""])
        let userName = try await hints("<form><input id=a type=email name=username></form>")
        XCTAssertEqual(userName, ["a": ""])
        let many = String(repeating: "<input type=hidden id=h>", count: 250)
        let farApart = try await hints("<form><input id=a type=email>\(many)<input id=b type=password></form>")
        XCTAssertEqual(farApart["a"], "")
    }

    func testAFormThatBecomesALoginIsLeftToThePasswordSuggestions() async throws {
        let found = try await hints("""
        <form id=f><input id=a type=email><input id=b name=city autocomplete=address-level2></form>
        <script>
        var a = document.getElementById('a');
        function touch() { a.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, composed: true })); }
        touch();
        var before = a.getAttribute('autocomplete');
        document.getElementById('f').insertAdjacentHTML('beforeend', '<input type=password id=p>');
        touch();
        document.getElementById('p').insertAdjacentHTML('afterend', '<input id=c autocomplete=' + before + '>');
        </script>
        """)
        XCTAssertEqual(found, ["a": "", "b": "address-level2", "p": "", "c": "email"])
    }

    func testOtherNumbersAreNotTakenForContactData() async throws {
        let found = try await hints("<form><input id=a type=tel name=cardnumber><input id=b name=company_name><input id=c name=coupon_code><label>Firmenname<input id=d name=name></label></form>")
        XCTAssertEqual(found, ["a": "", "b": "", "c": "", "d": ""])
    }

    func testCodesAndPartsOfANumberAreNotContactData() async throws {
        let found = try await hints("""
        <form><input id=a name=code placeholder="Code sent to your email"><input id=b name=x placeholder="Telefon-Bestätigungscode">
        <input id=c name=phone_country_code><input id=d name=phone_model><input id=e name=y placeholder="Telefon (mit Vorwahl)">
        <input id=f name=postal_code><input id=g name=z placeholder="Zip code"></form>
        """)
        XCTAssertEqual(found, ["a": "", "b": "", "c": "", "d": "", "e": "tel", "f": "postal-code", "g": "postal-code"])
    }

    func testWholeNamesAndWholeAddresses() async throws {
        let names = try await hints("<form><input id=a placeholder='Vor- und Nachname'><input id=b placeholder='First and last name'></form>")
        XCTAssertEqual(names, ["a": "name", "b": "name"])
        let alone = try await hints("<form><input id=a name=address></form>")
        XCTAssertEqual(alone, ["a": "street-address"])
        let besideCity = try await hints("<form><input id=a name=address><input id=b name=city></form>")
        XCTAssertEqual(besideCity, ["a": "address-line1", "b": "address-level2"])
        let cityList = try await hints("<form><input id=a name=address><select autocomplete=address-level2><option>Berlin</select></form>")
        XCTAssertEqual(cityList, ["a": "address-line1"])
    }

    func testFieldsWithoutAFormCountTogether() async throws {
        let contact = try await hints("<div><input id=a name=address><input id=b name=zip></div>")
        XCTAssertEqual(contact, ["a": "address-line1", "b": "postal-code"])
        let login = try await hints("<div><input id=a type=email name=email><input id=b type=password></div>")
        XCTAssertEqual(login, ["a": "", "b": ""])
        let apart = try await hints("<form id=f><input id=a type=email name=email></form><input id=b type=password form=f>")
        XCTAssertEqual(apart, ["a": "", "b": ""])
        let microsoft = try await hints("<form><input id=a type=email name=loginfmt></form>")
        XCTAssertEqual(microsoft, ["a": ""])
    }

    func testFieldsInsideWebComponentsAreLeftAlone() async throws {
        let found = try await hints("""
        <x-field id=host></x-field><input id=a name=vorname>
        <script>
        var inner = document.createElement('input');
        inner.name = 'email';
        host.attachShadow({ mode: 'open' }).append(inner);
        inner.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, composed: true }));
        var seen = inner.getAttribute('autocomplete') || 'none';
        document.getElementById('a').insertAdjacentHTML('afterend', '<input id=b autocomplete=' + seen + '>');
        </script>
        """)
        XCTAssertEqual(found, ["a": "given-name", "b": "none"])
    }

    /// Setting up the blocker for a page clears every script first.
    func testTheAppsOwnScriptsComeBackAfterBlockingIsSetUp() throws {
        let model = MiniBrowserModel(initialURL: nil, preferences: FakePreferences())
        let webView = MiniBrowserWebDriver.attach(to: model)
        model.prepareBlocking(for: try XCTUnwrap(URL(string: "https://example.com/")))
        let sources = webView.configuration.userContentController.userScripts.map(\.source)
        for script in [FormFieldHints.script, KeyboardViewportScroll.script, BrowserLinkClicks.script, BrowserPageShow.script] {
            XCTAssertEqual(sources.filter { $0 == script }.count, 1)
        }
    }

    // MARK: - Moving on to another field

    private final class Counter: NSObject, WKScriptMessageHandlerWithReply {
        var count = 0
        var looksAgain = true
        func userContentController(
            _ controller: WKUserContentController, didReceive message: WKScriptMessage,
            replyHandler: @escaping (Any?, String?) -> Void
        ) {
            // Only the requests to look again; frames are the handler's matter.
            guard (message.body as? [String: String])?.isEmpty == true else { return replyHandler(false, nil) }
            count += 1
            replyHandler(looksAgain, nil)
        }
    }

    /// Moves the focus from the first field to the second. Returns how often
    /// the app was told, and which `blur` events the page heard: the second
    /// field's meanwhile, then another field's.
    private func move(in form: String, typing: Bool = false, component: Bool = false, leaving: Bool = false, looksAgain: Bool = true) async throws -> (told: Int, heard: [String]) {
        let configuration = WKWebViewConfiguration()
        let counter = Counter()
        counter.looksAgain = looksAgain
        configuration.userContentController.addScriptMessageHandler(counter, contentWorld: FormFieldHints.world, name: FormFieldHints.handlerName)
        FormFieldHints.addScript(to: configuration.userContentController)
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 600), configuration: configuration)
        webView.loadHTMLString("<!doctype html><body>\(form)<p id=ready></p>", baseURL: URL(string: "https://example.com"))
        for _ in 0 ..< 100 {
            if (try? await webView.evaluateJavaScript("!!document.getElementById('ready')")) as? Bool == true { break }
            try await Task.sleep(for: .milliseconds(50))
        }
        // The view is in no window, so the page gets its focus events by hand.
        _ = try await webView.evaluateJavaScript("""
        window.heard = [];
        var root = document;
        if (\(component)) {
          var host = document.createElement('div');
          document.body.append(host);
          root = host.attachShadow({ mode: 'open' });
          root.append(document.querySelector('form'));
        }
        var one = root.getElementById('a'), two = root.getElementById('b');
        one.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, composed: true }));
        one.focus(); two.focus();
        two.dispatchEvent(new FocusEvent('focusin', { bubbles: true, composed: true, relatedTarget: one }));
        if (\(typing)) two.dispatchEvent(new InputEvent('beforeinput', { bubbles: true, composed: true }));
        if (\(leaving)) window.dispatchEvent(new FocusEvent('blur'));
        document.addEventListener('blur', function (e) { heard.push(e.target.id); }, true);
        true
        """)
        try await Task.sleep(for: .milliseconds(300))
        let early = counter.count
        if typing { try await Task.sleep(for: .milliseconds(300)) }
        _ = try await webView.evaluateJavaScript("""
        heard.length = 0;
        two.dispatchEvent(new FocusEvent('blur'));
        heard.push('then');
        one.dispatchEvent(new FocusEvent('blur'));
        true
        """)
        let heard = try await webView.evaluateJavaScript("heard")
        if typing { XCTAssertEqual(early, 0, "not while someone types") }
        let told = counter.count
        configuration.userContentController.removeAllScriptMessageHandlers()
        return (told, try XCTUnwrap(heard as? [String]))
    }

    func testMovingOnIsToldOnceAndUnheardByThePage() async throws {
        let result = try await move(in: "<form><input id=a name=vorname><input id=b type=email></form>")
        XCTAssertEqual(result.told, 1)
        XCTAssertEqual(result.heard, ["then", "a"], "only the input being taken back stays unheard")
        let typing = try await move(in: "<form><input id=a name=vorname><input id=b type=email></form>", typing: true)
        XCTAssertEqual(typing.told, 1)
    }

    func testThePageHearsEverythingWhenTheAppDoesNothing() async throws {
        let form = "<form><input id=a name=vorname><input id=b type=email></form>"
        let skipped = try await move(in: form, looksAgain: false)
        XCTAssertEqual(skipped.told, 1)
        XCTAssertEqual(skipped.heard, ["b", "then", "a"])
        let gone = try await move(in: form, leaving: true)
        XCTAssertEqual(gone.told, 0, "the focus is in another frame by then")
    }

    func testMovesIntoOtherFieldsCountToo() async throws {
        let comment = try await move(in: "<form><input id=a type=email><input id=b name=comment></form>")
        XCTAssertEqual(comment.told, 1)
        let message = try await move(in: "<form><input id=a name=vorname><textarea id=b></textarea></form>")
        XCTAssertEqual(message.told, 1)
        let component = try await move(in: "<form><input id=a autocomplete=given-name><input id=b autocomplete=email></form>", component: true)
        XCTAssertEqual(component.told, 1)
    }

    func testFieldsWithoutContactDataAreLeftAlone() async throws {
        let login = try await move(in: "<form><input id=a type=email name=email><input id=b type=password></form>")
        XCTAssertEqual(login.told, 0)
        let plain = try await move(in: "<form><input id=a name=comment><input id=b name=note></form>")
        XCTAssertEqual(plain.told, 0)
        XCTAssertEqual(plain.heard, ["b", "then", "a"])
    }

    /// Forwards to the real handler and counts the requests to look again.
    private final class Forwarder: NSObject, WKScriptMessageHandlerWithReply {
        let handler = FormFieldHints.Handler()
        var count = 0
        func userContentController(
            _ controller: WKUserContentController, didReceive message: WKScriptMessage,
            replyHandler: @escaping (Any?, String?) -> Void
        ) {
            if (message.body as? [String: String])?.isEmpty == true { count += 1 }
            handler.userContentController(controller, didReceive: message, replyHandler: replyHandler)
        }
    }

    func testMovingToAnotherFrameCountsToo() async throws {
        for (inner, expected) in [("<input id=a autocomplete=email>", 1), ("<input id=a name=comment>", 0)] {
            let configuration = WKWebViewConfiguration()
            let forwarder = Forwarder()
            configuration.userContentController.addScriptMessageHandler(
                forwarder, contentWorld: FormFieldHints.world, name: FormFieldHints.handlerName
            )
            FormFieldHints.addScript(to: configuration.userContentController)
            let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 600), configuration: configuration)
            webView.loadHTMLString(
                "<!doctype html><body><iframe id=f srcdoc='\(inner)<p id=ready></p>'></iframe><input id=b name=comment>",
                baseURL: URL(string: "https://example.com")
            )
            for _ in 0 ..< 100 {
                let ready = "!!document.getElementById('f')?.contentDocument?.getElementById('ready') && !!document.getElementById('b')"
                if (try? await webView.evaluateJavaScript(ready)) as? Bool == true { break }
                try await Task.sleep(for: .milliseconds(50))
            }
            _ = try await webView.evaluateJavaScript("""
            var frame = document.getElementById('f').contentWindow, one = frame.document.getElementById('a');
            var two = document.getElementById('b');
            one.focus();
            one.dispatchEvent(new frame.FocusEvent('focusin', { bubbles: true, composed: true }));
            one.dispatchEvent(new frame.FocusEvent('focusout', { bubbles: true, composed: true }));
            frame.dispatchEvent(new frame.FocusEvent('blur'));
            two.focus();
            two.dispatchEvent(new FocusEvent('focusin', { bubbles: true, composed: true }));
            true
            """)
            try await Task.sleep(for: .milliseconds(500))
            XCTAssertEqual(forwarder.count, expected, inner)
            configuration.userContentController.removeAllScriptMessageHandlers()
        }
    }

    // MARK: - Viewport scrolling while the keyboard pans

    @discardableResult
    private func pageJS(_ webView: WKWebView, _ source: String) async throws -> Any? {
        try await webView.callAsyncJavaScript(source, arguments: [:], in: nil, contentWorld: .page)
    }

    @discardableResult
    private func viewportJS(_ webView: WKWebView, _ source: String) async throws -> Any? {
        try await webView.callAsyncJavaScript(source, arguments: [:], in: nil, contentWorld: FormFieldHints.world)
    }

    private func viewportPage(overflowY: String = "hidden") async throws -> WKWebView {
        let configuration = WKWebViewConfiguration()
        KeyboardViewportScroll.addScript(to: configuration.userContentController)
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 600), configuration: configuration)
        webView.loadHTMLString("""
        <!doctype html>
        <style>
          html, body { margin: 0; height: 100%; }
          body { overflow-y: \(overflowY); }
          #dialog { position: fixed; top: 40px; left: 0; right: 0; max-height: 200px; overflow-y: auto; }
          #dialog input { display: block; height: 44px; }
          #fill { height: 600px; }
        </style>
        <body><div id=dialog><input id=a><input id=b><div id=fill></div></div><p id=ready></p></body>
        """, baseURL: URL(string: "https://example.com"))
        var isThere = false
        for _ in 0 ..< 100 where !isThere {
            isThere = (try? await webView.evaluateJavaScript("!!document.getElementById('ready')")) as? Bool == true
            if !isThere { try await Task.sleep(for: .milliseconds(50)) }
        }
        _ = try XCTUnwrap(isThere ? true : nil, "The page did not load")
        let configured = try await viewportJS(webView, """
        window.__vp = { offsetTop: 0, height: 300, scale: 1 };
        const viewport = window.visualViewport;
        if (!viewport) return false;
        for (const key of ['offsetTop', 'height', 'scale']) {
          Object.defineProperty(viewport, key, { configurable: true, get: () => window.__vp[key] });
        }
        window.__scroll = { x: 0, y: 0 };
        Object.defineProperty(window, 'innerHeight', { configurable: true, get: () => 600 });
        Object.defineProperty(window, 'scrollX', { configurable: true, get: () => window.__scroll.x });
        Object.defineProperty(window, 'scrollY', { configurable: true, get: () => window.__scroll.y });
        return true;
        """) as? Bool
        XCTAssertEqual(configured, true, "The synthetic viewport could not be installed")
        try await pageJS(webView, """
        window.heard = 0;
        document.addEventListener('scroll', () => { window.heard += 1; }, true);
        """)
        return webView
    }

    private func focusField(_ webView: WKWebView, _ id: String) async throws {
        try await viewportJS(webView, """
        const field = document.getElementById('\(id)');
        field.focus();
        field.dispatchEvent(new FocusEvent('focusin', { bubbles: true, composed: true }));
        """)
    }

    private func blurField(_ webView: WKWebView, _ id: String) async throws {
        try await viewportJS(webView, """
        const field = document.getElementById('\(id)');
        field.blur();
        field.dispatchEvent(new FocusEvent('focusout', { bubbles: true, composed: true }));
        """)
    }

    /// Pans the synthetic visual viewport and delivers the document scroll
    /// event WebKit would send. By default scrollY follows the pan, so the
    /// layout position stays put.
    private func viewportScroll(
        _ webView: WKWebView, offsetTop: Double, scrollY: Double? = nil, scale: Double = 1, on id: String? = nil
    ) async throws {
        let target = id.map { "document.getElementById('\($0)')" } ?? "document"
        try await viewportJS(webView, """
        window.__vp.offsetTop = \(offsetTop);
        window.__vp.scale = \(scale);
        window.__scroll.y = \(scrollY ?? offsetTop);
        \(target).dispatchEvent(new Event('scroll'));
        """)
    }

    private func heardScrolls(_ webView: WKWebView) async throws -> Int {
        let value = try await pageJS(webView, "return window.heard")
        return try XCTUnwrap(value as? NSNumber).intValue
    }

    func testFirstFocusHidesTheKeyboardPanFromThePage() async throws {
        let webView = try await viewportPage()
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 120)
        let heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 0)
    }

    func testSecondFieldAlreadyPannedKeepsHidingLaterPans() async throws {
        let webView = try await viewportPage()
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 120)
        var heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 0)
        try await focusField(webView, "b")
        try await viewportScroll(webView, offsetTop: 180)
        heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 0)
    }

    func testNormalLayoutScrollingStillReachesThePage() async throws {
        let webView = try await viewportPage()
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 0, scrollY: 60)
        let heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 1)
    }

    func testNestedScrollingStillReachesThePage() async throws {
        let webView = try await viewportPage()
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 120, on: "dialog")
        var heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 1)
        try await viewportScroll(webView, offsetTop: 180)
        heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 1, "a nested scroll must not end the viewport protection")
    }

    func testUnlockedPageKeepsItsScrollEvents() async throws {
        let webView = try await viewportPage(overflowY: "auto")
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 120)
        let heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 1)
    }

    func testZoomedPageKeepsItsScrollEvents() async throws {
        let webView = try await viewportPage()
        try await viewportJS(webView, "window.__vp.scale = 1.5;")
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 120, scale: 1.5)
        var heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 1, "focus while zoomed is not tracked")
        try await viewportJS(webView, "window.__vp.scale = 1; window.__vp.offsetTop = 0; window.__scroll.y = 0;")
        try await focusField(webView, "b")
        try await viewportScroll(webView, offsetTop: 180, scale: 2)
        heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 2, "zooming after focus lets the scroll through")
        try await viewportScroll(webView, offsetTop: 240, scale: 1)
        heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 3, "returning to 1× does not resume without a new focus")
    }

    func testBlurEndsTheViewportProtection() async throws {
        let webView = try await viewportPage()
        try await focusField(webView, "a")
        try await viewportScroll(webView, offsetTop: 120)
        var heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 0)
        try await blurField(webView, "a")
        try await viewportScroll(webView, offsetTop: 180)
        heard = try await heardScrolls(webView)
        XCTAssertEqual(heard, 1)
    }
}
