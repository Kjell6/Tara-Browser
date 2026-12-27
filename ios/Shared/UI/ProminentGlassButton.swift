import SwiftUI

/// A sheet's main action, full width: a prominent Liquid Glass button in
/// the ink colour on iOS 26, the domed ink pill before.
struct ProminentGlassButton: View {
    let title: Text
    let isWorking: Bool
    let isEnabled: Bool
    let scheme: ColorScheme
    let action: () -> Void

    var body: some View {
        if #available(iOS 26.0, *) {
            Button(action: action) {
                label
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                    .foregroundStyle(Palette.onInk(scheme))
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
            .controlSize(.large)
            .tint(Palette.ink(scheme))
            .disabled(!isEnabled)
        } else {
            Button(action: action) {
                label
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 16)
                    .foregroundStyle(Palette.onInk(scheme))
                    .modifier(DomedFill(
                        shape: Capsule(),
                        scheme: scheme,
                        fill: isEnabled ? Palette.ink(scheme) : Palette.ink(scheme).opacity(0.28)
                    ))
                    .contentShape(Capsule())
            }
            .buttonStyle(LiquidPressButtonStyle())
            .disabled(!isEnabled)
        }
    }

    @ViewBuilder
    private var label: some View {
        if isWorking {
            ProgressView().tint(Palette.onInk(scheme))
        } else {
            title
                .zenFont(17, weight: .semibold, design: .rounded)
        }
    }
}

/// Before iOS 26 the destination button is a bare title: the sheet draws
/// the domed pill around it. On iOS 26 the button is its own glass capsule.
struct LegacyPillChrome: ViewModifier {
    let scheme: ColorScheme

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content
        } else {
            content
                // The space icon's art sits inside its 24pt frame with a
                // transparent margin the system chevron does not have, so an
                // even pad reads a point heavier on the leading side. 17/18
                // keeps the white space either side of the pill equal.
                .padding(.leading, 17)
                .padding(.trailing, 18)
                .padding(.vertical, 11)
                .modifier(DomedFill(shape: Capsule(style: .continuous), scheme: scheme))
                .glassRimCapsule()
        }
    }
}
