import SwiftUI
import UIKit
import WebKit

/// One place a long press on Back or Forward offers.
struct PageHistoryEntry: Equatable {
    enum Target: Equatable {
        /// The page still under the error panel.
        case reveal
        /// A document of this tab.
        case item(WKBackForwardListItem)
        /// The tab a link opened this one from.
        case opener
    }

    var target: Target
    var title: String
    /// Nil for a private page that is locked or behind a normal tab, which keeps its address to itself.
    var url: URL?

    /// Nil for the empty document a tab can start on.
    init?(_ item: WKBackForwardListItem, target: Target? = nil) {
        guard item.url.absoluteString != "about:blank" else { return nil }
        self.init(
            target: target ?? .item(item),
            title: PageTitle.headline(item.title ?? "", url: item.url),
            url: item.url
        )
    }

    init(target: Target, title: String, url: URL?) {
        self.target = target
        self.title = title
        self.url = url
    }

    /// The tab a link opened `page` from, as one more page behind it.
    @MainActor
    static func opener(of page: OpenPage?, in pages: OpenPagesStore) -> PageHistoryEntry? {
        guard let page, let opener = page.openerID.flatMap(pages.page) else { return nil }
        // A private page keeps its title and address to itself while it is
        // locked, and always in a normal tab: a blank private one can be
        // turned into that.
        if PrivateTabLock.shared.isLocked(page: opener.model.privateLockID)
            || (opener.model.isPrivate && !page.model.isPrivate) {
            return PageHistoryEntry(target: .opener, title: String(localized: "kept.private_tab"), url: nil)
        }
        return PageHistoryEntry(target: .opener, title: opener.title, url: opener.url)
    }
}

/// What the navigation row's Back and Forward list on a long press, the
/// nearest page first.
struct PageHistoryMenu {
    var back: [PageHistoryEntry] = []
    var forward: [PageHistoryEntry] = []
    /// A private page asks no site for its icon, and no icon stays behind.
    var isPrivate = false
    /// The finger is down, the menu not open yet. WebKit's list follows the
    /// address a moment later on a step within one document, and nothing tells
    /// of that: this reads it once more.
    var onPress: () -> Void = {}
    var onPick: (PageHistoryEntry) -> Void = { _ in }

    /// The lists for `page`. Empty while it is locked: its titles are private.
    @MainActor
    static func menu(
        for page: OpenPage?,
        model: MiniBrowserModel,
        in pages: OpenPagesStore,
        locked: Bool = false,
        onPick: @escaping (PageHistoryEntry) -> Void
    ) -> PageHistoryMenu {
        guard !locked else { return PageHistoryMenu() }
        return PageHistoryMenu(
            back: model.entriesBehind + [PageHistoryEntry.opener(of: page, in: pages)].compactMap { $0 },
            forward: model.entriesAhead,
            isPrivate: model.isPrivate,
            onPress: { model.historyDidChange() },
            onPick: onPick
        )
    }
}

/// The rows of the menu. The system puts the first one next to the finger.
struct PageHistoryRows: View {
    var entries: [PageHistoryEntry]
    var isPrivate: Bool
    var icons: PageHistoryIcons
    var onPick: (PageHistoryEntry) -> Void

    var body: some View {
        ForEach(Array(entries.enumerated()), id: \.offset) { _, entry in
            Button {
                onPick(entry)
            } label: {
                Text(verbatim: MenuText.fitted(entry.title, style: .body))
                if let url = entry.url {
                    Text(verbatim: MenuText.fitted(MiniBrowserTopBar.domain(of: url), style: .subheadline))
                }
                // Only a private opener comes without an address.
                if isPrivate || entry.url == nil {
                    Image("incognito")
                } else if let icon = icons.icon(for: entry.url) {
                    Image(uiImage: icon)
                } else {
                    Image(systemName: "globe")
                }
            }
        }
    }
}

/// The system's menu breaks a long title into several lines. These keep to one
/// and end in "…".
enum MenuText {
    /// The room a row leaves beside its icon: the system's menu is 250 wide,
    /// whatever it holds.
    static let width: CGFloat = 156

    static func fitted(_ text: String, style: UIFont.TextStyle, width: CGFloat = width) -> String {
        let font = UIFont.preferredFont(forTextStyle: style)
        let line = text.replacingOccurrences(of: "\n", with: " ")
        func fits(_ text: String) -> Bool {
            (text as NSString).size(withAttributes: [.font: font]).width <= width
        }
        // No line shows more than this, and a page's title has no upper limit.
        let characters = Array(line.prefix(200))
        if characters.count == line.count, fits(line) { return line }
        var low = 0
        var high = characters.count
        while low < high {
            let middle = (low + high + 1) / 2
            if fits(String(characters[..<middle]) + "…") { low = middle } else { high = middle - 1 }
        }
        return String(characters[..<low]).trimmingCharacters(in: .whitespaces) + "…"
    }
}

/// The sites' icons at the size a menu shows them: it draws a picture as large
/// as it is. Loaded as the finger comes down, so they are there with the menu.
@MainActor
@Observable
final class PageHistoryIcons {
    private var icons: [String: UIImage] = [:]
    private static let side: CGFloat = 22

    func icon(for url: URL?) -> UIImage? {
        url.flatMap { icons[Self.key($0)] }
    }

    func load(_ entries: [PageHistoryEntry]) {
        var asked = Set<String>()
        for url in entries.compactMap(\.url) {
            let key = Self.key(url)
            guard icons[key] == nil, asked.insert(key).inserted else { continue }
            let address = url.absoluteString
            if let cached = FaviconLoader.shared.cached(pageURL: address, directURL: nil) {
                icons[key] = Self.sized(cached)
                continue
            }
            Task {
                guard let image = await FaviconLoader.shared.image(pageURL: address, directURL: nil) else { return }
                icons[key] = Self.sized(image)
            }
        }
    }

    private static func key(_ url: URL) -> String {
        FaviconResolver.cacheKey(pageURL: url.absoluteString, directURL: nil, dataURL: nil) ?? url.absoluteString
    }

    private static func sized(_ image: UIImage) -> UIImage {
        let bounds = CGRect(x: 0, y: 0, width: side, height: side)
        let scale = min(side / max(image.size.width, 1), side / max(image.size.height, 1))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        return UIGraphicsImageRenderer(bounds: bounds).image { _ in
            UIBezierPath(roundedRect: bounds, cornerRadius: side * 0.22).addClip()
            image.draw(in: CGRect(
                x: (side - size.width) / 2, y: (side - size.height) / 2, width: size.width, height: size.height
            ))
        }.withRenderingMode(.alwaysOriginal)
    }
}
