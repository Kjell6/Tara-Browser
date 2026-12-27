# iOS extension verification

Tested on December 25, 2026 using iOS and iPadOS 27 simulators. Results describe the listed versions. WebKit accepting a package and starting its background page does not certify every feature. In particular, video playback and password vaults were not tested. The network checks below cover four specific requests.

## Store and menu

On the iPhone simulator, the store pages offered Add to Tara for SponsorBlock from Firefox Add-ons and Dark Reader from the Chrome Web Store. The permission sheet listed SponsorBlock’s specific hosts and Dark Reader’s all-sites access. Both were installed together. SponsorBlock opened its welcome page. The Extensions page in More retained the address row and Back returned to the main menu. Dark Reader opened its popup and SponsorBlock opened its options. The latter uses a wide desktop layout. Settings showed both extensions enabled, both store links and local userscripts. The revised screen puts userscripts below the stores and uses a refresh button beside Installed. Daily checks run automatically while the app is in use. Check for updates reported that both extensions were current.

## Concurrent package test

A temporary XCTest installed real packages in an isolated extension controller and opened a simulated HTTPS document through the browser driver. Nine backgrounds started together. Dark Reader added nine style elements to the document. Four packages had no WebKit runtime issues in this sample. The other five started with errors. No third-party packages are checked in.

| Store | Extension | Version | Observed result |
| --- | --- | --- | --- |
| Chrome | Dark Reader | 4.9.138 | Applied styles and opened popup. WebKit lacks fontSettings. |
| Chrome | SponsorBlock | 6.1.6 | Started with an enabled action. |
| Firefox | SponsorBlock | 6.1.7 | Started with an enabled action. Options loaded on iPhone. |
| Firefox | uBlock Origin Lite | 2026.1223.54 | Started with an enabled action. |
| Firefox | Decentraleyes | 3.0.3 | Missing privacy and runtime APIs. |
| Firefox | Ghostery | 10.6.18 | Errors accessing managed storage and initializing telemetry. |
| Firefox | LanguageTool | 11.3.1 | Background syntax and managed storage errors. |
| Firefox | AdGuard | 5.6.4.15 | Missing webNavigation event and unsupported permissions. |
| Chrome | Privacy Badger | 2026.9.15.2 | Invalid WebSocket match pattern and startup errors. |

WebKit refused six Firefox packages requiring a persistent background page. The installer now checks this before saving an extension.

- Dark Reader 4.9.138
- ClearURLs 1.28.0
- uBlock Origin 1.78.2
- Violentmonkey 2.50.0
- Privacy Badger 2026.9.15
- Bitwarden 2026.11.2

## Package integrity

For 18 current Firefox packages and four earlier versions, the downloaded file matched the SHA-256 digest published by Mozilla. Independent checks on macOS verified the COSE signature bytes and the signed file digests. CMS chain validation reported expired certificates on Cookie AutoDelete 3.8.2 and I don't care about cookies 3.5.0. Neither was used in the runtime test.

Tara verifies Mozilla’s ES256 COSE signature, checks the leaf identity against the listing GUID and validates the certificate chain against the bundled production root. The root is the DER representation of [Mozilla’s production AMO certificate](https://github.com/mozilla-firefox/firefox/blob/main/security/manager/ssl/addons-public.pem). The ZIP passed to WebKit contains only verified payload files. Unsupported signing profiles, expired signing certificates and versions outside the supported numeric format are refused. A changed listing slug can interrupt updates. A replacement listing cannot inherit the original extension’s permissions through a changed GUID.

## Live update checks

A separate run installed three earlier signed Mozilla packages, then called the app’s store update check. SponsorBlock 6.1.6 updated to 6.1.7 and uBO Lite 2026.1218.1630 updated to 2026.1223.54. Both replacement backgrounds started. Decentraleyes 3.0.2 kept running with 3.0.3 held for review because of compatibility warnings. Explicit confirmation installed 3.0.3. All three ran alongside Chrome Dark Reader and Privacy Badger. The same runtime errors remained on Decentraleyes and Privacy Badger. Additional host or API permission requests were tested with controlled fixture packages.

## Functional comparison

On December 26, both store builds of uBO Lite 2026.1223.54 stopped all four test connections on the iPadOS 27 simulator. A local page used fetch with omitted credentials in a regular WKWebView with persistent website and extension storage and no Tara filter lists. A local proxy recorded CONNECT attempts without forwarding traffic. Without an extension it saw pagead2.googlesyndication.com, www.google-analytics.com, adservice.google.com, ads.pubmatic.com and example.com. With either build it saw only example.com in four rounds, including after Tara reapplied its empty filter configuration. This checks network connections, not cosmetic filtering or physical devices.

An earlier probe only checked whether fetch resolved. Both original script URLs have uBO Lite redirect rules for local replacements, so success alone cannot establish network access. The earlier Ghostery and AdGuard fetch results remain inconclusive. No conclusion about real YouTube segment skipping, credential autofill, spelling correction or CDN substitution follows from startup alone.

Chrome Bitwarden started with scripting and notification errors. Chrome Privacy Badger started with a WebSocket match pattern error. Their Firefox builds required persistent backgrounds. Chrome Violentmonkey and LanguageTool did not report readiness within the test window. The Chrome download endpoint returned HTTP 204 for the tested ClearURLs and classic uBlock Origin IDs. Both Decentraleyes versions reported missing privacy and runtime APIs.

## Release limits

An update that needs more access waits for approval. A failed startup can restore the old package and its permissions. Extension-owned state modified by the replacement may survive that rollback. Private tabs do not receive the extension controller. Local userscripts remain available separately for scripts that do not need privileged userscript APIs.

## Local imports, December 26

On the iOS 27 iPhone simulator the Files picker offered ZIP, CRX and XPI files. Selecting SponsorBlock 6.1.7 (XPI) opened the access review. After confirmation it appeared as Local file alongside a separate Firefox Add-ons install. Reload from File showed the access review again for the same version. The original store entry remained separate.

A temporary integration test also installed and started SponsorBlock 6.1.7 (XPI), Chrome uBlock Origin Lite 2026.1223.54 (CRX3) and Firefox uBO Lite 2026.1223.54 (ZIP) from local files. These checks cover installation and startup. The connection tests above used store installs. The physical iPhone test predated file import and did not identify specific packages.
