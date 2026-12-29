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

/// Back's or Forward's touch target. It lies over the bar's glass, not in it:
/// a menu opened from inside the glass makes the system morph the whole bar
/// into the menu. From here the menu stands above the bar, which stays.
struct PageHistoryButton: UIViewRepresentable {
    var entries: [PageHistoryEntry]
    var isPrivate: Bool
    var icons: PageHistoryIcons
    var label: String
    var onPressChange: (Bool) -> Void
    var onTap: () -> Void
    var onPick: (PageHistoryEntry) -> Void

    func makeUIView(context: Context) -> HistoryMenuButton {
        let button = HistoryMenuButton(type: .custom)
        // The nearest page next to the finger.
        button.preferredMenuElementOrder = .priority
        button.addAction(UIAction { [weak button] _ in button?.onTap() }, for: .touchUpInside)
        return button
    }

    func updateUIView(_ button: HistoryMenuButton, context: Context) {
        button.accessibilityLabel = label
        button.onPressChange = onPressChange
        button.onTap = onTap
        // Read here, so an icon that arrives late updates the open menu.
        button.show(entries.map { entry in
            HistoryMenuButton.Row(
                entry: entry, icon: isPrivate ? nil : icons.icon(for: entry.url),
                isPrivate: isPrivate || entry.url == nil
            )
        }, onPick: onPick)
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: HistoryMenuButton, context: Context) -> CGSize? {
        proposal.replacingUnspecifiedDimensions()
    }
}

final class HistoryMenuButton: UIButton {
    struct Row: Equatable {
        var entry: PageHistoryEntry
        var icon: UIImage?
        /// Only a private opener comes without an address.
        var isPrivate: Bool
    }

    /// From the bar's top up to where the menu ends.
    private static let menuGap: CGFloat = 8

    var onPressChange: (Bool) -> Void = { _ in }
    var onTap: () -> Void = {}
    private var onPick: (PageHistoryEntry) -> Void = { _ in }
    private var rows: [Row] = []
    /// The menu for `rows`, on the button as soon as none is open.
    private var listed: UIMenu?
    private var isMenuOpen = false
    private let impact = UIImpactFeedbackGenerator(style: .medium)

    override var isHighlighted: Bool {
        didSet {
            guard isHighlighted != oldValue else { return }
            if isHighlighted { impact.prepare() }
            onPressChange(isHighlighted)
        }
    }

    func show(_ rows: [Row], onPick: @escaping (PageHistoryEntry) -> Void) {
        self.onPick = onPick
        guard rows != self.rows else { return }
        self.rows = rows
        let menu = UIMenu(children: rows.map { row in
            // The site's icon stands for its address, which leaves the title
            // two lines. Private pages show no icon, so they keep the address.
            UIAction(
                title: MenuText.fitted(
                    row.entry.title, style: .body, width: row.isPrivate ? MenuText.width : MenuText.twoLines
                ),
                subtitle: row.isPrivate ? row.entry.url.map {
                    MenuText.fitted(MiniBrowserTopBar.domain(of: $0), style: .subheadline)
                } : nil,
                image: row.isPrivate ? UIImage(named: "incognito") : row.icon ?? UIImage(systemName: "globe")
            ) { [weak self] _ in self?.onPick(row.entry) }
        })
        listed = rows.isEmpty ? nil : menu
        guard isMenuOpen else { return applyMenu() }
        // A new `menu` on the button would close the open one, so that waits.
        if rows.isEmpty {
            // Locked meanwhile: the titles are private.
            contextMenuInteraction?.dismissMenu()
        } else {
            contextMenuInteraction?.updateVisibleMenu { _ in menu }
        }
    }

    private func applyMenu() {
        menu = listed
        isContextMenuInteractionEnabled = listed != nil
    }

    /// Where the menu grows from: a spot above the bar.
    private var menuOrigin: CGPoint { CGPoint(x: bounds.midX, y: -Self.menuGap) }

    override func menuAttachmentPoint(for configuration: UIContextMenuConfiguration) -> CGPoint {
        menuOrigin
    }

    override func contextMenuInteraction(
        _ interaction: UIContextMenuInteraction, willDisplayMenuFor configuration: UIContextMenuConfiguration,
        animator: UIContextMenuInteractionAnimating?
    ) {
        super.contextMenuInteraction(interaction, willDisplayMenuFor: configuration, animator: animator)
        isMenuOpen = true
        impact.impactOccurred()
    }

    override func contextMenuInteraction(
        _ interaction: UIContextMenuInteraction, willEndFor configuration: UIContextMenuConfiguration,
        animator: UIContextMenuInteractionAnimating?
    ) {
        super.contextMenuInteraction(interaction, willEndFor: configuration, animator: animator)
        // Not before the picked row has done its work.
        let closed = { [weak self] in
            guard let self else { return }
            isMenuOpen = false
            applyMenu()
        }
        if let animator { animator.addCompletion(closed) } else { closed() }
    }

    override func contextMenuInteraction(
        _ interaction: UIContextMenuInteraction,
        previewForHighlightingMenuWithConfiguration configuration: UIContextMenuConfiguration
    ) -> UITargetedPreview? {
        menuSource
    }

    override func contextMenuInteraction(
        _ interaction: UIContextMenuInteraction,
        previewForDismissingMenuWithConfiguration configuration: UIContextMenuConfiguration
    ) -> UITargetedPreview? {
        menuSource
    }

    /// An empty view for the system to grow the menu from, in place of the
    /// button. Nil once the button is gone, as a preview needs a window.
    private var menuSource: UITargetedPreview? {
        guard window != nil else { return nil }
        let source = UIView(frame: CGRect(x: 0, y: 0, width: bounds.width, height: 1))
        let parameters = UIPreviewParameters()
        parameters.backgroundColor = .clear
        parameters.shadowPath = UIBezierPath()
        return UITargetedPreview(
            view: source, parameters: parameters, target: UIPreviewTarget(container: self, center: menuOrigin)
        )
    }
}

/// The system's menu breaks a long title into as many lines as it needs. These
/// keep to one or two and end in "…".
enum MenuText {
    /// The room a row leaves beside its icon: the system's menu is 250 wide,
    /// whatever it holds.
    static let width: CGFloat = 156
    /// Two such lines, less what breaking between words leaves empty.
    static let twoLines: CGFloat = 270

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
    private static let side: CGFloat = 20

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
