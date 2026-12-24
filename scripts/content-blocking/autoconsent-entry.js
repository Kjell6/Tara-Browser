// Entry point for the cookie banner script both apps inject into web pages.
// Built by build-autoconsent.sh into one file per platform. Runs in the page's
// own world, so autoconsent's eval rules work without a background script.
//
// The apps wrap the bundle in a function that declares `taraCookieMode`
// ('decline' or 'accept'), which this file reads as a free variable, and
// `taraClick`, which the build passes to every DOM click made here.
import AutoConsent, { filterCompactRules } from '@duckduckgo/autoconsent';
import compactRules from '@duckduckgo/autoconsent/rules/compact-rules.json';

if (!window.__taraAutoconsent) {
    Object.defineProperty(window, '__taraAutoconsent', { value: true });
    // eslint-disable-next-line no-undef
    const accept = typeof taraCookieMode !== 'undefined' && taraCookieMode === 'accept';
    const consent = new AutoConsent(async () => {}, null, null);
    consent.initialize(
        {
            enabled: true,
            autoAction: accept ? 'optIn' : 'optOut',
            isMainWorld: true,
            // The heuristic detector can only decline; accepting an unknown
            // banner is left to bannerFallback. 'tier1' declines, or closes a
            // notice that asks for nothing ("OK"); 'tier2' would also accept
            // a notice whose only button is "Accept", which Decline never does.
            enableHeuristicDetection: !accept,
            heuristicMode: accept ? 'off' : 'tier1',
            enableHeuristicHitTest: true,
            detectMultipleCmps: true,
            // It only hides the notice, which then returns on every page; the
            // Sourcepoint frame rule and the fallback answer it instead.
            disabledCmps: ['sourcepoint-top'],
            logs: { lifecycle: false, rulesteps: false, detectionsteps: false, evals: false, errors: false, messages: false, waits: false },
        },
        {
            autoconsent: [],
            compact: filterCompactRules(compactRules, {
                url: window.location.href,
                mainFrame: window.top === window,
            }),
        },
    );
    bannerFallback(consent, accept);
}

// A banner autoconsent left on screen, answered by its own buttons.
// Accepting: any consent notice gets its accept button.
// Declining: a notice with a free decline button gets that one. A notice
// without one, such as "accept, or pay for a subscription", stays on screen
// for the reader.
function bannerFallback(consent, accept) {
    const CONSENT = /(cookie|tracking|einwillig|zustimm|datenschutz|consent|privacy|personenbezogen|partner)/i;
    // Whole labels only: "Ablehnen & abonnieren" costs money, and "für Utiq
    // jetzt ablehnen" turns down a single vendor; neither is "Reject all".
    const NO = /^((alle|optionale|nicht notwendige|zusätzliche|weitere)? ?(cookies )?ablehnen|alles ablehnen|einwilligung ablehnen|nur (technisch )?(notwendige|erforderliche|essenzielle|essentielle)( cookies)?( (akzeptieren|zulassen|verwenden|erlauben|speichern))?|(alle )?(reject|decline|refuse|deny)( all)?( cookies)?|(use |accept )?(only )?(strictly )?necessary( cookies)?( only)?)\W*$/i;
    const YES = /^(alle[sn]?( cookies| zwecken)? (akzeptieren|zustimmen|zulassen|erlauben)|(akzeptieren|zustimmen|einwilligen|annehmen|alle annehmen|einverstanden|ich bin einverstanden|ich stimme zu|zulassen|geht klar|accept( all)?|agree|i agree|allow all)(\s*(und|&|and)\s*(weiter|schließen|continue|close))?|alle akzeptieren|accept all( cookies)?|accept (&|and) continue|ok(ay)?,? (verstanden|einverstanden))\W*$/i;
    const CLICKABLE = 'button,[role=button],a,input[type=button],input[type=submit]';
    // A frame counts as a whole notice only when it is served by a consent
    // manager (cmp.heise.de, consent.t-online.de, sp-spiegel-de.spiegel.de).
    const consentFrame = window.top !== window &&
        /(^|[.-])(cmp\d*|cmp-cdn|cp|consent|sp|sourcepoint|privacy|cookies?|gdpr)[.-]/i.test(location.hostname);

    // Shown and clickable: a disabled button ignores the click.
    const shown = (e) => {
        const r = e.getBoundingClientRect();
        const s = getComputedStyle(e);
        return r.width > 30 && r.height > 12 && !e.disabled && e.getAttribute('aria-disabled') !== 'true' &&
            s.visibility !== 'hidden' && s.opacity !== '0';
    };
    const clickables = (root, out) => {
        for (const e of root.querySelectorAll('*')) {
            if (e.matches(CLICKABLE)) out.push(e);
            if (e.shadowRoot) clickables(e.shadowRoot, out);
        }
        return out;
    };
    const parent = (e) => e.parentElement || (e.getRootNode && e.getRootNode().host) || null;
    const label = (e) => (e.innerText || e.value || e.textContent || '').replace(/\s+/g, ' ').trim();
    // The notice around a button: the nearest fixed box or dialog, or in a
    // consent frame its whole document.
    const noticeOf = (b) => {
        for (let p = parent(b); p && p !== document.body && p !== document.documentElement; p = parent(p)) {
            if (getComputedStyle(p).position === 'fixed' || p.matches('dialog,[role=dialog],[role=alertdialog],[aria-modal=true]')) return p;
        }
        return consentFrame ? document.body : null;
    };
    // textContent: some consent frames keep their text out of innerText.
    const textOf = (box) => (box.textContent || '') + ' ' + (box.shadowRoot ? box.shadowRoot.textContent : '');
    // The first shown button whose whole label matches, in a consent notice.
    const find = (pattern) => {
        for (const b of clickables(document, [])) {
            const t = label(b);
            if (!t || t.length > 40 || !pattern.test(t) || !shown(b)) continue;
            const box = noticeOf(b);
            if (!box) continue;
            if (CONSENT.test(textOf(box))) return b;
        }
        return null;
    };

    let tries = 0;
    const tick = () => {
        if (++tries > 30 || !document.body) return;
        // Leave autoconsent to finish what it is doing. When declining, give
        // it the first five seconds too, since some notices hide their free
        // decline one layer down, where only a known rule finds it. "done"
        // does not end the search: some rules report it with the notice
        // still on screen.
        const state = (consent.state && consent.state.lifecycle) || '';
        const busy = /^(running|openPopupDetected)/.test(state);
        const settled = /^(nothingDetected|done|opt(Out|In)(Succeeded|Failed))$/.test(state);
        if (!busy && (accept || settled || tries > 10)) {
            const button = find(accept ? YES : NO);
            if (button) {
                button.click();
                return;
            }
        }
        setTimeout(tick, 500);
    };
    const start = () => setTimeout(tick, 1500);
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
    else start();
}
