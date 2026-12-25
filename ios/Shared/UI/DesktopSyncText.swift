import Foundation

/// The texts that name the desktop browser or explain its settings. They
/// follow the signed-in account; signed out they name no browser, because the
/// reader has not picked one yet.
enum DesktopSyncText {
    private static var browser: DesktopBrowser? { AccountStore.load()?.browser }

    /// One text per browser: a new browser adds a parameter, and every text
    /// below then asks for its version. Signed out reads like Zen.
    private static func pick(zen: String, ardia: String) -> String {
        switch browser {
        case .zen, nil: zen
        case .ardia: ardia
        }
    }

    /// The line under the browser in the picker.
    static func howToConnect(_ browser: DesktopBrowser) -> String {
        switch browser {
        case .zen: String(localized: "desktop_sync.zen.subtitle")
        case .ardia: String(localized: "desktop_sync.ardia.subtitle")
        }
    }

    /// Stands in for the address of a sync without an account.
    static var connection: String {
        pick(zen: "", ardia: String(localized: "settings.account.ardia"))
    }

    static func disclaimer(for browser: DesktopBrowser?) -> String {
        switch browser {
        case .zen: String(localized: "affiliation.disclaimer \(AppBrand.name)")
        case .ardia: String(localized: "affiliation.disclaimer.ardia \(AppBrand.name)")
        case nil: String(localized: "affiliation.disclaimer.any \(AppBrand.name)")
        }
    }

    static var disclaimer: String { disclaimer(for: browser) }

    static var connecting: String {
        pick(zen: String(localized: "spaces.connecting"), ardia: String(localized: "spaces.connecting.ardia"))
    }

    static var nothingArrived: String {
        pick(zen: String(localized: "sync.zero.body"), ardia: String(localized: "sync.zero.body.ardia"))
    }

    static var normalTabsOff: String {
        pick(zen: String(localized: "settings.save_kind.normal_disabled_caption"), ardia: String(localized: "settings.save_kind.normal_disabled_caption.ardia"))
    }

    /// What a set of essentials belongs to.
    static var essentialsContainer: String {
        pick(zen: String(localized: "essentials.container"), ardia: String(localized: "essentials.container.ardia"))
    }

    static var savedPinnedInstead: String {
        pick(zen: String(localized: "share.saved.fallback_pinned"), ardia: String(localized: "share.saved.fallback_pinned.ardia"))
    }

    static var historyFooter: String {
        pick(zen: String(localized: "activity.history.footer"), ardia: String(localized: "activity.history.footer.ardia"))
    }

    static var noSendTargets: String {
        pick(zen: String(localized: "send_tab.empty_detail"), ardia: String(localized: "send_tab.empty_detail.ardia"))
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
        pick(zen: String(localized: "bookmarks.zen_toolbar_only_title"), ardia: String(localized: "bookmarks.ardia_bar_only_title"))
    }

    static var barOnlySubtitle: String {
        pick(zen: String(localized: "bookmarks.zen_toolbar_only_subtitle"), ardia: String(localized: "bookmarks.ardia_bar_only_subtitle"))
    }
}
