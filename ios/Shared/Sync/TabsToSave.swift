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
