import Foundation
import Observation
import UIKit

/// One address the reader has been to. A second visit updates the entry, so
/// the list holds each page once, at the time it was last open.
struct BrowserVisit: Codable, Equatable, Identifiable {
    let url: String
    var title: String
    var lastVisited: Date
    var visits: Int
    /// Nil for a page from before this was written down, or from an import.
    var firstVisited: Date?

    var id: String { url }

    var host: String {
        let host = URL(string: url)?.host ?? url
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }

    /// The address without its scheme, so two pages of a site can be told apart.
    var displayAddress: String {
        var text = url
        if let range = text.range(of: "://") { text = String(text[range.upperBound...]) }
        if text.hasPrefix("www.") { text = String(text.dropFirst(4)) }
        return text.hasSuffix("/") ? String(text.dropLast()) : text
    }
}

/// The pages opened in the browser, on this phone only: it never enters Zen's
/// data and stays out of device backups. It is the phone's, not the account's,
/// so signing out keeps it; entries go one at a time from the history list, or
/// by period with the bin above it.
///
/// Android port: `BrowserHistory` in `data/BrowserHistory.kt`.
@MainActor
@Observable
final class BrowserHistoryStore {
    static let shared: BrowserHistoryStore = {
        let store = BrowserHistoryStore()
        store.onForget = { visit in
            Task { await BrowserSessionCookies.shared.rememberSite(of: visit.host, firstVisit: visit.firstVisited ?? .distantPast) }
        }
        return store
    }()
    nonisolated static let maxEntries = 5_000

    /// Newest first.
    var visits: [BrowserVisit] {
        loadIfNeeded()
        return list
    }

    /// Gets every entry that goes on its own while what its site stored stays.
    @ObservationIgnored var onForget: ((BrowserVisit) -> Void)?

    private var list: [BrowserVisit] = [] {
        didSet { searchIndex = nil }
    }

    /// The file is read, cleaned and written on this queue, in order, so the
    /// main thread never waits for up to 5,000 pages of JSON.
    @ObservationIgnored private let io = DispatchQueue(label: "browser-history", qos: .userInitiated)
    /// The stored list while it has not been taken over yet.
    @ObservationIgnored private var loading: LoadedHistory?
    /// The pages with their words worked out, newest first; nil after a change.
    @ObservationIgnored private var preparing: Task<Void, Never>?
    @ObservationIgnored private var searchIndex: [HistorySearchEntry]?
    /// The words of every page seen so far, so a change works out only its own.
    @ObservationIgnored private var searchEntries: [String: HistorySearchEntry] = [:]
    @ObservationIgnored private let fileURL: URL
    @ObservationIgnored private let saveDelay: Duration
    @ObservationIgnored private var saveTask: Task<Void, Never>?
    @ObservationIgnored private var backgroundObserver: NSObjectProtocol?

    init(fileURL: URL = BrowserHistoryStore.defaultFileURL, saveDelay: Duration = .seconds(1)) {
        self.fileURL = fileURL
        self.saveDelay = saveDelay
        let loaded = LoadedHistory()
        loading = loaded
        io.async {
            let stored = (try? Data(contentsOf: fileURL))
                .flatMap { try? JSONDecoder().decode([BrowserVisit].self, from: $0) } ?? []
            // Older builds saved the login a page was opened with: the list is
            // cleaned before it is shown, and the file is written again so it
            // no longer holds the logins either.
            let cleaned = Self.cleanedHistory(stored)
            loaded.visits = cleaned ?? stored
            if let cleaned { Self.write(cleaned, to: fileURL) }
        }
        // The app may be ended while in the background, before the save is due.
        backgroundObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.saveNow() }
        }
    }

    /// Takes the stored list over. Whoever asks before it is read waits for it.
    private func loadIfNeeded() {
        guard let loading else { return }
        io.sync {}
        self.loading = nil
        list = loading.visits
    }

    /// The address history keeps, or nil for what is not a web page. A jump
    /// inside a page is the same page.
    nonisolated static func address(of url: URL?) -> String? {
        guard let url,
              let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https",
              var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        components.fragment = nil
        // `user:pass@` is a login typed into the address, not part of the page.
        components.user = nil
        components.password = nil
        return components.url?.absoluteString
    }

    /// Stored history as it should read, or nil when it already does: every
    /// address goes through `address(of:)`, so a login an older build saved
    /// goes, a page that is not one goes, and two entries that end up at the
    /// same page become one. The caller writes a cleaned list back, so the old
    /// file loses the logins too.
    nonisolated static func cleanedHistory(_ visits: [BrowserVisit]) -> [BrowserVisit]? {
        var cleaned: [BrowserVisit] = []
        cleaned.reserveCapacity(visits.count)
        var places: [String: Int] = [:]
        places.reserveCapacity(visits.count)
        for visit in visits {
            guard let address = isPlainAddress(visit.url) ? visit.url : address(of: URL(string: visit.url)) else { continue }
            guard let at = places[address] else {
                places[address] = cleaned.count
                cleaned.append(
                    BrowserVisit(
                        url: address,
                        title: visit.title,
                        lastVisited: visit.lastVisited,
                        visits: visit.visits,
                        firstVisited: visit.firstVisited
                    )
                )
                continue
            }
            let kept = cleaned[at]
            // The newer of the two names the page, unless it arrived without a title.
            let visitIsNewer = visit.lastVisited >= kept.lastVisited
            let newer = visitIsNewer ? visit : kept
            let older = visitIsNewer ? kept : visit
            cleaned[at] = BrowserVisit(
                url: address,
                title: newer.title.isEmpty ? older.title : newer.title,
                lastVisited: newer.lastVisited,
                visits: kept.visits + visit.visits,
                firstVisited: earliest(kept.firstVisited, visit.firstVisited)
            )
        }
        return cleaned == visits ? nil : cleaned
    }

    /// An address `address(of:)` would hand back unchanged, told without taking
    /// it apart: a web page's, with no login, port or fragment, and only
    /// characters a URL holds as they are. False only means "look closer".
    private nonisolated static func isPlainAddress(_ text: String) -> Bool {
        var text = text
        return text.withUTF8 { bytes in
            let start: Int
            if bytes.starts(with: "https://".utf8) {
                start = 8
            } else if bytes.starts(with: "http://".utf8) {
                start = 7
            } else {
                return false
            }
            var index = start
            var inHost = true
            while index < bytes.count {
                let byte = bytes[index]
                switch byte {
                case UInt8(ascii: "a")...UInt8(ascii: "z"), UInt8(ascii: "A")...UInt8(ascii: "Z"),
                     UInt8(ascii: "0")...UInt8(ascii: "9"), UInt8(ascii: "-"), UInt8(ascii: "."):
                    break
                case UInt8(ascii: "/"), UInt8(ascii: "?"):
                    if inHost, index == start { return false }
                    inHost = false
                case UInt8(ascii: "_"), UInt8(ascii: "~"), UInt8(ascii: "&"), UInt8(ascii: "="), UInt8(ascii: "+"),
                     UInt8(ascii: ","), UInt8(ascii: ";"), UInt8(ascii: ":"):
                    if inHost { return false }
                case UInt8(ascii: "%"):
                    guard !inHost, index + 2 < bytes.count,
                          isHexDigit(bytes[index + 1]), isHexDigit(bytes[index + 2]) else { return false }
                default:
                    return false
                }
                index += 1
            }
            return bytes.count > start
        }
    }

    private nonisolated static func isHexDigit(_ byte: UInt8) -> Bool {
        (byte >= 48 && byte <= 57) || (byte >= 65 && byte <= 70) || (byte >= 97 && byte <= 102)
    }

    func record(_ url: URL?, title: String, at date: Date = Date()) {
        guard let address = Self.address(of: url) else { return }
        var visit = BrowserVisit(url: address, title: title, lastVisited: date, visits: 1, firstVisited: date)
        var visits = self.visits
        if let index = visits.firstIndex(where: { $0.url == address }) {
            let earlier = visits.remove(at: index)
            visit.visits = earlier.visits + 1
            visit.firstVisited = earlier.firstVisited
            if title.isEmpty { visit.title = earlier.title }
        }
        visits.insert(visit, at: 0)
        if visits.count > Self.maxEntries {
            visits[Self.maxEntries...].forEach { onForget?($0) }
            visits.removeLast(visits.count - Self.maxEntries)
        }
        list = visits
        scheduleSave()
    }

    /// Adds the pages another browser knows, by the address they are kept as.
    /// Written at once, as the app may be closed right after an import. If
    /// that fails the history stays as it was, and the import can be repeated.
    func add(_ imported: [String: BrowserVisit]) throws {
        guard !imported.isEmpty else { return }
        let merged = Self.merged(visits, with: imported)
        guard io.sync(execute: { [fileURL] in Self.write(merged, to: fileURL) }) else { throw CocoaError(.fileWriteUnknown) }
        list = merged
        // The file holds everything, also what was still waiting.
        saveTask?.cancel()
        saveTask = nil
    }

    /// `visits` with the pages it does not know yet sorted in by date, newest
    /// first. An import only fills the room that is left, with its newest
    /// pages: it never pushes out what the reader visited here.
    nonisolated static func merged(_ visits: [BrowserVisit], with imported: [String: BrowserVisit]) -> [BrowserVisit] {
        func newestFirst(_ a: BrowserVisit, _ b: BrowserVisit) -> Bool {
            a.lastVisited != b.lastVisited ? a.lastVisited > b.lastVisited : a.url < b.url
        }
        let known = Set(visits.map(\.url))
        let new = imported.values.filter { !known.contains($0.url) }.sorted(by: newestFirst)
        return (visits + new.prefix(max(0, maxEntries - visits.count))).sorted(by: newestFirst)
    }

    /// Two records of one page. Each already counts all its visits, so the
    /// higher count is kept, not the sum.
    nonisolated static func merged(_ a: BrowserVisit, _ b: BrowserVisit) -> BrowserVisit {
        let (newer, older) = a.lastVisited >= b.lastVisited ? (a, b) : (b, a)
        return BrowserVisit(
            url: newer.url,
            title: newer.title.isEmpty ? older.title : newer.title,
            lastVisited: newer.lastVisited,
            visits: max(a.visits, b.visits),
            firstVisited: earliest(a.firstVisited, b.firstVisited)
        )
    }

    /// An unknown date is older than any other.
    private nonisolated static func earliest(_ a: Date?, _ b: Date?) -> Date? {
        guard let a, let b else { return nil }
        return min(a, b)
    }

    /// Titles often arrive after the page has finished.
    func updateTitle(_ title: String, of address: String) {
        guard !title.isEmpty, let index = visits.firstIndex(where: { $0.url == address }),
              visits[index].title != title else { return }
        list[index].title = title
        scheduleSave()
    }

    func remove(_ visit: BrowserVisit) {
        visits.first { $0.url == visit.url }.map { onForget?($0) }
        list = visits.filter { $0.url != visit.url }
        scheduleSave()
    }

    /// Takes out every page that was open at `since` or later.
    func removeSince(_ since: Date) {
        list = visits.filter { $0.lastVisited < since }
        scheduleSave()
    }

    /// When each host was first opened, as far as the history goes back. An
    /// entry without a date counts as old.
    func firstVisits() -> [String: Date] {
        Dictionary(visits.map { ($0.host.lowercased(), $0.firstVisited ?? .distantPast) }, uniquingKeysWith: min)
    }

    func removeAll() {
        loading = nil
        list = []
        preparing?.cancel()
        preparing = nil
        searchEntries = [:]
        saveTask?.cancel()
        saveTask = nil
        // After everything already on its way to the file.
        io.sync { [fileURL] in try? FileManager.default.removeItem(at: fileURL) }
    }

    /// Every word must appear in the title or the address.
    func search(_ query: String) -> [BrowserVisit] {
        let words = Self.words(in: query)
        guard !words.isEmpty else { return visits }
        return visits.filter { Self.matches($0, words: words) }
    }

    /// Up to [limit] pages for the text in the address field, leaving out the
    /// page that is already open. Only a real match counts: every typed word
    /// must start a word of the page's title or address. A site whose name
    /// starts with the text comes first, then the pages visited most.
    func suggestions(for text: String, excluding current: URL? = nil, limit: Int = 2) -> [BrowserVisit] {
        let typed = Self.typedWords(text)
        guard typed.joined().count >= Self.minimumTypedLetters else { return [] }
        let open = Self.address(of: current)
        let needles = typed.map { [HistorySearchEntry.wordStart] + HistorySearchEntry.normalized($0).utf8 }
        let siteStart = HistorySearchEntry.normalized(typed[0])
        // The words of a page are worked out once and kept: this runs on every
        // keystroke.
        let found = indexedVisits()
            .enumerated()
            .filter { $0.element.url != open && $0.element.matches(needles, typed: typed) }
            .map { (order: $0.offset, visit: visits[$0.offset], namesSite: $0.element.host.hasPrefix(siteStart)) }
        let ranked = found.sorted { a, b in
            if a.namesSite != b.namesSite { return a.namesSite }
            if a.visit.visits != b.visit.visits { return a.visit.visits > b.visit.visits }
            return a.order < b.order
        }
        return ranked.prefix(limit).map(\.visit)
    }

    /// Works out the words of all pages ahead of the first typed letter, off
    /// the main thread.
    func prepareSuggestions() {
        guard preparing == nil, searchIndex == nil else { return }
        let missing = visits.filter { searchEntries[$0.url]?.title != $0.title }
        guard missing.count > 50 else { return }
        preparing = Task.detached(priority: .userInitiated) { [weak self] in
            var entries: [HistorySearchEntry] = []
            for visit in missing {
                guard !Task.isCancelled else { return }
                entries.append(HistorySearchEntry(visit))
            }
            await self?.keep(entries)
        }
    }

    private func keep(_ entries: [HistorySearchEntry]) {
        guard !Task.isCancelled else { return }
        preparing = nil
        for entry in entries { searchEntries[entry.url] = entry }
    }

    private func indexedVisits() -> [HistorySearchEntry] {
        let visits = self.visits
        if let searchIndex { return searchIndex }
        preparing?.cancel()
        preparing = nil
        var known: [String: HistorySearchEntry] = [:]
        known.reserveCapacity(visits.count)
        let index = visits.map { visit in
            let kept = searchEntries[visit.url].flatMap { $0.title == visit.title ? $0 : nil }
            let entry = kept ?? HistorySearchEntry(visit)
            known[visit.url] = entry
            return entry
        }
        searchEntries = known
        searchIndex = index
        return index
    }

    /// Writes a waiting save right away. Nothing is waiting after `removeAll`,
    /// so this cannot bring a removed list back.
    func saveNow() {
        guard saveTask != nil else {
            // One may be on its way: the app can be ended right after this.
            io.sync {}
            return
        }
        saveTask?.cancel()
        saveTask = nil
        let visits = self.visits
        io.sync { [fileURL] in _ = Self.write(visits, to: fileURL) }
    }

    private func scheduleSave() {
        saveTask?.cancel()
        let delay = saveDelay
        saveTask = Task { [weak self] in
            try? await Task.sleep(for: delay)
            guard !Task.isCancelled, let self else { return }
            self.saveTask = nil
            let visits = self.visits
            self.io.async { [fileURL = self.fileURL] in Self.write(visits, to: fileURL) }
        }
    }

    @discardableResult
    private nonisolated static func write(_ visits: [BrowserVisit], to fileURL: URL) -> Bool {
        guard let data = try? JSONEncoder().encode(visits) else { return false }
        try? FileManager.default.createDirectory(
            at: fileURL.deletingLastPathComponent(),
            withIntermediateDirectories: true
        )
        guard (try? data.write(to: fileURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil else { return false }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var url = fileURL
        try? url.setResourceValues(values)
        return true
    }

    private nonisolated static let minimumTypedLetters = 2

    /// The typed text as words, without the parts every address shares.
    private nonisolated static func typedWords(_ text: String) -> [String] {
        var value = text.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        for prefix in ["https://", "http://", "www."] where value.hasPrefix(prefix) {
            value.removeFirst(prefix.count)
        }
        return tokens(in: value)
    }

    fileprivate nonisolated static func tokens(in text: String) -> [String] {
        text.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init)
    }

    /// What is searched for, by the history and the archive alike.
    nonisolated static func words(in text: String) -> [String] {
        text.lowercased().split(whereSeparator: \.isWhitespace).map(String.init)
    }

    private nonisolated static func matches(_ visit: BrowserVisit, words: [String]) -> Bool {
        let title = visit.title.lowercased()
        let url = visit.url.lowercased()
        return words.allSatisfy { title.contains($0) || url.contains($0) }
    }

    nonisolated static var defaultFileURL: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("browser-history.json")
    }
}

/// Carries the stored list from the queue that reads it. Written there once,
/// and only read after that work is known to be over.
private final class LoadedHistory: @unchecked Sendable {
    var visits: [BrowserVisit] = []
}

/// What the address field compares one page by: the words of its title and
/// address in one run of bytes, each behind a separator, so "starts a word" is
/// a plain search for the separator and the typed letters.
private struct HistorySearchEntry: Sendable {
    static let wordStart: UInt8 = 0

    let url: String
    let title: String
    let host: String
    private let words: [UInt8]
    private let complexWords: [String]?

    init(_ visit: BrowserVisit) {
        url = visit.url
        title = visit.title
        host = Self.normalized(visit.host.lowercased())
        let address = visit.displayAddress.split(separator: "?", maxSplits: 1).first.map(String.init) ?? ""
        var bytes: [UInt8] = []
        let tokens = BrowserHistoryStore.tokens(in: visit.title) + BrowserHistoryStore.tokens(in: address)
        var complex = false
        for word in tokens {
            bytes.append(Self.wordStart)
            let normalized = Self.normalized(word)
            bytes.append(contentsOf: normalized.utf8)
            // A byte prefix can end inside a character, e.g. the lowercase form of İ.
            if !complex && normalized.utf8.contains(where: { $0 >= 128 }) {
                complex = normalized.contains { $0.unicodeScalars.count > 1 }
            }
        }
        complexWords = complex ? tokens : nil
        words = bytes
    }

    /// One spelling per letter: "é" may come as one character or as two.
    static func normalized(_ text: String) -> String {
        text.utf8.allSatisfy { $0 < 0x80 } ? text : text.precomposedStringWithCanonicalMapping
    }

    func matches(_ needles: [[UInt8]], typed: [String]) -> Bool {
        if let complexWords {
            return typed.allSatisfy { word in complexWords.contains { $0.hasPrefix(word) } }
        }
        return words.withUnsafeBytes { words in
            guard let start = words.baseAddress else { return false }
            return needles.allSatisfy { needle in
                needle.withUnsafeBytes { memmem(start, words.count, $0.baseAddress!, $0.count) != nil }
            }
        }
    }
}
