import SwiftUI
import UniformTypeIdentifiers

struct UserScriptsPage: View {
    let scheme: ColorScheme
    private let store = UserScriptStore.shared
    @State private var draft: UserScript?
    @State private var importing = false
    @State private var failure: String?

    var body: some View {
        SettingsSubpage(title: "Userscripts", scheme: scheme) {
            if store.unreadable {
                Text("Saved scripts couldn’t be read. They won’t run until the file can be read again.")
            } else {
                if !store.scripts.isEmpty {
                    VStack(spacing: 0) {
                        ForEach(store.scripts) { item in
                            HStack {
                                Button { draft = item } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(verbatim: (try? item.scope().title) ?? item.name)
                                            .font(.body.weight(.medium))
                                        Text("Edit script").font(.subheadline).foregroundStyle(.secondary)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                Toggle("Enable script", isOn: Binding(get: { item.enabled }, set: { enabled in
                                    var updated = item
                                    updated.enabled = enabled
                                    do { try store.save(updated) } catch { failure = error.localizedDescription }
                                }))
                                .labelsHidden()
                                .tint(Palette.switchOn)
                                .accessibilityLabel(Text(verbatim: (try? item.scope().title) ?? item.name))
                            }
                            .padding(16)
                            if item.id != store.scripts.last?.id { SettingsHairline(scheme: scheme) }
                        }
                    }
                    .groupedCard(scheme)
                }
                VStack(spacing: 0) {
                    Button { draft = UserScript() } label: {
                        SettingsRow(title: "Write or Paste Script", systemImage: "plus", scheme: scheme) { EmptyView() }
                    }
                    SettingsHairline(scheme: scheme)
                    Button { importing = true } label: {
                        SettingsRow(title: "Import from Files", systemImage: "folder", scheme: scheme) { EmptyView() }
                    }
                }
                .buttonStyle(PressedButtonStyle())
                .groupedCard(scheme)
                Text("Use standalone JavaScript or a .user.js file with @grant none. Scripts run in the main page only, outside private tabs. Reload open pages after making changes.")
                    .font(.subheadline)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.javaScript, .plainText]) { result in
            do {
                let url = try result.get()
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                let handle = try FileHandle(forReadingFrom: url)
                defer { try? handle.close() }
                guard let data = try handle.read(upToCount: UserScript.maxBytes + 1),
                      data.count <= UserScript.maxBytes, let source = String(data: data, encoding: .utf8) else {
                    throw UserScript.Invalid("Choose a UTF-8 JavaScript file up to 512 KB.")
                }
                draft = UserScript(source: source)
            } catch { failure = error.localizedDescription }
        }
        .sheet(item: $draft) { item in
            UserScriptEditor(script: item, existing: store.scripts.contains { $0.id == item.id })
        }
        .alert("Userscripts", isPresented: Binding(get: { failure != nil }, set: { if !$0 { failure = nil } })) {
            Button("OK") {}
        } message: { Text(verbatim: failure ?? "") }
    }
}

private struct UserScriptEditor: View {
    @State var script: UserScript
    let existing: Bool
    @Environment(\.dismiss) private var dismiss
    @State private var failure: String?
    @State private var removing = false
    @State private var reviewing = false

    var body: some View {
        NavigationStack {
            Form {
                if reviewing, let scope = try? script.scope() {
                    Section("Can read and change data on") {
                        Text(verbatim: scope.title).bold()
                        ForEach(scope.matches, id: \.self) { Text(verbatim: $0) }
                    }
                    if !scope.exclusions.isEmpty {
                        Section("Except") {
                            ForEach(scope.exclusions, id: \.self) { Text(verbatim: $0) }
                        }
                    }
                    Section {
                        Text("Only save code you trust. It can read passwords and other information you enter on matching pages and send data to others.")
                        Toggle("Enable script", isOn: $script.enabled)
                            .tint(Palette.switchOn)
                    }
                } else {
                    Section {
                        TextField("Name (optional)", text: $script.name)
                        if !script.source.contains("==UserScript==") || (try? script.scope()) == nil || !script.site.isEmpty {
                            TextField("Website, e.g. example.com", text: $script.site)
                                .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        }
                    } footer: {
                        Text("Without @match or @include, enter one exact domain. Website rules in the script take priority.")
                    }
                    Section("JavaScript") {
                        ScriptSourceEditor(source: $script.source)
                            .frame(height: 280)
                    }
                    if existing {
                        Button("Remove Script", role: .destructive) { removing = true }
                            .tint(Palette.destructive)
                    }
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle(reviewing ? "Review Access" : existing ? "Edit Script" : "New Script")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(reviewing ? "Back" : "Cancel") {
                        if reviewing { reviewing = false } else { dismiss() }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(reviewing ? "Save" : "Review") {
                        do {
                            if reviewing {
                                try UserScriptStore.shared.save(script)
                                dismiss()
                            } else {
                                try script.validate()
                                reviewing = true
                            }
                        } catch { failure = error.localizedDescription }
                    }
                }
            }
            .confirmationDialog("Remove this script?", isPresented: $removing, titleVisibility: .visible) {
                Button("Remove Script", role: .destructive) {
                    do { try UserScriptStore.shared.remove(script.id); dismiss() }
                    catch { failure = error.localizedDescription }
                }
            }
            .alert("Userscript", isPresented: Binding(get: { failure != nil }, set: { if !$0 { failure = nil } })) {
                Button("OK") {}
            } message: { Text(verbatim: failure ?? "") }
        }
    }
}

/// System smart punctuation changes valid JavaScript while typing.
private struct ScriptSourceEditor: UIViewRepresentable {
    @Binding var source: String

    func makeCoordinator() -> Coordinator { Coordinator(source: $source) }

    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
        view.backgroundColor = .clear
        view.font = UIFontMetrics.default.scaledFont(for: .monospacedSystemFont(ofSize: 16, weight: .regular))
        view.adjustsFontForContentSizeCategory = true
        view.autocorrectionType = .no
        view.autocapitalizationType = .none
        view.smartQuotesType = .no
        view.smartDashesType = .no
        view.smartInsertDeleteType = .no
        view.spellCheckingType = .no
        view.keyboardDismissMode = .interactive
        view.accessibilityLabel = "JavaScript"
        view.delegate = context.coordinator
        return view
    }

    func updateUIView(_ view: UITextView, context: Context) {
        if view.text != source { view.text = source }
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        let source: Binding<String>
        init(source: Binding<String>) { self.source = source }
        func textViewDidChange(_ textView: UITextView) { source.wrappedValue = textView.text }
    }
}
