import XCTest
@testable import ZenCompanion

final class TabLayoutPinchTests: XCTestCase {
    func testTheCardsFollowTheFingersOneToOneTowardTheOtherLayout() {
        XCTAssertEqual(TabLayoutPinch.zoom(from: .appSwitcher, magnification: 0.8), 0.8)
        XCTAssertEqual(TabLayoutPinch.zoom(from: .grid, magnification: 1.25), 1.25)
    }

    func testTheWrongWayGivesOnlyALittleAndNeverSnaps() {
        XCTAssertLessThan(TabLayoutPinch.zoom(from: .appSwitcher, magnification: 3), 1.1)
        XCTAssertGreaterThan(TabLayoutPinch.zoom(from: .grid, magnification: 0.1), 0.9)
        XCTAssertFalse(TabLayoutPinch.snaps(from: .appSwitcher, magnification: 3))
        XCTAssertFalse(TabLayoutPinch.snaps(from: .grid, magnification: 0.1))
        XCTAssertFalse(TabLayoutPinch.snapsOnRelease(from: .grid, magnification: 0.7, velocity: 9))
    }

    func testItTakesARealPinchToSnap() {
        XCTAssertFalse(TabLayoutPinch.snaps(from: .appSwitcher, magnification: 0.8))
        XCTAssertTrue(TabLayoutPinch.snaps(from: .appSwitcher, magnification: 0.65))
        XCTAssertFalse(TabLayoutPinch.snaps(from: .grid, magnification: 1.25))
        XCTAssertTrue(TabLayoutPinch.snaps(from: .grid, magnification: 1.45))
    }

    func testAQuickShortPinchSnapsAndASlowOneComesBack() {
        XCTAssertTrue(TabLayoutPinch.snapsOnRelease(from: .appSwitcher, magnification: 0.82, velocity: -2))
        XCTAssertFalse(TabLayoutPinch.snapsOnRelease(from: .appSwitcher, magnification: 0.82, velocity: -0.1))
        XCTAssertFalse(TabLayoutPinch.snapsOnRelease(from: .appSwitcher, magnification: 0.97, velocity: -9))
        XCTAssertFalse(TabLayoutPinch.snapsOnRelease(from: .grid, magnification: 1.3, velocity: -2))
    }

    func testCellsOffScreenCarryOnTheRhythmOfTheMeasuredOnes() {
        let grid = PageGridGeometry(width: 402)
        let plain = grid.slots(count: 6, known: [:])
        let scrolled = plain.map { $0.offsetBy(dx: 0, dy: -300) }
        let slots = grid.slots(count: 6, known: [2: scrolled[2], 3: scrolled[3]])
        for (slot, expected) in zip(slots, scrolled) {
            XCTAssertEqual(slot.minX, expected.minX, accuracy: 0.01)
            XCTAssertEqual(slot.minY, expected.minY, accuracy: 0.01)
        }
        XCTAssertEqual(plain[1].maxX, 402 - PageGridGeometry.margin, accuracy: 0.01)
    }

    func testALowSidewaysSplitCellMovesTheRowsBelowIt() {
        let grid = PageGridGeometry(width: 402)
        let usual = PageGridGeometry.aspect
        let plain = grid.slots(count: 5, known: [:])
        // Alone in its row it makes the row lower; beside a page it does not.
        let slots = grid.slots(count: 5, known: [:], aspects: [2, 2, 2, usual, usual])
        XCTAssertEqual(slots[0].height, plain[0].width / 2, accuracy: 0.01)
        XCTAssertEqual(slots[2].minY - slots[0].minY, plain[2].minY - plain[0].minY - (plain[0].height - slots[0].height), accuracy: 0.01)
        XCTAssertEqual(slots[4].minY - slots[2].minY, plain[4].minY - plain[2].minY, accuracy: 0.01)
        // The same from rows measured further down.
        let known = grid.slots(count: 5, known: [3: slots[3], 4: slots[4]], aspects: [2, 2, 2, usual, usual])
        XCTAssertEqual(known[0].minY, slots[0].minY, accuracy: 0.01)
    }

    func testTheGridCentresTheCardAndStopsAtItsEnds() {
        func offset(_ y: CGFloat) -> CGFloat {
            PageGridGeometry.offset(
                centering: CGRect(x: 0, y: y, width: 100, height: 200), in: 0...500, viewHeight: 800
            )
        }
        XCTAssertEqual(offset(600), 300)
        XCTAssertEqual(offset(100), 0)
        XCTAssertEqual(offset(2000), 500)
    }

    func testTheCardNearestTheFingersIsPicked() {
        let slots = PageGridGeometry(width: 402).slots(count: 3, known: [:])
        XCTAssertEqual(PageGridGeometry.nearest(to: CGPoint(x: slots[1].midX, y: slots[1].midY), in: slots), 1)
        XCTAssertEqual(PageGridGeometry.nearest(to: CGPoint(x: 60, y: 5000), in: slots), 2)
        XCTAssertNil(PageGridGeometry.nearest(to: .zero, in: []))
    }

    func testOnlyASwipeBesideTheCardsIsTheSpaces() {
        let slots = PageGridGeometry(width: 402).slots(count: 3, known: [:])
        XCTAssertTrue(PageGridGeometry.isOnCard(CGPoint(x: slots[0].midX, y: slots[0].midY), cells: slots))
        // The name under the picture is the card too.
        XCTAssertTrue(PageGridGeometry.isOnCard(CGPoint(x: slots[0].midX, y: slots[0].maxY + 12), cells: slots))
        // Between the columns, in the margin, and in the empty last cell.
        XCTAssertFalse(PageGridGeometry.isOnCard(CGPoint(x: 201, y: slots[0].midY), cells: slots))
        XCTAssertFalse(PageGridGeometry.isOnCard(CGPoint(x: 395, y: slots[0].midY), cells: slots))
        XCTAssertFalse(PageGridGeometry.isOnCard(CGPoint(x: slots[1].midX, y: slots[2].midY), cells: slots))
    }

    func testACardBesideTheEdgeClosesWithAShorterSwipeThatWay() {
        let right = CGRect(x: 205, y: 100, width: 180, height: 240)
        let left = CGRect(x: 8, y: 100, width: 180, height: 240)
        let full = 393 * 0.3
        XCTAssertEqual(GridCardThrow.distance(cell: right, startX: 300, toLeft: false, screenWidth: 393), 65.1, accuracy: 0.01)
        XCTAssertEqual(GridCardThrow.distance(cell: left, startX: 90, toLeft: true, screenWidth: 393), 63, accuracy: 0.01)
        XCTAssertEqual(GridCardThrow.distance(cell: left, startX: 90, toLeft: false, screenWidth: 393), full, accuracy: 0.01)
        XCTAssertEqual(GridCardThrow.distance(cell: right, startX: 380, toLeft: false, screenWidth: 393), 40)
    }
}
