import Foundation

enum ArdiaEditError: Error, Equatable {
    /// The profile, tab, folder or bookmark is not there (any more).
    case notFound
    /// A folder into itself, or a root.
    case notMovable
    /// Another address sits behind this bookmark now.
    case changed
    /// Ardia names an open tab after its page; only pinned tabs have a name.
    case openTabHasNoName
}

/// The app's edits as Ardia records (`shared/contract/ardia/SPEC.md` §10).
/// Every edit first reads what is there, so fields it doesn't touch, and
/// fields this app doesn't know, stay.
struct ArdiaEditor {
    var replica: ArdiaReplica
    /// Milliseconds since 1970.
    let now: Double

    private var view: ArdiaView { ArdiaView(replica: replica) }

    private func scope(_ profile: String) -> ArdiaScope { view.scope(ofProfile: profile) }

    private mutating func put(_ value: ArdiaJSON, _ key: String, _ profile: String) {
        let scope = ArdiaReplica.scope(ofProfile: profile)
        guard replica.scopes[scope]?.value(key) != value else { return }
        replica.put(value, for: key, in: scope, now: now)
    }

    private mutating func remove(_ keys: [String], _ profile: String) {
        for key in keys { replica.remove(key, in: ArdiaReplica.scope(ofProfile: profile), now: now) }
    }

    private func requireProfile(_ id: String) throws {
        guard view.profiles.contains(where: { $0.id == id }) else { throw ArdiaEditError.notFound }
    }

    static func newTabKey() -> String {
        "tab-" + UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
    }

    // MARK: Tabs

    /// Adds a tab. A normal one needs the profile to sync its open tabs, or it
    /// becomes a pinned one. Returns whether it is a normal tab.
    mutating func addTab(
        key: String,
        url: String,
        title: String,
        profile: String,
        folder: String?,
        normal: Bool
    ) throws -> Bool {
        try requireProfile(profile)
        if normal, view.syncsOpenTabs(profile) {
            putOpenTabs([(key, url, title)], group: nil, profile: profile)
            return true
        }
        place(
            .object([
                "g": .null, "u": .string(url), "t": .null, "i": .null, "ti": .string(title), "pos": .null
            ]),
            key: key,
            in: folder,
            profile: profile
        )
        return false
    }

    /// Writes open tabs before all others, in their order.
    private mutating func putOpenTabs(
        _ tabs: [(key: String, url: String, title: String)],
        group: String?,
        profile: String
    ) {
        let new = Set(tabs.map(\.key))
        let sidebar = ArdiaSidebar.open(in: scope(profile))
        let order = sidebar.ordered(sidebar.tabs.keys.filter { !new.contains($0) })
        let positions = ArdiaOrder.assignPositions(tabs.map { _ in nil } + order.map(\.position))
        for (tab, position) in zip(tabs, positions) {
            put(.object([
                "u": .string(tab.url),
                "t": .string(tab.title),
                "pos": .string(position),
                "g": group.map(ArdiaJSON.string) ?? .null,
                "a": .number((now / 60_000).rounded(.down) * 60_000)
            ]), "otab:t:\(tab.key)", profile)
        }
        for (entry, position) in zip(order, positions.dropFirst(tabs.count)) where entry.position != position {
            if let value = sidebar.tabs[entry.key] {
                put(value.setting("pos", .string(position)), "otab:t:\(entry.key)", profile)
            }
        }
    }

    /// Saves a tab group as a new folder after all others, or before all open
    /// tabs when it is a normal one; or tabs without a new folder. Ardia keeps
    /// splits on the computer they were made on, so a Split View becomes tabs
    /// side by side in the list. What an earlier try wrote stays where it is.
    /// Returns whether the tabs are normal ones.
    mutating func saveTabs(_ save: TabsToSave, profile: String, folder: String?, normal: Bool) throws -> Bool {
        try requireProfile(profile)
        let tabs = save.tabs.map { (key: Self.key($0.id, "tab-"), url: $0.url.absoluteString, title: $0.title) }
        let group = save.folder.map { Self.key($0.id, "g-") }
        let name = ArdiaJSON.string(save.folder?.name ?? "")
        if normal, view.syncsOpenTabs(profile) {
            if let group {
                let look = scope(profile).value("otab:g:\(group)") ?? .object(["i": .null, "c": .null, "p": .null])
                put(look.setting("n", name), "otab:g:\(group)", profile)
            }
            let new = tabs.filter { scope(profile).value("otab:t:\($0.key)") == nil }
            putOpenTabs(new, group: group, profile: profile)
            return true
        }
        if let group {
            let look = scope(profile).value("pin:g:\(group)") ?? .object([
                "i": .null, "c": .null,
                "pos": .string(rootPosition(for: group, afterGroups: true, profile: profile))
            ])
            put(look.setting("n", name), "pin:g:\(group)", profile)
        }
        for tab in tabs where scope(profile).value("pin:t:\(tab.key)") == nil {
            _ = try addTab(
                key: tab.key, url: tab.url, title: tab.title, profile: profile, folder: group ?? folder, normal: false
            )
        }
        return false
    }

    private static func key(_ id: String, _ prefix: String) -> String {
        prefix + id.replacingOccurrences(of: "-", with: "")
    }

    /// A place at the end of the rows, or after every folder. Tiles and rows
    /// come before the folders in the shared row of positions; a neighbour is
    /// renumbered only where there is no room.
    private mutating func rootPosition(for key: String, afterGroups: Bool, profile: String) -> String {
        let sidebar = ArdiaSidebar.pinned(in: scope(profile))
        let tabs = sidebar.ordered(sidebar.tabs.keys.filter { sidebar.groupOf[$0] == nil && $0 != key })
        let groups = sidebar.rootGroups.filter { $0 != key }
        let slot = afterGroups ? tabs.count + groups.count : tabs.count
        var existing = tabs.map { Optional($0.position) } + groups.map { Optional(sidebar.position(ofGroup: $0)) }
        existing.insert(nil, at: slot)
        var positions = ArdiaOrder.assignPositions(existing)
        let position = positions.remove(at: slot)
        for (entry, position) in zip(tabs, positions) where entry.position != position {
            if let tab = sidebar.tabs[entry.key] {
                put(tab.setting("pos", .string(position)), "pin:t:\(entry.key)", profile)
            }
        }
        for (group, position) in zip(groups, positions.dropFirst(tabs.count))
        where sidebar.position(ofGroup: group) != position {
            if let record = scope(profile).value("pin:g:\(group)") {
                put(record.setting("pos", .string(position)), "pin:g:\(group)", profile)
            }
        }
        return position
    }

    /// Writes a pinned tab as the last row of the space, or as the last tab of
    /// a folder. A folder that is gone means the space.
    private mutating func place(_ value: ArdiaJSON, key: String, in folder: String?, profile: String) {
        let sidebar = ArdiaSidebar.pinned(in: scope(profile))
        guard let folder, sidebar.groups[folder] != nil else {
            let position = rootPosition(for: key, afterGroups: false, profile: profile)
            put(value.setting("g", .null).setting("pos", .string(position)), "pin:t:\(key)", profile)
            put(.number(1), "pinrow:\(key)", profile)
            remove(["pinn:t:\(key)", "tilefold:\(key)", "pgh:\(key)"], profile)
            return
        }
        let root = sidebar.chain(of: folder)[0]
        let members = sidebar.members(ofRoot: root).filter { $0.key != key }
        // After the folder's last tab, so the tabs of a nested folder stay
        // together in the outer one's list.
        let last = members.lastIndex { member in
            sidebar.groupOf[member.key].map { sidebar.chain(of: $0).contains(folder) } == true
        }
        let index = last.map { $0 + 1 } ?? members.count
        var existing = members.map { Optional($0.position) }
        existing.insert(nil, at: index)
        let positions = ArdiaOrder.assignPositions(existing)
        for (offset, member) in members.enumerated() {
            let position = positions[offset < index ? offset : offset + 1]
            if member.position != position, let tab = sidebar.tabs[member.key] {
                put(tab.setting("pos", .string(position)), "pin:t:\(member.key)", profile)
            }
        }
        put(value.setting("g", .string(root)).setting("pos", .string(positions[index])), "pin:t:\(key)", profile)
        if folder == root {
            remove(["pinn:t:\(key)"], profile)
        } else {
            put(.object(["g": .string(folder)]), "pinn:t:\(key)", profile)
        }
        remove(["pinrow:\(key)", "tilefold:\(key)"], profile)
    }

    private enum Found {
        case pinned(profile: String)
        case open(profile: String)
    }

    private func find(_ key: String) throws -> Found {
        for profile in view.profiles {
            if scope(profile.id).value("pin:t:\(key)") != nil { return .pinned(profile: profile.id) }
        }
        for profile in view.profiles {
            if scope(profile.id).value("otab:t:\(key)") != nil { return .open(profile: profile.id) }
        }
        throw ArdiaEditError.notFound
    }

    /// Deletes a tab; one that is already gone is fine.
    mutating func deleteTab(_ key: String) {
        guard let found = try? find(key) else { return }
        switch found {
        case .pinned(let profile):
            remove(["pin:t:\(key)", "pinrow:\(key)", "pinn:t:\(key)", "tilefold:\(key)", "pgh:\(key)"], profile)
        case .open(let profile):
            remove(["otab:t:\(key)"], profile)
        }
    }

    /// Gives a pinned tab its own name; nil shows the page's title again.
    mutating func renameTab(_ key: String, to label: String?) throws {
        guard case .pinned(let profile) = try find(key) else { throw ArdiaEditError.openTabHasNoName }
        guard let value = scope(profile).value("pin:t:\(key)") else { return }
        put(value.setting("t", label.map(ArdiaJSON.string) ?? .null), "pin:t:\(key)", profile)
    }

    /// Moves a pinned tab into a folder of its space, or out of one.
    mutating func moveTab(_ key: String, toFolder folder: String?, profile: String) throws {
        guard let value = scope(profile).value("pin:t:\(key)") else { throw ArdiaEditError.notFound }
        let sidebar = ArdiaSidebar.pinned(in: scope(profile))
        if let folder, sidebar.groups[folder] == nil { throw ArdiaEditError.notFound }
        let isTile = sidebar.tiles.contains(key)
        guard sidebar.groupOf[key] != folder || (folder == nil && isTile) else { return }
        place(value, key: key, in: folder, profile: profile)
    }

    /// Makes an open tab a pinned one. It keeps its key, so the desktop pins
    /// the very tab it has open.
    mutating func pinTab(_ key: String, profile: String) throws {
        guard let open = scope(profile).value("otab:t:\(key)") else { throw ArdiaEditError.notFound }
        place(
            .object([
                "g": .null, "u": open["u"] ?? .string(""), "t": .null, "i": .null,
                "ti": open["t"] ?? .string(""), "pos": .null
            ]),
            key: key,
            in: nil,
            profile: profile
        )
        remove(["otab:t:\(key)"], profile)
    }

    // MARK: Bookmarks

    /// Adds a bookmark at the end of a folder. False when the address is
    /// already among that profile's bookmarks.
    mutating func addBookmark(key: String, url: String, title: String, parent: String?) throws -> Bool {
        guard let place = view.bookmarkPlace(parent ?? "toolbar") else { throw ArdiaEditError.notFound }
        let bookmarks = ArdiaBookmarks(scope(place.owner))
        try requireFolder(place.key, in: bookmarks)
        guard !bookmarks.values.values.contains(where: { $0["k"]?.string == "u" && BookmarkURL.same($0["u"]?.string, url) }) else {
            return false
        }
        insert(
            .object([
                "k": .string("u"), "p": .string(place.key), "t": .string(title), "u": .string(url), "a": .number(now)
            ]),
            key: key,
            at: { $0.count },
            in: place,
            bookmarks
        )
        return true
    }

    /// Moves a bookmark or folder. `index` gives its place among the ids of
    /// the destination's other children.
    mutating func moveBookmark(
        _ id: String,
        to parent: String,
        expecting url: String?,
        index: ([String]) -> Int
    ) throws {
        guard let from = view.bookmarkPlace(id), let to = view.bookmarkPlace(parent) else {
            throw ArdiaEditError.notFound
        }
        let source = ArdiaBookmarks(scope(from.owner))
        guard let value = source.values[from.key] else { throw ArdiaEditError.notFound }
        if let url, !BookmarkURL.same(value["u"]?.string, url) { throw ArdiaEditError.changed }
        let target = from.owner == to.owner ? source : ArdiaBookmarks(scope(to.owner))
        try requireFolder(to.key, in: target)
        let subtree = source.subtree(of: from.key)
        if from.owner == to.owner {
            guard !subtree.contains(to.key) else { throw ArdiaEditError.notMovable }
        } else {
            // Another profile keeps its bookmarks in its own scope: what sits
            // inside a folder goes with it.
            for key in subtree.dropFirst() {
                if let inner = source.values[key] { put(inner, "bm:\(key)", to.owner) }
            }
        }
        let prefix = parent.hasPrefix("\(to.owner)/") ? "\(to.owner)/" : ""
        insert(value, key: from.key, at: { index($0.map { prefix + $0 }) }, in: to, target)
        if from.owner != to.owner { remove(subtree.map { "bm:\($0)" }, from.owner) }
    }

    private func requireFolder(_ key: String, in bookmarks: ArdiaBookmarks) throws {
        guard key == "bar" || key == "other" || bookmarks.values[key]?["k"]?.string == "f" else {
            throw ArdiaEditError.notFound
        }
    }

    private mutating func insert(
        _ value: ArdiaJSON,
        key: String,
        at index: ([String]) -> Int,
        in place: ArdiaView.BookmarkPlace,
        _ bookmarks: ArdiaBookmarks
    ) {
        let siblings = bookmarks.children(of: place.key).filter { $0 != key }
        let slot = min(max(0, index(siblings)), siblings.count)
        var existing = siblings.map { bookmarks.values[$0]?["pos"]?.string }
        existing.insert(nil, at: slot)
        let positions = ArdiaOrder.assignPositions(existing)
        for (offset, sibling) in siblings.enumerated() {
            let position = ArdiaJSON.string(positions[offset < slot ? offset : offset + 1])
            if let record = bookmarks.values[sibling], record["pos"] != position {
                put(record.setting("pos", position), "bm:\(sibling)", place.owner)
            }
        }
        put(
            value.setting("p", .string(place.key)).setting("pos", .string(positions[slot])),
            "bm:\(key)",
            place.owner
        )
    }

    mutating func renameBookmark(_ id: String, to title: String) throws {
        guard let place = view.bookmarkPlace(id), let value = scope(place.owner).value("bm:\(place.key)") else {
            throw ArdiaEditError.notFound
        }
        put(value.setting("t", .string(title)), "bm:\(place.key)", place.owner)
    }

    /// Deletes a bookmark, or a folder with everything in it.
    mutating func deleteBookmark(_ id: String, expecting url: String?) throws {
        guard let place = view.bookmarkPlace(id), place.key != "bar", place.key != "other", !place.key.isEmpty else {
            throw ArdiaEditError.notMovable
        }
        let bookmarks = ArdiaBookmarks(scope(place.owner))
        guard let value = bookmarks.values[place.key] else { return }
        if let url, !BookmarkURL.same(value["u"]?.string, url) { throw ArdiaEditError.changed }
        remove(bookmarks.subtree(of: place.key).map { "bm:\($0)" }, place.owner)
    }

    // MARK: This device and sent tabs

    /// Sent tabs nobody opened are taken back after this long.
    static let sendLifetime: Double = 7 * 86_400_000

    /// What the desktop needs to list this phone and send tabs to it: one
    /// record in the app scope, renewed daily, and one in every profile.
    mutating func announce(name: String) {
        let app = ArdiaReplica.app
        let device = ArdiaJSON.object([
            "n": .string(name),
            "k": .string("phone"),
            "f": .array([.string("send")]),
            "s": .string(Self.day(now))
        ])
        if replica.scopes[app]?.value("dev:\(replica.device)") != device {
            replica.put(device, for: "dev:\(replica.device)", in: app, now: now)
        }
        let tabs = ArdiaJSON.object(["n": .string(name), "k": .string("phone"), "tabs": .array([])])
        for profile in view.profiles { put(tabs, "tabs:\(replica.device)", profile.id) }
    }

    /// Takes this phone off the desktop's lists.
    mutating func retire() {
        replica.remove("dev:\(replica.device)", in: ArdiaReplica.app, now: now)
        for scope in replica.scopes.keys where scope != ArdiaReplica.app {
            replica.remove("tabs:\(replica.device)", in: scope, now: now)
        }
    }

    private static func day(_ time: Double) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.dateFormat = "yyyyMMdd"
        return formatter.string(from: Date(timeIntervalSince1970: time / 1000))
    }

    mutating func send(url: String, title: String, to device: String) throws {
        guard let target = view.sendTargets().first(where: { $0.id == device }) else { throw ArdiaEditError.notFound }
        put(.object([
            "u": .string(url),
            "t": .string(title),
            "to": .string(device),
            "from": .string(replica.device),
            "at": .number(now)
        ]), "send:\(UUID().uuidString.lowercased())", target.profile)
    }

    /// Removes an arrival once this phone has taken it.
    mutating func acknowledge(_ arrival: ArdiaView.Arrival) {
        remove([arrival.key], arrival.profile)
    }

    /// Takes back this phone's sent tabs that were never opened.
    mutating func expireSends() {
        for profile in view.profiles {
            for (id, value) in scope(profile.id).live("send:")
            where value["from"]?.string == replica.device && now >= (value["at"]?.number ?? 0) + Self.sendLifetime {
                remove(["send:\(id)"], profile.id)
            }
        }
    }
}
