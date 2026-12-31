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
        case .extensions: 8.8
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
            .dynamicTypeSize(.large)
            .foregroundStyle(.black)
            .accessibilityElement(children: .ignore)
            .frame(width: 400, height: 620)
            .clipped()
            .scaleEffect(min(geo.size.width / 400, geo.size.height / 620))
            .frame(width: geo.size.width, height: geo.size.height)
        }
    }
}

/// All coordinates are in the onboarding mock's 400 × 620 space. Derive
/// gestures and their targets from the same clock, including during a swipe.
private func springStep(_ dt: Double, _ response: Double, _ damping: Double) -> Double {
    let phase = max(0, dt) * 2 * Double.pi / response
    if damping >= 1 { return 1 - exp(-phase) * (1 + phase) }
    let frequency = sqrt(1 - damping * damping)
    return 1 - exp(-damping * phase) * (cos(frequency * phase) + damping / frequency * sin(frequency * phase))
}

private struct NewsFrame: View {
    let scene: WhatsNewScene
    let t: Double

    func linear(_ a: Double, _ b: Double) -> Double {
        min(1, max(0, (t - a) / (b - a)))
    }

    func dragPhase(_ a: Double, _ b: Double) -> Double {
        let p = linear(a, b)
        return p < 0.5 ? 4 * p * p * p : 1 - 4 * pow(1 - p, 3)
    }

    func spring(_ start: Double, _ response: Double, _ damping: Double) -> Double {
        min(1, springStep(t - start, response, damping))
    }

    func progress(_ a: Double, _ b: Double) -> Double {
        let p = linear(a, b)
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
            NebelwaldBackground(drifts: false)
            switch scene {
            case .split: split
            case .groups:
                // Balance the 10 pt gear inset against the mock dock’s 42 pt inset.
                groups.offset(y: 16)
            case .links: links
            case .views: views
            case .menu:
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
        let open = spring(1.36, 0.42, 0.9)
        let pick = spring(3.34, 0.32, 0.9)
        let drag = 116 * dragPhase(4.18, 4.62) - 242 * dragPhase(4.70, 5.14) + 126 * dragPhase(5.22, 5.66)
        let swap = spring(6.32, 0.42, 0.86)
        let squeeze = dragPhase(7.18, 7.98)
        let close = spring(8, 0.36, 0.92)
        let top = (620 - 341 * open + drag - 225 * squeeze) * (1 - close)
        let gap = 14 * open * (1 - close)
        let bottom = 620 - top - gap
        let radius = 36 * open * (1 - close)
        let menu = spring(0.46, 0.34, 0.92) - spring(1.32, 0.28, 0.92)
        return ZStack {
            Color.black
            pane("article", height: top + (bottom - top) * swap, y: (top + gap) * swap, radius: radius)
            if pick < 1 {
                picker.opacity(1 - pick).position(x: 200, y: 620 - bottom + 164)
            }
            if pick > 0 {
                pane("table", height: bottom + (top - bottom) * swap,
                     y: (top + gap) * (1 - swap), radius: radius)
                    .opacity(pick * (1 - close))
            }
            if t < 8 {
                let held = (4.16...5.72).contains(t) || t >= 7.1
                Capsule().fill(.white.opacity(held ? 0.85 : 0.5)).frame(width: held ? 56 : 40, height: 5)
                    .position(x: 200, y: top + gap / 2).opacity(open)
                Text(swap < 0.5 ? "roomnotes.com" : "underwood.shop")
                    .font(.system(size: 11.5, weight: .semibold, design: .rounded))
                    .padding(.horizontal, 10)
                    .frame(height: 24).floatingGlassCapsule().position(x: 200, y: top - 18)
                    .opacity(open * (1 - squeeze) * (1 - 4 * swap * (1 - swap)))
                splitDock.opacity(pick)
            }
            if t < 1.36 || close >= 0.86 { chrome("roomnotes.com") }
            if menu > 0 {
                Color.black.opacity(0.22 * menu)
                NewsMenu(time: 0).offset(y: 590 * (1 - menu))
            }
            finger(355, 572, 0.3, 0.46)
            finger(165, NewsMenu.splitY, 1.02, 1.21)
            finger(252 + 34 * dragPhase(2.42, 2.86), 389, 2.25, 2.88)
            finger(211, 420, 3.12, 3.42)
            finger(200, top + 7, 4.16, 5.7)
            finger(200, 286, 6.03, 6.07)
            finger(200, 286, 6.26, 6.3)
            finger(200, top + 7, 7.08, 7.98)
        }
    }

    var splitDock: some View {
        ZStack {
            Text(t < 6.78 ? "underwood.shop" : "roomnotes.com")
                .font(.system(size: 15, weight: .semibold, design: .rounded))
                .lineLimit(1).fixedSize()
                .padding(.horizontal, 16)
                .frame(minWidth: 96, minHeight: 44)
                .floatingGlassCapsule()
            HStack(spacing: 0) {
                PageCountBadge(count: 3).frame(width: 44, height: 44).floatingGlassCapsule()
                Spacer(minLength: 0)
                Image(systemName: "ellipsis")
                    .font(.system(size: 17, weight: .semibold))
                    .frame(width: 44, height: 44).floatingGlassCapsule()
            }.padding(.horizontal, 23)
        }.frame(width: 400, height: 44).position(x: 200, y: 572)
    }

    var picker: some View {
        VStack(spacing: 0) {
            HStack(spacing: 14) {
                ForEach(["guide", "table", "collection"], id: \.self) { key in
                    VStack(alignment: .leading, spacing: 8) {
                        page(key).scaleEffect(0.318).frame(width: 127, height: 197)
                            .clipShape(RoundedRectangle(cornerRadius: 16)).shadow(radius: 5)
                        Text(verbatim: Self.titles[key] ?? key).font(.system(size: 13, weight: .semibold))
                    }
                }
            }.offset(x: -23 + 34 * dragPhase(2.42, 2.86)).padding(.top, 28)
            Spacer()
            HStack {
                Label("Search…", systemImage: "magnifyingglass").frame(maxWidth: .infinity, minHeight: 48).floatingGlassCapsule()
                Image(systemName: "xmark").frame(width: 48, height: 48).floatingGlassCapsule()
            }.padding(.horizontal, 18).padding(.bottom, 14)
        }.frame(width: 400, height: 328).background(Color(white: 0.96))
            .clipShape(RoundedRectangle(cornerRadius: 36))
    }

    // MARK: Tab switcher

    private static let viewTabs = ["rumlune", "table", "avenhus", "article"]
    private static let linkTabs = ["rumlune", "table", "avenhus", "shelf"]
    private static let titles = ["article": "Room Notes", "avenhus": "Avenhus", "table": "Sora table",
                                 "rumlune": "Rumlune", "collection": "New in", "shelf": "Ledge shelf", "guide": "Oak care"]

    /// The deck's resting position shifts left as the newest tab comes into focus.
    private func slot(_ index: Int, _ focus: Double, last: Double = 2) -> CGRect {
        let d = Double(index) - focus
        let scale = 1 + 0.01527 * min(2, max(-4, d))
        let shift = d < 0 ? 0.369 * 0.669 * (pow(2.39, d) - 1) : 0.3876 * (pow(2.29, d) - 1)
        let near = max(0, min(1, 1 - last + focus))
        let x = 116 + 400 * shift - 53.5 * near * near * (3 - 2 * near)
        return CGRect(x: x, y: 298 - 198 * scale, width: 275 * scale, height: 396 * scale)
    }

    private func caption(_ key: String, size: Double) -> some View {
        let shop = ["table", "shelf", "collection"].contains(key)
        let tint: Color = shop ? .black : key == "rumlune" ? .red : .blue
        return HStack(spacing: 6) {
            Text(shop ? "U" : key == "avenhus" ? "A" : "R")
                .font(.system(size: size * 0.65, weight: .bold)).foregroundStyle(.white)
                .frame(width: size, height: size).background(tint, in: RoundedRectangle(cornerRadius: size / 4))
            Text(verbatim: Self.titles[key] ?? key).font(.system(size: size == 22 ? 16 : 13, weight: .semibold))
        }
    }

    func tab(_ key: String, _ rect: CGRect, label: Double, grid: Double = 0,
             angle: Double = 0, scale: Double = 1, dim: Double = 0, pageWidth: Double? = nil) -> some View {
        page(key).scaleEffect((pageWidth ?? rect.width) / 400, anchor: .topLeading)
            .frame(width: rect.width, height: rect.height, alignment: .topLeading)
            .overlay(.black.opacity(dim))
            .clipShape(RoundedRectangle(cornerRadius: 30 - 14 * grid))
            .shadow(color: .black.opacity(0.18), radius: 12, y: 7)
            .overlay(alignment: .topLeading) {
                caption(key, size: 22).offset(x: 20, y: -30).opacity(label)
                caption(key, size: 13).offset(y: rect.height + 7).opacity(max(0, 2 * grid - 1))
            }
            .scaleEffect(scale, anchor: .bottom).rotationEffect(.degrees(angle), anchor: .bottom)
            .position(x: rect.midX, y: rect.midY)
    }

    var overview: some View {
        ZStack {
            chrome("", overview: 1)
            Image(systemName: "gearshape").frame(width: 44, height: 44).floatingGlassCapsule().position(x: 360, y: 32)
        }
    }

    func deck(_ tabs: [String], grid: Double, scale: Double = 1) -> some View {
        ZStack {
            if scene == .links { overview }
            ZStack {
                ForEach(tabs.indices, id: \.self) { i in
                    let focus = scene == .links ? 3.0 : 1.0
                    let d = slot(i, focus, last: 3)
                    let x = d.minX + (28 + 181 * Double(i % 2) - d.minX) * grid
                    let y = d.minY + (76 + 243.75 * Double(i / 2) - d.minY) * grid
                    let w = d.width + (163 - d.width) * grid
                    let h = d.height + (203.75 - d.height) * grid
                    tab(tabs[i], CGRect(x: x, y: y, width: w, height: h),
                        label: Double(i) == focus ? max(0, 1 - 2.5 * grid) : 0, grid: grid)
                }
            }.scaleEffect(scale, anchor: UnitPoint(x: 0.5, y: 300.0 / 620))
        }
    }

    var views: some View {
        let snapIn = 0.26 + 0.34 * 48 / 56
        let snapOut = 1.58 + 0.5 * 27.2 / 82
        let inward = spring(snapIn, 0.38, 1)
        let outward = spring(snapOut, 0.42, 1)
        let pinch = linear(0.26, 0.6)
        let spread = linear(1.58, 2.08)
        let zoom = 0.08 * (1 - exp(-spread * 164 / 68))
        let scale = 1 - min(0.32, pinch * 56 / 150) * (1 - inward) + min(0.044, zoom) * (1 - outward)
        return ZStack {
            deck(Self.viewTabs, grid: inward - outward, scale: scale)
            ForEach([-1.0, 1.0], id: \.self) { sign in
                finger(200 + (75 - 28 * pinch) * sign, 300, 0.29, 0.76)
                finger(200 + (34 + 41 * spread) * sign, 300, 1.61, 2.18)
            }
        }
    }

    private static let hand = TabGroupHand(size: CGSize(width: 275, height: 396), corner: 30,
                                          count: 3, gridShare: (3.4 - 2.25) / 2.75)

    func member(_ i: Int, outer: CGRect, focus: Double, open: Double) -> some View {
        let hand = Self.hand
        let behind = 2 - i
        let folded = 1 - open
        let target = slot(i, focus)
        let factor = outer.width / 275
        let w = hand.width * factor
        let x = (outer.maxX - w + hand.shift(behind: behind) * factor) * folded + target.minX * open
        let y = (outer.minY - hand.lift(behind: behind) * factor) * folded + target.minY * open
        let frame = CGRect(x: x, y: y, width: w * folded + target.width * open,
                           height: outer.height * folded + target.height * open)
        return tab(["collection", "shelf", "table"][i], frame,
                   label: max(0, 1 - abs(Double(i) - focus) * 1.55) * max(0, 2 * open - 1),
                   angle: hand.angle(behind: behind).degrees * folded,
                   scale: hand.scale(behind: behind) * folded + open, dim: Double(behind) * 0.075 * folded,
                   pageWidth: outer.width * folded + target.width * open)
    }

    var groups: some View {
        let focus = 1 + dragPhase(0.45, 1.1) - dragPhase(6.32, 6.92)
        let edge = dragPhase(4.82, 5.5)
        let open = spring(2.18, 0.46, 0.86) * (1 - 0.54 * edge) * (1 - spring(5.5, 0.38, 0.9))
        let swipe = dragPhase(3.45, 4.1)
        let inside = 2 - (200 * swipe + 10 * spring(4.1, 0.32, 0.88)) / 210
        let outer = slot(2, focus)
        return ZStack {
            overview
            tab("article", slot(0, focus), label: 0).opacity(1 - open)
            tab("guide", slot(1, focus), label: max(0, 1 - (focus - 1) * 1.55)).opacity(1 - open)
            Label("Underwood", systemImage: "square.stack").position(x: outer.minX + 90, y: 81)
                .opacity(max(0, 1 - 2 * open) * max(0, 1 - (2 - focus) * 1.55))
            HStack {
                Image(systemName: "chevron.left").frame(width: 44, height: 44).floatingGlassCapsule()
                Label("Underwood", systemImage: "square.stack")
                Image(systemName: "chevron.down")
            }.position(x: 130, y: 32).opacity(min(1, max(0, (open - 0.45) / 0.4)))
            ForEach(0..<3) { i in member(i, outer: outer, focus: inside, open: open) }
            finger(310 - 210 * dragPhase(0.45, 1.1), 300, 0.4, 1.1)
            finger(200, 298, 2, 2.2)
            finger(100 + 200 * swipe, 300, 3.4, 4.1)
            finger(16 + 216 * edge, 300, 4.82, 5.5)
            finger(100 + 200 * dragPhase(6.32, 6.92), 300, 6.32, 6.92)
        }
    }

    // MARK: Incoming links

    var links: some View {
        let app = progress(0.8, 1.16) - progress(6.36, 6.64)
        // The sheet travels with Tara and starts rising during the app switch.
        let sheet = progress(0.8, 1.51) - spring(5.34, 0.34, 0.9)
        let scroll = dragPhase(3.72, 4.18)
        let reach = progress(4.62, 4.92)
        return ZStack {
            ZStack {
                deck(Self.linkTabs, grid: 0)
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
        let menu = spring(0.58, 0.36, 0.9) - spring(1.66, 0.26, 0.9)
        let list = spring(1.9, 0.32, 0.9) - spring(2.74, 0.28, 0.9)
        let popup = spring(2.92, 0.38, 0.88) - spring(5.48, 0.36, 0.9)
        let discount = spring(6.16, 0.46, 0.86)
        let flash = sin(.pi * progress(6.16, 6.96))
        return ZStack {
            // Make room for the discount line between the description and size choices.
            Color(red: 239 / 255, green: 240 / 255, blue: 234 / 255)
            page("offer").frame(height: 372, alignment: .top).clipped().position(x: 200, y: 186)
            page("offer").frame(height: 248, alignment: .bottom).clipped().position(x: 200, y: 496 + 30 * discount)
            Text(verbatim: "€\(Int((740 - 74 * discount).rounded()))")
                .font(.system(size: 21, weight: .bold, design: .rounded))
                .foregroundStyle(flash > 0.4 ? .white : .black)
                .frame(width: 72, height: 32).background(.orange.opacity(flash), in: Capsule())
                .scaleEffect(1 + 0.13 * sin(.pi * progress(6.16, 6.74))).position(x: 344, y: 331)
            Text("SORA10 applied · you save €74").font(.system(size: 12, weight: .semibold))
                .foregroundStyle(Color(red: 0.66, green: 0.27, blue: 0.13))
                .padding(.horizontal, 9).padding(.vertical, 4)
                .background(Color(red: 0.98, green: 0.89, blue: 0.85), in: RoundedRectangle(cornerRadius: 8))
                .frame(width: 356, alignment: .leading).position(x: 200, y: 388).opacity(discount)
            chrome("underwood.shop")
            Color.black.opacity(0.28 * max(menu, list, popup))
            if menu > 0 { NewsMenu(time: 0, domain: "underwood.shop").offset(y: 590 * (1 - menu)) }
            if list > 0 { extensionList.offset(y: 165 + 310 * (1 - list)) }
            if popup > 0 { coupon.offset(y: 84 + 470 * (1 - popup)) }
            finger(355, 572, 0.34, 0.5)
            let reach = pow(1 - linear(1.14, 1.42), 3)
            finger(289 + 80 * reach, NewsMenu.extensionsY + 96 * reach, 1.26, 1.64)
            let select = pow(1 - linear(2.2, 2.46), 3)
            finger(200 + 34 * select, 438 + 30 * select, 2.32, 2.68)
            let apply = pow(1 - linear(4.56, 4.84), 3)
            finger(200 - 26 * apply, 550 + 42 * apply, 4.68, 5.16, dark: true)
        }
    }

    var extensionList: some View {
        VStack(spacing: 10) {
            Text("Extensions").font(.headline).frame(maxWidth: .infinity)
                .overlay(alignment: .leading) { Image(systemName: "chevron.left").padding(.leading, 14) }
            VStack(spacing: 0) {
                ForEach(["coupon", "watch"], id: \.self) { icon in
                    HStack {
                        Image("news_" + icon).resizable().frame(width: 28, height: 28).clipShape(RoundedRectangle(cornerRadius: 10))
                        Text(icon == "coupon" ? "Coupon Finder" : "Price Watch")
                        Spacer()
                    }.padding(.horizontal).frame(height: 56)
                }
            }.background(.black.opacity(0.048), in: RoundedRectangle(cornerRadius: 26))
            NewsAddress(domain: "underwood.shop").floatingGlassCapsule()
        }.padding(18).frame(width: 384, height: 274).floatingGlassPanel(cornerRadius: 40)
    }

    var coupon: some View {
        let applied = t >= 5.08
        return VStack(spacing: 0) {
            Capsule().fill(.black.opacity(0.2)).frame(width: 36, height: 5).padding(.top, 8)
            Text("Coupon Finder").font(.headline).frame(maxWidth: .infinity, minHeight: 40)
                .overlay(alignment: .leading) {
                    Image(systemName: "xmark").font(.system(size: 14)).frame(width: 34, height: 34)
                        .background(.black.opacity(0.07), in: Circle())
                }.padding(.top, 15)
            Image("news_coupon").resizable().frame(width: 58, height: 58)
                .clipShape(RoundedRectangle(cornerRadius: 16)).shadow(radius: 8, y: 4).padding(.top, 10)
            Text("Code found").font(.system(size: 26, weight: .bold)).padding(.top, 14)
            Text("10% off your order at underwood.shop").font(.system(size: 14))
                .foregroundStyle(.secondary).multilineTextAlignment(.center).frame(width: 240).padding(.top, 4)
            Spacer()
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("SORA10").font(.system(size: 21, weight: .bold, design: .monospaced))
                    Text("Saves €74 on your order").font(.system(size: 13)).foregroundStyle(.secondary)
                }
                Spacer()
                Text("10% off").font(.system(size: 12, weight: .semibold)).foregroundStyle(.white)
                    .padding(.horizontal, 10).padding(.vertical, 7)
                    .background(Color(red: 0.77, green: 0.33, blue: 0.18), in: Capsule())
            }.padding().background(.white, in: RoundedRectangle(cornerRadius: 22))
            HStack {
                if applied { Image(systemName: "checkmark") }
                Text(applied ? "Applied" : "Apply code")
            }.foregroundStyle(.white).frame(maxWidth: .infinity, minHeight: 50)
                .background(applied ? Color(red: 0.18, green: 0.42, blue: 0.29) : Color(white: 0.1), in: Capsule())
                .scaleEffect((5.00...5.14).contains(t) ? 0.96 : 1).padding(.top, 14).padding(.bottom, 36)
        }.padding(.horizontal, 22).frame(width: 384, height: 436)
            .background(Color(red: 0.984, green: 0.969, blue: 0.941), in: RoundedRectangle(cornerRadius: 40))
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

    enum Kind { case wide, small, row }
    struct Slot {
        let rect: CGRect
        let kind: Kind
    }

    struct Layout {
        var slots: [PageMenuItem: Slot] = [:]
        var cards: [CGRect] = []
        var height = 20.0

        init(_ top: [PageMenuItem], _ rows: [PageMenuItem], _ bottom: [PageMenuItem]) {
            tiles(top)
            let groups = rows.first == .splitView ? [rows] : [Array(rows.prefix(3)), Array(rows.dropFirst(3).prefix(2)), Array(rows.dropFirst(5))]
            for group in groups where !group.isEmpty {
                cards.append(CGRect(x: 18, y: height, width: 348, height: Double(group.count) * 44))
                for item in group {
                    slots[item] = Slot(rect: CGRect(x: 18, y: height, width: 348, height: 44), kind: .row)
                    height += 44
                }
                height += 8
            }
            tiles(bottom)
            height += 78
        }

        mutating func tiles(_ items: [PageMenuItem]) {
            guard !items.isEmpty else { return }
            let columns = items.count > 4 ? items.count / 2 : items.count
            let wide = items.count <= 2
            let h = wide ? 48.0 : 60.0
            let step = 356 / Double(columns)
            for i in items.indices {
                let x = 18 + Double(i % columns) * step
                let rect = CGRect(x: x, y: height, width: step - 8, height: h)
                slots[items[i]] = Slot(rect: rect, kind: wide ? .wide : .small)
                if i % columns == columns - 1 { height += h + 8 }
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
            Layout([.downloads, .history, .find, .extensions],
                   [.siteSettings, .desktopSite, .pageZoom, .keepOpen, .splitView],
                   [.share, .save, .pin])
        ]
    }()
    static var splitY: Double { 612 - layouts[0].height + layouts[0].slots[.splitView]!.rect.midY }
    static var extensionsY: Double { 612 - layouts[0].height + layouts[0].slots[.extensions]!.rect.midY }

    var body: some View {
        let index = Int(time / 1.67) % Self.layouts.count
        let a = Self.layouts[index]
        let b = Self.layouts[(index + 1) % Self.layouts.count]
        let dt = max(0, time.truncatingRemainder(dividingBy: 1.67) - 1.05)
        let p = springStep(dt, 0.44, 0.82)
        let height = a.height + (b.height - a.height) * p
        return ZStack {
            ForEach(0..<max(a.cards.count, b.cards.count), id: \.self) { i in
                let from = a.cards.indices.contains(i) ? a.cards[i] : b.cards[i]
                let to = b.cards.indices.contains(i) ? b.cards[i] : from
                let rect = mix(from, to, p)
                RoundedRectangle(cornerRadius: 26).fill(.black.opacity(0.048))
                    .frame(width: rect.width, height: rect.height).position(x: rect.midX, y: rect.midY)
                    .opacity(i >= a.cards.count ? (p - 0.45) / 0.45 : i >= b.cards.count ? 1 - p / 0.35 : 1)
            }
            ForEach(PageMenuItem.allCases) { item in
                if let from = a.slots[item] ?? b.slots[item], let to = b.slots[item] ?? a.slots[item] {
                    action(item, from, to, p)
                        .opacity(a.slots[item] == nil ? (p - 0.5) / 0.45 : b.slots[item] == nil ? 1 - p / 0.32 : 1)
                }
            }
            NewsAddress(domain: domain).frame(width: 348).floatingGlassCapsule().position(x: 192, y: height - 45)
        }
        .frame(width: 384, height: height)
        .floatingGlassPanel(cornerRadius: 40)
        .position(x: 200, y: 612 - height / 2)
    }

    func mix(_ a: CGRect, _ b: CGRect, _ p: Double) -> CGRect {
        CGRect(x: a.minX + (b.minX - a.minX) * p, y: a.minY + (b.minY - a.minY) * p,
               width: a.width + (b.width - a.width) * p, height: a.height + (b.height - a.height) * p)
    }

    @ViewBuilder func face(_ item: PageMenuItem, _ kind: Kind) -> some View {
        let names = PageMenuNames()
        if kind == .small {
            VStack(spacing: 5) {
                PageMenuIcon(item: item, size: 20)
                names.shortTitle(item).font(.system(size: 11, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.7)
            }
        } else {
            HStack(spacing: 12) {
                PageMenuIcon(item: item, size: 17).frame(width: 24)
                names.title(item).font(.system(size: 16, weight: .medium)).lineLimit(1)
                Spacer(minLength: 0)
                if item == .siteSettings { Image(systemName: "chevron.right").opacity(0.35) }
                if item == .pageZoom { Text("−    100%    +") }
            }.padding(.horizontal, 14)
        }
    }

    func action(_ item: PageMenuItem, _ a: Slot, _ b: Slot, _ p: Double) -> some View {
        let rect = mix(a.rect, b.rect, p)
        let tile = (a.kind == .row ? 0 : 1 - p) + (b.kind == .row ? 0 : p)
        return ZStack {
            RoundedRectangle(cornerRadius: 26).fill(.black.opacity(0.048 * max(0, tile)))
            face(item, a.kind).opacity(a.kind == b.kind ? 1 : 1 - (p - 0.22) / 0.36)
            if a.kind != b.kind { face(item, b.kind).opacity((p - 0.42) / 0.36) }
        }.frame(width: rect.width, height: rect.height).clipped().position(x: rect.midX, y: rect.midY)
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
