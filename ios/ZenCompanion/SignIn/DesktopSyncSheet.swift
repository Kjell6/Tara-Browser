import SwiftUI

/// Setting up Desktop Sync: which browser runs on the computer, then that
/// browser's own way in. Only reached while signed out.
struct DesktopSyncSheet: View {
    /// Chosen in Settings already: the sheet starts with its way in.
    var start: DesktopBrowser?
    /// Saves the finished account. Returns nil once the app is signed in, or
    /// the message to show when the session could not be stored.
    var onSuccess: (AccountSnapshot) -> String?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        NavigationStack {
            if let start {
                setup(start, onClose: { dismiss() })
            } else {
                picker
            }
        }
    }

    private var picker: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                DesktopBrowserChoice(scheme: scheme) { browser, row in
                    NavigationLink(value: browser) { row }
                }

                Text(DesktopSyncText.disclaimer(for: nil))
                    .zenFont(14, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 4)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
        }
        .background(Palette.groupedBackground(scheme).ignoresSafeArea())
        .navigationTitle(Text("desktop_sync.title"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                ToolbarIconButton(systemName: "xmark", accessibilityKey: "common.cancel") { dismiss() }
            }
        }
        .navigationDestination(for: DesktopBrowser.self) { setup($0, onClose: nil) }
    }

    @ViewBuilder
    private func setup(_ browser: DesktopBrowser, onClose: (() -> Void)?) -> some View {
        switch browser {
        case .zen: MozillaSignInView(onSuccess: onSuccess, onDone: { dismiss() }, onClose: onClose)
        case .ardia: ArdiaSetupView(onSuccess: onSuccess, onDone: { dismiss() }, onClose: onClose)
        }
    }
}

/// The question which browser runs on the computer, one card for each. The
/// caller makes the card a button or a link.
struct DesktopBrowserChoice<Card: View>: View {
    let scheme: ColorScheme
    @ViewBuilder var card: (DesktopBrowser, DesktopBrowserRow) -> Card

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            Text("desktop_sync.pick.title")
                .zenFont(22, weight: .bold, design: .rounded)
                .foregroundStyle(Palette.ink(scheme))
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 4)

            VStack(spacing: 12) {
                ForEach(DesktopBrowser.allCases) { browser in
                    card(browser, DesktopBrowserRow(browser: browser, scheme: scheme))
                        .buttonStyle(PressedButtonStyle())
                        .groupedCard(scheme)
                        .accessibilityIdentifier("desktop-sync-\(browser.rawValue)")
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct DesktopBrowserRow: View {
    let browser: DesktopBrowser
    let scheme: ColorScheme

    var body: some View {
        HStack(spacing: 14) {
            Image(browser.logoAsset)
                .resizable()
                .scaledToFit()
                .frame(width: 40, height: 40)
                .accessibilityHidden(true)

            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: browser.name)
                    .zenFont(17, weight: .semibold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme))
                Text(DesktopSyncText.howToConnect(browser))
                    .zenFont(14, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .multilineTextAlignment(.leading)

            Spacer(minLength: 8)

            Image(systemName: "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(Palette.ink(scheme).opacity(0.3))
        }
        .listRowFrame()
        .contentShape(Rectangle())
    }
}
