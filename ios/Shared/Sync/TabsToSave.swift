import Foundation

/// Open tabs that go to the desktop browser together: a tab group as a new
/// folder, or one Split View. The ids are made once, so trying again after an
/// error writes the same records instead of a second folder.
struct TabsToSave: Equatable, Sendable {
    struct Folder: Equatable, Sendable {
        var id = TabsToSave.newID()
        var name: String
    }

    struct Tab: Equatable, Sendable {
        var id = TabsToSave.newID()
        let url: URL
        let title: String
    }

    /// One tab, or the tabs of one Split View in their order.
    struct Entry: Equatable, Sendable {
        var id = TabsToSave.newID()
        let tabs: [Tab]

        var isSplit: Bool { tabs.count > 1 }

        /// What stands in the parent's list: the split, or its one tab.
        var childID: String { isSplit ? id : tabs.first?.id ?? id }
    }

    /// The new folder around the entries; nil saves them on their own.
    var folder: Folder?
    var entries: [Entry]

    var tabs: [Tab] { entries.flatMap(\.tabs) }

    /// What a caller can find the save by.
    var recordID: String { folder?.id ?? entries.first?.childID ?? "" }

    static func newID() -> String { UUID().uuidString.lowercased() }
}

/// Saves that failed. The same tabs going to the same place again take the ids
/// of the first try, which may have arrived in part; anywhere else they are a
/// new save.
struct FailedSaves {
    struct Destination: Equatable {
        let spaceId: String
        let folderId: String?
        let kind: SaveKind
    }

    private var tries: [(save: TabsToSave, destination: Destination)] = []

    /// The save to send: under the name its folder has now.
    func resuming(_ save: TabsToSave, to destination: Destination) -> TabsToSave {
        func urls(_ save: TabsToSave) -> [[URL]] { save.entries.map { $0.tabs.map(\.url) } }
        guard var failed = tries.last(where: {
            $0.destination == destination && ($0.save.folder == nil) == (save.folder == nil) && urls($0.save) == urls(save)
        })?.save else { return save }
        if let folder = save.folder { failed.folder?.name = folder.name }
        return failed
    }

    mutating func add(_ save: TabsToSave, to destination: Destination) {
        remove(save)
        tries.append((save, destination))
    }

    mutating func remove(_ save: TabsToSave) {
        tries.removeAll { $0.save.recordID == save.recordID }
    }
}
