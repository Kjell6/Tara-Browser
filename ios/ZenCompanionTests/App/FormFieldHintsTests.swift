import WebKit
import XCTest

@testable import ZenCompanion

/// Forms that do not say what their fields are for get that said for them, so
/// iOS can offer the reader's contact data above the keyboard.
@MainActor
final class FormFieldHintsTests: XCTestCase {
    /// Loads a form, puts a finger on the first field and reads every field's
    /// `autocomplete` by id (an empty string where there is none).
    private func hints(_ form: String) async throws -> [String: String] {
        let configuration = WKWebViewConfiguration()
        FormFieldHints.addScript(to: configuration.userContentController)
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 600), configuration: configuration)
        webView.loadHTMLString("<!doctype html><body>\(form)<p id=ready></p>", baseURL: URL(string: "https://example.com"))
        for _ in 0 ..< 100 {
            if (try? await webView.evaluateJavaScript("!!document.getElementById('ready')")) as? Bool == true { break }
            try await Task.sleep(for: .milliseconds(50))
        }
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
    }

    func testLoginsStayWithThePasswordSuggestions() async throws {
        let withPassword = try await hints("<form><input id=a type=email name=email><input id=b type=password></form>")
        XCTAssertEqual(withPassword, ["a": "", "b": ""])
        let nameFirst = try await hints("<form action='/login'><input id=a type=email name=email></form>")
        XCTAssertEqual(nameFirst, ["a": ""])
        let userName = try await hints("<form><input id=a type=email name=username></form>")
        XCTAssertEqual(userName, ["a": ""])
    }

    func testOtherNumbersAreNotTakenForContactData() async throws {
        let found = try await hints("<form><input id=a type=tel name=cardnumber><input id=b name=company_name><input id=c name=coupon_code></form>")
        XCTAssertEqual(found, ["a": "", "b": "", "c": ""])
    }

    // MARK: - Moving on to another field

    private final class Counter: NSObject, WKScriptMessageHandler {
        var count = 0
        func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
            count += 1
        }
    }

    /// Moves the focus from the first field to the second. Returns how often
    /// the app was asked for fresh suggestions, and which `blur` events the
    /// page heard: the second field's meanwhile, then another field's.
    private func move(in form: String) async throws -> (asked: Int, heard: [String]) {
        let configuration = WKWebViewConfiguration()
        let counter = Counter()
        configuration.userContentController.add(counter, contentWorld: FormFieldHints.world, name: FormFieldHints.handlerName)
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
        var one = document.getElementById('a'), two = document.getElementById('b');
        one.focus(); two.focus();
        two.dispatchEvent(new FocusEvent('focusin', { bubbles: true, relatedTarget: one }));
        document.addEventListener('blur', function (e) { heard.push(e.target.id); }, true);
        true
        """)
        try await Task.sleep(for: .milliseconds(400))
        _ = try await webView.evaluateJavaScript("""
        heard.length = 0;
        two.dispatchEvent(new FocusEvent('blur'));
        heard.push('then');
        one.dispatchEvent(new FocusEvent('blur'));
        true
        """)
        let heard = try await webView.evaluateJavaScript("heard")
        let asked = counter.count
        configuration.userContentController.removeAllScriptMessageHandlers()
        return (asked, try XCTUnwrap(heard as? [String]))
    }

    func testMovingOnAsksForTheNewFieldsSuggestionUnheardByThePage() async throws {
        let result = try await move(in: "<form><input id=a name=vorname><input id=b type=email></form>")
        XCTAssertEqual(result.asked, 1)
        XCTAssertEqual(result.heard, ["then", "a"], "only the keyboard being taken back stays unheard")
    }

    func testOtherFieldsKeepTheirKeyboard() async throws {
        let login = try await move(in: "<form><input id=a type=email name=email><input id=b type=password></form>")
        XCTAssertEqual(login.asked, 0)
        let plain = try await move(in: "<form><input id=a name=comment><input id=b name=note></form>")
        XCTAssertEqual(plain.asked, 0)
        XCTAssertEqual(plain.heard, ["b", "then", "a"])
    }
}
