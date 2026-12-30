# Tab Groups

Tabs that share one card in the tab switcher. Local to the phone, not synced.
Both platforms behave the same; `TabGroups.swift` is the reference,
`TabGroups.kt` its port.

- **Model.** A page says which group it is in (`groupID`); the store keeps the
  groups' names and optional colors. A group goes with its last page. A split's halves are always
  in the same group. `cards(in:)` / `cards(groupId)` gives the switcher's cards
  for a level: at the top each group is one card where its newest tab stands,
  inside a group its tabs.
- **Address bar.** The swipe stays among the group's tabs; outside it goes
  through the tabs in no group. A new page made there, by the swipe past the
  last one or the bar's plus, is in the group too. Only the swipe back to an
  opener crosses the border.
- **Making one.** Only the long-press menu: "Add to group" ▸ "New Group" or an
  existing group, by its name alone. Nothing else comes up. Inside a group the
  entry is "Remove from group".
- **A group's menu.** On its card by long press, inside it by a tap on its name:
  Add tabs and Rename side by side on top, as in a tab's menu, then Pin, the color picker, Ungroup and
  Close group, which closes all its tabs.
- **Pinning one.** Pin opens the same list of spaces as a tab's. The group lands there as a
  folder with its name and stays open in the app. It follows "Save shared link as" like a
  tab, but is always pinned in Zen, whose folders are. Private tabs and those without an address stay behind.
- **Add tabs.** A sheet with the switcher's own grid and green backdrop. A tap picks a card: a ring
  around it and a filled check. "Add 2" puts them all in at once. It offers the
  tabs in no group; one in another group has to leave that first, as in its own
  menu. The deck then rests on the newest added tab, or outside on the group.
- **Card.** The name and icon match a single tab. Only VoiceOver and TalkBack
  announce the count. Up to three previews fan out by 2.25° per step, with
  their bottom edges aligned. The front preview keeps the height of a normal
  card. Its width leaves room for the others within the same bounds.
- **Color.** By default the group uses the normal green backdrop and has no
  ring. Choosing a color changes the icon and name, the rings and the open
  group's background. Choosing No color restores the default.
- **Inside.** A tap opens the group as a deck (or grid) of its own, with a back
  button and the name on top, which opens the group's menu. In the deck the cards fly from the hand to their
  places and back; the grid and reduced motion fade. The system back leads out
  of the group first (Android).
- **Split picker.** A group is one card there too and opens to its tabs, with
  its back button and name at the top like the switcher's group bar and a
  swipe from the pane's left edge leading back out; see `split-view.md`.
- **Where tabs open.** The switcher's plus inside a group, links opened from a
  grouped page and an unrelated single tab opened from the archive belong
  to it. A tab with an original group follows the restore rule below.
- **Way back.** From a page the switcher comes up on the level it was left at:
  inside the group, or at the top, where the page lands on its group's card.
  Where the page has no card on that level (taken out of the group, the group
  gone) or the switcher was not up yet, the page's own group decides.
- **Archive.** A group that closes as a whole is one row there and comes back
  whole, its splits as splits; its arrow lists the tabs, to open one alone.
  Swiping a row to the right restores it without opening it, and the archive
  stays up; swiping to the left deletes it. A tab closed out of a
  group is archived on its own. By default neither groups nor their members
  expire. With "Archive tabs in groups" enabled each inactive tab expires on
  its own. A split stays together. A restored tab rejoins its original group
  if that group still exists, otherwise it opens outside any group. "Never" hides the switch.
  The limit of 100 never cuts a group.
