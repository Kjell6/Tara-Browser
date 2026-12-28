import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Ardia's way into Desktop Sync: the folder it syncs through and the 24
/// words that unlock it.
struct ArdiaSetupView: View {
    var onSuccess: (AccountSnapshot) -> String?
    var onDone: () -> Void
    /// Set where this is the first page of its sheet, with nothing to go back to.
    var onClose: (() -> Void)?
    var onLater: (() -> Void)? = nil

    @Environment(\.colorScheme) private var scheme
    @State private var model = ArdiaSetupModel()
    @State private var isPickingFolder = false
    @State private var connecting: Task<Void, Never>?
    @FocusState private var isTyping: Bool

    private var ink: Color { Palette.ink(scheme) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Text("ardia.setup.intro")
                    .zenFont(15, design: .rounded)
                    .foregroundStyle(ink.opacity(0.8))
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 4)

                section("ardia.setup.folder", footer: Text("ardia.setup.folder.hint")) {
                    Button { isPickingFolder = true } label: {
                        ListRow(
                            title: model.folderName.map { Text(verbatim: $0) } ?? Text("ardia.setup.folder.choose"),
                            systemImage: "folder",
                            tint: ink,
                            secondary: ink.opacity(0.65)
                        ) {
                            Image(systemName: model.folder == nil ? "chevron.right" : "checkmark")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(model.folder == nil ? ink.opacity(0.3) : Palette.accent(scheme))
                        }
                    }
                    .buttonStyle(PressedButtonStyle())
                    .groupedCard(scheme)
                    .accessibilityIdentifier("ardia-folder")
                }

                section("ardia.setup.phrase", footer: Text("ardia.setup.phrase.kept")) {
                    phraseCard
                    if let error = model.phraseError { message(error) }
                }

                if let error = model.error { message(error) }
            }
            .disabled(model.isConnecting)
            .padding(20)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Palette.groupedBackground(scheme).ignoresSafeArea())
        .safeAreaInset(edge: .bottom) { connectButton }
        .navigationTitle(Text("ardia.setup.title"))
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(model.isConnecting)
        .interactiveDismissDisabled(model.isConnecting)
        .toolbar {
            if let onLater, !model.isConnecting {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("onboarding.later", action: onLater)
                }
            }
            if model.isConnecting {
                ToolbarItem(placement: .cancellationAction) {
                    ToolbarIconButton(systemName: "xmark", accessibilityKey: "common.cancel") { connecting?.cancel() }
                }
            } else if let onClose {
                ToolbarItem(placement: .cancellationAction) {
                    ToolbarIconButton(systemName: "xmark", accessibilityKey: "common.cancel", action: onClose)
                }
            }
        }
        .fileImporter(isPresented: $isPickingFolder, allowedContentTypes: [.folder]) { model.picked($0) }
        .onDisappear { connecting?.cancel() }
    }

    private var phraseCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            TextField("ardia.setup.phrase.placeholder", text: $model.phrase, axis: .vertical)
                .font(.system(.body, design: .monospaced))
                .foregroundStyle(ink)
                .lineLimit(4...8)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.asciiCapable)
                .focused($isTyping)
                .privacySensitive()
                .accessibilityIdentifier("ardia-phrase")
            HStack {
                Text("ardia.setup.phrase.count \(model.wordCount) \(ArdiaPhrase.wordCount)")
                    .zenFont(14, weight: .medium, design: .rounded)
                    .foregroundStyle(model.wordCount == ArdiaPhrase.wordCount ? Palette.accent(scheme) : ink.opacity(0.65))
                Spacer(minLength: 8)
                Button {
                    if let text = UIPasteboard.general.string { model.phrase = text }
                    isTyping = false
                } label: {
                    Label("ardia.setup.phrase.paste", systemImage: "doc.on.clipboard")
                        .zenFont(15, weight: .semibold, design: .rounded)
                        .foregroundStyle(Palette.accent(scheme))
                        .frame(minHeight: 32)
                        .contentShape(Rectangle())
                }
                .buttonStyle(PressedButtonStyle())
            }
        }
        .padding(ListRowMetrics.horizontalInset)
        .groupedCard(scheme)
    }

    private var connectButton: some View {
        Group {
            if model.isConnecting {
                HStack(spacing: 10) {
                    ProgressView()
                    Text("ardia.setup.connecting")
                        .zenFont(16, weight: .medium, design: .rounded)
                        .foregroundStyle(ink)
                }
                .frame(minHeight: 56)
            } else {
                PrimaryCapsuleButton(titleKey: "ardia.setup.connect", scheme: scheme, action: connect)
                    .disabled(!model.canConnect)
                    .opacity(model.canConnect ? 1 : 0.4)
                    .accessibilityIdentifier("ardia-connect")
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .background(Palette.groupedBackground(scheme))
    }

    private func connect() {
        isTyping = false
        connecting = Task {
            guard let account = await model.connect() else { return }
            if let message = onSuccess(account) {
                await model.saveFailed(account, message)
            } else {
                onDone()
            }
        }
    }

    private func section(
        _ title: LocalizedStringKey,
        footer: Text,
        @ViewBuilder content: () -> some View
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .zenFont(15, weight: .semibold, design: .rounded)
                .foregroundStyle(ink)
                .padding(.horizontal, 4)
            content()
            footer
                .zenFont(14, design: .rounded)
                .foregroundStyle(ink.opacity(0.65))
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 4)
        }
    }

    private func message(_ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Image(systemName: "exclamationmark.circle.fill")
                .foregroundStyle(.orange)
            Text(text)
                .foregroundStyle(ink)
                .fixedSize(horizontal: false, vertical: true)
        }
        .zenFont(15, design: .rounded)
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            Color.orange.opacity(scheme == .dark ? 0.16 : 0.12),
            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
        )
    }
}
