import XCTest

@testable import ZenCompanion

@MainActor
final class TabGroupTests: XCTestCase {
    private let a = URL(string: "https://a.example/")!
    private let b = URL(string: "https://b.example/")!
    private let c = URL(string: "https://c.example/")!
    private let d = URL(string: "https://d.example/")!

    private func tempDirectory() -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return url
    }

    private func store(directory: URL? = nil) -> OpenPagesStore {
        let preferences = FakePreferences()
        return OpenPagesStore(
            directory: directory ?? tempDirectory(),
            preferences: preferences,
            closedPages: ClosedPagesStore(fileURL: tempDirectory().appendingPathComponent("closed.json"), saveDelay: .zero),
            makeModel: { MiniBrowserModel(initialURL: $0, preferences: preferences) }
        )
    }

    private func tab(_ page: OpenPage, in pages: OpenPagesStore) throws -> OpenTab {
        try XCTUnwrap(pages.tab(containing: page.id))
    }

    func testAGroupIsOneCardWhereItsNewestTabStands() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)

        let group = pages.makeGroup(with: try tab(first, in: pages))
        XCTAssertEqual(group.name, "New Group")
        XCTAssertEqual(pages.cards().map(\.id), [group.id, second.id, third.id], "Making a group moves nothing")

        pages.add(try tab(third, in: pages), toGroup: group.id)
        XCTAssertEqual(pages.cards().map(\.id), [second.id, group.id])
        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [first.id, third.id])
        XCTAssertEqual(pages.cards().last?.face.id, third.id)
        XCTAssertEqual(pages.deckTabs.map(\.id), [first.id, second.id, third.id], "The bar still swipes through every tab")
    }

    func testEveryNewGroupHasTheSameName() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        pages.makeGroup(with: try tab(first, in: pages))
        pages.makeGroup(with: try tab(second, in: pages))
        XCTAssertEqual(pages.groups.map(\.name), ["New Group", "New Group"])
    }

    func testAGroupGoesWithItsLastTab() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)

        pages.close(first.id)
        XCTAssertNotNil(pages.tabGroup(group.id))
        pages.removeFromGroup(try tab(second, in: pages))
        XCTAssertTrue(pages.groups.isEmpty)
        XCTAssertEqual(pages.cards().map(\.id), [second.id])
    }

    func testClosingAGroupClosesItsTabsAndUngroupingKeepsThem() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        let group = pages.makeGroup(with: try tab(second, in: pages))
        pages.add(try tab(third, in: pages), toGroup: group.id)

        pages.ungroup(group.id)
        XCTAssertEqual(pages.cards().map(\.id), [first.id, second.id, third.id])

        let again = pages.makeGroup(with: try tab(second, in: pages))
        pages.add(try tab(third, in: pages), toGroup: again.id)
        XCTAssertTrue(pages.closeTab(again.id))
        XCTAssertEqual(pages.pages.map(\.id), [first.id])
        XCTAssertEqual(pages.activeID, first.id)
        XCTAssertTrue(pages.groups.isEmpty)
    }

    func testNewTabsAndLinksStayInTheGroup() throws {
        let pages = store()
        let first = pages.open(url: a)
        let group = pages.makeGroup(with: try tab(first, in: pages))

        pages.openInNewPage(b, from: first.model)
        XCTAssertEqual(pages.active?.groupID, group.id, "A link's new tab")
        XCTAssertEqual(pages.open(url: nil, groupID: group.id).groupID, group.id, "The plus inside the group")
        XCTAssertNil(pages.open(url: c).groupID, "A tab opened elsewhere")
        XCTAssertNil(pages.open(url: d, groupID: "gone").groupID)
    }

    func testASplitIsInOneGroup() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))

        let split = try XCTUnwrap(pages.makeSplit(firstID: first.id, secondID: second.id))
        XCTAssertEqual(second.groupID, group.id)
        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [split.id])
        let card = try XCTUnwrap(pages.cards().first)
        XCTAssertFalse(card.isSplit, "Two pages alone do not make a card a split")
        XCTAssertTrue(card.face.isSplit)
    }

    func testRenamingIgnoresBlanks() throws {
        let pages = store()
        let group = pages.makeGroup(with: try tab(pages.open(url: a), in: pages))
        pages.renameGroup(group.id, to: "  Japan ")
        XCTAssertEqual(pages.tabGroup(group.id)?.name, "Japan")
        pages.renameGroup(group.id, to: "   ")
        XCTAssertEqual(pages.tabGroup(group.id)?.name, "Japan")
    }

    func testGroupsComeBackAfterARestart() throws {
        let directory = tempDirectory()
        let pages = store(directory: directory)
        let first = pages.open(url: a)
        let second = pages.open(url: b, openedFromSpace: true)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)
        pages.renameGroup(group.id, to: "Japan")

        let restored = store(directory: directory)
        XCTAssertEqual(restored.groups, [OpenTabGroup(id: group.id, name: "Japan")])
        XCTAssertEqual(restored.cards().map(\.id), [group.id])
        XCTAssertEqual(restored.cards(in: group.id).map(\.id), [first.id, second.id])
    }

    func testCloseAllLeavesAKeptTabItsGroup() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)
        pages.setStaysOpen(true, tab: try tab(first, in: pages))

        pages.closeAll()
        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [first.id])
        pages.setStaysOpen(false, tab: try tab(first, in: pages))
        pages.closeAll()
        XCTAssertTrue(pages.groups.isEmpty)
    }
}
