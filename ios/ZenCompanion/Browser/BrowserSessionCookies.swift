import Foundation
import os
import Security
import UIKit
import WebKit

/// Where the browser keeps session cookies while the app is not running. A
/// signed-in site hands out a cookie without an expiry; WebKit holds it in
/// memory only, so a checkpoint is what carries the sign-in to the next launch.
protocol BrowserSessionCookieVault {
    /// The last checkpoint, nil when there is none.
    func read() throws -> Data?
    func write(_ data: Data) throws
    func delete() throws
}

/// One Keychain record, on this device only. The Keychain outlives an
/// uninstall, so the record carries the install it was written for: a new
/// install reads nothing from it and drops what the old one left behind.
struct KeychainSessionCookieVault: BrowserSessionCookieVault {
    static let installTokenKey = "browserSessionCookies.installToken"
    private static let account = "default"

    private static var service: String {
        (Bundle.main.bundleIdentifier ?? "de.kjell.zencompanion") + ".browser-session-cookies"
    }

    /// Made on first use: a reinstall finds a different one and ignores the
    /// record an earlier install could not delete.
    private static var installToken: String {
        if let token = UserDefaults.standard.string(forKey: installTokenKey) { return token }
        let token = UUID().uuidString
        UserDefaults.standard.set(token, forKey: installTokenKey)
        return token
    }

    private var query: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account,
        ]
    }

    private func check(_ status: OSStatus) throws {
        guard status == errSecSuccess || status == errSecItemNotFound else {
            throw NSError(domain: NSOSStatusErrorDomain, code: Int(status))
        }
    }

    func read() throws -> Data? {
        var request = query
        request[kSecReturnData as String] = true
        request[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        let status = SecItemCopyMatching(request as CFDictionary, &result)
        if status == errSecItemNotFound { return nil }
        try check(status)
        guard let data = result as? Data,
              let envelope = try PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any]
        else { throw CocoaError(.coderReadCorrupt) }
        guard envelope["install"] as? String == Self.installToken else {
            // Written by an install that is gone: no cookie in it is this
            // install's, so the record goes.
            try? delete()
            return nil
        }
        return envelope["cookies"] as? Data
    }

    func write(_ data: Data) throws {
        let envelope = try PropertyListSerialization.data(
            fromPropertyList: ["install": Self.installToken, "cookies": data],
            format: .binary,
            options: 0
        )
        let values: [String: Any] = [
            kSecValueData as String: envelope,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        ]
        let status = SecItemUpdate(query as CFDictionary, values as CFDictionary)
        guard status == errSecItemNotFound else {
            try check(status)
            return
        }
        var item = query
        item.merge(values) { _, new in new }
        // Never on the reader's other devices, and readable only on this one.
        item[kSecAttrSynchronizable as String] = false
        let added = SecItemAdd(item as CFDictionary, nil)
        if added == errSecDuplicateItem {
            try check(SecItemUpdate(query as CFDictionary, values as CFDictionary))
            return
        }
        try check(added)
    }

    func delete() throws {
        try check(SecItemDelete(query as CFDictionary))
    }
}

/// The cookies as they sit in the vault. Only session cookies are kept; the
/// ones with an expiry are WebKit's own and never need carrying over.
enum SessionCookieArchive {
    /// Every property is kept, HttpOnly, Secure, SameSite and the exact
    /// domain among them: a cookie that loses one is a different cookie, and
    /// the site would not recognise its own sign-in.
    static func encode(_ cookies: [HTTPCookie]) throws -> Data {
        let rows: [[String: Any]] = cookies.filter(\.isSessionOnly).compactMap { cookie in
            guard let properties = cookie.properties else { return nil }
            return Dictionary(uniqueKeysWithValues: properties.map { key, value in
                (key.rawValue, (value as? URL)?.absoluteString ?? value)
            })
        }
        return try PropertyListSerialization.data(fromPropertyList: rows, format: .binary, options: 0)
    }

    static func decode(_ data: Data) throws -> [HTTPCookie] {
        guard let rows = try PropertyListSerialization.propertyList(from: data, format: nil) as? [[String: Any]] else {
            throw CocoaError(.coderReadCorrupt)
        }
        return rows.compactMap { row in
            HTTPCookie(properties: Dictionary(uniqueKeysWithValues: row.map {
                (HTTPCookiePropertyKey($0.key), $0.value)
            }))
        }.filter { $0.isSessionOnly && ($0.expiresDate.map { $0 > Date() } ?? true) }
    }

    /// How a cookie is recognised after a restart: the same name on the same
    /// site and path, whatever its value has become since.
    static func key(_ cookie: HTTPCookie) -> String {
        "\(cookie.domain)\n\(cookie.path)\n\(cookie.name)"
    }

    /// Everything of the cookies a site could tell apart, in an order of its
    /// own: equal for two snapshots that would restore the same.
    static func contents(_ cookies: [HTTPCookie]) -> Set<[String]> {
        Set(cookies.map { cookie in
            [
                key(cookie), cookie.value, String(cookie.version),
                String(cookie.isSecure), String(cookie.isHTTPOnly),
                cookie.sameSitePolicy?.rawValue ?? "",
                cookie.portList?.map(\.stringValue).joined(separator: ",") ?? "",
            ]
        })
    }
}

/// Carries the default store's session cookies across a launch: they are put
/// back before the first page loads, and every change to them is saved a
/// moment later. Private pages have stores of their own and never come here.
@MainActor
final class BrowserSessionCookies: NSObject, WKHTTPCookieStoreObserver {
    private static let log = Logger(subsystem: "de.kjell.zencompanion", category: "browser")
    /// The store settles in bursts; one checkpoint a moment after the last
    /// change is enough.
    private static let checkpointDelay = Duration.milliseconds(500)

    private static var existing: BrowserSessionCookies?

    /// Made once the first screen is up, which is where the restore starts,
    /// never earlier: asking for the default store before WebKit is up
    /// crashes the app.
    static var shared: BrowserSessionCookies {
        if let existing { return existing }
        let created = BrowserSessionCookies(
            store: .default(),
            vault: KeychainSessionCookieVault(),
            ages: CookieAges(fileURL: CookieAges.defaultFileURL),
            pendingURL: PendingClearing.defaultFileURL
        )
        existing = created
        return created
    }

    /// The app may not come back: save what the pages left. Nothing is made
    /// for this, so a launch that never browsed saves the snapshot it brought
    /// back, unchanged.
    static func checkpointOnBackground() {
        guard let existing else { return }
        Task { @MainActor in
            await finishing { await existing.checkpointNow() }
        }
    }

    /// Without the extra time iOS may suspend the app halfway through the
    /// work, and a sign-in, sign-out or clearing made just before would be lost.
    private static func finishing(_ work: () async -> Void) async {
        var assertion = UIBackgroundTaskIdentifier.invalid
        let end = {
            guard assertion != .invalid else { return }
            UIApplication.shared.endBackgroundTask(assertion)
            assertion = .invalid
        }
        assertion = UIApplication.shared.beginBackgroundTask(withName: "Browser session cookies") { end() }
        await work()
        end()
    }

    let store: WKWebsiteDataStore
    private let vault: BrowserSessionCookieVault
    private var ages: CookieAges
    private let pendingURL: URL?
    private var restoreTask: Task<Void, Never>?
    private var checkpointTask: Task<Void, Never>?
    private var scheduledCheckpoint: Task<Void, Never>?
    /// Only a store that has its cookies back may save them again: an empty
    /// store writing over the backup is exactly what would end a sign-in.
    private var restored = false
    /// The clearings still to finish, one after the other.
    private var clearings = 0
    private var lastClearing: Task<Void, Never>?
    private var isClearing: Bool { clearings > 0 }
    /// Bumped by a clearing: a checkpoint that started before it drops its result.
    private var revision = 0
    private var checkpointRun = 0
    /// What the vault holds as far as this run wrote it; nil when unknown.
    private var saved: Set<[String]>?

    init(
        store: WKWebsiteDataStore,
        vault: BrowserSessionCookieVault,
        ages: CookieAges = CookieAges(fileURL: nil),
        pendingURL: URL? = nil
    ) {
        self.store = store
        self.vault = vault
        self.ages = ages
        self.pendingURL = pendingURL
    }

    /// Whether the store holds what it should: a page waking after the first
    /// one carries on without waiting.
    var isReady: Bool { restored && !isClearing }

    /// Restored and done clearing: a page that loads earlier would still send
    /// the cleared cookies, and its site would set them again. A clearing that
    /// takes too long does not keep the page.
    func getReady() async {
        await restore()
        let limit = ContinuousClock.now + .seconds(5)
        while isClearing, ContinuousClock.now < limit { try? await Task.sleep(for: .milliseconds(50)) }
    }

    // MARK: - Restoring

    /// Puts the saved cookies back. Awaiting again after the first time is
    /// free, and concurrent callers wait for the same restore.
    func restore() async {
        if let restoreTask {
            await restoreTask.value
            return
        }
        guard !restored else { return }
        let task = Task { @MainActor [self] in await restoreOrKeepBackup() }
        restoreTask = task
        await task.value
        // A vault that could not be read keeps its backup: the next call, on
        // the next page, tries again instead of letting an empty store win.
        if !restored { restoreTask = nil }
    }

    private func restoreOrKeepBackup() async {
        do {
            if let data = try vault.read() {
                let saved = try SessionCookieArchive.decode(data)
                let present = await store.httpCookieStore.allCookies()
                let presentKeys = Set(present.map(SessionCookieArchive.key))
                // A cookie WebKit already has is newer than the checkpoint and
                // stays: replaying the old value would undo a sign-out.
                let missing = saved.filter { !presentKeys.contains(SessionCookieArchive.key($0)) }
                await store.httpCookieStore.put(missing)
            }
            // Before the first page can add to them, and only once the saved
            // ones are back: one that is missing here loses its date.
            ages.update(with: await store.httpCookieStore.allCookies())
        } catch {
            Self.log.error("Session cookie restore unavailable: \(String(describing: error), privacy: .public)")
            return
        }
        restored = true
        store.httpCookieStore.add(self)
        if !isClearing, let pending = PendingClearing.read(from: pendingURL) { start(pending) }
    }

    // MARK: - Saving

    func cookiesDidChange(in cookieStore: WKHTTPCookieStore) {
        scheduleCheckpoint()
    }

    private func scheduleCheckpoint() {
        guard restored, !isClearing else { return }
        scheduledCheckpoint?.cancel()
        scheduledCheckpoint = Task { @MainActor [weak self] in
            do {
                try await Task.sleep(for: Self.checkpointDelay)
            } catch {
                return
            }
            guard let self else { return }
            self.scheduledCheckpoint = nil
            await self.checkpointNow()
        }
    }

    /// Saves now, as when the app goes to the background.
    func checkpointNow() async {
        scheduledCheckpoint?.cancel()
        scheduledCheckpoint = nil
        if let checkpointTask { await checkpointTask.value }
        guard restored, !isClearing else { return }
        checkpointRun += 1
        let run = checkpointRun
        let task = Task { @MainActor [self] in await writeSnapshot(run: run) }
        checkpointTask = task
        await task.value
        if run == checkpointRun { checkpointTask = nil }
    }

    private func writeSnapshot(run: Int) async {
        let requested = revision
        let cookies = await store.httpCookieStore.allCookies()
        // Two waiters can start runs side by side; only the newest may save,
        // so an older read finishing late cannot undo a newer sign-out.
        guard run == checkpointRun else { return }
        // Cleared while the cookies were being read: an emptied store is not a
        // sign-out to save over the fresh start that follows it.
        guard requested == revision, !isClearing else { return }
        save(cookies)
    }

    /// Writes down what the store holds: every cookie's age, and the session
    /// cookies themselves.
    private func save(_ cookies: [HTTPCookie]) {
        ages.update(with: cookies)
        let session = cookies.filter(\.isSessionOnly)
        // Most changes are to cookies with an expiry, which WebKit keeps
        // itself: the Keychain is only asked when a kept one is different.
        let contents = SessionCookieArchive.contents(session)
        guard contents != saved else { return }
        saved = nil
        do {
            if session.isEmpty {
                try vault.delete()
            } else {
                // A full snapshot, never a merge: a site that signed the
                // reader out must disappear from the backup as well.
                try vault.write(try SessionCookieArchive.encode(session))
            }
            saved = contents
        } catch {
            Self.log.error("Session cookie checkpoint unavailable: \(String(describing: error), privacy: .public)")
        }
    }

    // MARK: - Clearing

    /// Forgets the backup and empties the store with it. Safe before the
    /// first restore.
    func clear() async {
        await begin(PendingClearing(since: nil, firstVisits: [:])).value
    }

    /// Takes back what sites stored at `since` or later. A cookie from before
    /// stays, also when its site has rewritten it since. Other storage does not
    /// tell its age: it goes only for sites first opened in the period that
    /// hold no older cookie. `firstVisits` names every host of the history.
    func clear(since: Date, firstVisits: [String: Date]) async {
        await begin(PendingClearing(since: since, firstVisits: firstVisits)).value
        // Last and on their own: a large cache takes seconds, and nothing else
        // may wait for it.
        await Self.finishing { await store.removeData(ofTypes: Self.caches, modifiedSince: .distantPast) }
    }

    private func begin(_ clearing: PendingClearing) -> Task<Void, Never> {
        clearing.joined(with: PendingClearing.read(from: pendingURL)).write(to: pendingURL)
        return start(clearing)
    }

    @discardableResult
    private func start(_ clearing: PendingClearing) -> Task<Void, Never> {
        self.clearing { [self] in
            if let since = clearing.since {
                await removeNew(since: since, firstVisits: clearing.firstVisits)
            } else {
                await removeEverything()
            }
        }
    }

    private func removeEverything() async {
        saved = nil
        do {
            try vault.delete()
        } catch {
            Self.log.error("Session cookie removal unavailable: \(String(describing: error), privacy: .public)")
        }
        // The caches last: a large one takes seconds, and the sign-ins must not
        // wait for it.
        for types in [Self.storage.union([WKWebsiteDataTypeCookies]), Self.caches] {
            await store.removeData(ofTypes: types, modifiedSince: .distantPast)
        }
        ages.removeAll()
    }

    private static let caches: Set<String> = [WKWebsiteDataTypeDiskCache, WKWebsiteDataTypeMemoryCache]
    /// What a site keeps besides its cookies.
    private static let storage = WKWebsiteDataStore.allWebsiteDataTypes()
        .subtracting(caches)
        .subtracting([WKWebsiteDataTypeCookies])

    /// The history lets go of a page: if its site has something stored, the
    /// date stays, or the next visit would make the site look new.
    func rememberSite(of host: String, firstVisit: Date) async {
        await restore()
        await lastClearing?.value
        let domains = Self.domains(of: host)
        for record in await store.dataRecords(ofTypes: Self.storage) {
            let site = record.displayName.lowercased()
            if domains.contains(site) { ages.rememberSite(site, firstVisit: firstVisit) }
        }
    }

    private func removeNew(since: Date, firstVisits: [String: Date]) async {
        await restore()
        let cookies = await store.httpCookieStore.allCookies()
        // The last moment's cookies may not be written down yet. Without the
        // saved ones back, their dates would be lost here.
        if restored { ages.update(with: cookies) }
        let new = cookies.filter { ages.isNew($0, since: since) }
        let older = cookies.filter { !ages.isNew($0, since: since) }
        // The backup first: should the app end halfway, it must not bring
        // a cleared cookie back.
        if restored { save(older) }
        await store.httpCookieStore.remove(new)

        // WebKit keeps one record per site, all its subdomains in it.
        var sites = firstVisits.reduce(into: [String: Date]()) { sites, visit in
            for site in Self.domains(of: visit.key) { sites[site] = min(sites[site] ?? visit.value, visit.value) }
        }
        let signedIn = Set(older.flatMap { Self.domains(of: $0.domain) })
        var gone: [WKWebsiteDataRecord] = []
        var found: [String: Date] = [:]
        for record in await store.dataRecords(ofTypes: Self.storage) {
            let site = record.displayName.lowercased()
            if let known = ages.firstVisit(ofSite: site) { sites[site] = min(sites[site] ?? known, known) }
            // Nothing tells when an unknown one began: it counts as old.
            let first = sites[site] ?? .distantPast
            found[site] = first
            if first >= since, !signedIn.contains(site) { gone.append(record) }
        }
        // All of them until the storage is gone: should the app end before,
        // the next clearing still knows which sites are new.
        ages.rememberSites(found)
        if !gone.isEmpty { await store.removeData(ofTypes: Self.storage, for: gone) }
        for record in gone { found[record.displayName.lowercased()] = nil }
        ages.rememberSites(found)
    }

    /// The host and every domain above it: "a.b.example" is in "b.example" and "example".
    private static func domains(of host: String) -> [String] {
        let labels = host.lowercased().split(separator: ".")
        return labels.indices.map { labels[$0...].joined(separator: ".") }
    }

    /// Runs one clearing after the other. No checkpoint runs in between, so an
    /// old sign-in cannot be written back; one follows at the end, so the
    /// backup holds what is left.
    private func clearing(_ work: @escaping @MainActor () async -> Void) -> Task<Void, Never> {
        revision += 1
        clearings += 1
        scheduledCheckpoint?.cancel()
        scheduledCheckpoint = nil
        let previous = lastClearing
        let task = Task { @MainActor [self] in
            await Self.finishing { [self] in
                await previous?.value
                await keepingWebKitAwake { [self] in
                    if let restoreTask { await restoreTask.value }
                    if let checkpointTask { await checkpointTask.value }
                    await work()
                }
                clearings -= 1
                if !isClearing, let pendingURL { try? FileManager.default.removeItem(at: pendingURL) }
                await checkpointNow()
            }
        }
        lastClearing = task
        return task
    }

    /// With no page on screen iOS suspends WebKit's network process, and a
    /// request for cookies may then wait until the next page loads. An empty
    /// page behind everything else keeps the process running.
    private func keepingWebKitAwake(_ work: () async -> Void) async {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = store
        let page = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: configuration)
        page.isUserInteractionEnabled = false
        page.accessibilityElementsHidden = true
        let window = UIApplication.shared.connectedScenes
            .compactMap { ($0 as? UIWindowScene)?.keyWindow }.first
        window?.insertSubview(page, at: 0)
        page.loadHTMLString("", baseURL: nil)
        await work()
        page.removeFromSuperview()
    }
}

extension WKHTTPCookieStore {
    fileprivate func allCookies() async -> [HTTPCookie] {
        await withCheckedContinuation { continuation in
            getAllCookies { continuation.resume(returning: $0) }
        }
    }

    fileprivate func remove(_ cookies: [HTTPCookie]) async {
        for cookie in cookies { await deleteCookie(cookie) }
    }

    /// All of them asked for at once: the first page waits for this, and one
    /// round trip after the other adds up.
    fileprivate func put(_ cookies: [HTTPCookie]) async {
        guard !cookies.isEmpty else { return }
        await withCheckedContinuation { continuation in
            var left = cookies.count
            for cookie in cookies {
                setCookie(cookie) {
                    left -= 1
                    if left == 0 { continuation.resume() }
                }
            }
        }
    }
}
