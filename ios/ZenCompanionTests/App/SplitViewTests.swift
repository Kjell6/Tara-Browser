import WebKit
import XCTest

@testable import ZenCompanion

@MainActor
final class SplitViewTests: XCTestCase {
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
        let file = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString, isDirectory: true)
            .appendingPathComponent("closed-pages.json")
        addTeardownBlock { try? FileManager.default.removeItem(at: file.deletingLastPathComponent()) }
        return ClosedPagesStore(fileURL: file, saveDelay: .zero)
    }

    private func store(
        directory: URL? = nil,
        preferences: FakePreferences = FakePreferences(),
        now: @escaping () -> Date = Date.init
    ) -> OpenPagesStore {
        OpenPagesStore(
            directory: directory ?? tempDirectory(),
            preferences: preferences,
            now: now,
            closedPages: closedStore(),
            makeModel: { MiniBrowserModel(initialURL: $0, preferences: preferences) }
        )
    }

    // MARK: - Making a split

    func testTwoPagesBecomeOneTabAndSecondPaneIsActive() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)

        let split = pages.makeSplit(firstID: first.id, secondID: second.id)

        XCTAssertNotNil(split)
        XCTAssertEqual(pages.splits.count, 1)
        XCTAssertEqual(pages.pages.map(\.id), [first.id, second.id], "Both pages are still open pages")
        XCTAssertEqual(pages.tabs.count, 1, "A split is one tab")
        XCTAssertEqual(pages.tabs.first?.id, split?.id)
        XCTAssertEqual(pages.tabs.first?.pages.map(\.id), [first.id, second.id])
        XCTAssertEqual(pages.tabs.first?.split?.ratio, 0.5)
        XCTAssertEqual(pages.activeID, second.id)
        XCTAssertEqual(pages.activeTab?.id, split?.id)
    }

    func testAddingAnAddressOpensItAsTheSecondPane() {
        let pages = store()
        let first = pages.open(url: a)

        let split = pages.makeSplit(firstID: first.id, adding: b)

        XCTAssertNotNil(split)
        XCTAssertEqual(pages.pages.count, 2)
        XCTAssertEqual(pages.tabs.count, 1)
        let second = pages.page(split!.secondID)
        XCTAssertEqual(second?.url, b)
        XCTAssertEqual(pages.activeID, second?.id)
        XCTAssertEqual(second?.model.host === pages, true, "The new page belongs to the store")
    }

    func testMakingASplitFromASplitPageTakesItAndLeavesItsOtherHalf() {
        let pages = store()
        let aPage = pages.open(url: a)
        let bPage = pages.open(url: b)
        let cPage = pages.open(url: c)
        _ = pages.makeSplit(firstID: aPage.id, secondID: bPage.id)

        _ = pages.makeSplit(firstID: cPage.id, secondID: bPage.id)

        XCTAssertEqual(pages.splits.count, 1)
        XCTAssertEqual(pages.splits.first?.firstID, cPage.id)
        XCTAssertEqual(pages.splits.first?.secondID, bPage.id)
        XCTAssertEqual(pages.tabs.count, 2)
        XCTAssertTrue(pages.tabs.contains { $0.pages.map(\.id) == [aPage.id] })
        XCTAssertTrue(pages.tabs.contains { $0.pages.map(\.id) == [cPage.id, bPage.id] })
    }

    // MARK: - Handle ratio, swap and separate

    func testRatioIsClampedAndPersistedOnTheSplit() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)!

        pages.setSplitRatio(0.1, for: split.id)
        XCTAssertEqual(pages.split(split.id)?.ratio, 0.2)
        pages.setSplitRatio(0.9, for: split.id)
        XCTAssertEqual(pages.split(split.id)?.ratio, 0.8)
        pages.setSplitRatio(2 / 3, for: split.id)
        XCTAssertEqual(pages.split(split.id)?.ratio ?? 0, 2 / 3, accuracy: 0.0001)
    }

    func testSwapLeapStartsAndEndsAtRest() {
        let start = SplitSwapLeap(0)
        XCTAssertEqual(start.leaper, SplitSwapLeap.Pose())
        XCTAssertEqual(start.other, SplitSwapLeap.Pose())
        XCTAssertEqual(start.opacity, 1)

        let end = SplitSwapLeap(1)
        for pose in [end.leaper, end.other] {
            XCTAssertEqual(pose.travel, 1, accuracy: 0.0001)
            XCTAssertEqual(pose.bounce, 0, accuracy: 0.001)
            XCTAssertEqual(pose.scale, 1, accuracy: 0.001)
            XCTAssertEqual(pose.arc, 0)
            XCTAssertEqual(pose.tilt, 0)
            XCTAssertEqual(pose.pitch, 0, accuracy: 0.0001)
            XCTAssertEqual(pose.dim, 0)
        }
        XCTAssertEqual(end.opacity, 0)

        let middle = SplitSwapLeap(0.4)
        XCTAssertGreaterThan(middle.leaper.scale, 1, "The leaping page comes forward")
        XCTAssertLessThan(middle.other.scale, 0.85, "The other one makes room")
        XCTAssertEqual(middle.opacity, 1)
    }

    func testSwapExchangesPanesAndKeepsTheActiveSide() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)!
        XCTAssertEqual(pages.activeID, second.id, "Second pane starts active")

        pages.swapSplit(split.id)

        XCTAssertEqual(pages.split(split.id)?.firstID, second.id)
        XCTAssertEqual(pages.split(split.id)?.secondID, first.id)
        XCTAssertEqual(pages.activeID, first.id, "The active pane stays the bottom/right pane")
        XCTAssertEqual(pages.tabs.first?.pages.map(\.id), [second.id, first.id])
    }

    func testSeparateKeepsBothPagesAsNormalTabs() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)!
        pages.activate(second.id)

        pages.separateSplit(split.id)

        XCTAssertTrue(pages.splits.isEmpty)
        XCTAssertEqual(pages.tabs.count, 3)
        XCTAssertEqual(Set(pages.tabs.map(\.id)), Set([first.id, second.id, third.id]))
        XCTAssertTrue(pages.tabs.allSatisfy { $0.split == nil })
        XCTAssertEqual(pages.activeID, second.id)
    }

    // MARK: - Closing

    func testClosingOneHalfClosesThatPageAndLeavesTheOtherAsANormalTab() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)
        XCTAssertEqual(pages.activeID, second.id)

        let stillOpen = pages.closeSplitPane(first.id)

        XCTAssertTrue(stillOpen)
        XCTAssertTrue(pages.splits.isEmpty)
        XCTAssertNil(pages.page(first.id))
        XCTAssertEqual(pages.pages.map(\.id), [second.id, third.id])
        XCTAssertEqual(pages.activeID, second.id, "The remaining half stays on screen")
        XCTAssertEqual(pages.tabs.map(\.id), [second.id, third.id])
    }

    func testClosingTheActiveHalfBringsTheOtherHalfBackOnScreen() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let other = pages.open(url: c)
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)
        XCTAssertEqual(pages.activeID, second.id)

        pages.closeSplitPane(second.id)

        XCTAssertTrue(pages.splits.isEmpty)
        XCTAssertEqual(pages.activeID, first.id, "The other half becomes the full-screen tab")
        XCTAssertEqual(pages.pages.map(\.id), [first.id, other.id])
        XCTAssertEqual(pages.pages.first(where: { $0.id == first.id })?.model.webView != nil, true)
    }

    func testClosingTheSplitCardClosesBothPagesAndOpensTheNextTab() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)!
        let other = pages.open(url: c)

        XCTAssertEqual(pages.activeID, other.id, "Opening a new page made its own tab active")
        pages.closeTab(split.id)

        XCTAssertTrue(pages.splits.isEmpty)
        XCTAssertNil(pages.page(first.id))
        XCTAssertNil(pages.page(second.id))
        XCTAssertEqual(pages.pages.map(\.id), [other.id])
        XCTAssertEqual(pages.activeID, other.id)
    }

    func testClosingAllClearsSplits() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)

        pages.closeAll()

        XCTAssertTrue(pages.pages.isEmpty)
        XCTAssertTrue(pages.splits.isEmpty)
        XCTAssertTrue(pages.tabs.isEmpty)
        XCTAssertNil(pages.activeID)
    }

    // MARK: - Order in the deck and neighbours

    func testSplitCountsAsOneTabInDeckAndNeighbours() {
        var clock = Date(timeIntervalSince1970: 1_000)
        func tick() { clock = clock.addingTimeInterval(1) }
        let pages = store(now: { clock })
        let first = pages.open(url: a)
        tick()
        let bPage = pages.open(url: b)
        tick()
        let cPage = pages.open(url: c)
        tick()
        let dPage = pages.open(url: d)
        tick()

        let split = pages.makeSplit(firstID: bPage.id, secondID: cPage.id)!
        // makeSplit activates the second half: recency order ends with the split.
        XCTAssertEqual(pages.tabs.count, 3)
        XCTAssertEqual(pages.recencyTabs.map(\.id), [first.id, dPage.id, split.id])
        XCTAssertEqual(pages.neighbours.previous?.id, dPage.id)
        XCTAssertNil(pages.neighbours.next)

        // Moving to the other half of the split is still the same tab.
        pages.activate(cPage.id)
        XCTAssertEqual(pages.neighbours.previous?.id, dPage.id)
        XCTAssertEqual(pages.activeTab?.id, split.id)

        // A frozen switching order treats the split as one stop in both
        // directions: back to d and forward to the split.
        pages.beginSwitching()
        pages.activate(dPage.id)
        XCTAssertEqual(pages.neighbourTabs.previous?.id, first.id)
        XCTAssertEqual(pages.neighbourTabs.next?.id, split.id, "The split is the next single stop")
        let next = pages.neighbours.next
        XCTAssertEqual(pages.tab(containing: next?.id ?? "")?.id, split.id)
        pages.activate(next?.id ?? "")
        XCTAssertEqual(pages.activeTab?.id, split.id, "Swiping to either half lands on the split")
        pages.releaseSwitchingOrder()

        // Back at rest the split is one card next to the current tab.
        pages.activate(dPage.id)
        XCTAssertEqual(pages.recencyTabs.map(\.id), [first.id, split.id, dPage.id])
        XCTAssertEqual(pages.tab(containing: pages.neighbours.previous?.id ?? "")?.id, split.id)
    }

    func testComingBackToASplitKeepsTheHalfLastUsed() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)!
        pages.open(url: c)

        let tab = pages.tabs.first { $0.id == split.id }!
        XCTAssertEqual(pages.representative(of: tab).id, second.id)

        pages.activate(first.id)
        pages.open(url: d)
        XCTAssertEqual(pages.representative(of: tab).id, first.id)
    }

    func testSwitchingOrderHoldsTheSplitAsOneStop() {
        let pages = store()
        let aPage = pages.open(url: a)
        let bPage = pages.open(url: b)
        let cPage = pages.open(url: c)
        let split = pages.makeSplit(firstID: bPage.id, secondID: cPage.id)!
        pages.activate(aPage.id)

        pages.beginSwitching()
        XCTAssertEqual(pages.deckTabs.map(\.id), [split.id, aPage.id])
        let previous = pages.neighbourTabs.previous
        XCTAssertEqual(previous?.id, split.id)
        pages.activate(previous!.primary.id)
        XCTAssertEqual(pages.activeTab?.id, split.id)
        // Frozen order still sees the split as one stop with a page behind it.
        XCTAssertNil(pages.neighbourTabs.previous)
        XCTAssertEqual(pages.neighbourTabs.next?.id, aPage.id)
        pages.releaseSwitchingOrder()
    }

    // MARK: - Persistence

    func testSplitAndRatioSurviveARestartWithItsKeptPages() {
        let directory = tempDirectory()
        let pages = store(directory: directory)
        let first = pages.open(url: a, title: "A")
        let second = pages.open(url: b, title: "B")
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)!
        pages.setSplitRatio(2 / 3, for: split.id)
        pages.pageDidFinishLoading(first.model)
        pages.pageDidFinishLoading(second.model)
        pages.endBrowserSession()

        let reopened = store(directory: directory)

        XCTAssertEqual(reopened.pages.map(\.id), [first.id, second.id])
        XCTAssertEqual(reopened.splits.count, 1)
        XCTAssertEqual(reopened.splits.first?.firstID, first.id)
        XCTAssertEqual(reopened.splits.first?.secondID, second.id)
        XCTAssertEqual(reopened.splits.first?.ratio ?? 0, 2 / 3, accuracy: 0.0001)
        XCTAssertEqual(reopened.tabs.count, 1)
        XCTAssertEqual(reopened.tabs.first?.pages.map(\.id), [first.id, second.id])
        XCTAssertNil(reopened.activeID)
    }

    func testAHalfThatDidNotStayComesBackAsANormalPage() {
        let directory = tempDirectory()
        let pages = store(directory: directory)
        let first = pages.open(url: a, title: "A")
        // An untouched tab from a space is discarded when the browser closes.
        let second = pages.open(url: b, openedFromSpace: true)
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)
        pages.pageDidFinishLoading(first.model)
        pages.endBrowserSession()

        let reopened = store(directory: directory)

        XCTAssertEqual(reopened.pages.map(\.id), [first.id])
        XCTAssertTrue(reopened.splits.isEmpty)
        XCTAssertEqual(reopened.tabs.map(\.id), [first.id])
    }

    func testClosingAHalfDoesNotLeaveAStaleSplitOnDisk() {
        let directory = tempDirectory()
        let pages = store(directory: directory)
        let first = pages.open(url: a, title: "A")
        let second = pages.open(url: b, title: "B")
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)
        pages.pageDidFinishLoading(first.model)
        pages.pageDidFinishLoading(second.model)
        pages.closeSplitPane(second.id)
        pages.endBrowserSession()

        let reopened = store(directory: directory)

        XCTAssertEqual(reopened.pages.map(\.id), [first.id])
        XCTAssertTrue(reopened.splits.isEmpty)
    }

    // MARK: - Link preview into split

    func testALinkPreviewOpensAsTheOtherHalfOfANewSplit() {
        let pages = store()
        let opener = pages.open(url: a, title: "A")
        pages.pageDidFinishLoading(opener.model)
        pages.startPeek(url: b, title: "B", origin: .link(from: opener.model))

        let split = pages.openPeekInSplit()

        XCTAssertNotNil(split)
        XCTAssertNil(pages.peek)
        XCTAssertNil(pages.peekOrigin)
        XCTAssertEqual(split?.firstID, opener.id)
        let second = split.flatMap { pages.page($0.secondID) }
        XCTAssertEqual(second?.url, b)
        XCTAssertEqual(pages.tabs.count, 1)
        XCTAssertEqual(pages.activeID, second?.id)
        XCTAssertTrue(pages.activeTab?.isSplit == true)
    }

    func testALinkPreviewWhosePageHasGoneOpensAsATabInsteadOfASplit() {
        let pages = store()
        let opener = pages.open(url: a, title: "A")
        pages.startPeek(url: b, title: "B", origin: .link(from: opener.model))
        pages.close(opener.id)

        XCTAssertNil(pages.openPeekInSplit())

        XCTAssertNil(pages.peek)
        XCTAssertEqual(pages.pages.map(\.url), [b])
        XCTAssertTrue(pages.splits.isEmpty)
    }

    // MARK: - Both halves are on screen

    func testAnotherPageInFrontEndsThePicker() {
        let pages = store()
        let first = pages.open(url: a)
        pages.beginSplitSetup(from: first.id)
        XCTAssertTrue(pages.isSettingUpSplit)

        pages.open(url: b)

        XCTAssertFalse(pages.isSettingUpSplit, "The picker went with the page it was opened from")
        pages.activate(first.id)
        XCTAssertFalse(pages.isSettingUpSplit)
    }

    func testClosingThePageEndsItsPicker() {
        let pages = store()
        let first = pages.open(url: a)
        pages.beginSplitSetup(from: first.id)

        pages.close(first.id)

        XCTAssertFalse(pages.isSettingUpSplit)
    }

    func testACrashInTheOtherHalfIsShownThere() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let hidden = pages.open(url: c)
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)

        XCTAssertFalse(pages.pageProcessDidTerminate(first.model), "It is on screen: it has to come back there")
        XCTAssertFalse(pages.pageProcessDidTerminate(second.model))
        XCTAssertTrue(pages.pageProcessDidTerminate(hidden.model))
    }

    func testBothHalvesAreOnScreen() {
        let pages = store()
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let hidden = pages.open(url: c)
        let split = pages.makeSplit(firstID: first.id, secondID: second.id)

        XCTAssertTrue(pages.isOnScreen(first))
        XCTAssertTrue(pages.isOnScreen(second))
        XCTAssertFalse(pages.isOnScreen(hidden))

        pages.separateSplit(split!.id)
        XCTAssertFalse(pages.isOnScreen(first))
    }

    func testAHalfLeftBehindByANewSplitCountsAsJustUsed() {
        var clock = Date(timeIntervalSince1970: 1_000)
        let pages = store(now: { clock })
        let first = pages.open(url: a)
        let second = pages.open(url: b)
        let third = pages.open(url: c)
        _ = pages.makeSplit(firstID: first.id, secondID: second.id)
        clock = Date(timeIntervalSince1970: 2_000)

        _ = pages.makeSplit(firstID: second.id, secondID: third.id)

        XCTAssertEqual(first.lastUsedAt, clock, "It was on screen until now")
    }

    // MARK: - The private tab lock

    func testTheTwoPrivateHalvesOfASplitStayOpenTogether() {
        let preferences = FakePreferences()
        preferences.setBool(true, PreferenceKeys.lockPrivateTabs, scope: .standard)
        let lock = PrivateTabLock(preferences: preferences)
        let one = UUID(), two = UUID(), other = UUID()
        lock.didOpenPrivately(one)
        lock.didOpenPrivately(two, from: one)

        lock.frontPageChanged(to: two, tabIDs: [one, two])
        XCTAssertFalse(lock.isLocked(page: one))
        XCTAssertFalse(lock.isLocked(page: two))

        // The half without a lock of its own in front keeps the other open.
        lock.frontPageChanged(to: nil, tabIDs: [one, two])
        XCTAssertFalse(lock.isLocked(page: one))

        // Apart, both stay open: one of them is still in front.
        lock.frontPageChanged(to: two, tabIDs: [two])
        XCTAssertFalse(lock.isLocked(page: one))
        XCTAssertFalse(lock.isLocked(page: two))

        lock.frontPageChanged(to: other, tabIDs: [other])
        XCTAssertTrue(lock.isLocked(page: one))
        XCTAssertTrue(lock.isLocked(page: two))
    }

    // MARK: - Handle drag rule

    func testHandleFollowsTheFingerBetweenTheLimits() {
        let state = SplitHandleDrag.compute(rawRatio: 0.4, usable: 800)
        XCTAssertEqual(state.ratio, 0.4, accuracy: 0.0001)
        XCTAssertNil(state.closingPane)
        XCTAssertEqual(state.closeProgress, 0)
        XCTAssertFalse(state.armed)
    }

    func testPullingPastTheLimitResistsAndArmsClosing() {
        // Eight hundred points usable, pull 20% of that past the smallest
        // share: the handle gives a quarter of it, bounded by 40 pt.
        let raw = 0.2 - 160 / 800
        let state = SplitHandleDrag.compute(rawRatio: raw, usable: 800)
        XCTAssertEqual(state.closingPane, .first)
        XCTAssertEqual(state.ratio, 0.2 - 40 / 800, accuracy: 0.0001)
        XCTAssertEqual(state.closeProgress, min(1, 160 / SplitStyle.closeTravel), accuracy: 0.0001)
        XCTAssertTrue(state.armed, "160 pt of extra travel is past the 60 pt arming point")

        let before = SplitHandleDrag.compute(rawRatio: 0.2 - 40 / 800, usable: 800)
        XCTAssertEqual(before.closingPane, .first)
        XCTAssertEqual(before.closeProgress, 40 / SplitStyle.closeTravel, accuracy: 0.0001)
        XCTAssertFalse(before.armed)
    }

    func testDragOnTheHandlePicksResizeOrPullingApart() {
        XCTAssertNil(SplitHandleAxis.of(CGSize(width: 3, height: 3), sideBySide: false))
        XCTAssertEqual(SplitHandleAxis.of(CGSize(width: 1, height: 8), sideBySide: false), .resize)
        XCTAssertEqual(SplitHandleAxis.of(CGSize(width: -9, height: 2), sideBySide: false), .pullApart)
        XCTAssertEqual(SplitHandleAxis.of(CGSize(width: 8, height: 8), sideBySide: false), .resize, "A slanted drag resizes")
        XCTAssertEqual(SplitHandleAxis.of(CGSize(width: 9, height: 2), sideBySide: true), .resize)
        XCTAssertEqual(SplitHandleAxis.of(CGSize(width: 2, height: 9), sideBySide: true), .pullApart)
        // One long first step moves the handle, less the slop alone.
        XCTAssertEqual(SplitHandleAxis.origin(of: CGSize(width: 0, height: 60)).height, SplitStyle.dragSlop, accuracy: 0.001)
        XCTAssertEqual(SplitHandleAxis.origin(of: CGSize(width: -60, height: 0)).width, -SplitStyle.dragSlop, accuracy: 0.001)
    }

    func testPullingApartFollowsTheFingerThenResistsOnceArmed() {
        XCTAssertEqual(SplitSidePull.compute(travel: -40), SplitSidePull(distance: -40, armed: false))
        let arm = SplitStyle.sideTravel
        XCTAssertTrue(SplitSidePull.compute(travel: arm).armed)
        let far = SplitSidePull.compute(travel: arm + 40)
        XCTAssertEqual(far.distance, arm + 40 * SplitStyle.overshootGive, accuracy: 0.0001)
        XCTAssertEqual(
            SplitSidePull.compute(travel: -2000).distance, -(arm + SplitStyle.overshootCap), accuracy: 0.0001
        )
    }

    func testPulledPanesPartAndOnlyTheStayingOneComesBack() {
        let controller = SplitController()
        controller.size = CGSize(width: 400, height: 800)
        XCTAssertEqual(controller.pullOffset(.first, staying: .second, progress: 0.5), .zero)
        controller.apply(SplitSidePull(distance: 60, armed: false))
        XCTAssertEqual(controller.pullOffset(.first, staying: nil, progress: 0).width, 30)
        XCTAssertEqual(controller.pullOffset(.second, staying: nil, progress: 0).width, -30)
        XCTAssertEqual(controller.pullOffset(.second, staying: .second, progress: 1).width, 0)
        XCTAssertEqual(controller.pullOffset(.first, staying: .second, progress: 0).width, 30)
        XCTAssertEqual(controller.pullOffset(.first, staying: .second, progress: 1).width, 400)
        controller.sideBySide = true
        XCTAssertEqual(controller.pullOffset(.first, staying: nil, progress: 0), CGSize(width: 0, height: 30))
    }

    func testHandleSnapsToThirdsAndHalvesWhenClose() {
        XCTAssertEqual(SplitHandleDrag.snap(0.34), 1 / 3, accuracy: 0.0001)
        XCTAssertEqual(SplitHandleDrag.snap(0.52), 0.5, accuracy: 0.0001)
        XCTAssertEqual(SplitHandleDrag.snap(0.65), 2 / 3, accuracy: 0.0001)
        XCTAssertEqual(SplitHandleDrag.snap(0.42), 0.42, accuracy: 0.0001)
        XCTAssertEqual(SplitHandleDrag.snap(0.05), 0.2, accuracy: 0.0001)
        XCTAssertEqual(SplitHandleDrag.snap(0.95), 0.8, accuracy: 0.0001)
    }

    func testBarPlaceIsRaisedOnlyAwayFromTheBottom() {
        let split = OpenSplit(id: "s", firstID: "a", secondID: "b", ratio: 0.4)
        XCTAssertNil(RaisedBarPlace(of: "x", in: nil, sideBySide: false))
        XCTAssertNil(RaisedBarPlace(of: "b", in: split, sideBySide: false))
        XCTAssertNotNil(RaisedBarPlace(of: "a", in: split, sideBySide: false))
        XCTAssertNotEqual(
            RaisedBarPlace(of: "a", in: split, sideBySide: true),
            RaisedBarPlace(of: "b", in: split, sideBySide: true)
        )
        XCTAssertEqual(RaisedBarPlace.fade(moved: 0, span: 400), 1)
        XCTAssertEqual(RaisedBarPlace.fade(moved: -100, span: 400), 0.5)
        XCTAssertEqual(RaisedBarPlace.fade(moved: 390, span: 400), 0)
        XCTAssertEqual(RaisedBarPlace.fade(moved: 10, span: 0), 1)
    }
}
