import UIKit
import XCTest

/// A text key without an entry in `Localizable.xcstrings` still compiles, and
/// the app then shows the key itself ("browser.error.search_for tara", issue
/// #277). This reads the sources and looks every key up in the catalog.
final class LocalizedTextTests: XCTestCase {
    /// Literals that look like a text key but name something else.
    private static let notTexts: Set<String> = [
        "ardia.hills",      // demo tab icon
        "bookmarks.json",   // file name
        "folder.bookmark",  // Ardia item type
        "group.de.kjell.zencompanion", // shared app group identifier
        "group.de.kjell.zencompanion.test", // the same for Tara Test
    ]

    private struct Key: Hashable {
        let name: String
        let takesArguments: Bool
    }

    func testEveryTextKeyHasAText() throws {
        let ios = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let catalogFile = ios.appendingPathComponent("Shared/Localizable.xcstrings")
        guard FileManager.default.fileExists(atPath: catalogFile.path) else {
            throw XCTSkip("The sources are only readable on the machine that built the tests")
        }

        let catalog = try catalogKeys(in: catalogFile)
        let namespaces = Set(catalog.map { namespace(of: $0.name) })
        // A dotted literal, up to its end or its first argument. The first
        // group is set where the literal can only be a text.
        let literal = try NSRegularExpression(
            pattern: #"(localized: |Text\()?"([a-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)("| \\\()"#
        )

        var found: Set<Key> = []
        var missing: [String] = []
        for folder in ["Shared", "ShareExtension", "TaraWidgets", "ZenCompanion"] {
            for file in try swiftFiles(in: ios.appendingPathComponent(folder)) {
                let lines = try String(contentsOf: file, encoding: .utf8).components(separatedBy: "\n")
                for (index, line) in lines.enumerated()
                where !line.trimmingCharacters(in: .whitespaces).hasPrefix("//") {
                    let text = line as NSString
                    for match in literal.matches(in: line, range: NSRange(location: 0, length: text.length)) {
                        let key = Key(
                            name: text.substring(with: match.range(at: 2)),
                            takesArguments: text.substring(with: match.range(at: 3)) != "\""
                        )
                        if catalog.contains(key) {
                            found.insert(key)
                            continue
                        }
                        let isText = match.range(at: 1).location != NSNotFound
                        guard isText || namespaces.contains(namespace(of: key.name)),
                              !Self.notTexts.contains(key.name),
                              UIImage(systemName: key.name) == nil
                        else { continue }
                        missing.append("\(file.lastPathComponent):\(index + 1) \(key.name)")
                    }
                }
            }
        }

        XCTAssertEqual(missing, [], "Add these keys to Localizable.xcstrings")
        // The search has to find the keys at all, with and without arguments.
        XCTAssertTrue(found.contains(Key(name: "browser.search_for", takesArguments: true)))
        XCTAssertTrue(found.contains(Key(name: "common.cancel", takesArguments: false)))
        XCTAssertTrue(found.contains(Key(name: "signin.unverifiedHint", takesArguments: false)))
    }

    /// The dotted keys that have an English text.
    private func catalogKeys(in file: URL) throws -> Set<Key> {
        let json = try JSONSerialization.jsonObject(with: Data(contentsOf: file)) as? [String: Any]
        let strings = try XCTUnwrap(json?["strings"] as? [String: [String: Any]])
        return Set(strings.compactMap { key, entry in
            let parts = key.split(separator: " ", maxSplits: 1)
            guard let name = parts.first, name.contains("."),
                  (entry["localizations"] as? [String: Any])?["en"] != nil
            else { return nil }
            return Key(name: String(name), takesArguments: parts.count > 1)
        })
    }

    private func namespace(of key: String) -> String {
        String(key.prefix { $0 != "." })
    }

    private func swiftFiles(in folder: URL) throws -> [URL] {
        let files = try XCTUnwrap(FileManager.default.enumerator(at: folder, includingPropertiesForKeys: nil))
        return files.compactMap { $0 as? URL }.filter { $0.pathExtension == "swift" }
    }
}
