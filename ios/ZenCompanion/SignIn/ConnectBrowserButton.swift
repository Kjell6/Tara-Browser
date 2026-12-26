import SwiftUI

/// The way into Desktop Sync, one capsule in two parts: the browser almost
/// everyone uses is one tap, the others are in the list attached to it.
struct ConnectBrowserButton: View {
    /// `full` is the onboarding's main button, `compact` the pill in the spaces.
    enum Size { case full, compact }

    let size: Size
    let scheme: ColorScheme
    let onConnect: (DesktopBrowser) -> Void

    @State private var showsOthers = false
    /// Tapped in the list, which is still closing.
    @State private var picked: DesktopBrowser?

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
                // Less at the front: the logo brings a margin of its own.
                .padding(.leading, isFull ? 12 : 15)
                .padding(.trailing, isFull ? 15 : 17)
                .frame(maxWidth: isFull ? .infinity : nil, minHeight: isFull ? 56 : 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(PressedButtonStyle())
            .accessibilityIdentifier("connect-\(DesktopBrowser.suggested.rawValue)")

            Rectangle()
                .fill(ink.opacity(0.35))
                .frame(width: 1, height: isFull ? 30 : 22)

            Button { showsOthers = true } label: {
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
                .background(ink.opacity(showsOthers ? 0.2 : 0))
                .contentShape(Rectangle())
            }
            .buttonStyle(PressedButtonStyle())
            // A popover, not a menu: a menu opens on top of the button it
            // belongs to.
            .popover(isPresented: $showsOthers, arrowEdge: isFull ? .bottom : .top) {
                others
                    .presentationCompactAdaptation(.popover)
                    // Its sheet can only come up once the list is gone.
                    .onDisappear {
                        guard let browser = picked else { return }
                        picked = nil
                        onConnect(browser)
                    }
            }
            .accessibilityLabel(Text("desktop_sync.other.title"))
            .accessibilityIdentifier("connect-other")
        }
        .foregroundStyle(ink)
        .modifier(DomedFill(shape: Capsule(style: .continuous), scheme: scheme, fill: Palette.accent(scheme)))
        .clipShape(Capsule(style: .continuous))
    }

    private var others: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("desktop_sync.other.title")
                .zenFont(15, weight: .medium, design: .rounded)
                .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                .accessibilityAddTraits(.isHeader)
            ForEach(DesktopBrowser.others) { browser in
                Button {
                    picked = browser
                    showsOthers = false
                } label: {
                    HStack(spacing: 12) {
                        Image(browser.logoAsset)
                            .resizable()
                            .scaledToFit()
                            .frame(width: 32, height: 32)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(verbatim: browser.name)
                                .zenFont(17, weight: .semibold, design: .rounded)
                                .foregroundStyle(Palette.ink(scheme))
                            Text(DesktopSyncText.howToConnect(browser))
                                .zenFont(14, design: .rounded)
                                .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                        }
                        .fixedSize()
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(PressedButtonStyle())
                .accessibilityIdentifier("connect-\(browser.rawValue)")
            }
        }
        .padding(18)
    }
}
