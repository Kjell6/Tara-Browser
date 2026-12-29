import SwiftUI

/// How the page menu's entries are named and drawn: the menu itself and its
/// settings page both take it from here. A few names follow what Settings has
/// the entry do.
@MainActor
struct PageMenuNames {
    /// How Settings saves a tab to a space.
    var tabKind = SaveKind.pinned
    /// Where Save can put a page.
    var bookmarks = true
    var essentials = false
    /// The page is an essential already: Save, with nowhere else to put it, takes it out.
    var isEssential = false

    /// What `pin` or `pinOther` saves the tab as.
    func tabKind(of item: PageMenuItem) -> SaveKind {
        (item == .pinOther) == (tabKind == .pinned) ? .normal : .pinned
    }

    func title(_ item: PageMenuItem) -> Text {
        switch item {
        case .downloads: Text("browser.downloads.title")
        case .extensions: Text(verbatim: "Extensions")
        case .siteSettings: Text("browser.site_settings")
        case .desktopSite: Text("browser.desktop_site")
        case .pageZoom: Text("browser.page_zoom")
        case .reader: Text("browser.reader")
        case .translatePage: Text("browser.translate.page")
        case .keepOpen: Text("kept.keep_open")
        case .splitView: Text(verbatim: SplitViewText.splitView)
        case .find: Text("browser.find_on_page")
        case .share: Text("browser.share")
        case .save:
            if !essentials {
                Text(verbatim: "Save to Bookmarks")
            } else if bookmarks {
                Text(verbatim: "Save Page to…")
            } else {
                Text(isEssential ? "essentials.remove" : "essentials.add_page")
            }
        case .pin, .pinOther:
            tabKind(of: item) == .pinned ? Text("browser.pin_to_space") : Text(verbatim: "Save Tab to Space")
        case .blockAds: Text("blocking.site.ads_and_trackers")
        case .cookieBanners: Text(verbatim: "Cookie Banners")
        case .translateSite: Text("browser.translate.site")
        case .sendToDevice: Text("send_tab.title")
        case .tabGroup: Text(verbatim: "Add to Tab Group")
        case .forceDark: Text(verbatim: "Force Dark Mode")
        case .history: Text("archive.history")
        case .print: Text(verbatim: "Print")
        case .webExtension(let id):
            Text(verbatim: BrowserExtensions.installed.first { $0.id == id }?.name ?? "Extension")
        }
    }

    /// One word for a small tile; the entries that never are one keep their title.
    func shortTitle(_ item: PageMenuItem) -> Text {
        switch item {
        case .siteSettings: Text(verbatim: "Site")
        case .desktopSite: Text(verbatim: "Desktop")
        case .translatePage: Text(verbatim: "Translate")
        case .keepOpen: Text(verbatim: "Keep")
        case .splitView: Text(verbatim: "Split")
        case .find: Text("browser.find_short")
        case .save: Text("browser.save_short")
        case .pin, .pinOther: tabKind(of: item) == .pinned ? Text("browser.pin_short") : Text(verbatim: "Save Tab")
        case .blockAds: Text(verbatim: "Block Ads")
        case .sendToDevice: Text(verbatim: "Send")
        case .tabGroup: Text(verbatim: "Group")
        case .forceDark: Text(verbatim: "Dark")
        default: title(item)
        }
    }

    /// Nil for Keep Tab Open, whose anchor is the app's own drawing, and for an
    /// extension, which brings its icon along.
    fileprivate func symbol(_ item: PageMenuItem) -> String? {
        switch item {
        case .downloads: "arrow.down.circle"
        case .extensions: "puzzlepiece.extension"
        case .siteSettings: "slider.horizontal.3"
        case .desktopSite: "laptopcomputer"
        case .pageZoom: "textformat.size"
        case .reader: "doc.plaintext"
        case .translatePage: "translate"
        case .translateSite: "globe"
        case .keepOpen, .webExtension: nil
        case .splitView: "rectangle.split.1x2"
        case .find: "magnifyingglass"
        case .share: "square.and.arrow.up"
        case .save: "bookmark"
        case .pin, .pinOther: tabKind(of: item) == .pinned ? "pin" : "plus.rectangle.on.rectangle"
        case .blockAds: "checkmark.shield"
        case .cookieBanners: "checkmark.seal"
        case .sendToDevice: "laptopcomputer.and.iphone"
        case .tabGroup: "rectangle.stack"
        case .forceDark: "moon"
        case .history: "clock.arrow.circlepath"
        case .print: "printer"
        }
    }
}

extension PageMenuItem {
    /// How far a name may shrink to fit. An extension's can be of any length:
    /// it keeps its size and is cut off instead.
    func shrinks(to scale: CGFloat) -> CGFloat { isExtension ? 1 : scale }
}

/// An entry's icon in a row, in the column every row shares.
struct PageMenuIcon: View {
    let item: PageMenuItem
    var names = PageMenuNames()
    var size: CGFloat = 16

    var body: some View {
        Group {
            if let symbol = names.symbol(item) {
                Image(systemName: symbol)
                    .font(.system(size: size, weight: .semibold))
            } else if case .webExtension(let id) = item {
                ExtensionIcon(image: BrowserExtensions.icon(of: id, side: size + 6), side: size + 6)
            } else {
                Image("anchor")
                    .resizable()
                    .scaledToFit()
                    .frame(width: size + 4, height: size + 4)
            }
        }
        .frame(width: 24)
    }
}

/// A tile's icon and name: side by side in a wide tile, stacked in a small one.
struct PageMenuTileLabel: View {
    let item: PageMenuItem
    let names: PageMenuNames
    /// Replaces the entry's own name.
    var title: Text? = nil
    let wide: Bool
    let tint: Color

    var body: some View {
        Group {
            if wide {
                HStack(spacing: 12) {
                    PageMenuIcon(item: item, names: names)
                    (title ?? names.title(item))
                        .zenFont(16, weight: .medium, design: .rounded)
                        .lineLimit(1)
                        .minimumScaleFactor(item.shrinks(to: 0.7))
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 14)
                .frame(minHeight: MiniBrowserChromeMetrics.menuDestinationTileHeight)
            } else {
                VStack(spacing: 6) {
                    PageMenuIcon(item: item, names: names, size: 20)
                        .frame(height: 24)
                    (title ?? names.shortTitle(item))
                        .zenFont(11, weight: .semibold, design: .rounded)
                        .lineLimit(1)
                        .minimumScaleFactor(item.shrinks(to: 0.75))
                        .padding(.horizontal, item.isExtension ? 6 : 0)
                }
                .frame(maxWidth: .infinity)
                .frame(height: MiniBrowserChromeMetrics.menuTileHeight)
            }
        }
        .foregroundStyle(tint)
    }
}
