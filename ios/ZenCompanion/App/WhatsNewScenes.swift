import SwiftUI

enum WhatsNewScene: Equatable {
    case split, groups, links, views, menu, extensions

    var duration: Double {
        switch self {
        case .split: 8.9
        case .groups: 7.8
        case .links: 7.2
        case .views: 2.95
        case .menu: 8.35
        case .extensions: 9.1
        }
    }

    var still: Double {
        switch self {
        case .split: 3.95
        case .groups: 1.6
        case .links: 2
        case .views: 1.2
        case .menu: 0
        case .extensions: 4
        }
    }
}

struct WhatsNewSceneView: View {
    let scene: WhatsNewScene
    let isPlaying: Bool
    static let canvas = MockScreenSize.screen
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date()

    var body: some View {
        GeometryReader { geo in
            let playing = isPlaying && !reduceMotion
            TimelineView(.animation(paused: !playing)) { context in
                let elapsed = max(0, context.date.timeIntervalSince(start))
                NewsFrame(scene: scene, t: playing ? elapsed.truncatingRemainder(dividingBy: scene.duration) : scene.still)
            }
            .onChange(of: playing, initial: true) { _, active in if active { start = Date() } }
            .environment(\.colorScheme, .light)
            .foregroundStyle(.black)
            .frame(width: 400, height: 620)
            .clipped()
            .scaleEffect(min(geo.size.width / 400, geo.size.height / 620))
            .frame(width: geo.size.width, height: geo.size.height)
        }
    }
}

/// All coordinates are in the onboarding mock's 400 × 620 space. Derive
/// gestures and their targets from the same clock, including during a swipe.
private struct NewsFrame: View {
    let scene: WhatsNewScene
    let t: Double

    func progress(_ a: Double, _ b: Double) -> Double {
        let p = min(1, max(0, (t - a) / (b - a)))
        return p * p * (3 - 2 * p)
    }

    func visible(_ a: Double, _ b: Double) -> Double {
        progress(a - 0.13, a) - progress(b, b + 0.13)
    }

    func finger(_ x: Double, _ y: Double, _ a: Double, _ b: Double, dark: Bool = false) -> some View {
        MockFingertip(color: dark ? .white : .black)
            .scaleEffect(1 - 0.16 * visible(a, b)).opacity(visible(a, b))
            .position(x: x, y: y)
    }

    var body: some View {
        ZStack {
            switch scene {
            case .split: split
            case .groups: groups
            case .links: links
            case .views: views
            case .menu:
                page("article")
                Color.black.opacity(0.22)
                NewsMenu(time: t)
            case .extensions: extensions
            }
        }
        .font(.system(size: 17, weight: .medium, design: .rounded))
    }

    func page(_ key: String) -> some View {
        Image("news_" + key).resizable().frame(width: 400, height: 620)
    }

    func chrome(_ domain: String, overview: CGFloat = 0) -> some View {
        BrowserChromeMock(domains: [domain], overview: overview, pageCount: 4)
            .frame(width: 400, height: 620, alignment: .bottom)
    }

    // MARK: Split View

    func pane(_ key: String, height: Double, y: Double, radius: Double) -> some View {
        page(key).frame(width: 400, height: max(1, height), alignment: .top)
            .clipShape(RoundedRectangle(cornerRadius: radius))
            .position(x: 200, y: y + height / 2)
    }

    var split: some View {
        let open = progress(1.36, 1.76)
        let pick = progress(3.34, 3.66)
        let drag = 116 * progress(4.18, 4.62) - 242 * progress(4.70, 5.14) + 126 * progress(5.22, 5.66)
        let swap = progress(6.32, 6.78)
        let squeeze = progress(7.36, 8.0)
        let close = progress(8.0, 8.36)
        let top = (620 - 341 * open + drag - 204 * squeeze) * (1 - close)
        let gap = 14 * open * (1 - close)
        let bottom = 620 - top - gap
        let radius = 30 * open * (1 - close)
        let menu = progress(0.46, 0.78) - progress(1.32, 1.6)
        return ZStack {
            Color.black
            pane("article", height: top + (bottom - top) * swap, y: (top + gap) * swap, radius: radius)
            if pick < 1 {
                picker.offset(y: 620 - bottom + 164 + 330 * pick)
            }
            if pick > 0 {
                pane("table", height: bottom + (top - bottom) * swap,
                     y: (top + gap) * (1 - swap) + 330 * (1 - pick), radius: radius)
                    .opacity(1 - close)
            }
            Capsule().fill(.white.opacity(0.82)).frame(width: 48, height: 5)
                .position(x: 200, y: top + gap / 2).opacity(open - close)
            chrome(swap < 0.5 ? "roomnotes.com" : "underwood.shop").opacity(1 - open + pick)
            if menu > 0 {
                Color.black.opacity(0.22 * menu)
                NewsMenu(time: 0).offset(y: 590 * (1 - menu))
            }
            finger(355, 572, 0.3, 0.46)
            finger(165, NewsMenu.splitY, 1.02, 1.21)
            finger(130 + 100 * progress(2, 2.55), 420, 2, 2.55)
            finger(207, 420, 3.12, 3.32)
            finger(200, top + 7, 4.16, 5.7)
            finger(200, 286, 6.03, 6.07)
            finger(200, 286, 6.26, 6.3)
            finger(200, top + 7, 7.36, 7.96)
        }
    }

    var picker: some View {
        VStack(spacing: 18) {
            HStack(spacing: 14) {
                ForEach(["guide", "table", "collection"], id: \.self) { key in
                    page(key).scaleEffect(0.31).frame(width: 124, height: 192)
                        .clipShape(RoundedRectangle(cornerRadius: 18))
                }
            }.offset(x: -30 + 37 * progress(2, 2.55))
            Text("Choose a tab").foregroundStyle(.white)
        }.frame(width: 400, height: 328)
    }

    // MARK: Tab switcher

    private static let tabs = ["rumlune", "table", "avenhus", "article"]
    private static let titles = ["article": "Room Notes", "avenhus": "Avenhus", "table": "Sora table",
                                 "rumlune": "Rumlune", "collection": "New in", "shelf": "Ledge shelf", "guide": "Oak care"]

    func tab(_ key: String, x: Double, y: Double = 298, width: Double = 275, height: Double = 396,
             angle: Double = 0, label: Double = 1) -> some View {
        page(key).scaleEffect(width / 400, anchor: .top)
            .frame(width: width, height: height, alignment: .top)
            .clipShape(RoundedRectangle(cornerRadius: width * 0.09))
            .shadow(color: .black.opacity(0.2), radius: 8, y: 4)
            .overlay(alignment: .topLeading) {
                Text(verbatim: Self.titles[key] ?? key).font(.system(size: 15, weight: .semibold))
                    .offset(x: 12, y: -25).opacity(label)
            }
            .rotationEffect(.degrees(angle)).position(x: x, y: y)
    }

    func deck(_ grid: Double) -> some View {
        ZStack {
            ForEach(0..<4) { i in
                let x = 200 - 99 * (1 - pow(2.39, Double(i - 3)))
                let gx = 109.5 + 181 * Double(i % 2)
                let gy = 178 + 244 * Double(i / 2)
                tab(Self.tabs[i], x: x + (gx - x) * grid, y: 298 + (gy - 298) * grid,
                    width: 275 - 112 * grid, height: 396 - 192 * grid, label: i == 3 ? 1 : grid)
            }
            chrome("", overview: 1)
        }
    }

    var views: some View {
        let grid = progress(0.26, 0.88) - progress(1.58, 2.17)
        let spread = 75 - 41 * grid
        return ZStack {
            deck(grid)
            ForEach([-1.0, 1.0], id: \.self) { sign in
                let x = 200 + spread * sign
                let y = 300 + 0.65 * spread * sign
                finger(x, y, 0.25, 0.65)
                finger(x, y, 1.56, 2.09)
            }
        }
    }

    var groups: some View {
        let focus = progress(0.45, 1.1) - progress(6.32, 6.92)
        let open = progress(2.18, 2.66) - progress(4.82, 5.5)
        let swipe = progress(3.45, 4.1)
        let center = 465 - 265 * focus
        return ZStack {
            chrome("", overview: 1)
            tab("article", x: 120 - 65 * focus, label: 0).opacity(1 - open)
            tab("guide", x: 230 - 145 * focus, label: 1 - focus).opacity(1 - open)
            Label("Underwood", systemImage: "square.stack").position(x: center, y: 69 - 25 * open).opacity(focus)
            ForEach(0..<3) { i in
                let depth = Double(2 - i)
                let folded = center + (1 - depth) * 13
                let expanded = 200 - min(105, max(0, depth - swipe) * 84) + max(0, swipe - depth) * 235
                let selected = max(0, 1 - abs(depth - swipe))
                tab(["collection", "shelf", "table"][i], x: folded + (expanded - folded) * open,
                    width: 228 + 47 * open, height: 348 + 48 * open,
                    angle: (1 - depth) * 3.4 * (1 - open), label: open * selected)
            }
            finger(310 - 210 * progress(0.45, 1.1), 300, 0.4, 1.1)
            finger(200, 298, 2, 2.2)
            finger(100 + 200 * swipe, 300, 3.4, 4.1)
            finger(16 + 220 * progress(4.82, 5.5), 300, 4.82, 5.5)
            finger(100 + 210 * progress(6.32, 6.92), 300, 6.32, 6.92)
        }
    }

    // MARK: Incoming links

    var links: some View {
        let app = progress(0.8, 1.16) - progress(6.36, 6.64)
        // The sheet travels with Tara and starts rising during the app switch.
        let sheet = progress(0.8, 1.51) - progress(5.34, 5.68)
        let scroll = progress(3.72, 4.18)
        let reach = progress(4.62, 4.92)
        return ZStack {
            ZStack {
                deck(0)
                Color.black.opacity(0.26 * sheet)
                ZStack(alignment: .top) {
                    Color(white: 0.96)
                    page("article").scaleEffect(0.96, anchor: .top).offset(y: 16 - 118 * scroll)
                    Capsule().fill(.black.opacity(0.25)).frame(width: 36, height: 5).offset(y: 7)
                    linkControls
                }
                .frame(width: 384, height: 564).clipShape(RoundedRectangle(cornerRadius: 40))
                .offset(y: 20 + 580 * (1 - sheet))
                finger(210, 348 - 118 * scroll, 3.72, 4.18)
                finger(224 - 174 * reach, 420 + 152 * reach, 4.75, 5.19)
            }.offset(x: 400 * (1 - app))
            LinkAppScreen(sample: .mail, pressed: (0.5...0.66).contains(t), roomNotes: true)
                .overlay { finger(164, 350, 0.42, 0.72) }
                .offset(x: -400 * app)
        }
    }

    var linkControls: some View {
        VStack(spacing: 10) {
            NewsAddress(domain: "roomnotes.com/calmer-living").floatingGlassCapsule()
            HStack {
                Image(systemName: "xmark").frame(width: 48, height: 48).floatingGlassCapsule()
                Spacer()
                Text("Keep tab").frame(width: 140, height: 48).floatingGlassCapsule()
                Spacer()
                Image(systemName: "ellipsis").frame(width: 48, height: 48).floatingGlassCapsule()
            }
        }.frame(width: 348, height: 548, alignment: .bottom)
    }

    // MARK: Extensions

    var extensions: some View {
        let menu = progress(0.58, 0.94) - progress(1.66, 1.92)
        let list = progress(1.9, 2.22) - progress(2.74, 3.02)
        let popup = progress(2.92, 3.3) - progress(5.78, 6.14)
        let discount = progress(6.46, 6.92) - progress(8.7, 9.1)
        let flash = progress(6.46, 6.62) - progress(7, 7.44)
        return ZStack {
            page("offer")
            Text(verbatim: "€\(Int((740 - 74 * discount).rounded()))")
                .font(.system(size: 21, weight: .bold, design: .rounded))
                .foregroundStyle(flash > 0.4 ? .white : .black)
                .frame(width: 72, height: 32).background(.orange.opacity(flash), in: Capsule())
                .scaleEffect(1 + 0.15 * flash).position(x: 344, y: 331)
            Text("SORA10 applied · you save €74").font(.system(size: 16, weight: .bold))
                .foregroundStyle(.white).frame(width: 356, height: 40)
                .background(.green.gradient, in: Capsule()).position(x: 200, y: 399).opacity(discount)
            chrome("underwood.shop")
            Color.black.opacity(0.28 * max(menu, list, popup))
            if menu > 0 { NewsMenu(time: 0, domain: "underwood.shop").offset(y: 590 * (1 - menu)) }
            if list > 0 { extensionList.offset(y: 165 + 310 * (1 - list)) }
            if popup > 0 { coupon.offset(y: 84 + 470 * (1 - popup)) }
            finger(355, 572, 0.34, 0.5)
            finger(288, NewsMenu.extensionsY, 1.45, 1.62)
            finger(160, 438, 2.46, 2.68)
            finger(200, 550, 5.28, 5.44, dark: true)
        }
    }

    var extensionList: some View {
        VStack(spacing: 10) {
            Label("Extensions", systemImage: "chevron.left").font(.headline)
            VStack(spacing: 0) {
                ForEach(["coupon", "watch"], id: \.self) { icon in
                    HStack {
                        Image("news_" + icon).resizable().frame(width: 36, height: 36).clipShape(RoundedRectangle(cornerRadius: 10))
                        Text(icon == "coupon" ? "Coupon Finder" : "Price Watch")
                        Spacer()
                    }.padding(.horizontal).frame(height: 58)
                }
            }.background(.white.opacity(0.65), in: RoundedRectangle(cornerRadius: 22))
            NewsAddress(domain: "underwood.shop")
        }.padding(18).frame(width: 384, height: 274).floatingGlassPanel(cornerRadius: 40)
    }

    var coupon: some View {
        VStack(spacing: 16) {
            Capsule().fill(.black.opacity(0.2)).frame(width: 36, height: 5)
            Text("Coupon Finder").font(.headline)
            Image("news_coupon").resizable().frame(width: 76, height: 76).clipShape(RoundedRectangle(cornerRadius: 22))
            Text("Code found").font(.system(size: 32, weight: .bold))
            Text("10% off your order at underwood.shop")
            HStack {
                VStack(alignment: .leading) {
                    Text("SORA10").font(.title2.bold())
                    Text("Saves €74 on your order").font(.subheadline)
                }
                Spacer()
                Text("10% off").foregroundStyle(.orange)
            }.padding().background(.white, in: RoundedRectangle(cornerRadius: 20))
            Text(t < 5.38 ? "Apply code" : "Applied").foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 54).background(Color(red: 0.18, green: 0.33, blue: 0.26), in: Capsule())
        }.padding(.horizontal, 22).frame(width: 384, height: 436)
            .background(Color(red: 0.98, green: 0.96, blue: 0.93), in: RoundedRectangle(cornerRadius: 40))
    }
}

private struct NewsAddress: View {
    let domain: String
    var body: some View {
        HStack {
            Image(systemName: "chevron.left")
            Spacer()
            Text(verbatim: domain).lineLimit(1).minimumScaleFactor(0.8)
            Spacer()
            Image(systemName: "arrow.clockwise")
        }.padding(.horizontal, 18).frame(height: 46)
    }
}

/// Keep each action alive across layouts so its icon can move between a
/// row and a tile, including the last transition back to the standard menu.
private struct NewsMenu: View {
    let time: Double
    var domain = "roomnotes.com"

    struct Slot {
        let x, y: Double
        let tile: Bool
    }

    struct Layout {
        var slots: [PageMenuItem: Slot] = [:]
        var height = 72.0

        init(_ top: [PageMenuItem], _ rows: [PageMenuItem], _ bottom: [PageMenuItem]) {
            tiles(bottom)
            for item in rows.reversed() {
                slots[item] = Slot(x: 34, y: height + 21, tile: false)
                height += 42
            }
            tiles(top)
            height += 16
        }

        mutating func tiles(_ items: [PageMenuItem]) {
            for i in items.indices {
                let count = min(4, items.count - (i / 4) * 4)
                let x = 16 + (Double(i % 4) + 0.5) * 352 / Double(count)
                slots[items[i]] = Slot(x: x, y: height + 36, tile: true)
                if i % 4 == 3 || i == items.count - 1 { height += 72 }
            }
        }
    }

    static let layouts: [Layout] = {
        let top: [PageMenuItem] = [.downloads, .extensions]
        let rows: [PageMenuItem] = [.siteSettings, .desktopSite, .pageZoom, .reader, .translatePage, .keepOpen, .splitView]
        let bottom: [PageMenuItem] = [.find, .share, .save, .pin]
        return [
            Layout(top, rows, bottom),
            Layout(top + [.reader, .find, .sendToDevice, .history], [], [.share, .save, .pin, .print, .forceDark, .tabGroup, .keepOpen, .splitView]),
            Layout(top, rows + [.sendToDevice], bottom),
            Layout([], [.splitView, .tabGroup, .keepOpen, .extensions], []),
            Layout(top, Array(rows.prefix(5)) + [.sendToDevice, .history], bottom)
        ]
    }()
    static var splitY: Double { 612 - layouts[0].slots[.splitView]!.y }
    static var extensionsY: Double { 612 - layouts[0].slots[.extensions]!.y - 10 }

    var body: some View {
        let index = Int(time / 1.67) % Self.layouts.count
        let a = Self.layouts[index]
        let b = Self.layouts[(index + 1) % Self.layouts.count]
        let dt = max(0, time.truncatingRemainder(dividingBy: 1.67) - 1.05)
        let p = 1 - exp(-10 * dt) * (cos(13 * dt) + 10 / 13 * sin(13 * dt))
        let height = a.height + (b.height - a.height) * p
        return ZStack {
            ForEach(PageMenuItem.allCases) { item in
                if let from = a.slots[item] ?? b.slots[item], let to = b.slots[item] ?? a.slots[item] {
                    action(item, from, to, p, height)
                        .opacity(a.slots[item] == nil ? max(0, 2 * p - 1) : b.slots[item] == nil ? max(0, 1 - 3 * p) : 1)
                }
            }
            NewsAddress(domain: domain).frame(width: 350).position(x: 192, y: height - 38)
        }
        .frame(width: 384, height: height)
        .floatingGlassPanel(cornerRadius: 40)
        .position(x: 200, y: 612 - height / 2)
    }

    func action(_ item: PageMenuItem, _ a: Slot, _ b: Slot, _ p: Double, _ height: Double) -> some View {
        let tile = (a.tile ? 1.0 : 0) + ((b.tile ? 1.0 : 0) - (a.tile ? 1.0 : 0)) * p
        let x = a.x + (b.x - a.x) * p
        let y = height - a.y - (b.y - a.y) * p
        let names = PageMenuNames()
        return ZStack {
            RoundedRectangle(cornerRadius: 16).fill(.white.opacity(0.48))
                .frame(width: 350 - 268 * tile, height: 41 + 24 * tile)
                .position(x: 192 + (x - 192) * tile, y: y)
            PageMenuIcon(item: item, size: 19).position(x: x, y: y - 10 * tile)
            names.title(item).frame(width: 285, alignment: .leading).position(x: 200, y: y).opacity(1 - tile)
            names.shortTitle(item).font(.system(size: 12, weight: .semibold)).lineLimit(1)
                .minimumScaleFactor(0.65).frame(width: 80).position(x: x, y: y + 15).opacity(tile)
        }
    }
}

/// The background of one page.
struct WhatsNewTint: Equatable {
    let light: Color
    let deep: Color

    private init(_ light: UInt32, _ deep: UInt32) {
        self.light = Self.color(light)
        self.deep = Self.color(deep)
    }

    /// Also the background of the last page.
    static let forest = WhatsNewTint(0x2F6B57, 0x12352B)
    static let sea = WhatsNewTint(0x3F6FA3, 0x172F4E)
    static let plum = WhatsNewTint(0x6B5A9A, 0x2A2145)
    static let rose = WhatsNewTint(0x9A4F6B, 0x43202E)
    static let clay = WhatsNewTint(0xB0683F, 0x4A2514)
    static let lagoon = WhatsNewTint(0x3B7F86, 0x12363B)

    private static func color(_ hex: UInt32) -> Color {
        Color(
            red: Double(hex >> 16 & 0xFF) / 255,
            green: Double(hex >> 8 & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}
