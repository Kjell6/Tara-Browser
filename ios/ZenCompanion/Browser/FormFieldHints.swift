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
    /// With a hardware keyboard, iOS 27 keeps the first field's suggestion when
    /// the focus moves on inside a page, in any web view, and a tap would put
    /// the wrong text into the field. So the app is told of the move and makes
    /// iOS look again (`refreshSuggestionsForHardwareKeyboard`). The page hears
    /// nothing of that: a field that seems left would show its "required" message.
    static let script = #"""
    (function () {
      // Matched against words split at case, dashes and underscores.
      var LOGIN = /\blog ?in|\bsign ?in\b|\buser ?(name|id)?\b|benutzer|anmeld/;
      var OTHER = /search|\bsuch|coupon|voucher|gutschein|\bcard|karte|\biban\b|\bcv[cv]\b|\botp\b|verif|company|firma|captcha|\bsms\b|\b[2m]fa\b|einmal|(?<!(zip|post|postal) ?)code\b|vorwahl|durchwahl|prefix|extension|\bext\b|model|device|ger\u00e4t/;
      // "Phone (with area code)" is still the whole number.
      var WITH_CODE = /\b(mit|inkl|incl|with|including) ((country|area) code|vorwahl)\b/g;
      var RULES = [
        ['email', /\be ?mail\b/],
        ['tel', /phone|telefon|\bmobile?\b|handy|\btel\b/],
        ['postal-code', /\bzip|\bpost(al)? ?code|postleitzahl|\bplz\b/],
        ['name', /^((full|your) ?)?name$|\bfull ?name\b|\bvor (und )?nachname|\bfirst (and )?last ?name/],
        ['given-name', /\b(first|given) ?name|\bfname\b|vorname/],
        ['family-name', /\b(last|family) ?name|\blname\b|surname|nachname/],
        ['address-level2', /\bcity\b|\btown\b|\bort\b|\bwohnort\b|\bstadt\b/],
        ['address-line1', /street(?! ?(no|nr|num|2))|stra(ss|\u00df)e|\baddress ?(line)? ?1\b/],
        // Only the street where city or postal code have their own field.
        ['street-address', /anschrift|\bfull address\b|^((your|billing|shipping|delivery|home|postal) ?)?address$/]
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

      // Inside a web component, the form and a password beside the field are out
      // of sight, so there is no telling a login from a contact form.
      function inComponent(field) {
        return field.getRootNode() !== document;
      }

      // The fields of the same form, or all that are in no form.
      function together(field) {
        if (field.form) return Array.prototype.slice.call(field.form.elements, 0, 200);
        return Array.prototype.filter.call(document.querySelectorAll('input'), function (other) {
          return !other.form;
        }).slice(0, 200);
      }

      function label(target) {
        if (!target || !target.matches || !target.matches('input') || inComponent(target)) return;
        var form = target.form, fields = together(target);
        if (fields.some(function (field) { return field.type === 'password'; })) return;
        if (form && LOGIN.test(['action', 'name', 'id'].map(function (key) {
          return words(form.getAttribute(key));
        }).join(' '))) return;
        fields.forEach(function (field) {
          if (!field.matches('input') || field.hasAttribute('autocomplete')) return;
          if (!/^(text|email|tel)$/.test(field.type)) return;
          var described = describe(field).replace(WITH_CODE, '');
          if (LOGIN.test(described) || OTHER.test(described)) return;
          var found = hint(field);
          if (found) field.setAttribute('autocomplete', found);
        });
        streetOnly(fields);
      }

      function kindOf(field) {
        return (field.getAttribute('autocomplete') || '').trim().toLowerCase().split(/\s+/).pop();
      }

      // iOS fills "street-address" with city and postal code included. In one
      // line next to fields of their own, they would be in the form twice.
      function streetOnly(fields) {
        var kinds = fields.map(kindOf);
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
        watch(target.getRootNode());
        // A tap on a field's label focuses the field.
        var owner = target.closest('label');
        label(owner && owner.control ? owner.control : target);
      }

      var CONTACT = /^(name|(given|additional|family)-name|email|tel(-[a-z-]+)?|street-address|address-(line|level)\d|postal-code|country(-name)?|organization|bday(-[a-z]+)?)$/;
      function isContact(field) {
        return field.type !== 'password' && CONTACT.test(kindOf(field));
      }
      function isField(node) {
        return !!node && !!node.matches && (node.matches('input, textarea') || node.isContentEditable);
      }
      function isFocused(field) {
        return field.getRootNode().activeElement === field;
      }

      var refreshed = null, over = 0;
      function finish() {
        clearTimeout(over);
        refreshed = null;
      }
      ['blur', 'focus', 'focusin', 'focusout'].forEach(function (type) {
        window.addEventListener(type, function (event) {
          // The page's own focus has not moved: only the app's has.
          if (refreshed && isFocused(refreshed)
              && (event.composedPath()[0] === refreshed || event.target === window)) {
            event.stopImmediatePropagation();
            if (type === 'focusin') finish();
          }
        }, true);
      });

      var last = null, left = 0, waiting = null, soon = 0;
      function wait(delay) {
        clearTimeout(soon);
        soon = setTimeout(function () {
          var field = waiting;
          waiting = null;
          if (!isFocused(field)) return;
          finish();
          refreshed = field;
          over = setTimeout(finish, 500);
          window.webkit.messageHandlers.zenFormFieldMoved.postMessage(null);
        }, delay);
      }
      function moved(event) {
        var field = event.composedPath()[0];
        if (!isField(field) || field === last && waiting) return;
        // Between web components the event names only those, and a page that
        // leaves one field before it enters the next names nothing.
        var from = isField(event.relatedTarget) ? event.relatedTarget
          : event.relatedTarget || Date.now() - left < 300 ? last : null;
        last = field;
        waiting = null;
        clearTimeout(soon);
        if (!isField(from) || field === from || field.type === 'password' || from.type === 'password') return;
        if (!isContact(field) && !isContact(from)) return;
        // Once iOS has taken over the new field, and only for the last of
        // several quick moves.
        waiting = field;
        wait(200);
      }
      function leaving(event) {
        if (isField(event.composedPath()[0])) left = Date.now();
      }
      // Someone who types already is not interrupted, only in the next pause.
      window.addEventListener('beforeinput', function () { if (waiting) wait(400); }, true);

      // Moves within a web component are not heard outside of it.
      var watched = new WeakSet();
      function watch(root) {
        if (!(root instanceof ShadowRoot) || watched.has(root)) return;
        watched.add(root);
        root.addEventListener('focusout', leaving, true);
        root.addEventListener('focusin', touched, true);
        root.addEventListener('focusin', moved, true);
      }

      window.addEventListener('pointerdown', touched, true);
      window.addEventListener('focusout', leaving, true);
      window.addEventListener('focusin', touched, true);
      window.addEventListener('focusin', moved, true);
    })();
    """#

    /// Weak to the web view, which owns this handler through its configuration.
    final class Handler: NSObject, WKScriptMessageHandler {
        weak var webView: MiniBrowserWebView?

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            webView?.refreshSuggestionsForHardwareKeyboard()
        }
    }
}
