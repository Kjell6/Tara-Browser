import JavaScriptCore
import WebKit

struct UserScript: Identifiable, Codable, Equatable {
    let id: UUID
    var source: String
    var name: String
    var site: String
    var enabled: Bool

    init(id: UUID = UUID(), source: String = "", name: String = "", site: String = "", enabled: Bool = true) {
        self.id = id
        self.source = source
        self.name = name
        self.site = site
        self.enabled = enabled
    }

    struct Invalid: LocalizedError {
        let reason: String
        init(_ reason: String) { self.reason = reason }
        var errorDescription: String? { reason }
    }

    struct Scope {
        var title = ""
        var matches: [String] = []
        var exclusions: [String] = []
        var start = false
        var idle = true
    }

    static let maxBytes = 512 * 1024

    /// A header is authoritative. Never fall back to a broader scope when
    /// a restriction in an imported script cannot be understood.
    func scope() throws -> Scope {
        guard source.utf8.count <= Self.maxBytes, !source.utf8.contains(0) else {
            throw Invalid("Choose a UTF-8 JavaScript file up to 512 KB without null characters.")
        }
        let lines = source.split(whereSeparator: \.isNewline).map {
            $0.trimmingCharacters(in: .whitespaces.union(CharacterSet(charactersIn: "\u{FEFF}")))
        }
        guard !lines.isEmpty else { throw Invalid("Paste JavaScript or choose a file.") }
        var result = Scope()
        if let begin = lines.firstIndex(where: { $0.contains("==UserScript==") }) {
            guard lines[begin].hasPrefix("//"),
                  let end = lines.firstIndex(where: { $0.hasPrefix("//") && $0.contains("==/UserScript==") }),
                  end > begin, lines[(end + 1)...].contains(where: { !$0.isEmpty }),
                  lines.filter({ $0.contains("==UserScript==") }).count == 1 else {
                throw Invalid("Check the userscript header and add the JavaScript below it.")
            }
            for line in lines[(begin + 1)..<end] {
                guard line.hasPrefix("//") else { throw Invalid("Invalid userscript header.") }
                let parts = line.dropFirst(2).split(maxSplits: 1, whereSeparator: \.isWhitespace)
                guard let key = parts.first, key.hasPrefix("@") else { continue }
                let value = parts.count == 2 ? String(parts[1]) : ""
                switch key {
                case "@name": result.title = value
                case "@match", "@include": result.matches.append(value)
                case "@exclude", "@exclude-match": result.exclusions.append(value)
                case "@run-at":
                    guard ["document-start", "document-end", "document-idle"].contains(value) else {
                        throw Invalid("Unsupported injection time: \(value).")
                    }
                    result.start = value == "document-start"
                    result.idle = value == "document-idle"
                case "@grant" where value == "none": break
                case "@grant", "@require", "@resource", "@connect", "@sandbox", "@inject-into", "@unwrap", "@run-in":
                    throw Invalid("This script requires \(key) \(value). Tara supports standalone scripts without special grants.")
                default: break
                }
            }
        }
        if result.matches.isEmpty {
            let domain = site.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            guard !domain.isEmpty, !domain.contains("*"), !domain.contains("/") else {
                throw Invalid("Enter one website domain or specify @match in the script.")
            }
            result.matches = ["*://\(domain)/*"]
        }
        guard result.matches.count + result.exclusions.count <= 128 else { throw Invalid("Too many website rules.") }
        for pattern in result.matches + result.exclusions {
            guard pattern.utf8.count <= 1024,
                  pattern.wholeMatch(of: #/(?:https?|\*)://(?:\*|(?:\*\.)?[a-zA-Z0-9_-]+(?:\.[a-zA-Z0-9_-]+)*)/[^\s#]*/#) != nil else {
                throw Invalid("Unsupported website rule: \(pattern). Use a pattern like https://*.example.com/*.")
            }
        }
        // Preserve the author's order while giving SwiftUI unique row IDs.
        var seen = Set<String>()
        result.matches = result.matches.filter { seen.insert($0).inserted }
        seen.removeAll()
        result.exclusions = result.exclusions.filter { seen.insert($0).inserted }
        if !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { result.title = name }
        if result.title.isEmpty { result.title = result.matches[0] }
        return result
    }

    /// Parse without executing imported code in the app process.
    func validate() throws {
        _ = try scope()
        let context = JSGlobalContextCreate(nil)
        let script = JSStringCreateWithUTF8CString(source)
        defer { JSStringRelease(script); JSGlobalContextRelease(context) }
        guard JSCheckScriptSyntax(context, script, nil, 1, nil) else {
            throw Invalid("JavaScript syntax error. Check the code before saving.")
        }
    }

    @MainActor
    func injection() throws -> WKUserScript {
        let rules = try scope()
        let data = try JSONEncoder().encode([rules.matches, rules.exclusions])
        // Match the final document URL, including after server redirects.
        // Match '*' literally as a glob, without evaluating user regexes.
        let code = """
        ((script) => {
          const [allow, deny] = \(String(decoding: data, as: UTF8.self));
          const matches = pattern => {
            const [scheme, rest] = pattern.split(/:\\/\\/(.*)/s);
            if (scheme !== '*' && scheme + ':' !== location.protocol) return false;
            const slash = rest.indexOf('/');
            const host = rest.slice(0, slash).toLowerCase(), actual = location.hostname;
            if (host !== '*' && host !== actual && !(host.startsWith('*.') &&
                (actual === host.slice(2) || actual.endsWith(host.slice(1))))) return false;
            const path = location.pathname + location.search;
            const parts = rest.slice(slash).split('*');
            if (parts.length === 1) return path === parts[0];
            const first = parts.shift(), last = parts.pop();
            if (!path.startsWith(first) || !path.endsWith(last)) return false;
            let index = first.length;
            for (const piece of parts) {
              index = path.indexOf(piece, index);
              if (index < 0) return false;
              index += piece.length;
            }
            return index <= path.length - last.length;
          };
          const permitted = () => ['http:', 'https:'].includes(location.protocol) &&
            allow.some(matches) && !deny.some(matches);
          if (!permitted()) return;
          const run = () => { if (permitted()) script(); };
          \(rules.idle ? "if (document.readyState === 'complete') run(); else window.addEventListener('load', run, {once:true});" : "run();")
        })(() => {
          \(source)
        });
        """
        return WKUserScript(source: code, injectionTime: rules.start ? .atDocumentStart : .atDocumentEnd,
                            forMainFrameOnly: true, in: .world(name: "tara.user.\(id.uuidString)"))
    }
}

@MainActor
@Observable
final class UserScriptStore {
    static let shared = UserScriptStore(file: URL.applicationSupportDirectory.appendingPathComponent("UserScripts.json"))
    private let file: URL
    private(set) var scripts: [UserScript] = []
    private(set) var unreadable = false
    @ObservationIgnored private var injections: [WKUserScript] = []
    @ObservationIgnored private let models = NSHashTable<MiniBrowserModel>.weakObjects()

    init(file: URL) {
        self.file = file
        guard FileManager.default.fileExists(atPath: file.path) else { return }
        do {
            scripts = try JSONDecoder().decode([UserScript].self, from: Data(contentsOf: file))
            for script in scripts { try script.validate() }
            injections = try scripts.filter(\.enabled).map { try $0.injection() }
        } catch { unreadable = true }
    }

    func save(_ script: UserScript) throws {
        try script.validate()
        var next = scripts
        if let index = next.firstIndex(where: { $0.id == script.id }) { next[index] = script }
        else { next.append(script) }
        try replace(next)
    }

    func remove(_ id: UUID) throws { try replace(scripts.filter { $0.id != id }) }

    private func replace(_ next: [UserScript]) throws {
        guard !unreadable else { throw UserScript.Invalid("Could not read the saved scripts. Changes were not saved.") }
        let active = try next.filter(\.enabled).map { try $0.injection() }
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try JSONEncoder().encode(next).write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        scripts = next
        injections = active
        for model in models.allObjects { model.userScriptsDidChange() }
    }

    func apply(to controller: WKUserContentController, for model: MiniBrowserModel) {
        guard !model.isPrivate else { return }
        models.add(model)
        for script in injections { controller.addUserScript(script) }
    }
}
