import Foundation
import Observation
import UIKit

/// Why a page was closed: by the reader, or by the browser itself.
enum ClosedPageReason: String, Codable, CaseIterable {
    case manual
    case automatic
}

/// A tab group that closed as a whole. Its pages stay together in the archive.
struct ClosedTabGroup: Codable, Equatable {
    /// One per close, so the same name twice is two groups.
    let id: UUID
    var name: String
    /// A `TabGroupColor`, as written: a name this build does not know must not
    /// cost the whole list.
    var color: String?
}

/// The split a page of a closed group was half of. Its two halves are next to
/// each other in the group, the first one first.
struct ClosedSplit: Codable, Equatable {
    let id: String
    var ratio: Double
}

/// One page of a group on its way into the archive or out of it.
struct ClosedAddress {
    var url: URL?
    var title: String?
    var split: ClosedSplit?
}

/// One page the reader closed, kept so it can be opened again. A page closed
/// twice is two entries, unless the second close follows at once.
struct ClosedPage: Codable, Identifiable, Equatable {
    /// A UUID of its own, so two entries of one address stay apart.
    let id: UUID
    var url: String
    /// The page's title, when it had one.
    var title: String?
    var closedAt: Date
    var reason: ClosedPageReason
    /// The group it closed with; nil for a page that closed on its own.
    var group: ClosedTabGroup?
    var split: ClosedSplit?

    /// Only an individual tab remembers its live group. A split occupies one
    /// archive row so pruning, restoring and deleting always affect both panes.
    var originGroupID: String?
    var secondURL: String?
    var secondTitle: String?

    var address: ClosedAddress { ClosedAddress(url: URL(string: url), title: title, split: split) }

    /// The site's name as the history rows print it: no `www`, no scheme.
    var host: String {
        let host = URL(string: url)?.host ?? url
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }
}

/// One row of the archive: a page, or a group's pages together.
struct ClosedEntry: Identifiable, Equatable {
    let group: ClosedTabGroup?
    /// Newest first; never empty.
    var pages: [ClosedPage]

    var id: UUID { group?.id ?? pages[0].id }

    /// [pages] as rows, in their order: a group stands where its first page does.
    static func rows(of pages: [ClosedPage]) -> [ClosedEntry] {
        var rows: [ClosedEntry] = []
        var places: [UUID: Int] = [:]
        for page in pages {
            if let group = page.group, let place = places[group.id] {
                rows[place].pages.append(page)
                continue
            }
            if let group = page.group { places[group.id] = rows.count }
            rows.append(ClosedEntry(group: page.group, pages: [page]))
        }
        return rows
    }

    /// The tabs that match when every one of [words] is in a tab's title, its
    /// address or its group's name. Empty when the group's name alone matches:
    /// that finds the group, not one of its tabs. Nil when nothing matches.
    func matches(_ words: [String]) -> [ClosedPage]? {
        let name = group?.name.lowercased() ?? ""
        let rest = words.filter { !name.contains($0) }
        if rest.isEmpty { return [] }
        let found = pages.filter { page in
            let texts = [page.title, page.url, page.secondTitle, page.secondURL].compactMap { $0?.lowercased() }
            return rest.allSatisfy { word in texts.contains { $0.contains(word) } }
        }
        return found.isEmpty ? nil : found
    }
}

/// The pages closed in the browser, on this phone only: it never enters Zen's
/// data and stays out of device backups. It is the phone's, not the account's,
/// so signing out keeps it.
///
/// Private pages are never recorded here: the store knows nothing of privacy,
/// and the caller leaves a private page out.
///
/// Android port: `ClosedPages` in `data/ClosedPages.kt`.
@MainActor
@Observable
final class ClosedPagesStore {
    static let shared = ClosedPagesStore()

    /// How many pages are kept; a new close pushes the oldest out. A group
    /// that is partly inside stays whole.
    static let maxEntries = 100
    /// A page closed longer ago than this is gone.
    static let maxAge: TimeInterval = 30 * 24 * 60 * 60
    /// Two closes of one page this close together are one close.
    static let duplicateInterval: TimeInterval = 2

    /// Newest first.
    private(set) var entries: [ClosedPage]

    @ObservationIgnored private let fileURL: URL
    @ObservationIgnored private let saveDelay: Duration
    @ObservationIgnored private var saveTask: Task<Void, Never>?
    @ObservationIgnored private var backgroundObserver: NSObjectProtocol?

    init(fileURL: URL = ClosedPagesStore.defaultFileURL, saveDelay: Duration = .seconds(1), now: Date = Date()) {
        self.fileURL = fileURL
        self.saveDelay = saveDelay
        let decoder = JSONDecoder()
        let stored = (try? Data(contentsOf: fileURL)).flatMap { try? decoder.decode([ClosedPage].self, from: $0) } ?? []
        // Only web pages are kept and a stored address loses its login, the
        // same rule history uses; the file is written again below when that
        // changed anything. The list is pruned as it is read.
        let loaded = Self.pruned(Self.cleaned(stored), now: now)
        entries = loaded
        // The app may be ended while in the background, before the save is due.
        backgroundObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { self?.saveNow() }
        }
        if loaded != stored {
            // Nothing waits to be saved here: the loaded list is what goes.
            write(loaded)
        }
    }

    /// Remembers a page the reader closed. Only a web page is kept, and the
    /// address loses its login, exactly as history does it.
    func record(url: URL?, title: String? = nil, reason: ClosedPageReason, at date: Date = Date()) {
        guard let address = BrowserHistoryStore.address(of: url) else { return }
        let name = title.flatMap { $0.isEmpty ? nil : $0 }
        var updated = entries
        // A page in a group closed with it: another tab with its address is no second telling.
        if let top = updated.first, top.group == nil, top.originGroupID == nil, top.url == address,
           date.timeIntervalSince(top.closedAt) >= 0,
           date.timeIntervalSince(top.closedAt) <= Self.duplicateInterval {
            // The page's own close, told twice: it stays one entry, under the
            // id it already has.
            updated[0] = ClosedPage(
                id: top.id,
                url: address,
                title: name ?? top.title,
                closedAt: date,
                reason: reason
            )
        } else {
            updated.insert(
                ClosedPage(id: UUID(), url: address, title: name, closedAt: date, reason: reason),
                at: 0
            )
        }
        entries = Self.pruned(updated, now: date)
        scheduleSave()
    }

    func recordTab(from groupID: String, pages: [ClosedAddress], reason: ClosedPageReason, at date: Date) {
        let safe = pages.compactMap { page -> ClosedPage? in
            guard let url = BrowserHistoryStore.address(of: page.url) else { return nil }
            return ClosedPage(id: UUID(), url: url, title: page.title, closedAt: date, reason: reason,
                              originGroupID: groupID)
        }
        guard var tab = safe.first else { return }
        if safe.count == 2, let split = pages.first?.split {
            tab.split = split
            tab.secondURL = safe[1].url
            tab.secondTitle = safe[1].title
        }
        // Two tabs may have the same URL and expire at the same instant.
        entries = Self.pruned([tab] + entries, now: date)
        scheduleSave()
    }

    /// Remembers a group that closed as a whole, its pages in the order they
    /// had. With fewer than two web pages there is no group to bring back.
    func record(
        group name: String, color: TabGroupColor? = nil, pages: [ClosedAddress], reason: ClosedPageReason,
        at date: Date = Date()
    ) {
        let group = ClosedTabGroup(id: UUID(), name: name, color: color?.rawValue)
        let closed = pages.compactMap { page in
            BrowserHistoryStore.address(of: page.url).map { address in
                ClosedPage(
                    id: UUID(), url: address, title: page.title.flatMap { $0.isEmpty ? nil : $0 },
                    closedAt: date, reason: reason, group: group, split: page.split
                )
            }
        }
        guard closed.count > 1 else {
            for page in pages { record(url: page.url, title: page.title, reason: reason, at: date) }
            return
        }
        entries = Self.pruned(closed.reversed() + entries, now: date)
        scheduleSave()
    }

    /// Drops what is older than 30 days, and what a full list pushes out.
    func prune(now: Date = Date()) {
        let pruned = Self.pruned(entries, now: now)
        guard pruned != entries else { return }
        entries = pruned
        scheduleSave()
    }

    /// Takes one page out of the list and hands it back, or nil when it was
    /// not there.
    @discardableResult
    func remove(id: UUID) -> ClosedPage? {
        guard let index = entries.firstIndex(where: { $0.id == id }) else { return nil }
        let removed = entries.remove(at: index)
        scheduleSave()
        return removed
    }

    /// Takes a whole row out of the list.
    func remove(_ entry: ClosedEntry) {
        let gone = Set(entry.pages.map(\.id))
        entries.removeAll { gone.contains($0.id) }
        scheduleSave()
    }

    /// Takes out every page closed at `since` or later.
    func removeSince(_ since: Date) {
        entries.removeAll { $0.closedAt >= since }
        scheduleSave()
    }

    func removeAll() {
        entries = []
        saveTask?.cancel()
        saveTask = nil
        try? FileManager.default.removeItem(at: fileURL)
    }

    /// Writes a waiting save right away. Nothing is waiting after `removeAll`,
    /// so this cannot bring a removed list back.
    func saveNow() {
        guard saveTask != nil else { return }
        saveTask?.cancel()
        saveTask = nil
        write(entries)
    }

    /// [pages] without what is not a web page, and with every login taken out
    /// of the address.
    nonisolated static func cleaned(_ pages: [ClosedPage]) -> [ClosedPage] {
        pages.compactMap { page in
            guard let address = BrowserHistoryStore.address(of: URL(string: page.url)) else { return nil }
            var cleaned = page
            cleaned.url = address
            if let second = page.secondURL {
                cleaned.secondURL = BrowserHistoryStore.address(of: URL(string: second))
                if cleaned.secondURL == nil { cleaned.secondTitle = nil }
            }
            return cleaned
        }
    }

    /// [pages] newest first, without what is older than `maxAge`, and no more
    /// than `maxEntries`.
    nonisolated static func pruned(_ pages: [ClosedPage], now: Date) -> [ClosedPage] {
        let oldest = now.addingTimeInterval(-maxAge)
        let newest = pages
            .filter { $0.closedAt >= oldest }
            .sorted { $0.closedAt > $1.closedAt }
        let groups = Set(newest.prefix(maxEntries).compactMap { $0.group?.id })
        return newest.enumerated().filter { index, page in
            index < maxEntries || page.group.map { groups.contains($0.id) } == true
        }.map(\.element)
    }

    private func scheduleSave() {
        saveTask?.cancel()
        let delay = saveDelay
        saveTask = Task { [weak self] in
            try? await Task.sleep(for: delay)
            guard !Task.isCancelled, let self else { return }
            self.saveTask = nil
            self.write(self.entries)
        }
    }

    private func write(_ pages: [ClosedPage]) {
        guard let data = try? JSONEncoder().encode(pages) else { return }
        try? FileManager.default.createDirectory(
            at: fileURL.deletingLastPathComponent(),
            withIntermediateDirectories: true
        )
        guard (try? data.write(to: fileURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil else { return }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var url = fileURL
        try? url.setResourceValues(values)
    }

    nonisolated static var defaultFileURL: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("closed-pages.json")
    }
}
