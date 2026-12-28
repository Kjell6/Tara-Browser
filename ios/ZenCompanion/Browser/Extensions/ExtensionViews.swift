import SwiftUI
import WebKit
import UniformTypeIdentifiers

/// An extension's own icon on the app's row, or a puzzle piece without one.
struct ExtensionIcon: View {
    let image: UIImage?
    var side: CGFloat = 28

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image).resizable().scaledToFit()
            } else {
                Image(systemName: "puzzlepiece.extension")
                    .font(.system(size: side * 0.6, weight: .semibold))
                    .foregroundStyle(.secondary)
            }
        }
        .frame(width: side, height: side)
        .accessibilityHidden(true)
    }
}

/// What an extension may do, one line each.
struct ExtensionAccessList: View {
    let access: [ExtensionAccess]
    let scheme: ColorScheme

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(access, id: \.self) { line in
                HStack(alignment: .firstTextBaseline, spacing: ListRowMetrics.iconSpacing) {
                    Image(systemName: line.symbol)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(Palette.ink(scheme).opacity(0.6))
                        .frame(width: ListRowMetrics.iconWidth)
                    Text(verbatim: line.text)
                        .zenFont(15.5, weight: .medium, design: .rounded)
                        .foregroundStyle(Palette.ink(scheme))
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, ListRowMetrics.horizontalInset)
        .padding(.vertical, ListRowMetrics.verticalInset)
        .groupedCard(scheme)
    }
}

/// The system's close button where it exists; a plain word otherwise.
struct ExtensionCloseButton: View {
    let action: () -> Void

    var body: some View {
        if #available(iOS 26.0, *) {
            Button(role: .close, action: action)
        } else {
            Button(action: action) { Text("common.done") }
        }
    }
}

// MARK: - Over the browser

extension View {
    /// The extension sheets of the browser: installing, the action list and
    /// an extension's own pages.
    @ViewBuilder
    func extensionSheets(model: MiniBrowserModel, inLinkSheet: Bool) -> some View {
        if #available(iOS 18.4, *) {
            modifier(ExtensionSheetPresenter(model: model, inLinkSheet: inLinkSheet))
        } else {
            self
        }
    }
}

@available(iOS 18.4, *)
private struct ExtensionSheetPresenter: ViewModifier {
    let model: MiniBrowserModel
    let inLinkSheet: Bool
    private let center = ExtensionCenter.shared

    /// Only the browser in front shows it: the link sheet while it is up.
    private var sheet: Binding<ExtensionSheet?> {
        Binding {
            LinkSheet.shared.isShown == inLinkSheet ? center.sheet : nil
        } set: { sheet in
            if LinkSheet.shared.isShown == inLinkSheet { center.sheet = sheet }
        }
    }

    func body(content: Content) -> some View {
        content.sheet(item: sheet) { sheet in
            switch sheet {
            case .install(let id):
                ExtensionInstallSheet(source: .store(id)) { notice in
                    model.showNotice(notice, symbol: "puzzlepiece.extension")
                }
            case .popup(let popup):
                NavigationStack {
                    ExtensionPopupView(action: popup.action)
                        .id(popup.id)
                        .ignoresSafeArea(edges: .bottom)
                        .navigationTitle(Text(verbatim: popup.title))
                        .navigationBarTitleDisplayMode(.inline)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                ExtensionCloseButton { center.sheet = nil }
                            }
                        }
                }
                .presentationDetents([.large])
            case .page(let page):
                ExtensionPageSheet(page: page) { center.close(page) }
            }
        }
    }
}

/// "Add to Tara" on an extension listing.
struct ExtensionOffer: View {
    let page: URL?
    let scheme: ColorScheme

    var body: some View {
        if #available(iOS 18.4, *), let id = ExtensionStore.extensionID(on: page) {
            offer(id, installed: ExtensionCenter.shared.installed.first { $0.id == id })
        }
    }

    @available(iOS 18.4, *)
    @ViewBuilder
    private func offer(_ id: String, installed: InstalledExtension?) -> some View {
        if installed == nil || (installed?.isOn == true && installed?.heldVersion != nil) {
            let isUpdate = installed != nil
            let retry = isUpdate && installed?.failedUpdateVersion == installed?.heldVersion
            let updateTitle = retry ? "Update failed" : "Update available"
            HStack(spacing: 10) {
                Image(systemName: "puzzlepiece.extension")
                    .font(.system(size: 15, weight: .semibold))
                Text(verbatim: isUpdate ? updateTitle : ExtensionStore.name(for: id))
                    .zenFont(15, weight: .semibold, design: .rounded)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Button { ExtensionCenter.shared.sheet = .install(id) } label: {
                    Text(verbatim: isUpdate ? (retry ? "Retry" : "Review") : "Add to Tara")
                        .zenFont(14, weight: .bold, design: .rounded)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(Color.primary.opacity(0.12), in: Capsule())
                }
                .buttonStyle(PressedButtonStyle())
            }
            .foregroundStyle(.primary)
            .padding(.horizontal, 16)
            .frame(minHeight: 48)
            .liquidGlassCapsule(interactive: true)
            .floatingGlassShadow(scheme: scheme)
            .onAppear {
                // Start WebKit's grace period while the reader views the listing.
                if ExtensionCenter.shared.installed.isEmpty { _ = ExtensionCenter.shared.controller }
            }
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}

@available(iOS 18.4, *)
private struct ExtensionInstallSheet: View {
    enum Source {
        case store(String)
        case local(URL, replacing: String?)
    }

    let source: Source
    private var isLocal: Bool {
        if case .local = source { return true }
        return false
    }
    let onInstalled: (String) -> Void
    private var isUpdate: Bool {
        if case .ready(let candidate) = stage {
            return ExtensionCenter.shared.installed.contains { $0.id == candidate.id }
        }
        switch source {
        case .store(let id): return ExtensionCenter.shared.installed.contains { $0.id == id }
        case .local(_, let target): return target != nil
        }
    }

    private enum Stage {
        case loading
        case ready(ExtensionCandidate)
        case failed(ExtensionInstallError)
    }

    @State private var stage: Stage = .loading
    @State private var attempt = 0
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) { content }
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
                    .padding(.bottom, 24)
                    .frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
            .safeAreaInset(edge: .bottom) { button }
            .background(Palette.groupedBackground(scheme).ignoresSafeArea())
            .navigationTitle(Text(verbatim: isUpdate ? "Update Extension" : "Add Extension"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { ExtensionCloseButton { dismiss() } }
            }
        }
        .presentationDetents([.fraction(0.75), .large])
        .presentationDragIndicator(.visible)
        .task(id: attempt) { await prepare() }
        .onDisappear {
            // Installed, the package has moved and there is nothing to throw away.
            if case .ready(let candidate) = stage { ExtensionCenter.shared.discard(candidate) }
        }
    }

    @ViewBuilder
    private var content: some View {
        switch stage {
        case .loading:
            ProgressView { Text(verbatim: "Checking the extension…").zenFont(15, design: .rounded) }
                .controlSize(.large)
                .padding(.top, 60)
        case .ready(let candidate):
            VStack(spacing: 10) {
                ExtensionIcon(image: candidate.webExtension.icon(for: CGSize(width: 64, height: 64)), side: 64)
                Text(verbatim: candidate.webExtension.displayName ?? "Extension")
                    .zenFont(20, weight: .bold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme))
                    .multilineTextAlignment(.center)
                Text(verbatim: ExtensionStore.name(for: candidate.id) + " · " + (candidate.webExtension.version ?? ""))
                    .zenFont(13, design: .rounded)
                if let text = candidate.webExtension.displayDescription {
                    Text(verbatim: text)
                        .zenFont(14, design: .rounded)
                        .foregroundStyle(Palette.ink(scheme).opacity(0.7))
                        .multilineTextAlignment(.center)
                }
            }
            VStack(alignment: .leading, spacing: 8) {
                Text(verbatim: "It can")
                    .zenFont(13.5, weight: .semibold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.62))
                    .padding(.horizontal, 4)
                ExtensionAccessList(access: candidate.access, scheme: scheme)
                if !candidate.warnings.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Label("Compatibility issues", systemImage: "exclamationmark.triangle")
                            .font(.headline)
                        ForEach(candidate.warnings, id: \.self) { Text(verbatim: $0) }
                    }
                    .font(.subheadline)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .groupedCard(scheme)
                }
                if isLocal {
                    Text(isUpdate ? "Only reload files you trust. This file can access the extension’s saved data." :
                        "Only load files you trust. Local extensions don’t update automatically.")
                        .font(.subheadline)
                }
                Text("Some extensions need a page reload. Save your work before reloading.")
                    .font(.subheadline)
                if !isLocal || isUpdate {
                    Text(isLocal ? "Restoring the previous version won’t undo changes to saved data." :
                        "Store extensions update automatically. Restoring a previous version won’t undo changes to saved data.")
                        .font(.subheadline)
                }
                Text(verbatim: "Some features may not work on iPhone and iPad. Extensions never run in private tabs.")
                    .zenFont(12.5, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.6))
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 4)
            }
        case .failed(let error):
            VStack(spacing: 12) {
                Image(systemName: "puzzlepiece.extension")
                    .font(.system(size: 34, weight: .semibold))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.5))
                Text(verbatim: "Can't add this extension")
                    .zenFont(18, weight: .bold, design: .rounded)
                Text(verbatim: error.message)
                    .zenFont(15, design: .rounded)
                    .multilineTextAlignment(.center)
            }
            .foregroundStyle(Palette.ink(scheme))
            .padding(.top, 40)
        }
    }

    @ViewBuilder
    private var button: some View {
        switch stage {
        case .loading: EmptyView()
        case .ready(let candidate):
            wideButton(isUpdate ? (isLocal ? "Reload Extension" : "Update Extension") : "Add to Tara") {
                install(candidate)
            }
        case .failed(let error):
            if error == .download { wideButton("Try Again") { attempt += 1 } }
        }
    }

    private func wideButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(verbatim: title)
                .zenFont(17, weight: .semibold, design: .rounded)
                .foregroundStyle(Palette.background(scheme))
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Palette.ink(scheme), in: Capsule())
        }
        .buttonStyle(PressedButtonStyle())
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .background(Palette.groupedBackground(scheme).ignoresSafeArea())
    }

    private func prepare() async {
        stage = .loading
        do {
            let candidate: ExtensionCandidate
            switch source {
            case .local(let file, let target):
                candidate = try await ExtensionCenter.shared.localCandidate(from: file, replacing: target)
            case .store(let id):
                candidate = try await ExtensionCenter.shared.candidate(for: id)
            }
            if Task.isCancelled { ExtensionCenter.shared.discard(candidate) } else { stage = .ready(candidate) }
        } catch {
            stage = .failed((error as? ExtensionInstallError) ?? .download)
        }
    }

    private func install(_ candidate: ExtensionCandidate) {
        do {
            let updating = isUpdate
            let center = ExtensionCenter.shared
            try center.install(candidate)
            guard let staged = center.installed.first(where: { $0.id == candidate.id }) else { return }
            AppServices.haptics.selectionChanged()
            dismiss()
            Task { @MainActor in
                if await center.didStart(staged) {
                    onInstalled(updating ? "Updated \(staged.name)" : "Added \(staged.name)")
                } else {
                    onInstalled("Check \(staged.name) in Extensions")
                }
            }
        } catch {
            ExtensionCenter.shared.discard(candidate)
            stage = .failed((error as? ExtensionInstallError) ?? .storage)
        }
    }
}

/// Only the action itself leaves the menu. A WebKit popup or options page
/// waits for dismissal so it can present over the browser.
@available(iOS 18.4, *)
struct ExtensionActionRows: View {
    let closeMenu: (@escaping () -> Void) -> Void
    private let center = ExtensionCenter.shared
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        VStack(spacing: 0) {
            ForEach(center.enabled) { entry in
                row(entry)
                if let version = entry.heldVersion {
                    Button {
                        closeMenu { center.sheet = .install(entry.id) }
                    } label: {
                        Text(verbatim: entry.failedUpdateVersion == version ? "Retry update" : "Review update")
                            .font(.subheadline.weight(.medium))
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .padding(.leading, 56)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel(Text(verbatim: "Review update for \(entry.name)"))
                }
                if entry.id != center.enabled.last?.id {
                    Rectangle().fill(Palette.separator(scheme)).frame(height: 0.5).padding(.leading, 56)
                }
            }
        }
        .menuCard(scheme)
    }

    private func row(_ entry: InstalledExtension) -> some View {
        // Read, so a new icon or badge redraws the row.
        _ = center.actionChanges
        let action = center.action(of: entry.id)
        return HStack(spacing: 0) {
            Button { closeMenu { center.perform(entry.id) } } label: {
                HStack(spacing: 12) {
                    ExtensionIcon(
                        image: action?.icon(for: CGSize(width: 28, height: 28)) ?? center.icon(of: entry.id, size: 28)
                    )
                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: entry.name)
                            .lineLimit(1)
                            .truncationMode(.tail)
                            .zenFont(16, weight: .medium, design: .rounded)
                            .foregroundStyle(Palette.ink(scheme))
                            .multilineTextAlignment(.leading)
                        if center.enabled.contains(where: { $0.id != entry.id && $0.name == entry.name }) {
                            Text(verbatim: ExtensionStore.name(for: entry.id))
                                .zenFont(13, design: .rounded)
                        }
                    }
                    Spacer(minLength: 8)
                    if let badge = action?.badgeText, !badge.isEmpty {
                        Text(verbatim: badge)
                            .zenFont(13, weight: .semibold, design: .rounded)
                            .foregroundStyle(Palette.ink(scheme))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Palette.ink(scheme).opacity(0.1), in: Capsule())
                    }
                }
                .padding(.leading, 16)
                .padding(.vertical, 14)
                .contentShape(Rectangle())
            }
            .buttonStyle(PressedButtonStyle())
            .disabled(action?.isEnabled != true)

            if center.context(of: entry.id)?.optionsPageURL != nil {
                Button {
                    closeMenu {
                        if let page = center.optionsPage(of: entry.id) { center.sheet = .page(page) }
                    }
                } label: {
                    Image(systemName: "gearshape")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(Palette.ink(scheme).opacity(0.6))
                        .frame(width: 52, height: 52)
                        .contentShape(Rectangle())
                }
                .buttonStyle(PressedButtonStyle())
                .accessibilityLabel(Text(verbatim: "\(entry.name) options"))
            } else {
                Color.clear.frame(width: 16, height: 1)
            }
        }
    }
}

/// WebKit's own controller for the popup: it sizes the page and closes the
/// sheet when the page closes itself.
@available(iOS 18.4, *)
private struct ExtensionPopupView: UIViewControllerRepresentable {
    let action: WKWebExtension.Action

    func makeCoordinator() -> WKWebExtension.Action { action }

    func makeUIViewController(context: Context) -> UIViewController {
        action.popupViewController ?? UIViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}

    static func dismantleUIViewController(_ controller: UIViewController, coordinator: WKWebExtension.Action) {
        coordinator.closePopup()
    }
}

@available(iOS 18.4, *)
struct ExtensionPageSheet: View {
    let page: ExtensionPage
    let onClose: () -> Void
    @Environment(\.colorScheme) private var scheme

    private struct Page: UIViewRepresentable {
        let webView: WKWebView
        func makeUIView(context: Context) -> WKWebView { webView }
        func updateUIView(_ view: WKWebView, context: Context) {}
    }

    var body: some View {
        NavigationStack {
            Page(webView: page.webView)
                .ignoresSafeArea(edges: .bottom)
                .background(Palette.background(scheme).ignoresSafeArea())
                .navigationTitle(Text(verbatim: page.title))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { ExtensionCloseButton(action: onClose) }
                }
        }
        .presentationDetents([.large])
        // The page scrolls under the finger that would close the sheet.
        .presentationDragIndicator(.visible)
    }
}

// MARK: - Settings

@available(iOS 18.4, *)
private struct LocalExtensionButton: View {
    let scheme: ColorScheme
    var replacing: String? = nil
    @State private var choosing = false
    @State private var selection: Selection?
    @State private var failed = false

    private struct Selection: Identifiable {
        let id = UUID()
        let url: URL
    }

    var body: some View {
        Button { choosing = true } label: {
            SettingsRow(title: replacing == nil ? "Load from File" : "Reload from File",
                        systemImage: "folder", scheme: scheme) {
                SettingsChevron(scheme: scheme)
            }
        }
        .buttonStyle(PressedButtonStyle())
        .fileImporter(isPresented: $choosing, allowedContentTypes: [.zip] +
            ["crx", "xpi"].compactMap { UTType(filenameExtension: $0) }) { result in
            do { selection = Selection(url: try result.get()) }
            catch { failed = true }
        }
        .alert("Couldn’t open this file", isPresented: $failed) { Button("OK") {} }
        .sheet(item: $selection) { item in
            ExtensionInstallSheet(source: .local(item.url, replacing: replacing)) { _ in }
        }
    }
}

@available(iOS 18.4, *)
struct ExtensionsSettingsPage: View {
    let scheme: ColorScheme
    private var center: ExtensionCenter { .shared }

    var body: some View {
        SettingsSubpage(title: "Extensions (Experimental)", scheme: scheme) {
            if center.unsavedChanges {
                Text("Extension changes couldn’t be saved and may be lost after restart. Check device storage and try again.")
            }
            if center.registryUnreadable {
                Text("Tara couldn’t read the installed extensions. They are inactive and the saved list won’t be overwritten.")
            }
            if !center.installed.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Installed")
                            .zenFont(15, weight: .semibold, design: .rounded)
                        Spacer()
                        Button { Task { await center.checkForUpdates() } } label: {
                            Group {
                                if center.isCheckingForUpdates { ProgressView().controlSize(.small) }
                                else { Image(systemName: "arrow.clockwise") }
                            }
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(PressedButtonStyle())
                        .accessibilityLabel("Check for updates")
                        .disabled(center.isCheckingForUpdates || !center.installed.contains(where: { $0.checksStore }))
                    }
                    .padding(.leading, 14)
                    .foregroundStyle(Palette.ink(scheme))
                    installedList
                    if let notice = center.updateNotice { Text(verbatim: notice).font(.subheadline) }
                }
            }

            VStack(spacing: 0) {
                storeLink("Chrome Web Store", url: ExtensionStore.home)
                SettingsHairline(scheme: scheme)
                storeLink("Firefox Add-ons", url: MozillaPackage.home)
                SettingsHairline(scheme: scheme)
                LocalExtensionButton(scheme: scheme)
            }
            .groupedCard(scheme)

            NavigationLink {
                UserScriptsPage(scheme: scheme)
            } label: {
                SettingsRow(title: "Userscripts", systemImage: "chevron.left.forwardslash.chevron.right", scheme: scheme) {
                    SettingsChevron(scheme: scheme)
                }
            }
            .buttonStyle(PressedButtonStyle())
            .groupedCard(scheme)
        }
        .task { await center.start() }
    }

    private func storeLink(_ title: LocalizedStringKey, url: URL) -> some View {
        Button { BrowserExtensions.openInBrowser?(url) } label: {
            SettingsRow(title: title, systemImage: "plus", scheme: scheme) {
                SettingsChevron(scheme: scheme)
            }
        }
        .buttonStyle(PressedButtonStyle())
    }

    private var installedList: some View {
        VStack(spacing: 0) {
            ForEach(center.installed) { entry in
                NavigationLink {
                    ExtensionSettingsPage(id: entry.id, scheme: scheme)
                } label: {
                    row(entry)
                }
                .buttonStyle(PressedButtonStyle())
                if entry.id != center.installed.last?.id { SettingsHairline(scheme: scheme) }
            }
        }
        .groupedCard(scheme)
    }

    private func row(_ entry: InstalledExtension) -> some View {
        HStack(spacing: 12) {
            ExtensionIcon(image: center.icon(of: entry.id, size: 28))
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: entry.name)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .zenFont(16, weight: .medium, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme))
                    .multilineTextAlignment(.leading)
                Text(verbatim: state(of: entry) + " · " + ExtensionStore.name(for: entry.id))
                    .zenFont(12.5, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.6))
            }
            Spacer(minLength: 8)
            SettingsChevron(scheme: scheme)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .contentShape(Rectangle())
    }

    private func state(of entry: InstalledExtension) -> String {
        if entry.pendingRemoval == true { return center.removing.contains(entry.id) ? "Removing…" : "Removal incomplete" }
        if center.failed.contains(entry.id) { return "Couldn't start" }
        if let version = entry.failedUpdateVersion { return "Update to \(version) failed · Kept \(entry.version)" }
        if entry.heldVersion != nil { return "Review update" }
        if entry.isOn && !center.problems(of: entry.id).isEmpty { return "On · Reported problems" }
        return entry.isOn ? "On" : "Off"
    }
}

@available(iOS 18.4, *)
private struct ExtensionSettingsPage: View {
    let id: String
    let scheme: ColorScheme
    @Bindable private var center = ExtensionCenter.shared
    @State private var confirmsRemoval = false
    @State private var accessError = false
    @Environment(\.dismiss) private var dismiss

    init(id: String, scheme: ColorScheme) {
        self.id = id
        self.scheme = scheme
    }

    var body: some View {
        SettingsSubpage(title: "\(center.installed.first { $0.id == id }?.name ?? "")", scheme: scheme) {
            if let entry = center.installed.first(where: { $0.id == id }) {
                controls(entry).disabled(entry.pendingRemoval == true)
                if let version = entry.failedUpdateVersion {
                    Text("Update to \(version) failed. Version \(entry.version) was restored.")
                }
                SettingsSection(title: "It can", scheme: scheme) {
                    ExtensionAccessList(access: access(of: entry), scheme: scheme)
                }
                let sites = entry.websiteControls
                if !sites.isEmpty {
                    SettingsSection(title: "Website Access", scheme: scheme) {
                        VStack(spacing: 0) {
                            ForEach(sites, id: \.self) { site in
                                Toggle(isOn: Binding(get: { !entry.allowedSites.isDisjoint(with: entry.patterns(for: site)) }, set: { allowed in
                                    do { try center.setAccess(allowed, to: site, for: id) }
                                    catch { accessError = true }
                                })) {
                                    Text(verbatim: InstalledExtension.allWebsites.contains(site) ? "All websites" : site)
                                        .font(.subheadline)
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                                .tint(Palette.switchOn)
                                .padding(16)
                                if site != sites.last { SettingsHairline(scheme: scheme) }
                            }
                        }
                        .groupedCard(scheme)
                        .disabled(entry.pendingRemoval == true)
                        Text("Reload open pages after changing access. Some features may stop working.")
                            .font(.subheadline)
                    }
                }
                problems
                Link(destination: Legal.supportURL.appending(queryItems: [
                    URLQueryItem(name: "subject", value: "Tara Browser extension report"),
                    URLQueryItem(name: "body", value: "Extension: " + (ExtensionStore.isLocal(id) ? "Local file" : ExtensionStore.page(of: id).absoluteString) + "\n\n")
                ])) {
                    SettingsRow(title: "Report Extension", systemImage: "flag", scheme: scheme) {
                        Image(systemName: "envelope")
                    }
                }
                .groupedCard(scheme)
                Button(role: .destructive) { confirmsRemoval = true } label: {
                    Text(verbatim: entry.pendingRemoval == true ? "Retry Removal" : "Remove Extension")
                        .zenFont(16, weight: .medium, design: .rounded)
                        .foregroundStyle(.red)
                        .frame(maxWidth: .infinity, minHeight: ListRowMetrics.minHeight)
                        .contentShape(Rectangle())
                }
                .buttonStyle(PressedButtonStyle())
                .groupedCard(scheme)
                .disabled(center.removing.contains(id))
                Text(verbatim: "Version \(entry.version)")
                    .zenFont(12.5, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.6))
            }
        }
        .alert("Couldn’t save extension changes", isPresented: $accessError) { Button("OK") {} }
        .sheet(item: $center.settingsPage) { page in
            ExtensionPageSheet(page: page) { center.close(page) }
        }
        .confirmationDialog(
            Text(verbatim: "Remove this extension and everything it saved?"),
            isPresented: $confirmsRemoval, titleVisibility: .visible
        ) {
            Button(role: .destructive) {
                do { try center.remove(id); dismiss() }
                catch { accessError = true }
            } label: { Text(verbatim: "Remove") }
        }
    }

    private func controls(_ entry: InstalledExtension) -> some View {
        VStack(spacing: 0) {
            SettingsToggleRow(
                title: "Use this extension", systemImage: "puzzlepiece.extension", scheme: scheme,
                isOn: Binding(get: { entry.isOn }, set: { value in
                    do { try center.setOn(value, id) }
                    catch { accessError = true }
                })
            )
            if entry.isOn, center.hasOptions(id) {
                SettingsHairline(scheme: scheme)
                Button { center.settingsPage = center.optionsPage(of: id) } label: {
                    SettingsRow(title: "Options", systemImage: "gearshape", scheme: scheme) {
                        SettingsChevron(scheme: scheme)
                    }
                }
                .buttonStyle(PressedButtonStyle())
            }
            SettingsHairline(scheme: scheme)
            if ExtensionStore.isLocal(id) {
                LocalExtensionButton(scheme: scheme, replacing: id).disabled(!entry.isOn)
            } else {
                Button { BrowserExtensions.openInBrowser?(ExtensionStore.page(of: id)) } label: {
                    SettingsRow(
                        title: entry.heldVersion == nil || !entry.isOn ? "Show in Store" :
                            (entry.failedUpdateVersion == entry.heldVersion ? "Retry Update" : "Review Update"),
                        systemImage: "bag", scheme: scheme
                    ) {
                        SettingsChevron(scheme: scheme)
                    }
                }
                .buttonStyle(PressedButtonStyle())
            }
        }
        .groupedCard(scheme)
    }

    private func access(of entry: InstalledExtension) -> [ExtensionAccess] {
        let patterns = entry.allowedSites
            .compactMap { try? WKWebExtension.MatchPattern(string: $0) }
        return ExtensionAccess.describe(
            permissions: entry.permissions.union(entry.laterPermissions),
            hosts: Set(patterns.compactMap(\.host)),
            allSites: patterns.contains { $0.matchesAllHosts }
        )
    }

    /// WebKit's own words, for whoever wonders why something is missing.
    @ViewBuilder
    private var problems: some View {
        let found = center.problems(of: id)
        if !found.isEmpty || center.failed.contains(id) {
            SettingsSection(title: "Reported problems", scheme: scheme) {
                VStack(alignment: .leading, spacing: 10) {
                    if center.failed.contains(id) {
                        Text(verbatim: "The extension couldn't start on this device.")
                    }
                    ForEach(found.prefix(5), id: \.self) { Text(verbatim: $0) }
                }
                .zenFont(14, design: .rounded)
                .foregroundStyle(Palette.ink(scheme))
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .groupedCard(scheme)
            }
        }
    }
}
