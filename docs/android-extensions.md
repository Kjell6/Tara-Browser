# Extensions on Android

Experimental. The reader adds unchanged extensions from Firefox Add-ons
(addons.mozilla.org, "the store"); Gecko installs, checks, updates and runs them.
The app only answers the engine's questions, gives extensions tabs, and shows what
there is. Code: `engine/Extensions.kt`, `ExtensionAccess.kt`,
`ui/sheets/ExtensionOverlays.kt`, `SettingsExtensions.kt`.

On iOS the same feature rests on WebKit and the Chrome Web Store (PR #261).
Neither store nor code can be shared: WebKit does not run Firefox's signed files,
and Gecko does not install Chrome's.

## Rules

- **One source.** The engine takes only files signed by Mozilla, and the app only
  those that come from the store itself (`ExtensionStore.isFrom`). No file import.
- **Asked first.** Adding, more access in an update, and access asked for later each
  need a yes. No screen to ask on, or a sheet swiped away, is a no.
- **Updates never widen access on their own.** Once a day an extension that is on is
  looked up. One that wants more is refused and marked until the reader reviews it;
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
- An update restarts the extension and may close its own pages. The daily one waits
  while such a page or its popup is open. One the reader starts does not.
- Extensions open tabs, some right after being added. As with any new tab, the page
  used longest ago goes to sleep beyond four; an upload there ends.
- A download from a private tab that is running at the first installation and has to ask
  the server again does so without the old sign-in, and can fail. Going on with the old
  one would show its requests to the extension.

## Next to the app's own blocker

`TaraEngine.onRequest` holds a request while the app decides. It suspends the
request itself, not the engine's `ChannelWrapper`: that one is shared with
extensions' `webRequest`, and whoever resumed it first would have let the request go
before the other's answer. What an extension loads is neither blocked nor cleaned of
tracking parameters by the app: not for its own pages, and not from its script inside a
website either. A website's own requests stay under the app's blocker.

## Userscripts

Violentmonkey from the same store runs them: writing, pasting, importing, `@match`,
`@exclude`, `@grant`, updates. Settings leads there and, once it is added, to its
list of scripts. A runner of the app's own would repeat that with less.

## What does not work

- Gecko on Android has no context menus, no `windows`, no tab groups or pinning for
  extensions. The app offers no `downloads` or `browsingData`.
- A sleeping tab (all but the last four) does not exist for extensions until it wakes.
- Access an older extension (Manifest V2) requires can only be taken back by turning
  it off. Newer ones, and everything optional, have a switch for each site.
- A popup cannot open the phone's file picker; the options page, a normal tab, can.
- An update check the store does not answer looks like "Up to date" to the app; only
  being offline is told apart.
- The engine writes its start-up list about 1.5 seconds after an extension is added. If
  the app is killed before that, the extension is listed as on but does not run, and off
  and on again helps only until the next start. It may vanish later; adding it again works.
- Themes cannot be added; the store's button does nothing.
- The store's word "works on Android" is about Firefox. The app promises nothing.

## Open before a release

- **Mozilla.** The store's terms and policies say nothing about other browsers
  installing from it. Ask before a release.
- **Google Play.** The Device and Network Abuse policy forbids loading executable code
  but exempts JavaScript in "a webview or browser". Extensions are not mentioned.
- The store's data-collection consent and the app's Data safety form.
