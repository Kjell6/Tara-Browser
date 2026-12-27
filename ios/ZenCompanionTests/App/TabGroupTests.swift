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

    private func closedStore() -> ClosedPagesStore {
        ClosedPagesStore(fileURL: tempDirectory().appendingPathComponent("closed.json"), saveDelay: .zero)
    }

    private func store(
        directory: URL? = nil, closed: ClosedPagesStore? = nil,
        preferences: FakePreferences = FakePreferences(), now: @escaping () -> Date = Date.init
    ) -> OpenPagesStore {
        OpenPagesStore(
            directory: directory ?? tempDirectory(),
            preferences: preferences,
            now: now,
            closedPages: closed ?? closedStore(),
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
    }

    func testSeveralTabsJoinAtOnceAndOnlyUngroupedOnesAreOffered() throws {
        let pages = store()
        let opened = [a, b, c, d].map { pages.open(url: $0) }
        let group = pages.makeGroup(with: try tab(opened[0], in: pages))
        let other = pages.makeGroup(with: try tab(opened[1], in: pages))
        XCTAssertEqual(pages.ungroupedTabs.map(\.id), [opened[2].id, opened[3].id])

        pages.add(pages.ungroupedTabs, toGroup: group.id)

        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [opened[0].id, opened[2].id, opened[3].id])
        XCTAssertEqual(pages.cards(in: other.id).map(\.id), [opened[1].id])
        XCTAssertTrue(pages.ungroupedTabs.isEmpty)
        XCTAssertTrue(opened[2].isKept)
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
        XCTAssertEqual(card.cardTitle, group.name)
        XCTAssertEqual(card.spokenTitle, "\(group.name) · 1", "Only VoiceOver hears the count")
    }

    func testAGroupIsSavedWithItsSplitButWithoutTabsThatHaveNoAddress() throws {
        let pages = store()
        let first = pages.open(url: a)
        let left = pages.open(url: b)
        let right = pages.open(url: c)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        _ = try XCTUnwrap(pages.makeSplit(firstID: left.id, secondID: right.id))
        pages.add(try tab(left, in: pages), toGroup: group.id)
        _ = pages.open(url: URL(string: "about:blank")!, groupID: group.id)

        let save = try XCTUnwrap(ZenCompanion.TabsToSave(group: group, members: pages.cards(in: group.id)))
        XCTAssertEqual(save.folder?.name, group.name)
        XCTAssertEqual(save.entries.map { $0.tabs.map(\.url) }, [[a], [b, c]])
        XCTAssertEqual(save.entries.map(\.isSplit), [false, true])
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

    // MARK: - The address bar's swipe

    func testTheSwipeStaysInTheGroupAndOutsideSkipsIt() throws {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        let fourth = pages.open(url: d)
        let group = pages.makeGroup(with: try tab(second, in: pages))
        pages.add(try tab(fourth, in: pages), toGroup: group.id)

        XCTAssertEqual(pages.neighbours.previous?.id, second.id)
        XCTAssertNil(pages.neighbours.next)
        pages.activate(third.id)
        XCTAssertEqual(pages.neighbours.previous?.id, first.id)
        XCTAssertNil(pages.neighbours.next)
    }

    func testTheSwipeForwardsReachesTheGroupsNextTab() throws {
        for order in [TabSortOrder.lastUsed, .created] {
            let preferences = FakePreferences()
            preferences.setString(order.rawValue, PreferenceKeys.tabSortOrder, scope: .standard)
            let pages = store(preferences: preferences)
            let first = pages.open(url: a)
            _ = pages.open(url: b)
            let third = pages.open(url: c)
            let fourth = pages.open(url: d)
            let group = pages.makeGroup(with: try tab(first, in: pages))
            pages.add(try tab(third, in: pages), toGroup: group.id)
            pages.add(try tab(fourth, in: pages), toGroup: group.id)

            // Chosen in the deck: the order holds until the reader settles.
            pages.beginSwitching()
            pages.activate(first.id)
            XCTAssertEqual(pages.neighbours.next?.id, third.id)
            // Then it is the tab used last, as outside a group: a new one comes next.
            pages.releaseSwitchingOrder()
            XCTAssertEqual(pages.neighbours.next?.id, order == .created ? third.id : nil)
        }
    }

    func testSwipingBackReachesAnOpenerOutsideTheGroup() throws {
        let pages = store()
        let opener = pages.open(url: a)
        pages.openInNewPage(b, from: opener.model)
        let opened = try XCTUnwrap(pages.active)
        pages.makeGroup(with: try tab(opened, in: pages))
        XCTAssertNil(pages.neighbours.previous)

        pages.beginReturning(from: opened.id, to: opener.id)
        XCTAssertEqual(pages.neighbours.previous?.id, opener.id)
        pages.cancelReturning()
        XCTAssertNil(pages.neighbours.previous)
    }

    // MARK: - The archive

    func testAClosedGroupStaysTogetherAndComesBackWhole() throws {
        let closed = closedStore()
        let pages = store(closed: closed)
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        let group = pages.makeGroup(with: try tab(second, in: pages))
        pages.add(try tab(third, in: pages), toGroup: group.id)
        pages.renameGroup(group.id, to: "Japan")

        pages.closeTab(group.id)
        let entry = try XCTUnwrap(ClosedEntry.rows(of: closed.entries).first)
        XCTAssertEqual(closed.entries.count, 2)
        XCTAssertEqual(entry.group?.name, "Japan")
        XCTAssertEqual(entry.pages.map(\.url), [c, b].map(\.absoluteString))

        let shown = pages.openGroup(name: "Japan", pages: entry.pages.reversed().map(\.address))
        let card = try XCTUnwrap(pages.cards().last)
        XCTAssertEqual(pages.cards().first?.id, first.id)
        XCTAssertEqual(card.group?.name, "Japan")
        XCTAssertEqual(card.members.map(\.primary.url), [b, c])
        XCTAssertEqual(pages.activeID, shown?.id)
        XCTAssertEqual(card.pages.map(\.isKept), [true, true])
    }

    func testASplitStaysOneOnEveryWayThroughAGroup() throws {
        let closed = closedStore()
        let pages = store(closed: closed)
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        let split = try XCTUnwrap(pages.makeSplit(firstID: first.id, secondID: second.id))
        pages.setSplitRatio(0.3, for: split.id)
        func isWhole() -> Bool { pages.split(containing: first.id)?.id == split.id }

        let own = pages.makeGroup(with: try tab(first, in: pages))
        XCTAssertEqual(second.groupID, own.id)
        pages.removeFromGroup(try tab(second, in: pages))
        XCTAssertNil(first.groupID)
        XCTAssertTrue(isWhole())
        let group = pages.makeGroup(with: try tab(third, in: pages))
        pages.add(pages.ungroupedTabs, toGroup: group.id)
        XCTAssertEqual([first.groupID, second.groupID], [group.id, group.id])
        pages.ungroup(group.id)
        XCTAssertTrue(isWhole())

        let again = pages.makeGroup(with: try tab(third, in: pages))
        pages.add(try tab(first, in: pages), toGroup: again.id)
        pages.closeTab(again.id)
        let entry = try XCTUnwrap(ClosedEntry.rows(of: closed.entries).first)
        XCTAssertEqual(entry.pages.count, 3)
        pages.openGroup(name: "Japan", pages: entry.pages.reversed().map(\.address))
        let members = try XCTUnwrap(pages.cards().last).members
        XCTAssertEqual(members.count, 2)
        let back = try XCTUnwrap(members.first(where: \.isSplit))
        XCTAssertEqual(back.pages.map(\.url), [a, b])
        XCTAssertEqual(try XCTUnwrap(back.split).ratio, 0.3, accuracy: 0.001)

        // One half was opened from the archive alone: the other is a tab.
        pages.openGroup(name: "Half", pages: entry.pages.reversed().map(\.address).filter { $0.url != a })
        XCTAssertFalse(try XCTUnwrap(pages.cards().last).members.contains(where: \.isSplit))
    }

    func testAClosedGroupKeepsItsFrontCard() throws {
        let closed = closedStore()
        let time = Date()
        let pages = store(closed: closed) { time }
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)
        // Leaving one and showing the other happen in the same moment.
        pages.activate(first.id)

        pages.closeTab(group.id)
        XCTAssertEqual(closed.entries.map(\.url), [a, b].map(\.absoluteString))
    }

    func testATabWithAGroupedAddressDoesNotTakeItsPlaceInTheArchive() {
        let closed = closedStore()
        closed.record(group: "Japan", pages: [ClosedAddress(url: a), ClosedAddress(url: b)], reason: .manual)
        closed.record(url: b, reason: .manual)
        XCTAssertEqual(ClosedEntry.rows(of: closed.entries).map(\.pages.count), [1, 2])
    }

    func testATabClosedOutOfAGroupIsArchivedOnItsOwn() throws {
        let closed = closedStore()
        let pages = store(closed: closed)
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)

        pages.close(first.id)
        XCTAssertNil(closed.entries.first?.group)
        pages.close(second.id)
        XCTAssertNil(closed.entries.first?.group, "One tab alone is no group to bring back")
    }

    func testCloseAllKeepsGroupsTogether() throws {
        let closed = closedStore()
        let pages = store(closed: closed)
        let first = pages.open(url: a)
        pages.open(url: b)
        let third = pages.open(url: c)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(third, in: pages), toGroup: group.id)

        pages.closeAll()
        XCTAssertEqual(ClosedEntry.rows(of: closed.entries).map(\.pages.count).sorted(), [1, 2])
    }

    func testAnUnusedGroupIsArchivedOnlyAsAWhole() throws {
        let closed = closedStore()
        let preferences = FakePreferences()
        preferences.setString(KeptPageLifetime.day.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
        var time = Date(timeIntervalSince1970: 1_000_000)
        let pages = store(closed: closed, preferences: preferences) { time }
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)
        time += 20 * 60 * 60
        pages.activate(second.id)
        pages.open(url: c)

        time += 10 * 60 * 60
        pages.closeExpired()
        XCTAssertEqual(pages.cards(in: group.id).count, 2, "One of its tabs is still in use")
        time += 20 * 60 * 60
        pages.closeExpired()
        XCTAssertNil(pages.tabGroup(group.id))
        XCTAssertEqual(closed.entries.map(\.reason), [.automatic, .automatic])
        XCTAssertEqual(ClosedEntry.rows(of: closed.entries).count, 1)
    }

    func testOnlyATestBuildCanShowTheOtherLooks() {
        let stack = TabGroupLook.stack.rawValue
        XCTAssertNil(OpenPagesOverview.testLabel(from: ""), "What an archive carries")
        XCTAssertNil(OpenPagesOverview.testLabel(from: nil))
        XCTAssertEqual(TabGroupLook.shown(testLabel: nil, chosen: stack), .hand, "Chosen in a test build before")
        XCTAssertEqual(TabGroupLook.shown(testLabel: nil, chosen: nil), .hand)
        XCTAssertEqual(TabGroupLook.shown(testLabel: "Tab Groups", chosen: nil), .stack)
        XCTAssertEqual(TabGroupLook.shown(testLabel: "Tab Groups", chosen: "unfold"), .unfold)
        XCTAssertEqual(TabGroupLook.stack.next.next.next, .stack)
        XCTAssertEqual(TabGroupLook.unfold.spread(at: 0), 1)
        XCTAssertEqual(TabGroupLook.unfold.spread(at: -2), 0.25)
    }

    func testTheArchivesLimitNeverCutsAGroup() {
        let group = ClosedTabGroup(id: UUID(), name: "Japan")
        let now = Date()
        let pages = (0..<ClosedPagesStore.maxEntries + 5).map { index in
            ClosedPage(
                id: UUID(), url: "https://a.example/\(index)", closedAt: now.addingTimeInterval(-Double(index)),
                reason: .manual, group: (98...102).contains(index) ? group : nil
            )
        }
        let kept = ClosedPagesStore.pruned(pages, now: now)
        XCTAssertEqual(kept.count, 103)
        XCTAssertEqual(kept.filter { $0.group == group }.count, 5)
    }

    func testGroupsInTheArchiveSurviveARestart() {
        let file = tempDirectory().appendingPathComponent("closed.json")
        let closed = ClosedPagesStore(fileURL: file, saveDelay: .seconds(60))
        closed.record(group: "Japan", pages: [
            ClosedAddress(url: a, title: "A", split: ClosedSplit(id: "s", ratio: 0.3)), ClosedAddress(url: b),
        ], reason: .manual)
        closed.saveNow()
        let restored = ClosedPagesStore(fileURL: file)
        XCTAssertEqual(restored.entries, closed.entries)
        restored.remove(ClosedEntry.rows(of: restored.entries)[0])
        XCTAssertTrue(restored.entries.isEmpty)
    }
}
