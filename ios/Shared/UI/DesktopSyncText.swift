import Foundation

/// The texts that name the desktop browser or explain its settings. They
/// follow the signed-in account; signed out they name no browser, because the
/// reader has not picked one yet.
enum DesktopSyncText {
    private static var browser: DesktopBrowser? { AccountStore.load()?.browser }

    static func disclaimer(for browser: DesktopBrowser?) -> String {
        switch browser {
        case .zen: String(localized: "affiliation.disclaimer \(AppBrand.name)")
        case .ardia: String(localized: "affiliation.disclaimer.ardia \(AppBrand.name)")
        case nil: String(localized: "affiliation.disclaimer.any \(AppBrand.name)")
        }
    }

    static var disclaimer: String { disclaimer(for: browser) }

    static var connecting: String {
        browser == .ardia ? String(localized: "spaces.connecting.ardia") : String(localized: "spaces.connecting")
    }

    static var normalTabsOff: String {
        browser == .ardia
            ? String(localized: "settings.save_kind.normal_disabled_caption.ardia")
            : String(localized: "settings.save_kind.normal_disabled_caption")
    }

    static var savedPinnedInstead: String {
        browser == .ardia
            ? String(localized: "share.saved.fallback_pinned.ardia")
            : String(localized: "share.saved.fallback_pinned")
    }

    static var historyFooter: String {
        browser == .ardia
            ? String(localized: "activity.history.footer.ardia")
            : String(localized: "activity.history.footer")
    }

    static var noSendTargets: String {
        browser == .ardia
            ? String(localized: "send_tab.empty_detail.ardia")
            : String(localized: "send_tab.empty_detail")
    }

    static var essentialsSource: String {
        guard let browser else { return String(localized: "essentials.source.desktop.signed_out") }
        return String(localized: "essentials.source.desktop \(browser.name)")
    }

    // MARK: Bookmarks

    static var bookmarksTitle: String {
        guard let browser else { return String(localized: "bookmarks.desktop_title.signed_out") }
        return String(localized: "bookmarks.desktop_title \(browser.name)")
    }

    static var bookmarksSubtitle: String {
        switch browser {
        case .zen: String(localized: "bookmarks.zen_subtitle")
        case .ardia: String(localized: "bookmarks.ardia_subtitle")
        case nil: String(localized: "bookmarks.desktop_subtitle.signed_out")
        }
    }

    static var barOnlyTitle: String {
        browser == .ardia
            ? String(localized: "bookmarks.ardia_bar_only_title")
            : String(localized: "bookmarks.zen_toolbar_only_title")
    }

    static var barOnlySubtitle: String {
        browser == .ardia
            ? String(localized: "bookmarks.ardia_bar_only_subtitle")
            : String(localized: "bookmarks.zen_toolbar_only_subtitle")
    }
}
