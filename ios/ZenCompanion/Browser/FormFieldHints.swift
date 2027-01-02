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
      var OTHER = /search|\bsuch|coupon|voucher|gutschein|\bcard|karte|\biban\b|\bcv[cv]\b|\botp\b|verif|company|firma|firmenname|unternehmen|organi[sz]ation|captcha|\bsms\b|\b[2m]fa\b|einmal|(?<!(zip|post|postal) ?)code\b|vorwahl|durchwahl|prefix|extension|\bext\b|model|device|ger\u00e4t/;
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
        if (field.form) return Array.prototype.slice.call(field.form.elements);
        return Array.prototype.filter.call(document.querySelectorAll('input'), function (other) {
          return !other.form;
        });
      }

      // What was added here, to be taken back when a page turns the form into
      // a login later on.
      var added = new WeakMap();
      function isOurs(field) {
        return added.has(field) && added.get(field) === field.getAttribute('autocomplete');
      }
      function say(field, kind) {
        if (kind) {
          if (kind === field.getAttribute('autocomplete')) return;
          field.setAttribute('autocomplete', kind);
          added.set(field, kind);
        } else {
          field.removeAttribute('autocomplete');
          added.delete(field);
        }
      }
      function guess(field) {
        // A field without the attribute goes by its form's.
        if (field.form && /^\s*off\s*$/i.test(field.form.getAttribute('autocomplete') || '')) return null;
        if (!/^(text|email|tel)$/.test(field.type)) return null;
        var described = describe(field).replace(WITH_CODE, '');
        return LOGIN.test(described) || OTHER.test(described) ? null : hint(field);
      }

      function label(target) {
        if (!target || !target.matches || !target.matches('input') || inComponent(target)) return;
        var form = target.form, fields = together(target);
        var login = fields.some(function (field) { return field.type === 'password'; })
          || !!form && LOGIN.test(['action', 'name', 'id'].map(function (key) {
            return words(form.getAttribute(key));
          }).join(' '));
        fields = fields.slice(0, 200);
        // A city to choose from a list counts as well, but only inputs change.
        var kinds = fields.map(function (field) {
          if (!field.matches('input') || field.hasAttribute('autocomplete') && !isOurs(field)) return kindOf(field);
          return login ? null : guess(field);
        });
        var street = !login && streetOnly(kinds);
        fields.forEach(function (field, i) {
          if (!field.matches('input')) return;
          var ours = isOurs(field);
          var kind = street && kinds[i] === 'street-address' ? 'address-line1' : kinds[i];
          if (ours || !field.hasAttribute('autocomplete')) {
            if (kind || ours) say(field, kind);
          } else if (kind !== kinds[i]) {
            field.setAttribute('autocomplete',
              field.getAttribute('autocomplete').replace(/street-address\s*$/i, kind));
          }
        });
      }

      function kindOf(field) {
        return (field.getAttribute('autocomplete') || '').trim().toLowerCase().split(/\s+/).pop();
      }

      // iOS fills "street-address" with city and postal code included. In one
      // line next to fields of their own, they would be in the form twice.
      function streetOnly(kinds) {
        return (kinds.indexOf('address-level2') >= 0 || kinds.indexOf('postal-code') >= 0)
          && kinds.indexOf('address-line1') < 0;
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
      // The events come late on a busy phone, so the time runs from the app's
      // answer, and again from each event.
      function expectMore(delay) {
        clearTimeout(over);
        over = setTimeout(finish, delay || 1000);
      }
      function tell(message) {
        return window.webkit.messageHandlers.zenFormFieldMoved.postMessage(message);
      }
      ['blur', 'focus', 'focusin', 'focusout'].forEach(function (type) {
        window.addEventListener(type, function (event) {
          // The page's own focus has not moved: only the app's has.
          if (refreshed && isFocused(refreshed)
              && (event.composedPath()[0] === refreshed || event.target === window)) {
            event.stopImmediatePropagation();
            if (type === 'focusin') finish(); else expectMore();
          }
        }, true);
      });

      var frame = String(Math.random());
      var last = null, left = 0, waiting = null, soon = 0;
      function wait(delay) {
        clearTimeout(soon);
        soon = setTimeout(function () {
          var field = waiting;
          waiting = null;
          if (!isFocused(field)) return;
          finish();
          refreshed = field;
          expectMore(5000);
          tell({}).then(function (looksAgain) {
            if (refreshed !== field) return;
            // Nothing happens to the focus then, so the page misses nothing.
            if (looksAgain) expectMore(); else finish();
          }, finish);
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
        if (field.type === 'password') return;
        if (!isField(from)) {
          // Frames do not hear of each other, but the app hears of them all.
          tell({ entered: frame }).then(function (fromContact) {
            if (!fromContact || last !== field || waiting) return;
            waiting = field;
            wait(200);
          }, function () {});
          return;
        }
        if (field === from || from.type === 'password') return;
        if (!isContact(field) && !isContact(from)) return;
        // Once iOS has taken over the new field, and only for the last of
        // several quick moves.
        waiting = field;
        wait(200);
      }
      function leaving(event) {
        if (isField(event.composedPath()[0])) left = Date.now();
      }
      // The focus went to another frame, or out of the page.
      window.addEventListener('blur', function (event) {
        if (event.target !== window) return;
        waiting = null;
        clearTimeout(soon);
        if (last && isContact(last) && (isFocused(last) || Date.now() - left < 300)) tell({ left: frame });
      }, true);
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
    final class Handler: NSObject, WKScriptMessageHandlerWithReply {
        weak var webView: MiniBrowserWebView?
        /// The frame whose contact field lost the focus last, and when.
        private var left: (frame: String, at: ContinuousClock.Instant)?

        /// `left`: a frame lost the focus while it was in a contact field.
        /// `entered`: a field got it; answers whether from such a frame.
        /// Neither: answers whether the input was given away and taken back.
        func userContentController(
            _ userContentController: WKUserContentController,
            didReceive message: WKScriptMessage,
            replyHandler: @escaping (Any?, String?) -> Void
        ) {
            let body = message.body as? [String: String] ?? [:]
            if let frame = body["left"] {
                left = (frame, .now)
                replyHandler(true, nil)
            } else if let frame = body["entered"] {
                let fromContact = left.map { $0.frame != frame && $0.at.duration(to: .now) < .seconds(1) } ?? false
                left = nil
                replyHandler(fromContact, nil)
            } else {
                replyHandler(webView?.refreshSuggestionsForHardwareKeyboard() ?? false, nil)
            }
        }
    }
}

/// WebKit can deliver a document scroll when only the visual viewport pans
/// for the keyboard. A page that hides its header on scroll can then collapse
/// a fixed dialog inside that header, even though the page is scroll-locked.
enum KeyboardViewportScroll {
    static func addScript(to controller: WKUserContentController) {
        controller.addUserScript(WKUserScript(
            source: script, injectionTime: .atDocumentStart, forMainFrameOnly: true,
            in: FormFieldHints.world
        ))
    }

    static let script = #"""
    (() => {
      const viewport = window.visualViewport;
      if (!viewport) return;
      let focus;
      const locked = () => ['hidden', 'clip'].includes(getComputedStyle(document.body).overflowY);
      const layoutY = () => window.scrollY - viewport.offsetTop;

      document.addEventListener('focusout', () => { focus = null; }, true);
      document.addEventListener('focusin', ({target}) => {
        focus = null;
        if (!(target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement)
            || target.readOnly || viewport.scale !== 1 || !locked()) return;
        for (let node = target.parentElement; node && node !== document.body; node = node.parentElement) {
          const style = getComputedStyle(node);
          if (style.position !== 'fixed' || !['auto', 'scroll'].includes(style.overflowY)) continue;
          focus = {target, y: layoutY(), x: window.scrollX, offset: viewport.offsetTop};
          break;
        }
      }, true);

      window.addEventListener('scroll', event => {
        if (!focus || event.target !== document) return;
        // scrollY rounds to CSS pixels while offsetTop retains fractions.
        // Leave genuine layout scrolling, zoom and nested scrolling alone.
        if (viewport.scale !== 1 || window.scrollX !== focus.x ||
            Math.abs(layoutY() - focus.y) > 1 || document.activeElement !== focus.target ||
            !locked()) {
          focus = null;
          return;
        }
        if (viewport.offsetTop === focus.offset || viewport.height >= window.innerHeight) return;
        focus.offset = viewport.offsetTop;
        event.stopImmediatePropagation();
      }, true);
    })();
    """#
}
