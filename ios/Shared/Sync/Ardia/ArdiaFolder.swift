import Foundation

/// What can go wrong between this phone and an Ardia sync folder.
enum ArdiaSyncError: LocalizedError, Equatable {
    /// The folder can't be opened: moved, deleted, or its app is signed out.
    case folderUnavailable
    /// The folder opens, but holds no Ardia sync at all.
    case notASyncFolder
    /// The folder holds a sync that belongs to other words.
    case otherPhrase
    /// The files of the sync are still on their way to this phone.
    case stillDownloading
    /// The share sheet leaves this to the app, which can open the folder.
    case needsApp

    var errorDescription: String? {
        switch self {
        case .folderUnavailable: String(localized: "ardia.error.folder_unavailable")
        case .notASyncFolder: String(localized: "ardia.error.not_a_sync_folder")
        case .otherPhrase: String(localized: "ardia.error.other_phrase")
        case .stillDownloading: String(localized: "ardia.error.still_downloading")
        case .needsApp: String(localized: "ardia.error.needs_app")
        }
    }
}

/// The folder an Ardia sync lives in, in iCloud Drive or any other place the
/// Files app shows. Every call blocks; the engine makes them on its own queue.
final class ArdiaFolder {
    private static let fileExtension = "nns"
    /// The names Ardia gives the folder it creates.
    private static let folderNames = ["Ardia Sync", "Netnyahoo Sync"]
    private static let mostBytes = 64 << 20

    private let root: URL
    private let isScoped: Bool
    private let chain: URL

    /// Opens `root` and finds the sync `chainTag` names in it: directly, in an
    /// "Ardia Sync" folder inside, or `root` being that sync's own folder.
    init(root: URL, chainTag: String) throws {
        self.root = root
        isScoped = root.startAccessingSecurityScopedResource()
        do {
            chain = try Self.locate(chainTag, in: root)
        } catch {
            if isScoped { root.stopAccessingSecurityScopedResource() }
            throw error
        }
    }

    deinit {
        if isScoped { root.stopAccessingSecurityScopedResource() }
    }

    private static func locate(_ chainTag: String, in root: URL) throws -> URL {
        if root.lastPathComponent == chainTag { return root }
        let places = [root] + folderNames.map { root.appendingPathComponent($0, isDirectory: true) }
        var holdsOther = false
        for (offset, place) in places.enumerated() {
            let names: [String]
            do {
                names = try list(place).map(\.lastPathComponent)
            } catch {
                // Only the chosen folder has to be there.
                if offset == 0 { throw ArdiaSyncError.folderUnavailable }
                continue
            }
            if names.contains(chainTag) { return place.appendingPathComponent(chainTag, isDirectory: true) }
            if names.contains(where: isTag) { holdsOther = true }
        }
        throw holdsOther ? ArdiaSyncError.otherPhrase : ArdiaSyncError.notASyncFolder
    }

    /// Every sync has a folder with a name like this.
    static func isTag(_ name: String) -> Bool {
        name.utf8.count == 26 && name.utf8.allSatisfy { (97...122).contains($0) || (50...55).contains($0) }
    }

    private static func list(_ folder: URL) throws -> [URL] {
        var failure: NSError?
        var result: Result<[URL], Error> = .failure(ArdiaSyncError.folderUnavailable)
        NSFileCoordinator().coordinate(readingItemAt: folder, error: &failure) { url in
            result = Result {
                try FileManager.default.contentsOfDirectory(
                    at: url,
                    includingPropertiesForKeys: [.ubiquitousItemDownloadingStatusKey]
                )
            }
        }
        if let failure { throw failure }
        return try result.get()
    }

    struct Listing {
        var files: [(id: String, data: Data)] = []
        /// Every file the scope has, read or not.
        var present: Set<String> = []
        /// Files that are listed but not on this phone yet.
        var waiting = 0
    }

    /// Reads a scope's files except the `known` ones, and asks for those that
    /// are not downloaded.
    func read(_ scopeTag: String, except known: Set<String>) throws -> Listing {
        let folder = chain.appendingPathComponent(scopeTag, isDirectory: true)
        var listing = Listing()
        let urls: [URL]
        do {
            urls = try Self.list(folder)
        } catch let error as NSError where Self.isMissing(error) {
            // A profile nothing was written for yet, unless the sync is gone.
            guard (try? Self.list(chain)) != nil else { throw ArdiaSyncError.folderUnavailable }
            return listing
        } catch {
            throw ArdiaSyncError.folderUnavailable
        }
        for url in urls {
            guard let (id, isPlaceholder) = Self.fileID(url.lastPathComponent) else { continue }
            listing.present.insert(id)
            guard !known.contains(id) else { continue }
            let status = try? url.resourceValues(forKeys: [.ubiquitousItemDownloadingStatusKey])
                .ubiquitousItemDownloadingStatus
            if isPlaceholder || status == .notDownloaded {
                let item = isPlaceholder ? folder.appendingPathComponent("\(id).\(Self.fileExtension)") : url
                try? FileManager.default.startDownloadingUbiquitousItem(at: item)
                listing.waiting += 1
            } else if let data = Self.contents(of: url, coordinated: status == nil) {
                listing.files.append((id, data))
            } else {
                listing.waiting += 1
            }
        }
        return listing
    }

    /// `<id>.nns`, or iCloud's stand-in `.<id>.nns.icloud`.
    static func fileID(_ name: String) -> (id: String, isPlaceholder: Bool)? {
        var name = Substring(name)
        let isPlaceholder = name.hasPrefix(".") && name.hasSuffix(".icloud")
        if isPlaceholder { name = name.dropFirst().dropLast(".icloud".count) }
        guard name.hasSuffix("." + fileExtension) else { return nil }
        let id = String(name.dropLast(fileExtension.count + 1))
        return isTag(id) ? (id, isPlaceholder) : nil
    }

    /// A sync file never changes, so one that is here is read as it is. A
    /// provider other than iCloud may have to fetch it first, which is what
    /// the coordinated read is for.
    private static func contents(of url: URL, coordinated: Bool) -> Data? {
        func read(_ url: URL) -> Data? {
            guard let size = try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size <= mostBytes else { return nil }
            return try? Data(contentsOf: url)
        }
        guard coordinated else { return read(url) }
        var data: Data?
        var failure: NSError?
        NSFileCoordinator().coordinate(readingItemAt: url, options: .withoutChanges, error: &failure) { data = read($0) }
        return data
    }

    private static func isMissing(_ error: NSError) -> Bool {
        (error.domain == NSCocoaErrorDomain && [NSFileNoSuchFileError, NSFileReadNoSuchFileError].contains(error.code))
            || (error.domain == NSPOSIXErrorDomain && error.code == Int(ENOENT))
    }

    /// Creates a file. One that is already there is this very file from an
    /// attempt that didn't get to note it.
    func write(_ data: Data, id: String, scopeTag: String) throws {
        let folder = chain.appendingPathComponent(scopeTag, isDirectory: true)
        let file = folder.appendingPathComponent("\(id).\(Self.fileExtension)")
        var failure: NSError?
        var result: Result<Void, Error> = .failure(ArdiaSyncError.folderUnavailable)
        NSFileCoordinator().coordinate(writingItemAt: file, options: .forReplacing, error: &failure) { url in
            result = Result {
                guard !FileManager.default.fileExists(atPath: url.path) else { return }
                try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
                try data.write(to: url, options: .atomic)
            }
        }
        if failure != nil { throw ArdiaSyncError.folderUnavailable }
        do { try result.get() } catch { throw ArdiaSyncError.folderUnavailable }
    }
}
