import Foundation
import os

/// When each cookie of the browser's own store was first seen. WebKit dates a
/// cookie by its last rewrite, and many sites rewrite their sign-in at every
/// visit: by that date a sign-in from weeks ago would count as today's.
///
/// Only names are kept, never a value, on this phone and out of device
/// backups. What is gone from the store is gone from here as well.
struct CookieAges {
    private struct Record: Codable, Equatable {
        var cookies: [String: Date] = [:]
        /// When the reader first opened a site whose storage outlived the
        /// history that knew it.
        var sites: [String: Date] = [:]
    }

    private static let log = Logger(subsystem: "de.kjell.zencompanion", category: "browser")
    private let fileURL: URL?
    /// Nil until the first update: the cookies found by the very first one
    /// were there before anybody wrote down when, so they count as old.
    private var record: Record?
    /// The last write failed: the next save tries again, changed or not.
    private var isUnsaved = false

    /// Without a file the record lasts as long as the value.
    init(fileURL: URL?) {
        self.fileURL = fileURL
        guard let fileURL, let data = try? Data(contentsOf: fileURL) else { return }
        record = try? JSONDecoder().decode(Record.self, from: data)
    }

    /// Takes the store's cookies over: new ones get a date, known ones keep
    /// theirs, whatever the site has done to them since.
    mutating func update(with cookies: [HTTPCookie], now: Date = Date()) {
        let known = record
        var updated = Record(sites: known?.sites ?? [:])
        for cookie in cookies {
            let key = SessionCookieArchive.key(cookie)
            updated.cookies[key] = known.map { $0.cookies[key] ?? Self.newestFirstSeen(of: cookie, now: now) }
                ?? .distantPast
        }
        save(updated)
    }

    /// Whether the cookie came in at `since` or later. One nobody has written
    /// down stays: a sign-in lost by mistake is the worse error.
    func isNew(_ cookie: HTTPCookie, since: Date) -> Bool {
        (record?.cookies[SessionCookieArchive.key(cookie)]).map { $0 >= since } ?? false
    }

    func firstVisit(ofSite site: String) -> Date? { record?.sites[site] }

    /// Not before the first update: it would no longer take the cookies it
    /// finds for old ones.
    mutating func rememberSites(_ sites: [String: Date]) {
        guard var updated = record else { return }
        updated.sites = sites
        save(updated)
    }

    mutating func rememberSite(_ site: String, firstVisit: Date) {
        var sites = record?.sites ?? [:]
        sites[site] = min(sites[site] ?? firstVisit, firstVisit)
        rememberSites(sites)
    }

    /// Everything was cleared: whatever comes from here on is new.
    mutating func removeAll() {
        save(Record())
    }

    /// A cookie can be found late, when the app ended before it was written
    /// down. It was there by its last rewrite, which WebKit does know.
    private static func newestFirstSeen(of cookie: HTTPCookie, now: Date) -> Date {
        guard let written = cookie.properties?[HTTPCookiePropertyKey("Created")] as? NSNumber else { return now }
        return min(now, Date(timeIntervalSinceReferenceDate: written.doubleValue))
    }

    private mutating func save(_ updated: Record) {
        guard updated != record || isUnsaved else { return }
        record = updated
        guard let fileURL else { return }
        isUnsaved = true
        do {
            try FileManager.default.createDirectory(
                at: fileURL.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            try JSONEncoder().encode(updated)
                .write(to: fileURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            var url = fileURL
            try url.setResourceValues(values)
            isUnsaved = false
        } catch {
            Self.log.error("Cookie ages not saved: \(String(describing: error), privacy: .public)")
        }
    }

    static var defaultFileURL: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("cookie-ages.json")
    }
}
