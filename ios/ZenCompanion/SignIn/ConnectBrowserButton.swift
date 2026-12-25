import SwiftUI

/// The way into Desktop Sync, one capsule in two parts: the browser almost
/// everyone uses is one tap, the others are in the menu attached to it.
struct ConnectBrowserButton: View {
    /// `full` is the onboarding's main button, `compact` the pill in the spaces.
    enum Size { case full, compact }

    let size: Size
    let scheme: ColorScheme
    let onConnect: (DesktopBrowser) -> Void

    private var isFull: Bool { size == .full }
    private var ink: Color { Palette.onAccent(scheme) }

    var body: some View {
        HStack(spacing: 0) {
            Button { onConnect(.suggested) } label: {
                HStack(spacing: isFull ? 10 : 8) {
                    Image(DesktopBrowser.suggested.logoAsset)
                        .resizable()
                        .scaledToFit()
                        .frame(width: isFull ? 28 : 22, height: isFull ? 28 : 22)
                        .accessibilityHidden(true)
                    Text("desktop_sync.connect \(DesktopBrowser.suggested.name)")
                        .zenFont(isFull ? 17 : 15, weight: .semibold, design: .rounded)
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                }
                .padding(.leading, isFull ? 20 : 18)
                .padding(.trailing, isFull ? 12 : 16)
                .frame(maxWidth: isFull ? .infinity : nil, minHeight: isFull ? 56 : 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(PressedButtonStyle())
            .accessibilityIdentifier("connect-\(DesktopBrowser.suggested.rawValue)")

            Rectangle()
                .fill(ink.opacity(0.35))
                .frame(width: 1, height: isFull ? 30 : 22)

            Menu {
                Section("desktop_sync.other.title") {
                    ForEach(DesktopBrowser.others) { browser in
                        Button { onConnect(browser) } label: {
                            Text(verbatim: browser.name)
                            Text(DesktopSyncText.howToConnect(browser))
                            if let logo = Self.menuLogo(browser) {
                                Image(uiImage: logo).renderingMode(.original)
                            }
                        }
                    }
                }
            } label: {
                HStack(spacing: 5) {
                    Text("desktop_sync.other")
                        .zenFont(isFull ? 16 : 15, weight: .medium, design: .rounded)
                        .lineLimit(1)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundStyle(ink.opacity(0.9))
                .padding(.leading, isFull ? 20 : 12)
                .padding(.trailing, isFull ? 24 : 16)
                .frame(minHeight: isFull ? 56 : 44)
                .contentShape(Rectangle())
            }
            .accessibilityLabel(Text("desktop_sync.other.title"))
            .accessibilityIdentifier("connect-other")
        }
        .foregroundStyle(ink)
        .modifier(DomedFill(shape: Capsule(style: .continuous), scheme: scheme, fill: Palette.accent(scheme)))
        .clipShape(Capsule(style: .continuous))
    }

    /// A menu draws a picture at its own size, so the logo comes small.
    private static func menuLogo(_ browser: DesktopBrowser) -> UIImage? {
        guard let logo = UIImage(named: browser.logoAsset) else { return nil }
        let size = CGSize(width: 28, height: 28)
        return UIGraphicsImageRenderer(size: size).image { _ in
            logo.draw(in: CGRect(origin: .zero, size: size))
        }
    }
}
