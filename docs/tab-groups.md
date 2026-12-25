# Tab Groups

Tabs that share one card in the tab switcher. Local to the phone, not synced.
Both platforms behave the same; `TabGroups.swift` is the reference,
`TabGroups.kt` its port.

- **Model.** A page says which group it is in (`groupID`); the store keeps the
  groups' names. A group goes with its last page. A split's halves are always
  in the same group. `cards(in:)` / `cards(groupId)` gives the switcher's cards
  for a level: at the top each group is one card where its newest tab stands,
  inside a group its tabs. `deckTabs` stays flat, so the address bar still
  swipes through every tab.
- **Making one.** Only the long-press menu: "Add to group" ▸ "New Group" or an
  existing group (its tabs' titles underneath, since every new group is called
  "New Group"). Nothing else comes up. Inside a group the entry is "Remove from
  group"; a group's card has Rename, Ungroup and Close group, which closes all
  its tabs.
- **Card.** The front tab's picture with up to two more behind it, held like a
  hand of cards: turned 3° each about the middle of the bottom edge, each 2.5%
  smaller. Beside the deck's focus the hand closes by half.
- **Inside.** A tap opens the group as a deck (or grid) of its own, with a back
  button and the name on top. In the deck the cards fly from the hand to their
  places and back; the grid and reduced motion fade. The system back leads out
  of the group first (Android).
- **Where tabs open.** The switcher's plus inside a group and links opened from
  a grouped page stay in the group; the plus on a page's own bar does not.
  Pulling a grouped page up lands inside its group.
