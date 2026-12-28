import XCTest

@testable import ZenCompanion

@MainActor
final class FirstLaunchTests: XCTestCase {
    private func recorded(_ preferences: FakePreferences) -> String? {
        preferences.string(PreferenceKeys.firstLaunchVersion, scope: .standard)
    }

    func testFreshInstallRecordsItsVersion() {
        let preferences = FakePreferences()
        FirstLaunch.record(preferences: preferences, currentVersion: "1.8", hasAccount: { false })
        XCTAssertEqual(recorded(preferences), "1.8")
    }

    func testAnEarlierVersionsFootprintsMarkAnUpdate() {
        for (key, scope) in FirstLaunch.earlierVersionFootprints {
            let preferences = FakePreferences()
            preferences.setString("1", key, scope: scope)
            FirstLaunch.record(preferences: preferences, currentVersion: "1.8", hasAccount: { false })
            XCTAssertEqual(recorded(preferences), PreferenceKeys.updatedFromEarlierVersion, key)
        }
    }

    func testAStoredAccountMarksAnUpdate() {
        let preferences = FakePreferences()
        FirstLaunch.record(preferences: preferences, currentVersion: "1.8", hasAccount: { true })
        XCTAssertEqual(recorded(preferences), PreferenceKeys.updatedFromEarlierVersion)
    }

    func testFirstLaunchIsRecordedOnlyOnce() {
        let preferences = FakePreferences()
        FirstLaunch.record(preferences: preferences, currentVersion: "1.8", hasAccount: { false })
        // Later launches write preferences of their own; that is not an update.
        preferences.setBool(true, PreferenceKeys.didShowShareExtensionTip, scope: .standard)
        FirstLaunch.record(preferences: preferences, currentVersion: "1.9", hasAccount: { true })
        XCTAssertEqual(recorded(preferences), "1.8")
    }
}

@MainActor
final class OnboardingStoreTests: XCTestCase {
    private func store(firstLaunch: String?, finishedOldOnboarding: Bool = false) -> OnboardingStore {
        let preferences = FakePreferences()
        if let firstLaunch {
            preferences.setString(firstLaunch, PreferenceKeys.firstLaunchVersion, scope: .standard)
        }
        if finishedOldOnboarding {
            preferences.setBool(true, PreferenceKeys.didCompleteOnboarding, scope: .standard)
        }
        return OnboardingStore(preferences: preferences)
    }

    func testFreshInstallOpensOnTheWelcome() {
        XCTAssertEqual(store(firstLaunch: "1.8").pending, .welcome)
    }

    func testReaderOfAnEarlierVersionOpensOnTheNews() {
        XCTAssertEqual(store(firstLaunch: PreferenceKeys.updatedFromEarlierVersion).pending, .update)
    }

    func testReaderWhoInstalled17AndFinishedItsOnboardingOpensOnTheNews() {
        XCTAssertEqual(store(firstLaunch: "1.7", finishedOldOnboarding: true).pending, .update)
    }

    func testItRunsOnceForEveryone() {
        for firstLaunch in ["1.8", PreferenceKeys.updatedFromEarlierVersion] {
            let preferences = FakePreferences()
            preferences.setString(firstLaunch, PreferenceKeys.firstLaunchVersion, scope: .standard)
            OnboardingStore(preferences: preferences).markCompleted()
            XCTAssertNil(OnboardingStore(preferences: preferences).pending)
        }
    }

    func testUnrecordedFirstLaunchStaysQuiet() {
        XCTAssertNil(store(firstLaunch: nil).pending)
    }
}

@MainActor
final class OnboardingPathTests: XCTestCase {
    private typealias Page = OnboardingView.Page

    func testTheSpacesPageShowsOnlyOnceConnectedAndTheDefaultBrowserComesAfterIt() {
        XCTAssertEqual(
            Page.path(isConnected: false, offersDefaultBrowser: true).suffix(4),
            [.fork, .defaultBrowser, .start, .more]
        )
        XCTAssertEqual(
            Page.path(isConnected: true, offersDefaultBrowser: true).suffix(4),
            [.spaces, .defaultBrowser, .start, .more]
        )
    }

    func testSkipAndBackUseOneDesktopStep() {
        for connected in [false, true] {
            let path = Page.path(isConnected: connected, offersDefaultBrowser: true)
            let desktop: Page = connected ? .spaces : .fork
            for page in [Page.search, .privacy, .archive] {
                XCTAssertEqual(page.skipTarget(in: path), desktop)
            }
            XCTAssertEqual(path.count, 8)
            XCTAssertEqual(path.firstIndex(of: desktop), 4)
            XCTAssertEqual(path[3], .archive)
            XCTAssertEqual(Page.start.skipTarget(in: path), .more)
        }
    }

    func testSignInReplacesTheQuestionAndExpiryKeepsContinueWorking() {
        let page = Page.fork.resolved(isConnected: true)
        XCTAssertEqual(page, .spaces)
        XCTAssertEqual(page.resolved(isConnected: false), .spaces)
        let expired = Page.path(isConnected: false, offersDefaultBrowser: false, current: page)
        XCTAssertEqual(expired.suffix(4), [.archive, .spaces, .start, .more])
        let after = Page.path(isConnected: false, offersDefaultBrowser: false, current: .start)
        XCTAssertEqual(after.suffix(4), [.archive, .fork, .start, .more])
    }

    func testTheDefaultBrowserIsNotAskedForAgain() {
        for isConnected in [false, true] {
            let pages = Page.path(isConnected: isConnected, offersDefaultBrowser: false)
            XCTAssertFalse(pages.contains(.defaultBrowser))
            XCTAssertEqual(
                Page.path(isConnected: isConnected, offersDefaultBrowser: true).filter { $0 != .defaultBrowser },
                pages
            )
        }
    }
}
