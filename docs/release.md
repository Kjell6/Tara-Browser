# Releases

Store releases happen only when the maintainer says "go" for that release.
This file records **what is currently shipped, how to check it, and how a
release is shipped**, so any agent can answer "what does TestFlight have?"
without guessing.

## Current state

| Platform | Channel     | Version | Last build |
| -------- | ----------- | ------- | ---------- |
| iOS      | App Store   | 2.1     | 2 (live) |
| iOS      | App Store   | 2.2     | 1 (waiting for review) |
| iOS      | TestFlight  | 2.2     | 1          |
| Android  | Google Play | 2.2     | 20 (submitted for review) |

Keep this table current when a build ships. iOS is the only platform using
TestFlight; Android goes straight to Google Play production.

## Where the version lives

`ios/project.yml` is the source of truth: `MARKETING_VERSION` is the marketing
version, `CURRENT_PROJECT_VERSION` the last known build. Both are mirrored into
`ios/ZenCompanion.xcodeproj/project.pbxproj` — keep the two in sync (edit the
pbxproj values by hand; a full `xcodegen` run rewrites every object id).

The upload script asks App Store Connect for the next free build number and
passes both values to `xcodebuild` as overrides, so a stale committed build
number cannot collide. A stale marketing version, though, silently proposes the
wrong release: if a dry run offers a version other than the one in the table
above, fix the repo instead of passing an override.

## Release checks

Before a release, run `scripts/test --full` from the repository root for both
unit suites and all iOS interaction tests. The default `scripts/test` skips
the iOS interaction tests.

### Update checks before submission

The agent preparing the release runs the update checks for each platform and
reports the results before submission. Identify the last live version and build
for that platform independently. Record the source revisions, device, build
configuration, and what survived the update. A clean install or a restart on
the same version cannot exercise an upgrade.

For iOS, use a dedicated simulator. Build the previous iOS release tag and the
candidate in Release configuration with their shipped build numbers. Install
the older build, finish onboarding, open two identifiable tabs and change a
persistent setting. Install the candidate over it with the same bundle ID,
without uninstalling or clearing data. Check launch, dismiss any update sheet,
verify the tabs and setting, then cold-launch again. Check for crash reports.
Keep the App Store to TestFlight device check in step 2 separate. Report any
unavailable check explicitly. Never overwrite the maintainer’s everyday data.

For Android, run the signed bundle checks in step 3. Investigate launch failures
or lost state before proceeding. Record skipped tests and their reasons. Run
PageTranslationOnMacTests on a Mac with German and English installed because
the simulator cannot run Apple's translation service.

## Shipping a store release

The rules, set by the maintainer: a release uploads **only the build, the
What's New text and the App Review Information notes** from
`docs/app-review-notes.txt`, nothing else (no name, description, keywords,
URLs, screenshots or other review details). It is submitted for review at once
and goes to **100 % of users right after approval**: no phased release, no
staged rollout, no testing-track detour. Store-listing changes stay manual, in
the consoles.

The scripts live outside the repo, next to the credentials, like
`testflight.sh`:

| Script | Credentials |
| ------ | ----------- |
| `~/.appstoreconnect/appstore_release.py` | `~/.appstoreconnect/` (API key, role App Manager) |
| `~/.play-publisher/play_release.py` | `~/.play-publisher/service-account.json` (Play release rights only, no store presence) |

Both take a snapshot of the store metadata before and after their writes and
stop before submitting if anything besides the build, What's New, the App
Review notes and the release settings changed. Every write is appended to
`release-log.txt` next to each script. Run every step with `--dry-run` first.

`appstore_release.py submit` reads `docs/app-review-notes.txt` (or
`--review-notes FILE`) and writes it to the version's App Review Information;
its attachment is left untouched. Edit the notes in that file, not only in App
Store Connect; `appstore_release.py status` checks whether the live notes
match it.

For iOS 2.2, pass `--keep-review-notes` on both submit commands below. This skips
reading the local notes and leaves App Review information as Apple carried it forward.

The app has notes of its own: the What's New sheet, once after an update
(`WhatsNewRelease` in `ios/ZenCompanion/App/WhatsNew.swift`; in
`android/.../data/WhatsNew.kt` with its `whats_new_*` strings). For a release
with news, replace the content and set its version there first; the maintainer
approves the texts. Without news, leave it: readers who have seen it see
nothing. The sheet itself needs no change:

- Big changes are `features`, one card each: title, up to two sentences, a
  background tint and a scene. A new scene is a case of `WhatsNewScene`, drawn
  in `WhatsNewSceneView` (`WhatsNewScenes.swift`, `WhatsNewScenes.kt`) on a
  canvas of 400 x 620. No `placeholder` scene may be left in a release.
- Small changes are `items`, rows on the last page: symbol, title, one line.
  A release with small changes alone has `items` and no `features`.
- `isAvailable` leaves out what a device cannot use.

Steps, from the main checkout (it has `android/keystore.properties`), on a clean, tagged `main`:

1. Write the notes: App Store What's New (at most 4000 characters) and Play
   release notes (at most 500), English only.
2. iOS: upload the build, then attach, set What's New and submit. Before
   submitting, install the App Store version on a device, update it to the
   TestFlight build and check that it starts with its tabs and settings.

   ```sh
   cd ios && ~/.appstoreconnect/testflight.sh          # prints the build number
   ~/.appstoreconnect/appstore_release.py submit de.kjell.zencompanion <version> \
       --build <number> --whats-new <notes-file> --dry-run
   ~/.appstoreconnect/appstore_release.py submit de.kjell.zencompanion <version> \
       --build <number> --whats-new <notes-file>
   ```

3. Android: build the signed bundle, run the update test on it, then release
   it to production. The update test installs the exact bundle over the APKs
   of the last two releases on a booted emulator and fails if it does not
   start (2.1 crashed at launch in the release build only). Then, by hand on
   that emulator: a used install of the last release (tabs, a changed
   setting) updated to the bundle keeps its tabs and setting, and every home
   screen widget draws and opens the app.

   ```sh
   cd android && ./gradlew bundleRelease
   scripts/update-test.sh
   ~/.play-publisher/play_release.py release --aab app/build/outputs/bundle/release/app-release.aab \
       --notes <notes-file> --name <version> --dry-run
   ~/.play-publisher/play_release.py release --aab app/build/outputs/bundle/release/app-release.aab \
       --notes <notes-file> --name <version>
   ```

4. GitHub: create the release with its notes, then attach the APK:

   ```sh
   gh release create v<version> --title <version> --notes-file <github-notes>
   android/scripts/upload-release-apk.sh v<version>
   ```

5. Update the table above.

Android brings its own browser engine, Mozilla's GeckoView, pinned to one version
in `android/app/build.gradle.kts`. It gets no security fixes by itself: raise the
version with every release and at least once a month. The app reaches into
package-private parts of it (`android/app/src/main/java/org/mozilla/geckoview`)
and into its own modules (`android/app/src/main/assets/gecko`), so go through
`docs/android-engine.md` after each new version.

Check without changing anything: `appstore_release.py status de.kjell.zencompanion <version>`
and `play_release.py status`.

## Shipping an iOS build to TestFlight

The pipeline lives outside this repo, on the maintainer's machine:

```sh
cd ios
~/.appstoreconnect/testflight.sh --dry-run   # app, version, next build number, group
~/.appstoreconnect/testflight.sh
```

The script archives, exports, uploads, waits for Apple's processing to reach
`VALID` and assigns the build to the beta group. Apple processing takes roughly
2–15 minutes. It refuses to run on an unclean working tree; commit the work
first (or pass `--dirty` only when the maintainer explicitly wants the working
state on a device).

## Demo access for App Review and Play

Reviewers cannot sign in with a Mozilla account that holds Zen data, so the app
has a hidden sample-data mode. Checked on a fresh install on both platforms
before 2.0:

1. Go through the welcome screens; on "Bring your tabs from your computer"
   tap "Skip" below the connection button.
2. Open the spaces panel. iOS: open the tab overview, then tap the laptop
   icon at the bottom right. Android: the panel
   opens by itself after "Start browsing"; otherwise tap the handle on the
   right edge of the tab overview ("Show spaces").
3. Tap the bold text **"Spaces from your computer appear here"** five times within two
   seconds. Taps anywhere else do not count. Sample spaces appear, and
   Settings → Desktop Sync says "Sample data".
4. To leave: gear icon → Settings → Desktop Sync → "Exit sample data" at the end
   of the page.

Before each store submission, check that `docs/app-review-notes.txt` (uploaded
to App Review Information → Notes by `appstore_release.py submit`) and the Play
Console app-access instructions still match these steps. The file also
explains sign-in under Guideline 4.8 and the trademark disclaimer; keep those
parts verbatim. The background audio section
(Guideline 2.5.4) stays too: App Review asked twice for the steps and for a
screen recording in App Review Information. The script does not upload that
recording; check in App Store Connect that it is attached.

## Checking what is actually live

```sh
~/.appstoreconnect/asc.py builds 6804470330 1.6   # builds for a version, with state
~/.appstoreconnect/asc.py testers fa681e68-7a0f-4743-a085-7de203781a66   # group Internal
```

`6804470330` is the App Store Connect app id of Tara Browser
(`de.kjell.zencompanion`). Use `asc.py apps` when it is unknown.

## Default browser on iOS

Apple granted `com.apple.developer.web-browser` for `de.kjell.zencompanion` on
2026-12-16, and builds sign with it. What it allows and forbids:
[pending-approvals.md](pending-approvals.md).

Tara Browser's own link form works today, without the entitlement:
`tara://open?url=<percent-encoded address>`, e.g.
`tara://open?url=https%3A%2F%2Fexample.com%2Fpage`. In Shortcuts, use an
"Open URLs" action whose URL is `tara://open?url=` followed by the
URL-encoded address. The older `zsync://open?url=` form shipped in v1.6 and
must keep working for existing Shortcuts; both schemes are listed in
`ownLinkSchemes` (iOS) and `OWN_LINK_SCHEMES` (Android). Nothing else is accepted: another host or path, a missing
or extra parameter, and any target that is not `http`/`https` with a host are
ignored silently.

Apple's requirements for default-browser apps, to keep meeting:

- **A text field for a URL on launch, or search tools.** The app opens on the
  home screen, whose action bar has a search field, signed in or out.
- **Navigate directly to the URL it is given.** An `http`/`https` link arriving
  through `onOpenURL` becomes a normal page in the in-app browser. A link the
  app itself sends out is recognised when iOS hands it back and opens in-app.
- **No redirects to unexpected locations.** Only `http`/`https` links are
  accepted and opened like a typed address. The one change is the reader's own
  choice: with HTTPS-only mode on, an `http` link is loaded over HTTPS.

Settings → Default browser opens the system's Default Apps page, before iOS 18.3
the app's own page in Settings. The row is gone while Tara Browser is known to be
the default. That is a remembered answer, because `UIApplication.isDefault`
answers only about four times a year (`DefaultBrowser`): the app asks after the
reader was on that page and takes an arriving web link as a "yes". So the row
can stay away for up to 120 days after switching to another browser, and before
iOS 18.2, where there is nothing to ask, it goes with the first link.

## Password manager and passkeys in the browser

Site-matched password suggestions and passkeys in the mini-browser depend on two
outside approvals: Apple's default-browser entitlement (granted) and Google
Password Manager privileged-browser access (pending). Status, dates and the
remaining steps: [pending-approvals.md](pending-approvals.md).

## Related

- Signing: the team id is in `ios/Config/Signing.xcconfig`, so a fresh worktree can
  build for a device. A gitignored `ios/Config/Team.local.xcconfig` overrides
  it (see the `.example` next to it).
- Waiting is not a step: the upload script blocks until the build is assigned,
  so there is no need to poll App Store Connect afterwards.

## 2.2 upgrade results (2026-12-31)

- iOS 27 simulator, iPhone 17, Release builds from v2.1 (2) and b5cab036d
  (2.2 build 1). Both test tabs and Bing survived installation and cold launch.
  The automation replayed the last link on launch, adding another copy of the
  second tab. The update sheet completed. No new crash report. The physical
  App Store to TestFlight transition was not tested. All three simulator skips
  passed on the Mac with German and English installed.
- Android 14, signed 2.2 (20) bundle, SHA-256
  `5b44c4e90d423813b1ed686332bd90dfd04192440133569a7a00ab20e4272663`.
  The universal APK started fresh, over 2.0, over 2.1, over 2.1.1 and after the
  2.0 → 2.1 → 2.1.1 → 2.2 chain. Only the old 2.1 build crashed (WorkDatabase).
  A used 2.1.1 install kept both tabs and Bing. All five widgets placed before
  the update rendered and opened Tara Browser. Space and Spaces were exercised
  with sample data added after the update. The empty single-space widget
  displays a message without a tap action.
