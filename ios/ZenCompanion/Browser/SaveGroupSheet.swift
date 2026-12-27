import SwiftUI

/// "Save to Zen…" in a tab group's menu: the group's name, the space it goes
/// to and, where the desktop browser has them, a pinned or a normal group.
/// The group stays open in the app. Android port: `SaveGroupSheet.kt`.
struct SaveGroupSheet: View {
    /// What the menu found to save, and how many tabs the group has.
    struct Target: Identifiable {
        let id: String
        var save: TabsToSave
        let tabCount: Int
    }

    let spaces: [ZenSpace]
    /// "Save shared link as", already pinned where normal tabs aren't synced.
    let preferredKind: SaveKind
    let allowsNormalTabs: Bool

    /// Its ids stay the same until the sheet closes: saving again after an
    /// error completes the same folder.
    @State private var save: TabsToSave
    private let tabCount: Int
    @State private var destination: PinDestination
    @State private var kind: SaveKind
    @State private var isSaving = false
    @State private var error: String?
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme

    private static let sideMargin: CGFloat = 22

    init(target: Target, spaces: [ZenSpace], preferredKind: SaveKind, allowsNormalTabs: Bool) {
        self.spaces = spaces
        self.preferredKind = preferredKind
        self.allowsNormalTabs = allowsNormalTabs
        tabCount = target.tabCount
        _save = State(initialValue: target.save)
        let last = AppServices.preferences.string(PreferenceKeys.lastSpaceId, scope: .appGroup)
        let space = spaces.first { $0.id == last } ?? spaces.first
        _destination = State(initialValue: PinDestination(spaceId: space?.id ?? ""))
        _kind = State(initialValue: preferredKind)
    }

    private var browser: DesktopBrowser { DesktopSync.browser }

    /// A normal group only where the browser syncs one, for this very space.
    private var offersNormal: Bool {
        browser.savesNormalGroups && allowsNormalTabs
            && spaces.first { $0.id == destination.spaceId }?.takesNormalTabs != false
    }

    private var effectiveKind: SaveKind { offersNormal ? kind : .pinned }

    private var name: String { save.folder?.name.trimmingCharacters(in: .whitespacesAndNewlines) ?? "" }

    var body: some View {
        NavigationStack {
            // One layout for every height: a second one, chosen as the keyboard
            // comes up, would take the name field away from under it.
            GeometryReader { proxy in
                ScrollView { content.frame(minHeight: proxy.size.height) }
                    .scrollBounceBehavior(.basedOnSize)
            }
            .background(Palette.background(scheme).ignoresSafeArea())
            .navigationTitle(Text("group.save_to_title \(browser.name)"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    ToolbarIconButton(systemName: "xmark", accessibilityKey: "common.cancel") { dismiss() }
                        .disabled(isSaving)
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(isSaving)
        .tint(Palette.accent(scheme))
    }

    private var content: some View {
        VStack(spacing: 0) {
            nameCard
            HStack(spacing: 10) {
                if offersNormal {
                    SaveKindMenuButton(kind: kind, scheme: scheme, style: .glass, isEnabled: !isSaving) { kind = $0 }
                        .layoutPriority(1)
                }
                PinDestinationMenuButton(
                    destination: destination,
                    spaces: spaces,
                    scheme: scheme,
                    titleSize: 17,
                    allowsFolders: false,
                    isEnabled: !isSaving,
                    inkColor: UIColor(Palette.ink(scheme)),
                    glass: true
                ) { destination = $0 }
                .modifier(LegacyPillChrome(scheme: scheme))
                .accessibilityLabel(Text("share.workspace"))
            }
            .padding(.top, 24)
            if let error {
                Text(error)
                    .font(.subheadline)
                    .foregroundStyle(.red)
                    .multilineTextAlignment(.center)
                    .padding(.top, 16)
            }
            Spacer(minLength: 24)
            ProminentGlassButton(
                title: Text("group.save_to_title \(browser.name)"),
                isWorking: isSaving,
                isEnabled: !isSaving && !name.isEmpty && !destination.spaceId.isEmpty,
                scheme: scheme,
                action: commit
            )
            .padding(.bottom, 8)
        }
        .padding(.horizontal, Self.sideMargin)
        .padding(.top, 8)
        .disabled(isSaving)
    }

    private var nameCard: some View {
        HStack(spacing: 14) {
            Image(systemName: "folder")
                .font(.system(size: 22, weight: .medium))
                .foregroundStyle(Palette.ink(scheme))
                .frame(width: 32, height: 32)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                TextField("group.name", text: Binding(
                    get: { save.folder?.name ?? "" },
                    set: { save.folder?.name = $0 }
                ))
                .font(.body.weight(.semibold))
                .foregroundStyle(Palette.ink(scheme))
                .submitLabel(.done)
                Text(count)
                    .font(.subheadline)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.7))
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            BookmarkFolderPicker.cardFill(scheme),
            in: RoundedRectangle(cornerRadius: BookmarkFolderPicker.cardRadius, style: .continuous)
        )
    }

    /// "2 of 3 tabs" when private or empty tabs stay behind.
    private var count: String {
        let saved = save.tabs.count
        return saved == tabCount
            ? String(localized: "archive.tab_count \(saved)")
            : String(localized: "group.save_count \(saved) \(tabCount)")
    }

    private func commit() {
        guard !isSaving, !name.isEmpty else { return }
        isSaving = true
        error = nil
        save.folder?.name = name
        let (save, spaceId, kind) = (save, destination.spaceId, effectiveKind)
        Task {
            do {
                try await AppServices.pinWriter.saveTabs(save, to: spaceId, folderId: nil, kind: kind)
                AppServices.haptics.pinSucceeded()
                dismiss()
            } catch {
                self.error = error.zenUserMessage
            }
            isSaving = false
        }
    }
}

extension TabsToSave {
    /// A group as it can go to the desktop: private tabs and those without a
    /// web address stay behind. Nil when nothing is left.
    @MainActor
    init?(group: OpenTabGroup, members: [OpenTab]) {
        let entries = members.compactMap { Entry(pages: $0.pages) }
        guard !entries.isEmpty else { return nil }
        self.init(folder: Folder(name: group.name), entries: entries)
    }

    /// A Split View on its own; nil unless both halves can be saved.
    @MainActor
    init?(split tab: OpenTab) {
        guard tab.isSplit, let entry = Entry(pages: tab.pages), entry.tabs.count == tab.pages.count else { return nil }
        self.init(folder: nil, entries: [entry])
    }
}

private extension TabsToSave.Entry {
    @MainActor
    init?(pages: [OpenPage]) {
        let tabs = pages.compactMap { page -> TabsToSave.Tab? in
            guard !page.model.isPrivate, let url = page.url,
                  let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https"
            else { return nil }
            return TabsToSave.Tab(url: url, title: PageTitle.headline(page.title, url: url))
        }
        guard !tabs.isEmpty else { return nil }
        self.init(tabs: tabs)
    }
}
