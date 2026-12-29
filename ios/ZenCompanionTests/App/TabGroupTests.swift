import SwiftUI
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

    func testTheSplitPickerOffersAGroupAsOneCardWithItsTabsInside() throws {
        let pages = store()
        let opened = [a, b, c, d].map { pages.open(url: $0) }
        let group = pages.makeGroup(with: try tab(opened[0], in: pages))
        pages.add(try tab(opened[2], in: pages), toGroup: group.id)

        let top = pages.splitChoices(besides: opened[3].id)
        XCTAssertEqual(top.map(\.id), [opened[1].id, group.id], "As in the tab switcher, the newest last")
        XCTAssertEqual(top.last?.face.id, opened[2].id)
        XCTAssertEqual(pages.splitChoices(besides: opened[3].id, in: group.id).map(\.id), [opened[0].id, opened[2].id])

        // The page the split starts from is never offered, nor shown on the group's card.
        let beside = pages.splitChoices(besides: opened[2].id)
        XCTAssertEqual(beside.map(\.id), [opened[1].id, group.id, opened[3].id])
        XCTAssertEqual(beside[1].members.map(\.id), [opened[0].id])
        XCTAssertEqual(pages.splitChoices(besides: opened[2].id, in: group.id).map(\.id), [opened[0].id])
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
        let secret = pages.open(url: URL(string: "https://secret.example")!, groupID: group.id)
        secret.model.makePrivate(UUID())

        let save = try XCTUnwrap(ZenCompanion.TabsToSave(group: group, members: pages.cards(in: group.id)))
        XCTAssertEqual(save.folder?.name, group.name)
        XCTAssertEqual(save.entries.map { $0.tabs.map(\.url) }, [[a], [b, c]])
        XCTAssertEqual(save.entries.map(\.isSplit), [false, true])
    }

    func testSavingAgainAfterAnErrorKeepsTheIDsAndTakesTheNewName() {
        typealias FailedSaves = ZenCompanion.FailedSaves
        func save(_ name: String?, _ entries: [[URL]]) -> ZenCompanion.TabsToSave {
            .init(folder: name.map { .init(name: $0) }, entries: entries.map { urls in
                .init(tabs: urls.map { .init(url: $0, title: "") })
            })
        }
        let work = FailedSaves.Destination(spaceId: "work", folderId: nil, kind: .pinned)
        let failed = save("Trip", [[a], [b, c]])
        let split = save(nil, [[a, b]])
        var failures = FailedSaves()
        failures.add(failed, to: work)
        failures.add(split, to: work)

        var expected = failed
        expected.folder?.name = "Japan"
        XCTAssertEqual(failures.resuming(save("Japan", [[a], [b, c]]), to: work), expected)
        XCTAssertEqual(failures.resuming(save(nil, [[a, b]]), to: work), split)

        for other in [save("Trip", [[a, b], [c]]), save("Trip", [[a]]), save(nil, [[a], [b, c]])] {
            XCTAssertEqual(failures.resuming(other, to: work), other)
        }
        // Somewhere else it is a new save: the first try may have arrived.
        let again = save("Trip", [[a], [b, c]])
        for place in [
            FailedSaves.Destination(spaceId: "home", folderId: nil, kind: .pinned),
            FailedSaves.Destination(spaceId: "work", folderId: "f", kind: .pinned),
            FailedSaves.Destination(spaceId: "work", folderId: nil, kind: .normal),
        ] {
            XCTAssertEqual(failures.resuming(again, to: place), again)
        }
        // Another save that worked leaves this one alone.
        failures.remove(split)
        XCTAssertEqual(failures.resuming(again, to: work), failed)
        failures.remove(failed)
        XCTAssertEqual(failures.resuming(again, to: work), again)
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

    func testGroupedTabsExpireIndependentlyAndRejoinOnlyTheirOriginalGroup() throws {
        let closed = closedStore()
        let preferences = FakePreferences()
        preferences.setString(KeptPageLifetime.day.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
        preferences.setBool(true, PreferenceKeys.archiveTabsInGroups, scope: .standard)
        var time = Date()
        let pages = store(closed: closed, preferences: preferences) { time }
        let first = pages.open(url: a)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        let second = pages.open(url: b)
        pages.add(try tab(second, in: pages), toGroup: group.id)
        time += 20 * 3600
        pages.activate(second.id)
        pages.open(url: c)
        time += 10 * 3600
        pages.closeExpired()
        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [second.id])
        let entry = try XCTUnwrap(closed.entries.first)
        XCTAssertEqual(entry.reason, .automatic)
        XCTAssertNil(entry.group)
        XCTAssertEqual(entry.originGroupID, group.id)
        pages.renameGroup(group.id, to: "Renamed")
        let restored = try XCTUnwrap(pages.restoreTab(entry))
        XCTAssertEqual(restored.groupID, group.id)
        closed.remove(id: entry.id)
        time += 48 * 3600
        pages.closeExpired()
        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [restored.id], "The active tab stays")
        pages.open(url: d)
        time += 48 * 3600
        pages.closeExpired()
        XCTAssertNil(pages.tabGroup(group.id))
        XCTAssertEqual(closed.entries.count, 2)
        XCTAssertTrue(closed.entries.allSatisfy { $0.group == nil })
        let other = pages.makeGroup(with: try tab(try XCTUnwrap(pages.pages.last), in: pages))
        pages.renameGroup(other.id, to: "Renamed")
        XCTAssertNil(try XCTUnwrap(pages.restoreTab(closed.entries[0])).groupID)
    }

    func testRestoringFromTheArchiveLeavesTheTabOnScreen() throws {
        let closed = closedStore()
        let pages = store(closed: closed, preferences: FakePreferences()) { Date() }
        let front = pages.open(url: a)
        let page = ClosedPage(id: UUID(), url: b.absoluteString, title: "B", closedAt: Date(), reason: .manual)
        let restored = try XCTUnwrap(pages.restoreTab(page, activates: false))
        let last = try XCTUnwrap(pages.openGroup(
            name: "Japan", pages: [ClosedAddress(url: c, title: nil), ClosedAddress(url: d, title: nil)], activates: false
        ))
        XCTAssertEqual(pages.activeID, front.id)
        XCTAssertNil(restored.model.webView)
        XCTAssertNil(restored.groupID)
        XCTAssertEqual(pages.cards(in: try XCTUnwrap(last.groupID)).count, 2)
        XCTAssertEqual(pages.pages.count, 4)
    }

    func testTwoExpiredTabsAtTheSameAddressStaySeparate() throws {
        let closed = closedStore()
        let preferences = FakePreferences()
        preferences.setString(KeptPageLifetime.day.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
        preferences.setBool(true, PreferenceKeys.archiveTabsInGroups, scope: .standard)
        var time = Date()
        let pages = store(closed: closed, preferences: preferences) { time }
        let first = pages.open(url: a)
        let second = pages.open(url: a)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)
        pages.open(url: c)
        time += 48 * 3600
        pages.closeExpired()
        XCTAssertNil(pages.tabGroup(group.id))
        XCTAssertEqual(ClosedEntry.rows(of: closed.entries).count, 2)
        XCTAssertEqual(closed.entries.map(\.url), [a.absoluteString, a.absoluteString])
    }

    func testGroupedSplitExpiresAndRestoresAsOneTab() throws {
        let closed = closedStore()
        let preferences = FakePreferences()
        preferences.setString(KeptPageLifetime.day.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
        var time = Date()
        let pages = store(closed: closed, preferences: preferences) { time }
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let split = try XCTUnwrap(pages.makeSplit(firstID: first.id, secondID: second.id))
        pages.setSplitRatio(0.3, for: split.id)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        let third = pages.open(url: c)
        pages.add(try tab(third, in: pages), toGroup: group.id)
        time += 48 * 3600
        pages.closeExpired()
        XCTAssertTrue(closed.entries.isEmpty)
        preferences.setBool(true, PreferenceKeys.archiveTabsInGroups, scope: .standard)
        pages.closeExpired()
        XCTAssertEqual(closed.entries.count, 1)
        XCTAssertEqual(pages.cards(in: group.id).map(\.id), [third.id])
        let data = try JSONEncoder().encode(closed.entries)
        let entry = try JSONDecoder().decode([ClosedPage].self, from: data)[0]
        let back = try tab(try XCTUnwrap(pages.restoreTab(entry)), in: pages)
        XCTAssertEqual(back.pages.map(\.url), [a, b])
        XCTAssertEqual(back.groupID, group.id)
        XCTAssertEqual(try XCTUnwrap(back.split).ratio, 0.3, accuracy: 0.001)
    }

    func testAGroupIsNeverArchivedUnlessTurnedOn() throws {
        let closed = closedStore()
        let preferences = FakePreferences()
        preferences.setString(KeptPageLifetime.day.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
        var time = Date(timeIntervalSince1970: 1_000_000)
        let pages = store(closed: closed, preferences: preferences) { time }
        let grouped = pages.open(url: a)
        let single = pages.open(url: b)
        pages.pageDidFinishLoading(single.model)
        let group = pages.makeGroup(with: try tab(grouped, in: pages))
        pages.open(url: c)
        XCTAssertFalse(pages.offersKeepOpen(for: try tab(grouped, in: pages)))
        XCTAssertTrue(pages.offersKeepOpen(for: try tab(single, in: pages)))

        time += 400 * 24 * 60 * 60
        pages.closeExpired()
        XCTAssertEqual(pages.cards(in: group.id).count, 1)
        XCTAssertEqual(closed.entries.map(\.url), [b.absoluteString], "Only the tab outside the group went")

        // Closed by hand, it still goes to the archive.
        pages.closeTab(group.id)
        XCTAssertEqual(closed.entries.count, 2)

        preferences.setBool(true, PreferenceKeys.archiveTabsInGroups, scope: .standard)
        XCTAssertNotEqual(
            KeptPageLifetime.day.archiveFooter(withGroups: true), KeptPageLifetime.day.archiveFooter(withGroups: false)
        )
        XCTAssertEqual(
            KeptPageLifetime.never.archiveFooter(withGroups: true),
            KeptPageLifetime.never.archiveFooter(withGroups: false)
        )
    }

    func testAnArchiveHasNoTestLabel() {
        XCTAssertNil(OpenPagesOverview.testLabel(from: ""), "What an archive carries")
        XCTAssertNil(OpenPagesOverview.testLabel(from: nil))
        XCTAssertEqual(OpenPagesOverview.testLabel(from: "Tab Groups"), "Tab Groups")
    }

    /// A group takes exactly one tab's place: its cards reach all four edges
    /// of it and none of them goes past one.
    func testAHandFillsTheTabsPlaceAndStaysInside() {
        let places: [(CGSize, CGFloat)] = [
            (CGSize(width: 276, height: 557), 34), (CGSize(width: 164, height: 206), 16),
            (CGSize(width: 330, height: 200), 16), (CGSize(width: 700, height: 930), 14),
        ]
        for (size, corner) in places {
            for (count, gridShare) in (1...5).flatMap({ count in [0, 0.5, 1].map { (count, CGFloat($0)) } }) {
                let hand = TabGroupHand(size: size, corner: corner, count: count, gridShare: gridShare)
                let last = min(TabGroupHand.shown, count) - 1
                var all = CGRect.null
                for behind in 0...last { all = all.union(bounds(of: behind, in: hand)) }
                XCTAssertEqual(all.minX, 0, accuracy: 0.5, "\(size) \(count)")
                XCTAssertEqual(all.maxX, size.width, accuracy: 0.5, "\(size) \(count)")
                XCTAssertEqual(all.minY, 0, accuracy: 0.5, "\(size) \(count)")
                XCTAssertEqual(all.maxY, size.height, accuracy: 0.5, "\(size) \(count)")
                XCTAssertEqual(bounds(of: 0, in: hand).height, size.height, accuracy: 0.01)
            }
            XCTAssertEqual(TabGroupHand(size: size, corner: corner, count: 1).width, size.width, accuracy: 0.01)
        }
    }

    /// In a hand a split's card is narrower than the page.
    func testBothHalvesOfASplitFillANarrowerCard() {
        for (layout, card) in [
            (SplitCardLayout(screen: CGSize(width: 400, height: 800), top: 24, leading: 0, trailing: 0),
             CGSize(width: 170, height: 388)),
            (SplitCardLayout(screen: CGSize(width: 800, height: 400), top: 10, leading: 20, trailing: 10),
             CGSize(width: 330, height: 195)),
            // A nearly square window: narrower than high, still side by side.
            (SplitCardLayout(screen: CGSize(width: 1025, height: 1024), top: 24, leading: 0, trailing: 0),
             CGSize(width: 453, height: 500)),
        ] {
            let narrowed = layout.narrowed(to: card)
            XCTAssertEqual(narrowed.sideBySide, layout.sideBySide)
            XCTAssertEqual(narrowed.page.width / narrowed.page.height, card.width / card.height, accuracy: 0.001)
            let frames = narrowed.frames(ratio: 0.5, lift: 1)
            XCTAssertEqual(frames.second.maxX, narrowed.page.maxX, accuracy: 0.01)
            XCTAssertEqual(frames.second.maxY, narrowed.page.maxY, accuracy: 0.01)
            // A card of the page's own shape is left alone.
            XCTAssertEqual(layout.narrowed(to: layout.page.size), layout)
        }
    }

    /// Where a card of the hand ends once it is scaled, turned and raised.
    private func bounds(of behind: Int, in hand: TabGroupHand) -> CGRect {
        let card = CGRect(x: hand.size.width - hand.width, y: 0, width: hand.width, height: hand.size.height)
        let foot = CGPoint(x: hand.size.width * hand.anchor.x, y: hand.size.height)
        let scale = hand.scale(behind: behind)
        let move = CGAffineTransform(translationX: foot.x + hand.shift(behind: behind), y: foot.y - hand.lift(behind: behind))
            .rotated(by: CGFloat(hand.angle(behind: behind).radians))
            .scaledBy(x: scale, y: scale)
            .translatedBy(x: -foot.x, y: -foot.y)
        // A rounded card is its corners' circles and what lies between them.
        let radius = hand.corner * scale
        let inner = card.insetBy(dx: hand.corner, dy: hand.corner)
        return [
            CGPoint(x: inner.minX, y: inner.minY), CGPoint(x: inner.maxX, y: inner.minY),
            CGPoint(x: inner.minX, y: inner.maxY), CGPoint(x: inner.maxX, y: inner.maxY),
        ].reduce(CGRect.null) { all, corner in
            let point = corner.applying(move)
            return all.union(CGRect(x: point.x - radius, y: point.y - radius, width: radius * 2, height: radius * 2))
        }
    }

    func testAGroupKeepsItsColorThroughARestartAndTheArchive() throws {
        let directory = tempDirectory()
        let closed = closedStore()
        let pages = store(directory: directory, closed: closed)
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let group = pages.makeGroup(with: try tab(first, in: pages))
        pages.add(try tab(second, in: pages), toGroup: group.id)
        XCTAssertNil(pages.tabGroup(group.id)?.color)
        pages.setGroupColor(group.id, to: .purple)

        XCTAssertEqual(store(directory: directory).tabGroup(group.id)?.color, .purple)
        pages.closeTab(group.id)
        XCTAssertEqual(closed.entries.first?.group?.color, "purple")

        let plain = store(directory: directory)
        let third = plain.open(url: c)
        let other = plain.makeGroup(with: try tab(third, in: plain))
        plain.setGroupColor(other.id, to: .red)
        plain.setGroupColor(other.id, to: nil)
        XCTAssertNil(try XCTUnwrap(store(directory: directory).tabGroup(other.id)).color)
    }

    func testEveryGroupColorsNameIsReadable() {
        func luminance(_ color: Color, _ style: UIUserInterfaceStyle) -> Double {
            var (red, green, blue, alpha): (CGFloat, CGFloat, CGFloat, CGFloat) = (0, 0, 0, 0)
            UIColor(color).resolvedColor(with: UITraitCollection(userInterfaceStyle: style))
                .getRed(&red, green: &green, blue: &blue, alpha: &alpha)
            let linear = [red, green, blue].map { $0 <= 0.04045 ? $0 / 12.92 : pow(($0 + 0.055) / 1.055, 2.4) }
            return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
        }
        // The switcher's fog at its darkest in light mode and its brightest in dark mode.
        for color in TabGroupColor.allCases {
            XCTAssertGreaterThan((0.553 + 0.05) / (luminance(color.ink(.light), .light) + 0.05), 4.5, color.rawValue)
            XCTAssertGreaterThan((luminance(color.ink(.dark), .dark) + 0.05) / (0.083 + 0.05), 4.5, color.rawValue)
        }
    }

    func testOnlyASwipeFromTheLeftEdgeLeadsOutOfAGroup() {
        XCTAssertTrue(TabGroupBackSwipe.starts(at: 5, translation: CGSize(width: 12, height: 3)))
        XCTAssertFalse(TabGroupBackSwipe.starts(at: 120, translation: CGSize(width: 12, height: 3)))
        XCTAssertFalse(TabGroupBackSwipe.starts(at: 5, translation: CGSize(width: -12, height: 3)))
        XCTAssertFalse(TabGroupBackSwipe.starts(at: 5, translation: CGSize(width: 6, height: -12)))

        XCTAssertTrue(TabGroupBackSwipe.closes(travel: 200, velocity: 0, width: 400))
        XCTAssertTrue(TabGroupBackSwipe.closes(travel: 60, velocity: 900, width: 400))
        XCTAssertFalse(TabGroupBackSwipe.closes(travel: 60, velocity: 0, width: 400))
        XCTAssertFalse(TabGroupBackSwipe.closes(travel: 200, velocity: -900, width: 400))
        XCTAssertEqual(TabGroupBackSwipe.openShare(travel: 100, width: 400), 0.75)
        XCTAssertEqual(TabGroupBackSwipe.openShare(travel: -20, width: 400), 1)
    }

    func testTheArchivesLimitNeverCutsAGroup() {
        let group = ClosedTabGroup(id: UUID(), name: "Japan")
        let now = Date()
        let pages = (0..<ClosedPagesStore.maxEntries + 5).map { index in
            ClosedPage(
                id: UUID(), url: "https://a.example/\(index)", closedAt: now.addingTimeInterval(-Double(index)),
                reason: .manual,
                group: ((ClosedPagesStore.maxEntries - 2)...(ClosedPagesStore.maxEntries + 2)).contains(index)
                    ? group : nil
            )
        }
        let kept = ClosedPagesStore.pruned(pages, now: now)
        XCTAssertEqual(kept.count, ClosedPagesStore.maxEntries + 3)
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
