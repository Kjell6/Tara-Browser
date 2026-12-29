# The page menu

The browser's three-dots menu can be rearranged under Settings → Customize Controls.
The menu and its settings page are drawn from one layout, so there is no second
list to keep in step.

| | iOS | Android |
| --- | --- | --- |
| Entries, rules, storage, editor geometry | `Browser/PageMenuLayout.swift` | `data/PageMenuLayout.kt` |
| Names and icons | `Browser/PageMenuItemViews.swift` | `ui/screens/PageMenuItemLook.kt` |
| What an entry does, as a row and as a tile | `Browser/MiniBrowserChrome.swift` | `ui/screens/BrowserPageMenu.kt` |
| The settings page | `Settings/PageMenuSettingsPage.swift` | `ui/sheets/SettingsPageMenu.kt` |

Both layout files use the same stored names, rules and test cases. Change them
together.

## Adding a control

A new control is always there from the start, for everyone, also in a menu that
was rearranged. After that it can be moved or removed like any other. An extra
that most readers do not need, or that has a place elsewhere (Send to Device and
Print are in the iOS share sheet, Force Dark Mode in Settings, History behind
the archive, groups in the tab switcher), stands under Not Shown in the standard
layout instead: it is there for whoever wants it, and the plus puts it at the end
of the rows.

1. Add a case to `PageMenuItem` with a stored name that never changes again (on
   iOS also to `allCases`; the tests notice when it is missing there).
2. Put it into `PageMenuLayout.standard` (`STANDARD`). That one place decides
   where it appears.
3. Say where the minus sends it: a `siteCard` if it is about the page or site
   (it moves to Site Settings), none if it is about the tab, the app or saving
   (it is not shown). Set `needsRow` if its control needs a row's width.
4. The compiler names the rest: title, icon, when it is offered, what it does.
   Names are in title case ("Keep Tab Open").

A stored layout that does not know the control gets it at its place in the
standard layout: beside the neighbours it has there, in a card of its own if
they were moved away, and in the last card if its row of tiles is full. Nobody
has to migrate anything, and nothing the reader arranged moves. A control that
is removed from the app just disappears from stored layouts.

Moving a control in the standard layout reaches only readers who never changed
their menu, whose layout is not stored.

`PageMenuLayoutTests` on both platforms guards this: it rearranges the menu at
random hundreds of times, lets every entry play the newly added one, and checks
that it arrives once, in the right place, with nothing else moved. A new control
is covered as soon as it is in `PageMenuItem`. A menu as the first version stored
it is written down there too; never edit that string to make a test pass.

## Single extensions

Each installed extension can be an entry of its own, next to the "Extensions"
entry with the whole list. `PageMenuItem.webExtension(id)` on iOS and
`PageMenuExtension(id)` on Android are stored as `ext=` and the ID.

- An extension without a place is in no zone of the layout. The settings page
  lists it under Not Shown → Your Extensions, which starts closed.
- Placed, it moves like any other entry; the plus puts it at the end of the rows,
  the minus back into the list. A tap in the menu does what its button does.
- The menu shows it only while the extension runs and never on a private page.
  Turned off, it keeps its place. Removed, it loses it the next time the settings
  page opens (`keepExtensions`, `keepingExtensions`).

## The settings page

- Settings → Customize Controls holds what the browser shows around a page: the
  toolbar, as a picture in its real sizes with the styles under it, then the page
  menu.
- The menu is there to look at first. Edit starts editing: the menu stays exactly
  where it is, the controls appear on it, and In Site Settings, Not Shown and the
  reset come under it. Done ends it. Changes are kept at once.
- The entry under the finger has the shape of the place it has at that moment: a
  row, a wide tile or a small one.
- Dragging needs a short hold everywhere, the handle a shorter one than the rest
  of an entry. A finger that moves before that scrolls the page.

## Rules

- Tiles on top and at the bottom follow the same rules: up to 2 are wide, icon
  beside name; from 3 on they are small, icon over name; from 5 on in two rows,
  the upper one never the fuller; at most 8. Either end can be empty. The menu
  counts the entries it shows, the settings page all of them.
- Site Settings can move but not leave the menu. When all its entries are in the
  menu, it shows only on sites with permissions or a certificate exception.
- Permissions and certificate exceptions belong to the site, not to the layout,
  and always stand at the end of Site Settings.
- The plus puts a site's entry right under Site Settings, an extra at the end of
  the rows and any other back at its standard place.
- Pin saves the tab the way Settings says, pinned or normal, and is named after
  it. `pin_other` is the other way and starts under Not Shown. When that setting
  changes, a menu with only Pin follows it; in any other the two trade places
  (`saveKindChanged`), so the reader keeps what they put there.
- An entry with nothing to do on a page (Translate, Pin while signed out) takes
  no room in the menu but is always on the settings page.
