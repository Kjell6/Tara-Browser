# Split View

A split shows two real open pages in one tab, with a draggable handle between
them. Both platforms build it from the real pages, chrome, page menu and tab
switcher, and behave the same. iOS came first; `SplitView.swift` is the
reference, `SplitView.kt`, `SplitGeometry.kt` and `SplitBrowser.kt` its port.

## What was built (iOS)

- **One tab, two pages.** `OpenPagesStore` keeps both `OpenPage`s in `pages`
  and stores an `OpenSplit` joining them (`firstID` = top/left pane,
  `secondID` = bottom/right pane, `ratio`). `OpenTab` groups a split into one
  tab for the deck, grid, neighbours, swipe order and persistence.
- **Layout.** Portrait stacks the two pages; landscape places them side by
  side. A black 14 pt gap sits between them. The gap has a white capsule
  handle (40 × 5 pt at 50% opacity; 56 pt long and 85% opacity while dragging;
  fully white when armed), vertical when side by side. Its touch target is a
  52 pt strip across the split line and the full span of the screen, reaching
  into both pages' edges, with no long-press menu. Outer corners where a pane
  meets the display use `DisplayCorners.radius`; the corners meeting the gap
  are 36 pt continuous. The active pane gets a 1.5 pt white 22% outline.
  Sideways, each pane's page content, split bar, address editor and picker
  keep clear of the side safe-area strips (the sensor housing and home
  indicator), as a normal page does; the pane color still fills out to the
  screen edges.
- **Handle: double tap swaps.** The system's double tap swaps the panes,
  with a medium haptic. One tap and a long press do
  nothing.
- **Handle: pulling along the gap separates.** A drag picks its axis after
  6 pt: along the gap when that part is more than 1.3 times the part across
  it, else it resizes. The handle follows the finger along the gap; the first
  pane moves half of it with the finger, the second half of it the other way,
  and the bar goes with its pane. At 70 pt it arms: rigid haptic, white
  handle, both panes at 0.96 scale; beyond, 25% of the travel counts, capped
  at 40 pt. Letting go then keeps the active page, which returns into place
  and grows into the whole screen while the other leaves it sideways. Earlier
  it springs back. Not while the picker is open. A drag the system cancels
  settles as if let go before arming.
- **Handle: resize / pull shut.** Between 20% and 80% the split follows the finger.
  Past either end the squeezed pane resists: only 25% of the extra travel
  moves, capped at 40 pt. After 60 pt of extra finger travel releasing ends
  the split: the other page fills the screen and the squeezed one stays open as
  a tab of its own. `SplitStyle.pullShutCloses` makes it close that tab
  instead; which of the two it stays is still to be decided. Before that, release snaps back, landing on 1/3, 1/2 or 2/3 when within 0.05. The
  squeezed pane darkens (black 0.4 × progress, 0.62 when armed), blurs (4 pt ×
  progress, 10 pt armed), shrinks (1 − 0.04 × progress, 0.9 armed) and hides
  its bar when it is the active pane. Rigid haptic when arming, light when
  disarming. Reduce Motion replaces the springs with short eases and drops the
  blur/armed spring.
- **Split actions in the page menu.** The page menu has its own split card,
  separate from the page tools. Out of a split it holds `Split View`, which
  starts a split with the current page in the first pane. In a split it holds
  `Swap` (swaps the two panes while the active side stays the same) and
  `Separate Tabs` (ends the split and keeps both pages as normal tabs). Equal
  Size is not in the menu: the handle snaps to the middle by itself. The handle has no long-press or context menu.
- **Controls.** Both pages work at once: any touch in either pane reaches its
  page on the first touch (scrolling, taps, fields, links, zoom) while also
  making that pane active and moving the browser bar there. A passive
  `PaneTouchRecognizer` on each page host recognizes simultaneously with
  WebKit's gestures, never delays or cancels touches, and never overlays the
  page. Only the active pane shows the browser bar, at the bottom of that
  pane (the top pane's bar sits just above the gap). The split bar is one
  row: page count on the left, the address pill in the middle, `⋯` on the
  right. The pill is the browser's real address bar (`MiniBrowserTopBar` with
  a `SplitBarPlace`) sitting small in the dock's middle, so every morph and
  gesture is the ordinary bar's own. Scrolling down shrinks it to 24 pt with
  10 pt side padding and 11.5 pt text (an ordinary page: 13 pt text), and it
  comes back on tap/scroll. Its swipe and pull may start anywhere in the row
  between the two buttons. The existing gestures work on it: address-bar swipe to neighbouring tabs
  (split counts as one tab), pull up to the tab switcher, edge back/forward on
  the live pages, pull to refresh on the active page. `⋯` opens the real page
  menu sheet for the active page with its navigation row.
- **Starting a split.** `Split View` puts the current page in the first pane
  and a picker in the second: other open pages as picture
  cards, plus a search field (`Search…` (as the normal search)) and a close button that
  cancels. The field opens the browser's own address editor, empty, with its
  essentials and suggestions; what is typed or picked there opens in the
  second pane (`searchesForSplit`), and closing it goes back to the picker. The cards have the page's deck proportions (width / height of the
  page on this screen), the same 16 pt corner and icon-and-name row as the tab
  switcher's cards, and a top-anchored fill crop. A tab group is one card (its
  hand, name and color); a tap flies its tabs from the hand to their places
  as in the switcher's deck, with its name above them and the way back left of
  the search field (the system back too on Android). Started from a page in a
  group, the picker opens among that group's tabs. The cards stand in the tab
  switcher's order: the row starts at its right end with the newest. A split's
  halves stand apart, since one page is picked. Picking a page or submitting
  the field fills the second pane. The picker is pulled shut with the handle
  like a page's pane; its page then grows back into the whole screen, as with
  the close button. The page itself cannot be pulled shut there. The search
  field has the address bar's drags: sideways the whole stage goes and the
  next tab comes in, upwards the page grows whole and is pulled to the tab
  switcher. Either ends the picker once it goes through; let go too early, the
  picker is back. A split started from a link preview has no
  picker: the preview becomes the second pane with its live web view, so
  nothing loads again and its reading spot stays.
- **Transitions.** Entering a split shrinks the page from its full page frame
  into the first pane while the picker is uncovered and the ordinary chrome
  tucks away. Leaving a split (pulling a half shut or the tabs apart
  with the handle, `Separate Tabs`, or closing a half leaving the other as a tab) grows the
  remaining pane into the page from where it was and swaps to the ordinary
  page stage only once the animation has arrived, at the same frame and
  content clearances; the chrome changes in a short cross-move. The store
  changes after the animation, so nothing jumps or reflows twice. A split
  closed from the tab switcher and another tab opened from there leave the
  remaining card/deck in place. The page's web view is never reloaded by a
  transition.
- **Link preview.** `SpacePeekCard` gained one more glass button
  (`rectangle.split.1x2`, accessibility label `Open in Split View`) beside
  `⋯`, open and `✕` for link previews.
- **Tab switcher.** A split is one card in the deck and grid: both page
  pictures cut at the split ratio on black with inner corners and gap scaled
  to the card. Opening the card returns to the split; closing it closes both
  pages. Grid and deck flights use the composite card (`SplitCardContent`,
  `GridCardFlight`).
- **Persistence.** Splits are local to this phone, stored in `pages.json`
  beside the kept pages (`splitID`, `splitPart`, `splitRatio`). They only come
  back when both halves stayed; one surviving half returns as a normal page.
  They never enter Zen's synced data.
- **Texts in one place.** `SplitViewText` in `SplitView.swift`: `Split View`,
  `Search…` (as the normal search), `Swap`, `Equal Size`, `Separate Tabs`,
  `Open in Split View`, `Split handle`.
- **Accessibility.** Handle labelled `Split handle` with Swap/Equal Size/
  Separate Tabs actions (Equal Size only here, for those who cannot drag);
  each pane is a labelled container with the page title
  and selected trait on the active pane.

## Fixes after the first device test (19 Dec 2026)

The first build was tried on an iPhone 17 Pro; four root causes were fixed and
covered with `ZenCompanionUITests/SplitViewUITests` (local pages served on
loopback by the test runner):

1. **The top pane took no input.** Hit-testing shape was applied after
   `.position` on a pane, so the shaped view filled the whole split and the
   second pane's hit area sat over the first; the picker pane had the same
   ordering bug. The shape now sits on the positioned pane-sized content.
   Typing in a page field in either pane keeps the screen laid out (the root
   ignores the keyboard safe area); editing the address raises the pane's bar
   above the keyboard (`max(panel, keyboardOverlap + 10)`). Both panes scroll,
   take text fields and follow links.
2. **Picker cards were stretched tall.** Card height was derived from the
   pane's height with a fixed 108 pt width, cropping the screenshot sideways.
   Cards now use the page's deck aspect ratio, a capped width derived from the
   available pane height, the tab switcher's 16 pt corner and favicon/title
   row, and `OpenPageShot` fills from the top without distortion.
3. **Leaving a split jumped.** The split stage and the ordinary page swapped
   view trees in one step, so the web view was moved to a new host with
   different top safe-area overflow, corner shape and chrome, and the exit was
   not animated. `SplitView` is now `Animatable` over one morph progress. A
   pane grows into the page frame (radii, top/bottom content clearances and
   side safe-area insets interpolate), the store changes only on completion
   and the next page frame is set before the swap so the web view keeps the
   same global frame and clearance. Entry uses the same morph in reverse.
   Tab-switcher closing/opening and new-tab paths were checked to leave the
   deck still.
4. **Address editing/search from a pane.** With the top pane reachable, the
   editor is the normal editor for the active page: full page URL selection,
   suggestions, keyboard with Go, submit loading that pane only and cancel
   restoring the split unchanged. In a split the suggestion sheet is bounded
   to the active pane (`screenMinX` / pane width), the bar lifts above the
   keyboard for the bottom/right pane, and sideways the editor stays inside
   the side safe-area strip. The editor is covered for top and bottom panes
   upright and left/right panes sideways.

## Fixes after the second device test (19 Dec 2026)

The maintainer tried the build on an iPhone 17 Pro; six issues were fixed at
the root and covered with `SplitViewUITests`:

1. **One page had to be switched on before it took a touch.** The inactive
   pane had a `PageDismissScrim` tap overlay that ate the first touch just to
   move the active bar; links, fields and scrolling in the inactive pane
   needed a second touch. The overlay is gone. Each pane's `PageHostView`
   carries a passive `PaneTouchRecognizer`: recognizes simultaneously with
   WebKit's tap, pan and pinch recognizers, has `cancelsTouchesInView = false`
   and never delays touches, and reports the first finger down alongside the
   touch. Both panes scroll, focus fields and follow links on the first touch.
2. **The handle was hard to hit.** Its touch frame is now a 52 pt strip across
   the split line covering the full screen span and reaching into both pages'
   edges, while the visible gap stays 14 pt and the capsule look is unchanged.
   A drag starting 15 pt above or below the visible gap always moves the split
   and never reaches the page beneath.
3. **Resizing moved the page content.** Every drag frame used to resize each
   `WKWebView` to the live pane frame, relaying out the page and shifting its
   scroll position. `PageHostView` now takes a stable `contentSize` while the
   handle is dragged and clips it to the moving pane, anchored at the pane's
   top-left edge. Portrait keeps the page at the largest pane height (so
   growing a pane reveals content instead of an empty strip); sideways keeps
   the width it started with (so text does not rewrap every frame). On
   release the page takes its final size once, before the snap only moves the
   panes' clipping edges, so there is no jump; scroll positions stay put. The
   same freeze is used for Equal Size. Smoothness was checked in a recorded
   slow drag.
4. **The handle showed a context menu.** The handle's `.contextMenu` (and the
   long-press hold it needed) is removed completely. Split actions now live in
   the page menu.
5. **Swap left the upper page blank/unusable.** The split stage used two fixed
   positional pane slots, so swapping `firstID`/`secondID` made both
   `PageHostView`s swap live `WKWebView`s out from under each other; the
   hand-off could leave one web view detached with no host to bring it back
   (reloading could not help because the model still owned that web view). The
   two panes are now rendered as a `ForEach` keyed by page id, so each page's
   view and live web view stay in the same host and only its side/frame
   changes. Swap takes a snapshot of each old page, swaps the live pages
   unseen underneath, then slides the old pictures out into the gap over
   0.24 s, uncovering the already-swapped pages; Reduce Motion swaps without
   the slide. Both pages remain usable and take typing on the first touch
   after the swap. Old pictures are dropped if a snapshot cannot be taken.
6. **Split actions were in the page tools card / only on the handle.** The
   page menu now has its own split card, separate from the tools card: one
   `Split View` row out of a split, or `Swap`, `Equal Size` and
   `Separate Tabs` in a split, using the existing texts and row styling.

**Open points.** UI tests cover first-touch scrolling, fields, links and
typing in both panes (portrait and landscape), the enlarged handle hit target
15 pt on either side of the gap, unchanged scroll positions after resizing,
no handle context menu, the split actions in and out of a split, Swap followed
by typing in both pages, the split picker, address edit/search/cancel,
separate tabs, closing a half by handle drag, the tab switcher and a new tab;
pull-to-refresh and interactive back/forward edge swipes still rely on the
unchanged live `WKWebView` and are not separately automated. The swapped-pages
slide was recorded and checked in portrait; landscape uses the same snapshot
code with a horizontal slide and has a resize/scroll UI test, not a recorded
swap. Android parity remains deferred.

## Third round: tab switcher, bar and gestures (20 Dec 2026)

Recorded on the simulator and compared frame by frame, upright and sideways,
deck and grid, either half active.

1. **The way to and from the tab switcher jumped.** The flying split was a
   square black rectangle of another size than its card and was cut to the
   card at the end. `SplitCardLayout` now gives the live split
   (`SplitFlight`), its card and its grid cell the same geometry: the panes
   keep their size and only their windows close in, the safe-area strips go
   with the move, and the outer corners turn from the display's to the card's.
   The fog behind stays up to the top edge, the card's name is gone before the
   card grows over it, and the system's soft top blur is off in flight (it
   ended up in the card's picture).
2. **The pages laid out anew in flight sideways.** `ignoresSafeArea` inside a
   scaled view measures the side strips larger by that scale, so the split
   grew from 874 to about 985 pt. Only the browser's root ignores the safe
   area now, outside the scale. The tab switcher keeps out of the side strips
   over a split as over an ordinary page, and a side-by-side split's grid cell
   has the split's own proportions.
3. **The bar was a look-alike.** Its address pill is the real bar now (see
   Controls), also over the tab switcher, where the same glass is the plus.
4. **Swipes to a neighbour.** A split slides in and out whole. The picture
   that slid in stays 0.18 s over the live pages, which paint nothing for a
   frame or two after moving to their new hosts. Coming back to a split keeps
   the half that was used last (`lastActiveHalf`) instead of always the first.

## Fourth round: gestures on the handle (20 Dec 2026)

`MiniBrowserView`'s view type had grown deep enough to overflow the main
thread's 1 MB stack at launch on an iPhone (never in the simulator). Its
chrome and the split are type-erased now. After adding views there, always
launch on a real iPhone.

Double tap swaps, pulling along the gap separates, pulling shut separates
instead of closing, and Equal Size left the page menu (see the handle entries
at the top). Separating now also tells the page that is no longer in front
that it left the screen, so its media stops as in any background tab.

The store change at the end of leaving a split (and at the start of one) is
never animated: the browser's root stops or starts running under the status
bar there, and animating that slid the whole page by the strip's height.

Address editing in a split: the editor sits right above the keyboard for
either half, and the receding split is cut to the display's corners, so the
black behind its halves does not show in them.

## Fifth round: Swap leaps (20 Dec 2026)

Swap no longer slides the old pictures into the gap. The page of the active
pane ducks, leaps over the other one and lands with a bounce and a soft tap,
while the other one shrinks, darkens and slides through underneath
(`SplitSwapLeap`, 0.44 s, one even clock with the easing inside). Only
pictures fly; the live pages change places unseen underneath and the pictures
fade into them at the end. A picture follows its page to the place and scroll
offset the live one has after the swap, so the status bar inset moving from one
pane to the other does not make it jump, and in the air it turns into a second
picture taken in the new pane, since another height can lay a page out anew. Reduce Motion fades in 0.2 s. A page
behind a lock, in the reader or showing an error swaps without pictures, as its
web view would show something else.

Both halves have a bar now. The active one is open, the other one is folded to
the small pill with its address, as after scrolling. Touching a half (or its
pill) opens its bar while the other one folds, so nothing travels between them.
Both pages keep clear of their bar. The resting pill hides while the address is
edited, the split flies to its card, tabs are swiped or a half is pulled shut.
It fades in when the split lands from its card.

A half that goes to the background (separated, or its partner taken into another
split) is laid out once as a whole page behind the browser and pictured again;
its card would otherwise show the half's picture, cropped and far too large.

## Both halves are on screen (22 Dec 2026)

- A page is on screen when it is in the active tab, not only when it has the
  bar (`isOnScreen`). That decides whether a crash shows its error panel, a
  finished load is pictured and its time counts.
- The picker belongs to the page it was opened from. Another page coming to the
  front (a link from another app) or that page closing ends it.
- With the private tab lock on, a split locks and unlocks as one tab: its
  private halves open together and stay open while the bar moves between them.
  Only a locked half is covered, in its own pane. Pulled apart, the half that
  goes to the background stays open while a private tab is in front. On the way to its card a private half is
  covered whichever half has the bar; Android's Recents hides the split then too.
- Between deck and grid (`TabLayoutPinch`) a split card morphs like a page's.
  Its grid cell is lower sideways, so the rows below it move up.
- Android tints the strip under each bar with that pane's own colours
  (`SplitPaneGround`); a private pane is never read. While the menu is open the
  strip takes the menu's colour.

## What the Android port covers

The list the port was made from:

- **Store/model (Compose equivalent of `OpenPagesStore` / `OpenTab` /
  `OpenSplit`)**:
  - group two open pages into one tab with stable split id, ordered
    first/second, active-pane id and ratio (0.2…0.8, default 0.5);
  - treat a split as one stop in recency/deck order, neighbours and the address
    bar swipe order; preserve its last active pane when switching back;
  - making a split from two pages (detaching either from any previous split),
    making one with a newly opened URL, and opening a link preview into a split
    without a picker;
  - swap panes keeping the active side; equal size (0.5);
  - separate into two normal tabs (the one not in front is treated as having
    left the screen); closing one half closes that page and
    leaves the other as a normal tab; closing the split tab/card closes both;
  - keep both halves live when active (and protect them from the live-page
    trim), pause both when leaving the tab;
  - close expiry as one tab; clear splits on close-all and on session end when
    a half is dropped;
  - local persistence alongside kept pages of split id, part and ratio; restore
    only when both halves survived; never sync splits to Zen;
  - archive recording for each closed page as on iOS.
- **Layout and visuals**:
  - portrait top/bottom, landscape left/right; 14 dp black gap; pill handle
    40×5 at 50% white, 56 long/85% while dragging, 100% armed, vertical
    sideways; 52 dp full-span touch target reaching into both pages' edges;
    no handle context/long-press menu;
  - display corner radius on screen-edge corners, 36 dp continuous on the gap
    side; 1.5 dp white 22% active outline;
  - drag rule: 20%…80% follow, rubber-band 25% capped 40 dp, 60 dp extra arms
    separating (one constant switches it to closing the squeezed tab); snap to 1/3, 1/2, 2/3 within 0.05; squeezed pane dim 0.4×progress /
    0.62 armed, blur 4 dp / 10 dp, scale 1−0.04×progress / 0.9, hide its bar;
    haptics rigid/light; respect reduce motion;
  - handle gestures: double tap swaps; a drag along the gap (axis picked after
    6 dp, 1.3 times dominance) parts the panes by half the travel each, arms
    at 70 dp and separates on release, keeping the active page.
- **Browser integration**:
  - two real live web views, no duplicate web view per page; keep each page's
    live view attached to the same host across swap (key panes by page id);
  - both pages work at once: any touch reaches the page on the first touch
    while also activating its pane and moving the bar, via a passive
    simultaneous touch recognizer that never cancels touches;
  - active pane gets the real bottom bar at that pane's bottom, the other one
    the small address pill; activating trades them (one opens, one folds);
  - stable page layout size + clipping during handle drag (anchored pane
    top-left; final size once on release, no jump; portrait max-height,
    sideways start-width), same freeze for Equal Size;
  - split bar in one row: page count, address pill, ⋯. The pill is the real
    address bar, small in the dock's middle, and morphs into the two-row bar,
    the tab switcher's plus and the scrolled-away pill (24 dp high, 10 dp side
    padding, 11.5 sp) instead of cross-fading; swipe and pull start anywhere
    between the two buttons; a tap opens the real editor;
  - after a swipe from or to a split keep the slid-in picture until the live
    pages have painted; return to the half used last;
  - page menu has its own split card: `Split View` out of a split; `Swap`
    and `Separate Tabs` in a split (no new texts; separate from
    the tools card); `Split View` starts with picker in second pane (cards
    most recent first with pictures, search field `Search…` (as the normal search)
    which opens the browser's own empty address editor with suggestions for
    the second pane, close cancels), picking/submitting fills it;
  - `Swap` keeps the active side, swaps live pages unseen and lets the old
    page snapshots leap (see "Fifth round"; reduce motion only fades them);
  - link preview extra `Open in Split View` button (no picker) using the live
    preview;
  - all existing active-chrome gestures: swipe bar to neighbouring tabs (split
    one stop), pull up to tab switcher, edge back/forward, pull to refresh;
  - page menu opens the real menu sheet with navigation row; editor/keyboard
    and status bar handling per pane.
- **Tab switcher**:
  - split renders as one card in deck and grid with both page pictures split
    at the ratio on black with scaled inner corners/gap; opening returns to
    split; closing removes both pages; the flight uses one geometry for the
    live split and its card (see the third round above); sideways the grid cell
    has the split's own proportions.
- **Texts and accessibility**:
  - same exact English strings in one constants object; VoiceOver labels for
    handle and panes, accessibility actions on the handle and panes.
- **Fixes to mirror**:
  - pane hit testing limited to the pane's own positioned bounds; picker pane
    same shape ordering; both panes accept taps, text fields, scrolling and
    links;
  - picker cards in deck proportions with top-anchored fill crop and the tab
    switcher card look;
  - one morph animation for entering/leaving a split (closing a half, Separate
    Tabs), interpolating pane frame, corner radii, top/bottom clearances and
    side safe-area insets, with the model change committed only at the end;
  - split address editor/search: real editor for the active pane, suggestions
    bounded to the pane, bar lifted above the keyboard, submit loads that pane,
    cancel/back returns to the split unchanged;
  - landscape panes keep content, bar/editor and picker clear of side
    safe-area strips (sensor housing/home indicator) while pane color fills to
    the edges;
  - tab-switcher grid close and new-tab from a split keep the deck still;
  - passive simultaneous touch activation in both panes (no tap overlay);
  - 52 dp full-span handle touch target without context menu;
  - stable-size/clip resize during handle drag with final size on release and
    no scroll shift;
  - swap keeps page web views in their own hosts (keyed by page id) and
    animates old page snapshots sliding into the gap.
- **Tests**:
  - port store tests: make split, add address, detach from old split, ratio
    clamp, swap active side, separate, close half active/inactive, close tab
    both, order in deck/neighbours/switching, persistence/ratio/one-half
    survival, preview-into-split, handle drag math/snap/arm.
  - add UI tests with local pages for first-touch scrolling/fields/typing in
    both panes, links, address search/cancel in portrait and landscape,
    handle hit target 15 pt either side of the gap, unchanged scroll positions
    after resize, no handle long-press menu, split menu card in and out of a
    split, swap then typing in both pages, separate, double tap on the
    handle, pulling along the gap (short and long, both orientations), pulling
    shut keeps both tabs, and tab-switcher transitions.
