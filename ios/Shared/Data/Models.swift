import SwiftUI

/// The desktop browser this app syncs with. There is one account at a time,
/// so there is one of these at a time.
enum DesktopBrowser: String, Codable, CaseIterable, Identifiable, Sendable {
    case zen
    case ardia

    var id: String { rawValue }

    /// The browser's own name, the same in every language.
    var name: String {
        switch self {
        case .zen: "Zen"
        case .ardia: "Ardia"
        }
    }

    /// The browser's own logo in the asset catalog, unaltered. Only to say
    /// which browser is meant, next to its name; never in ads or store images.
    var logoAsset: String {
        switch self {
        case .zen: "browser-zen"
        case .ardia: "browser-ardia"
        }
    }

    /// Marks what comes from this browser among the app's own icons, such as
    /// its bookmarks: a plain symbol that recalls the logo. It follows the
    /// font's size and weight, whether the system's or our own.
    var symbol: Image {
        switch self {
        case .zen: Image(systemName: "circle.circle")
        case .ardia: Image("ardia.hills")
        }
    }

    /// The one offered by name wherever sync can be set up: nearly every reader
    /// has it. The rest are one tap further, in `others`.
    static let suggested = DesktopBrowser.zen
    static var others: [DesktopBrowser] { allCases.filter { $0 != suggested } }

    // What sets the browsers apart in the app's own screens. Every switch
    // names every browser, so adding one asks for each answer.

    /// Connected through a Mozilla account: an address to show, a session to
    /// sign out of. Without one there is only a sync to disconnect.
    var usesMozillaAccount: Bool {
        switch self {
        case .zen: true
        case .ardia: false
        }
    }

    /// Keeps its sidebar out of the sync until a switch on the computer is on.
    var needsSidebarSwitch: Bool {
        switch self {
        case .zen: true
        case .ardia: false
        }
    }

    /// Has a list of devices a page can be sent to, and that send pages here.
    /// Without one, "Send to Device" is nowhere in the app.
    var sendsTabs: Bool {
        switch self {
        case .zen: true
        case .ardia: true
        }
    }

    /// Whether a tab group can be saved as a normal one. Zen's folders are
    /// always pinned.
    var savesNormalGroups: Bool {
        switch self {
        case .zen: false
        case .ardia: true
        }
    }

    /// Whether a normal (unpinned) tab can get a name of its own.
    var renamesNormalTabs: Bool {
        switch self {
        case .zen: true
        case .ardia: false
        }
    }
}

struct AccountSnapshot: Codable {
    /// Zen: the Mozilla account's address. Empty for a sync without one.
    var email: String
    var uid: String
    var sessionTokenHex: String
    var kBHex: String
    /// Bundled sample data for App Review. Never sent to Mozilla.
    var isDemo: Bool
    var browser: DesktopBrowser
    /// Ardia: the 32 bytes behind the 24 words. Nil for Zen.
    var ardiaEntropyHex: String?

    init(
        email: String,
        uid: String,
        sessionTokenHex: String,
        kBHex: String,
        isDemo: Bool = false,
        browser: DesktopBrowser = .zen,
        ardiaEntropyHex: String? = nil
    ) {
        self.email = email
        self.uid = uid
        self.sessionTokenHex = sessionTokenHex
        self.kBHex = kBHex
        self.isDemo = isDemo
        self.browser = browser
        self.ardiaEntropyHex = ardiaEntropyHex
    }

    private enum CodingKeys: String, CodingKey {
        case email, uid, sessionTokenHex, kBHex, isDemo, browser, ardiaEntropyHex
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        email = try c.decode(String.self, forKey: .email)
        uid = try c.decode(String.self, forKey: .uid)
        sessionTokenHex = try c.decode(String.self, forKey: .sessionTokenHex)
        kBHex = try c.decode(String.self, forKey: .kBHex)
        isDemo = try c.decodeIfPresent(Bool.self, forKey: .isDemo) ?? false
        // Accounts stored before there was a choice are Zen's.
        browser = try c.decodeIfPresent(DesktopBrowser.self, forKey: .browser) ?? .zen
        ardiaEntropyHex = try c.decodeIfPresent(String.self, forKey: .ardiaEntropyHex)
    }
}

struct TokenServerCreds: Codable {
    var uid: String
    var apiEndpoint: String
    var hawkID: String
    var hawkKey: Data
    var expiresAt: Date
}

// `SearchEngine` lives in `Shared/Data/SearchEngine.swift`.
