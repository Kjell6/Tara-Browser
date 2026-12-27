# Extensions on Android

Experimental. The reader adds unchanged extensions from Firefox Add-ons
(addons.mozilla.org, "the store") or loads them from a file; Gecko installs, checks, updates and runs them.
The app only answers the engine's questions, gives extensions tabs, and shows what
there is. Code: `engine/Extensions.kt`, `ExtensionAccess.kt`,
`ui/sheets/ExtensionOverlays.kt`, `SettingsExtensions.kt`. The reader's own scripts
run without an extension, see "Userscripts".

On iOS the same feature rests on WebKit and the Chrome Web Store (PR #261).
Neither store nor code can be shared: WebKit does not run Firefox's signed files,
and Gecko does not install Chrome's.

## Rules

- **From the store: signed by Mozilla.** The engine takes only such files from there,
  as an update too. Of all websites only the store can add one (`ExtensionStore.isFrom`).
- **From a file: whatever the reader chooses**, signed or not, for good. See below.
- **Asked first.** Adding, more access in an update, and access asked for later each
  need a yes. No screen to ask on, or a sheet swiped away, is a no.
- **Updates never widen access on their own.** Once a day an extension that is on is
  looked up, unless it came from a file. One that wants more is refused and marked until the reader reviews it;
  the old version keeps running. The engine replaces a version only once the new one
  is complete, so an update that breaks off changes nothing. There is no switch for
  this; the small button beside "Installed" in Settings checks at once.
- **Never in private tabs**, see below. Private mode is never granted, and neither is
  the optional report about how an extension is used.
- **The engine's own part** (`engine@tara-browser`) is built in: it is left out of the
  list, so nothing here can turn it off or remove it.
- **Removing** takes the extension's storage and permissions (the engine) and its open
  pages, sleeping ones too (the app). Clearing website data leaves extensions alone.
  "Remove" on the store's page removes at once in Firefox; here it asks first.

## Private tabs

Extensions are kept out of a page by the engine's own private mode. A private tab
normally does without it: it only has a jar of its own, so it can keep its sign-in
through a restart. The engine does not know such a jar as private, and an extension
would run there.

So as soon as the first extension is added, private tabs (and the Mozilla sign-in
page) use private mode as well. The setting is written down before the engine may
install, all open private pages are built anew, and only when the last old one has
closed does the engine get its yes. If one does not close within five seconds,
nothing is added.

The price: private mode keeps everything in memory, for all private tabs together,
until the last of them has closed or gone to sleep. With extensions, private tabs
therefore lose their sign-ins sooner. The question says so. After the last extension
is removed, private tabs are back to normal with the next start of the app.
The note goes only when the engine has answered that there is no extension, and none
that was allowed is still on its way. A list that failed or was replaced by another
one says nothing: counting it as empty once let Dark Reader into private tabs after
a restart.

A private tab in front is never reported as the active one: extensions go on seeing
the normal tab that was used last. A tab an extension opens then stays in the background.

## What can be lost, and when

Normal tabs are never reloaded or closed by adding, updating, turning off or removing
an extension. Private tabs are, once:

| Moment | Normal tabs | Private tabs |
| --- | --- | --- |
| Question open, cancelled, swiped away | nothing | nothing |
| Download, signature or compatibility fails | nothing | nothing: this comes before the question |
| First extension, "Add and restart" | nothing | reload; sign-ins and uploads are lost, typed text may be |
| Every further extension, updates, removal | nothing | nothing |
| First start after the last one is removed | nothing | sign-ins, as they were only in memory |

- The question warns only when there are private tabs, and says so on its button.
- A page that cannot be rebuilt (the Mozilla sign-in) stops the installation before
  any private tab is touched. So does a store open in a private tab: the engine drops
  what a tab was installing when that tab goes.
- Left over: the engine can still fail after the yes, for example with a full disk.
  Private tabs have restarted by then.
- What private tabs had stored on the phone before that is deleted once the last
  extension is gone. Otherwise an old sign-in would be back after the next start.
- An update restarts the extension and may close its own pages. The daily one
  leaves out an extension whose page or popup is open, until the next day. One the reader starts does not.
- Extensions open tabs, some right after being added. As with any new tab, the page
  used longest ago goes to sleep beyond four; an upload there ends.
- A download from a private tab that is running at the first installation and has to ask
  the server again does so without the old sign-in, and can fail. Going on with the old
  one would show its requests to the extension.

## From a file

"Load from File" takes an `.xpi` or `.zip` file through the engine's normal installation:
same question, same rules for private tabs. The question names the source ("Local file")
and the version. The words are those of iOS.

- **No signature needed.** Without one the question says that nobody has checked the
  file. It is a notice, not a barrier. For a signed one it says that Mozilla may not have
  checked it: files outside its store are signed automatically.
- **It stays.** After a restart, a day, or a new version of the engine it still runs.
- **Nothing replaces it by itself.** It is left out of the daily look for updates, also
  when the store has a newer one. New versions come with "Reload from File", or when the
  reader adds the extension from the store.
- A file of an extension that is already there replaces it, older versions too, and
  keeps what it saved. The question is then "Reload …?" with both versions.
- "Reload from File" on a loaded extension's page takes that same extension only.
- `ExtensionFile` gives an unsigned file without an id one made from its name: the same
  name is the same extension. It also takes files packed inside one folder.
- Damaged, a theme, made for Chrome only: nothing is added, and a message says why. So is
  what Mozilla has blocked by its id.

### How the signature check stays on for the store

The engine's own switch (`xpinstall.signatures.required`) knows only all or nothing. It
stays on. `TaraEngine.allowOwnExtensions` makes two exceptions:

- while a chosen file is being installed, that one path needs no signature,
- an installed extension that came from a file (`sourceURI` is `file:`) counts as signed.
  The engine writes that down itself, so it lasts.

A store file or an update that lacks Mozilla's signature or was changed is still refused.
A new version of the engine looks at all extensions before `TaraEngine` is there and turns
these off; `restoreOwnExtensions` turns them on again right after. If the engine loses its
list of extensions (a damaged `extensions.json`) or finds a file in it changed, unsigned
ones have to be loaded again.

This rests on the engine's internals (`AddonInternal.isCorrectlySigned`,
`XPIDatabase.isUsableAddon`). If they change, unsigned files are refused again; the store's
protection does not depend on it. Check it with every new version of the engine.

## On means running

The engine writes its start-up list 1.5 seconds after a change. An app that ends before
came back with an extension that was "on" and did not run. Now

- `isOn` is what runs: the engine names an address for an extension's pages only once
  it has started it. One that should run and does not shows "Off" and "It didn’t
  start. Turn it on again."; when the engine has given up on the extensions' process,
  all that are on show "Stopped",
- `TaraEngine.keepExtensions` writes the list at once after every change, and puts back
  every entry that is missing there: turning one on again lasts, and the engine does
  not drop the others at the next start.

It relies on the engine's internals (`XPIStates`), as other parts of `TaraEngine` do:
check it with every new version of the engine.

## Next to the app's own blocker

`TaraEngine.onRequest` holds a request while the app decides. It suspends the
request itself, not the engine's `ChannelWrapper`: that one is shared with
extensions' `webRequest`, and whoever resumed it first would have let the request go
before the other's answer. What an extension loads is neither blocked nor cleaned of
tracking parameters by the app: not for its own pages, and not from its script inside a
website either. A website's own requests stay under the app's blocker.

## Userscripts

The app runs the reader's own scripts itself, without an extension: Settings ›
Extensions › Userscripts. Rules, limits and texts are those of iOS
(`Browser/Extensions/UserScripts.swift`). Code: `engine/UserScripts.kt`,
`ui/sheets/SettingsUserScripts.kt`, `assets/gecko/TaraUserScripts.sys.mjs`.

- Written, pasted or imported (UTF-8, up to 512 KB). Before it is saved, the reader
  sees on which websites it will run.
- **`@match`, `@include`, `@exclude`, `@run-at`** count. Without `@match` it is one exact
  domain. A header that asks for more (`@grant` other than `none`, `@require`,
  `@resource`, …) or has a rule nobody understands refuses the script. It never falls
  back to more websites.
- **Main page only, never in private tabs.** Private pages are not given any
  (`PageView.setUserScripts`). As no extension is involved, private tabs keep their
  sign-ins, unlike with extensions.
- **A world of its own.** `TaraPageChild` runs each script in a sandbox set up as the
  engine does it for an extension's user scripts: it has the document and the page's own
  rights, but not the page's variables. The page's Content Security Policy does not stop
  it. Another manager such as Violentmonkey has worlds of its own, so both can work on
  one page; two scripts that change the same element still meet there.
- The address is checked in the document itself, after redirects, and again right before
  the script runs. The engine's own pages (errors, the PDF viewer) never match.
- A change reaches a page with its next load. Saved in `userscripts.json`, outside of
  backups. A file that cannot be read is left alone, and nothing runs.
- The check for syntax errors only compiles the script (`Tara:CheckUserScript`).

Run the Gecko rule and lifecycle tests from the repository root with
`node --test android/app/src/test/js/UserScripts.test.mjs`. The Android unit tests
cover metadata, imports and storage in `UserScriptTests`.

For scripts that need `GM_` functions, updates or `@require`, an extension such as
Violentmonkey is the way.

## What does not work

- Gecko on Android has no context menus, no `windows`, no tab groups or pinning for
  extensions. The app offers no `downloads` or `browsingData`.
- A sleeping tab (all but the last four) does not exist for extensions until it wakes.
- Access an older extension (Manifest V2) requires can only be taken back by turning
  it off. Newer ones, and everything optional, have a switch for each site.
- A popup cannot open the phone's file picker; the options page, a normal tab, can.
- An update check the store does not answer looks like "Up to date" to the app; only
  being offline is told apart.
- Themes cannot be added; the store's button does nothing.
- The store's word "works on Android" is about Firefox. The app promises nothing.

## Open before a release

- **Mozilla.** The store's terms and policies say nothing about other browsers
  installing from it. Ask before a release.
- **Google Play.** The Device and Network Abuse policy forbids loading executable code
  but exempts JavaScript in "a webview or browser". Extensions are not mentioned.
- The store's data-collection consent and the app's Data safety form.
