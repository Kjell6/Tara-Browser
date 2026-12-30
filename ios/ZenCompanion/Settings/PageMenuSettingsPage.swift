import SwiftUI
import UIKit

/// Settings → Customize Controls: what the browser shows around a page, as two
/// pictures of the real thing. The toolbar has its styles under it, the page
/// menu a button that lets the menu grow out of its picture to be edited.
struct ToolbarMenuSettingsPage: View {
    static let title: LocalizedStringKey = "Customize Controls"

    @Bindable var model: SettingsModel
    let names: PageMenuNames
    let scheme: ColorScheme

    /// Where the menu stands in the picture and in the editor, on the screen.
    /// Not observed: scrolling changes both all the time, and only the start
    /// of a move reads them.
    private final class Places {
        var picture = CGRect.zero
        var editor = CGRect.zero
    }

    @State private var places = Places()
    /// The editor is over the page, also while it comes and goes.
    @State private var showsEditor = false
    @State private var isEditing = false
    /// 0 with the menu in its picture, 1 with it grown to the editor.
    @State private var growth: CGFloat = 0
    /// The ends of the move that runs.
    @State private var path = PageMenuGrowth.Path()
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let installed = BrowserExtensions.knowsInstalled ? BrowserExtensions.installed.map(\.id) : nil
        SettingsSubpage(title: isEditing ? "Edit Page Menu" : Self.title, scheme: scheme) {
            VStack(spacing: 40) {
                SettingsSection(title: "Toolbar", scheme: scheme) {
                    ToolbarStylePicker(mode: $model.browserControlsMode, scheme: scheme)
                }
                SettingsSection(title: "Page Menu", scheme: scheme) {
                    VStack(spacing: 14) {
                        PageMenuPicture(layout: model.pageMenuLayout, names: names, scheme: scheme) {
                            places.picture = $0
                        }
                        .contentShape(Rectangle())
                        .onTapGesture(perform: open)
                        editButton
                    }
                }
            }
        }
        .onChange(of: installed, initial: true) {
            if let installed { model.pageMenuLayout.keepExtensions(installed) }
        }
        .task(id: installed) { await BrowserExtensions.loadIcons() }
        .accessibilityHidden(showsEditor)
        .overlay {
            if showsEditor { editor }
        }
        .navigationBarBackButtonHidden(showsEditor)
        .toolbar {
            if isEditing {
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: close) {
                        Text("common.done")
                            .zenFont(16, weight: .semibold, design: .rounded)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var editButton: some View {
        let button = Button(action: open) {
            Text(verbatim: "Edit")
                .zenFont(16, weight: .semibold, design: .rounded)
                .foregroundStyle(Palette.onAccent(scheme))
                .frame(maxWidth: .infinity)
        }
        .controlSize(.large)
        .buttonBorderShape(.capsule)
        .tint(Palette.accent(scheme))
        .accessibilityLabel(Text(verbatim: "Edit Page Menu"))

        if #available(iOS 26.0, *) {
            button.buttonStyle(.glassProminent)
        } else {
            button.buttonStyle(.borderedProminent)
        }
    }

    private var editor: some View {
        ScrollView {
            PageMenuEditor(model: model, names: names, scheme: scheme, growth: growth, path: path) { frame in
                places.editor = frame
                // Laid out for the first time: now it is known where to grow to.
                if isEditing, growth == 0 { grow() }
            }
            .padding(.horizontal, 20)
            .padding(.top, 16)
            .padding(.bottom, 32)
        }
        .scrollClipDisabled()
        .scrollDisabled(!isEditing)
        .background {
            Palette.groupedBackground(scheme)
                .ignoresSafeArea()
                .modifier(GrowthFade(growth: growth, start: 0, end: 0.6))
        }
        .allowsHitTesting(isEditing)
    }

    // MARK: Growing

    private func open() {
        guard !showsEditor else { return }
        growth = 0
        showsEditor = true
        isEditing = true
    }

    private func grow() {
        path = currentPath
        withAnimation(reduceMotion ? .easeOut(duration: 0.15) : .timingCurve(0.2, 0.85, 0.2, 1, duration: 0.46)) {
            growth = 1
        }
    }

    /// Its own curve, not the opening one backwards: that would start slowly.
    private func close() {
        guard isEditing else { return }
        path = currentPath
        withAnimation(reduceMotion ? .easeOut(duration: 0.12) : .timingCurve(0.25, 0.9, 0.3, 1, duration: 0.3)) {
            growth = 0
            isEditing = false
        } completion: {
            if !isEditing { showsEditor = false }
        }
    }

    private var currentPath: PageMenuGrowth.Path {
        // With less motion the editor only fades in at its place.
        .init(picture: reduceMotion ? places.editor : places.picture, editor: places.editor)
    }
}

/// The menu on its way between its picture and the editor.
private struct PageMenuGrowth: ViewModifier, Animatable {
    struct Path: Equatable {
        var picture = CGRect.zero
        var editor = CGRect.zero
    }

    var growth: CGFloat
    let path: Path

    var animatableData: CGFloat {
        get { growth }
        set { growth = newValue }
    }

    func body(content: Content) -> some View {
        let left = 1 - growth
        let known = path.editor.width > 0 && path.editor.height > 0 && path.picture.width > 0
        let x = known ? path.picture.width / path.editor.width : 1
        let y = known ? path.picture.height / path.editor.height : 1
        content
            .scaleEffect(x: 1 + (x - 1) * left, y: 1 + (y - 1) * left, anchor: .topLeading)
            .offset(
                x: known ? (path.picture.minX - path.editor.minX) * left : 0,
                y: known ? (path.picture.minY - path.editor.minY) * left : 0
            )
            .opacity(min(1, max(0, growth / 0.3)))
    }
}

/// Comes in over a part of the growth: the page's ground at once, what the
/// menu does not show later, and the plus and minus last.
private struct GrowthFade: ViewModifier, Animatable {
    var growth: CGFloat
    let start: CGFloat
    let end: CGFloat
    var scale: CGFloat = 1

    var animatableData: CGFloat {
        get { growth }
        set { growth = newValue }
    }

    func body(content: Content) -> some View {
        let share = min(1, max(0, (growth - start) / (end - start)))
        content
            .scaleEffect(scale + (1 - scale) * share)
            .opacity(share)
    }
}

// MARK: - The toolbar

/// The browser's own controls over a piece of a page, in the picked style, and
/// the styles to pick from under the picture.
private struct ToolbarStylePicker: View {
    @Binding var mode: BrowserControlsMode
    let scheme: ColorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var selection

    private var motion: Animation { reduceMotion ? .easeOut(duration: 0.12) : .snappy(duration: 0.42, extraBounce: 0.05) }

    var body: some View {
        VStack(spacing: 14) {
            ToolbarPicture(mode: mode, scheme: scheme)
                .animation(motion, value: mode)
            switcher
        }
    }

    private var switcher: some View {
        HStack(spacing: 0) {
            ForEach(BrowserControlsMode.allCases) { option in
                Button {
                    AppServices.haptics.selectionChanged()
                    withAnimation(motion) { mode = option }
                } label: {
                    Text(option.title)
                        .zenFont(15, weight: .semibold, design: .rounded)
                        .foregroundStyle(Palette.ink(scheme))
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .frame(maxWidth: .infinity, minHeight: 38)
                        .background {
                            if mode == option {
                                Capsule()
                                    .fill(scheme == .dark ? Color.white.opacity(0.18) : .white)
                                    .matchedGeometryEffect(id: "selection", in: selection)
                            }
                        }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(mode == option ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Palette.ink(scheme).opacity(scheme == .dark ? 0.1 : 0.05), in: Capsule())
    }
}

/// The foot of a page with the real address bar and dock, only to look at. The
/// address is one bar in all three styles: it glides into the dock's row, and
/// from there shrinks to the plus.
private struct ToolbarPicture: View {
    let mode: BrowserControlsMode
    let scheme: ColorScheme
    @State private var barWidth: CGFloat = 0

    private static let side = MiniBrowserChromeMetrics.dockHeight
    private var ink: Color { Palette.ink(scheme) }

    var body: some View {
        ZStack(alignment: .bottom) {
            dock
            address
                .padding(.bottom, mode == .standard ? Self.side + MiniBrowserChromeMetrics.rowSpacing : 0)
        }
        .padding(.horizontal, 18)
        .padding(.bottom, 20)
        .frame(maxWidth: .infinity)
        .frame(height: 184, alignment: .bottom)
        .background(alignment: .top) { MockPageLines(widths: [0.46, 1, 0.88, 0.96, 0.72, 0.84, 0.62, 0.9, 0.7]) }
        .groupedCard(scheme)
        .clipShape(RoundedRectangle(cornerRadius: Palette.groupedCornerRadius, style: .continuous))
        .allowsHitTesting(false)
        .accessibilityElement(children: .ignore)
        .accessibilityHidden(true)
    }

    private var address: some View {
        let isPlus = mode == .minimal
        // The bar's plus is the tab switcher's, a little larger than the dock's.
        let plusScale = MiniBrowserChromeMetrics.newPageWidth / MiniBrowserChromeMetrics.overviewNewPageSize.width
        return BrowserNavigationBar(
            canGoBack: true, canGoForward: false, isLoading: false, progress: 0,
            addressText: "example.com", addressTitle: "", addressDimmed: false,
            width: $barWidth,
            onBack: {}, onForward: {}, onAddress: {}, onReload: {},
            splitPlace: mode == .standard ? nil : isPlus ? .newPage : .address
        )
        .scaleEffect(isPlus ? plusScale : 1)
        .overlay {
            plus
                .scaleEffect(isPlus ? 1 : 0.6)
                .blur(radius: isPlus ? 0 : 5)
                .opacity(isPlus ? 1 : 0)
        }
        .frame(height: Self.side)
    }

    private var plus: some View {
        Image(systemName: "plus")
            .font(.system(size: 19, weight: .semibold))
            .foregroundStyle(ink)
    }

    private var dock: some View {
        HStack(spacing: 0) {
            PageCountBadge(count: 3)
                .foregroundStyle(ink)
                .frame(width: Self.side, height: Self.side)
                .floatingGlassCapsule()
            Spacer(minLength: 0)
            plus
                .frame(width: MiniBrowserChromeMetrics.newPageWidth, height: 42)
                .floatingGlassCapsule()
                .opacity(mode == .standard ? 1 : 0)
            Spacer(minLength: 0)
            Image(systemName: "ellipsis")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(ink)
                .frame(width: Self.side, height: Self.side)
                .floatingGlassCapsule()
        }
    }
}

/// A page's text as pale lines, fading in from the picture's top.
private struct MockPageLines: View {
    let widths: [CGFloat]

    var body: some View {
        VStack(spacing: 10) {
            ForEach(widths.indices, id: \.self) { index in
                Capsule()
                    .fill(Color.primary.opacity(0.09))
                    .frame(height: 8)
                    .scaleEffect(x: widths[index], anchor: .leading)
            }
        }
        .padding(20)
        .mask(LinearGradient(colors: [.black.opacity(0.2), .black], startPoint: .top, endPoint: .bottom))
    }
}

// MARK: - The page menu's picture

/// The page menu as it opens in the browser: the sheet over the foot of a
/// dimmed page, with the entries where they stand now. Laid out at the width
/// of the screen and scaled into the card, so the proportions are the real ones.
private struct PageMenuPicture: View {
    let layout: PageMenuLayout
    let names: PageMenuNames
    let scheme: ColorScheme
    /// Where the sheet is on the screen.
    let onPlace: (CGRect) -> Void

    @State private var availableWidth: CGFloat = 0
    @State private var contentHeight: CGFloat = 0
    @State private var barWidth: CGFloat = 0

    /// The gap iOS leaves around a sheet.
    private static let sheetMargin: CGFloat = 8
    private static let sheetBottomRadius: CGFloat = 34

    // The picture is clipped after scaling. Keep its lower corners concentric with the sheet.
    private var pictureShape: UnevenRoundedRectangle {
        let bottom = (Self.sheetBottomRadius + Self.sheetMargin) * scale
        return UnevenRoundedRectangle(
            topLeadingRadius: Palette.groupedCornerRadius, bottomLeadingRadius: bottom,
            bottomTrailingRadius: bottom, topTrailingRadius: Palette.groupedCornerRadius,
            style: .continuous
        )
    }

    private var layoutWidth: CGFloat { min(UIScreen.main.bounds.width, UIScreen.main.bounds.height, 440) }
    private var scale: CGFloat { availableWidth > 0 ? min(1, availableWidth / layoutWidth) : 1 }

    var body: some View {
        Color.clear
            .frame(height: contentHeight * scale)
            .frame(maxWidth: .infinity)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { availableWidth = $0 }
            .overlay(alignment: .top) {
                screen
                    .frame(width: layoutWidth)
                    .fixedSize(horizontal: false, vertical: true)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { contentHeight = $0 }
                    .scaleEffect(scale, anchor: .top)
            }
            .background(Palette.cell(scheme))
            .clipShape(pictureShape)
            .accessibilityElement(children: .ignore)
            .accessibilityHidden(true)
    }

    private var screen: some View {
        sheet
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { onPlace($0) }
            // More of the page over the sheet than beside it.
            .padding(.top, 68)
            .padding([.horizontal, .bottom], Self.sheetMargin)
            .background(alignment: .top) {
                MockPageLines(widths: [0.46, 1, 0.88, 0.96, 0.72, 0.84, 0.62, 0.9])
            }
            .background(scheme == .dark ? Color.white.opacity(0.06) : Color.black.opacity(0.12))
            .allowsHitTesting(false)
    }

    private var sheet: some View {
        VStack(spacing: MiniBrowserChromeMetrics.menuSheetNavSpacing) {
            VStack(spacing: 8) {
                tiles(.top)
                ForEach(layout.groups(.main).filter { !$0.isEmpty }, id: \.first) { card($0) }
                tiles(.bottom)
            }
            BrowserNavigationBar(
                canGoBack: true, canGoForward: false, isLoading: false, progress: 0,
                addressText: "example.com", addressTitle: "", addressDimmed: false,
                width: $barWidth,
                onBack: {}, onForward: {}, onAddress: {}, onReload: {},
                onCopy: CopyLinkAction(copy: { false }, done: {}),
                height: MiniBrowserChromeMetrics.menuNavBarHeight
            )
            .padding(.horizontal, MiniBrowserChromeMetrics.menuNavBarSpread)
        }
        .padding(.horizontal, MiniBrowserChromeMetrics.menuSheetSideInset)
        .padding(.top, MiniBrowserChromeMetrics.menuSheetTopInset)
        .padding(.bottom, 26)
        .environment(\.menuCardRadius, MiniBrowserChromeMetrics.menuSheetCardRadius)
        .background { ground }
    }

    @ViewBuilder
    private var ground: some View {
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: 42, bottomLeadingRadius: Self.sheetBottomRadius,
            bottomTrailingRadius: Self.sheetBottomRadius, topTrailingRadius: 42,
            style: .continuous
        )
        if #available(iOS 26.0, *) {
            Color.clear
                .glassEffect(.regular, in: shape)
                .shadow(color: .black.opacity(0.15), radius: 13)
        } else {
            shape.fill(.regularMaterial)
                .shadow(color: .black.opacity(0.15), radius: 13)
        }
    }

    @ViewBuilder
    private func tiles(_ zone: PageMenuLayout.Zone) -> some View {
        let items = layout.items(zone)
        let wide = PageMenuLayout.tilesAreWide(items.count)
        let rows = PageMenuLayout.tileRows(items.count)
        ForEach(rows.indices, id: \.self) { row in
            HStack(spacing: 8) {
                ForEach(items.dropFirst(rows[..<row].reduce(0, +)).prefix(rows[row])) { item in
                    PageMenuTileLabel(
                        item: item, names: names, wide: wide, tint: Palette.ink(scheme).opacity(wide ? 1 : 0.85)
                    )
                    .menuCard(scheme)
                }
            }
        }
    }

    private func card(_ items: [PageMenuItem]) -> some View {
        VStack(spacing: 0) {
            ForEach(items) { item in
                if item != items.first {
                    Rectangle()
                        .fill(Color.primary.opacity(0.08))
                        .frame(height: 0.5)
                        .padding(.leading, 36)
                }
                row(item)
            }
        }
        .padding(.horizontal, 14)
        .menuCard(scheme)
    }

    private func row(_ item: PageMenuItem) -> some View {
        HStack(spacing: 12) {
            PageMenuIcon(item: item, names: names)
            names.title(item)
                .zenFont(16, weight: .medium, design: .rounded)
                .lineLimit(1)
                .minimumScaleFactor(item.shrinks(to: 0.7))
            Spacer(minLength: 8)
            control(item)
        }
        .foregroundStyle(Palette.ink(scheme))
        .frame(minHeight: MiniBrowserChromeMetrics.menuRowMinHeight)
    }

    /// What a row has at its end in the menu.
    @ViewBuilder
    private func control(_ item: PageMenuItem) -> some View {
        switch item {
        case .siteSettings, .extensions:
            Image(systemName: "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .opacity(0.35)
        case .desktopSite, .forceDark, .blockAds, .cookieBanners:
            Toggle("", isOn: .constant(item == .blockAds))
                .labelsHidden()
                .tint(Palette.switchOn)
        case .pageZoom:
            HStack(spacing: 0) {
                Image(systemName: "minus")
                    .font(.system(size: 14, weight: .bold))
                    .frame(width: 36, height: 32)
                Text(verbatim: "100%")
                    .zenFont(15, weight: .semibold, design: .rounded)
                    .fixedSize()
                    .frame(minWidth: 52)
                Image(systemName: "plus")
                    .font(.system(size: 14, weight: .bold))
                    .frame(width: 36, height: 32)
            }
            .padding(2)
            .background(Color.primary.opacity(scheme == .dark ? 0.12 : 0.06), in: Capsule())
        default:
            EmptyView()
        }
    }
}

// MARK: - The editor

/// The page menu to edit: every entry can be dragged to where it should stand.
/// Plus and minus move it between the menu's first page and Site Settings, or
/// out of sight. What an
/// entry may do and where a finger points is `PageMenuLayout`'s and
/// `PageMenuEditorGeometry`'s; this only draws it.
private struct PageMenuEditor: View {
    @Bindable var model: SettingsModel
    let names: PageMenuNames
    let scheme: ColorScheme
    /// How far the menu has grown out of its picture, and from where.
    let growth: CGFloat
    let path: PageMenuGrowth.Path
    /// Where the menu's own sheet is on the screen, without the growth.
    let onPlace: (CGRect) -> Void

    /// An entry in the hand, and where the finger is on the page.
    private struct Drag {
        let item: PageMenuItem
        /// How far along the entry it was taken, 0 to 1: the card keeps that
        /// spot under the finger.
        let grip: CGFloat
        var point: CGPoint
    }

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
        metrics.addressHeight *= scale
        return PageMenuEditorGeometry(
            layout: layout, extensions: installed, listsExtensions: listsExtensions,
            width: width, metrics: metrics
        )
    }

    /// What the picture does not show.
    private var late: GrowthFade { GrowthFade(growth: growth, start: 0.25, end: 1) }

    private func fade(_ zone: PageMenuLayout.Zone) -> GrowthFade {
        zone == .site || zone == .hidden ? late : GrowthFade(growth: growth, start: -1, end: 0)
    }

    private func place(at frame: CGRect) {
        guard width > 0, let sheet = geometry.sheets.first else { return }
        onPlace(CGRect(x: frame.minX, y: frame.minY, width: sheet.width, height: sheet.height))
    }

    private var installed: [String] { BrowserExtensions.installed.map(\.id) }

    var body: some View {
        VStack(spacing: 32) {
            menu
                .modifier(PageMenuGrowth(growth: growth, path: path))
                // Outside the growth: this is where the menu rests.
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { place(at: $0) }
            resetButton
                .modifier(late)
        }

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

            ForEach(Array(geometry.sheets.enumerated()), id: \.offset) { index, frame in
                RoundedRectangle(cornerRadius: Palette.groupedCornerRadius, style: .continuous)
                    .fill(Palette.cell(scheme))
                    .placed(frame)
                    .modifier(fade(index == 0 ? .main : .site))
            }
            ForEach(geometry.cards) { card in
                if !card.zone.isTiles {
                    cardFace(card)
                        .modifier(fade(card.zone))
                }
            }
            ForEach(Array(geometry.captions.enumerated()), id: \.offset) { index, top in
                SettingsSectionTitle(title: index == 0 ? "In Site Settings" : "Not Shown", scheme: scheme)
                    .accessibilityAddTraits(.isHeader)
                    .offset(y: top)
                    .modifier(late)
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
                        .modifier(fade(layout.place(of: item).zone))
                        .zIndex(drag?.item == item ? 0 : 1)
                        .accessibilitySortPriority(-Double(frame.minY * 10 + frame.minX / 100))
                }
            }
            if let row = geometry.extensionsRow {
                extensionsRow(count: geometry.restingExtensions.count, isFirst: layout.items(.hidden).isEmpty)
                    .placed(row)
                    .modifier(late)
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
            Button("Move Up") { change { $0.step(item, by: -1) } }
            Button("Move Down") { change { $0.step(item, by: 1) } }
            if place.zone == .site || place.zone == .hidden {
                Button("Add to Main Menu") { change { $0.add(item) } }
            } else if model.pageMenuLayout.canRemove(item) {
                Button("Remove from Main Menu") { change { $0.remove(item) } }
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
            Image(systemName: "line.3.horizontal")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(Palette.ink(scheme).opacity(0.5))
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

    /// Plus or minus, the last to come in. Nothing where the entry has to stay.
    @ViewBuilder
    private func badge(_ item: PageMenuItem, in zone: PageMenuLayout.Zone) -> some View {
        let adds = zone == .site || zone == .hidden
        if adds || model.pageMenuLayout.canRemove(item) {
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
            .modifier(GrowthFade(growth: growth, start: 0.55, end: 1, scale: 0.3))
        }
    }

    // MARK: Dragging

    /// The entry as it is carried: in the shape of the place it has right now, a
    /// row, a wide tile or a small one. Over it, why it cannot be dropped there.
    private func hand(_ drag: Drag) -> some View {
        let zone = model.pageMenuLayout.place(of: drag.item).zone
        let size = geometry.items[drag.item]?.size ?? CGSize(width: max(0, width - 24), height: 46 * max(1, textScale))
        let grip = drag.grip
        return Group {
            if zone.isTiles {
                PageMenuTileLabel(
                    item: drag.item, names: names,
                    wide: PageMenuLayout.tilesAreWide(model.pageMenuLayout.items(zone).count), tint: Palette.ink(scheme)
                )
            } else {
                HStack(spacing: 10) {
                    PageMenuIcon(item: drag.item, names: names)
                    names.title(drag.item)
                        .zenFont(16, weight: .medium, design: .rounded)
                        .lineLimit(1)
                        .minimumScaleFactor(drag.item.shrinks(to: 0.7))
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 14)
            }
        }
        .foregroundStyle(Palette.ink(scheme))
        .frame(width: max(0, size.width), height: size.height)
        .background {
            // Opaque, as rows pass under it: white in Light, and in Dark a step
            // lighter than the rows.
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .fill(Palette.cell(scheme))
                .overlay {
                    RoundedRectangle(cornerRadius: 20, style: .continuous).fill(.white.opacity(0.14))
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
                    .fixedSize()
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Palette.ink(scheme), in: Capsule())
                    .alignmentGuide(.top) { $0[.bottom] + 8 }
            }
        }
        // The shape changes softly, and the taken spot stays under the finger
        // at every size on the way.
        .animation(motion, value: size)
        .visualEffect { content, proxy in
            content.offset(x: -proxy.size.width * grip, y: -proxy.size.height / 2)
        }
        .offset(x: drag.point.x, y: drag.point.y)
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
        guard let (item, frame) = geometry.items.first(where: { $0.value.contains(point) }) else { return nil }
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
