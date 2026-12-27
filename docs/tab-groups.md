# Tab Groups

Tabs that share one card in the tab switcher. Local to the phone, not synced.
Both platforms behave the same; `TabGroups.swift` is the reference,
`TabGroups.kt` its port.

- **Model.** A page says which group it is in (`groupID`); the store keeps the
  groups' names. A group goes with its last page. A split's halves are always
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
  Add tabs and Rename side by side on top, as in a tab's menu, then Ungroup and
  Close group, which closes all its tabs.
- **Add tabs.** A sheet with the switcher's own grid and green backdrop. A tap picks a card: a ring
  around it and a filled check. "Add 2" puts them all in at once. It offers the
  tabs in no group; one in another group has to leave that first, as in its own
  menu. The deck then rests on the newest added tab, or outside on the group.
- **Card.** The group's name alone, the count only for VoiceOver and TalkBack. The front tab's picture with up to two more behind it, held like a
  hand of cards: turned 3° each about the middle of the bottom edge, each 2.5%
  smaller. Beside the deck's focus the hand closes by half.
- **Inside.** A tap opens the group as a deck (or grid) of its own, with a back
  button and the name on top, which opens the group's menu. In the deck the cards fly from the hand to their
  places and back; the grid and reduced motion fade. The system back leads out
  of the group first (Android).
- **Where tabs open.** The switcher's plus inside a group, links opened from a
  grouped page and a tab brought back from the archive while in a group belong
  to it.
- **Way back.** From a page the switcher comes up on the level it was left at:
  inside the group, or at the top, where the page lands on its group's card.
  Where the page has no card on that level (taken out of the group, the group
  gone) or the switcher was not up yet, the page's own group decides.
- **Archive.** A group that closes as a whole is one row there and comes back
  whole, its splits as splits; its arrow lists the tabs, to open one alone. A tab closed out of a
  group is archived on its own. Unused tabs in a group are archived only
  together, once all of them have run out. The limit of 100 never cuts a group.
- **Test switch.** A build with a test label starts with a straight stack. A
  tap on the label goes on to the hand, then to one that is all but closed
  beside the deck's focus and unfolds in front (`TabGroupLook`). Every other
  build, so every store build, has the hand and no switch. To be removed once
  the look is decided.
