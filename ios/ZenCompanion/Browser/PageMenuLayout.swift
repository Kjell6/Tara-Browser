import CoreGraphics
import Foundation

/// One entry of the page menu. The raw values are stored; Android's
/// `PageMenuLayout.kt` uses the same names and the same rules.
enum PageMenuItem: Hashable, Identifiable {
    case downloads
    case extensions
    case siteSettings
    case desktopSite
    case pageZoom
    case reader
    case translatePage
    case keepOpen
    case splitView
    case find
    case share
    case save
    case pin
    case blockAds
    case cookieBanners
    case translateSite
    case sendToDevice
    /// Saves the tab to a space the way `pin` does not: `pin` follows the
    /// choice between pinned and normal tabs in Settings.
    case pinOther
    case tabGroup
    case forceDark
    case history
    case print
    /// One of the reader's extensions, by its ID. It is no part of the
    /// standard layout: until the reader puts it somewhere, it stands nowhere,
    /// which counts as hidden.
    case webExtension(String)

    /// Every entry the app brings along. An extension is not among them.
    static let allCases: [PageMenuItem] = [
        .downloads, .extensions, .siteSettings, .desktopSite, .pageZoom, .reader, .translatePage, .keepOpen,
        .splitView, .find, .share, .save, .pin, .blockAds, .cookieBanners, .translateSite, .sendToDevice,
        .pinOther, .tabGroup, .forceDark, .history, .print
    ]

    var rawValue: String {
        switch self {
        case .downloads: "downloads"
        case .extensions: "extensions"
        case .siteSettings: "site_settings"
        case .desktopSite: "desktop_site"
        case .pageZoom: "page_zoom"
        case .reader: "reader"
        case .translatePage: "translate_page"
        case .keepOpen: "keep_open"
        case .splitView: "split_view"
        case .find: "find"
        case .share: "share"
        case .save: "save"
        case .pin: "pin"
        case .blockAds: "block_ads"
        case .cookieBanners: "cookie_banners"
        case .translateSite: "translate_site"
        case .sendToDevice: "send_to_device"
        case .pinOther: "pin_other"
        case .tabGroup: "tab_group"
        case .forceDark: "force_dark"
        case .history: "history"
        case .print: "print"
        case .webExtension(let id): Self.extensionPrefix + Self.escapes.reduce(id) { $0.replacing($1.0, with: $1.1) }
        }
    }

    init?(rawValue: String) {
        if let item = Self.byName[rawValue] {
            self = item
        } else if rawValue.hasPrefix(Self.extensionPrefix), rawValue != Self.extensionPrefix {
            let id = String(rawValue.dropFirst(Self.extensionPrefix.count))
            self = .webExtension(Self.escapes.reversed().reduce(id) { $0.replacing($1.1, with: $1.0) })
        } else {
            return nil
        }
    }

    private static let byName = Dictionary(uniqueKeysWithValues: allCases.map { ($0.rawValue, $0) })
    private static let extensionPrefix = "ext="
    /// What separates entries in a stored layout must not stand in an ID. The
    /// percent sign comes first, so what it escapes is not escaped again.
    private static let escapes = [("%", "%25"), (",", "%2C"), ("/", "%2F"), (":", "%3A"), (";", "%3B")]

    var isExtension: Bool {
        if case .webExtension = self { return true }
        return false
    }

    var id: String { rawValue }

    /// These carry a control that needs a row's width.
    var needsRow: Bool {
        switch self {
        case .pageZoom, .cookieBanners, .translateSite: return true
        default: return false
        }
    }

    /// The Site Settings card an entry belongs to, or nil for one that has no
    /// business there. Taken off the menu, an entry with a card moves to Site
    /// Settings; any other is not shown at all.
    var siteCard: Int? {
        switch self {
        case .blockAds, .cookieBanners: return 0
        case .translateSite: return 1
        case .desktopSite, .pageZoom: return 2
        case .reader, .translatePage: return 3
        default: return nil
        }
    }

    /// Its place within that card.
    fileprivate var siteOrder: Int {
        let order: [PageMenuItem] = [
            .blockAds, .cookieBanners, .translateSite, .desktopSite, .pageZoom, .reader, .translatePage
        ]
        return order.firstIndex(of: self) ?? order.count
    }
}

/// Where every entry of the page menu stands: tiles on top and at the bottom,
/// cards of rows between them, the Site Settings page, and what is not shown.
struct PageMenuLayout: Equatable {
    enum Zone: String, CaseIterable {
        /// The tiles on top.
        case top
        /// The cards of the menu's first page.
        case main
        /// The tiles at the bottom.
        case bottom
        /// The cards of the Site Settings page.
        case site
        /// Not Shown. An extension is never listed here: hidden, it is in no zone.
        case hidden

        var isTiles: Bool { self == .top || self == .bottom }
        /// Rows here are split into cards; every other zone is one list.
        var hasCards: Bool { self == .main || self == .site }
    }

    /// A slot: the index counts the group's other entries, without the one
    /// that moves there.
    struct Place: Equatable {
        var zone: Zone
        var group = 0
        var index = 0
        /// Opens a card of its own at `group`.
        var newGroup = false
    }

    enum Refusal: Equatable {
        case staysInMenu
        case needsRow(PageMenuItem)
        case full(Int)
    }

    /// How many tiles the top and the bottom each hold.
    static let tileLimit = 8

    static let standard = PageMenuLayout(zones: [
        .top: [[.downloads, .extensions]],
        .main: [[.siteSettings, .desktopSite, .pageZoom], [.reader, .translatePage], [.keepOpen, .splitView]],
        .bottom: [[.find, .share, .save, .pin]],
        .site: [[.blockAds, .cookieBanners], [.translateSite]],
        // Extras: they have a place elsewhere, and stand here for whoever wants them.
        .hidden: [[.sendToDevice, .pinOther, .tabGroup, .forceDark, .history, .print]]
    ])

    private var zones: [Zone: [[PageMenuItem]]]

    private init(zones: [Zone: [[PageMenuItem]]]) { self.zones = zones }

    /// The cards of a zone; a zone without cards is always one group.
    func groups(_ zone: Zone) -> [[PageMenuItem]] { zones[zone] ?? [] }

    func items(_ zone: Zone) -> [PageMenuItem] { groups(zone).flatMap { $0 } }

    func place(of item: PageMenuItem) -> Place {
        for zone in Zone.allCases {
            for (group, items) in groups(zone).enumerated() {
                if let index = items.firstIndex(of: item) { return Place(zone: zone, group: group, index: index) }
            }
        }
        return Place(zone: .hidden)
    }

    /// Up to two tiles are wide, icon beside name; more are small, icon over name.
    static func tilesAreWide(_ count: Int) -> Bool { count <= 2 }

    /// How many tiles each row holds: one row up to four, then two, the upper
    /// one never the fuller.
    static func tileRows(_ count: Int) -> [Int] {
        if count == 0 { return [] }
        return count <= 4 ? [count] : [count / 2, count - count / 2]
    }

    // MARK: Moving

    /// Why an entry cannot go to a zone, or nil when it can.
    func refusal(_ item: PageMenuItem, to zone: Zone) -> Refusal? {
        let from = place(of: item).zone
        if from == zone { return nil }
        if item == .siteSettings, zone == .hidden || zone == .site { return .staysInMenu }
        if zone.isTiles, item.needsRow { return .needsRow(item) }
        if zone.isTiles, items(zone).count >= Self.tileLimit { return .full(Self.tileLimit) }
        return nil
    }

    mutating func move(_ item: PageMenuItem, to place: Place) {
        guard refusal(item, to: place.zone) == nil else { return }
        // The group it leaves stays until the entry has landed, so the
        // place's group number still means the same card.
        detach(item)
        insert(item, at: place)
        dropEmptyCards()
    }

    /// The minus: off the menu's first page, to Site Settings or out of sight.
    func canRemove(_ item: PageMenuItem) -> Bool {
        let zone = place(of: item).zone
        guard zone == .top || zone == .main || zone == .bottom else { return false }
        return refusal(item, to: item.siteCard == nil ? .hidden : .site) == nil
    }

    mutating func remove(_ item: PageMenuItem) {
        guard canRemove(item) else { return }
        guard let card = item.siteCard else {
            detach(item)
            if Self.standard.place(of: item).zone == .hidden {
                insertAtHome(item)
            } else {
                insert(item, at: Place(zone: .hidden, index: items(.hidden).count))
            }
            dropEmptyCards()
            return
        }
        let groups = groups(.site)
        if let group = groups.firstIndex(where: { $0.contains { $0.siteCard == card } }) {
            let index = groups[group].firstIndex { $0.siteCard == card && $0.siteOrder > item.siteOrder }
                ?? groups[group].lastIndex { $0.siteCard == card }.map { $0 + 1 } ?? groups[group].count
            move(item, to: Place(zone: .site, group: group, index: index))
        } else {
            let group = groups.firstIndex { $0.contains { ($0.siteCard ?? .max) > card } } ?? groups.count
            move(item, to: Place(zone: .site, group: group, newGroup: true))
        }
    }

    /// The plus: onto the menu's first page. What belongs to the site lands
    /// right under Site Settings, anything else back where it is by default, or
    /// last of the rows when that is out of sight.
    mutating func add(_ item: PageMenuItem) {
        let zone = place(of: item).zone
        guard zone == .site || zone == .hidden else { return }
        guard item.siteCard != nil else {
            detach(item)
            if Self.standard.place(of: item).zone == .hidden { insertLast(item) } else { insertAtHome(item) }
            dropEmptyCards()
            return
        }
        let anchor = place(of: .siteSettings)
        guard anchor.zone == .main else {
            move(item, to: Place(zone: .main, newGroup: groups(.main).isEmpty))
            return
        }
        let card = groups(.main)[anchor.group]
        var index = anchor.index + 1
        while index < card.count, Self.standard.place(of: card[index]).zone == .site { index += 1 }
        move(item, to: Place(zone: .main, group: anchor.group, index: index))
    }

    /// Forgets extensions that are not among these: a removed one is gone, and
    /// starts anew if it is ever installed again.
    mutating func keepExtensions(_ ids: [String]) {
        zones = zones.mapValues { $0.map { $0.filter { item in
            guard case .webExtension(let id) = item else { return true }
            return ids.contains(id)
        } } }
        dropEmptyCards()
    }

    /// Settings saves tabs the other way from now on, so `pin` and `pinOther`
    /// trade meanings. A menu with only Pin follows Settings. In any other the
    /// two trade places as well, so nothing the reader chose changes.
    mutating func saveKindChanged() {
        if place(of: .pin).zone != .hidden, place(of: .pinOther).zone == .hidden { return }
        let trade: [PageMenuItem: PageMenuItem] = [.pin: .pinOther, .pinOther: .pin]
        zones = zones.mapValues { $0.map { $0.map { trade[$0] ?? $0 } } }
        // Out of sight again, it stands where the standard layout has it.
        if place(of: .pinOther).zone == .hidden {
            detach(.pinOther)
            insertAtHome(.pinOther)
        }
    }

    /// One step up or down, into the next card or zone at an end: the drag
    /// for VoiceOver.
    mutating func step(_ item: PageMenuItem, by delta: Int) {
        let from = place(of: item)
        let group = groups(from.zone)[from.group]
        if group.indices.contains(from.index + delta) {
            move(item, to: Place(zone: from.zone, group: from.group, index: from.index + delta))
            return
        }
        let next = from.group + delta
        if groups(from.zone).indices.contains(next) {
            move(item, to: Place(zone: from.zone, group: next, index: delta > 0 ? 0 : groups(from.zone)[next].count))
            return
        }
        var zone = Zone.allCases.firstIndex(of: from.zone)! + delta
        while Zone.allCases.indices.contains(zone) {
            let target = Zone.allCases[zone]
            if refusal(item, to: target) == nil {
                let cards = groups(target)
                let last = max(0, cards.count - 1)
                move(item, to: Place(
                    zone: target,
                    group: delta > 0 ? 0 : last,
                    index: delta > 0 ? 0 : cards.last?.count ?? 0,
                    newGroup: cards.isEmpty
                ))
                return
            }
            zone += delta
        }
    }

    private mutating func detach(_ item: PageMenuItem) {
        for zone in Zone.allCases {
            zones[zone] = groups(zone).map { $0.filter { $0 != item } }
        }
    }

    private mutating func insert(_ item: PageMenuItem, at place: Place) {
        if item.isExtension, place.zone == .hidden { return }
        var groups = groups(place.zone)
        if !place.zone.hasCards {
            // One list, whatever group the place names.
            groups[0].insert(item, at: min(max(place.index, 0), groups[0].count))
        } else if place.newGroup || !groups.indices.contains(place.group) {
            groups.insert([item], at: min(max(place.group, 0), groups.count))
        } else {
            groups[place.group].insert(item, at: min(max(place.index, 0), groups[place.group].count))
        }
        zones[place.zone] = groups
    }

    private mutating func dropEmptyCards() {
        for zone in Zone.allCases where zone.hasCards {
            zones[zone] = groups(zone).filter { !$0.isEmpty }
        }
    }

    /// Puts an entry that stands nowhere at its default place: beside the
    /// neighbours it has there, or in a card of its own where they are gone.
    private mutating func insertAtHome(_ item: PageMenuItem) {
        let home = Self.standard.place(of: item)
        guard !home.zone.isTiles || items(home.zone).count < Self.tileLimit else {
            insertLast(item)
            return
        }
        let siblings = Self.standard.groups(home.zone)[home.group]
        for sibling in siblings[..<home.index].reversed() {
            let place = place(of: sibling)
            if place.zone == home.zone, items(home.zone).contains(sibling) {
                insert(item, at: Place(zone: home.zone, group: place.group, index: place.index + 1))
                return
            }
        }
        for sibling in siblings[(home.index + 1)...] {
            let place = place(of: sibling)
            if place.zone == home.zone, items(home.zone).contains(sibling) {
                insert(item, at: Place(zone: home.zone, group: place.group, index: place.index))
                return
            }
        }
        insert(item, at: Place(
            zone: home.zone,
            group: groups(home.zone).count,
            index: items(home.zone).count,
            newGroup: home.zone.hasCards
        ))
    }

    /// At the end of the menu's last card.
    private mutating func insertLast(_ item: PageMenuItem) {
        let cards = groups(.main)
        insert(item, at: Place(zone: .main, group: max(0, cards.count - 1), index: cards.last?.count ?? 0))
    }

    // MARK: Storing

    /// `top:downloads,extensions;main:site_settings,desktop_site/reader;…`
    var stored: String {
        Zone.allCases.map { zone in
            zone.rawValue + ":" + groups(zone).map { $0.map(\.rawValue).joined(separator: ",") }.joined(separator: "/")
        }.joined(separator: ";")
    }

    /// Reads a stored layout. Names it does not know are skipped, and entries
    /// it does not name, new in an update, go to their default place.
    init(stored: String?) {
        guard let stored, !stored.isEmpty else {
            self = .standard
            return
        }
        var layout = PageMenuLayout(zones: [.top: [[]], .main: [], .bottom: [[]], .site: [], .hidden: [[]]])
        var seen: Set<PageMenuItem> = []
        var read: Set<Zone> = []
        for part in stored.split(separator: ";") {
            let pair = part.split(separator: ":", maxSplits: 1, omittingEmptySubsequences: false)
            guard pair.count == 2, let zone = Zone(rawValue: String(pair[0])), read.insert(zone).inserted
            else { continue }
            var groups: [[PageMenuItem]] = []
            for card in pair[1].split(separator: "/") {
                let items = card.split(separator: ",").compactMap { PageMenuItem(rawValue: String($0)) }.filter {
                    !(zone.isTiles && $0.needsRow)
                        && !($0 == .siteSettings && (zone == .site || zone == .hidden))
                        && !($0.isExtension && zone == .hidden)
                        && !seen.contains($0)
                }
                // A name twice in one card counts once.
                groups.append(items.filter { seen.insert($0).inserted })
            }
            if !zone.hasCards {
                let limit = zone.isTiles ? Self.tileLimit : Int.max
                let all = groups.flatMap { $0 }
                seen.subtract(all.dropFirst(limit))
                groups = [Array(all.prefix(limit))]
            }
            layout.zones[zone] = groups
        }
        layout.dropEmptyCards()
        for item in PageMenuItem.allCases where !seen.contains(item) { layout.insertAtHome(item) }
        self = layout
    }
}

// MARK: - The editor's geometry

/// Where everything on the Page Menu settings page stands. Every entry's
/// frame comes from the layout alone, so an entry stays one view while it
/// moves between cards and tiles, and a finger is matched against frames that
/// no running animation moves.
struct PageMenuEditorGeometry {
    struct Metrics {
        var rowHeight: CGFloat = 46
        var wideTileHeight: CGFloat = 48
        var tileHeight: CGFloat = 60
        var captionHeight: CGFloat = 26
        var hintHeight: CGFloat = 20
        /// The menu's own address row; 0 where the menu has none.
        var addressHeight: CGFloat = 50
        var gap: CGFloat = 8
        var sheetInset: CGFloat = 12
        var sectionGap: CGFloat = 22
    }

    struct Card: Identifiable {
        let zone: PageMenuLayout.Zone
        let group: Int
        let frame: CGRect
        /// Stands in for a zone with nothing in it.
        var isEmpty = false
        var id: String { "\(zone.rawValue)-\(group)" }
    }

    private(set) var items: [PageMenuItem: CGRect] = [:]
    /// The cards of rows, and the drop areas of the tiles.
    private(set) var cards: [Card] = []
    private(set) var sheets: [CGRect] = []
    /// The top of the captions: the menu's own, Site Settings, Not Shown.
    private(set) var captions: [CGFloat] = []
    private(set) var address: CGRect?
    private(set) var height: CGFloat = 0
    /// The row under Not Shown that opens the list of extensions; nil when
    /// every one of them has a place, or there is none.
    private(set) var extensionsRow: CGRect?
    /// The installed extensions that have no place in the menu.
    let restingExtensions: [PageMenuItem]
    let layout: PageMenuLayout
    private let extensions: [String]
    private let listsExtensions: Bool
    private let isEditing: Bool
    private let width: CGFloat
    private let metrics: Metrics

    /// `extensions` are the installed ones, `listsExtensions` whether their
    /// list is open. Without `isEditing` there is the menu alone, at the same
    /// place, and nothing for what stands empty.
    init(
        layout: PageMenuLayout, extensions: [String] = [], listsExtensions: Bool = false,
        isEditing: Bool = true, width: CGFloat, metrics: Metrics
    ) {
        self.layout = layout
        self.extensions = extensions
        self.listsExtensions = listsExtensions
        self.isEditing = isEditing
        restingExtensions = extensions.map(PageMenuItem.webExtension).filter { layout.place(of: $0).zone == .hidden }
        self.width = width
        self.metrics = metrics
        let inner = max(0, width - 2 * metrics.sheetInset)
        let left = metrics.sheetInset
        let gap = metrics.gap
        var y: CGFloat = 0

        func rowCards(_ zone: PageMenuLayout.Zone, into geometry: inout PageMenuEditorGeometry) {
            let groups = layout.groups(zone).filter { !$0.isEmpty }
            if groups.isEmpty, isEditing {
                geometry.cards.append(Card(
                    zone: zone, group: 0,
                    frame: CGRect(x: left, y: y, width: inner, height: metrics.rowHeight), isEmpty: true
                ))
                y += metrics.rowHeight + gap
            }
            for (group, items) in groups.enumerated() {
                let height = CGFloat(items.count) * metrics.rowHeight
                geometry.cards.append(Card(
                    zone: zone, group: group, frame: CGRect(x: left, y: y, width: inner, height: height)
                ))
                for (index, item) in items.enumerated() {
                    geometry.items[item] = CGRect(
                        x: left, y: y + CGFloat(index) * metrics.rowHeight, width: inner, height: metrics.rowHeight
                    )
                }
                y += height + gap
            }
        }

        // One card: the entries, the extensions' row, and their list when open.
        func hiddenCard(into geometry: inout PageMenuEditorGeometry) {
            guard !geometry.restingExtensions.isEmpty else { return rowCards(.hidden, into: &geometry) }
            let top = y
            func row() -> CGRect {
                defer { y += metrics.rowHeight }
                return CGRect(x: left, y: y, width: inner, height: metrics.rowHeight)
            }
            for item in layout.items(.hidden) { geometry.items[item] = row() }
            geometry.extensionsRow = row()
            if listsExtensions {
                for item in geometry.restingExtensions { geometry.items[item] = row() }
            }
            geometry.cards.append(Card(
                zone: .hidden, group: 0, frame: CGRect(x: left, y: top, width: inner, height: y - top)
            ))
            y += gap
        }

        func tiles(_ zone: PageMenuLayout.Zone, into geometry: inout PageMenuEditorGeometry) {
            let items = layout.items(zone)
            let rows = PageMenuLayout.tileRows(items.count)
            let height = PageMenuLayout.tilesAreWide(items.count) ? metrics.wideTileHeight : metrics.tileHeight
            let top = y
            var next = 0
            for count in rows {
                let side = (inner - CGFloat(count - 1) * gap) / CGFloat(count)
                for column in 0..<count {
                    geometry.items[items[next]] = CGRect(
                        x: left + CGFloat(column) * (side + gap), y: y, width: side, height: height
                    )
                    next += 1
                }
                y += height + gap
            }
            if rows.isEmpty {
                guard isEditing else { return }
                y += 2 * gap
            }
            geometry.cards.append(Card(
                zone: zone, group: 0,
                frame: CGRect(x: left, y: top, width: inner, height: max(0, y - top - gap)), isEmpty: rows.isEmpty
            ))
        }

        func sheet(into geometry: inout PageMenuEditorGeometry, _ content: (inout PageMenuEditorGeometry) -> Void) {
            let top = y
            y += metrics.sheetInset
            content(&geometry)
            y += metrics.sheetInset - gap
            geometry.sheets.append(CGRect(x: 0, y: top, width: width, height: y - top))
            y += metrics.sectionGap
        }

        captions.append(y)
        y += metrics.captionHeight
        sheet(into: &self) { geometry in
            tiles(.top, into: &geometry)
            rowCards(.main, into: &geometry)
            tiles(.bottom, into: &geometry)
            if metrics.addressHeight > 0 {
                geometry.address = CGRect(x: left, y: y, width: inner, height: metrics.addressHeight)
                y += metrics.addressHeight + gap
            }
        }
        guard isEditing else {
            height = max(0, y - metrics.sectionGap)
            return
        }
        captions.append(y)
        y += metrics.captionHeight + metrics.hintHeight
        sheet(into: &self) { rowCards(.site, into: &$0) }
        captions.append(y)
        y += metrics.captionHeight
        sheet(into: &self) { hiddenCard(into: &$0) }
        height = max(0, y - metrics.sectionGap)
    }

    enum Target: Equatable {
        case place(PageMenuLayout.Place)
        case refused(PageMenuLayout.Refusal)
    }

    /// Where the entry under the finger would go. Nil over its own place and
    /// outside every zone: nothing moves then.
    func target(for item: PageMenuItem, at point: CGPoint) -> Target? {
        let target = nearest(to: point, for: item)
        guard case .place(let place)? = target, place.zone.isTiles, layout.place(of: item).zone == place.zone
        else { return target }
        // Tiles change size with their row, so the tile that makes way can end
        // up under the finger again. A move that would be taken back at once
        // is not made.
        var moved = layout
        moved.move(item, to: place)
        guard moved != layout else { return nil }
        let after = PageMenuEditorGeometry(
            layout: moved, extensions: extensions, listsExtensions: listsExtensions,
            isEditing: isEditing, width: width, metrics: metrics
        )
        guard case .place(let next)? = after.nearest(to: point, for: item) else { return target }
        return next == place ? target : nil
    }

    private func nearest(to point: CGPoint, for item: PageMenuItem) -> Target? {
        if items[item]?.contains(point) == true { return nil }
        let from = layout.place(of: item)
        let alone = from.zone.hasCards && layout.groups(from.zone)[from.group].count == 1
        for card in cards where point.x >= card.frame.minX - 24 && point.x <= card.frame.maxX + 24 {
            // The gap over or under a card opens a new one.
            if card.zone.hasCards, !card.isEmpty, layout.refusal(item, to: card.zone) == nil {
                for (edge, group) in [(card.frame.minY - 4, card.group), (card.frame.maxY + 4, card.group + 1)]
                where abs(point.y - edge) < 5 {
                    if alone, from.zone == card.zone, group == from.group || group == from.group + 1 { return nil }
                    return .place(.init(zone: card.zone, group: group, newGroup: true))
                }
            }
            let slack: CGFloat = card.zone.isTiles ? 5 : 0
            guard point.y >= card.frame.minY - slack, point.y <= card.frame.maxY + slack else { continue }
            if let refusal = layout.refusal(item, to: card.zone) { return .refused(refusal) }
            // Their list keeps its own order.
            if item.isExtension, card.zone == .hidden, from.zone == .hidden { return nil }
            if card.isEmpty { return .place(.init(zone: card.zone, newGroup: card.zone.hasCards)) }
            let others = layout.groups(card.zone)[card.group].filter { $0 != item }
            let index = others.firstIndex { other in
                guard let frame = items[other] else { return false }
                if card.zone.isTiles {
                    return point.y < frame.minY - 4 || (point.y <= frame.maxY + 4 && point.x < frame.midX)
                }
                return point.y < frame.midY
            } ?? others.count
            return .place(.init(zone: card.zone, group: card.group, index: index))
        }
        return nil
    }
}
