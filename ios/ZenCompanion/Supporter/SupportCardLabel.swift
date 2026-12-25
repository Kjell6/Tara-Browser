import SwiftUI

/// The Support card on the main settings page: the title on the left, three
/// of the supporter app icons on the right, held like a hand of cards.
struct SupportCardLabel: View {
    let scheme: ColorScheme

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        Group {
            if dynamicTypeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 14) {
                    text
                    IconHand(scheme: scheme)
                        .frame(maxWidth: .infinity, alignment: .trailing)
                }
            } else {
                HStack(spacing: 8) {
                    text
                    Spacer(minLength: 0)
                    IconHand(scheme: scheme)
                }
            }
        }
        .padding(.leading, 18)
        .padding(.trailing, 14)
        .padding(.vertical, 11)
        .frame(minHeight: 88)
        .contentShape(Rectangle())
    }

    private var text: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text("Support Tara Browser")
                .zenFont(18, weight: .semibold, design: .rounded)
                .foregroundStyle(Palette.ink(scheme))
            Text("Tips and supporter app icons")
                .zenFont(12, design: .rounded)
                .foregroundStyle(Palette.ink(scheme).opacity(0.5))
        }
        .multilineTextAlignment(.leading)
        .fixedSize(horizontal: false, vertical: true)
    }
}

/// Halftone in front, ASCII and Spray fanned out behind it. Decoration only.
private struct IconHand: View {
    let scheme: ColorScheme

    private let size: CGFloat = 48

    var body: some View {
        ZStack {
            icon("AppIconASCII", side: -1)
            icon("AppIconSpray", side: 1)
            icon("AppIconHalftone", side: 0)
        }
        // The outer icons are turned and moved past their own layout frame.
        .frame(width: 98, height: 66)
        .accessibilityHidden(true)
    }

    private func icon(_ name: String, side: CGFloat) -> some View {
        Image(name)
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .scaleEffect(side == 0 ? 1 : 0.92, anchor: Self.pivot)
            .rotationEffect(.degrees(side * 24), anchor: Self.pivot)
            .offset(x: side * size * 0.14, y: -3)
            .shadow(color: .black.opacity(scheme == .dark ? 0.6 : 0.3), radius: 2.5)
            .shadow(color: .black.opacity(scheme == .dark ? 0.4 : 0.14), radius: 6)
    }

    /// Below the icons, where a hand would hold them.
    private static let pivot = UnitPoint(x: 0.5, y: 1.3)
}
