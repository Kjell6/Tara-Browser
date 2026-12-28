# Play Store setup for the Support tips (Android)

**Status, 28 December 2026:** the payments profile is linked, version code 19
is on the internal test track (nowhere else), and the six products below exist
and are active. The purchase flow was tested with version code 19 and Play's
test cards on an emulator (section 5): prices, approved, declined, cancelled
and pending tips, icon change, reinstall and refund all behaved as described.

Everything here happens in Google Play Console, and only after the maintainer's
go. The app never creates, uploads or publishes products. Without active
products a debug build shows the stand-in price tiles and a release build shows
"Tips can't be loaded right now."

## 1. Prerequisites (done)

1. **Payments profile.** Linked to the Play developer account by the
   maintainer. It can be linked only once and never changed or unlinked.
2. **An uploaded build that contains the Billing Library.** Version code 19
   (2.1.1, this branch) was published to internal testing for this. **The number
   is used up, so the next production release needs at least 20.**

Sources: [getting ready](https://developer.android.com/google/play/billing/getting-ready)
and [link a payments profile](https://support.google.com/googleplay/android-developer/answer/3092739).

## 2. The six one-time products (created and active)

How they were created, in case one has to be added: select the Tara Browser app (`de.kjell.zencompanion`) in Play Console and
go to **Monetize with Play → Products → One-time products → Create one-time
product**.

One product per row, exactly with these IDs, names and prices, purchase option
ID `buy`, type "Buy":

| Product ID | Title | Price (EUR) | Description |
|---|---|---|---|
| `de.kjell.zencompanion.tip.1` | Small Tip | 1.99 € | A one-time tip. Unlocks the supporter app icons. |
| `de.kjell.zencompanion.tip.2` | Nice Tip | 3.99 € | A one-time tip. Unlocks the supporter app icons. |
| `de.kjell.zencompanion.tip.3` | Kind Tip | 6.99 € | A one-time tip. Unlocks the supporter app icons. |
| `de.kjell.zencompanion.tip.4` | Big Tip | 14.99 € | A one-time tip. Unlocks the supporter app icons. |
| `de.kjell.zencompanion.tip.5` | Generous Tip | 29.99 € | A one-time tip. Unlocks the supporter app icons. |
| `de.kjell.zencompanion.tip.6` | Huge Tip | 49.99 € | A one-time tip. Unlocks the supporter app icons. |

Rules that matter:

- Enter the IDs exactly as above. Play product IDs cannot be changed or reused
  after creation and must not start with `android.test`.
- Leave **Multi-quantity** off. The app shows one tip at a time and treats every
  tip as owned for good; it never consumes a purchase.
- The table shows what a buyer in Germany pays, including VAT. Play's bulk price
  dialog adds the tax on top of the amount entered (1.99 became 2.39 €), so
  enter the net amounts: 1.67, 3.35, 5.87, 12.60, 25.20 and 42.01. Play converts
  and rounds the other countries itself, so some differ slightly (Italy 4.09 €
  for the second tip, the US $1.79 to $44.99). The app displays the formatted
  price Play returns (`ProductDetails`), not a hard-coded amount.
- Save and then **Activate** each product. Only active products can be queried
  and bought, and their names and formatted prices come from Play Console, not
  from the app (`TipProducts.defaultName` is only a fallback for an empty name,
  and the € amounts in the app exist only in debug builds).
- The six products use the same IDs as on iOS; they are separate store products
  on Play.

## 3. Add license testers

In Play Console go to **Manage account → Play apps settings → Monetization
settings → License testing** and add the Google account used on the test device
(email list or Google Group), then save. The list "interne Tester" is ticked
there since 28 December 2026. The account that owns the Play Console needs the
entry too: without it, the purchase dialog offered the real card. **Only buy
when the dialog says "This is a test order, you will not be charged."** The
account must be the one signed in to the Play Store on the test device.

A license tester account:

- can buy the products without a real charge, with test payment cards shown in
  the purchase dialog ("Test instrument, always approves", "Test instrument,
  always declines", slow test cards that approve/decline after a few minutes, and a
  test card that approves then charges back);
- can bypass Play's "app must be uploaded/signed" check for sideloaded debug
  builds, as long as the package name is `de.kjell.zencompanion` and the device
  is signed in to the Play Store with that tester account. This is the quickest
  way to check the real purchase flow on a debug build;
- can install an internal test-track build from Play (see below), which is the
  realistic path for testing reinstall/restore and the signed release build.

Note: for purchases made by license testers, Play automatically refunds a
purchase after **3 minutes** if the app does not acknowledge it. A production
purchase has 3 days. This makes acknowledgement easy to verify in Play Console
Orders.

## 4. Test track and the existing emulators

1. Build the signed bundle (`cd android && ./gradlew bundleRelease`; needs
   `android/keystore.properties`) with a version code above the latest Play
   release (`docs/release.md`; version bumps are maintainer-only).
2. Play Console → **Test and release → Testing → Internal testing**. Create an
   internal test release, upload the AAB, review and roll it out. Add the
   license tester email list under **Testers**, save and copy the opt-in link.
   The first internal release can take a little while to appear. This upload is
   also the prerequisite that enables product configuration (section 1).
3. On the test device, open the opt-in link with the license tester Google
   account, install Tara Browser from the Play Store link, and keep that same
   account signed in to the Play Store app. Play uses the account that
   downloaded the app (if several accounts are present), so check the account
   in the purchase dialog.
4. **Using an emulator instead of a phone:** one of the existing AVDs already
   has the Play Store: **Galaxy_S25_API_34** (`google_apis_playstore` image,
   `PlayStore.enabled=true`). It can run the real Play purchase flow with a
   license tester account signed in to the Play Store — no phone and no new AVD
   needed. `PB_Test_Pixel8` runs the same image: although its config says
   `PlayStore.enabled=no`, the Play Store opens there and offers the sign-in
   (tried on 27 December 2026). Install the internal test build from the Play
   Store on the emulator (same license tester account), or sideload the debug
   APK with the license tester account signed in for the quicker local check.
   Google's guide speaks of hardware devices, but Play accepts test purchases
   on `PB_Test_Pixel8` too. If the store page stays at "Removing your account
   from the beta test program" without an Install button, download the "signed,
   universal APK" of the version from Play Console → App bundle explorer →
   Downloads and install it with `adb install`; it is the same build. A license tester is
   not charged with the test instruments; look for the test notice in the
   purchase dialog before confirming.
5. For the quick debug-build check, sideload
   `android/app/build/outputs/apk/debug/app-debug.apk` on a device or the
   emulator signed in to the Play Store as a license tester instead.
   After creating/activating products, if they do not appear yet, close/reopen
   the app or clear the Play Store cache; activation can take a moment to reach
   the device.

## 5. Manual test script

Open **Settings → Support Tara Browser** on a build with the real products
loaded. The six tiles must show the Play names and localized prices (no
"preview" IDs).

The first paid tip unlocks the icons on that device for good, and clearing the
app's storage alone does not lock them again: the launch check finds the tip on
the Google account. So run the checks that expect locked icons (1, 3, 4, 5)
**before** the approved purchase (2). To repeat them later, refund and revoke
every test tip first, then clear the app's storage. In 5, start with the card
that declines; the one that approves unlocks the icons.

1. **Product query:** the six tiles appear from Play. "Try Again" reloads them;
   with airplane mode on and the Play Store cache cleared, a release build shows "Tips can't be loaded right
   now." instead of any debug prices.
2. **Approved purchase:** tap a tile, choose "Test instrument, always approves".
   Expected: "Thank you!", all lock badges gone, the chosen icon can be applied,
   the bought tier shows "Given" and is disabled. In Play Console → Order
   management the order appears; it is not auto-refunded after the 3-minute
   license-tester acknowledgement window (an unacknowledged test purchase is
   refunded automatically after 3 minutes).
3. **Declined payment:** tap a tile, choose "Test instrument, always declines".
   Expected: Play reports the declined payment, still locked, no order granted.
   The app adds an orange notice unless Play reports the sheet as cancelled.
4. **Cancel:** open the Play sheet and dismiss it. Expected: nothing changes,
   no notice.
5. **Pending payment:** use "Slow test card, approves after a few minutes".
   Expected: the page shows "Your tip is waiting for approval…", icons stay
   locked. When it approves, the app unlocks if running (Play calls the
   purchase listener again). Tapping the same tile while it is pending must not
   unlock anything. If the app is backgrounded, coming back to the
   foreground runs the purchase query; after a cold start the launch query also
   finds it. With "Slow test card, declines after a few minutes" the icons stay
   locked and no order is granted.
6. **Already owned:** after buying one tier, its tile is "Given" and tapping it
   does nothing; buying a different tier still works. Owning any tier keeps
   "Thank you!" and unlocks all icons.
7. **Restore after reinstall or on a new device:** after a successful purchase,
   clear the app's storage (or uninstall and reinstall, or install on a second
   device signed in with the same license tester Google account). The launch
   check queries owned one-time purchases and unlocks the icons without asking
   for another tip; the bought tier shows "Given". This works because the tips
   are non-consumable and stay owned on the Google account.
   To exercise the **Restore** button itself: start once offline so the launch
   query cannot run, then go online and tap "Restore" – it queries the same
   owned purchases and unlocks them. With no owned tip it shows "No earlier tip
   was found on this Google account." Do not clear the Play Store's own
   storage for this: Play then reports no purchases until it has synced again
   (opening Budget & history in the Play Store does that).
8. **Refund / chargeback:** refund and revoke a test purchase in **Play Console
   → Order management** (or use the "approves then charges back" test card).
   Expected, by design: the device that already unlocked the icons keeps them
   (the local flag is one-way, like iOS). After clearing app storage or
   reinstalling, the revoked tip is no longer owned, so if no other owned tip
   remains the icons are locked again. The refunded tier loses "Given" with the
   next purchase query (coming back to the app or opening the page) and can be
   bought again; Play itself can take a moment to drop the revoked purchase.
9. **Icon change:** with a tip owned, swipe to another icon and tap "Use This
   Icon"; the app stays open. After going Home, the launcher icon switches
   within seconds and survives an app restart; open tabs are still there.
   "Classic" is always free and can always be chosen back. Check dark mode too.

Debug builds only: when products cannot be loaded, six stand-in tiles
(1,99 € … 49,99 €) unlock the icons locally for trying the page, and an
unlocked debug build shows "Reset (debug)". The release variant has no preview
prices and no reset link; verify that in the built release APK/AAB before
shipping.

## What is only testable after the Play Console setup

- Loading the six real products with their Play-localized names/prices/offer
  token, and launching the real Play purchase sheet.
- Purchase approval, acknowledgement (3-minute tester refund / 3-day
  production window), declined card, cancel, pending approval/decline, and the
  "already owned" path.
- Restore from the Google account after clearing storage, reinstalling or on a
  second device, and refund/chargeback behavior.
- Release builds showing real prices (instead of the unavailable/retry state).

Before that setup, `SupporterStoreTests` cover the store rules,
`PlayTipBillingTests` run the real billing code against a scripted Play client
(outcomes, acknowledgement, pending, already owned, connection), and debug builds cover the Support page, icon carousel, icon switching, dark
mode and the local unlock; they cannot prove the Play-side calls above.
