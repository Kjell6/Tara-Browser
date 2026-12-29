import os
import UIKit
import WebKit

/// An extension the reader installed, and everything they allowed it.
struct InstalledExtension: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    var version: String
    var mozillaGUID: String?
    var localDigest: Data?
    var isOn = true
    var checksStore: Bool { isOn && recovery == nil && !ExtensionStore.isLocal(id) }
    /// What the extension asked for when it was installed, all of it allowed.
    var permissions: Set<String>
    var sites: Set<String>
    /// Allowed later, when the extension asked while running.
    var laterPermissions: Set<String> = []
    var laterSites: Set<String> = []
    var deniedSites: Set<String>?
    var allowedSites: Set<String> { sites.union(laterSites).subtracting(deniedSites ?? []) }

    // Host permissions and content scripts can request the same web access
    // with different patterns. Keep the originals for WebKit and updates.
    static let allWebsites: Set<String> = ["<all_urls>", "*://*/*"]

    var websiteControls: [String] {
        let requested = sites.union(laterSites)
        let specific = requested.subtracting(Self.allWebsites).sorted()
        return Self.allWebsites.intersection(requested).sorted().prefix(1) + specific
    }

    func patterns(for site: String) -> Set<String> {
        let requested = sites.union(laterSites)
        guard requested.contains(site) else { return [] }
        return Self.allWebsites.contains(site) ? requested.intersection(Self.allWebsites) : [site]
    }

    /// A newer version that wants more than was allowed. It waits for the
    /// reader; until then the installed one keeps running.
    var heldVersion: String?
    var failedUpdateVersion: String?
    var pendingRemoval: Bool?
    // Older installs use the extension ID as their file name. Updates get
    // a separate file until WebKit confirms the new version has started.
    var archiveID: UUID?
    // A nil member identifies the original ID-named archive. Retirements
    // are committed with the replacement, before attempting disk cleanup.
    var retiredArchiveIDs: Set<UUID?>?

    mutating func retire(_ archive: UUID?) {
        retiredArchiveIDs = (retiredArchiveIDs ?? []).union([archive])
    }

    indirect enum Recovery: Codable, Equatable { case previous(InstalledExtension) }
    var recovery: Recovery?

    /// Restoring code must neither undo a revocation nor give the old package
    /// any new access the user granted to its replacement.
    func rollbackVersion(failed: Bool = true) -> InstalledExtension? {
        guard case .previous(var previous) = recovery else { return nil }
        previous.isOn = isOn
        previous.deniedSites = deniedSites
        previous.laterPermissions.formIntersection(laterPermissions)
        previous.laterSites.formIntersection(laterSites)
        previous.heldVersion = ExtensionStore.isLocal(id) ? nil : version
        previous.retiredArchiveIDs = retiredArchiveIDs
        if failed { previous.failedUpdateVersion = version }
        return previous
    }
}

/// A package that is downloaded and checked but not installed yet.
@available(iOS 18.4, *)
struct ExtensionCandidate {
    let id: String
    let archive: URL
    let webExtension: WKWebExtension
    let access: [ExtensionAccess]
    var mozillaGUID: String?
    var localDigest: Data?
    var replacingArchive: UUID?

    var warnings: [String] {
        var issues = webExtension.errors.map(\.localizedDescription)
        let requested = webExtension.manifest["permissions"] as? [String] ?? []
        let recognized = Set(webExtension.requestedPermissions.map(\.rawValue))
        let missing = Set(requested.filter {
            !$0.contains("://") && $0 != "<all_urls>" && !recognized.contains($0)
        }).sorted()
        if !missing.isEmpty {
            issues.append("WebKit did not recognize these permissions: " + missing.joined(separator: ", "))
        }
        return Array(Set(issues)).sorted()
    }
}

enum ExtensionInstallError: Error, Equatable {
    case invalidFile
    case wrongFile
    case download
    case storage
    case disabled
    case outdated
    case damaged
    /// WebKit on iPhone cannot run what the package asks for.
    case unsupported
    case persistentBackground
    /// A theme or a Chrome app: nothing a page could use.
    case notAnExtension

    var message: String {
        switch self {
        case .invalidFile: "Choose a valid ZIP, CRX3 or XPI extension under 200 MB with manifest.json at the top level."
        case .wrongFile: "Choose the same extension to reload it. To add a different one, use Load from File."
        case .storage: "Tara couldn’t save this extension. Check your available storage and try again."
        case .disabled: "Turn on this extension before updating it."
        case .outdated: "This version is already installed or another update is in progress."
        case .download: "The extension couldn't be downloaded. Check your connection and try again."
        case .damaged: "The download didn't match the extension in the store, so it wasn't installed."
        case .persistentBackground: "This extension needs a persistent background page, which iOS and iPadOS don’t support. Try a version from the other store."
        case .unsupported: "This extension needs features that aren't available on iPhone and iPad."
        case .notAnExtension: "This is a theme or an app for Chrome, not an extension."
        }
    }
}

/// What is up over the browser for extensions.
@available(iOS 18.4, *)
enum ExtensionSheet: Identifiable {
    case install(String)
    case popup(ExtensionPopup)
    case page(ExtensionPage)

    var id: String {
        switch self {
        case .install(let id): "install-\(id)"
        case .popup(let popup): "popup-\(popup.id)"
        case .page(let page): "page-\(ObjectIdentifier(page).hashValue)"
        }
    }
}

@available(iOS 18.4, *)
struct ExtensionPopup: Identifiable, Hashable {
    let id = UUID()
    let title: String
    let action: WKWebExtension.Action

    static func == (left: Self, right: Self) -> Bool { left.id == right.id }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

/// The installed extensions and the WebKit controller that runs them.
///
/// Everything is on this phone: one archive per extension in Application
/// Support, exactly as the store signed it, and one JSON file with what the
/// reader allowed. Private pages never get the controller, so no extension
/// runs in them or knows about them.
@available(iOS 18.4, *)
@MainActor
@Observable
final class ExtensionCenter: NSObject {
    static let shared = ExtensionCenter(
        directory: FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Extensions", isDirectory: true),
        configuration: .default(), session: URLSession(configuration: .ephemeral)
    )

    private static let log = Logger(subsystem: "de.kjell.zencompanion", category: "extensions")
    private static let lastUpdateCheckKey = "extensions.lastUpdateCheck"
    private static let packageLimit = 200_000_000

    private(set) var installed: [InstalledExtension]
    private(set) var removing: Set<String> = []
    @ObservationIgnored private let clearRecords: @MainActor (WKWebExtensionController, [WKWebExtension.DataRecord]) async -> Bool
    @ObservationIgnored private let deleteArchive: (URL) throws -> Void
    private(set) var registryUnreadable = false
    private(set) var unsavedChanges = false
    /// Extensions WebKit refused to start, with nothing the reader can do.
    private(set) var failed: Set<String> = []
    private(set) var isCheckingForUpdates = false
    private(set) var updateNotice: String?
    /// Bumped when an extension changes its icon, badge or title.
    private(set) var actionChanges = 0
    /// Icons of extensions that do not run, by ID.
    private var restingIcons: [String: UIImage] = [:]
    var sheet: ExtensionSheet?
    /// An options page opened from Settings, over that sheet.
    var settingsPage: ExtensionPage?

    /// Made with the first page or installation that needs it, not at launch:
    /// WebKit takes what is loaded in a controller's first five seconds for
    /// known, and anything later for just installed. Known extensions would
    /// open their welcome pages on every launch.
    @ObservationIgnored private(set) lazy var controller: WKWebExtensionController = {
        controllerMadeAt = .now
        let controller = WKWebExtensionController(configuration: configuration)
        controller.delegate = self
        return controller
    }()
    @ObservationIgnored private var controllerMadeAt: ContinuousClock.Instant?
    @ObservationIgnored private let configuration: WKWebExtensionController.Configuration
    /// How old the controller has to be for an extension to count as new.
    @ObservationIgnored private let newAfter: Duration
    @ObservationIgnored weak var pages: OpenPagesStore?
    /// The link sheet's page counts as the tab in front while it is up.
    @ObservationIgnored weak var linkSheetPages: OpenPagesStore?
    var frontPages: OpenPagesStore? { linkSheetPages?.active == nil ? pages : linkSheetPages }
    @ObservationIgnored private(set) lazy var window = ExtensionWindow(center: self)
    /// The tabs extensions were last told about.
    @ObservationIgnored private(set) var tabs: [ExtensionTab] = []
    @ObservationIgnored private(set) var activeTab: ExtensionTab?
    @ObservationIgnored private var contexts: [String: (context: WKWebExtensionContext, archiveID: UUID?)] = [:]
    @ObservationIgnored private var starting: Task<Void, Never>?
    @ObservationIgnored private(set) var hasStarted = false
    /// Extensions whose background script is still being loaded.
    @ObservationIgnored private var startingBackgrounds: Set<String> = []
    @ObservationIgnored private let directory: URL
    @ObservationIgnored private let session: URLSession

    init(
        directory: URL, configuration: WKWebExtensionController.Configuration, session: URLSession = .shared,
        newAfter: Duration = .seconds(5.5),
        clearRecords: @escaping @MainActor (WKWebExtensionController, [WKWebExtension.DataRecord]) async -> Bool = { controller, records in
            for record in records {
                guard record.errors.isEmpty else { return false }
                await controller.removeData(ofTypes: record.containedDataTypes, from: [record])
                guard record.errors.isEmpty else { return false }
            }
            return true
        },
        deleteArchive: @escaping (URL) throws -> Void = { try FileManager.default.removeItem(at: $0) }
    ) {
        self.clearRecords = clearRecords
        self.deleteArchive = deleteArchive
        self.newAfter = newAfter
        self.directory = directory
        self.session = session
        let registry = directory.appendingPathComponent("installed.json")
        installed = []
        do {
            let entries = try JSONDecoder().decode([InstalledExtension].self, from: Data(contentsOf: registry))
            guard entries.allSatisfy({ entry in
                guard ((ExtensionStore.isExtensionID(entry.id) || ExtensionStore.isLocal(entry.id)) && entry.mozillaGUID == nil ||
                       MozillaPackage.slug(entry.id) != nil && entry.mozillaGUID?.isEmpty == false), entry.pendingRemoval != true || !entry.isOn else { return false }
                guard case .previous(let previous) = entry.recovery else { return true }
                return previous.id == entry.id && previous.mozillaGUID == entry.mozillaGUID && previous.archiveID != entry.archiveID &&
                    previous.recovery == nil && previous.pendingRemoval != true
            }),
                  Set(entries.map(\.id)).count == entries.count else { throw ExtensionInstallError.storage }
            // Never let a malformed cleanup record delete a live package.
            var live = Set<String>()
            for entry in entries {
                live.insert(entry.archiveID?.uuidString ?? entry.id)
                if case .previous(let previous) = entry.recovery {
                    live.insert(previous.archiveID?.uuidString ?? previous.id)
                }
            }
            for entry in entries {
                let retired = (entry.retiredArchiveIDs ?? []).map { $0?.uuidString ?? entry.id }
                guard live.isDisjoint(with: retired) else { throw ExtensionInstallError.storage }
            }
            installed = entries
        } catch CocoaError.fileReadNoSuchFile {
            // No extension has been installed yet.
        } catch {
            registryUnreadable = true
        }
        let web = WKWebViewConfiguration()
        web.applicationNameForUserAgent = BrowserNavigationPolicy.safariApplicationName(
            systemVersion: UIDevice.current.systemVersion
        )
        configuration.webViewConfiguration = web
        self.configuration = configuration
        super.init()
        installed = cleaningRetiredArchives(in: installed)
        // A terminated process cannot confirm that a staged version worked.
        for entry in installed {
            if entry.pendingRemoval == true {
                resumeRemoval(entry)
            } else if entry.recovery != nil {
                finishUpdate(entry, success: false, restart: false)
            }
        }
    }

    static func isExtensionPage(_ url: URL) -> Bool {
        url.scheme?.lowercased() == "webkit-extension"
    }

    var enabled: [InstalledExtension] { installed.filter { $0.isOn && !failed.contains($0.id) } }

    func context(of id: String) -> WKWebExtensionContext? { contexts[id]?.context }

    private func runningContext(for entry: InstalledExtension) -> WKWebExtensionContext? {
        guard let running = contexts[entry.id], running.archiveID == entry.archiveID else { return nil }
        return running.context
    }

    func isReady(_ id: String) -> Bool {
        contexts[id] != nil && !startingBackgrounds.contains(id)
    }

    func icon(of id: String, size: CGFloat) -> UIImage? {
        context(of: id)?.webExtension.icon(for: CGSize(width: size, height: size)) ?? restingIcons[id]
    }

    /// Reads the icons of extensions that do not run: turned off, or not yet
    /// started because no page has been open.
    func loadRestingIcons() async {
        for entry in installed where context(of: entry.id) == nil && restingIcons[entry.id] == nil {
            let webExtension = try? await WKWebExtension(resourceBaseURL: archive(of: entry))
            restingIcons[entry.id] = webExtension?.icon(for: CGSize(width: 32, height: 32))
        }
    }

    /// What WebKit reports the running extension cannot do here.
    func problems(of id: String) -> [String] {
        guard let context = context(of: id) else { return [] }
        var seen = Set<String>()
        return (context.webExtension.errors + context.errors)
            .map(\.localizedDescription)
            .filter { seen.insert($0).inserted }
    }

    // MARK: - Starting

    /// Starts the installed extensions. Pages wait for it before their first
    /// load, or their first document would go without them.
    func start() async {
        if hasStarted { return }
        if let starting { return await starting.value }
        let task = Task {
            for entry in installed where entry.isOn { await load(entry) }
            // A page that loads before the background answers goes without
            // the extension. One that never answers is not waited for.
            let deadline = ContinuousClock.now + .seconds(3)
            while !startingBackgrounds.isEmpty, .now < deadline { try? await Task.sleep(for: .milliseconds(30)) }
            hasStarted = true
        }
        starting = task
        await task.value
    }

    private func archive(of entry: InstalledExtension) -> URL {
        archive(entry.archiveID, of: entry)
    }

    private func currentIndex(_ entry: InstalledExtension) -> Int? {
        installed.firstIndex { $0.id == entry.id && $0.archiveID == entry.archiveID }
    }

    /// Keep the previous archive across process termination. Only retire it
    /// after a successful load and a durable registry write.
    private func finishUpdate(_ entry: InstalledExtension, success: Bool, restart: Bool = true) {
        guard let index = currentIndex(entry), installed[index].pendingRemoval != true, let previous = installed[index].rollbackVersion() else { return }
        guard !success || runningContext(for: entry) != nil else { return }
        var active = installed[index]
        active.recovery = nil
        active.failedUpdateVersion = nil
        var next = installed
        next[index] = success ? active : previous
        // A full disk must not prevent restoring the working runtime. Keep
        // both files until the next successful registry write, even on failure.
        next[index].retire(success ? previous.archiveID : active.archiveID)
        installed = next
        save()
        if !success {
            unload(entry.id)
            if restart && previous.isOn { Task { await load(previous) } }
        }
    }

    @discardableResult
    private func load(_ entry: InstalledExtension) async -> Bool {
        guard currentIndex(entry) != nil else { return false }
        do {
            let webExtension = try await WKWebExtension(resourceBaseURL: archive(of: entry))
            // Turned off or removed while the archive was read.
            guard let index = currentIndex(entry), installed[index].isOn else { return false }
            let current = installed[index]
            try load(webExtension, for: current)
            failed.remove(entry.id)
            return true
        } catch {
            Self.log.error("Extension \(entry.id, privacy: .public) did not start: \(error, privacy: .public)")
            guard let index = currentIndex(entry), installed[index].isOn else { return false }
            failed.insert(entry.id)
            finishUpdate(entry, success: false)
            return false
        }
    }

    private func load(_ webExtension: WKWebExtension, for entry: InstalledExtension) throws {
        unload(entry.id)
        let context = WKWebExtensionContext(for: webExtension)
        // The same address in every run, or its storage and its own pages
        // would start over with each launch.
        context.uniqueIdentifier = entry.id
        context.baseURL = URL(string: "webkit-extension://\(entry.id)")!
        context.isInspectable = Self.isInspectable
        for permission in entry.permissions.union(entry.laterPermissions) {
            context.setPermissionStatus(.grantedExplicitly, for: WKWebExtension.Permission(permission))
        }
        for site in entry.allowedSites {
            guard let pattern = try? WKWebExtension.MatchPattern(string: site) else { continue }
            context.setPermissionStatus(.grantedExplicitly, for: pattern)
        }
        for site in entry.deniedSites ?? [] {
            guard let pattern = try? WKWebExtension.MatchPattern(string: site) else { continue }
            context.setPermissionStatus(.deniedExplicitly, for: pattern)
        }
        try controller.load(context)
        contexts[entry.id] = (context, entry.archiveID)
        // The next version may look different.
        restingIcons[entry.id] = nil
        for name in [WKWebExtensionContext.grantedPermissionsWereRemovedNotification,
                     WKWebExtensionContext.grantedPermissionMatchPatternsWereRemovedNotification] {
            NotificationCenter.default.addObserver(self, selector: #selector(grantsRemoved(_:)), name: name, object: context)
        }
        actionChanges += 1
        if webExtension.hasBackgroundContent {
            startingBackgrounds.insert(entry.id)
            context.loadBackgroundContent { [weak self, weak context] error in
                Task { @MainActor in
                    guard let self, let context, self.runningContext(for: entry) === context else { return }
                    self.startingBackgrounds.remove(entry.id)
                    if let error {
                        Self.log.error("Background of \(entry.id) failed: \(error)")
                        self.failed.insert(entry.id)
                        self.unload(entry.id)
                    }
                    self.finishUpdate(entry, success: error == nil)
                }
            }
        } else {
            finishUpdate(entry, success: true)
        }
    }

    private static var isInspectable: Bool {
        #if DEBUG
        true
        #else
        false
        #endif
    }

    /// Optional access can also be withdrawn from an extension's own UI.
    /// Keep patterns explicitly switched off in Tara available for re-enabling.
    @objc private func grantsRemoved(_ notification: Notification) {
        guard let context = notification.object as? WKWebExtensionContext,
              contexts[context.uniqueIdentifier]?.context === context else { return }
        remember(context) { entry in
            if notification.name == WKWebExtensionContext.grantedPermissionsWereRemovedNotification {
                entry.laterPermissions.formIntersection(context.grantedPermissions.keys.map(\.rawValue))
            } else {
                let granted = Set(context.grantedPermissionMatchPatterns.keys.map(\.string))
                entry.laterSites.formIntersection(granted.union(entry.deniedSites ?? []))
            }
        }
    }

    private func unload(_ id: String) {
        startingBackgrounds.remove(id)
        guard let context = contexts.removeValue(forKey: id)?.context else { return }
        NotificationCenter.default.removeObserver(self, name: nil, object: context)
        try? controller.unload(context)
        actionChanges += 1
    }

    // MARK: - Installing

    private func mozillaCandidate(for id: String, listing: MozillaPackage.Listing) async throws -> ExtensionCandidate {
        let (file, response) = try await session.download(from: listing.currentVersion.file.url)
        defer { try? FileManager.default.removeItem(at: file) }
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw ExtensionInstallError.download }
        let archive = FileManager.default.temporaryDirectory.appendingPathComponent("extension-\(UUID().uuidString).zip")
        do {
            try await Task.detached(priority: .userInitiated) {
                try MozillaPackage.verify(file, listing: listing, to: archive)
            }.value
            var candidate = try await candidate(for: id, archive: archive)
            guard candidate.webExtension.version == listing.currentVersion.version else { throw ExtensionInstallError.damaged }
            candidate.mozillaGUID = listing.guid
            return candidate
        } catch {
            try? FileManager.default.removeItem(at: archive)
            throw (error as? ExtensionInstallError) ?? .damaged
        }
    }

    func localCandidate(from file: URL, replacing target: String? = nil) async throws -> ExtensionCandidate {
        _ = controller
        let archive = FileManager.default.temporaryDirectory.appendingPathComponent("extension-\(UUID()).zip")
        do {
            let digest = try await Task.detached(priority: .userInitiated) {
                try MozillaPackage.importFile(file, to: archive)
            }.value
            try Task.checkCancellation()
            let duplicate = installed.first { ExtensionStore.isLocal($0.id) && $0.localDigest == digest }
            let id = target ?? duplicate?.id ?? "local-\(UUID().uuidString)"
            guard ExtensionStore.isLocal(id), target == nil || installed.contains(where: { $0.id == id }),
                  duplicate == nil || duplicate?.id == id else { throw ExtensionInstallError.wrongFile }
            let previous = installed.first { $0.id == id }
            var result = try await candidate(for: id, archive: archive)
            result.localDigest = digest
            result.replacingArchive = previous?.archiveID
            if let previous, previous.localDigest != digest, previous.name != result.webExtension.displayName {
                throw ExtensionInstallError.wrongFile
            }
            return result
        } catch {
            try? FileManager.default.removeItem(at: archive)
            if let failure = error as? ExtensionInstallError, failure != .damaged { throw failure }
            throw ExtensionInstallError.invalidFile
        }
    }

    /// Downloads and checks an extension. Nothing of it runs before `install`.
    func candidate(for id: String) async throws -> ExtensionCandidate {
        // Old enough by the time the reader has decided.
        _ = controller
        if MozillaPackage.slug(id) != nil {
            let listing = try await MozillaPackage.listing(id, session: session)
            return try await mozillaCandidate(for: id, listing: listing)
        }
        guard ExtensionStore.isExtensionID(id) else { throw ExtensionInstallError.unsupported }
        let package: Data
        do {
            let (file, response) = try await session.download(from: ExtensionStore.packageURL(of: id))
            defer { try? FileManager.default.removeItem(at: file) }
            let size = try file.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
            // The store answers 204 for what it does not offer this browser.
            guard (response as? HTTPURLResponse)?.statusCode == 200, size > 0 else {
                throw ExtensionInstallError.unsupported
            }
            guard size <= Self.packageLimit else { throw ExtensionInstallError.unsupported }
            package = try Data(contentsOf: file)
        } catch let error as ExtensionInstallError {
            throw error
        } catch {
            throw ExtensionInstallError.download
        }
        let archive = FileManager.default.temporaryDirectory
            .appendingPathComponent("extension-\(UUID().uuidString).zip")
        do {
            try await Task.detached(priority: .userInitiated) {
                try ExtensionPackage.archive(in: package, for: id).write(to: archive)
            }.value
        } catch {
            throw ExtensionInstallError.damaged
        }
        return try await candidate(for: id, archive: archive)
    }

    func candidate(for id: String, archive: URL) async throws -> ExtensionCandidate {
        do {
            let webExtension = try await WKWebExtension(resourceBaseURL: archive)
            guard webExtension.manifest["theme"] == nil, webExtension.manifest["app"] == nil else {
                throw ExtensionInstallError.notAnExtension
            }
            // WebKit can parse a persistent background page but refuses to
            // load it on iOS. Manifest v2 defaults to persistent when omitted.
            if let background = webExtension.manifest["background"] as? [String: Any] {
                let legacy = (webExtension.manifest["manifest_version"] as? Int) == 2
                if webExtension.hasPersistentBackgroundContent || (background["persistent"] as? Bool ?? legacy) {
                    throw ExtensionInstallError.persistentBackground
                }
            }
            // The browser waits at most three seconds for a page. Finish
            // WebKit's installation grace period before publishing the entry
            // or recreating web views, so it never consumes that budget.
            if !installed.contains(where: { $0.id == id }) {
                try await waitUntilNewCounts()
            }
            try Task.checkCancellation()
            return ExtensionCandidate(
                id: id, archive: archive, webExtension: webExtension,
                access: ExtensionAccess.summary(of: webExtension)
            )
        } catch {
            try? FileManager.default.removeItem(at: archive)
            Self.log.error("Extension \(id, privacy: .public) refused: \(error, privacy: .public)")
            throw (error as? ExtensionInstallError) ?? .unsupported
        }
    }

    /// Installs or updates to a checked package, with everything it asks for
    /// allowed: the reader has just seen the list, or allowed it before.
    func install(_ candidate: ExtensionCandidate) throws {
        let webExtension = candidate.webExtension
        var entry = installed.first { $0.id == candidate.id }
            ?? InstalledExtension(id: candidate.id, name: "", version: "", permissions: [], sites: [])
        if MozillaPackage.slug(candidate.id) != nil {
            guard let guid = candidate.mozillaGUID, !guid.isEmpty,
                  entry.mozillaGUID == nil || entry.mozillaGUID == guid,
                  !installed.contains(where: { $0.id != candidate.id && $0.mozillaGUID == guid }) else {
                throw ExtensionInstallError.damaged
            }
            entry.mozillaGUID = guid
        }
        if ExtensionStore.isLocal(candidate.id) {
            guard let digest = candidate.localDigest else { throw ExtensionInstallError.invalidFile }
            guard entry.archiveID == candidate.replacingArchive,
                  !installed.contains(where: { $0.id != candidate.id && $0.localDigest == digest }) else {
                throw ExtensionInstallError.outdated
            }
            entry.localDigest = digest
            // A replacement may be unsigned. Never inherit optional grants.
            entry.laterPermissions = []
            entry.laterSites = []
        }
        entry.name = webExtension.displayName ?? candidate.id
        entry.version = webExtension.version ?? "0"
        entry.permissions = Self.permissions(of: webExtension)
        entry.sites = Self.sites(of: webExtension)
        entry.heldVersion = nil

        let manager = FileManager.default
        try manager.createDirectory(at: directory, withIntermediateDirectories: true)
        var next = installed
        if let index = currentIndex(entry) {
            let previous = installed[index]
            guard previous.isOn, previous.pendingRemoval != true else { throw ExtensionInstallError.disabled }
            guard previous.recovery == nil, ExtensionStore.isLocal(entry.id) || ExtensionStore.isNewer(entry.version, than: previous.version) else {
                throw ExtensionInstallError.outdated
            }
            entry.recovery = .previous(previous)
            entry.archiveID = UUID()
            next[index] = entry
        } else {
            entry.archiveID = UUID()
            next.append(entry)
        }
        let target = archive(of: entry)
        try manager.moveItem(at: candidate.archive, to: target)
        do { try persist(next) } catch {
            try? manager.removeItem(at: target)
            throw error
        }
        guard entry.isOn else { return }
        if entry.recovery != nil {
            // The durable registry now describes the replacement. No old
            // context may receive its grants while the archive opens.
            unload(entry.id)
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(15))
                // The archive ID and recovery guard also reject late callbacks.
                self?.finishUpdate(entry, success: false)
            }
        }
        Task {
            await start()
            // The first startup may already have loaded this archive. An
            // installation that arrived during startup still needs loading.
            guard currentIndex(entry) != nil, !failed.contains(entry.id) || entry.recovery != nil,
                  runningContext(for: entry) == nil else { return }
            await load(entry)
        }
    }

    /// A staged package can be rolled back, disabled or removed while
    /// WebKit starts it. Only report success for the exact running archive.
    func didStart(_ staged: InstalledExtension) async -> Bool {
        let deadline = ContinuousClock.now + .seconds(16)
        while let index = currentIndex(staged), installed[index].isOn, .now < deadline {
            if installed[index].recovery == nil {
                if failed.contains(staged.id) { return false }
                if isReady(staged.id), runningContext(for: staged) != nil {
                    return !unsavedChanges
                }
            }
            do { try await Task.sleep(for: .milliseconds(100)) } catch { return false }
        }
        return false
    }

    /// An extension sets itself up when it is told it was installed.
    private func waitUntilNewCounts() async throws {
        _ = controller
        guard let controllerMadeAt else { return }
        try await Task.sleep(until: controllerMadeAt + newAfter, clock: .continuous)
    }

    /// Throws away a package the reader decided against.
    func discard(_ candidate: ExtensionCandidate) {
        try? FileManager.default.removeItem(at: candidate.archive)
    }

    func setAccess(_ allowed: Bool, to site: String, for id: String) throws {
        guard let index = installed.firstIndex(where: { $0.id == id }),
              installed[index].pendingRemoval != true else { return }
        let sites = installed[index].patterns(for: site)
        guard !sites.isEmpty else { return }
        for pattern in sites { _ = try WKWebExtension.MatchPattern(string: pattern) }
        var next = installed
        var denied = next[index].deniedSites ?? []
        if allowed { denied.subtract(sites) } else { denied.formUnion(sites) }
        next[index].deniedSites = denied
        try persist(next)
        // WebKit can leave registered content scripts active after live
        // permission changes. Build a fresh context with the saved grants
        // before any further navigation can use this extension.
        guard let webExtension = runningContext(for: next[index])?.webExtension else { return }
        do {
            try load(webExtension, for: next[index])
        } catch {
            failed.insert(id)
            finishUpdate(next[index], success: false)
            Self.log.error("Extension failed to reload after access change: \(error)")
        }
    }

    func setOn(_ isOn: Bool, _ id: String) throws {
        guard let index = installed.firstIndex(where: { $0.id == id }),
              installed[index].pendingRemoval != true, installed[index].isOn != isOn else { return }
        var next = installed
        let staged = installed[index]
        if !isOn, let previous = staged.rollbackVersion(failed: false) {
            next[index] = previous
            next[index].retire(staged.archiveID)
        }
        next[index].isOn = isOn
        try persist(next)
        if isOn {
            failed.remove(id)
            let entry = installed[index]
            Task { await load(entry) }
        } else {
            unload(id)
        }
    }

    /// Persist the intent before touching data. The ID stays reserved until
    /// WebKit and the filesystem have both completed the removal.
    func remove(_ id: String) throws {
        guard let index = installed.firstIndex(where: { $0.id == id }) else { return }
        var next = installed
        next[index].isOn = false
        next[index].pendingRemoval = true
        try persist(next)
        failed.remove(id)
        unload(id)
        resumeRemoval(installed[index])
    }

    private func resumeRemoval(_ entry: InstalledExtension) {
        let id = entry.id
        guard removing.insert(id).inserted else { return }
        Task {
            defer { removing.remove(id) }
            // Session storage belongs to the unloaded context. Querying it
            // after unload yields a session calculation error on iOS, even
            // when the persistent stores were successfully cleared.
            let types = WKWebExtensionController.allExtensionDataTypes.subtracting([.session])
            let records = await controller.dataRecords(ofTypes: types).filter { $0.uniqueIdentifier == id }
            if !records.isEmpty {
                guard await clearRecords(controller, records) else { return }
                let remaining = await controller.dataRecords(ofTypes: types)
                guard remaining.allSatisfy({ $0.uniqueIdentifier != id ||
                    ($0.errors.isEmpty && $0.totalSizeInBytes == 0) }) else { return }
            }
            do {
                var files = [archive(of: entry)] + (entry.retiredArchiveIDs ?? []).map { archive($0, of: entry) }
                if case .previous(let previous) = entry.recovery { files.append(archive(of: previous)) }
                for file in files {
                    do { try deleteArchive(file) }
                    catch CocoaError.fileNoSuchFile { continue }
                }
                let next = installed.filter { $0.id != id }
                try persist(next)
            } catch {
                Self.log.error("Extension removal incomplete: \(error)")
            }
        }
    }

    private func archive(_ id: UUID?, of entry: InstalledExtension) -> URL {
        directory.appendingPathComponent((id?.uuidString ?? entry.id) + ".zip")
    }

    /// Only run after reading or committing the registry. A crash before
    /// the next write merely retries a deletion of an already missing file.
    private func cleaningRetiredArchives(in entries: [InstalledExtension]) -> [InstalledExtension] {
        var result = entries
        for (index, entry) in entries.enumerated() where entry.retiredArchiveIDs != nil {
            var remaining = Set<UUID?>()
            for id in entry.retiredArchiveIDs ?? [] {
                do { try deleteArchive(archive(id, of: entry)) }
                catch CocoaError.fileNoSuchFile { continue }
                catch {
                    remaining.insert(id)
                    Self.log.error("Retired archive cleanup deferred: \(error)")
                }
            }
            result[index].retiredArchiveIDs = remaining.isEmpty ? nil : remaining
        }
        return result
    }

    private func persist(_ entries: [InstalledExtension]) throws {
        guard !registryUnreadable else { throw ExtensionInstallError.storage }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try JSONEncoder().encode(entries)
            .write(to: directory.appendingPathComponent("installed.json"), options: .atomic)
        installed = cleaningRetiredArchives(in: entries)
        unsavedChanges = false
    }

    private func save() {
        do { try persist(installed) } catch {
            unsavedChanges = true
            Self.log.error("Extensions not saved: \(error, privacy: .public)")
        }
    }

    private static func permissions(of webExtension: WKWebExtension) -> Set<String> {
        Set(webExtension.requestedPermissions.map(\.rawValue))
    }

    private static func sites(of webExtension: WKWebExtension) -> Set<String> {
        Set(webExtension.allRequestedMatchPatterns.map(\.string))
    }

    // MARK: - Updates

    static func updateDue(in defaults: UserDefaults = .standard, now: Date = Date()) -> Bool {
        let last = defaults.double(forKey: lastUpdateCheckKey)
        let elapsed = now.timeIntervalSince1970 - last
        return last == 0 || elapsed < 0 || elapsed >= 86_400
    }

    /// The scene owns the timer. Recheck on foregrounding even when the app
    /// survived overnight. An update already in progress may finish in peace.
    func runAutomaticUpdates() async {
        while !Task.isCancelled {
            if installed.contains(where: { $0.checksStore }), Self.updateDue() {
                await start()
                guard !Task.isCancelled else { return }
                await Task { await checkForUpdates(automatic: true) }.value
            }
            do { try await Task.sleep(for: .seconds(3600)) } catch { return }
        }
    }

    func checkForUpdates(automatic: Bool = false) async {
        guard !isCheckingForUpdates, !automatic || Self.updateDue() else { return }
        if unsavedChanges { save() }
        isCheckingForUpdates = true
        updateNotice = nil
        var attempted = 0
        var errors = 0
        var updated = 0
        var held = 0
        defer {
            isCheckingForUpdates = false
            if !automatic {
                if errors > 0 { updateNotice = "Some extensions couldn’t be updated. Try again later." }
                else if attempted == 0 { updateNotice = "No enabled extensions to check." }
                else if held > 0 { updateNotice = "Some updates need review. Check the extension list." }
                else if updated > 0 { updateNotice = "Extensions updated." }
                else { updateNotice = "Enabled extensions are up to date." }
            }
        }
        guard installed.contains(where: { $0.checksStore }) else { return }
        UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: Self.lastUpdateCheckKey)
        for entry in installed where entry.checksStore {
            guard let current = currentIndex(entry), installed[current].isOn else { continue }
            attempted += 1
            let update: ExtensionCandidate
            do {
                guard let available = try await availableUpdate(for: entry, automatic: automatic) else { continue }
                update = available
            } catch {
                errors += 1
                continue
            }
            guard let index = currentIndex(entry), installed[index].isOn else {
                discard(update)
                continue
            }
            switch applyUpdate(update) {
            case .applied:
                if let staged = installed.first(where: { $0.id == entry.id }), await didStart(staged) {
                    updated += 1
                } else { errors += 1 }
            case .held:
                if installed[index].failedUpdateVersion == installed[index].heldVersion { errors += 1 }
                else { held += 1 }
            case .failed: errors += 1
            case .ignored: break
            }
        }
    }

    private func availableUpdate(for entry: InstalledExtension, automatic: Bool) async throws -> ExtensionCandidate? {
        if let guid = entry.mozillaGUID {
            let listing = try await MozillaPackage.listing(entry.id, session: session)
            guard listing.guid == guid else { throw ExtensionInstallError.damaged }
            guard ExtensionStore.isNewer(listing.currentVersion.version, than: entry.version),
                  !automatic || entry.heldVersion != listing.currentVersion.version else { return nil }
            return try await mozillaCandidate(for: entry.id, listing: listing)
        }
        let (data, response) = try await session.data(from: ExtensionStore.updateCheckURL(of: entry.id))
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              let version = ExtensionStore.currentVersion(in: String(decoding: data, as: UTF8.self)) else {
            throw ExtensionInstallError.download
        }
        guard ExtensionStore.isNewer(version, than: entry.version),
              !automatic || entry.heldVersion != version else { return nil }
        return try await candidate(for: entry.id)
    }

    enum UpdateResult { case applied, held, failed, ignored }

    /// An update that asks for nothing new goes on by itself. One that wants
    /// more waits for the reader.
    @discardableResult
    func applyUpdate(_ update: ExtensionCandidate) -> UpdateResult {
        guard !ExtensionStore.isLocal(update.id), let index = installed.firstIndex(where: { $0.id == update.id }) else {
            discard(update)
            return .ignored
        }
        let entry = installed[index]
        guard let version = update.webExtension.version, ExtensionStore.isNewer(version, than: entry.version) else {
            discard(update)
            return .ignored
        }
        let asksForMore = !Self.permissions(of: update.webExtension)
            .isSubset(of: entry.permissions.union(entry.laterPermissions))
            || !Self.sites(of: update.webExtension).isSubset(of: entry.sites.union(entry.laterSites))
        do {
            if asksForMore || entry.heldVersion == version || !update.warnings.isEmpty {
                var next = installed
                next[index].heldVersion = version
                try persist(next)
                discard(update)
                return .held
            }
            try install(update)
            return .applied
        } catch {
            discard(update)
            return .failed
        }
    }

    // MARK: - Tabs

    func tab(for model: MiniBrowserModel) -> ExtensionTab? { tabs.first { $0.model === model } }

    /// Tells the extensions which pages opened, closed or came to the front.
    func pagesDidChange() {
        guard let pages else { return }
        // A link's preview counts as a tab, or scripts running in it would
        // speak for a page nobody knows.
        var models: [MiniBrowserModel] = []
        for store in [pages, linkSheetPages].compactMap({ $0 }) {
            // A page moving from the sheet to the tabs is in both for a moment.
            for model in store.pages.map(\.model) + [store.peek].compactMap({ $0 })
            where !model.isPrivate && !models.contains(where: { $0 === model }) {
                models.append(model)
            }
        }
        let previous = tabs
        let previousActive = activeTab
        tabs = models.map { model in
            previous.first { $0.model === model } ?? ExtensionTab(model: model, center: self)
        }
        activeTab = frontPages?.active.flatMap { tab(for: $0.model) }
        let closed = previous.filter { old in !tabs.contains { $0 === old } }
        for tab in closed { tab.invalidate() }
        // An extension asks for the open tabs itself when it starts.
        guard !contexts.isEmpty else { return }
        for tab in tabs where !previous.contains(where: { $0 === tab }) { controller.didOpenTab(tab) }
        for tab in closed {
            controller.didCloseTab(tab, windowIsClosing: false)
        }
        guard activeTab !== previousActive else { return }
        if case .popup = sheet { sheet = nil }
        if let activeTab {
            if previousActive == nil { controller.didFocusWindow(window) }
            controller.didActivateTab(activeTab, previousActiveTab: previousActive)
        } else {
            controller.didFocusWindow(nil)
        }
    }

    func pageDidChange(_ model: MiniBrowserModel, _ properties: WKWebExtension.TabChangedProperties) {
        guard !contexts.isEmpty, let tab = tab(for: model) else { return }
        if tab === activeTab, (properties.contains(.URL) || (properties.contains(.loading) && model.isLoading)), case .popup = sheet { sheet = nil }
        controller.didChangeTabProperties(properties, for: tab)
    }

    // MARK: - Running an action

    func action(of id: String) -> WKWebExtension.Action? { context(of: id)?.action(for: activeTab) }

    /// A tap on the extension's button: its popup comes up, or it does what
    /// it does without one.
    func perform(_ id: String) {
        guard let context = context(of: id) else { return }
        if context.action(for: activeTab)?.presentsPopup != true { sheet = nil }
        context.performAction(for: activeTab)
    }

    func hasOptions(_ id: String) -> Bool {
        // Read, so the row comes once the extension has started.
        _ = actionChanges
        return context(of: id)?.optionsPageURL != nil
    }

    func optionsPage(of id: String) -> ExtensionPage? {
        guard let context = context(of: id), let url = context.optionsPageURL else { return nil }
        return ExtensionPage(url: url, context: context, center: self)
    }

    @discardableResult
    func showPage(_ url: URL, of context: WKWebExtensionContext) -> ExtensionPage? {
        guard let page = ExtensionPage(url: url, context: context, center: self) else { return nil }
        sheet = .page(page)
        return page
    }

    func close(_ page: ExtensionPage) {
        if case .page(let shown) = sheet, shown === page { sheet = nil }
        if settingsPage === page { settingsPage = nil }
    }

    /// A link on an extension's own page leads to the web.
    func leave(_ page: ExtensionPage, for url: URL) {
        close(page)
        BrowserExtensions.openInBrowser?(url)
    }
}

// MARK: - What extensions ask for

@available(iOS 18.4, *)
extension ExtensionCenter: WKWebExtensionControllerDelegate {
    func webExtensionController(
        _ controller: WKWebExtensionController, openWindowsFor extensionContext: WKWebExtensionContext
    ) -> [any WKWebExtensionWindow] {
        [window]
    }

    func webExtensionController(
        _ controller: WKWebExtensionController, focusedWindowFor extensionContext: WKWebExtensionContext
    ) -> (any WKWebExtensionWindow)? {
        // In a private page the extensions see no window in front.
        frontPages?.active?.model.isPrivate == true ? nil : window
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        openNewTabUsing configuration: WKWebExtension.TabConfiguration,
        for extensionContext: WKWebExtensionContext,
        completionHandler: @escaping ((any WKWebExtensionTab)?, (any Error)?) -> Void
    ) {
        completionHandler(
            open(
                configuration.url, of: extensionContext,
                after: configuration.parentTab as? ExtensionTab, inFront: configuration.shouldBeActive
            ),
            nil
        )
    }

    /// There is one window: what should open in another opens as tabs here.
    func webExtensionController(
        _ controller: WKWebExtensionController,
        openNewWindowUsing configuration: WKWebExtension.WindowConfiguration,
        for extensionContext: WKWebExtensionContext,
        completionHandler: @escaping ((any WKWebExtensionWindow)?, (any Error)?) -> Void
    ) {
        for url in configuration.tabURLs { _ = open(url, of: extensionContext, after: nil, inFront: true) }
        completionHandler(window, nil)
    }

    private func open(
        _ url: URL?, of context: WKWebExtensionContext, after opener: ExtensionTab?, inFront: Bool
    ) -> (any WKWebExtensionTab)? {
        if let url, Self.isExtensionPage(url) { return showPage(url, of: context) }
        guard let url = BrowserNavigationPolicy.sameTabURL(url) else { return nil }
        // A popup would stay over the page it just opened.
        if inFront, case .popup = sheet { sheet = nil }
        return (inFront ? frontPages : pages)?.openFromExtension(url, after: opener?.model, inFront: inFront).flatMap { tab(for: $0.model) }
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        openOptionsPageFor extensionContext: WKWebExtensionContext,
        completionHandler: @escaping ((any Error)?) -> Void
    ) {
        if let url = extensionContext.optionsPageURL { showPage(url, of: extensionContext) }
        completionHandler(nil)
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        promptForPermissions permissions: Set<WKWebExtension.Permission>,
        in tab: (any WKWebExtensionTab)?,
        for extensionContext: WKWebExtensionContext,
        completionHandler: @escaping (Set<WKWebExtension.Permission>, Date?) -> Void
    ) {
        let wanted = ExtensionAccess.describe(permissions: Set(permissions.map(\.rawValue)), hosts: [], allSites: false)
        ask(extensionContext, for: wanted.map(\.text)) { [weak self] allowed in
            if allowed {
                self?.remember(extensionContext) { $0.laterPermissions.formUnion(permissions.map(\.rawValue)) }
            }
            completionHandler(allowed ? permissions : [], nil)
        }
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        promptForPermissionToAccess urls: Set<URL>,
        in tab: (any WKWebExtensionTab)?,
        for extensionContext: WKWebExtensionContext,
        completionHandler: @escaping (Set<URL>, Date?) -> Void
    ) {
        let hosts = Set(urls.compactMap(\.host))
        let wanted = ExtensionAccess.describe(permissions: [], hosts: hosts, allSites: false)
        ask(extensionContext, for: wanted.map(\.text)) { allowed in
            completionHandler(allowed ? urls : [], nil)
        }
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        promptForPermissionMatchPatterns matchPatterns: Set<WKWebExtension.MatchPattern>,
        in tab: (any WKWebExtensionTab)?,
        for extensionContext: WKWebExtensionContext,
        completionHandler: @escaping (Set<WKWebExtension.MatchPattern>, Date?) -> Void
    ) {
        let wanted = ExtensionAccess.describe(
            permissions: [],
            hosts: Set(matchPatterns.compactMap(\.host)),
            allSites: matchPatterns.contains { $0.matchesAllHosts }
        )
        ask(extensionContext, for: wanted.map(\.text)) { [weak self] allowed in
            if allowed {
                self?.remember(extensionContext) { $0.laterSites.formUnion(matchPatterns.map(\.string)) }
            }
            completionHandler(allowed ? matchPatterns : [], nil)
        }
    }

    private func ask(
        _ context: WKWebExtensionContext, for wanted: [String], _ answer: @escaping @MainActor (Bool) -> Void
    ) {
        ExtensionQuestion.ask(
            title: "“\(context.webExtension.displayName ?? "Extension")” asks for more access",
            message: wanted.joined(separator: "\n"),
            yes: "Allow", no: "Don't Allow"
        ) { [weak self, weak context] allowed in
            guard let context, self?.contexts[context.uniqueIdentifier]?.context === context else { return answer(false) }
            answer(allowed)
        }
    }

    private func remember(_ context: WKWebExtensionContext, _ change: (inout InstalledExtension) -> Void) {
        guard let index = installed.firstIndex(where: { $0.id == context.uniqueIdentifier }) else { return }
        change(&installed[index])
        save()
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        didUpdate action: WKWebExtension.Action,
        forExtensionContext context: WKWebExtensionContext
    ) {
        actionChanges += 1
    }

    func webExtensionController(
        _ controller: WKWebExtensionController,
        presentActionPopup action: WKWebExtension.Action,
        for context: WKWebExtensionContext,
        completionHandler: @escaping ((any Error)?) -> Void
    ) {
        sheet = .popup(ExtensionPopup(title: context.webExtension.displayName ?? "", action: action))
        completionHandler(nil)
    }
}

// MARK: - For the browser

/// The browser's side of extensions, callable on every iOS version. Below
/// 18.4 there are none, and nothing here does anything.
@MainActor
enum BrowserExtensions {
    enum PageChange { case loading, title, url }

    /// Opens a page in the browser from anywhere, Settings included.
    static var openInBrowser: ((URL) -> Void)?

    static var isAvailable: Bool {
        if #available(iOS 18.4, *) { return true }
        return false
    }

    static var hasRunning: Bool {
        guard #available(iOS 18.4, *) else { return false }
        return !ExtensionCenter.shared.enabled.isEmpty
    }

    // MARK: Single extensions in the page menu

    static var installed: [InstalledExtension] {
        guard #available(iOS 18.4, *) else { return [] }
        return ExtensionCenter.shared.installed.filter { $0.pendingRemoval != true }
    }

    /// False when the list of installed extensions could not be read, which
    /// says nothing about what is installed.
    static var knowsInstalled: Bool {
        guard #available(iOS 18.4, *) else { return true }
        return !ExtensionCenter.shared.registryUnreadable
    }

    static func isRunning(_ id: String) -> Bool {
        guard #available(iOS 18.4, *) else { return false }
        return ExtensionCenter.shared.enabled.contains { $0.id == id }
    }

    static func loadIcons() async {
        guard #available(iOS 18.4, *) else { return }
        await ExtensionCenter.shared.loadRestingIcons()
    }

    /// The button's icon on the page in front, as the extension changes it.
    static func icon(of id: String, side: CGFloat) -> UIImage? {
        guard #available(iOS 18.4, *) else { return nil }
        let center = ExtensionCenter.shared
        _ = center.actionChanges
        return center.action(of: id)?.icon(for: CGSize(width: side, height: side)) ?? center.icon(of: id, size: side)
    }

    static func badge(of id: String) -> String {
        guard #available(iOS 18.4, *) else { return "" }
        _ = ExtensionCenter.shared.actionChanges
        return ExtensionCenter.shared.action(of: id)?.badgeText ?? ""
    }

    static func canPerform(_ id: String) -> Bool {
        guard #available(iOS 18.4, *) else { return false }
        _ = ExtensionCenter.shared.actionChanges
        return ExtensionCenter.shared.action(of: id)?.isEnabled == true
    }

    static func perform(_ id: String) {
        guard #available(iOS 18.4, *) else { return }
        ExtensionCenter.shared.perform(id)
    }

    /// Follows the app's own pages. The tests' stores stay out of it.
    static func connect(_ pages: OpenPagesStore) {
        guard #available(iOS 18.4, *) else { return }
        ExtensionCenter.shared.follow(pages)
    }

    static func connectLinkSheet(_ pages: OpenPagesStore) {
        guard #available(iOS 18.4, *) else { return }
        ExtensionCenter.shared.linkSheetPages = pages
        pages.onPagesChange = { ExtensionCenter.shared.pagesDidChange() }
    }

    /// WebKit takes its controller at creation. Attach it even while empty
    /// so installing the first extension never tears down a live document.
    static func prepare(_ configuration: WKWebViewConfiguration, for model: MiniBrowserModel) {
        guard #available(iOS 18.4, *), !model.isPrivate else { return }
        // A window a page opened brings its controller along.
        guard configuration.webExtensionController == nil else { return }
        configuration.webExtensionController = ExtensionCenter.shared.controller
    }

    /// Whether a page's first load has to wait for the extensions.
    static var isStarting: Bool {
        guard #available(iOS 18.4, *) else { return false }
        return !ExtensionCenter.shared.installed.isEmpty && !ExtensionCenter.shared.hasStarted
    }

    /// Starts the extensions, for a page to load after. An extension that
    /// takes too long is not worth an empty screen: the page goes ahead.
    static func waitForStart() async {
        guard #available(iOS 18.4, *) else { return }
        Task { await ExtensionCenter.shared.start() }
        let deadline = ContinuousClock.now + .seconds(3)
        while isStarting, .now < deadline { try? await Task.sleep(for: .milliseconds(30)) }
    }

    static func pageDidChange(_ model: MiniBrowserModel?, _ change: PageChange) {
        guard #available(iOS 18.4, *), let model else { return }
        let property: WKWebExtension.TabChangedProperties = switch change {
        case .loading: .loading
        case .title: .title
        case .url: .URL
        }
        ExtensionCenter.shared.pageDidChange(model, property)
    }
}

@available(iOS 18.4, *)
extension ExtensionCenter {
    func follow(_ pages: OpenPagesStore) {
        self.pages = pages
        pages.onPagesChange = { [weak self] in self?.pagesDidChange() }
        pagesDidChange()
    }
}
