import Foundation

/// Reads an Ardia replica as what the app shows: profiles as spaces, their
/// bookmarks, history and devices (`shared/contract/ardia/SPEC.md` §5 to §9).
struct ArdiaView {
    let replica: ArdiaReplica

    private var app: ArdiaScope { replica.scopes[ArdiaReplica.app] ?? ArdiaScope() }

    func scope(ofProfile id: String) -> ArdiaScope {
        replica.scopes[ArdiaReplica.scope(ofProfile: id)] ?? ArdiaScope()
    }

    // MARK: Profiles

    struct Profile: Equatable {
        let id: String
        let name: String
        let icon: String?
        let isDefault: Bool
    }

    /// The profiles in the order the desktop last had them.
    var profiles: [Profile] {
        let live = app.live("prof:").filter { $0.value.isObject }
        let ids = live.keys.sorted(by: ArdiaOrder.less)
        let main = ids.first { live[$0]?["d"]?.bool == true } ?? ids.first
        let order = spaceOrder
        let rank = { (id: String) in order.firstIndex(of: id) ?? order.count }
        return ids
            .map { id in
                Profile(
                    id: id,
                    name: live[id]?["n"]?.text ?? "Profile",
                    icon: Self.icon(live[id]?["i"]),
                    isDefault: id == main
                )
            }
            .sorted { a, b in
                if rank(a.id) != rank(b.id) { return rank(a.id) < rank(b.id) }
                if a.isDefault != b.isDefault { return a.isDefault }
                let names = a.name.localizedStandardCompare(b.name)
                return names == .orderedSame ? ArdiaOrder.less(a.id, b.id) : names == .orderedAscending
            }
    }

    /// The order the newest device record of another device lists.
    private var spaceOrder: [String] {
        var newest: (stamp: String, id: String, order: [String])?
        for (id, value) in app.live("dev:") where id != replica.device {
            guard let stamp = app.records["dev:\(id)"]?.stamp,
                  let order = value["o"]?.array?.compactMap(\.string), !order.isEmpty
            else { continue }
            if let best = newest {
                guard ArdiaOrder.less(best.stamp, stamp) || (best.stamp == stamp && ArdiaOrder.less(id, best.id))
                else { continue }
            }
            newest = (stamp, id, order)
        }
        return newest?.order ?? []
    }

    /// The profile whose bookmarks and history `id` uses. Profiles can share
    /// them; a circle settles on its first member by id.
    func dataOwner(of id: String) -> String {
        let live = app.live("prof:")
        var path = [id]
        while let owner = app.value("share:\(path[path.count - 1])")?["o"]?.string,
              owner != path[path.count - 1], live[owner] != nil {
            if let loop = path.firstIndex(of: owner) {
                return path[loop...].min(by: ArdiaOrder.less) ?? id
            }
            path.append(owner)
        }
        return path[path.count - 1]
    }

    // MARK: Spaces

    func snapshot(now: Date) -> ZenSnapshot {
        var essentials: [String: [ZenTab]] = [:]
        var capability = NormalTabsCapability.disabled
        let profiles = profiles
        let spaces = profiles.map { profile -> ZenSpace in
            let scope = scope(ofProfile: profile.id)
            let pinned = ArdiaSidebar.pinned(in: scope)
            essentials[profile.id] = pinned.tiles.compactMap { Self.pinnedTab($0, pinned.tabs[$0]) }
            var tabs: [ZenItem] = []
            let takesNormalTabs = syncsOpenTabs(profile.id)
            if takesNormalTabs {
                capability = .enabled
                let open = ArdiaSidebar.open(in: scope)
                tabs = Self.items(open.nodes, in: open, tab: Self.openTab)
            }
            return ZenSpace(
                id: profile.id,
                name: profile.name,
                icon: profile.icon,
                containerGuid: profile.id,
                theme: theme(of: profile.id),
                pinned: Self.items(pinned.nodes, in: pinned, tab: Self.pinnedTab),
                tabs: tabs,
                takesNormalTabs: takesNormalTabs
            )
        }
        return ZenSnapshot(
            spaces: spaces,
            essentials: essentials,
            separateEssentialsPref: true,
            normalTabsCapability: capability,
            fetchedAt: now
        )
    }

    /// Whether a profile syncs its open tabs: the profile's switch, unless a
    /// newer marker says the desktop took its open tabs back.
    func syncsOpenTabs(_ id: String) -> Bool {
        let key = "ptab:\(id)"
        guard app.value(key)?["on"]?.bool == true, let flag = app.records[key] else { return false }
        if let marker = scope(ofProfile: id).records["otab:on"], marker.value["on"]?.bool == false {
            return !ArdiaOrder.less(flag.stamp, marker.stamp)
        }
        return true
    }

    private static func items(
        _ nodes: [ArdiaSidebar.Node],
        in sidebar: ArdiaSidebar,
        tab: (String, ArdiaJSON?) -> ZenTab?
    ) -> [ZenItem] {
        nodes.compactMap { node in
            switch node {
            case .tab(let key): return tab(key, sidebar.tabs[key]).map(ZenItem.tab)
            case .group(let key, let children): return .folder(folder(key, children, in: sidebar, tab: tab))
            }
        }
    }

    /// `ZenFolder` lists its tabs before its subfolders.
    private static func folder(
        _ key: String,
        _ children: [ArdiaSidebar.Node],
        in sidebar: ArdiaSidebar,
        tab: (String, ArdiaJSON?) -> ZenTab?
    ) -> ZenFolder {
        var tabs: [ZenTab] = []
        var subfolders: [ZenFolder] = []
        for child in children {
            switch child {
            case .tab(let id):
                if let tab = tab(id, sidebar.tabs[id]) { tabs.append(tab) }
            case .group(let id, let inner):
                subfolders.append(folder(id, inner, in: sidebar, tab: tab))
            }
        }
        return ZenFolder(
            id: key,
            name: sidebar.groups[key]?["n"]?.text ?? "Folder",
            icon: icon(sidebar.groups[key]?["i"]),
            tabs: tabs,
            subfolders: subfolders.isEmpty ? nil : subfolders
        )
    }

    private static func pinnedTab(_ key: String, _ value: ArdiaJSON?) -> ZenTab? {
        guard let url = value?["u"]?.string, ArdiaSidebar.isWeb(url) else { return nil }
        let icon = icon(value?["i"])
        return ZenTab(
            id: key,
            url: url,
            title: value?["ti"]?.string ?? "",
            icon: icon,
            hasStaticIcon: icon != nil,
            staticLabel: value?["t"]?.text
        )
    }

    private static func openTab(_ key: String, _ value: ArdiaJSON?) -> ZenTab? {
        guard let url = value?["u"]?.string else { return nil }
        return ZenTab(id: key, url: url, title: value?["t"]?.string ?? "")
    }

    /// An emoji, or `symbol:` and the name of an SF Symbol. The symbols that
    /// stand for "none" are none.
    static func icon(_ value: ArdiaJSON?) -> String? {
        guard let icon = value?.text, icon != "symbol:ardia:no-icon", icon != "symbol:square.stack.fill" else { return nil }
        return icon
    }

    /// A profile's own colours. Its light look stands for both, as a Zen
    /// theme does; a profile fixed to Dark shows its dark one.
    private func theme(of id: String) -> ZenSpaceTheme? {
        let record = app.value("pth:\(id)")
        guard record?["preset"]?.bool != true,
              let theme = record == nil ? app.value("prof:\(id)")?["th"] : record?["t"], theme.isObject
        else { return nil }
        let dark = theme["mode"]?.string == "dark" ? theme["dark"].flatMap { Self.colors(of: $0).isEmpty ? nil : $0 } : nil
        let look = dark ?? theme
        let colors = Self.colors(of: look)
        guard !colors.isEmpty else { return nil }
        return ZenSpaceTheme(
            type: "gradient",
            dots: colors.map { ZenThemeDot(color: $0) },
            opacity: min(1, max(0, look["intensity"]?.number ?? 0.6)),
            texture: min(1, max(0, look["grain"]?.number ?? 0))
        )
    }

    private static func colors(of look: ArdiaJSON) -> [ZenColorValue] {
        let colors = (look["stops"]?.array ?? []).prefix(16).compactMap { stop -> ZenColorValue? in
            guard let color = stop["color"], let red = color["r"]?.number, let green = color["g"]?.number,
                  let blue = color["b"]?.number, [red, green, blue].allSatisfy({ abs($0) < 4 })
            else { return nil }
            return ZenColorValue(red: red, green: green, blue: blue)
        }
        return Array(colors.prefix(3))
    }

    // MARK: Bookmarks

    /// Bookmark ids are the record keys. Those of a profile that keeps its own
    /// bookmarks beside the main ones carry the profile in front.
    struct BookmarkPlace: Equatable {
        let owner: String
        /// `bar`, `other`, or a record key.
        let key: String
    }

    /// The profiles that hold bookmarks and history, the main one first.
    var dataOwners: [Profile] {
        let profiles = profiles
        let main = profiles.first(where: \.isDefault).map { dataOwner(of: $0.id) }
        let owners = Set(profiles.map { dataOwner(of: $0.id) })
        return profiles.filter { $0.id == main } + profiles.filter { owners.contains($0.id) && $0.id != main }
    }

    func bookmarks() -> [BookmarkNode] {
        guard let main = dataOwners.first else { return [] }
        let others = dataOwners.dropFirst().compactMap { owner -> BookmarkNode? in
            let roots = bookmarkRoots(of: owner.id, prefix: "\(owner.id)/")
            guard roots.contains(where: { !$0.children.isEmpty }) else { return nil }
            return BookmarkNode(
                id: "\(owner.id)/",
                kind: .folder,
                title: owner.name,
                children: roots,
                isRoot: true,
                isSynthetic: true
            )
        }
        return bookmarkRoots(of: main.id, prefix: nil) + others
    }

    func bookmarkPlace(_ id: String) -> BookmarkPlace? {
        let owners = dataOwners
        guard let main = owners.first else { return nil }
        for owner in owners.dropFirst() where id.hasPrefix("\(owner.id)/") {
            return BookmarkPlace(owner: owner.id, key: String(id.dropFirst(owner.id.count + 1)))
        }
        switch id {
        case "toolbar", "mobile": return BookmarkPlace(owner: main.id, key: "bar")
        case "unfiled", "menu": return BookmarkPlace(owner: main.id, key: "other")
        default: return BookmarkPlace(owner: main.id, key: id)
        }
    }

    private func bookmarkRoots(of owner: String, prefix: String?) -> [BookmarkNode] {
        let folder = ArdiaBookmarks(scope(ofProfile: owner))
        func nodes(in parent: String, depth: Int) -> [BookmarkNode] {
            guard depth < 100 else { return [] }
            return folder.children(of: parent).compactMap { key in
                guard let value = folder.values[key] else { return nil }
                let isFolder = value["k"]?.string == "f"
                return BookmarkNode(
                    id: (prefix ?? "") + key,
                    kind: isFolder ? .folder : .bookmark,
                    title: value["t"]?.string ?? "",
                    url: isFolder ? nil : value["u"]?.string ?? "",
                    children: isFolder ? nodes(in: key, depth: depth + 1) : []
                )
            }
        }
        func root(_ key: String, _ id: String, _ title: String) -> BookmarkNode {
            BookmarkNode(
                id: prefix.map { $0 + key } ?? id,
                kind: .folder,
                title: title,
                children: nodes(in: key, depth: 0),
                isRoot: true
            )
        }
        return [root("bar", "toolbar", "Bookmarks Bar"), root("other", "unfiled", "Other Bookmarks")]
    }

    // MARK: History

    func history(limit: Int) -> [(url: String, title: String, lastVisit: Date)] {
        var newest: [String: (title: String, at: Double)] = [:]
        for owner in dataOwners {
            for (url, value) in scope(ofProfile: owner.id).live("h:") where ArdiaSidebar.isWeb(url) {
                let at = value["at"]?.number ?? 0
                if at > newest[url]?.at ?? 0 { newest[url] = (value["t"]?.string ?? "", at) }
            }
        }
        return newest
            .sorted { $0.value.at == $1.value.at ? $0.key < $1.key : $0.value.at > $1.value.at }
            .prefix(limit)
            .map { ($0.key, $0.value.title, Date(timeIntervalSince1970: $0.value.at / 1000)) }
    }

    // MARK: Devices

    struct Device: Equatable {
        let id: String
        let name: String
        let isPhone: Bool
        /// The profile a tab for this device goes through.
        let profile: String
    }

    /// Devices that take tabs, the most recently seen first.
    func sendTargets() -> [Device] {
        let profiles = profiles.sorted { $0.isDefault && !$1.isDefault }
        return app.live("dev:")
            .compactMap { id, value -> (Device, Double)? in
                guard id != replica.device,
                      value["f"]?.array?.contains(.string("send")) == true,
                      let profile = profiles.first(where: { scope(ofProfile: $0.id).seen[id] != nil })
                else { return nil }
                let device = Device(
                    id: id,
                    name: value["n"]?.text ?? "Unknown Device",
                    isPhone: value["k"]?.string == "phone",
                    profile: profile.id
                )
                return (device, scope(ofProfile: profile.id).seen[id] ?? 0)
            }
            .sorted { $0.1 == $1.1 ? ArdiaOrder.less($0.0.id, $1.0.id) : $0.1 > $1.1 }
            .map(\.0)
    }

    struct Arrival: Equatable {
        let profile: String
        let key: String
        let url: String
        let title: String
        let from: String?
        let at: Double
    }

    /// Tabs other devices sent to this one, oldest first.
    func arrivals() -> [Arrival] {
        profiles
            .flatMap { profile in
                scope(ofProfile: profile.id).live("send:").compactMap { id, value -> Arrival? in
                    guard value["to"]?.string == replica.device, let from = value["from"]?.string,
                          from != replica.device
                    else { return nil }
                    return Arrival(
                        profile: profile.id,
                        key: "send:\(id)",
                        url: value["u"]?.string ?? "",
                        title: value["t"]?.string ?? "",
                        from: app.value("dev:\(from)")?["n"]?.text,
                        at: value["at"]?.number ?? 0
                    )
                }
            }
            .sorted { $0.at == $1.at ? ArdiaOrder.less($0.key, $1.key) : $0.at < $1.at }
    }
}

/// One owner's bookmark records and who sits in which folder.
struct ArdiaBookmarks {
    private(set) var values: [String: ArdiaJSON]
    private var childrenByParent: [String: [String]] = [:]

    init(_ scope: ArdiaScope) {
        values = scope.live("bm:").filter { key, value in
            key != "bar" && key != "other" && ["u", "f"].contains(value["k"]?.string)
        }
        var parents: [String: String] = [:]
        for (key, value) in values {
            let parent = value["p"]?.string ?? "other"
            let known = parent == "bar" || parent == "other" || values[parent]?["k"]?.string == "f"
            parents[key] = known ? parent : "other"
        }
        // Two devices can move two folders into each other: the first of the
        // circle, by key, falls back to Other Bookmarks.
        var rooted = Set<String>()
        for key in values.keys.sorted(by: ArdiaOrder.less) {
            var path: [String] = []
            var at = key
            var looped = false
            while let parent = parents[at], !rooted.contains(at) {
                if path.contains(at) {
                    looped = true
                    break
                }
                path.append(at)
                at = parent
            }
            if looped {
                parents[key] = "other"
                rooted.insert(key)
            } else {
                rooted.formUnion(path)
            }
        }
        for (key, parent) in parents { childrenByParent[parent, default: []].append(key) }
    }

    /// The keys inside a folder, in order.
    func children(of parent: String) -> [String] {
        (childrenByParent[parent] ?? [])
            .map { ArdiaSidebar.Entry(key: $0, position: values[$0]?["pos"]?.string ?? "") }
            .sorted(by: ArdiaSidebar.inOrder)
            .map(\.key)
    }

    /// `key` and everything below it.
    func subtree(of key: String) -> [String] {
        var out: [String] = []
        var stack = [key]
        while let at = stack.popLast() {
            guard !out.contains(at) else { continue }
            out.append(at)
            stack += childrenByParent[at] ?? []
        }
        return out
    }
}
