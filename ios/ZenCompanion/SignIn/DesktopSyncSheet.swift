import SwiftUI

/// Setting up Desktop Sync: which browser runs on the computer, then that
/// browser's own way in. Switching from Settings starts at the other browser's
/// way in; the connected one goes once that is done.
struct DesktopSyncSheet: View {
    var browser: DesktopBrowser?
    /// Saves the finished account. Returns nil once the app is signed in, or
    /// the message to show when the session could not be stored.
    var onSuccess: (AccountSnapshot) -> String?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        NavigationStack {
            if let browser {
                setup(browser, onCancel: { dismiss() })
            } else {
                picker
            }
        }
    }

    @ViewBuilder
    private func setup(_ browser: DesktopBrowser, onCancel: (() -> Void)? = nil) -> some View {
        switch browser {
        case .zen: MozillaSignInView(onSuccess: onSuccess, onDone: { dismiss() }, onCancel: onCancel)
        case .ardia: ArdiaSetupView(onSuccess: onSuccess, onDone: { dismiss() }, onCancel: onCancel)
        }
    }

    private var picker: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Text("desktop_sync.pick.title")
                    .zenFont(22, weight: .bold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme))
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.horizontal, 4)

                VStack(spacing: 12) {
                    ForEach(DesktopBrowser.allCases) { browser in
                        NavigationLink(value: browser) { row(browser) }
                            .buttonStyle(PressedButtonStyle())
                            .groupedCard(scheme)
                            .accessibilityIdentifier("desktop-sync-\(browser.rawValue)")
                    }
                }

                VStack(alignment: .leading, spacing: 8) {
                    Text("desktop_sync.pick.note")
                    Text(DesktopSyncText.disclaimer(for: nil))
                }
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
        .navigationDestination(for: DesktopBrowser.self) { setup($0) }
    }

    private func row(_ browser: DesktopBrowser) -> some View {
        ListRow(
            title: Text(verbatim: browser.name),
            systemImage: browser.usesMozillaAccount ? "person.crop.circle" : "folder",
            subtitle: Text(DesktopSyncText.howToConnect(browser)),
            tint: Palette.ink(scheme),
            secondary: Palette.ink(scheme).opacity(0.65)
        ) {
            Image(systemName: "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(Palette.ink(scheme).opacity(0.3))
        }
    }
}
