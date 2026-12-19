# Split View

A split shows two real open pages in one tab, with a draggable handle between
them. It is built into the real browser on iOS (real pages, real chrome, real
page menu and real tab switcher); it is not the throwaway prototype.

## What was built (iOS)

- **One tab, two pages.** `OpenPagesStore` keeps both `OpenPage`s in `pages`
  and stores an `OpenSplit` joining them (`firstID` = top/left pane,
  `secondID` = bottom/right pane, `ratio`). `OpenTab` groups a split into one
  tab for the deck, grid, neighbours, swipe order and persistence.
- **Layout.** Portrait stacks the two pages; landscape places them side by
  side. A black 14 pt gap sits between them. The gap has a white capsule
  handle (40 × 5 pt at 50% opacity; 56 pt long and 85% opacity while dragging;
  fully white when armed). Vertical capsule when side by side. Outer corners
  where a pane meets the display use `DisplayCorners.radius`; the corners
  meeting the gap are 36 pt continuous. The active pane gets a 1.5 pt white
  22% outline. Sideways, each pane's page content, split bar, address editor
  and picker keep clear of the side safe-area strips (the sensor housing and
  home indicator), as a normal page does; the pane color still fills out to
  the screen edges.
- **Handle drag / close.** Between 20% and 80% the split follows the finger.
  Past either end the squeezed pane resists: only 25% of the extra travel
  moves, capped at 40 pt. After 60 pt of extra finger travel releasing closes
  that pane as a tab (the other page stays as a normal full-screen tab). Before
  that, release snaps back, landing on 1/3, 1/2 or 2/3 when within 0.05. The
  squeezed pane darkens (black 0.4 × progress, 0.62 when armed), blurs (4 pt ×
  progress, 10 pt armed), shrinks (1 − 0.04 × progress, 0.9 armed) and hides
  its bar when it is the active pane. Rigid haptic when arming, light when
  disarming. Reduce Motion replaces the springs with short eases and drops the
  blur/armed spring.
- **Long-press handle menu.** `Swap` swaps the two panes while the active side
  stays the same; `Equal Size` sets the ratio to 0.5; `Separate Tabs` ends the
  split and keeps both pages as normal tabs.
- **Controls.** Only the active pane shows the browser bar, at the bottom of
  that pane (the top pane's bar sits just above the gap). Tapping the other
  pane makes it active and moves the bar there (`PageDismissScrim` catches the
  tap without stealing page gestures from the active pane). The split bar uses
  the minimal-style single dock row: page count on the left, a compact address
  pill in the middle, `⋯` on the right. It shrinks to the small address pill
  while scrolling down (`barMinimized`) and comes back on tap/scroll. The
  existing dock gestures work on it: address-bar swipe to neighbouring tabs
  (split counts as one tab), pull up to the tab switcher, edge back/forward on
  the live pages, pull to refresh on the active page. `⋯` opens the real page
  menu sheet for the active page with its navigation row. The page menu's
  tools card has a new `Split View` row.
- **Starting a split.** `Split View` puts the current page in the first pane
  and a picker in the second: other open pages as picture cards, most recent
  first, plus a search field (`Search or enter address`, resolved with
  `BrowserInput.resolve` and the user's search engine) and a close button that
  cancels. The cards have the page's deck proportions (width / height of the
  page on this screen), the same 16 pt corner and icon-and-name row as the tab
  switcher's cards, and a top-anchored fill crop. Picking a page or submitting
  the field fills the second pane. A split started from a link preview has no
  picker: the preview becomes the second pane with its live web view.
- **Transitions.** Entering a split shrinks the page from its full page frame
  into the first pane while the picker is uncovered and the ordinary chrome
  tucks away. Leaving a split (closing a half by dragging the handle,
  `Separate Tabs`, or closing a half leaving the other as a tab) grows the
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
  `Search or enter address`, `Swap`, `Equal Size`, `Separate Tabs`,
  `Open in Split View`, `Split handle`.
- **Accessibility.** Handle labelled `Split handle` with Swap/Equal Size/
  Separate Tabs actions; each pane is a labelled container with the page title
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

**Open points.** UI tests cover taps, typing and keyboards in both panes,
scrolling, links, address edit/search/cancel, separate tabs, closing a half by
handle drag, the tab switcher and a new tab; pull-to-refresh and interactive
back/forward edge swipes still rely on the unchanged live `WKWebView` and are
not separately automated. The first tap on an inactive pane still only
activates it and moves the bar (documented behaviour), so a field there needs
the next tap to focus. Android parity remains deferred.

## iOS-only for now

The feature and tests are iOS only; Android has not been changed yet. The
existing platform-parity rule is intentionally deferred for this branch until
Android catches up.

## For Android later

Everything below needs an Android equivalent when the parity change lands:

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
  - separate into two normal tabs; closing one half closes that page and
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
    sideways;
  - display corner radius on screen-edge corners, 36 dp continuous on the gap
    side; 1.5 dp white 22% active outline;
  - drag rule: 20%…80% follow, rubber-band 25% capped 40 dp, 60 dp extra arms
    close; snap to 1/3, 1/2, 2/3 within 0.05; squeezed pane dim 0.4×progress /
    0.62 armed, blur 4 dp / 10 dp, scale 1−0.04×progress / 0.9, hide its bar;
    haptics rigid/light; respect reduce motion.
  - long-press handle menu: Swap, Equal Size, Separate Tabs; handle labeled
    "Split handle".
- **Browser integration**:
  - two real live web views, no duplicate web view per page;
  - active pane only gets the real bottom bar at that pane's bottom; tapping
    the other pane moves the active state and bar;
  - split bar single-row minimal layout: page count, compact address pill, ⋯;
    minimize to small pill on scroll and expand back; address pill opens the
    real editor;
  - page menu `Split View` row in the tools card; `Split View` starts with
    picker in second pane (cards most recent first with pictures, search field
    `Search or enter address` resolved through browser input/search engine,
    close cancels), picking/submitting fills it;
  - link preview extra `Open in Split View` button (no picker) using the live
    preview;
  - all existing active-chrome gestures: swipe bar to neighbouring tabs (split
    one stop), pull up to tab switcher, edge back/forward, pull to refresh;
  - page menu opens the real menu sheet with navigation row; editor/keyboard
    and status bar handling per pane.
- **Tab switcher**:
  - split renders as one card in deck and grid with both page pictures split
    at the ratio on black with scaled inner corners/gap; opening returns to
    split; closing removes both pages; fly-in/out smoothly from/to the split.
- **Texts and accessibility**:
  - same exact English strings in one constants object; VoiceOver labels for
    handle and panes, TalkBack actions for the handle menu and panes.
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
  - tab-switcher grid close and new-tab from a split keep the deck still.
- **Tests**:
  - port store tests: make split, add address, detach from old split, ratio
    clamp, swap active side, separate, close half active/inactive, close tab
    both, order in deck/neighbours/switching, persistence/ratio/one-half
    survival, preview-into-split, handle drag math/snap/arm.
  - add UI tests with local pages for both panes' fields/keyboards, scrolling
    and links, address search/cancel in portrait and landscape, separate,
    handle-drag close and tab-switcher transitions.
