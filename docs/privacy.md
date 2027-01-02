# Tara Browser — Privacy Policy

**Controller:** Kjell Behrends, Dorfstraße 7, 23701 Eutin, Germany  
**Contact:** [Support@Kjell.cc](mailto:Support@Kjell.cc)  
**Last updated:** 26 December 2026

Tara Browser ("the app") is an independent mobile app. It lets you view the spaces and tabs that the browser on your computer syncs, and send links into them: Zen Browser through your own Mozilla account, or Ardia through your own sync folder. Only one of the two is connected at a time. This policy explains which data the app processes, where it goes, and what rights you have.

---

## 1. Summary

- Tara Browser has **no servers of its own**. The developer operates no backend, receives no analytics, and collects nothing for himself.
- Your Mozilla sign-in happens **directly on Mozilla's website** inside the app. Credentials go to Mozilla only.
- Sync content is **encrypted on your device** before it ever leaves it; Mozilla's servers store only ciphertext.
- If you connect Ardia instead, there is **no account and no server**: the app reads and writes encrypted files in a folder you choose (see section 4.1).
- To display favicon previews, the app asks **the website of the synced tab** for its own icon, sending the address without its query string. Only when a site offers no reachable icon does the bare domain go to Google's public favicon service (see section 5.2).
- While you type in the mini-browser address field, that text is sent to the **suggestion service of the search engine you chose** (DuckDuckGo, Google, Ecosia, Brave, or Bing). An engine you added yourself has no suggestion service, so nothing is sent until you submit. Tara Browser does not run a suggestion server.
- **Page translation runs on your device.** iPhone uses Apple's Translation, Android uses the translation of Mozilla Firefox, which is part of the browser engine. Only the language packs are downloaded from Apple or Mozilla; the page's text stays on the phone (see section 5.7).
- The mini-browser's ad and tracker lists are **checked once a day** with the **EasyList project** and the other list projects named in section 5.4. The check names the copy the app already holds, so a new copy is downloaded only when the list changed; on first use it asks for the full list. The browser engine (the system web view on iPhone, Mozilla’s Gecko inside the app on Android) checks pages against a list of unsafe sites (see sections 5.4 and 5.5).
- **Optional iOS extensions and userscripts** can read, change and send data from pages you allow. Downloads and update checks send extension identifiers to the selected store (Google or Mozilla). See section 5.9.
- **Extensions and userscripts you add on Android** come from Mozilla’s store, from a file you choose or from you. They can read, change and send data from the pages you allow them. See section 5.10.
- All remaining data stays **on your device**: Keychain / Android Keystore and local app storage.
- Signing out removes the account's local data — the stored credentials, the cached preview data, the cached website icons, the cached Zen bookmark tree, and the Send Tab keys with the tabs received — and clears the Mozilla sign-in page's own web session. It also asks Mozilla's server to end the session; if the phone is offline, that request fails and the local sign-out still completes. The mini-browser's open pages, history, website data and site permissions belong to the device, not to the account, and stay until you remove them or delete the app.

---

## 2. Data the developer does not collect

The app contains:

- **No analytics or tracking SDKs**
- **No advertising frameworks**
- **No crash-reporting services**
- **No social plug-ins**
- **No developer-operated endpoints** of any kind

Nothing about you is transmitted to, stored by, or visible to the developer. Data that leaves the device goes only to the recipients named in sections 5 and 6: Mozilla (sync, and on Android the browser engine's security data, the translation models and the extensions you add); the websites whose tabs you sync, the websites you open in the mini-browser and the other hosts their pages load from; Google (Chrome Web Store downloads and update checks on iOS, its public favicon service, and on Android the list of unsafe sites and the payment when you leave a tip); Apple (the translation language packs on iPhone, and the payment when you leave a tip on iPhone); the EasyList project, Peter Lowe, AdGuard, GitHub (for HaGeZi's, uBlock Origin's and, when it is on, RU AdList's list) and, for regional lists that are on, eyeo (Adblock Plus) for the daily list downloads; and, while you type a search, the suggestion endpoint of the search engine you selected. When you enable extensions or userscripts, their code can also contact third parties as described in sections 5.9 (iOS) and 5.10 (Android).

The app also shows the store's own review prompt: StoreKit on iPhone and Google Play In-App Review on Android. The store shows it and decides when; nothing about it reaches the developer.

---

## 3. Data stored locally on your device

The mini-browser can be used without signing in to a Mozilla account; its pages, history, website data and site permissions are then stored on the device exactly as described here, and none of it is sent to Mozilla.

While you use the app, the following information is kept **only on your device**:

- **Mozilla account email and user ID** — iOS Keychain / Android EncryptedSharedPreferences (Keystore) — showing which account is connected
- **Mozilla session token and account key (`kB`)** — same secure storage — re-authenticating with Sync so you don't log in every time
- **Cached preview data** (space names, icons and themes, the folder structure, the titles of the pinned and normal tabs with their addresses and icons, custom tab names, and the essentials row) — local app storage (`spaces-cache.json`) — instant display while fresh data loads
- **Cached website icons** (the image and the address it was loaded from) — the app's local cache — showing a synced tab again without downloading its page. An icon is kept for 30 days and fetched again after that
- **Ardia recovery phrase** (as the key it stands for) — same secure storage — opening your Ardia sync folder
- **A copy of your Ardia sync** (spaces, tabs, bookmarks, the titles, addresses and last visits of synced history, device names) and the location of the folder — local app storage, excluded from device backups — showing and editing them without reading the whole folder again. Passwords, extensions and settings in the folder are not kept
- **Your own bookmarks** (folders and the title, address and date of each bookmark) — one file in local app storage, which the share extension also writes — saving a page to this app's bookmarks instead of to your Mozilla account
- **The Zen bookmark tree** (the folders, titles and addresses of the bookmarks in your Mozilla account) — local app storage (`bookmarks-sync-cache.json`) — showing and editing those bookmarks without waiting for the server. The file is cleared when you sign out
- **Preferences** — local preferences, the app group on iOS — remembering your choices: the search engine and the engines you added, the last selected space and the cache timestamp, the start page, tab layout and browser controls, page zoom, desktop site, link previews, dark mode and its schedule, the essentials row (its columns, source and the tiles you picked), the peek preview, ask before opening apps, HTTPS-only mode, save kind, the two bookmark switches, kept-page lifetime, translation target and automatic translation, whether you have left a tip and which app icon you chose (iOS, Android), and the onboarding, sync-setup hint and review-prompt flags
- **Pages open in the mini-browser** (each page's address, title, a small picture of it and its back and forward history) — the app's local storage, excluded from device backups — reopening them like tabs in a browser. They never enter your Mozilla Sync data. Pages stay until you close them or until they have gone unused for the period chosen in Settings › "Archive inactive tabs" (also shown at the top of the Archive) (30 days unless you change it); a tab marked "Keep tab open" stays until you close it. Signing out of your Mozilla account leaves them where they are. A non-private web page you close is listed in the Archive until you remove it there; entries older than 30 days drop off, and the list holds at most 100 closed pages. A private page you keep is written down the same way — address, title and picture — while its website data stays in the store of its own
- **Content blocking settings and lists** (the blocking switches for ads, trackers and cookie banners, how cookie banners are answered, whether the leftover ad boxes are hidden, the sites where you turned one off, and the downloaded ad and tracker lists) — local preferences and app storage — blocking in the mini-browser
- **Browsing history of the mini-browser** (the address and title of each page you open, how often you opened it, when you last did and when you first did, a score made from these visits, and whether you took the page out of the suggestions) — local app storage, excluded from device backups — finding a page again and suggesting it while you type. It never enters your Mozilla Sync data and never leaves your device. You can delete entries from the history one by one, or by period with Clear Browsing Data, and signing out of your Mozilla account does not touch it
- **Data you bring over from another browser** (iOS 26.4 and later, only when you start it: bookmarks, reading list and browsing history) — handed over by iOS on the device after you confirm it there — adding it to your own bookmarks and the browsing history named above, where the same storage and backup rules apply. The app sends none of it to your Mozilla account or to the developer
- **Website data from the mini-browser** (cookies, site storage and cache of the sites you visit) — the local storage of the browser engine (the system web view on iPhone, Mozilla’s Gecko inside the app on Android) — staying signed in to websites, also to sites that sign you in only until the browser closes (session cookies), when the system ends the app in the background, as Safari and Chrome do. On iPhone the system web view keeps such session cookies only in memory, so the app saves a copy of them in the iOS Keychain on this device (readable only after the first unlock, never synced to iCloud or moved to another device) and puts them back when the app starts again; on Android the app has its engine store them like any other cookie. Private pages never go into this saved copy: each keeps its website data in a store of its own, shared only with a popup it opens (such as a sign-in window). The store stays while a page using it is open, also across a restart of the app, and is deleted once the last of those pages is closed. The app also notes when each cookie and site was first seen, so that clearing a period can keep older sign-ins. You can remove the shared store, the saved copy included, under Archive › History › Clear Browsing Data; a private page's own store goes when the last page using it closes. Signing out of your Mozilla account leaves the rest alone, and your website logins with it
- **Site permissions** (which sites you allowed or blocked for camera, microphone and location, and which sites asked) — local app storage, excluded from device backups — not asking you again. They are removed with Archive › History › Clear Browsing Data › All time, and signing out of your Mozilla account leaves them in place
- **Certificate exceptions** (the site and the exact certificate you chose to go past, kept as a fingerprint) — local app storage, excluded from device backups — not warning you again on that site for that certificate. Archive › History › Clear Browsing Data › All time removes them too, and signing out of your Mozilla account leaves them in place
- **Downloads** (files you download in the mini-browser) — the folder you pick in the system's save screen. Until you pick one, a temporary copy waits in the app's local storage and is deleted once the file is saved or the save screen is cancelled — the saved file stays until you delete it, also after signing out. The finished ones are also listed (file name, the page and file address, size and result) in local app storage, excluded from device backups; the list holds at most 500 entries
- **Send Tab state** (this phone's private key and auth secret, its device ID, the last command it handled, and the tabs other devices sent you that you have not opened yet) — the iOS Keychain / Android encrypted preferences — sending and receiving tabs. A received tab stays in the inbox until it reaches the list, and signing out clears the inbox
- **Translation site rules** (the sites you set to always or never translate) — local preferences — not asking you again on that site. A private page's rules end with the page

Notes:

- On iOS the Keychain entries use Apple's *device-only* protection class: they are unavailable until first unlock and are **not included in device backups**. That covers the account, the saved session cookies and the Send Tab state.
- The cached preview file and the bookmark files live in the shared app-group container so the share extension can answer instantly. The preview file, the pages, the history, the download list and the site permissions and certificate exceptions are excluded from iOS device backups as well. The bookmark files are not marked that way, so an encrypted device backup can contain them.
- On Android the session secrets live in EncryptedSharedPreferences backed by the Android Keystore and are excluded from backups.

### Storage on your device (TDDDG §25)

The app stores information on your device only as far as a feature you use needs it: every entry above is what makes that feature work, and none of it is used to track you or to build a profile. This storage is therefore exempt from consent under section 25(2) no. 2 of the German Act on Data Protection in Telecommunications and Telemedia (TDDDG) — it is strictly necessary for a service you expressly requested. The app has no tracking, so it shows no consent banner.

### Camera, microphone and location

Tara Browser uses these only for websites you open in the mini-browser, and never by itself. When a site asks, the browser first shows its own question, which you can refuse. Only if you allow it does the system ask for the app's permission, the first time. What the camera, microphone or location provide goes to that website, under that website's own privacy policy. It does not go to the developer and is not stored by the app.

On iOS, saving an image from a website to your photo library asks for permission to add to Photos. Tara Browser can only add that image; it cannot read your library.

## 4. Signing in via Mozilla

Sign-in does not run through the developer. The app opens Mozilla's official accounts page (`accounts.firefox.com`) in an embedded browser view, and you enter your credentials directly there. The developer never sees your password.

Mozilla's page sets cookies and local browser storage inside the app so you don't have to re-enter everything during a session. That web session belongs to the sign-in page alone: when you sign out, the app clears it, so the next sign-in cannot reuse the previous Mozilla login, together with the stored credentials and the account's cached data (see section 7). Signing out also asks Mozilla's server to end the session (best effort: offline, only the local sign-out happens). The mini-browser's own cookies, site storage and website logins are not touched.

### 4.1 Connecting Ardia

Ardia's sync has no account. You choose the folder Ardia syncs through and enter your 24-word recovery phrase. The phrase stays on the phone in secure storage. The app reads the files in that folder, and writes your changes as new files, encrypted on the device (AES-256-GCM) with a key made from the phrase. It also adds a record with this phone's model name, so Ardia can list the phone and send tabs to it.

The app itself sends nothing over the network for this. How the folder reaches your other devices is up to the service you keep it in, for example Apple's iCloud Drive; that service sees only encrypted files.

---

## 5. Data transmitted to third parties

### 5.1 Mozilla (authentication & sync)

To do anything useful, the app must talk to the same infrastructure your Firefox-family browsers use:

- `accounts.firefox.com` / `api.accounts.firefox.com` / `oauth.accounts.firefox.com` — sign-in, tokens, certificates; includes your email at login time, and the sign-out request that asks Mozilla to end the session
- `token.services.mozilla.com` — obtaining access to your personal Sync storage node; session-derived tokens
- Mozilla Sync storage nodes — the collection records behind the features you use:
  - **read:** your spaces and tabs, the newest records of your synced history, the bookmark tree, the `prefs` record, `meta/global`, `info/collections` and the `crypto/keys` record
  - **written:** your spaces and tabs; bookmarks, when you add, rename or delete one; the account's `crypto/keys` record, created the first time it is missing
  - **device:** this phone is registered on the account as a Firefox device named "Tara Browser on <device model>" (Android: "Tara Browser on Android"; a phone set up with an earlier version may still show the old name "Z-Sync on …"), with its Send Tab keys. The app reads the account's device list, sends a link to one of those devices, and polls the account for links other devices sent here

Record payloads are encrypted. The only exceptions are the small `meta/global` and `info/collections` records, which Firefox Sync keeps in plain text.

Your sync content (tab URLs, titles, space structure) is **encrypted on your device** (AES-256 with HMAC-SHA256 authentication) using keys derived from your account key, which Mozilla's servers never receive. Mozilla stores and relays ciphertext it cannot read.

**Legal basis:** performance of a contract / necessity for the service you requested — Art. 6(1)(b) GDPR. You cannot use the sync and Send Tab features without this connection; the mini-browser works without it. Registering the phone as a device is part of Send Tab, and it happens because you signed in. If you prefer not to make these connections, sign out: the app then stops talking to Mozilla about your account.

Mozilla's own handling of your account data is governed by the [Mozilla Privacy Notice](https://www.mozilla.org/privacy/).

### 5.2 Website icons (favicon previews)

Tabs that have no built-in icon get their favicon from the website itself, or from the icon address the tab carries in Sync — which that site may have chosen to host elsewhere. The app does not use a search-engine favicon API as its normal path.

The synced tab address is enough. The tab is not opened in a browser inside the app, and no cookies are sent. The app requests that address with the query string, the fragment, and any username or password removed, reads the icon links in the start of the document, and also tries `/favicon.ico`. An icon declared as SVG is downloaded and drawn on the device. A few products only publish the real icon inside a signed-in page (Google Calendar, Google Docs, Sheets, Slides and Forms, and Shopify admin). For those, the app requests the public icon file that product publishes, and skips the logged-out page.

- **Transmitted:** that request, with a browser-style `User-Agent` and `Accept` header, to the website or to the host that serves its icon, and your device IP address as part of any web request. A private or self-hosted dashboard is contacted from your device. An address on `localhost` is not requested, because that is the desktop, not the phone.
- **Not transmitted:** the query string, account data, tab titles, or your identity.
- Some tabs already carry a direct icon URL from sync. Those images load from that address.
- The chosen icon address stays in the on-device cache, so the next launch does not download the page again.

**Last resort:** a few sites publish no icon the app can reach — they answer a signed-in redirect, a `403`, or no icon link at all (for example Google AI Studio). Only for those, and only after every request above has failed, the app asks Google's public favicon service (`google.com/s2/favicons`) for the domain's icon.

- **Transmitted to Google:** the bare domain and your IP address. Google's handling is governed by the [Google Privacy Policy](https://policies.google.com/privacy).
- **Not transmitted:** the tab address, its query string, account data, or your identity.
- This lookup never runs when an icon from the site itself loaded; if the site's own icon fails, the domain-only fallback still applies. It never runs for a private or local address (`localhost`, a LAN IP such as `192.168.x.x`, a `.local`/`.internal` name, or a single-name intranet host). Those stay on your network.
- Icons — including ones drawn from SVG — are cached, so a later launch re-downloads neither the page nor the icon.

**Legal basis:** legitimate interest — Art. 6(1)(f) GDPR. The interest is a usable interface in which entries are recognisable at a glance. Requests go first to a site whose tab you have saved in Sync — whether or not that tab is currently open — without an account identifier; the domain-only fallback runs only when that fails. The same lookup also runs for other places that show a site's icon, such as your bookmarks and the mini-browser history, including entries brought over from another browser, when no icon is cached or the cached one is older than 30 days. The developer receives none of these requests, so an objection is carried out on your device: remove the tab from Sync and the entry from the mini-browser history, or delete the app. There is no separate switch for them in the app.

### 5.3 Search suggestions

The mini-browser address field shows suggestions while you type, for a built-in search engine only. The text is sent **directly from the app** to that engine's public suggestion endpoint. There is no Tara Browser server in between.

- DuckDuckGo — `https://duckduckgo.com/ac/`
- Google — `https://suggestqueries.google.com/complete/search`
- Ecosia — `https://ac.ecosia.org/autocomplete`
- Brave — `https://search.brave.com/api/suggest`
- Bing — `https://www.bing.com/osjson.aspx`

- **Transmitted:** the text currently in the address field, an `Accept` header, the user agent the app sends, and your IP address as part of the HTTPS request.
- **Not transmitted:** your Mozilla account, sync data, or anything to the developer. The request does not include the cookies of the page you are viewing.
- **Not sent at all** when the field is empty, when the text is already a web address, or when the selected engine is one you added yourself. Those engines only have a search link, so a suggestion lookup does not exist for them.
- Submitting the field yourself still opens that engine's search page, as before. That page load goes to the engine, not to the developer.

**Legal basis:** performance of the feature you are using — Art. 6(1)(b) GDPR. The suggestions are requested while you type, before you submit anything, and the app has **no switch to turn them off**. Choosing an engine you added yourself, or typing an address instead of a search, sends nothing.

### 5.4 Ad and tracker lists (content blocking)

The mini-browser can block ads, trackers and cookie banners. The EasyList ad and tracker lists ship with the app. Once a day the app checks each list it uses with the server that publishes it; a list already downloaded is asked for conditionally, with the validators stored for it, and a new copy is downloaded only when the server sends one. These six lists are checked whenever ad or tracker blocking is on:

- `https://easylist.to/easylist/easylist.txt` (EasyList project)
- `https://easylist.to/easylist/easyprivacy.txt` (EasyList project)
- `https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&mimetype=plaintext` (Peter Lowe)
- `https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/light.txt` (HaGeZi, served by GitHub)
- `https://filters.adtidy.org/extension/chromium/filters/11.txt` (AdGuard Mobile Ads, AdGuard)
- `https://ublockorigin.github.io/uAssets/filters/filters.txt` (uBlock filters, served by GitHub)

The regional lists in Settings → Privacy & Blocking → Regional filters are on for the languages your phone prefers (for example the German list when German is among them) and off for the others, until you change a blocking setting; from then on your own choice counts. Each one is checked only while it is on, and no longer once you turn it off:

- `https://easylist.to/easylistgermany/easylistgermany.txt` (German, EasyList project)
- `https://easylist-downloads.adblockplus.org/liste_fr.txt` (French, eyeo)
- `https://easylist-downloads.adblockplus.org/easylistspanish.txt` (Spanish, eyeo)
- `https://easylist-downloads.adblockplus.org/easylistchina.txt` (Chinese, eyeo)
- `https://raw.githubusercontent.com/dimisa-RUAdList/RUAdListCDN/main/lists/ruadlist.ubo.min.txt` (Russian, RU AdList, served by GitHub)

Only EasyList and EasyPrivacy ship with the app; every other list is only ever fetched this way. A conditional request carries a validator — the ETag or modification date — only when the app already holds a downloaded copy of that list together with the validator for it. On first use, and whenever no stored validator covers the copy in place, the request is unconditional and the server returns the full list. A `304 Not Modified` transfers no list and leaves the downloaded copy in use; a `200` returns a full copy, which replaces the old one. The answer carries no page, account or usage information. Apart from your IP address, the only thing that can identify the request over time is the validator the app stored for that list, and it is sent only when a downloaded copy exists. [content-blocking-lists.md](content-blocking-lists.md) names the source and license of each list.

- **Transmitted:** one request per list — with the stored ETag or modification date when a downloaded copy and its validator exist, otherwise without either — and your IP address as part of the HTTPS request. Only a `200` answer carries a body, the full list.
- **Not transmitted:** the pages you visit, your Mozilla account, sync data, or anything to the developer. Which requests get blocked is decided on your device.
- A `304` answer transfers nothing: the app keeps the list it already downloaded and blocks with it.
- Cookie banners are answered on your device by DuckDuckGo's open-source autoconsent rules, which ship with the app. Nothing is sent to DuckDuckGo for this.
- The download is skipped while both ad and tracker blocking are off in Settings. Removing the app stops it.

**Legal basis:** legitimate interest — Art. 6(1)(f) GDPR. The interest is a mini-browser that keeps its blocking lists current without anyone tracking which pages you open. To object, turn both ad and tracker blocking off in Settings; the app then stops the daily download.

### 5.5 Websites you open, and unsafe-site checks

A page you open in the mini-browser is loaded from that website like in any browser: the site receives the request, your IP address and the cookies it set earlier, under its own privacy policy. The page also loads images, scripts and other parts from other hosts that the page itself chooses, and each of those hosts receives that request and your IP address. A link another app hands to Tara Browser is opened like any page you open yourself (but see section 5.6 for what happens before you open it), and Tara Browser passes nothing to the other app about what you do with it; a site that app operates still sees the visit, as it would from any other link. Nothing about any of this goes to the developer.

The browser engine that shows the page also checks addresses against a list of known phishing and malware sites. On Android this is Google Safe Browsing as built into Gecko, the engine of Mozilla Firefox, which the app brings along; it downloads the list from Google and Mozilla. On iOS it is the fraudulent website warning built into WebKit, which uses Safe Browsing data provided through Apple and depends on the "Fraudulent Website Warning" setting. These checks are run by the engine and are designed so the full address is normally not sent: it compares a short hash prefix of the address against the list. On Android the engine also fetches its own security data (such as revoked certificates) from Mozilla; that request says nothing about the pages you open. Tara Browser turns on neither usage statistics nor crash reports in the engine. See the [Google Privacy Policy](https://policies.google.com/privacy), the [Mozilla Privacy Policy](https://www.mozilla.org/privacy/) and [Apple's Safari and privacy notice](https://www.apple.com/legal/privacy/data/en/safari/).

**Legal basis:** performance of the feature you are using — Art. 6(1)(b) GDPR — for loading the page, and legitimate interest — Art. 6(1)(f) GDPR — in protecting you from known harmful sites for the check.

### 5.6 Links shared into Tara Browser

When another app hands a link to Tara Browser, the app fetches the start of that page before you save or open it. That is how the entry gets the title and the icon a browser would show.

- **Transmitted:** a request for the **full address, including its query string**, with a browser-style `User-Agent`, an `Accept` header, an `Accept-Language` header built from the phone's languages, and your IP address. The site's icon is fetched as described in section 5.2, with the same Google fallback on the same terms.
- **Not transmitted:** cookies (the request uses no cookie store), your Mozilla account, or anything to the developer. The app takes only an http(s) address from the share; a shared file itself is not copied.
- Nothing is passed back to the app the link came from.

**Legal basis:** performance of the feature you are using — Art. 6(1)(b) GDPR. The fetch is what makes the shared link show a title and an icon. If you would rather it did not happen, copy the address instead of sharing it, or open the page in the mini-browser and save it there.

### 5.7 Page translation

Pages are translated on your device. The text of a page is never sent to Apple, to Mozilla or to the developer.

- **iPhone:** Apple's Translation framework. If the language pair is not already on the phone, iOS shows its own download sheet and fetches the language pack from Apple. The app only learns whether the pair is available.
- **Android:** the translation of Mozilla Firefox, part of the Gecko engine the app brings along. The first time you translate a language, the app asks before it downloads the models for it from Mozilla (about 15 to 75 MB, depending on the languages). Recognizing a page's language and translating it both happen on the phone. While you use translation, the engine also fetches the list of available models from Mozilla.
- **What reaches those companies is the download itself:** your device and IP address, and the languages of the pack.
- **Not transmitted:** the page's text, its address, or your Mozilla account.

**Legal basis:** performance of the feature you are using — Art. 6(1)(b) GDPR. You asked for the translation, and the language pack is what makes it work. If you never translate a page, no translation model is downloaded.

### 5.8 Tips (iOS, Android)

On iOS 18 and later, and on Android, you can leave an optional one-time tip: on iPhone as often as you like, on Android each amount once. A tip unlocks no feature; as a thank-you, supporters can pick extra app icons. The payment runs entirely through Apple's In-App Purchase system on iPhone, under your Apple Account, and through Google Play's billing system on Android, under your Google account.

- **Transmitted:** Apple handles the payment and your purchase record on iPhone, under the [Apple Privacy Policy](https://www.apple.com/legal/privacy/); Google handles the payment and your purchase record on Android, under the [Google Privacy Policy](https://policies.google.com/privacy).
- **Not transmitted:** nothing about a tip goes to a server of the developer. The developer sees the store's sales reports and, on Google Play, the individual orders, which can be looked up by the buyer's Google account email address. The app never passes your Mozilla account to Apple or Google, so a tip carries no reference to it; only if you give the developer your email address, and use the same one for Google Play, could an Android tip be matched to you.
- That you have tipped is stored on your device, so the icons stay unlocked. On iPhone the app can find earlier tips in your Apple purchase history, for example on a new iPhone, and iOS keeps your chosen icon. On Android the app can find earlier tips on your Google account through Google Play, for example on a new phone or after reinstalling, and keeps your chosen icon by switching the app's launcher entry. A refunded tip does not lock the icons again on that device, but it is not restored on a new phone or after reinstalling.

**Legal basis:** performance of a contract — Art. 6(1)(b) GDPR.

### 5.9 Extensions and userscripts (iOS)

Tara Browser keeps your userscripts, installed extension packages and permission choices on this device. They do not sync through your Mozilla account. They remain after sign-out. You can turn them off or remove them in Settings. Reload open pages to clear scripts already running on them. Neither feature runs in private tabs.

- **Userscripts.** You can paste JavaScript or choose a local file. Tara Browser checks the syntax and shows which pages match before you save. It does not send the source to a script service or fetch script updates.
- **Extension stores.** On iOS 18.4 or later you can install extensions from the Chrome Web Store and Firefox Add-ons. Opening a store loads its website. A download or update check sends the extension identifier and your IP address to the relevant store operator (Google or Mozilla). Google also receives a browser compatibility version. Tara Browser checks enabled store extensions once a day while the app is in use. With no enabled extensions, it makes no update requests. Updates requesting more access wait for approval. You can also check manually.
- **Local extension files.** Load from File copies a ZIP, CRX3 or XPI package into Tara Browser after you approve its access. Tara Browser sends no package or identifier to an extension store for local installs and never checks them for updates. Use Reload from File to replace a local copy. Only open files you trust. A replacement can read data saved by the previous version.
- **Third-party code.** Depending on the access you grant, an extension or script can read and change page contents, including information you enter, and send data to services chosen by its author. Extensions may also request access to cookies, tabs or browsing activity. Review the permissions, source and author’s privacy terms before enabling them. Removing code cannot recall information it already sent.

### 5.10 Extensions and userscripts (Android)

Extensions are off until you add one. They are made by other people, not by the developer of Tara Browser, and come from Mozilla’s store, Firefox Add-ons, or from a file that you choose on your phone. Mozilla may not have checked what such a file does; Tara Browser tells you so before you add it.

- **Mozilla.** Opening the store loads Mozilla’s website. Adding an extension downloads it from there. While extensions are added, the browser engine asks Mozilla about new versions and their store entries. Such a request carries the extension’s identifier and version, the engine’s version and your IP address. It also fetches Mozilla’s list of blocked extensions, which it compares on your phone. By itself, Tara Browser looks for updates once a day at most, and only for extensions from the store that are turned on; when you tap “Check for updates”, it looks at once and for all of those; one that wants more access waits for your approval. Tara Browser does not look for updates of an extension you loaded from a file. If you load one that is not meant for this version of the engine, the engine asks once whether it fits after all: at Mozilla, or at an address the file names; your IP address then goes there.
- **The extensions themselves.** Depending on the access you allow, an extension can read and change the pages you open, including what you type there, and send data to services its maker chose. Before you add one, Tara Browser shows what it asks for and what data its maker says it collects. The maker’s own privacy terms apply. Removing an extension cannot call back what it already sent.
- **On this device.** Extensions, their settings and what you allowed them stay in the app’s storage, outside of device backups and of your Mozilla account. Removing an extension deletes what it saved.
- **Userscripts.** You can paste JavaScript or choose a local file. Tara Browser checks the syntax and shows which pages match before you save. It does not send the source to a script service or fetch script updates. The scripts stay in the app’s storage, outside of device backups and of your Mozilla account, also after sign-out, until you remove them. On matching pages a script can read and change the contents, including what you type there, and send data to others. Removing it cannot call back what it already sent; reload open pages to clear it there.
- **Private tabs.** Extensions and userscripts never run there. While extensions are added, private tabs forget their sign-ins once Tara Browser puts them to sleep.

- **Legal basis:** Art. 6(1)(b) GDPR — an extension or script is added, updated and run because you asked for it.

---

## 6. International data transfers

Chrome Web Store requests go to Google. Extensions and userscripts may send information to other countries depending on their authors and the services they use. See sections 5.9 and 5.10.

Mozilla Corporation is based in the United States. Mozilla states that it participates in the EU–U.S. Data Privacy Framework (EU adequacy decision) and offers Standard Contractual Clauses as described in the [Mozilla Privacy Notice](https://www.mozilla.org/privacy/). Mozilla acts as an independent controller of the account and sync data described above.

Favicon requests go from your device to the website of the synced tab, or to the host that website uses for its icon. A few product icons are loaded from fixed addresses: Google Calendar and Google Docs, Sheets, Slides and Forms from `calendar.google.com` and `ssl.gstatic.com` (Google LLC), and the Shopify admin from `cdn.shopify.com` (Shopify Inc.). When no icon can be reached from the site itself, a domain-only request goes to Google's public favicon service (Google LLC), as described in section 5.2. Google LLC and Shopify Inc. are US companies that state they participate in the EU–U.S. Data Privacy Framework. The requests do not include your account or the tab's query string.

Search suggestions go to whichever built-in engine you selected. Each provider is an independent controller of the text it receives:

- DuckDuckGo is based in the United States and states that it participates in the EU–U.S. Data Privacy Framework (EU adequacy decision).
- Ecosia GmbH is based in Germany.
- Google LLC and Microsoft Corporation (Bing) are US companies that state they participate in the EU–U.S. Data Privacy Framework.
- Brave Software, Inc. is based in the United States. A request to Brave happens only when you choose it as your engine, and rests on Art. 49(1)(b) GDPR — the transfer is necessary to carry out what you asked for.

Their notices:

- [DuckDuckGo Privacy Policy](https://duckduckgo.com/privacy)
- [Google Privacy Policy](https://policies.google.com/privacy)
- [Microsoft Privacy Statement](https://privacy.microsoft.com/privacystatement)
- [Brave Privacy Policy](https://brave.com/privacy/)
- [Ecosia Privacy Policy](https://www.ecosia.org/privacy)

Page translation downloads language packs: on iPhone from Apple Inc., on Android from Mozilla Corporation. Both are US companies that state they participate in the EU–U.S. Data Privacy Framework. The download carries the languages and the usual connection data; the page's text stays on the device (section 5.7).

The daily list download goes to `easylist.to` (the EasyList project), `pgl.yoyo.org` (Peter Lowe), `filters.adtidy.org` (AdGuard Software Ltd, Cyprus), and `raw.githubusercontent.com` and `ublockorigin.github.io` (GitHub, serving HaGeZi's list, uBlock Origin's list and, when it is on, RU AdList). Regional lists that are on also go to `easylist-downloads.adblockplus.org` (eyeo GmbH, Germany). Each receives only the request for its list file and your IP address. GitHub is run by Microsoft, a US company that states it participates in the EU–U.S. Data Privacy Framework.

---

## 7. Retention and deletion

- **Normal use:** the local data listed in section 3 persists on your device, each item for the time its entry names — the icon cache for 30 days, a received Send Tab entry until it reaches the list, the download list until it is cleared or grows past 500 entries. Server-side, Mozilla retains your sync data per its own retention rules.
- **Signing out:** the app deletes the stored credentials, the cached preview data, the cached website icons, the cached Zen bookmark tree, and the Send Tab keys and inbox, and clears the Mozilla sign-in page's own web session, so the next sign-in starts fresh. It also asks Mozilla's server to end the session; offline, that request fails and the local sign-out still completes. The mini-browser's open pages, history, website data (including the saved session cookies), site permissions and certificate exceptions stay on the device: remove them yourself with Clear Browsing Data in the Archive’s History, by deleting history entries, and by closing pages.
- **Disconnecting Ardia:** the app takes this phone off Ardia's device list (if the folder can be reached) and deletes the recovery phrase and its copy of the sync. The files in your folder stay: they belong to your sync.
- **Deleting the app:** on Android, everything above is removed automatically, except files you saved to a folder you picked: those stay until you delete them. On iPhone the app's files go with the app, but iOS can keep Keychain entries after an app is deleted, and the app does not clean them up at first launch. That covers the stored account and the Send Tab state: a fresh install can read them until you sign out, and signing out deletes them. A new sign-in writes new entries. The saved session cookies are different: their Keychain record is tied to the installation that wrote it, so a new installation ignores it and removes it instead of restoring it.
- **Server-side data:** your actual Mozilla sync data lives in your Mozilla account, outside this app's control; manage or delete it through Firefox or your Mozilla account settings.

---

## 8. Diagnostic logs

The app writes technical logs (connection errors, record counts) to the platform’s on-device logging system. These logs stay on your device, are not uploaded anywhere by the app, and can only leave the device if you voluntarily share them (e.g. via Console or a bug report you choose to file).

---

## 9. Your rights (GDPR)

If you are in the EU/EEA, you have the right to:

- Access (Art. 15), rectification (Art. 16), erasure (Art. 17), restriction of processing (Art. 18), data portability (Art. 20), and objection (Art. 21)
- Lodge a complaint with a supervisory authority — the Unabhängiges Landeszentrum für Datenschutz Schleswig-Holstein ([ULD](https://www.datenschutzzentrum.de)), Holstenstraße 98, 24103 Kiel, Germany

Because the developer holds **no data about you** (nothing ever reaches him), most requests concern data held by **Apple, Google, or Mozilla**, by **the search engine you selected**, or by a website whose icon the app loaded — please direct such requests to those companies. Anything genuinely local to the app you control yourself: use Clear Browsing Data in the Archive’s History, delete history entries, close pages, or delete the app.

**Objection (Art. 21):** the developer receives none of the data described here, so an objection is carried out on your own device, and how depends on the feature. To stop the daily list download, turn ad and tracker blocking off in Settings. To stop favicon lookups, remove the tab from your Sync account and the page from the mini-browser history, or delete the app. To stop search suggestions, choose an engine you added yourself or type addresses instead of searches. To stop translation model downloads, do not translate a page. The app has no further switch for these.

Questions or objections: Support@Kjell.cc

---

## 10. Children

Tara Browser is a general-audience utility and does not knowingly process data of children under 16. It has no user-generated content and no chat. It can send a link to your own Firefox devices, receive links from the system share sheet, and save bookmarks to your own Mozilla account; none of this is public or social.

---

## 11. Security measures

- Connections to Mozilla use TLS (HTTPS).
- A favicon request uses the scheme of the tab address. On iOS, unencrypted HTTP is allowed only on the local network, so a dashboard on your LAN can be reached; public sites still require HTTPS. On Android, unencrypted HTTP is allowed for websites and their icons, so a tab saved with an `http` address is requested that way; connections to Mozilla always require HTTPS.
- Sync payloads are end-to-end encrypted client-side before upload (section 5.1).
- Long-lived secrets are held in the iOS Keychain (*ThisDeviceOnly*) or Android Keystore-backed encrypted preferences.
- The iOS app ships a privacy manifest declaring no tracking (Apple `PrivacyInfo.xcprivacy`).
- Minimal attack surface: zero third-party analytics/ad SDKs compiled into the app.

---

## 12. Changes to this policy

This policy is written from the app's source code: every statement above describes a flow the code has. If the app's behaviour changes (e.g. new third-party services), this policy is updated and the version date above changes. No new data flow ships without an entry here. Material changes are reflected in the store release notes.
