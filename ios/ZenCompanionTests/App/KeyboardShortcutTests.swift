import UIKit
import XCTest
@testable import ZenCompanion

@MainActor
final class KeyboardShortcutTests: XCTestCase {
    func testNoTwoShortcutsShareTheirKeys() {
        var seen: [String: KeyboardShortcut] = [:]
        for shortcut in KeyboardShortcut.allCases {
            XCTAssertFalse(shortcut.keys.isEmpty)
            for keys in shortcut.keys {
                let name = "\(keys.modifiers.rawValue)-\(keys.input)"
                XCTAssertNil(seen[name], "\(shortcut) and \(String(describing: seen[name]))")
                seen[name] = shortcut
            }
        }
    }

    func testArrowsMoveThroughTheGridAndStopAtItsEdges() {
        func next(_ key: TabSwitcherKey, _ index: Int, count: Int = 5) -> Int {
            key.next(from: index, count: count, columns: 2)
        }
        XCTAssertEqual(next(.right, 0), 1)
        XCTAssertEqual(next(.right, 1), 2)
        XCTAssertEqual(next(.left, 0), 0)
        XCTAssertEqual(next(.right, 4), 4)
        XCTAssertEqual(next(.down, 1), 3)
        XCTAssertEqual(next(.up, 3), 1)
        XCTAssertEqual(next(.up, 1), 1)
        XCTAssertEqual(next(.down, 3), 4, "The last row is short: down leads to its only card")
        XCTAssertEqual(next(.down, 4), 4)
        XCTAssertEqual(next(.down, 2, count: 4), 2)
    }

    func testUpAndDownDoNothingInTheDeck() {
        XCTAssertEqual(TabSwitcherKey.up.next(from: 2, count: 5, columns: nil), 2)
        XCTAssertEqual(TabSwitcherKey.down.next(from: 2, count: 5, columns: nil), 2)
        XCTAssertEqual(TabSwitcherKey.left.next(from: 2, count: 5, columns: nil), 1)
    }

    func testSwitchingGoesOnAtTheOtherEnd() {
        func wrapped(_ order: [String], around current: String, toLeft: Bool, level: [String]? = nil) -> [String] {
            OpenPagesStore.wrapped(order, level: level ?? order, around: current, toLeft: toLeft)
        }
        XCTAssertEqual(wrapped(["a", "b", "c"], around: "b", toLeft: true), ["a", "b", "c"])
        XCTAssertEqual(wrapped(["a", "b", "c"], around: "a", toLeft: true), ["c", "a", "b"])
        XCTAssertEqual(wrapped(["a", "b", "c"], around: "c", toLeft: false), ["b", "c", "a"])
        XCTAssertEqual(wrapped(["a"], around: "a", toLeft: true), ["a"])
        // Only the tabs of the same group take part; the others keep their places.
        XCTAssertEqual(
            wrapped(["x", "a", "y", "b"], around: "a", toLeft: true, level: ["a", "b"]), ["x", "b", "a", "y"]
        )
    }
}
