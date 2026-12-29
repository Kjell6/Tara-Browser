import CryptoKit
import Security
import WebKit
import XCTest

@testable import ZenCompanion

@MainActor
final class ExtensionTests: XCTestCase {
    @available(iOS 18.4, *)
    func testExtensionBlockSurvivesSiteSettingsChange() async throws {
        let center = makeCenter()
        let archive = try file(zip([
            "manifest.json": """
            {"manifest_version":3,"name":"Block page","version":"1.0","description":"Probe",
             "permissions":["declarativeNetRequest"],"host_permissions":["<all_urls>"],
             "declarative_net_request":{"rule_resources":[{"id":"probe","enabled":true,"path":"rules.json"}]}}
            """,
            "rules.json": """
            [{"id":1,"action":{"type":"block"},"condition":{"urlFilter":"/page","resourceTypes":["xmlhttprequest"]}}]
            """
        ]))
        let candidate = try await center.candidate(for: probeID, archive: archive)
        try center.install(candidate)
        let server = try LocalPageServer()
        defer { server.stop() }
        let url = try await server.start()
        let configuration = WKWebViewConfiguration()
        configuration.webExtensionController = center.controller
        let view = WKWebView(frame: .zero, configuration: configuration)
        view.load(URLRequest(url: url))
        try await waitUntil(attempts: 600) { view.title == "Tall" }
        func canFetch() async throws -> Bool {
            let result = try await view.callAsyncJavaScript("""
                try { return (await fetch('/page', {cache:'no-store'})).ok } catch { return false }
                """, arguments: [:], in: nil, contentWorld: .page)
            return try XCTUnwrap(result as? Bool)
        }
        // WebKit compiles the extension rules asynchronously.
        for _ in 0..<50 {
            if try await !canFetch() { break }
            try await Task.sleep(for: .milliseconds(100))
        }
        let before = server.requests
        let initial = try await canFetch()
        XCTAssertFalse(initial)
        ContentBlocker.shared.apply(BlockingConfiguration(ruleLists: []), to: configuration.userContentController)
        let after = try await canFetch()
        XCTAssertFalse(after)
        XCTAssertEqual(server.requests, before)
        try center.setOn(false, probeID)
        let disabled = try await canFetch()
        XCTAssertTrue(disabled)
        XCTAssertEqual(server.requests, before + 1)
    }

    @available(iOS 18.4, *)
    func testLocalFileReload() async throws {
        let center = makeCenter()
        let source = try chromeExtension(version: "1.0", runs: false)
        let bytes = try Data(contentsOf: source)
        let first = try await center.localCandidate(from: source)
        XCTAssertTrue(ExtensionStore.isLocal(first.id))
        XCTAssertFalse(first.access.isEmpty)
        XCTAssertTrue(center.installed.isEmpty)
        try center.install(first)
        try await waitUntil { center.isReady(first.id) }
        XCTAssertFalse(center.installed[0].checksStore)
        await center.checkForUpdates()
        XCTAssertEqual(center.updateNotice, "No enabled extensions to check.")
        let again = try await center.localCandidate(from: source)
        XCTAssertEqual(first.id, again.id)
        try center.install(again)
        try await waitUntil { center.installed.first?.recovery == nil }
        XCTAssertEqual(center.installed.count, 1)
        XCTAssertNil(center.installed[0].failedUpdateVersion)
        let replacement = try chromeExtension(version: "1.0", permissions: ["tabs"], runs: false)
        let update = try await center.localCandidate(from: replacement, replacing: first.id)
        try center.install(update)
        try await waitUntil { center.installed.first?.recovery == nil }
        XCTAssertTrue(center.installed[0].permissions.contains("tabs"))
        XCTAssertEqual(makeCenter().installed, center.installed)
        XCTAssertEqual(try Data(contentsOf: source), bytes)
        do {
            _ = try await center.localCandidate(from: source, replacing: probeID)
            XCTFail("Local files must never replace a store package")
        } catch { XCTAssertEqual(error as? ExtensionInstallError, .wrongFile) }
    }

    @available(iOS 18.4, *)
    func testLocalCRXAndXPIStaySeparateFromTheStore() async throws {
        let center = makeCenter()
        let bytes = try Data(contentsOf: chromeExtension(version: "1"))
        let (crx, storeID) = try signedPackage(bytes)
        for (format, data) in [("crx", crx), ("xpi", bytes)] {
            let url = directory.appendingPathComponent("example." + format)
            try data.write(to: url)
            let candidate = try await center.localCandidate(from: url)
            XCTAssertTrue(ExtensionStore.isLocal(candidate.id))
            XCTAssertNotEqual(candidate.id, storeID)
            XCTAssertNil(candidate.mozillaGUID)
            center.discard(candidate)
            XCTAssertEqual(try Data(contentsOf: url), data)
            XCTAssertFalse(FileManager.default.fileExists(atPath: candidate.archive.path))
        }
        let damaged = directory.appendingPathComponent("broken.crx")
        try crx.dropLast().write(to: damaged)
        do {
            _ = try await center.localCandidate(from: damaged)
            XCTFail("Truncated CRX accepted")
        } catch { XCTAssertEqual(error as? ExtensionInstallError, .invalidFile) }
    }

    @available(iOS 18.4, *)
    func testLocalBadFiles() async throws {
        let center = makeCenter()
        let valid = #"{"manifest_version":3,"name":"Probe","version":"1"}"#
        for bytes in [Data("broken".utf8), zip(["manifest.json": "{"]),
                      zip(["folder/manifest.json": valid]), zip(["manifest.json": valid, "../bad": "x"])] {
            let source = try file(bytes)
            do {
                _ = try await center.localCandidate(from: source)
                XCTFail("Invalid file accepted")
            } catch { XCTAssertEqual(error as? ExtensionInstallError, .invalidFile) }
            XCTAssertEqual(try Data(contentsOf: source), bytes)
        }
        XCTAssertTrue(center.installed.isEmpty)
    }

    // WebKit can share worker origins with the host app. Give each test its
    // own Chrome ID, stable across updates and relaunches within that test.
    private let probeID = String((0..<32).map { _ in "abcdefghijklmnop".randomElement()! })
    private let darkReader = "eimadpbcbfnmbkopoojfekhnkhdbieeh"

    func testRollbackKeepsOnlyOptionalAccessSharedByBothVersions() throws {
        let old = InstalledExtension(
            id: darkReader, name: "Probe", version: "1", permissions: [], sites: [],
            laterPermissions: ["tabs", "cookies"], laterSites: ["old", "both"]
        )
        var update = old
        update.recovery = .previous(old)
        update.version = "2"
        update.laterPermissions = ["tabs", "storage"]
        update.laterSites = ["new", "both"]
        let restored = try XCTUnwrap(update.rollbackVersion())
        XCTAssertEqual(restored.laterPermissions, ["tabs"])
        XCTAssertEqual(restored.laterSites, ["both"])
        XCTAssertEqual(restored.heldVersion, "2")
    }

    // MARK: - The store

    func testStorePagesNameTheirExtension() {
        for page in [
            "https://chromewebstore.google.com/detail/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/\(darkReader)",
            "https://chromewebstore.google.com/detail/\(darkReader)/reviews",
            "https://chromewebstore.google.com/detail/dark-reader/\(darkReader)",
            "https://chromewebstore.google.com/detail/\(darkReader)?hl=de",
            "https://chromewebstore.google.com/detail/dark-reader/\(darkReader)/reviews",
            "https://chrome.google.com/webstore/detail/dark-reader/\(darkReader)",
        ] {
            XCTAssertEqual(ExtensionStore.extensionID(on: URL(string: page)), darkReader, page)
        }
    }

    func testMozillaListingsStaySeparateFromChrome() throws {
        for prefix in ["", "en-US/", "de/"] {
            let page = URL(string: "https://addons.mozilla.org/\(prefix)firefox/addon/darkreader/")
            XCTAssertEqual(ExtensionStore.extensionID(on: page), "amo-darkreader")
        }
        XCTAssertEqual(ExtensionStore.extensionID(on: ExtensionStore.page(of: "amo-darkreader")), "amo-darkreader")
        for path in ["firefox/addon/../", "firefox/addon/x%2Fy/", "firefox/addon/example/reviews/", "android/addon/example/"] {
            XCTAssertNil(ExtensionStore.extensionID(on: URL(string: "https://addons.mozilla.org/" + path)))
        }
        XCTAssertNil(ExtensionStore.extensionID(on: URL(string: "https://addons.mozilla.org.example/firefox/addon/darkreader/")))
        XCTAssertNil(MozillaPackage.slug("amo-../evil"))
    }

    func testMozillaManifestRejectsDuplicatesAndMalformedSignatures() throws {
        let header = "Manifest-Version: 1.0\n\n"
        let entry = "Name: manifest.json\nSHA256-Digest: " + Data(repeating: 1, count: 32).base64EncodedString() + "\n\n"
        XCTAssertEqual(try MozillaPackage.digests(Data((header + entry).utf8)).count, 1)
        XCTAssertThrowsError(try MozillaPackage.digests(Data((header + entry + entry).utf8)))
        XCTAssertThrowsError(try MozillaPackage.verifySignature(Data([0xd8, 0x62, 0x84, 0x59, 0xff, 0xff]), manifest: Data(), guid: "probe"))
    }

    func testOtherPagesNameNone() {
        for page in [
            "https://chromewebstore.google.com/detail/\(darkReader)/invalid",
            "https://chromewebstore.google.com/detail/extra/slug/\(darkReader)",
            "https://chromewebstore.google.com:8443/detail/\(darkReader)",
            "https://chromewebstore.google.com/detail/slug%2Fextra/\(darkReader)",
            "https://chromewebstore.google.com/detail//\(darkReader)",
            "https://chromewebstore.google.com/category/extensions",
            "https://chromewebstore.google.com.example.org/detail/x/\(darkReader)",
            "http://chromewebstore.google.com/detail/x/\(darkReader)",
            "https://example.org/detail/x/\(darkReader)",
            "https://chromewebstore.google.com/detail/dark-reader/tooshort",
        ] {
            XCTAssertNil(ExtensionStore.extensionID(on: URL(string: page)), page)
        }
        XCTAssertNil(ExtensionStore.extensionID(on: nil))
    }

    /// The store turns phones away. Only its own address is asked for as a
    /// computer, and the page's own choice is left alone.
    func testTheStoreIsAlwaysTheDesktopSite() throws {
        guard BrowserExtensions.isAvailable else { throw XCTSkip("Extensions need iOS 18.4") }
        let model = MiniBrowserModel(initialURL: nil)
        model.requestsDesktopSite = false
        model.prepareBlocking(for: ExtensionStore.home)
        XCTAssertTrue(model.showsDesktopSite)
        XCTAssertFalse(model.requestsDesktopSite)
        model.prepareBlocking(for: URL(string: "https://example.org")!)
        XCTAssertFalse(model.showsDesktopSite)
    }

    @available(iOS 18.4, *)
    func testDailyChecksRespectManualCheckTime() throws {
        let suite = UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        XCTAssertTrue(ExtensionCenter.updateDue(in: defaults))
        defaults.set(100, forKey: "extensions.lastUpdateCheck")
        XCTAssertFalse(ExtensionCenter.updateDue(in: defaults, now: Date(timeIntervalSince1970: 86499)))
        XCTAssertTrue(ExtensionCenter.updateDue(in: defaults, now: Date(timeIntervalSince1970: 86500)))
    }

    func testUpdateAnswerAndVersions() {
        let answer = """
        <?xml version="1.0" encoding="UTF-8"?><gupdate protocol="2.0"><daystart elapsed_days="1"/>\
        <app appid="x" status="ok"><updatecheck codebase="https://x" status="ok" version="4.9.100"/></app></gupdate>
        """
        XCTAssertEqual(ExtensionStore.currentVersion(in: answer), "4.9.100")
        XCTAssertNil(ExtensionStore.currentVersion(in: #"<updatecheck status="noupdate"/>"#))
        XCTAssertTrue(ExtensionStore.isNewer("4.9.100", than: "4.9.99"))
        XCTAssertTrue(ExtensionStore.isNewer("1.0.0.1", than: "1.0"))
        XCTAssertFalse(ExtensionStore.isNewer("1.0", than: "1.0.0"))
        XCTAssertFalse(ExtensionStore.isNewer("2.9", than: "2.10"))
    }

    // MARK: - Packages

    func testASignedPackageGivesItsArchiveUnchanged() throws {
        let archive = zip(["manifest.json": "{}"])
        let (package, id) = try signedPackage(archive)
        XCTAssertEqual(try ExtensionPackage.archive(in: package, for: id), archive)
    }

    func testAPackageOfAnotherExtensionIsRefused() throws {
        let (package, _) = try signedPackage(zip(["manifest.json": "{}"]))
        XCTAssertThrowsError(try ExtensionPackage.archive(in: package, for: darkReader)) {
            XCTAssertEqual($0 as? ExtensionPackageError, .untrusted)
        }
    }

    func testAChangedPackageIsRefused() throws {
        var (package, id) = try signedPackage(zip(["manifest.json": "{}"]))
        package[package.count - 1] ^= 1
        XCTAssertThrowsError(try ExtensionPackage.archive(in: package, for: id)) {
            XCTAssertEqual($0 as? ExtensionPackageError, .untrusted)
        }
    }

    func testBrokenPackagesAreRefusedAtEveryLength() throws {
        let (package, id) = try signedPackage(zip(["manifest.json": "{}"]))
        for length in 0..<package.count {
            XCTAssertThrowsError(try ExtensionPackage.archive(in: package.prefix(length), for: id))
        }
    }

    // MARK: - What it may do

    func testAccessNamesSitesAndSaysNothingAboutStorage() {
        XCTAssertEqual(
            ExtensionAccess.describe(permissions: ["storage"], hosts: ["*.youtube.com"], allSites: false).map(\.text),
            ["Read and change your data on youtube.com"]
        )
        XCTAssertEqual(
            ExtensionAccess.describe(permissions: ["tabs"], hosts: ["a.com", "*"], allSites: true).map(\.symbol),
            ["globe", "square.on.square"]
        )
        XCTAssertEqual(ExtensionAccess.describe(permissions: [], hosts: [], allSites: false).count, 1)
    }

    // MARK: - Running

    /// A Chrome extension as the store has it: its background is a service
    /// worker, and its script on the page gets an answer from it.
    @available(iOS 18.4, *)
    func testEmptyControllerIsAttachedOnlyToNormalPages() throws {
        let pages = makePages()
        let normal = pages.open(url: nil)
        let view = try XCTUnwrap(normal.model.webView)
        XCTAssertTrue(view.configuration.webExtensionController === ExtensionCenter.shared.controller)
        normal.model.setPrivate(true)
        let hidden = try XCTUnwrap(normal.model.webView)
        XCTAssertNil(hidden.configuration.webExtensionController)
    }

    @available(iOS 18.4, *)
    func testFirstInstallPreservesDraftAndRunsOnNextNavigation() async throws {
        let center = makeCenter()
        let pages = makePages()
        center.follow(pages)
        let page = pages.open(url: nil)
        page.model.sleep()
        let configuration = WKWebViewConfiguration()
        configuration.webExtensionController = center.controller
        let view = MiniBrowserWebDriver.attach(to: page.model, configuration: configuration)
        let request = URLRequest(url: URL(string: "https://page.example/")!)
        view.loadSimulatedRequest(request, responseHTML: "<title>Form</title><textarea></textarea>")
        try await waitUntil { view.title == "Form" && !view.isLoading }
        _ = try await view.evaluateJavaScript("document.querySelector('textarea').value = 'unsaved'; window.draft = 42")
        let store = pages.open(url: nil)
        try center.install(await center.candidate(for: probeID, archive: chromeExtension(version: "1.0")))
        try await waitUntil { center.isReady(self.probeID) }
        XCTAssertEqual(pages.activeID, store.id)
        XCTAssertTrue(page.model.webView === view)
        let draft = try await view.evaluateJavaScript("document.querySelector('textarea').value + window.draft")
        XCTAssertEqual(draft as? String, "unsaved42")
        view.loadSimulatedRequest(request, responseHTML: "<title>Next</title>")
        try await waitUntil { view.title?.hasPrefix("worker says 1.0") == true }
        try center.remove(probeID)
        try await waitUntil { center.installed.isEmpty }
        XCTAssertTrue(page.model.webView === view)
    }

    @available(iOS 18.4, *)
    func testFirstInstallDoesNotCancelPendingPost() async throws {
        let center = makeCenter()
        let pages = makePages()
        center.follow(pages)
        let page = pages.open(url: nil)
        page.model.sleep()
        let upload = PendingPost()
        let configuration = WKWebViewConfiguration()
        configuration.webExtensionController = center.controller
        configuration.setURLSchemeHandler(upload, forURLScheme: "test-upload")
        let view = WKWebView(frame: .zero, configuration: configuration)
        page.model.webView = view
        let url = URL(string: "test-upload://page.example/save")!
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = Data("unfinished".utf8)
        view.load(request)
        try await waitUntil { upload.task != nil }
        _ = pages.open(url: nil)
        try center.install(await center.candidate(for: probeID, archive: chromeExtension(version: "1.0")))
        try await waitUntil { center.isReady(self.probeID) }
        XCTAssertTrue(page.model.webView === view)
        let task = try XCTUnwrap(upload.task)
        XCTAssertEqual(task.request.httpMethod, "POST")
        let reply = Data("<title>Saved</title>".utf8)
        task.didReceive(URLResponse(url: url, mimeType: "text/html", expectedContentLength: reply.count, textEncodingName: "utf-8"))
        task.didReceive(reply)
        task.didFinish()
        try await waitUntil { view.title == "Saved" }
    }

    @MainActor
    private final class PendingPost: NSObject, WKURLSchemeHandler {
        var task: (any WKURLSchemeTask)?
        func webView(_ webView: WKWebView, start urlSchemeTask: any WKURLSchemeTask) { task = urlSchemeTask }
        func webView(_ webView: WKWebView, stop urlSchemeTask: any WKURLSchemeTask) { task = nil }
    }

    @available(iOS 18.4, *)
    func testFirefoxStyleBackgroundScriptsAndPromiseMessagingInWebKit() async throws {
        // Runtime probe only. No Mozilla store download, trust or update path.
        let archive = try file(zip([
            "manifest.json": """
            {"manifest_version":3,"name":"Firefox-style probe","version":"1.0","description":"Messaging test",
             "browser_specific_settings":{"gecko":{"id":"probe@example.org"}},
             "host_permissions":["*://*.example/*"],"background":{"scripts":["background.js"]},
             "content_scripts":[{"matches":["*://*.example/*"],"js":["page.js"]}]}
            """,
            "background.js": "browser.runtime.onMessage.addListener(() => Promise.resolve('worker replied'));",
            "page.js": "browser.runtime.sendMessage('ping').then(reply => document.title = reply);"
        ]))
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: archive))
        let title = try await titleOfPage(in: center)
        XCTAssertEqual(title, "worker replied")
    }

    @available(iOS 18.4, *)
    func testAnUnmodifiedChromeExtensionRunsAndIsRemembered() async throws {
        let center = makeCenter()
        let id = probeID
        try center.install(await center.candidate(for: id, archive: try chromeExtension(version: "1.0")))
        XCTAssertEqual(center.installed.map(\.name), ["Probe"])

        let title = try await titleOfPage(in: center)
        XCTAssertEqual(title?.hasPrefix("worker says 1.0 in \(id) "), true, title ?? "-")

        let again = ExtensionCenter(directory: directory, configuration: .nonPersistent(), newAfter: .zero)
        await again.start()
        XCTAssertNotNil(again.context(of: id))
        XCTAssertEqual(again.installed, center.installed)
    }

    /// Extensions open a welcome page when they are installed. A launch is no
    /// installation, however long the reader takes to open a page.
    @available(iOS 18.4, *)
    func testOnlyAnInstallationCountsAsOne() async throws {
        let center = ExtensionCenter(directory: directory, configuration: .nonPersistent())
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0")))
        let first = try await titleOfPage(in: center)
        XCTAssertEqual(first?.hasSuffix("told install"), true, first ?? "-")

        // One process never has the same extension running twice.
        try center.controller.unload(XCTUnwrap(center.context(of: probeID)))
        let relaunched = ExtensionCenter(directory: directory, configuration: .nonPersistent())
        relaunched.follow(makePages())
        // Longer than the five seconds after which WebKit calls whatever a
        // controller loads newly installed: the controller must not be made
        // before it is needed, or welcome pages open on every launch.
        try await Task.sleep(for: .seconds(6))
        await relaunched.start()
        let second = try await titleOfPage(in: relaunched)
        XCTAssertEqual(second?.hasSuffix("told nothing"), true, second ?? "-")
    }

    @available(iOS 18.4, *)
    func testTurnedOffItNoLongerRuns() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.context(of: self.probeID) != nil }
        try center.setOn(false, probeID)
        XCTAssertNil(center.context(of: probeID))
        XCTAssertTrue(center.enabled.isEmpty)

        let filename = try XCTUnwrap(center.installed.first?.archiveID).uuidString + ".zip"
        try center.remove(probeID)
        try await waitUntil { center.installed.isEmpty }
        XCTAssertTrue(center.installed.isEmpty)
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.appendingPathComponent(filename).path))
    }

    /// Settings shows extensions that are off, or that no page has started yet.
    @available(iOS 18.4, *)
    func testAnExtensionThatDoesNotRunStillHasItsIcon() async throws {
        let center = makeCenter()
        let archive = try file(zip([
            "manifest.json": """
            {"manifest_version":3,"name":"Icon","version":"1.0","description":"Probe","icons":{"32":"icon.svg"}}
            """,
            "icon.svg": """
            <svg xmlns="http://www.w3.org/2000/svg" width="32" height="32"><rect width="32" height="32" fill="red"/></svg>
            """
        ]))
        try center.install(try await center.candidate(for: probeID, archive: archive))
        try center.setOn(false, probeID)
        XCTAssertNil(center.icon(of: probeID, size: 22))
        await center.loadRestingIcons()
        XCTAssertNotNil(center.icon(of: probeID, size: 22))
    }

    @available(iOS 18.4, *)
    func testPersistentBackgroundIsRejectedBeforeInstall() async throws {
        let center = makeCenter()
        for flag in ["", ",\"persistent\":true"] {
            let archive = try file(zip([
                "manifest.json": """
                {"manifest_version":2,"name":"Probe","version":"1.0","description":"Probe",
                 "background":{"scripts":["background.js"]\(flag)}}
                """,
                "background.js": "void 0;"
            ]))
            do {
                _ = try await center.candidate(for: "amo-probe", archive: archive)
                XCTFail("Accepted an unsupported background")
            } catch {
                XCTAssertEqual(error as? ExtensionInstallError, .persistentBackground)
            }
            XCTAssertFalse(FileManager.default.fileExists(atPath: archive.path))
            XCTAssertTrue(center.installed.isEmpty)
        }
    }

    @available(iOS 18.4, *)
    func testMozillaUpdateCannotSwitchIdentityOrSilentlyGainAccess() async throws {
        let center = makeCenter()
        let id = "amo-probe"
        var initial = try await center.candidate(for: id, archive: chromeExtension(version: "1.0", runs: false))
        initial.mozillaGUID = "probe@example.org"
        try center.install(initial)
        try await waitUntil { center.isReady(id) }

        var other = try await center.candidate(for: id, archive: chromeExtension(version: "1.1", runs: false))
        other.mozillaGUID = "other@example.org"
        XCTAssertThrowsError(try center.install(other)) { error in
            XCTAssertEqual(error as? ExtensionInstallError, .damaged)
        }
        center.discard(other)
        var update = try await center.candidate(
            for: id, archive: chromeExtension(version: "2.0", permissions: ["storage", "cookies"], runs: false)
        )
        update.mozillaGUID = initial.mozillaGUID
        center.applyUpdate(update)
        XCTAssertEqual(center.installed.first?.version, "1.0")
        XCTAssertEqual(center.installed.first?.heldVersion, "2.0")
        XCTAssertTrue(center.isReady(id))
        let restored = ExtensionCenter(directory: directory, configuration: .nonPersistent(), newAfter: .zero)
        await restored.start()
        XCTAssertEqual(restored.installed.first?.mozillaGUID, initial.mozillaGUID)
        XCTAssertEqual(restored.installed.first?.heldVersion, "2.0")
        // start() bounds the first page’s wait, not WebKit background startup.
        try await waitUntil { restored.isReady(id) }
    }

    @available(iOS 18.4, *)
    func testAnUpdateThatWantsMoreWaitsForTheReader() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))

        center.applyUpdate(try await center.candidate(for: probeID, archive: try chromeExtension(version: "1.1", runs: false)))
        XCTAssertEqual(center.installed[0].version, "1.1")
        XCTAssertNil(center.installed[0].heldVersion)

        center.applyUpdate(try await center.candidate(
            for: probeID, archive: try chromeExtension(version: "2.0", permissions: ["storage", "cookies"], runs: false)
        ))
        XCTAssertEqual(center.installed[0].version, "1.1")
        XCTAssertEqual(center.installed[0].heldVersion, "2.0")
    }

    @available(iOS 18.4, *)
    func testOptionsPageOnlyAcceptsItsOwnExtensionOrigin() throws {
        let base = try XCTUnwrap(URL(string: "webkit-extension://first/"))
        for (address, allowed) in [
            ("webkit-extension://first/options.html", true),
            ("webkit-extension://second/options.html", false),
            ("webkit-extension://first:80/options.html", false),
            ("https://first/options.html", false),
        ] {
            XCTAssertEqual(ExtensionPage.belongs(try XCTUnwrap(URL(string: address)), to: base), allowed)
        }
    }

    @available(iOS 18.4, *)
    func testInvalidRegistrySurvivesAnInstallAttempt() async throws {
        let registry = directory.appendingPathComponent("installed.json")
        let bytes = Data("invalid".utf8)
        try bytes.write(to: registry)
        let center = makeCenter()
        XCTAssertTrue(center.registryUnreadable)
        let candidate = try await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0"))
        XCTAssertThrowsError(try center.install(candidate))
        XCTAssertTrue(center.installed.isEmpty)
        XCTAssertEqual(try Data(contentsOf: registry), bytes)
    }

    @available(iOS 18.4, *)
    func testFailedSaveDoesNotChangeTheRunningExtension() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.isReady(self.probeID) }
        let registry = directory.appendingPathComponent("installed.json")
        try FileManager.default.moveItem(at: registry, to: directory.appendingPathComponent("backup.json"))
        try FileManager.default.createDirectory(at: registry, withIntermediateDirectories: false)
        let update = try await center.candidate(for: probeID, archive: try chromeExtension(version: "1.1", runs: false))
        XCTAssertEqual(center.applyUpdate(update), .failed)
        XCTAssertEqual(center.installed.first?.version, "1.0")
        XCTAssertThrowsError(try center.setOn(false, probeID))
        XCTAssertThrowsError(try center.remove(probeID))
        XCTAssertTrue(center.isReady(probeID))
        XCTAssertEqual(center.installed.first?.isOn, true)
    }

    @available(iOS 18.4, *)
    func testAllWebsitesControlRevokesBothPatternsOnLoadedPages() async throws {
        let center = makeCenter()
        let archive = try chromeExtension(version: "1.0", host: "<all_urls>", match: "*://*/*")
        try center.install(await center.candidate(for: probeID, archive: archive))
        let entry = try XCTUnwrap(center.installed.first)
        XCTAssertEqual(entry.websiteControls.count, 1)
        let control = try XCTUnwrap(entry.websiteControls.first)
        XCTAssertEqual(entry.patterns(for: control), ["<all_urls>", "*://*/*"])
        let before = try await titleOfPage(in: center)
        XCTAssertTrue(before?.hasPrefix("worker") == true)
        try center.setAccess(false, to: control, for: probeID)
        XCTAssertEqual(makeCenter().installed.first?.allowedSites, [])
        let denied = try await titleOfPage(in: center, expectingScript: false)
        XCTAssertEqual(denied, "before")
        try center.setAccess(true, to: control, for: probeID)
        XCTAssertEqual(makeCenter().installed.first?.allowedSites, entry.sites)
        let restored = try await titleOfPage(in: center)
        XCTAssertTrue(restored?.hasPrefix("worker") == true)
    }

    @available(iOS 18.4, *)
    func testWebsiteAccessCanBeRevokedAndRestored() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.isReady(self.probeID) }
        let site = try XCTUnwrap(center.installed.first?.sites.first)
        let pattern = try WKWebExtension.MatchPattern(string: site)
        try center.setAccess(false, to: site, for: probeID)
        XCTAssertEqual(center.context(of: probeID)?.permissionStatus(for: pattern), .deniedExplicitly)
        XCTAssertEqual(makeCenter().installed.first?.allowedSites, [])
        try center.setOn(false, probeID)
        try center.setOn(true, probeID)
        try await waitUntil { center.isReady(self.probeID) }
        XCTAssertEqual(center.context(of: probeID)?.permissionStatus(for: pattern), .deniedExplicitly)
        try center.setAccess(true, to: site, for: probeID)
        XCTAssertEqual(center.context(of: probeID)?.permissionStatus(for: pattern), .grantedExplicitly)
        XCTAssertEqual(makeCenter().installed.first?.allowedSites, [site])
        try center.remove(probeID)
        try await waitUntil { center.installed.isEmpty }
    }

    @available(iOS 18.4, *)
    func testRevokedOptionalAccessDoesNotReturnOrAuthorizeAnUpdate() async throws {
        let site = "https://optional.example.org/*"
        let entry = InstalledExtension(
            id: probeID, name: "Probe", version: "1.0", permissions: ["storage"], sites: ["*://*.example/*"],
            laterPermissions: ["cookies"], laterSites: [site]
        )
        try JSONEncoder().encode([entry]).write(to: directory.appendingPathComponent("installed.json"))
        try FileManager.default.moveItem(
            at: chromeExtension(version: "1.0", runs: false), to: directory.appendingPathComponent("\(probeID).zip")
        )
        let center = makeCenter()
        await center.start()
        let context = try XCTUnwrap(center.context(of: probeID))
        context.setPermissionStatus(.unknown, for: WKWebExtension.Permission("cookies"))
        context.setPermissionStatus(.unknown, for: try WKWebExtension.MatchPattern(string: site))
        try await waitUntil {
            center.installed.first?.laterPermissions.isEmpty == true && center.installed.first?.laterSites.isEmpty == true
        }
        XCTAssertEqual(makeCenter().installed, center.installed)
        let update = try await center.candidate(
            for: probeID, archive: try chromeExtension(version: "1.1", permissions: ["storage", "cookies"], runs: false)
        )
        XCTAssertEqual(center.applyUpdate(update), .held)
        try center.remove(probeID)
        try await waitUntil { center.installed.isEmpty }
    }

    @available(iOS 18.4, *)
    func testInterruptedRemovalResumesAndReservesIdentifier() async throws {
        let identifier = UUID()
        let original = ExtensionCenter(
            directory: directory, configuration: .init(identifier: identifier), newAfter: .zero,
            clearRecords: { _, _ in false }
        )
        let archive = try file(zip([
            "manifest.json": """
            {"manifest_version":3,"name":"Storage","version":"1.0","permissions":["storage"],
             "options_ui":{"page":"storage.html"}}
            """,
            "storage.html": #"<script src="write.js"></script>"#,
            "write.js": """
            browser.storage.local.set({marker: 'stored before removal'}).then(
                () => { document.title = 'stored'; },
                error => { document.title = "failed: " + String(error); }
            );
            """
        ]))
        try original.install(await original.candidate(for: probeID, archive: archive))
        try await waitUntil { original.isReady(self.probeID) }
        // Querying dataRecords while WebKit creates the database can race
        // the first write. Wait for storage.local.set to resolve first.
        do {
            let page = try XCTUnwrap(original.optionsPage(of: probeID))
            try await waitUntil {
                page.webView.title == "stored" || page.webView.title?.hasPrefix("failed: ") == true
            }
            guard page.webView.title == "stored" else { return XCTFail(page.webView.title ?? "Write failed") }
        }
        let types = WKWebExtensionController.allExtensionDataTypes
        func storedBytes(_ center: ExtensionCenter) async -> Int {
            let records = await center.controller.dataRecords(ofTypes: types)
            return Int(records.first { $0.uniqueIdentifier == probeID }?.totalSizeInBytes ?? 0)
        }
        let bytes = await storedBytes(original)
        XCTAssertGreaterThan(bytes, 0)
        try original.remove(probeID)
        try await waitUntil { original.removing.isEmpty }
        XCTAssertEqual(original.installed.first?.pendingRemoval, true)
        let retained = await storedBytes(original)
        XCTAssertGreaterThan(retained, 0)
        let center = ExtensionCenter(directory: directory, configuration: .init(identifier: identifier))
        try center.setOn(true, probeID)
        XCTAssertTrue(center.enabled.isEmpty)
        XCTAssertTrue(center.removing.contains(probeID))
        try await waitUntil { center.installed.isEmpty }
        let after = await storedBytes(center)
        XCTAssertEqual(after, 0)
        XCTAssertTrue(makeCenter().installed.isEmpty)
    }

    @available(iOS 18.4, *)
    func testDisableDuringUpdateRestoresDisabledOriginal() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.isReady(self.probeID) }
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "2.0", runs: false)))
        try center.setOn(false, probeID)
        XCTAssertEqual(center.installed.first?.version, "1.0")
        XCTAssertNil(center.installed.first?.recovery)
        XCTAssertTrue(center.enabled.isEmpty)
        XCTAssertEqual(makeCenter().installed, center.installed)
    }

    @available(iOS 18.4, *)
    func testRetiredArchiveBlocksRemovalUntilRetryOnRelaunch() async throws {
        let center = ExtensionCenter(
            directory: directory, configuration: .nonPersistent(), newAfter: .zero,
            deleteArchive: { _ in throw CocoaError(.fileWriteNoPermission) }
        )
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.isReady(self.probeID) }
        let old = try XCTUnwrap(center.installed.first?.archiveID)
        let file = directory.appendingPathComponent(old.uuidString + ".zip")
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "2.0", runs: false)))
        try await waitUntil { center.installed.first?.recovery == nil }
        XCTAssertEqual(center.installed.first?.retiredArchiveIDs, [old])
        try center.setOn(false, probeID)
        XCTAssertTrue(FileManager.default.fileExists(atPath: file.path))
        let retry = ExtensionCenter(
            directory: directory, configuration: .nonPersistent(),
            deleteArchive: { url in
                if url == file { throw CocoaError(.fileWriteNoPermission) }
                try FileManager.default.removeItem(at: url)
            }
        )
        try retry.remove(probeID)
        try await waitUntil { retry.removing.isEmpty }
        XCTAssertEqual(retry.installed.first?.pendingRemoval, true)
        XCTAssertTrue(FileManager.default.fileExists(atPath: file.path))
        let restored = makeCenter()
        try await waitUntil { restored.installed.isEmpty }
        XCTAssertFalse(FileManager.default.fileExists(atPath: file.path))
    }

    @available(iOS 18.4, *)
    func testRollbackRunsEvenIfRegistryCannotBeWritten() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.isReady(self.probeID) }
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "2.0", runs: false)))
        let registry = directory.appendingPathComponent("installed.json")
        let manager = FileManager.default
        let staged = try Data(contentsOf: registry)
        try manager.removeItem(at: registry)
        try manager.createDirectory(at: registry, withIntermediateDirectories: false)
        let stagedID = try XCTUnwrap(center.installed.first?.archiveID)
        let filename = stagedID.uuidString + ".zip"
        try manager.removeItem(at: directory.appendingPathComponent(filename))
        try await waitUntil { center.installed.first?.version == "1.0" && center.isReady(self.probeID) }
        XCTAssertTrue(center.unsavedChanges)
        try manager.removeItem(at: registry)
        try staged.write(to: registry)
        // The unsaved runtime must keep its cleanup intent until a durable
        // write. Recovery on relaunch can already confirm the file is gone.
        var expected = try XCTUnwrap(center.installed.first)
        XCTAssertEqual(expected.retiredArchiveIDs, [stagedID])
        expected.retiredArchiveIDs = nil
        XCTAssertEqual(makeCenter().installed, [expected])
        try center.setOn(false, probeID)
        XCTAssertFalse(center.unsavedChanges)
        XCTAssertNil(center.installed.first?.retiredArchiveIDs)
    }

    @available(iOS 18.4, *)
    func testAccessChangeCannotConfirmAnotherArchiveDuringUpdate() async throws {
        let center = makeCenter()
        let site = "*://*.example/*"
        let first = try file(zip(["manifest.json": """
            {"manifest_version":3,"name":"No background","version":"1.0","host_permissions":["\(site)"]}
            """]))
        try center.install(await center.candidate(for: probeID, archive: first))
        try await waitUntil { center.isReady(self.probeID) }
        let original = try XCTUnwrap(center.installed.first?.archiveID)
        let update = try await center.candidate(for: probeID, archive: chromeExtension(version: "2.0", runs: false))
        try center.install(update)
        // No suspension between staging, revocation and damage to the
        // replacement. Its asynchronous archive read has not started yet.
        try center.setAccess(false, to: site, for: probeID)
        let staged = try XCTUnwrap(center.installed.first)
        XCTAssertNotNil(staged.recovery)
        XCTAssertTrue(FileManager.default.fileExists(atPath: directory.appendingPathComponent(original.uuidString + ".zip").path))
        let replacement = try XCTUnwrap(staged.archiveID)
        try FileManager.default.removeItem(at: directory.appendingPathComponent(replacement.uuidString + ".zip"))
        try await waitUntil { center.installed.first?.archiveID == original && center.isReady(self.probeID) }
        XCTAssertEqual(center.context(of: probeID)?.webExtension.version, "1.0")
        XCTAssertEqual(makeCenter().installed.first?.allowedSites, [])
        let pattern = try WKWebExtension.MatchPattern(string: site)
        XCTAssertEqual(center.context(of: probeID)?.permissionStatus(for: pattern), .deniedExplicitly)
    }

    @available(iOS 18.4, *)
    func testBrokenUpdateRestoresLastWorkingArchiveAndRights() async throws {
        let center = makeCenter()
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "1.0", runs: false)))
        try await waitUntil { center.isReady(self.probeID) }
        let previous = try XCTUnwrap(center.installed.first)
        let update = try await center.candidate(
            for: probeID, archive: try chromeExtension(version: "2.0", permissions: ["storage", "cookies"], runs: false)
        )
        try center.install(update)
        let staged = try XCTUnwrap(center.installed.first)
        let filename = try XCTUnwrap(center.installed.first?.archiveID).uuidString + ".zip"
        try FileManager.default.removeItem(at: directory.appendingPathComponent(filename))
        try await waitUntil { center.installed.first?.version == "1.0" && center.isReady(self.probeID) }
        let reportedSuccess = await center.didStart(staged)
        XCTAssertFalse(reportedSuccess)
        XCTAssertEqual(center.installed.first?.permissions, previous.permissions)
        XCTAssertEqual(center.installed.first?.heldVersion, "2.0")
        XCTAssertEqual(center.installed.first?.failedUpdateVersion, "2.0")
        XCTAssertEqual(makeCenter().installed, center.installed)
        let stale = try await center.candidate(for: probeID, archive: try chromeExtension(version: "0.9", runs: false))
        XCTAssertThrowsError(try center.install(stale))
        center.discard(stale)
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "3.0", runs: false)))
        try center.setOn(false, probeID)
        XCTAssertEqual(makeCenter().installed.first?.failedUpdateVersion, "2.0")
        try center.setOn(true, probeID)
        try await waitUntil { center.isReady(self.probeID) }
        try center.install(await center.candidate(for: probeID, archive: try chromeExtension(version: "3.0", runs: false)))
        try await waitUntil { center.installed.first?.recovery == nil && center.isReady(self.probeID) }
        let confirmed = await center.didStart(try XCTUnwrap(center.installed.first))
        XCTAssertTrue(confirmed)
        XCTAssertEqual(center.installed.first?.version, "3.0")
        XCTAssertNil(makeCenter().installed.first?.failedUpdateVersion)
    }

    @available(iOS 18.4, *)
    func testUnsupportedPermissionsShownBeforeInstall() async throws {
        let center = makeCenter()
        let candidate = try await center.candidate(
            for: probeID, archive: try chromeExtension(version: "1.0", permissions: ["storage", "userScripts", "offscreen"])
        )
        XCTAssertTrue(candidate.warnings.contains { $0.contains("offscreen") })
        center.discard(candidate)
        let access = ExtensionAccess.describe(permissions: [], hosts: ["a.com", "b.com", "c.com", "d.com"], allSites: false)
        XCTAssertTrue(access.first?.text.contains("d.com") == true)
    }

    @available(iOS 18.4, *)
    func testAThemeIsNotAnExtension() async throws {
        let archive = try file(zip(["manifest.json": #"{"manifest_version":3,"name":"T","version":"1","theme":{}}"#]))
        do {
            _ = try await makeCenter().candidate(for: probeID, archive: archive)
            XCTFail("A theme was taken")
        } catch {
            XCTAssertEqual(error as? ExtensionInstallError, .notAnExtension)
        }
    }

    // MARK: - Tabs

    func testCommittingProtectedBackgroundTabsRestoresLiveLimit() async throws {
        let pages = makePages()
        let front = pages.open(url: nil)
        for _ in 0..<OpenPagesStore.liveLimit {
            _ = pages.openFromExtension(URL(string: "https://page.example")!, after: front.model, inFront: false)
        }
        XCTAssertGreaterThan(pages.pages.filter { $0.model.webView != nil }.count, OpenPagesStore.liveLimit)
        for page in pages.pages where page.id != front.id {
            page.model.pageDidCommit(loadedUnderCertificateException: false)
        }
        try await waitUntil { pages.pages.filter { $0.model.webView != nil }.count <= OpenPagesStore.liveLimit }
        XCTAssertNotNil(front.model.webView)
    }

    @available(iOS 18.4, *)
    func testClosingPreviewFromExtensionKeepsOpener() async throws {
        let center = makeCenter()
        let context = try await webExtensionContext()
        let pages = makePages()
        center.follow(pages)
        let opener = pages.open(url: nil)
        pages.startPeek(url: URL(string: "https://page.example")!, title: nil, origin: .link(from: opener.model))
        let tab = try XCTUnwrap(center.tab(for: XCTUnwrap(pages.peek)))
        tab.close(for: context) { XCTAssertNil($0) }
        XCTAssertNil(pages.peek)
        XCTAssertEqual(pages.activeID, opener.id)
    }

    @available(iOS 18.4, *)
    func testPreviewPromotionKeepsExtensionTab() throws {
        let pages = makePages()
        let center = makeCenter()
        center.follow(pages)
        for mode in 0..<3 {
            let opener = pages.open(url: nil)
            pages.startPeek(url: URL(string: "https://example.org")!, title: nil, origin: .link(from: opener.model))
            let model = try XCTUnwrap(pages.peek)
            let tab = try XCTUnwrap(center.tab(for: model))
            switch mode {
            case 0: XCTAssertNotNil(pages.openPeekAsPage())
            case 1: XCTAssertNotNil(pages.openPeekInNewTab())
            default: XCTAssertNotNil(pages.openPeekInSplit())
            }
            XCTAssertTrue(center.tab(for: model) === tab)
        }
    }

    @available(iOS 18.4, *)
    func testExtensionReloadWakesSleepingTabWithoutActivatingIt() async throws {
        let center = makeCenter()
        let context = try await webExtensionContext()
        let pages = makePages()
        center.follow(pages)
        for fromOrigin in [false, true] {
            let target = pages.open(url: URL(string: "https://page.example")!)
            let tab = try XCTUnwrap(center.tab(for: target.model))
            for _ in 0..<OpenPagesStore.liveLimit { _ = pages.open(url: nil) }
            let active = pages.activeID
            XCTAssertNil(target.model.webView)
            var completed = false
            tab.reload(fromOrigin: fromOrigin, for: context) { error in
                XCTAssertNil(error)
                completed = true
            }
            XCTAssertTrue(completed)
            XCTAssertNotNil(target.model.webView)
            XCTAssertEqual(pages.activeID, active)
        }
    }

    func testExtensionNavigationKeepsSleepingTargetLive() {
        let pages = makePages()
        let target = pages.open(url: nil)
        for _ in 0..<OpenPagesStore.liveLimit { _ = pages.open(url: nil) }
        let active = pages.activeID
        XCTAssertNil(target.model.webView)
        pages.wakeForExtension(target)
        XCTAssertTrue(target.model.hasPendingExtensionNavigation)
        XCTAssertNotNil(target.model.webView)
        XCTAssertEqual(pages.activeID, active)
        _ = pages.open(url: nil)
        XCTAssertNotNil(target.model.webView)
        target.model.pageDidCommit(loadedUnderCertificateException: false)
        XCTAssertFalse(target.model.hasPendingExtensionNavigation)
        XCTAssertLessThanOrEqual(pages.pages.filter { $0.model.webView != nil }.count, OpenPagesStore.liveLimit)
    }

    func testASecondTrimKeepsPendingExtensionNavigationAlive() throws {
        let pages = makePages()
        let target = pages.open(url: nil)
        for _ in 0..<OpenPagesStore.liveLimit { _ = pages.open(url: nil) }
        XCTAssertNil(target.model.webView)
        let cookies = BrowserSessionCookies(store: .nonPersistent(), vault: EmptyVault())
        target.model.wake(onScreen: false, navigation: .navigate(URL(string: "https://page.example/b")!), session: cookies)
        let view = try XCTUnwrap(target.model.webView)
        _ = pages.open(url: nil)
        XCTAssertTrue(target.model.hasPendingExtensionNavigation)
        XCTAssertTrue(target.model.webView === view)
        XCTAssertLessThanOrEqual(pages.pages.filter { $0.model.webView != nil }.count, OpenPagesStore.liveLimit)
    }

    @available(iOS 18.4, *)
    func testExtensionsSeeOrdinaryTabsButNoPrivateOnes() throws {
        let center = makeCenter()
        let pages = makePages()
        center.follow(pages)

        let first = pages.open(url: URL(string: "https://a.example/")!)
        let firstTab = center.activeTab
        XCTAssertTrue(firstTab?.model === first.model)

        let hidden = pages.open(url: nil)
        let oldTab = try XCTUnwrap(center.activeTab)
        hidden.model.setPrivate(true)
        XCTAssertNil(oldTab.model)
        XCTAssertNil(center.tab(for: hidden.model))
        hidden.model.setPrivate(false)
        XCTAssertTrue(center.activeTab?.model === hidden.model)
        XCTAssertNil(oldTab.model)
        hidden.model.setPrivate(true)
        XCTAssertEqual(center.tabs.count, 1)
        XCTAssertNil(center.activeTab)

        pages.close(hidden.id)
        XCTAssertTrue(center.activeTab === firstTab)

        _ = pages.openFromExtension(URL(string: "https://b.example/")!, after: first.model, inFront: false)
        XCTAssertEqual(center.tabs.count, 2)
        XCTAssertTrue(center.activeTab === firstTab)
    }

    // MARK: - Standalone userscripts

    func testUnsafeOrUnsupportedScriptInputsAreRejected() throws {
        for rule in ["@grant GM_xmlhttpRequest", "@require https://example.com/a.js", "@exclude /private/",
                     "@match https://*.example.com:123/*", "@run-at context-menu", "@resource foo https://example.com"] {
            let code = "// ==UserScript==\n// @match *://*/*\n// \(rule)\n// ==/UserScript==\nvoid 0"
            XCTAssertThrowsError(try UserScript(source: code).validate(), rule)
        }
        XCTAssertThrowsError(try UserScript(source: "void 0").validate())
        XCTAssertThrowsError(try UserScript(source: "void 0", site: "*").validate())
        XCTAssertThrowsError(try UserScript(source: "if (", site: "example.com").validate())
        XCTAssertThrowsError(try UserScript(source: "// ==UserScript==\nvoid 0", site: "example.com").validate())
        XCTAssertThrowsError(try UserScript(source: String(repeating: " ", count: UserScript.maxBytes + 1)).validate())
        let raw = UserScript(source: "throw new Error()", site: "Example.com")
        try raw.validate()
        XCTAssertEqual(try raw.scope().matches, ["*://example.com/*"])
    }

    func testSavedUserscriptMatchesFinalDocumentAndSkipsPrivateTabs() async throws {
        let file = directory.appendingPathComponent("scripts.json")
        var item = UserScript(source: """
        // ==UserScript==
        // @name Mark docs
        // @match https://*.example.com/docs/*
        // @exclude https://*.example.com/docs/private*
        // @grant none
        // ==/UserScript==
        "use strict";
        const permitted = true;
        document.title = permitted && typeof matches === 'undefined' ? 'changed' : 'collision';
        """)
        try UserScriptStore(file: file).save(item)
        let store = UserScriptStore(file: file)
        XCTAssertEqual(try store.scripts.first?.scope().title, "Mark docs")
        let pages = makePages()
        let model = pages.open(url: nil).model
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        store.apply(to: config.userContentController, for: model)
        XCTAssertEqual(config.userContentController.userScripts.count, 1)
        let view = WKWebView(frame: .zero, configuration: config)
        for (address, expected) in [
            ("https://example.com/docs/a", "changed"),
            ("https://sub.example.com/docs/private?a=1", "original"),
            ("https://notexample.com/docs/a", "original"),
            ("https://example.com/other", "original"),
            ("http://example.com/docs/a", "original"),
            ("https://sub.example.com/docs/b", "changed"),
        ] {
            view.loadSimulatedRequest(URLRequest(url: try XCTUnwrap(URL(string: address))),
                                      responseHTML: "<title>original</title>")
            try await waitUntil { !view.isLoading && view.url?.absoluteString == address }
            let title = try await view.evaluateJavaScript("document.title") as? String
            XCTAssertEqual(title, expected, address)
        }
        let hidden = pages.open(url: nil).model
        hidden.setPrivate(true)
        let privateController = WKUserContentController()
        store.apply(to: privateController, for: hidden)
        XCTAssertTrue(privateController.userScripts.isEmpty)
        item.enabled = false
        try store.save(item)
        let disabled = WKUserContentController()
        UserScriptStore(file: file).apply(to: disabled, for: model)
        XCTAssertTrue(disabled.userScripts.isEmpty)
        try store.remove(item.id)
        XCTAssertTrue(UserScriptStore(file: file).scripts.isEmpty)
    }

    func testUnreadableScriptsAreNotOverwritten() throws {
        let file = directory.appendingPathComponent("scripts.json")
        let bytes = Data("invalid".utf8)
        try bytes.write(to: file)
        let store = UserScriptStore(file: file)
        XCTAssertTrue(store.unreadable)
        XCTAssertThrowsError(try store.save(UserScript(source: "void 0", site: "example.com")))
        XCTAssertEqual(try Data(contentsOf: file), bytes)
    }

    // MARK: - Helpers

    private lazy var directory: URL = {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return url
    }()

    @available(iOS 18.4, *)
    private func makeCenter() -> ExtensionCenter {
        ExtensionCenter(directory: directory, configuration: .nonPersistent(), newAfter: .zero)
    }

    private struct EmptyVault: BrowserSessionCookieVault {
        func read() throws -> Data? { nil }
        func write(_ data: Data) throws {}
        func delete() throws {}
    }

    private func makePages() -> OpenPagesStore {
        OpenPagesStore(
            directory: directory.appendingPathComponent("pages"), preferences: FakePreferences(),
            closedPages: ClosedPagesStore(fileURL: directory.appendingPathComponent("closed.json"), saveDelay: .zero),
            sessionCookies: BrowserSessionCookies(store: .nonPersistent(), vault: EmptyVault()),
            makeModel: { MiniBrowserModel(initialURL: $0, preferences: FakePreferences()) }
        )
    }

    private func file(_ data: Data) throws -> URL {
        let url = directory.appendingPathComponent("\(UUID().uuidString).zip")
        try data.write(to: url)
        return url
    }

    private func chromeExtension(version: String, permissions: [String] = ["storage"],
                                 host: String = "*://*.example/*", match: String = "*://*.example/*",
                                 runs: Bool = true) throws -> URL {
        let list = permissions.map { "\"\($0)\"" }.joined(separator: ",")
        let runtime = runs
            ? ",\n \"background\":{\"service_worker\":\"worker.js\"},\n \"content_scripts\":[{\"matches\":[\"\(match)\"],\"js\":[\"page.js\"]}]"
            : ""
        var files = [
            "manifest.json": """
            {"manifest_version":3,"name":"Probe","version":"\(version)","description":"Probe",
             "permissions":[\(list)],"host_permissions":["\(host)"]\(runtime)}
            """
        ]
        if runs {
            files["worker.js"] = """
            let told = "nothing";
            chrome.runtime.onInstalled.addListener(details => { told = details.reason; });
            chrome.runtime.onMessage.addListener((m, sender, reply) => {
              // Later than the event, which comes once the worker has loaded.
              const answer = () => reply("worker says " + chrome.runtime.getManifest().version
                + " in " + chrome.runtime.id + " told " + told);
              setTimeout(answer, 300);
              return true;
            });
            """
            files["page.js"] = "document.title = 'injected'; chrome.runtime.sendMessage('hi', answer => { document.title = answer; });"
        }
        return try file(zip(files))
    }

    /// A context only where a tab callback needs one; no installed extension runs.
    @available(iOS 18.4, *)
    private func webExtensionContext() async throws -> WKWebExtensionContext {
        let archive = try file(zip([
            "manifest.json": #"{"manifest_version":3,"name":"Probe","version":"1"}"#,
        ]))
        return WKWebExtensionContext(for: try await WKWebExtension(resourceBaseURL: archive))
    }

    /// The title the extension's script gives a page in a browser tab.
    @available(iOS 18.4, *)
    private func titleOfPage(in center: ExtensionCenter, expectingScript: Bool = true) async throws -> String? {
        let id = try XCTUnwrap(center.installed.first?.id)
        try await waitUntil { center.isReady(id) }
        let pages = makePages()
        center.follow(pages)
        let page = pages.open(url: nil)
        // Through the browser's own web view, which swaps a page's scripts
        // and lists on every load.
        let configuration = WKWebViewConfiguration()
        configuration.webExtensionController = center.controller
        let webView = MiniBrowserWebDriver.attach(to: page.model, configuration: configuration)
        webView.loadSimulatedRequest(
            URLRequest(url: URL(string: "https://page.example/")!), responseHTML: "<title>before</title>"
        )
        if expectingScript {
            try? await waitUntil { webView.title?.hasPrefix("worker") == true }
        } else {
            try await waitUntil { !webView.isLoading && webView.title != nil }
            try await Task.sleep(for: .seconds(1))
        }
        XCTAssertEqual(center.problems(of: id), [])
        return webView.title
    }

    private func waitUntil(attempts: Int = 300, _ condition: @escaping @MainActor () -> Bool) async throws {
        for _ in 0..<attempts {
            if condition() { return }
            try await Task.sleep(for: .milliseconds(100))
        }
        throw CancellationError()
    }

    /// A ZIP with stored files, no compression.
    private func zip(_ files: [String: String]) -> Data {
        func bytes<T: FixedWidthInteger>(_ value: T) -> Data { withUnsafeBytes(of: value.littleEndian) { Data($0) } }
        var body = Data()
        var directory = Data()
        for (name, text) in files.sorted(by: { $0.key < $1.key }) {
            let content = Data(text.utf8)
            let common = bytes(UInt16(20)) + bytes(UInt16(0)) + bytes(UInt16(0)) + bytes(UInt16(0)) + bytes(UInt16(0x21))
                + bytes(crc32(content)) + bytes(UInt32(content.count)) + bytes(UInt32(content.count))
                + bytes(UInt16(name.utf8.count)) + bytes(UInt16(0))
            directory += bytes(UInt32(0x0201_4B50)) + bytes(UInt16(20)) + common + bytes(UInt16(0))
                + bytes(UInt16(0)) + bytes(UInt16(0)) + bytes(UInt32(0)) + bytes(UInt32(body.count)) + Data(name.utf8)
            body += bytes(UInt32(0x0403_4B50)) + common + Data(name.utf8) + content
        }
        return body + directory + bytes(UInt32(0x0605_4B50)) + bytes(UInt16(0)) + bytes(UInt16(0))
            + bytes(UInt16(files.count)) + bytes(UInt16(files.count))
            + bytes(UInt32(directory.count)) + bytes(UInt32(body.count)) + bytes(UInt16(0))
    }

    private func crc32(_ data: Data) -> UInt32 {
        ~data.reduce(UInt32.max) { crc, byte in
            (0..<8).reduce(crc ^ UInt32(byte)) { value, _ in value & 1 == 1 ? value >> 1 ^ 0xEDB8_8320 : value >> 1 }
        }
    }

    /// Packs [archive] the way the store does, signed with a new key.
    private func signedPackage(_ archive: Data) throws -> (Data, String) {
        let key = try XCTUnwrap(SecKeyCreateRandomKey(
            [kSecAttrKeyType: kSecAttrKeyTypeRSA, kSecAttrKeySizeInBits: 2048] as CFDictionary, nil
        ))
        let rsa = try XCTUnwrap(SecKeyCopyPublicKey(key).flatMap { SecKeyCopyExternalRepresentation($0, nil) }) as Data
        let algorithm = Data([0x30, 0x0D, 0x06, 0x09, 0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x01, 0x05, 0x00])
        let publicKey = der(0x30, algorithm + der(0x03, Data([0]) + rsa))
        let id = ExtensionPackage.extensionID(ofKey: publicKey)

        let signedHeader = field(1, Data(SHA256.hash(data: publicKey).prefix(16)))
        func size(_ value: Int) -> Data { withUnsafeBytes(of: UInt32(value).littleEndian) { Data($0) } }
        let message = Data("CRX3 SignedData\0".utf8) + size(signedHeader.count) + signedHeader + archive
        let signature = try XCTUnwrap(SecKeyCreateSignature(
            key, .rsaSignatureMessagePKCS1v15SHA256, message as CFData, nil
        )) as Data
        let header = field(2, field(1, publicKey) + field(2, signature)) + field(10000, signedHeader)
        return (Data("Cr24".utf8) + size(3) + size(header.count) + header + archive, id)
    }

    private func der(_ tag: UInt8, _ content: Data) -> Data {
        Data([tag, 0x82, UInt8(content.count >> 8), UInt8(content.count & 0xFF)]) + content
    }

    private func field(_ number: Int, _ content: Data) -> Data {
        func varint(_ value: Int) -> Data {
            var value = value
            var result = Data()
            repeat {
                result.append(UInt8(value & 0x7F) | (value > 0x7F ? 0x80 : 0))
                value >>= 7
            } while value > 0
            return result
        }
        return varint(number << 3 | 2) + varint(content.count) + content
    }
}
