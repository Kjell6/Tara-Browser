import SwiftUI
import UIKit

/// Settings → Page Menu: the browser's page menu itself, to look at first. The
/// pencil makes every entry draggable to where it should stand. Plus and minus move an entry between the
/// menu's first page and Site Settings, or out of sight. What an entry may do
/// and where a finger points is `PageMenuLayout`'s and
/// `PageMenuEditorGeometry`'s; this only draws it.
struct PageMenuSettingsPage: View {
    @Bindable var model: SettingsModel
    let names: PageMenuNames
    let scheme: ColorScheme

    /// An entry in the hand, and where the finger is on the page.
    private struct Drag {
        let item: PageMenuItem
        /// How far along the entry it was taken, 0 to 1: the card keeps that
        /// spot under the finger.
        let grip: CGFloat
        var point: CGPoint
    }

    /// Whether the menu can be changed. It stays where it is; the controls and
    /// what is not in it come and go around it.
    @State private var isEditing = false
    @State private var drag: Drag?
    /// Why the entry in the hand cannot go where the finger is.
    @State private var refusal: PageMenuLayout.Refusal?
    @State private var width: CGFloat = 0
    /// Whether the list of extensions under Not Shown is open.
    @State private var listsExtensions = false
    /// The heights grow with the text, like the menu's own.
    @ScaledMetric(relativeTo: .body) private var textScale: CGFloat = 1
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var motion: Animation { reduceMotion ? .easeOut(duration: 0.12) : .snappy(duration: 0.26) }

    private var geometry: PageMenuEditorGeometry { geometry(model.pageMenuLayout) }

    private func geometry(_ layout: PageMenuLayout) -> PageMenuEditorGeometry {
        var metrics = PageMenuEditorGeometry.Metrics()
        let scale = max(1, textScale)
        metrics.rowHeight *= scale
        metrics.wideTileHeight *= scale
        metrics.tileHeight *= scale
        metrics.captionHeight *= scale
        metrics.hintHeight *= scale
        metrics.addressHeight *= scale
        return PageMenuEditorGeometry(
            layout: layout, extensions: installed, listsExtensions: listsExtensions,
            isEditing: isEditing, width: width, metrics: metrics
        )
    }

    private var installed: [String] { BrowserExtensions.installed.map(\.id) }

    var body: some View {
        SettingsSubpage(title: "Page Menu", scheme: scheme) {
            menu
            if isEditing { resetButton }
        }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                ToolbarIconButton(
                    systemName: isEditing ? "checkmark" : "pencil",
                    accessibilityKey: isEditing ? "common.done" : "Edit"
                ) {
                    withAnimation(motion) { isEditing.toggle() }
                }
            }
        }
        .onChange(of: installed, initial: true) {
            if BrowserExtensions.knowsInstalled { model.pageMenuLayout.keepExtensions(installed) }
        }
        .task(id: installed) { await BrowserExtensions.loadIcons() }
    }

    private var resetButton: some View {
        Button {
            withAnimation(motion) { model.pageMenuLayout = .standard }
        } label: {
            Text(verbatim: "Reset to Default")
                .zenFont(16, weight: .medium, design: .rounded)
                .foregroundStyle(Palette.ink(scheme))
                .frame(maxWidth: .infinity, minHeight: ListRowMetrics.minHeight)
                .contentShape(Rectangle())
        }
        .buttonStyle(PressedButtonStyle())
        .groupedCard(scheme)
        .disabled(model.pageMenuLayout == .standard)
        .opacity(model.pageMenuLayout == .standard ? 0.5 : 1)
        .transition(.opacity)
    }

    // MARK: The menu

    private var menu: some View {
        let geometry = geometry
        let layout = model.pageMenuLayout
        return ZStack(alignment: .topLeading) {
            PageMenuDragSurface(
                canLift: { point in lift(at: point) },
                onLift: { item, point in
                    AppServices.haptics.mediumImpact()
                    withAnimation(motion) { drag = Drag(item: item, grip: grip(of: item, at: point), point: point) }
                },
                onMove: { point in dragMoved(to: point) },
                onEnd: {
                    refusal = nil
                    withAnimation(motion) { drag = nil }
                }
            )

            ForEach(Array(geometry.sheets.enumerated()), id: \.offset) { _, frame in
                RoundedRectangle(cornerRadius: 30, style: .continuous)
                    .fill(Palette.cell(scheme))
                    .placed(frame)
            }
            ForEach(geometry.cards) { card in
                if !card.zone.isTiles {
                    cardFace(card)
                }
            }
            ForEach(Array(geometry.captions.enumerated()), id: \.offset) { index, top in
                caption(index).offset(x: 4, y: top)
            }
            if let address = geometry.address {
                addressRow.placed(address)
            }
            // One flat list: an entry stays the same view while it moves from
            // a card to the tiles, so it glides there.
            ForEach(PageMenuItem.allCases + installed.map(PageMenuItem.webExtension)) { item in
                if let frame = geometry.items[item] {
                    entry(item, at: layout.place(of: item))
                        .placed(frame)
                        .zIndex(drag?.item == item ? 0 : 1)
                        .accessibilitySortPriority(-Double(frame.minY * 10 + frame.minX / 100))
                }
            }
            if let row = geometry.extensionsRow {
                extensionsRow(count: geometry.restingExtensions.count, isFirst: layout.items(.hidden).isEmpty)
                    .placed(row)
                    .accessibilitySortPriority(-Double(row.minY * 10))
            }
            if let drag { hand(drag) }
        }
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .frame(height: geometry.height)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .opacity(width == 0 ? 0 : 1)
    }

    @ViewBuilder
    private func cardFace(_ card: PageMenuEditorGeometry.Card) -> some View {
        Color.clear
            .overlay {
                if card.isEmpty {
                    Text(verbatim: card.zone == .hidden
                        ? "Items you remove appear here."
                        : card.zone == .site ? "Everything is in the menu above." : "Drag an item here.")
                        .zenFont(14, design: .rounded)
                        .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .padding(.horizontal, 14)
                }
            }
            .menuCard(scheme)
            .placed(card.frame)
    }

    /// Over the menu, which menu this is; over the others, what they hold.
    private func caption(_ index: Int) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            if index == 0 {
                Text("Opens with \(Image(systemName: "ellipsis")) in the browser")
                    .zenFont(15, weight: .medium, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.8))
                    .accessibilityLabel(Text(verbatim: "Opens with the More button in the browser"))
            } else {
                Text(verbatim: index == 1 ? "Site Settings" : "Not Shown")
                    .zenFont(15, weight: .semibold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.8))
                    .accessibilityAddTraits(.isHeader)
            }
            if index == 1 {
                Text(verbatim: "Tap + to move an item to the menu above.")
                    .zenFont(13, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.65))
            }
        }
        .lineLimit(1)
    }

    /// The menu's own last row. It is always there and always last.
    private var addressRow: some View {
        HStack {
            Image(systemName: "chevron.backward")
            Spacer()
            Text(verbatim: "example.com")
                .zenFont(16, weight: .medium, design: .rounded)
            Spacer()
            Image(systemName: "arrow.clockwise")
        }
        .font(.system(size: 16, weight: .semibold))
        .foregroundStyle(Palette.ink(scheme).opacity(0.55))
        .padding(.horizontal, 18)
        .frame(maxHeight: .infinity)
        .background(Palette.ink(scheme).opacity(0.05), in: Capsule())
        .accessibilityHidden(true)
    }

    // MARK: An entry

    private func entry(_ item: PageMenuItem, at place: PageMenuLayout.Place) -> some View {
        Group {
            if place.zone.isTiles {
                tile(item, wide: PageMenuLayout.tilesAreWide(model.pageMenuLayout.items(place.zone).count))
            } else {
                row(item, at: place)
            }
        }
        // The place it would take stays visible under the finger.
        .opacity(drag?.item == item ? 0.25 : 1)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(names.title(item))
        .accessibilityValue(Text(verbatim: Self.name(of: place.zone) + (isOff(item) ? ", Off" : "")))
        .accessibilityActions {
            if isEditing {
                Button("Move Up") { change { $0.step(item, by: -1) } }
                Button("Move Down") { change { $0.step(item, by: 1) } }
                if place.zone == .site || place.zone == .hidden {
                    Button("Add to Main Menu") { change { $0.add(item) } }
                } else if model.pageMenuLayout.canRemove(item) {
                    Button("Remove from Main Menu") { change { $0.remove(item) } }
                }
            }
        }
    }

    private static func name(of zone: PageMenuLayout.Zone) -> String {
        switch zone {
        case .top: "Top tiles"
        case .main: "Main Menu"
        case .bottom: "Bottom tiles"
        case .site: "Site Settings"
        case .hidden: "Not Shown"
        }
    }

    private func row(_ item: PageMenuItem, at place: PageMenuLayout.Place) -> some View {
        HStack(spacing: 10) {
            badge(item, in: place.zone)
                .frame(width: 26)
                .padding(.leading, isResting(item) ? Self.listInset : 0)
            PageMenuIcon(item: item, names: names)
            names.title(item)
                .zenFont(16, weight: .medium, design: .rounded)
                .lineLimit(1)
                .minimumScaleFactor(item.shrinks(to: 0.7))
            Spacer(minLength: 6)
            if isOff(item) {
                // It has a place, but shows in the menu only while it is on.
                Text(verbatim: "Off")
                    .zenFont(15, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.7))
            }
            if isEditing {
                Image(systemName: "line.3.horizontal")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.5))
                    .transition(.opacity)
            }
        }
        .foregroundStyle(Palette.ink(scheme))
        .padding(.horizontal, 14)
        .frame(maxHeight: .infinity)
        .overlay(alignment: .top) {
            if place.index > 0 || isResting(item) { divider(inset: isResting(item) ? Self.listInset : 0) }
        }
    }

    private func divider(inset: CGFloat = 0) -> some View {
        Rectangle()
            .fill(Palette.ink(scheme).opacity(0.08))
            .frame(height: 0.5)
            .padding(.leading, 50 + inset)
            .padding(.trailing, 14)
    }

    /// How far the extensions stand in from the row that lists them.
    private static let listInset: CGFloat = 8

    private func isOff(_ item: PageMenuItem) -> Bool {
        if case .webExtension(let id) = item { return !BrowserExtensions.isRunning(id) }
        return false
    }

    /// An extension without a place, in the list under Not Shown.
    private func isResting(_ item: PageMenuItem) -> Bool {
        item.isExtension && model.pageMenuLayout.place(of: item).zone == .hidden
    }

    /// Opens the list of extensions that have no place in the menu: its arrow
    /// stands where the other rows have their plus.
    private func extensionsRow(count: Int, isFirst: Bool) -> some View {
        Button {
            withAnimation(motion) { listsExtensions.toggle() }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: "chevron.right")
                    .font(.system(size: 14, weight: .bold))
                    .rotationEffect(.degrees(listsExtensions ? 90 : 0))
                    .frame(width: 26)
                PageMenuIcon(item: .extensions, names: names)
                Text(verbatim: "Your Extensions")
                    .zenFont(16, weight: .medium, design: .rounded)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                Spacer(minLength: 6)
                Text(verbatim: "\(count)")
                    .zenFont(16, weight: .medium, design: .rounded)
                    .monospacedDigit()
                    .foregroundStyle(Palette.ink(scheme).opacity(0.7))
            }
            .foregroundStyle(Palette.ink(scheme))
            .padding(.horizontal, 14)
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .overlay(alignment: .top) { if !isFirst { divider() } }
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel(Text(verbatim: "Your Extensions, \(count)"))
        .accessibilityValue(Text(verbatim: listsExtensions ? "Expanded" : "Collapsed"))
        .accessibilityAction { withAnimation(motion) { listsExtensions.toggle() } }
    }

    private func tile(_ item: PageMenuItem, wide: Bool) -> some View {
        PageMenuTileLabel(item: item, names: names, wide: wide, tint: Palette.ink(scheme).opacity(wide ? 1 : 0.85))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .menuCard(scheme)
            .overlay(alignment: .topLeading) {
                badge(item, in: .top)
                    .background(Palette.cell(scheme), in: Circle().inset(by: 8))
                    .offset(x: -Self.badgeSide / 2 + 8, y: -Self.badgeSide / 2 + 6)
            }
    }

    private static let badgeSide: CGFloat = 36

    /// Plus or minus. Nothing where the entry has to stay, or while the menu is
    /// only looked at.
    @ViewBuilder
    private func badge(_ item: PageMenuItem, in zone: PageMenuLayout.Zone) -> some View {
        let adds = zone == .site || zone == .hidden
        if isEditing, adds || model.pageMenuLayout.canRemove(item) {
            Button {
                AppServices.haptics.selectionChanged()
                change { if adds { $0.add(item) } else { $0.remove(item) } }
            } label: {
                Image(systemName: adds ? "plus.circle.fill" : "minus.circle.fill")
                    .symbolRenderingMode(.palette)
                    .foregroundStyle(.white, adds ? Color(uiColor: .systemGreen) : Palette.destructive)
                    .font(.system(size: 20))
                    .frame(width: Self.badgeSide, height: Self.badgeSide)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .transition(.scale(scale: 0.4).combined(with: .opacity))
        }
    }

    // MARK: Dragging

    /// The entry as it is carried: a flat card like a held bookmark's, a
    /// little smaller than the row. Over it, why it cannot be dropped there.
    private func hand(_ drag: Drag) -> some View {
        let height = 40 * max(1, textScale)
        let side = max(0, width - 84)
        let left = min(max(drag.point.x - side * drag.grip, 0), max(0, width - side))
        return HStack(spacing: 10) {
            PageMenuIcon(item: drag.item, names: names)
            names.title(drag.item)
                .zenFont(16, weight: .medium, design: .rounded)
                .lineLimit(1)
                .minimumScaleFactor(drag.item.shrinks(to: 0.7))
            Spacer(minLength: 0)
        }
        .foregroundStyle(Palette.ink(scheme))
        .padding(.horizontal, 14)
        .frame(width: side, height: height)
        .background {
            // Opaque, as rows pass under it: white in Light, and in Dark a step
            // lighter than the rows.
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(Palette.cell(scheme))
                .overlay {
                    RoundedRectangle(cornerRadius: 14, style: .continuous).fill(.white.opacity(0.14))
                }
        }
        .compositingGroup()
        .shadow(color: .black.opacity(0.16), radius: 7, y: 3)
        .overlay(alignment: .top) {
            if let refusal {
                Text(verbatim: Self.reason(refusal))
                    .zenFont(14, weight: .semibold, design: .rounded)
                    .foregroundStyle(Palette.onInk(scheme))
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Palette.ink(scheme), in: Capsule())
                    .alignmentGuide(.top) { $0[.bottom] + 8 }
            }
        }
        .offset(x: left, y: drag.point.y - height / 2)
        .zIndex(10)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .transition(.opacity)
        // Under the finger at once; only the entries around it move softly.
        .transaction { $0.animation = nil }
    }

    private func grip(of item: PageMenuItem, at point: CGPoint) -> CGFloat {
        guard let frame = geometry.items[item], frame.width > 0 else { return 0.5 }
        return min(max((point.x - frame.minX) / frame.width, 0.06), 0.94)
    }

    private static func reason(_ refusal: PageMenuLayout.Refusal) -> String {
        switch refusal {
        case .staysInMenu: "Site Settings stays in the menu"
        case .needsRow: "This item needs a full row"
        case .full(let limit): "At most \(limit) tiles here"
        }
    }

    /// What a touch there picks up, and after how long a hold. Even the handle
    /// needs a moment: it is where the thumb lands to scroll.
    private func lift(at point: CGPoint) -> (item: PageMenuItem, hold: TimeInterval)? {
        let handleHold = 0.15, entryHold = 0.3
        guard isEditing, let (item, frame) = geometry.items.first(where: { $0.value.contains(point) }) else { return nil }
        let zone = model.pageMenuLayout.place(of: item).zone
        if zone.isTiles {
            // The minus sits on the corner.
            let onBadge = point.x < frame.minX + 24 && point.y < frame.minY + 22
            return onBadge && model.pageMenuLayout.canRemove(item) ? nil : (item, entryHold)
        }
        if point.x < frame.minX + 46 + (isResting(item) ? Self.listInset : 0) { return nil }
        return (item, point.x > frame.maxX - 52 ? handleHold : entryHold)
    }

    private func dragMoved(to point: CGPoint) {
        guard let item = drag?.item else { return }
        drag?.point = point
        switch geometry.target(for: item, at: point) {
        case .place(let place):
            refusal = nil
            change { $0.move(item, to: place) }
        case .refused(let reason): refusal = reason
        case nil: refusal = nil
        }
    }

    private func change(_ edit: (inout PageMenuLayout) -> Void) {
        var layout = model.pageMenuLayout
        edit(&layout)
        guard layout != model.pageMenuLayout else { return }
        if drag != nil { AppServices.haptics.selectionChanged() }
        withAnimation(motion) { model.pageMenuLayout = layout }
    }
}

private extension View {
    func placed(_ frame: CGRect) -> some View {
        self.frame(width: max(0, frame.width), height: max(0, frame.height))
            .offset(x: frame.minX, y: frame.minY)
    }
}

// MARK: - The finger

/// Picks entries up. The recognizer sits on the page's scroll view, where the
/// system settles by itself whether a touch drags or scrolls, and it keeps the
/// finger while the entries under it change places. Near the screen's top or
/// bottom edge the page scrolls along.
private struct PageMenuDragSurface: UIViewRepresentable {
    let canLift: (CGPoint) -> (item: PageMenuItem, hold: TimeInterval)?
    let onLift: (PageMenuItem, CGPoint) -> Void
    let onMove: (CGPoint) -> Void
    let onEnd: () -> Void

    func makeUIView(context: Context) -> Surface { Surface() }

    func updateUIView(_ view: Surface, context: Context) { view.surface = self }

    static func dismantleUIView(_ view: Surface, coordinator: ()) { view.detach() }

    final class Surface: UIView, UIGestureRecognizerDelegate {
        var surface: PageMenuDragSurface?
        private weak var scrollView: UIScrollView?
        private var item: PageMenuItem?
        private var link: CADisplayLink?
        private lazy var press: UILongPressGestureRecognizer = {
            let press = UILongPressGestureRecognizer(target: self, action: #selector(pressed))
            press.delegate = self
            return press
        }()

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil else { return detach() }
            var view = superview
            while let current = view, !(current is UIScrollView) { view = current.superview }
            guard let found = view as? UIScrollView, found !== scrollView else { return }
            detach()
            scrollView = found
            found.addGestureRecognizer(press)
        }

        func detach() {
            finish()
            scrollView?.removeGestureRecognizer(press)
            scrollView = nil
        }

        func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard item == nil, let lift = surface?.canLift(touch.location(in: self)) else { return false }
            press.minimumPressDuration = lift.hold
            return true
        }

        @objc private func pressed() {
            switch press.state {
            case .began:
                // Where the touch went down decides, not where it drifted to.
                let point = press.location(in: self)
                guard let lift = surface?.canLift(point) else { return }
                item = lift.item
                surface?.onLift(lift.item, point)
                let link = CADisplayLink(target: self, selector: #selector(scrollAtEdge))
                link.add(to: .main, forMode: .common)
                self.link = link
            case .changed:
                if item != nil { surface?.onMove(press.location(in: self)) }
            default:
                finish()
            }
        }

        private func finish() {
            link?.invalidate()
            link = nil
            guard item != nil else { return }
            item = nil
            surface?.onEnd()
        }

        @objc private func scrollAtEdge(_ link: CADisplayLink) {
            guard item != nil, let scrollView else { return }
            let visible = scrollView.bounds.inset(by: scrollView.adjustedContentInset)
            let y = press.location(in: scrollView).y
            let zone: CGFloat = 70
            let depth: CGFloat
            if y < visible.minY + zone {
                depth = max(-1, (y - visible.minY - zone) / zone)
            } else if y > visible.maxY - zone {
                depth = min(1, (y - visible.maxY + zone) / zone)
            } else {
                return
            }
            let top = -scrollView.adjustedContentInset.top
            let bottom = max(top, scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height)
            let step = depth * 620 * CGFloat(link.targetTimestamp - link.timestamp)
            let next = min(max(scrollView.contentOffset.y + step, top), bottom)
            guard next != scrollView.contentOffset.y else { return }
            scrollView.contentOffset.y = next
            surface?.onMove(press.location(in: self))
        }
    }
}
