import XCTest
@testable import ZenCompanion

/// What keeps the private tabs open and what locks them. Face ID itself is the
/// system's: `ownerUnlocked` stands in for its answer.
@MainActor
final class PrivateTabLockTests: XCTestCase {
    private let one = UUID()
    private let two = UUID()

    private func makeLock(enabled: Bool = true) -> PrivateTabLock {
        let preferences = FakePreferences()
        preferences.setBool(enabled, PreferenceKeys.lockPrivateTabs, scope: .standard)
        return PrivateTabLock(preferences: preferences)
    }

    // MARK: - Stays open

    func testGoingBetweenPrivateTabsKeepsThemOpen() {
        let lock = makeLock()
        lock.frontPageChanged(to: one, tabIDs: [one])
        lock.ownerUnlocked()
        let locks = lock.lockCount

        lock.frontPageChanged(to: two, tabIDs: [two])
        XCTAssertFalse(lock.isLocked(page: two))
        lock.frontPageChanged(to: one, tabIDs: [one])
        XCTAssertFalse(lock.isLocked(page: one))
        XCTAssertEqual(lock.lockCount, locks, "Nothing asks for Face ID again")
    }

    func testTheWayBackFromALinksNewTabIsOpen() {
        let lock = makeLock()
        lock.ownerUnlocked()
        let link = UUID()
        lock.didOpenPrivately(link, from: one)

        lock.frontPageChanged(to: link, tabIDs: [link])
        lock.frontPageChanged(to: one, tabIDs: [one])

        XCTAssertFalse(lock.isLocked(page: one))
    }

    func testTheWayBackToATabMadePrivateHereIsOpen() {
        let lock = makeLock()
        lock.didOpenPrivately(one)
        lock.didOpenPrivately(two, from: one)

        lock.frontPageChanged(to: two, tabIDs: [two])
        lock.frontPageChanged(to: one, tabIDs: [one])

        XCTAssertFalse(lock.isLocked(page: one))
    }

    func testTheNormalHalfOfASplitKeepsThePrivateOneOpen() {
        let lock = makeLock()
        lock.ownerUnlocked()

        lock.frontPageChanged(to: nil, tabIDs: [one])

        XCTAssertFalse(lock.isLocked(page: one))
    }

    // MARK: - Still locks

    func testANormalTabInFrontLocksEverything() {
        let lock = makeLock()
        lock.ownerUnlocked()
        lock.didOpenPrivately(two, from: one)

        lock.frontPageChanged(to: nil)
        XCTAssertTrue(lock.isLocked(page: one))
        XCTAssertTrue(lock.isLocked(page: two))

        lock.frontPageChanged(to: one, tabIDs: [one])
        XCTAssertTrue(lock.isLocked(page: one), "Coming back asks again")
    }

    func testTheTabSwitcherLocksEverything() {
        let lock = makeLock()
        lock.ownerUnlocked()

        lock.lock()

        XCTAssertTrue(lock.isLocked(page: one))
        XCTAssertTrue(lock.isLocked(page: two))
    }

    func testLeavingTheAppLocksEverything() {
        for name in [
            UIScene.willDeactivateNotification,
            UIApplication.willResignActiveNotification,
            UIApplication.didEnterBackgroundNotification,
        ] {
            let lock = makeLock()
            lock.ownerUnlocked()
            lock.frontPageChanged(to: two, tabIDs: [two])

            NotificationCenter.default.post(name: name, object: nil)

            XCTAssertTrue(lock.isLocked(page: one), name.rawValue)
            XCTAssertTrue(lock.isLocked(page: two), name.rawValue)
        }
    }

    func testATabMadePrivateHereOpensNoOther() {
        let lock = makeLock()
        lock.didOpenPrivately(one)
        XCTAssertFalse(lock.isLocked(page: one))
        XCTAssertTrue(lock.isLocked(page: two), "Nobody proved to be the owner")

        lock.frontPageChanged(to: two, tabIDs: [two])
        XCTAssertTrue(lock.isLocked(page: two))
        XCTAssertTrue(lock.isLocked(page: one))
    }

    func testATabOpenedFromALockedOneStaysLocked() {
        let lock = makeLock()
        lock.didOpenPrivately(two, from: one)
        XCTAssertTrue(lock.isLocked(page: two))
    }

    func testNothingIsLockedWhileTheSettingIsOff() {
        let lock = makeLock(enabled: false)
        lock.lock()
        XCTAssertFalse(lock.isLocked(page: one))
    }
}
