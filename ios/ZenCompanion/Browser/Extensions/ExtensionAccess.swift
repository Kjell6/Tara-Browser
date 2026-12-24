import WebKit

/// One line of what an extension may do, in the reader's words.
struct ExtensionAccess: Hashable {
    let text: String
    let symbol: String

    /// Only what the reader would want to know. An extension that asks for
    /// storage or a timer gets no line for it.
    static func describe(permissions: Set<String>, hosts: Set<String>, allSites: Bool) -> [ExtensionAccess] {
        var lines: [ExtensionAccess] = []
        let names = Set(hosts.filter { $0 != "*" }.map { $0.hasPrefix("*.") ? String($0.dropFirst(2)) : $0 }).sorted()
        if allSites || hosts.contains("*") {
            lines.append(.init(text: "Read and change your data on all websites", symbol: "globe"))
        } else if names.count > 3 {
            let shown = names.prefix(3).joined(separator: ", ")
            lines.append(.init(
                text: "Read and change your data on \(shown) and \(names.count - 3) more", symbol: "globe"
            ))
        } else if !names.isEmpty {
            lines.append(.init(
                text: "Read and change your data on \(names.formatted(.list(type: .and).locale(.init(identifier: "en"))))",
                symbol: "globe"
            ))
        }
        if !permissions.isDisjoint(with: ["tabs", "webNavigation", "webRequest"]) {
            lines.append(.init(text: "See your open tabs and the pages you visit", symbol: "square.on.square"))
        }
        if permissions.contains("cookies") {
            lines.append(.init(text: "Read and change cookies on those websites", symbol: "person.badge.key"))
        }
        if permissions.contains("clipboardWrite") {
            lines.append(.init(text: "Copy to your clipboard", symbol: "doc.on.clipboard"))
        }
        if !permissions.isDisjoint(with: [
            "declarativeNetRequest", "declarativeNetRequestWithHostAccess", "declarativeNetRequestFeedback",
        ]) {
            lines.append(.init(text: "Block content on the pages you visit", symbol: "shield"))
        }
        if lines.isEmpty {
            lines.append(.init(text: "No access to your pages until you use it", symbol: "checkmark.shield"))
        }
        return lines
    }

    @available(iOS 18.4, *)
    @MainActor
    static func summary(of webExtension: WKWebExtension) -> [ExtensionAccess] {
        let patterns = webExtension.allRequestedMatchPatterns
        return describe(
            permissions: Set(webExtension.requestedPermissions.map(\.rawValue)),
            hosts: Set(patterns.compactMap(\.host)),
            allSites: patterns.contains { $0.matchesAllHosts }
        )
    }
}
