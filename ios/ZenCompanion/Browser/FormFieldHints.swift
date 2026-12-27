import WebKit

/// Lets iOS offer the reader's own contact data in forms that never say what
/// their fields are for.
///
/// WebKit tells the keyboard a field's kind only from its `autocomplete`
/// attribute, not from its name, label or `type="email"`. Safari closes that
/// gap with guesses of its own, which other browsers cannot use. So the same
/// guess is made here, as the attribute the page left out. The data itself
/// never comes near the app: iOS shows it above the keyboard, and only a tap
/// puts it into the field.
enum FormFieldHints {
    static let handlerName = "zenFormFieldMoved"
    static let world = WKContentWorld.world(name: "zenFormFieldHints")

    static func addScript(to controller: WKUserContentController) {
        controller.addUserScript(WKUserScript(
            source: script,
            injectionTime: .atDocumentStart,
            // Checkouts often keep their address form in a frame.
            forMainFrameOnly: false,
            in: world
        ))
    }

    /// WebKit reads the attribute right before the page's own focus events, so
    /// a form is labelled when the finger goes down on it. A focus labels the
    /// rest of the form for the arrows above the keyboard.
    ///
    /// What the page says itself stays, `autocomplete="off"` included. The one
    /// exception is a street that would be filled with the whole address.
    /// Forms with a password, and fields that look like a login, are left to
    /// the password suggestions.
    ///
    /// iOS keeps the first field's suggestion when the focus moves on inside a
    /// page (seen in a bare web view, iOS 27), and a tap would put the wrong
    /// text into the field. The app is told, takes the keyboard back for the
    /// new field (`refreshKeyboardSuggestions`), and the page hears nothing of
    /// it: a field that seems left would show its "required" message.
    static let script = #"""
    (function () {
      // Matched against words split at case, dashes and underscores.
      var LOGIN = /\blog ?in\b|\bsign ?in\b|\buser ?(name|id)?\b|benutzer|anmeld/;
      var OTHER = /search|\bsuch|coupon|voucher|gutschein|\bcard|karte|\biban\b|\bcv[cv]\b|\botp\b|verif|company|firma|captcha/;
      var RULES = [
        ['email', /\be ?mail\b/],
        ['tel', /phone|telefon|\bmobile?\b|handy|\btel\b/],
        ['postal-code', /\bzip|\bpost(al)? ?code|postleitzahl|\bplz\b/],
        ['given-name', /\b(first|given) ?name|\bfname\b|vorname/],
        ['family-name', /\b(last|family) ?name|\blname\b|surname|nachname/],
        ['address-level2', /\bcity\b|\btown\b|\bort\b|\bwohnort\b|\bstadt\b/],
        ['address-line1', /street(?! ?(no|nr|num|2))|stra(ss|\u00df)e|anschrift|\baddress ?(line)? ?1\b|^((billing|shipping|delivery|home|postal) ?)?address$/],
        ['name', /^((full|your) ?)?name$|^vor und nachname$/]
      ];

      function words(text) {
        return (text || '').slice(0, 80)
          .replace(/([a-z])([A-Z])/g, '$1 $2')
          .replace(/[^A-Za-z0-9\u00c0-\u024f]+/g, ' ')
          .trim().toLowerCase();
      }

      function labelText(field) {
        var labels = field.labels, text = '';
        for (var i = 0; labels && i < labels.length; i++) text += ' ' + labels[i].textContent;
        return text;
      }

      function hint(field) {
        if (field.type === 'email') return 'email';
        // The most deliberate description first; each is matched on its own.
        var texts = [field.name, field.id, labelText(field),
                     field.getAttribute('aria-label'), field.placeholder];
        for (var i = 0; i < texts.length; i++) {
          var text = words(texts[i]);
          for (var j = 0; text && j < RULES.length; j++) {
            if (RULES[j][1].test(text)) return RULES[j][0];
          }
        }
        return null;
      }

      function describe(field) {
        return [field.name, field.id, labelText(field),
                field.getAttribute('aria-label'), field.placeholder].map(words).join(' ');
      }

      function label(target) {
        if (!target || !target.matches || !target.matches('input')) return;
        var form = target.form;
        var fields = form ? form.elements : [target];
        if (form && (form.querySelector('input[type="password"]')
            || LOGIN.test(['action', 'name', 'id'].map(function (key) { return words(form.getAttribute(key)); }).join(' ')))) return;
        for (var i = 0; i < fields.length && i < 200; i++) {
          var field = fields[i];
          if (!field.matches('input') || field.hasAttribute('autocomplete')) continue;
          if (!/^(text|email|tel)$/.test(field.type)) continue;
          var described = describe(field);
          if (LOGIN.test(described) || OTHER.test(described)) continue;
          var found = hint(field);
          if (found) field.setAttribute('autocomplete', found);
        }
        streetOnly(fields);
      }

      // iOS fills "street-address" with city and postal code included. In one
      // line next to fields of their own, they would be in the form twice.
      function streetOnly(fields) {
        var kinds = Array.prototype.map.call(fields, function (field) {
          return (field.getAttribute('autocomplete') || '').trim().toLowerCase().split(/\s+/).pop();
        });
        if (kinds.indexOf('address-level2') < 0 && kinds.indexOf('postal-code') < 0) return;
        if (kinds.indexOf('address-line1') >= 0) return;
        kinds.forEach(function (kind, i) {
          if (kind !== 'street-address' || !fields[i].matches('input')) return;
          fields[i].setAttribute('autocomplete',
            fields[i].getAttribute('autocomplete').replace(/street-address\s*$/i, 'address-line1'));
        });
      }

      function touched(event) {
        var target = event.composedPath()[0];
        if (!target || !target.closest) return;
        // A tap on a field's label focuses the field.
        var owner = target.closest('label');
        label(owner && owner.control ? owner.control : target);
      }

      window.addEventListener('pointerdown', touched, true);
      window.addEventListener('focusin', touched, true);

      var KINDS = RULES.map(function (rule) { return rule[0]; }).concat(['street-address']);
      function isContact(field) {
        var kind = (field.getAttribute('autocomplete') || '').trim().toLowerCase().split(/\s+/).pop();
        return field.type !== 'password' && KINDS.indexOf(kind) >= 0;
      }

      var refreshed = null, over = 0, soon = 0;
      function finish() {
        clearTimeout(over);
        refreshed = null;
      }
      ['blur', 'focus', 'focusin', 'focusout'].forEach(function (type) {
        window.addEventListener(type, function (event) {
          // The page's own focus has not moved: only the app's has.
          if (refreshed && document.activeElement === refreshed
              && (event.target === refreshed || event.target === window)) {
            event.stopImmediatePropagation();
            if (type === 'focusin') finish();
          }
        }, true);
      });
      window.addEventListener('focusin', function (event) {
        var field = event.target, last = event.relatedTarget;
        if (!field.matches || !field.matches('input') || !last || !last.matches || !last.matches('input')) return;
        if (field.type === 'password' || last.type === 'password') return;
        if (!isContact(field) && !isContact(last)) return;
        finish();
        // Once the keyboard has taken over the new field, and only for the
        // last of several quick moves.
        clearTimeout(soon);
        soon = setTimeout(function () {
          if (document.activeElement !== field) return;
          refreshed = field;
          over = setTimeout(finish, 500);
          window.webkit.messageHandlers.zenFormFieldMoved.postMessage(null);
        }, 200);
      }, true);
    })();
    """#

    /// Weak to the web view, which owns this handler through its configuration.
    final class Handler: NSObject, WKScriptMessageHandler {
        weak var webView: MiniBrowserWebView?

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            webView?.refreshKeyboardSuggestions()
        }
    }
}
