# Ardia Sync Contract

**Contract-Version: 1**

How Tara Browser reads and writes the sync of the [Ardia](https://github.com/ardia-browser/ardia)
browser. Written from Ardia's own sources (Apache 2.0, `packages/sync`); where
the two differ, Ardia is right and this file is wrong. The fixtures in
`fixtures/ardia/` were produced by running Ardia's code, and both platforms MUST
satisfy them:

| Fixture | Covers |
|---|---|
| `ardia-keys` | §2, §3: phrase, keys, folder names, sealed and damaged files (Ardia's own test vectors) |
| `ardia-positions` | §6: new positions |
| `ardia-sync-1` … `-3` | §4 to §8: files of several devices, and what Ardia's reader shows for them |
| `ardia-edits` | §10: a list of edits, and what Ardia's reader makes of the files they write |
| `ardia-save-tabs` | §10: tab groups and splits saved together, and the records that leaves |

In the fixtures' text form a tab is `key|name|address|icon`, a folder
`key[name:tabs,folders]` and a bookmark `key=title:address` or `key=title{…}`.

Only one desktop browser is connected at a time. Nothing in the Firefox Sync
contract (`../SPEC.md`) applies to an Ardia account, or the other way round.

## 1. Overview

There is no server and no account. Every device creates encrypted, immutable
files in one folder that something else copies between the devices (iCloud Drive
by default). A device never changes or replaces a file. Whoever has the 24 words
can read the folder.

## 2. Keys

- The **recovery phrase** is BIP-39, English, 24 words: 32 bytes of entropy and
  one checksum byte (first byte of their SHA-256). Case, numbering and
  punctuation are ignored; the first four letters of a word are enough.
- HKDF-SHA256 with the entropy as input, salt `netnyahoo-sync/v1`, 32 bytes:
  info `file-key` for contents, `name-key` for names.
- A **tag** is the first 16 bytes of HMAC-SHA256(name key, label) in base32,
  lower case, unpadded (26 characters). Labels: `chain` for the sync's own
  folder, `scope/<scope>` for a scope.
- Device ids and file ids are 16 random bytes in the same base32.

## 3. Files

Path: `<chain tag>/<scope tag>/<file id>.nns`, inside a folder Ardia names
`Ardia Sync` (older: `Netnyahoo Sync`). iCloud shows a file that is not on the
device as `.<file id>.nns.icloud`.

    "NNS1" | nonce (12) | AES-256-GCM ciphertext | tag (16)

- Additional data: `NNS1<chain tag>/<scope tag>/<file id>`, so a file opens only
  under its own name.
- Plaintext: length of the JSON (u32, big endian), the JSON, zeros up to the next
  multiple of 1024.
- A file that doesn't open or parse MUST be left alone and tried again later: it
  may be half copied, or come from a newer Ardia.

## 4. Changes and merging

Scopes: `app`, and `p:<profile>` for each profile.

- **Log**: `{v:1, kind:"log", device, seq, at, ops:[{k, h, v}]}`. `seq` counts up
  from 1 per device and scope and is never used twice. `v: null` deletes.
- **Snapshot**: `{v:1, kind:"snapshot", device, at, vv, seen, records:{k:{h, v, o:[device, seq]}}}`.
  `vv` says up to which `seq` of each device it covers. A record that is covered
  but no longer listed was cleaned away and is dropped, unless it is an own
  change that is not written yet.
- **Stamp** `h`: `<milliseconds, 9 digits base 36>.<counter, 4 digits>.<device>`,
  compared as a UTF-16 string. The later stamp wins; on a tie a deletion, then
  the greater device, then the greater `seq`. A device's clock moves past every
  stamp it merges. A stamp more than 30 days ahead waits, and so does its file.
- Snapshots are merged before logs, the ones that cover less first.

Rules for this app:

- A batch is stored on the phone, with its `seq` and file id, before the folder
  sees it. A write that is repeated is then the same file.
- Without its local copy a phone starts over as a new device.
- The phone only creates files. It writes no snapshots and deletes nothing.
- `pws:` (passwords), `ext:` and `set:` records are not kept on the phone.
- Values keep fields this app doesn't know.

## 5. Profiles

A profile is a space. Records in `app`:

- `prof:<id>` `{n: name, c: colour, i: icon, d: is default, th: theme}`
- `pth:<id>` `{t: theme}` or `{preset: true}`; replaces `th`
- `share:<id>` `{o: owner}`: bookmarks and history are the owner's. A circle
  settles on its smallest member.
- `ptab:<id>` `{on}`: the profile syncs its open tabs, unless a newer `otab:on`
  with `on: false` in the profile's scope says otherwise
- `dev:<id>`, see §9. The newest `o` (list of profile ids) of another device is
  the order of the spaces; then the default profile, then names.

Icons are an emoji or `symbol:<SF Symbol name>`; `symbol:ardia:no-icon` and
`symbol:square.stack.fill` mean none. Themes become a gradient of up to three of
the theme's colours, with `intensity` as opacity and `grain` as texture.

## 6. Sidebar

Records in `p:<profile>`:

- `pin:t:<tab>` `{g: folder, u: address, t: own name, i: icon, ti: page title, pos}`
- `pinrow:<tab>` `1`: a tab outside folders is a row; without it, it is a tile
  (an essential)
- `pin:g:<folder>` `{n, i, c, pos}`: a folder of the top level
- `pinn:g:<folder>` `{n, i, c, p: parent}`: a nested folder. Its look counts only
  while the parent exists; its position is always that of `pin:g:`.
- `pinn:t:<tab>` `{g}`: the nested folder a tab sits in. `pin:t:` then names the
  outermost one.
- `pord:g:<folder>` `{a: tab}`: the folder follows this row; `null` is before the
  first row; a row that is gone means after the last. If no folder has such a
  record, positions alone order rows and folders.
- `tilefold:<tab>` `{f}`: tiles grouped on the desktop. Shown as single tiles.
- `otab:t:<tab>` `{u, t, pos, g, a: last used}` and `otab:g:<folder>` `{n, i, c, p}`:
  open tabs. A folder stands where its first tab stands. A tab that is pinned
  under the same key is not shown again.

Positions are strings compared as UTF-16. A new one lies between its neighbours;
known ones that are out of order are replaced (`ardia-positions`). A folder
without tabs is not shown. Only `http` and `https` addresses are shown.

## 7. Bookmarks

`bm:<id>` `{k: "u" or "f", p: parent, t: title, u: address, a: added, pos}` in the
owner's scope. Parents are `bar`, `other` or a folder's id. A missing parent, or
a circle, means `other`. The app shows them under its own root ids (`toolbar`,
`unfiled`); a bookmark saved without a folder goes into `bar`, the top level of the
page. Owners beside the main one appear as a folder of their own with the
ids `<profile>/<id>`.

## 8. History

`h:<address>` `{t: title, n: visits, vt: [visit times]}`. Read-only for this app,
which keeps the title and the last visit of the newest 3000 pages per profile.

## 9. Devices and sent tabs

- `dev:<device>` `{n: name, k: "mac" or "phone", f: ["send"], s: "yyyymmdd", o}` in
  `app`. This phone renews its own once a day.
- `tabs:<device>` `{n, k, tabs}` in every profile: makes this phone a target
  there. `tabs` stays empty; the app does not publish its own open pages.
- `send:<uuid>` `{u, t, to, from, at}` in a profile both sides know. The receiver
  deletes it. A sender takes back its own after seven days.

## 10. Edits

Every edit starts from the record as it is and writes only what changes.

- **Add a pinned tab**: last row of the space (`pinrow` 1), or last tab of a
  folder. Tiles, rows and folders share one line of positions; neighbours are
  renumbered only where there is no room.
- **Add a normal tab**: first open tab, if the profile syncs them. Otherwise it
  is pinned, and the app says so.
- **Save a group**: a new folder after all others (`pin:g:` with a position, no
  `pord:g:`) and its tabs as pinned ones. A normal group is an `otab:g:` record
  whose tabs come before all other open tabs; it needs the profile to sync them,
  or the group is pinned. `c` and `i` are `null`. Keys are `g-` and `tab-` plus the
  app's id without dashes, so a second try changes nothing twice.
- **Save a split**: its tabs one after the other. Ardia keeps splits on the
  computer they were made on.
- **Pin** keeps the key, so the desktop pins the tab it has open.
- **Move** out of a folder makes a row. **Rename** sets `t`; `null` shows the
  page's title again. An open tab has no name of its own.
- **Delete** also removes the tab's `pinrow`, `pinn:t`, `tilefold` and `pgh`.
- A bookmark that moves to another owner takes its subtree along. Roots can't be
  moved or deleted.
- **Leaving** deletes this phone's `dev:` and `tabs:` records, then the local copy.
