# AGENTS.md

Tara Browser syncs Zen Browser spaces, tabs and essentials: SwiftUI in `ios/`,
Kotlin/Compose in `android/`. `shared/contract/` is the sync contract — spec and
golden JSON only, never code.

The app is called Tara Browser (formerly Z-Sync). The rename is visual only:
user-facing text says Tara Browser in full sentences and wherever the app is
introduced, and just "Tara" in short labels and titles ("Tara Bookmarks"), on
the home screen/launcher and next to system UI that already says "Tara". But
everything that could change behavior keeps the old name: the
`zencompanion` bundle/package ids, `CFBundleName`, the `Z-Sync/1.0` User-Agent
sent to Mozilla, the `zsync://` link scheme (shipped; `tara://` is accepted
alongside it), `ZSYNC_*` env vars, the `zsync-` content-rule-list ids and
build tooling. The GitHub repo is `Kjell6/Tara-Browser` (renamed from
`Kjell6/Z-Sync`, which redirects; never create a new repo of that name) and
release APKs are `Tara-Browser-<version>.apk`, signed with the same key.

## Rules

- Platform parity: a feature change lands on iOS and Android in the same piece
  of work.
- English only, no localizations.
- UI proposals (HTML pages, mockups) must look like the real, current app.
- Store releases only on the maintainer's explicit go for that release, with
  the scripts in `docs/release.md` (they upload the build, What's New
  and the App Review notes, nothing else). Never keystores, `.p8` files or store credentials in git.
- `ios/ZenCompanion.xcodeproj` is hand-maintained: `xcodegen` only when files or
  targets change.

## Desktop browsers

The app syncs with one desktop browser at a time, today Zen or Ardia, more may
follow. Screens never talk to a browser's sync directly, only to
`DesktopSyncProvider`. A new browser is a case in `DesktopBrowser` plus its own
provider and setup page; the compiler then names every place that needs an
answer. So no `if browser == ...` in a screen: add a property to
`DesktopBrowser` or a text to `DesktopSyncText`, with every browser listed.
A feature a browser may lack ("Send to Device") is such a property, and the
screens hide it where the answer is no. Signing out and cleaning up belong to
the provider (`end`, `clearLeftovers`), not to the app's sign-out code.

## Page menu

The three-dots menu is drawn from `PageMenuLayout`, which the reader can
rearrange in Settings. A new control goes into `PageMenuItem` and the standard
layout, never straight into the menu's view: it then shows for everyone, also in
a rearranged menu. Steps and rules: `docs/page-menu.md`.

## Tara and Tara Test

The maintainer has two apps on the iPhone. **Tara** is the everyday browser and
always the latest main. **Tara Test** (build configuration `TaraTest`) is the
branch being tried out: an app of its own that shares nothing with Tara. A
branch goes to Tara Test only; once it is merged, main goes to Tara. Never
delete or reset Tara's data.

Tara Test starts every installation from the same filled state, so trying
something out needs no preparation. A new feature that shows or keeps something
adds an example there (`TaraTest.swift`). Restoring it must never change
anything in a real Zen or Ardia account.

`scripts/tara-test` builds the branch once and puts it on the iPhone. All
finished builds stay in `~/Tara Test Builds`, and the maintainer switches between
them from the test label in the tab switcher. Merged and abandoned builds go by
themselves.

Passkeys and the default browser work in Tara only: Apple's approval covers no
other app.

This is a testing tool, so it has no Android counterpart; Android is tried out
on the emulator.

## Test label

Every Tara Test build and every branch build for the emulator shows in the tab
switcher which feature it is for: `TEST_LABEL = Tab Groups` in
`test-label.xcconfig` at the repo root (gitignored). Always the overall feature
in one to three words, never the detail being worked on: "Tab Groups", not "Tab
Groups Animation".

## Android emulator

The maintainer gets a release-like build on the emulator, never a debug build:
debug starts more than twice as slowly. It has the same app id and the debug
key, so it installs over what is there and keeps the data.

    scripts/android-emulator --abi arm64-v8a --install emulator-5554

`--install` builds once and installs when that device is free; a newer request
replaces an older one that has not installed yet. Without `--install` it only
builds. Use `--abi all` for an APK that also runs on an x86_64 emulator. Debug
builds remain for debugging and store screenshots.

## Testing

During development, target the relevant tests. Once the work is complete,
run the following from the repo root, choosing one command:

- `scripts/test` runs both unit suites and the JavaScript tests for ordinary
  changes.
- `scripts/test --full` also runs every UI test of both platforms. Use it for
  changes that can affect the tested interactions (including split view, tab
  groups, navigation, gestures and their underlying logic) and before releases.

For platform-only checks use `scripts/test ios`, `scripts/test ios --full`,
`scripts/test android`, `scripts/test android --full` or `scripts/test js`.
Android unit tests run on the JVM without an emulator. The Android UI tests
(`android/uitests`) need a running one and drive a release-like build with an
app id of its own there, so the installed app keeps its data; screenshots of
failed tests are in `android/uitests/build/outputs`. No other tool may drive
that emulator meanwhile.

The runner reserves worktree outputs, limits build workers and reuses a
dedicated iPhone 17 simulator, shutting it down after each run. Keep manual
testing on other devices. Xcode reports stalled tests as failures after a
default allowance of 5 minutes per test (10 minutes in full runs for the longer
UI flows). Avoid parallel manual runs.
After the main suite passes, the runner runs the WebKit process recovery
test in a fresh test host using the same build. Its failure fails the run.
The unfiltered ZenCompanion scheme still includes all UI tests.

## Shared jobs

`scripts/tara_jobs.py` shows the live Tara jobs on this Mac, the host load and
the reserved resources. It makes no model call. Run it before starting another
build, test or device job, and decide from the load and running jobs whether
parallel work makes sense; there is no fixed number of parallel builds.

Heavy commands that target a worktree output or a device reserve their
resources through the same queue:

    scripts/tara_jobs.py --label "Android build" --output android -- \
        android/gradlew -p android assembleEmulator -Pabi=arm64-v8a
    scripts/tara_jobs.py --label "iPhone UI" --device <simulator-UUID> -- xcodebuild ...

`scripts/test` and `scripts/tara-test` already do this, and
`scripts/android-emulator` does it for the emulator build and install. Never
target a device or shared build output another job lists as used, and never
remove job files or lock files by hand.

Wait limits and load ceilings can be passed to the job:

- `TARA_WAIT_SECONDS` ends waiting after the given seconds (default 900) with
  exit code 75 and the job that blocked it. Check `scripts/tara_jobs.py`, then
  choose another target or start a new wait.
- `TARA_MAX_LOAD` waits while the 1-minute load is above that number; it is
  checked again while waiting. Leave it unset to let the agent decide from the
  overview instead.
- `TARA_AFTER="<job-id> ..."` waits for those jobs to finish first.
- Only one job owns a device or worktree output at a time. Jobs on unrelated
  outputs may run in parallel, and a waiting install does not block a newer
  build, which replaces an older pending install.

## Elsewhere

Versions, upload flow and demo access: `docs/release.md`.
