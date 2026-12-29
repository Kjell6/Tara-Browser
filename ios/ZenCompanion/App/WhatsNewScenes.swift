import SwiftUI

/// The moving pictures on the What's New cards. A new release adds its cases
/// here and draws them in `WhatsNewSceneView`; the sheet needs no change.
enum WhatsNewScene: Equatable {
    /// Stands in until the feature's own scene is drawn.
    case placeholder(symbol: String)
}

/// Draws a scene on a canvas of fixed size, so every scene is laid out once,
/// and scales it to the card.
struct WhatsNewSceneView: View {
    let scene: WhatsNewScene
    /// Only the page in front moves; a scene starts over when this turns true.
    let isPlaying: Bool

    static let canvas = CGSize(width: 400, height: 620)

    var body: some View {
        GeometryReader { geo in
            content
                .frame(width: Self.canvas.width, height: Self.canvas.height)
                .scaleEffect(min(geo.size.width / Self.canvas.width, geo.size.height / Self.canvas.height))
                .frame(width: geo.size.width, height: geo.size.height)
        }
    }

    @ViewBuilder
    private var content: some View {
        switch scene {
        case .placeholder(let symbol):
            Image(systemName: symbol)
                .font(.system(size: 120, weight: .medium))
                .foregroundStyle(Palette.ink(.light).opacity(0.35))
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
