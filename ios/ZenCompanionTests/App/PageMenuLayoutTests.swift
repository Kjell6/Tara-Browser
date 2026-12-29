import XCTest
@testable import ZenCompanion

final class PageMenuLayoutTests: XCTestCase {
    private let everything = Set(PageMenuItem.allCases)
    /// What stands under Not Shown from the start.
    private let extras: [PageMenuItem] = [.sendToDevice, .pinOther, .tabGroup, .forceDark, .history, .print]

    private func all(_ layout: PageMenuLayout) -> [PageMenuItem] {
        PageMenuLayout.Zone.allCases.flatMap { layout.items($0) }
    }

    func testStandardHoldsEveryEntryOnceAndSurvivesStoring() {
        XCTAssertEqual(all(.standard).count, everything.count)
        XCTAssertEqual(Set(all(.standard)), everything)
        XCTAssertEqual(PageMenuLayout(stored: nil), .standard)
        XCTAssertEqual(PageMenuLayout(stored: PageMenuLayout.standard.stored), .standard)
    }

    func testMinusSendsPageEntriesToSiteSettingsAndHidesTheRest() {
        var layout = PageMenuLayout.standard
        for item in [PageMenuItem.translatePage, .pageZoom, .reader, .desktopSite] { layout.remove(item) }
        XCTAssertEqual(layout.groups(.site), [
            [.blockAds, .cookieBanners], [.translateSite], [.desktopSite, .pageZoom], [.reader, .translatePage]
        ])
        for item in [PageMenuItem.keepOpen, .splitView, .pin, .save, .downloads, .extensions] { layout.remove(item) }
        XCTAssertEqual(layout.items(.hidden), extras + [.keepOpen, .splitView, .pin, .save, .downloads, .extensions])
        XCTAssertEqual(layout.groups(.main), [[.siteSettings]])
        layout.remove(.siteSettings)
        XCTAssertEqual(layout.groups(.main), [[.siteSettings]])
        XCTAssertEqual(PageMenuLayout(stored: layout.stored), layout)
    }

    func testPlusPutsSiteEntriesUnderSiteSettingsAndOthersBackHome() {
        var layout = PageMenuLayout.standard
        layout.add(.blockAds)
        layout.add(.cookieBanners)
        XCTAssertEqual(layout.groups(.main)[0], [.siteSettings, .blockAds, .cookieBanners, .desktopSite, .pageZoom])
        layout.remove(.cookieBanners)
        layout.remove(.blockAds)
        XCTAssertEqual(layout, .standard)
        layout.remove(.share)
        layout.remove(.splitView)
        layout.remove(.downloads)
        layout.add(.downloads)
        layout.add(.splitView)
        layout.add(.share)
        XCTAssertEqual(layout, .standard)
    }

    /// Extras start out of sight, for new and for older menus, and the plus
    /// brings one to the end of the rows.
    func testAnExtraStartsHiddenAndThePlusBringsIt() {
        XCTAssertEqual(PageMenuLayout.standard.items(.hidden), extras)
        let older = PageMenuLayout(stored: "top:;main:site_settings/reader;hidden:pin")
        XCTAssertEqual(older.items(.hidden), [.pin] + extras)
        var layout = PageMenuLayout.standard
        for extra in extras {
            layout.add(extra)
            XCTAssertEqual(layout.groups(.main).last, [.keepOpen, .splitView, extra])
            layout.remove(extra)
            XCTAssertEqual(layout, .standard)
        }
    }

    /// Pin follows the choice in Settings. A reader who shows both ways, or
    /// only the other one, keeps what they see when that choice changes.
    func testChangingHowTabsAreSavedKeepsWhatTheReaderChose() {
        var layout = PageMenuLayout.standard
        layout.saveKindChanged()
        XCTAssertEqual(layout, .standard)
        layout.move(.pinOther, to: .init(zone: .bottom, index: 0))
        layout.saveKindChanged()
        XCTAssertEqual(layout.items(.bottom), [.pin, .find, .share, .save, .pinOther])
        layout.remove(.pin)
        layout.saveKindChanged()
        XCTAssertEqual(layout.items(.bottom), [.find, .share, .save, .pin])
        XCTAssertEqual(layout.items(.hidden), extras)
    }

    func testTileLimitsAndRowOnlyEntries() {
        var layout = PageMenuLayout.standard
        XCTAssertEqual(layout.refusal(.pageZoom, to: .bottom), .needsRow(.pageZoom))
        XCTAssertEqual(layout.refusal(.reader, to: .top), .full(2))
        for item in [PageMenuItem.reader, .translatePage, .keepOpen, .splitView] {
            layout.move(item, to: .init(zone: .bottom))
        }
        XCTAssertEqual(layout.items(.bottom).count, 8)
        XCTAssertEqual(layout.refusal(.desktopSite, to: .bottom), .full(8))
        for item in [PageMenuItem.reader, .translatePage, .keepOpen, .splitView, .find, .share] { layout.remove(item) }
        XCTAssertEqual(layout.items(.bottom), [.save, .pin])
        XCTAssertFalse(layout.canRemove(.pin))
        XCTAssertEqual(layout.refusal(.pin, to: .main), .tooFew(2))
        XCTAssertEqual((1...8).map(PageMenuLayout.tileRows), [[1], [2], [3], [4], [2, 3], [3, 3], [3, 4], [4, 4]])
    }

    func testDamagedAndOlderStoredLayoutsKeepEveryEntry() {
        for stored in [
            "nonsense", "main:reader,reader/reader", "top:page_zoom,find,share,save;hidden:site_settings",
            "bottom:find;site:site_settings;main:", "main:reader;main:reader,find", PageMenuLayout.standard.stored + ";future:x"
        ] {
            let layout = PageMenuLayout(stored: stored)
            XCTAssertEqual(all(layout).count, everything.count, stored)
            XCTAssertEqual(Set(all(layout)), everything, stored)
        }
        // An entry an update brings goes beside its neighbour.
        let older = PageMenuLayout.standard.stored.replacingOccurrences(of: ",translate_page", with: "")
        XCTAssertEqual(PageMenuLayout(stored: older), .standard)
    }

    /// Stored by the first version with this setting. It has to read the same
    /// for ever: a stored name that changes would throw the entry back to its
    /// default place for everyone who moved it.
    func testAMenuStoredByTheFirstVersionStillReadsTheSame() {
        let layout = PageMenuLayout(stored:
            "top:reader;main:block_ads,site_settings/share,page_zoom,cookie_banners;"
                + "bottom:split_view,pin,desktop_site,downloads,find;site:translate_page/translate_site;"
                + "hidden:keep_open,save,extensions")
        XCTAssertEqual(layout.items(.top).first, .reader)
        XCTAssertEqual(Array(layout.groups(.main).prefix(2)), [
            [.blockAds, .siteSettings], [.share, .pageZoom, .cookieBanners]
        ])
        XCTAssertEqual(layout.items(.bottom).prefix(5), [.splitView, .pin, .desktopSite, .downloads, .find])
        XCTAssertEqual(Array(layout.groups(.site).prefix(2)), [[.translatePage], [.translateSite]])
        XCTAssertEqual(layout.items(.hidden).prefix(3), [.keepOpen, .save, .extensions])
    }

    /// An update brings a control to a menu that was rearranged beyond
    /// recognition: it is there, once, where the standard layout has it, and
    /// nothing else moved. Every entry plays the new one, so this holds for
    /// the next one too.
    func testANewControlJoinsAnyRearrangedMenuWithoutMovingAnything() {
        var random = SystemRandomNumberGenerator()
        for _ in 0..<400 {
            var layout = PageMenuLayout.standard
            for _ in 0..<60 { shuffle(&layout, using: &random) }
            XCTAssertEqual(PageMenuLayout(stored: layout.stored), layout, layout.stored)
            for item in PageMenuItem.allCases {
                let before = stored(layout, without: item)
                let after = PageMenuLayout(stored: before)
                XCTAssertEqual(all(after).filter { $0 == item }.count, 1, before)
                XCTAssertEqual(stored(after, without: item), before, "\(item) moved something")
                let home = PageMenuLayout.standard.place(of: item).zone
                let zone = after.place(of: item).zone
                let limit = home == .top ? PageMenuLayout.topLimit : PageMenuLayout.bottomLimit
                let full = home.isTiles && layout.items(home).filter { $0 != item }.count >= limit
                XCTAssertEqual(zone, full ? .main : home, before)
            }
        }
    }

    private func shuffle(_ layout: inout PageMenuLayout, using random: inout SystemRandomNumberGenerator) {
        let item = PageMenuItem.allCases.randomElement(using: &random)!
        let zone = PageMenuLayout.Zone.allCases.randomElement(using: &random)!
        layout.move(item, to: .init(
            zone: zone, group: .random(in: 0...4, using: &random), index: .random(in: 0...8, using: &random),
            newGroup: zone.hasCards && Bool.random(using: &random)
        ))
    }

    /// What a version that never heard of `item` would have stored.
    private func stored(_ layout: PageMenuLayout, without item: PageMenuItem) -> String {
        PageMenuLayout.Zone.allCases.map { zone in
            zone.rawValue + ":" + layout.groups(zone)
                .map { $0.filter { $0 != item }.map(\.rawValue).joined(separator: ",") }
                .filter { !$0.isEmpty }.joined(separator: "/")
        }.joined(separator: ";")
    }

    func testStepReachesEveryAllowedZoneAndLosesNothing() {
        for item in PageMenuItem.allCases {
            for delta in [1, -1] {
                var layout = PageMenuLayout.standard
                for _ in 0..<60 {
                    layout.step(item, by: delta)
                    XCTAssertEqual(Set(all(layout)), everything)
                    XCTAssertEqual(all(layout).count, everything.count)
                }
            }
        }
    }

    /// A finger held still never makes the menu jump back and forth, wherever
    /// it is and whatever it holds.
    func testAHeldFingerSettles() {
        for item in PageMenuItem.allCases {
            for y in stride(from: CGFloat(0), to: 900, by: 3) {
                for x in [CGFloat(40), 180, 320] {
                    var layout = PageMenuLayout.standard
                    var seen: [PageMenuLayout] = [layout]
                    while case .place(let place)? = geometry(layout).target(for: item, at: CGPoint(x: x, y: y)) {
                        layout.move(item, to: place)
                        if layout == seen.last { break }
                        XCTAssertFalse(seen.contains(layout), "\(item) jumps at \(x), \(y)")
                        if seen.contains(layout) { break }
                        seen.append(layout)
                    }
                }
            }
        }
    }

    func testDropTargets() {
        let geometry = geometry(.standard)
        let reader = geometry.items[.reader]!
        XCTAssertEqual(
            geometry.target(for: .blockAds, at: CGPoint(x: 100, y: reader.midY - 5)),
            .place(.init(zone: .main, group: 1, index: 0))
        )
        XCTAssertEqual(
            geometry.target(for: .blockAds, at: CGPoint(x: 100, y: reader.minY - 4)),
            .place(.init(zone: .main, group: 1, newGroup: true))
        )
        let share = geometry.items[.share]!
        XCTAssertEqual(
            geometry.target(for: .reader, at: CGPoint(x: share.minX + 3, y: share.midY)),
            .place(.init(zone: .bottom, index: 1))
        )
        XCTAssertEqual(
            geometry.target(for: .pageZoom, at: CGPoint(x: share.midX, y: share.midY)), .refused(.needsRow(.pageZoom))
        )
        XCTAssertNil(geometry.target(for: .share, at: CGPoint(x: share.midX, y: share.midY)))
    }

    private func geometry(_ layout: PageMenuLayout) -> PageMenuEditorGeometry {
        PageMenuEditorGeometry(layout: layout, width: 370, metrics: .init())
    }
}
