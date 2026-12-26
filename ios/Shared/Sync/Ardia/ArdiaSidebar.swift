import Foundation

/// One profile's sidebar as its records describe it: which tab sits in which
/// group, and in what order (`shared/contract/ardia/SPEC.md` §6). The same
/// reading serves the pinned tabs and the open tabs, and it is what an edit
/// plans its positions against.
struct ArdiaSidebar {
    struct Entry: Equatable {
        let key: String
        let position: String
    }

    indirect enum Node: Equatable {
        case tab(String)
        case group(String, [Node])
    }

    /// The tabs by key, and the groups' own records by key.
    private(set) var tabs: [String: ArdiaJSON]
    private(set) var groups: [String: ArdiaJSON]
    /// A nested group's parent.
    private(set) var parents: [String: String]
    /// The innermost group of a tab.
    private(set) var groupOf: [String: String]

    // MARK: Pinned tabs

    /// Pinned tabs that show as tiles above the list, in order.
    private(set) var tiles: [String] = []

    static func pinned(in scope: ArdiaScope) -> ArdiaSidebar {
        let top = scope.live("pin:g:").filter { $0.value.isObject }
        let nested = scope.live("pinn:g:").filter { $0.value.isObject }
        var sidebar = ArdiaSidebar(
            tabs: scope.live("pin:t:").filter { $0.value.isObject },
            groups: top.merging(nested) { root, _ in root },
            parentOf: { nested[$0]?["p"]?.string },
            groupIn: { $0["g"]?.string }
        )
        // Where both records exist, the nested one describes a nested group.
        // Only the other one has a position.
        for (id, value) in nested {
            if sidebar.parents[id] != nil { sidebar.groups[id] = value }
            sidebar.groups[id] = sidebar.groups[id]?.setting("pos", top[id]?["pos"] ?? .null)
        }
        for (key, value) in scope.live("pinn:t:") {
            guard let outer = sidebar.groupOf[key], let inner = value["g"]?.string, sidebar.groups[inner] != nil,
                  sidebar.chain(of: inner).first == sidebar.chain(of: outer).first
            else { continue }
            sidebar.groupOf[key] = inner
        }
        let rows = Set(scope.live("pinrow:").filter { $0.value.number == 1 }.keys)
        let standalone = sidebar.ordered(sidebar.tabs.keys.filter { sidebar.groupOf[$0] == nil })
        sidebar.tiles = standalone.map(\.key).filter { !rows.contains($0) }
        sidebar.nodes = sidebar.pinnedNodes(
            rows: standalone.map(\.key).filter(rows.contains),
            order: scope.live("pord:g:")
        )
        return sidebar
    }

    /// Rows and groups below the tiles, in the order Ardia shows them.
    private(set) var nodes: [Node] = []

    /// A group follows the row its order record names; one without a record,
    /// or whose row is gone, comes after the last row. With no order record at
    /// all, positions alone decide.
    private func pinnedNodes(rows: [String], order: [String: ArdiaJSON]) -> [Node] {
        let blocks = rootGroups.compactMap { root -> (String, Node)? in
            let children = children(of: root)
            return children.isEmpty ? nil : (root, .group(root, children))
        }
        guard blocks.contains(where: { order[$0.0] != nil }) else {
            let all = rows.map { (Entry(key: $0, position: position(ofTab: $0)), Node.tab($0)) }
                + blocks.map { (Entry(key: $0.0, position: position(ofGroup: $0.0)), $0.1) }
            return all.sorted { Self.inOrder($0.0, $1.0) }.map(\.1)
        }
        var first: [Node] = []
        var after: [String: [Node]] = [:]
        var last: [Node] = []
        for (root, block) in blocks {
            guard let anchor = order[root] else {
                last.append(block)
                continue
            }
            if let row = anchor["a"]?.string {
                if rows.contains(row) { after[row, default: []].append(block) } else { last.append(block) }
            } else {
                first.append(block)
            }
        }
        return first + rows.flatMap { [.tab($0)] + (after[$0] ?? []) } + last
    }

    // MARK: Open tabs

    static func open(in scope: ArdiaScope) -> ArdiaSidebar {
        let groups = scope.live("otab:g:").filter { $0.value.isObject }
        let pinned = scope.live("pin:t:")
        var sidebar = ArdiaSidebar(
            tabs: scope.live("otab:t:").filter { key, value in
                // Pinning a tab writes its pin before the open tab goes.
                pinned[key] == nil && ArdiaSidebar.isWeb(value["u"]?.string) && value["pos"]?.text != nil
            },
            groups: groups,
            parentOf: { groups[$0]?["p"]?.string },
            groupIn: { $0["g"]?.string }
        )
        // A group stands where its first tab stands.
        var placed = Set<String>()
        for entry in sidebar.ordered(Array(sidebar.tabs.keys)) {
            guard let group = sidebar.groupOf[entry.key] else {
                sidebar.nodes.append(.tab(entry.key))
                continue
            }
            let root = sidebar.chain(of: group)[0]
            if placed.insert(root).inserted {
                sidebar.nodes.append(.group(root, sidebar.children(of: root)))
            }
        }
        return sidebar
    }

    static func isWeb(_ url: String?) -> Bool {
        guard let url = url?.lowercased() else { return false }
        return url.hasPrefix("http://") || url.hasPrefix("https://")
    }

    // MARK: Structure

    private init(
        tabs: [String: ArdiaJSON],
        groups: [String: ArdiaJSON],
        parentOf: (String) -> String?,
        groupIn: (ArdiaJSON) -> String?
    ) {
        self.tabs = tabs
        self.groups = groups
        var parents: [String: String] = [:]
        for id in groups.keys {
            if let parent = parentOf(id), parent != id, groups[parent] != nil { parents[id] = parent }
        }
        // Two devices can nest two groups into each other: the first of the
        // circle, by key, becomes a group of its own again.
        for start in groups.keys.sorted(by: ArdiaOrder.less) {
            var path: [String] = []
            var at: String? = start
            while let id = at {
                if let loop = path.firstIndex(of: id) {
                    if let first = path[loop...].min(by: ArdiaOrder.less) { parents[first] = nil }
                    break
                }
                path.append(id)
                at = parents[id]
            }
        }
        self.parents = parents
        groupOf = tabs.compactMapValues { groupIn($0).flatMap { groups[$0] == nil ? nil : $0 } }
    }

    /// The groups around and including `group`, outermost first.
    func chain(of group: String) -> [String] {
        var out = [group]
        while let parent = parents[out[0]] { out.insert(parent, at: 0) }
        return out
    }

    /// Standalone pinned tabs and outermost groups share one row of positions.
    func position(ofTab key: String) -> String { Self.position(tabs[key], key) }
    func position(ofGroup key: String) -> String { Self.position(groups[key], key) }

    private static func position(_ value: ArdiaJSON?, _ key: String) -> String {
        value?["pos"]?.string ?? "\u{ffff}\(key)"
    }

    func ordered(_ keys: [String]) -> [Entry] {
        keys.map { Entry(key: $0, position: position(ofTab: $0)) }.sorted(by: Self.inOrder)
    }

    static func inOrder(_ a: Entry, _ b: Entry) -> Bool {
        a.position == b.position ? ArdiaOrder.less(a.key, b.key) : ArdiaOrder.less(a.position, b.position)
    }

    var rootGroups: [String] {
        groups.keys.filter { parents[$0] == nil }
            .map { Entry(key: $0, position: position(ofGroup: $0)) }
            .sorted(by: Self.inOrder)
            .map(\.key)
    }

    /// Every tab inside an outermost group, nested ones included, in order.
    func members(ofRoot root: String) -> [Entry] {
        ordered(tabs.keys.filter { groupOf[$0].map { chain(of: $0)[0] } == root })
    }

    private func children(of root: String) -> [Node] {
        final class Branch {
            var nodes: [(tab: String?, group: String?)] = []
        }
        var branches: [String: Branch] = [root: Branch()]
        for member in members(ofRoot: root) {
            guard let group = groupOf[member.key] else { continue }
            let chain = chain(of: group)
            for (parent, id) in zip(chain, chain.dropFirst()) where branches[id] == nil {
                branches[id] = Branch()
                branches[parent]?.nodes.append((nil, id))
            }
            branches[group]?.nodes.append((member.key, nil))
        }
        func build(_ id: String) -> [Node] {
            (branches[id]?.nodes ?? []).compactMap { entry in
                if let tab = entry.tab { return .tab(tab) }
                return entry.group.map { .group($0, build($0)) }
            }
        }
        return build(root)
    }
}
