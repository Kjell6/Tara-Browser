# The browser engine on Android

Pages on Android run in GeckoView, the engine of Firefox for Android, which the
app brings along. iOS uses the system's WKWebView.

| Part | Where |
|---|---|
| Runtime, settings, cookies, website data | `engine/Engine.kt` |
| A page and its view | `engine/PageView.kt`, `engine/PageClient.kt` |
| Dialogs, pickers, site permissions | `engine/PagePrompts.kt`, `engine/PagePermissions.kt` |
| One-time move of cookies from the old WebView | `engine/WebViewCookies.kt` |
| Doors into GeckoView's package-private parts | `org/mozilla/geckoview/SessionDispatcher.kt` |
| The app's part inside the engine | `assets/gecko/` |

`assets/gecko` is a built-in extension whose privileged API loads
`TaraEngine.sys.mjs` (requests, popups, cookies, a page's scripts) and the
`TaraPage` actor (runs those scripts in the page and carries their messages).

## Raising the version

The version is pinned in `android/app/build.gradle.kts`. The engine gets its
security fixes only through a new version of the app, so raise it with every
release and at least once a month. Gecko's internals can change with it: after
raising it, check on a device, in a release build,

1. a cold start with a page open: ad blocking and the page scripts work at once,
2. links into a new tab, a sign-in popup, a blocked popup,
3. a private tab: signed out of what the normal tabs are signed in to,
4. a download, a file upload, a site's camera prompt,
5. page zoom, desktop site, reader, translation, find in page,
6. `adb logcat -s GeckoConsole` shows no error from `Tara*.sys.mjs`.
