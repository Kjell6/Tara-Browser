import os
import UIKit
import WebKit

/// An extension the reader installed, and everything they allowed it.
struct InstalledExtension: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    var version: String
    var isOn = true
    /// What the extension asked for when it was installed, all of it allowed.
    var permissions: Set<String>
    var sites: Set<String>
    /// Allowed later, when the extension asked while running.
    var laterPermissions: Set<String> = []
    var laterSites: Set<String> = []
    /// A newer version that wants more than was allowed. It waits for the
    /// reader; until then the installed one keeps running.
    var heldVersion: String?
}

/// A package that is downloaded and checked but not installed yet.
@available(iOS 18.4, *)
struct ExtensionCandidate {
    let id: String
    let archive: URL
    let webExtension: WKWebExtension
    let access: [ExtensionAccess]
}

enum ExtensionInstallError: Error, Equatable {
    case download
    case damaged
    /// WebKit on iPhone cannot run what the package asks for.
    case unsupported
    /// A theme or a Chrome app: nothing a page could use.
    case notAnExtension

    var message: String {
        switch self {
        case .download: "The extension couldn't be downloaded. Check your connection and try again."
        case .damaged: "The download didn't match the extension in the store, so it wasn't installed."
        case .unsupported: "This extension needs features that aren't available on iPhone and iPad."
        case .notAnExtension: "This is a theme or an app for Chrome, not an extension."
        }
    }
}

/// What is up over the browser for extensions.
@available(iOS 18.4, *)
enum ExtensionSheet: Identifiable {
    case install(String)
    /// The extensions of the page on screen, one tap from the page menu.
    case actions
    case page(ExtensionPage)

    var id: String {
        switch self {
        case .install(let id): "install-\(id)"
        case .actions: "actions"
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
        configuration: .default()
    )

    private static let log = Logger(subsystem: "de.kjell.zencompanion", category: "extensions")
    private static let lastUpdateCheckKey = "extensions.lastUpdateCheck"
    private static let packageLimit = 200_000_000

    private(set) var installed: [InstalledExtension]
    /// Extensions WebKit refused to start, with nothing the reader can do.
    private(set) var failed: Set<String> = []
    private(set) var isCheckingForUpdates = false
    /// Bumped when an extension changes its icon, badge or title.
    private(set) var actionChanges = 0
    var sheet: ExtensionSheet?
    var popup: ExtensionPopup?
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
    @ObservationIgnored private(set) lazy var window = ExtensionWindow(center: self)
    /// The tabs extensions were last told about.
    @ObservationIgnored private(set) var tabs: [ExtensionTab] = []
    @ObservationIgnored private(set) var activeTab: ExtensionTab?
    @ObservationIgnored private var contexts: [String: WKWebExtensionContext] = [:]
    @ObservationIgnored private var starting: Task<Void, Never>?
    @ObservationIgnored private(set) var hasStarted = false
    /// Extensions whose background script is still being loaded.
    @ObservationIgnored private var startingBackgrounds: Set<String> = []
    @ObservationIgnored private let directory: URL
    @ObservationIgnored private let session: URLSession

    init(
        directory: URL, configuration: WKWebExtensionController.Configuration, session: URLSession = .shared,
        newAfter: Duration = .seconds(5.5)
    ) {
        self.newAfter = newAfter
        self.directory = directory
        self.session = session
        let data = try? Data(contentsOf: directory.appendingPathComponent("installed.json"))
        installed = data.flatMap { try? JSONDecoder().decode([InstalledExtension].self, from: $0) } ?? []
        let web = WKWebViewConfiguration()
        web.applicationNameForUserAgent = BrowserNavigationPolicy.safariApplicationName(
            systemVersion: UIDevice.current.systemVersion
        )
        configuration.webViewConfiguration = web
        self.configuration = configuration
        super.init()
    }

    static func isExtensionPage(_ url: URL) -> Bool {
        url.scheme?.lowercased() == "webkit-extension"
    }

    var enabled: [InstalledExtension] { installed.filter { $0.isOn && !failed.contains($0.id) } }

    func context(of id: String) -> WKWebExtensionContext? { contexts[id] }

    func icon(of id: String, size: CGFloat) -> UIImage? {
        contexts[id]?.webExtension.icon(for: CGSize(width: size, height: size))
    }

    /// What WebKit reports the running extension cannot do here.
    func problems(of id: String) -> [String] {
        guard let context = contexts[id] else { return [] }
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
        checkForUpdatesIfDue()
    }

    private func archive(of id: String) -> URL { directory.appendingPathComponent("\(id).zip") }

    @discardableResult
    private func load(_ entry: InstalledExtension) async -> Bool {
        do {
            let webExtension = try await WKWebExtension(resourceBaseURL: archive(of: entry.id))
            // Turned off or removed while the archive was read.
            guard let current = installed.first(where: { $0.id == entry.id }), current.isOn else { return false }
            try load(webExtension, for: current)
            failed.remove(entry.id)
            return true
        } catch {
            Self.log.error("Extension \(entry.id, privacy: .public) did not start: \(error, privacy: .public)")
            failed.insert(entry.id)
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
        for site in entry.sites.union(entry.laterSites) {
            guard let pattern = try? WKWebExtension.MatchPattern(string: site) else { continue }
            context.setPermissionStatus(.grantedExplicitly, for: pattern)
        }
        try controller.load(context)
        contexts[entry.id] = context
        actionChanges += 1
        if webExtension.hasBackgroundContent {
            startingBackgrounds.insert(entry.id)
            context.loadBackgroundContent { [weak self] error in
                Task { @MainActor in self?.startingBackgrounds.remove(entry.id) }
                guard let error else { return }
                Self.log.error("Background of \(entry.id, privacy: .public): \(error, privacy: .public)")
            }
        }
    }

    private static var isInspectable: Bool {
        #if DEBUG
        true
        #else
        false
        #endif
    }

    private func unload(_ id: String) {
        guard let context = contexts.removeValue(forKey: id) else { return }
        try? controller.unload(context)
        actionChanges += 1
    }

    // MARK: - Installing

    /// Downloads and checks an extension. Nothing of it runs before `install`.
    func candidate(for id: String) async throws -> ExtensionCandidate {
        // Old enough by the time the reader has decided.
        _ = controller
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
        let hadNone = installed.isEmpty
        let webExtension = candidate.webExtension
        var entry = installed.first { $0.id == candidate.id }
            ?? InstalledExtension(id: candidate.id, name: "", version: "", permissions: [], sites: [])
        entry.name = webExtension.displayName ?? candidate.id
        entry.version = webExtension.version ?? "0"
        entry.permissions = Self.permissions(of: webExtension)
        entry.sites = Self.sites(of: webExtension)
        entry.heldVersion = nil

        let manager = FileManager.default
        try manager.createDirectory(at: directory, withIntermediateDirectories: true)
        let target = archive(of: candidate.id)
        if manager.fileExists(atPath: target.path) {
            _ = try manager.replaceItemAt(target, withItemAt: candidate.archive)
        } else {
            try manager.moveItem(at: candidate.archive, to: target)
        }
        if let index = installed.firstIndex(where: { $0.id == entry.id }) {
            installed[index] = entry
        } else {
            installed.append(entry)
        }
        save()
        // Web views only take the controller when they are made.
        if hadNone { pages?.remakeWebViews() }
        guard entry.isOn else { return }
        // From its place on disk: WebKit reads the files as they are needed.
        // The first one starts them all, or the pages waiting for that would
        // start it a second time.
        Task {
            await waitUntilNewCounts()
            if hasStarted { await load(entry) } else { await start() }
        }
    }

    /// An extension sets itself up when it is told it was installed.
    private func waitUntilNewCounts() async {
        _ = controller
        guard let controllerMadeAt else { return }
        try? await Task.sleep(until: controllerMadeAt + newAfter, clock: .continuous)
    }

    /// Throws away a package the reader decided against.
    func discard(_ candidate: ExtensionCandidate) {
        try? FileManager.default.removeItem(at: candidate.archive)
    }

    func setOn(_ isOn: Bool, _ id: String) {
        guard let index = installed.firstIndex(where: { $0.id == id }), installed[index].isOn != isOn else { return }
        installed[index].isOn = isOn
        save()
        if isOn {
            let entry = installed[index]
            Task { await load(entry) }
        } else {
            unload(id)
        }
    }

    /// Takes an extension off the phone with everything it stored.
    func remove(_ id: String) {
        installed.removeAll { $0.id == id }
        failed.remove(id)
        unload(id)
        save()
        try? FileManager.default.removeItem(at: archive(of: id))
        let types = WKWebExtensionController.allExtensionDataTypes
        controller.fetchDataRecords(ofTypes: types) { [controller] records in
            let own = records.filter { $0.uniqueIdentifier == id }
            guard !own.isEmpty else { return }
            controller.removeData(ofTypes: types, from: own) {}
        }
    }

    private func save() {
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            try JSONEncoder().encode(installed)
                .write(to: directory.appendingPathComponent("installed.json"), options: .atomic)
        } catch {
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

    /// Once a day, a while after the start so it never competes with a page.
    private func checkForUpdatesIfDue() {
        guard !installed.isEmpty else { return }
        let last = UserDefaults.standard.double(forKey: Self.lastUpdateCheckKey)
        guard Date().timeIntervalSince1970 - last > 86_400 else { return }
        Task {
            try? await Task.sleep(for: .seconds(20))
            await checkForUpdates()
        }
    }

    func checkForUpdates() async {
        guard !isCheckingForUpdates else { return }
        isCheckingForUpdates = true
        defer { isCheckingForUpdates = false }
        UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: Self.lastUpdateCheckKey)
        for entry in installed {
            guard let (data, _) = try? await session.data(from: ExtensionStore.updateCheckURL(of: entry.id)),
                  let version = ExtensionStore.currentVersion(in: String(decoding: data, as: UTF8.self)),
                  ExtensionStore.isNewer(version, than: entry.version),
                  let update = try? await candidate(for: entry.id) else { continue }
            applyUpdate(update)
        }
    }

    /// An update that asks for nothing new goes on by itself. One that wants
    /// more waits for the reader.
    func applyUpdate(_ update: ExtensionCandidate) {
        guard let index = installed.firstIndex(where: { $0.id == update.id }) else {
            discard(update)
            return
        }
        let entry = installed[index]
        let asksForMore = !Self.permissions(of: update.webExtension)
            .isSubset(of: entry.permissions.union(entry.laterPermissions))
            || !Self.sites(of: update.webExtension).isSubset(of: entry.sites.union(entry.laterSites))
        if asksForMore {
            installed[index].heldVersion = update.webExtension.version
            save()
            discard(update)
        } else {
            do { try install(update) } catch { discard(update) }
        }
    }

    // MARK: - Tabs

    func tab(for model: MiniBrowserModel) -> ExtensionTab? { tabs.first { $0.model === model } }

    /// Tells the extensions which pages opened, closed or came to the front.
    func pagesDidChange() {
        guard let pages else { return }
        // A link's preview counts as a tab, or scripts running in it would
        // speak for a page nobody knows.
        let models = (pages.pages.map(\.model) + [pages.peek].compactMap { $0 }).filter { !$0.isPrivate }
        let previous = tabs
        let previousActive = activeTab
        tabs = models.map { model in
            previous.first { $0.model === model } ?? ExtensionTab(model: model, center: self)
        }
        activeTab = pages.active.flatMap { tab(for: $0.model) }
        // An extension asks for the open tabs itself when it starts.
        guard !contexts.isEmpty else { return }
        for tab in tabs where !previous.contains(where: { $0 === tab }) { controller.didOpenTab(tab) }
        for tab in previous where !tabs.contains(where: { $0 === tab }) {
            controller.didCloseTab(tab, windowIsClosing: false)
        }
        guard activeTab !== previousActive else { return }
        if let activeTab {
            if previousActive == nil { controller.didFocusWindow(window) }
            controller.didActivateTab(activeTab, previousActiveTab: previousActive)
        } else {
            controller.didFocusWindow(nil)
        }
    }

    func pageDidChange(_ model: MiniBrowserModel, _ properties: WKWebExtension.TabChangedProperties) {
        guard !contexts.isEmpty, let tab = tab(for: model) else { return }
        controller.didChangeTabProperties(properties, for: tab)
    }

    // MARK: - Running an action

    func action(of id: String) -> WKWebExtension.Action? { contexts[id]?.action(for: activeTab) }

    /// A tap on the extension's button: its popup comes up, or it does what
    /// it does without one.
    func perform(_ id: String) {
        guard let context = contexts[id] else { return }
        if context.action(for: activeTab)?.presentsPopup != true { sheet = nil }
        context.performAction(for: activeTab)
    }

    func hasOptions(_ id: String) -> Bool {
        // Read, so the row comes once the extension has started.
        _ = actionChanges
        return contexts[id]?.optionsPageURL != nil
    }

    func optionsPage(of id: String) -> ExtensionPage? {
        guard let context = contexts[id], let url = context.optionsPageURL else { return nil }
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
        pages?.active?.model.isPrivate == true ? nil : window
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
        // A popup or an action list would stay over the page it just opened.
        if inFront, case .actions = sheet { sheet = nil }
        return pages?.openFromExtension(url, after: opener?.model, inFront: inFront).flatMap { tab(for: $0.model) }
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
            yes: "Allow", no: "Don't Allow", answer
        )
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
        if case .actions = sheet {} else { sheet = .actions }
        popup = ExtensionPopup(title: context.webExtension.displayName ?? "", action: action)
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

    static func showActions() {
        guard #available(iOS 18.4, *) else { return }
        ExtensionCenter.shared.sheet = .actions
    }

    /// Follows the app's own pages. The tests' stores stay out of it.
    static func connect(_ pages: OpenPagesStore) {
        guard #available(iOS 18.4, *) else { return }
        ExtensionCenter.shared.follow(pages)
    }

    /// A page's web view is about to be made. Without extensions it is made
    /// exactly as before, and a private page never has them.
    static func prepare(_ configuration: WKWebViewConfiguration, for model: MiniBrowserModel) {
        guard #available(iOS 18.4, *), !model.isPrivate, !ExtensionCenter.shared.installed.isEmpty else { return }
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
