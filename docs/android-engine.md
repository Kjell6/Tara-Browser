# The browser engine on Android

Pages on Android run in GeckoView, the engine of Firefox for Android, which the
app brings along. iOS uses the system's WKWebView.

| Part | Where |
|---|---|
| Runtime, settings, cookies, website data | `engine/Engine.kt` |
| A page and its view | `engine/PageView.kt`, `engine/PageClient.kt` |
| Dialogs, pickers, site permissions | `engine/PagePrompts.kt`, `engine/PagePermissions.kt` |
| Websites' notifications | `engine/SiteNotifications.kt` |
| Back and forward lists of the old WebView | `engine/WebViewHistory.kt` |
| Page translation | `ui/browser/translation/GeckoPageTranslation.kt` and `PAGE_TRANSLATION` in `TaraEngine.sys.mjs` |
| Files a page is given | `engine/ChosenFiles.kt` |
| One-time move of cookies from the old WebView | `engine/WebViewCookies.kt` |
| Doors into GeckoView's package-private parts | `org/mozilla/geckoview/SessionDispatcher.kt` |
| The app's part inside the engine | `assets/gecko/` |

`assets/gecko` is a built-in extension whose privileged API loads
`TaraEngine.sys.mjs` (requests, popups, cookies, a page's scripts) and the
`TaraPage` actor (runs those scripts in the page and carries their messages; the
reader's own ones with `TaraUserScripts.sys.mjs`).

## Where the engine needs help

These parts exist because GeckoView does something else than one would expect:

- `PageView.SurfaceNews`: GeckoView's texture view reports a new surface on every
  frame. Passed on, each report reconnects the page and blocks the main thread.
- `PageView.setRunning`: `setActive(false)` also flushes the engine's memory, so a
  page behind the tab switcher only stops running.
- `PageView.onceDrawn`: a page is "loaded" before its first paint; tab pictures
  wait for the paint.
- `ChosenFiles`: the engine opens plain files only. Documents of other apps are
  copied to the cache and deleted at the next start.
- `TaraSuggestions.sys.mjs`: a field's `<datalist>` would only go to Android's
  autofill, so the app shows the list itself.
- `TaraPageChild.offerForm`: the engine tells Android's autofill only about forms
  with a password, so the app names every other form itself, by the engine's own
  `GeckoViewAutoFill` actor. After an engine upgrade, check an address form.
- `autofillForEveryTab`: the engine has one autofill session for all tabs, and the
  last tab that named a form silences the others. After an engine upgrade, check a
  sign-in with a second tab open, and in a split.
- `MiniBrowserPageView.takes`: a page's start is reported before the app is asked
  about it; the protection against unwanted redirects must not count it as under way.
- `Tara:Settled`: the engine's messages reach the app only on its main thread, which
  is busy for a moment while a tab comes on screen. An address the app itself loads
  is decided before, so its request leaves without waiting for an answer.
- `PageActivities`: the system windows of passkeys and security keys open over
  whichever of the app's screens is in front.
- `Engine.forgetOldScripts`: the engine keeps compiled scripts over an update.
- `PageTranslator.originalOnItsWay`: the engine undoes a translation by loading the
  page again. That load must not be translated once more.
- `staysPlain`: HTTPS-only mode has no list of exceptions an app could fill, so
  addresses on the reader's own network and hosts they chose are marked per request.
- `clearSince`: the engine clears by site or by kind, not by time. Cookies know
  when they were first set; other storage goes only for sites that were new.
  `rememberSites` keeps the age of a site the history no longer knows.
  A `Clearing` stays written down until it is done: ended right after the tap,
  the app does it at its next start.
- `shareCookies`: another site inside a page has cookies of its own there while
  "Block trackers" is on. A site where the reader turned it off gets the engine's
  own exception, once per cookie jar and only in memory: a private page's jar must
  leave nothing on disk. Clearing all website data removes it, so it is sent again.
- Website notifications arrive only while the app runs and the page is loaded: web
  push would need a push service of the app's own, and there is none.

## Raising the version

The version is pinned in `android/app/build.gradle.kts`. The engine gets its
security fixes only through a new version of the app, so raise it with every
release and at least once a month. Gecko's internals can change with it: after
raising it, check on a device, in a release build,

1. a cold start with a page open: ad blocking and the page scripts work at once,
2. links into a new tab, a sign-in popup, a blocked popup,
3. a private tab: signed out of what the normal tabs are signed in to,
4. a download, the upload of a PDF, a site's camera and location prompt,
5. page zoom, desktop site, reader, find in page, printing, and a translated
   Wikipedia article: its links must sit inside whole sentences,
6. a field's suggestions, a capital letter at the start of a text field,
7. a video in full screen, in a small window and in the background,
8. turning the phone while a page scrolls,
9. HTTPS-only mode: `http://neverssl.com` asks, a local address does not,
10. a website's notification, and the tap on it,
11. the bin in the History, "Today": a cookie from before the period stays,
    also one the site has set again since,
12. a sign-in with Google or Apple on another site; if one fails, it must work
    with "Block ads and trackers" off for that site,
13. an extension from the store: added, its popup, off and on, not in a private tab, removed;
    one from a file, and one added just before the app is ended: "On" only if it runs
    (see [android-extensions.md](android-extensions.md)),
14. `adb logcat -s GeckoConsole` shows no error from `Tara*.sys.mjs`.
