# Supporter app icons (iOS, Android)

The extra app icons on the Support page (Settings → Support Tara Browser). Any
tip unlocks all of them. iOS offers tips from iOS 18 on; Android offers them
through Google Play Billing.

## Where things live

| What | iOS | Android |
|---|---|---|
| Icon artwork, one Icon Composer bundle each | `ios/AppIcons/<Name>.icon` | reads the same `Art.png` / `Art-dark.png` |
| Picture shown in the carousel (generated) | `ios/ZenCompanion/Supporter/IconPreviews.xcassets/<Name>.imageset` | `android/app/src/main/res/drawable-nodpi/icon_preview_<id>.webp` (and `-night-nodpi`) |
| Launcher icon (generated) | Icon Composer bundle above | `android/app/src/main/res/drawable-xxxhdpi/ic_launcher_<id>_foreground.png` (and `-night-xxxhdpi`), `mipmap-anydpi-v26/ic_launcher_<id>.xml`, `values*/supporter_icon_colors.xml` |
| List, order and titles | `AppIconChoice.extras` in `ios/ZenCompanion/Supporter/AppIconChoice.swift` | `AppIconChoice.extras` in `android/app/src/main/java/de/kjell/zencompanion/supporter/AppIconChoice.kt` |
| Which icons a build carries | `ASSETCATALOG_COMPILER_ALTERNATE_APPICON_NAMES` in `ios/project.yml` | one `<activity-alias>` per icon in `android/app/src/main/AndroidManifest.xml` |
| Icon script | `cd ios && swift scripts/make-icon-previews.swift` | `python3 android/scripts/make-supporter-icons.py` |

Every name starts with `AppIcon`, for example `AppIconGlow`; the Android choice
id is the lowercase name (`glow`). The primary icon is `ios/AppIcon.icon`
(`AppIconDefault` for its carousel picture); Android keeps its existing
adaptive vector icon for `classic`.

Each bundle holds one finished, fully opaque 1024 × 1024 picture,
`Assets/Art.png`, with no glass effects of its own. iOS rounds the corners
itself, so the picture must fill the whole square: pictures exported with
their own rounded, transparent corners leave a light rim on the Home Screen.
For those, the corners and the outer 10 px were filled with the picture's own
edge colours.

Icons with a light background also have a Dark Mode picture,
`Assets/Art-dark.png`, with its own dark fill. In `icon.json` the layer then
lists both pictures under `image-name-specializations` (the plain one with no
`appearance`, the dark one with `"appearance": "dark"`) and has no
`image-name`: with `image-name` set, Icon Composer ignores the dark one. Plain
is only the primary icon's green, as a picture of its own: iOS darkens an
icon's background fill in Dark Mode, but not an opaque picture. The preview
script exports a light and a dark carousel picture for every icon.

On Android the icon script builds the launcher adaptive icon from the same
artwork: the art is placed in the centre 72 dp of the 108 dp foreground layer
with a background sampled from the artwork's edge, so the launcher mask crops
it the same way iOS crops the square. The in-app carousel uses the iOS
previews converted to WebP.

## Swap an icon's artwork

Run the commands from the repository root.

1. Save the new square 1024 × 1024 PNG over
   `ios/AppIcons/<Name>.icon/Assets/Art.png` (or change the bundle in Icon
   Composer). It must have no transparent corners; extend the background
   into them first. If the icon has a Dark Mode picture (ASCII, Halftone,
   Spray, Glow), replace `Assets/Art-dark.png` the same way, or the old dark
   artwork stays.
2. `(cd ios && swift scripts/make-icon-previews.swift)`
3. `python3 android/scripts/make-supporter-icons.py`

## Add an icon

1. Copy an existing bundle to `ios/AppIcons/AppIcon<Name>.icon` and swap its
   artwork as above.
2. Add `extra("AppIcon<Name>", "<Title>")` to `AppIconChoice.extras` on iOS.
3. Add `AppIcon<Name>` to `ASSETCATALOG_COMPILER_ALTERNATE_APPICON_NAMES` in
   `ios/project.yml`.
4. `(cd ios && xcodegen)` (a new file), then run `SupporterStoreTests`: they fail
   when the list, `project.yml` and the pictures disagree.
5. Add the lowercase id to `AppIconChoice.extras` on Android, and a matching
   `<activity-alias>` (`.Launcher<Name>`, disabled by default, same icon as
   the other aliases) to `android/app/src/main/AndroidManifest.xml`.
6. Add the id and bundle name to `EXTRAS` in
   `android/scripts/make-supporter-icons.py`, run it, then run the Android
   `SupporterStoreTests`: they fail when the catalog, manifest, generated
   icons or pictures disagree.

To remove one, undo those steps and run the preview and icon scripts again.

## Behaviour worth knowing

- iOS: Tips are consumables, so any amount can be given again. The unlock is
  a flag on the device. Finished tips stay in the Apple purchase history
  (`SKIncludeConsumableInAppPurchaseHistory`), so Restore finds an earlier tip
  on a new phone or after a reinstall. That needs iOS 18, so the Support row
  is hidden on iOS 17 (`SupporterStore.isAvailable`); the rest of the app
  still runs there.
- Android: Tips are non-consumable one-time products, so each tier can be
  given once per Google account; any one unlocks all icons. They stay owned
  on the Google account, so Restore (and the check at every launch) finds an
  earlier tip on a new phone or after a reinstall without a server of our
  own. Play Billing 8 removed the old purchase-history query. The chosen icon
  switches between launcher activity-aliases (`LauncherDefault`,
  `LauncherHalftone`, …), which Android keeps per app; the app also stores
  the choice. The switch happens as the app is left, never while it is open:
  Android removes the task of an app whose launcher alias gets disabled. That
  same step puts the icon back if an update reset the aliases.
- A refunded tip does not lock the icons again on a device that already
  unlocked them. Restore on a new phone or after a reinstall skips refunded
  tips, so a refunded tip alone does not unlock them there.

## Before release

- App Store Connect: six consumable in-app purchases
  `de.kjell.zencompanion.tip.1` … `.tip.6` (Small, Nice, Kind, Big, Generous,
  Huge Tip). Their names and prices come from App Store Connect;
  `ios/Config/Tips.storekit` mirrors them for local testing only.
- Google Play Console: six active one-time products (not consumed) with the
  same ids `de.kjell.zencompanion.tip.1` … `.tip.6`, named Small, Nice, Kind,
  Big, Generous and Huge Tip at 1.99 / 3.99 / 6.99 / 14.99 / 29.99 / 49.99 €.
  Step-by-step setup and the purchase/restore test script:
  `docs/play-support-setup.md`.
- Debug-only extras never ship: the price preview shown when the products
  cannot load, and the "Reset (debug)" link. Both live only in
  `android/app/src/debug/.../SupporterDebug.kt`; the release variant has none
  of it. On iOS they come from the same `#if DEBUG` guards.
