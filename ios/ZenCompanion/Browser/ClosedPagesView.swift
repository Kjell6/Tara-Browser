import SwiftUI

/// One page in the archive's "Recently closed": the history row's own shape,
/// with when it closed at the end and, for a page the browser let go of
/// itself, a word on why.
struct ClosedPageRow: View {
    let page: ClosedPage

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        HStack(spacing: 12) {
            if page.secondURL != nil {
                Image(systemName: "rectangle.split.2x1").frame(width: 26, height: 26)
            } else {
                Favicon(urlString: page.url, size: 26)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: [page.title ?? page.host, page.secondTitle ?? page.secondURL].compactMap { $0 }.joined(separator: " + "))
                    .zenFont(16, weight: .medium, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme))
                    .lineLimit(1)
                Text(verbatim: secondaryText)
                    .zenFont(12, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.4))
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            Text(verbatim: page.closedAt.formatted(.relative(presentation: .named)))
                .zenFont(12, design: .rounded)
                .foregroundStyle(Palette.ink(scheme).opacity(0.4))
                .lineLimit(1)
        }
        .contentShape(Rectangle())
        .accessibilityHint(Text(verbatim: page.url))
    }

    /// The site, and why it closed when the browser closed it.
    private var secondaryText: String {
        guard page.reason == .automatic else { return page.host }
        return "\(page.host) · \(String(localized: "archive.closed_automatically"))"
    }
}

/// A tab group in the archive: its name, and how many tabs come back with it.
struct ClosedGroupRow: View {
    let entry: ClosedEntry

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "rectangle.stack.fill")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(Palette.ink(scheme))
                .frame(width: 26, height: 26)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: entry.group?.name ?? "")
                    .zenFont(16, weight: .medium, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme))
                    .lineLimit(1)
                Text(verbatim: secondaryText)
                    .zenFont(12, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.4))
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            Text(verbatim: entry.pages[0].closedAt.formatted(.relative(presentation: .named)))
                .zenFont(12, design: .rounded)
                .foregroundStyle(Palette.ink(scheme).opacity(0.4))
                .lineLimit(1)
        }
        .contentShape(Rectangle())
    }

    private var secondaryText: String {
        let count = String(localized: "archive.tab_count \(entry.pages.count)")
        guard entry.pages[0].reason == .automatic else { return count }
        return "\(count) · \(String(localized: "archive.closed_automatically"))"
    }
}

/// The archive's first screen: when unused tabs are archived, then every page
/// this phone closed, newest first and grouped under the day it closed.
///
/// The lifetime row on top is the same choice as Settings → Tabs, so the page
/// says what it holds and where that comes from. It is the archive sheet's
/// root, so it builds no navigation stack of its own and leaves the title to
/// the sheet; the history is pushed on top of it. A search leaves only the
/// matches, right under the field. The rows are the platform's
/// own inset-grouped list rows, so the swipe to delete and the row spacing are
/// the system's, not this screen's.
struct ClosedPagesView: View {
    /// Opens a page as a new one, out of the list.
    var onOpen: (ClosedPage) -> Void
    /// Brings a whole group back.
    var onOpenGroup: (ClosedEntry) -> Void
    /// Puts a page back among the open tabs, with the archive staying up.
    var onRestore: (ClosedPage) -> Void
    /// The same for a whole group.
    var onRestoreGroup: (ClosedEntry) -> Void
    var preferences: PreferencesStoring = AppServices.preferences

    @Environment(\.colorScheme) private var scheme
    @State private var lifetime: KeptPageLifetime?
    @State private var archivesGroupedTabs: Bool?
    @State private var query = ""
    /// The groups whose chevron was tapped. Groups start closed, but a search
    /// that found tabs inside one starts it open.
    @State private var toggledGroups: Set<UUID> = []

    private var store: ClosedPagesStore { .shared }

    /// One row, and the tabs in it the search found.
    private struct Row: Identifiable {
        let entry: ClosedEntry
        let found: [ClosedPage]
        var id: UUID { entry.id }
    }

    /// Today, yesterday, and so on, each holding what closed that day and
    /// matches the search. `entries` is newest first, so every day keeps that
    /// order.
    private func days(matching words: [String]) -> [(day: Date, rows: [Row])] {
        let calendar = Calendar.current
        let grouped = Dictionary(grouping: store.entries) {
            calendar.startOfDay(for: $0.closedAt)
        }
        return grouped.keys.sorted(by: >).compactMap { day in
            let rows = ClosedEntry.rows(of: grouped[day] ?? []).compactMap { entry in
                entry.matches(words).map { Row(entry: entry, found: $0) }
            }
            return rows.isEmpty ? nil : (day, rows)
        }
    }

    /// The stored lifetime, read when the sheet opens; a choice made here is
    /// written straight back, where the browser and Settings read it.
    private var lifetimeBinding: Binding<KeptPageLifetime> {
        Binding(
            get: { lifetime ?? KeptPageLifetime.stored(in: preferences) },
            set: { newValue in
                lifetime = newValue
                preferences.setString(newValue.rawValue, PreferenceKeys.keptPageLifetime, scope: .standard)
            }
        )
    }

    private var archivesGroupedTabsBinding: Binding<Bool> {
        Binding(
            get: { archivesGroupedTabs ?? preferences.bool(PreferenceKeys.archiveTabsInGroups, scope: .standard) },
            set: { newValue in
                archivesGroupedTabs = newValue
                preferences.setBool(newValue, PreferenceKeys.archiveTabsInGroups, scope: .standard)
            }
        )
    }

    var body: some View {
        let words = BrowserHistoryStore.words(in: query)
        // Once per pass: it searches and groups the whole archive.
        let days = self.days(matching: words)
        List {
            // Out of the way of the matches while searching.
            if words.isEmpty { lifetimeSection }
            if days.isEmpty {
                if words.isEmpty { emptyState } else { noResults }
            } else {
                ForEach(days, id: \.day) { group in
                    Section {
                        ForEach(group.rows) { item in
                            let entry = item.entry
                            if entry.group != nil {
                                let isOpen = toggledGroups.contains(entry.id) == item.found.isEmpty
                                groupRow(entry, isOpen: isOpen)
                                if isOpen {
                                    ForEach(item.found.isEmpty ? entry.pages : item.found) {
                                        row($0).padding(.leading, 26)
                                    }
                                }
                            } else {
                                row(entry.pages[0])
                            }
                        }
                    } header: {
                        // The platform's own section header, sized and
                        // upper-cased the way an inset-grouped list reads it.
                        Text(verbatim: HistoryDayHeader.text(for: group.day))
                            .font(.footnote)
                            .fontWeight(.semibold)
                            .textCase(.uppercase)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .scrollDismissesKeyboard(.immediately)
        .background(Palette.groupedBackground(scheme).ignoresSafeArea())
        // Always shown, as in the history.
        .searchable(
            text: $query,
            placement: .navigationBarDrawer(displayMode: .always),
            prompt: Text("archive.search")
        )
        .onChange(of: query) { toggledGroups = [] }
    }

    /// When unused tabs close by themselves, and a sentence on what lands
    /// here: Settings' own card and note style, not a list row of its own.
    private var lifetimeSection: some View {
        Section {
            VStack(alignment: .leading, spacing: 8) {
                KeptPageLifetimeCard(
                    lifetime: lifetimeBinding, archivesGroupedTabs: archivesGroupedTabsBinding, scheme: scheme
                )
                Text(verbatim: lifetimeBinding.wrappedValue.archiveFooter(withGroups: archivesGroupedTabsBinding.wrappedValue))
                    .zenFont(12, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.45))
                    .fixedSize(horizontal: false, vertical: true)
                    // In line with the day headers below; the row's own
                    // rounded mask clips text set closer to its edge.
                    .padding(.horizontal, 16)
            }
            .listRowInsets(EdgeInsets())
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
        }
    }

    /// The row brings the group back; the chevron lists its tabs, for one alone.
    private func groupRow(_ entry: ClosedEntry, isOpen: Bool) -> some View {
        HStack(spacing: 4) {
            Button {
                onOpenGroup(entry)
            } label: {
                ClosedGroupRow(entry: entry)
            }
            .buttonStyle(.plain)
            Button {
                withAnimation { toggledGroups.formSymmetricDifference([entry.id]) }
            } label: {
                Image(systemName: "chevron.right")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.4))
                    .rotationEffect(.degrees(isOpen ? 90 : 0))
                    .frame(width: 32, height: 36)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(Text(isOpen ? "archive.hide_tabs" : "archive.show_tabs"))
        }
        .swipeActions(edge: .leading, allowsFullSwipe: true) {
            restoreButton { onRestoreGroup(entry) }
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button(role: .destructive) {
                store.remove(entry)
            } label: {
                Label("history.delete", systemImage: "trash")
            }
            .tint(Palette.destructive)
        }
    }

    private func row(_ page: ClosedPage) -> some View {
        Button {
            onOpen(page)
        } label: {
            ClosedPageRow(page: page)
        }
        .swipeActions(edge: .leading, allowsFullSwipe: true) {
            restoreButton { onRestore(page) }
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button(role: .destructive) {
                store.remove(id: page.id)
            } label: {
                Label("history.delete", systemImage: "trash")
            }
            .tint(Palette.destructive)
        }
    }

    private func restoreButton(_ restore: @escaping () -> Void) -> some View {
        Button {
            withAnimation { restore() }
        } label: {
            Label {
                Text("archive.restore")
            } icon: {
                // The system draws a swipe action's symbol white, which is
                // gone on Dark Mode's white fill: this one brings its colour.
                Image(uiImage: UIImage(systemName: "arrow.uturn.backward")?
                    .withTintColor(UIColor(Palette.onAccent(scheme)), renderingMode: .alwaysOriginal) ?? UIImage())
            }
        }
        .tint(Palette.accent(scheme))
    }

    private var noResults: some View {
        Section {
            VStack(spacing: 10) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 30, weight: .medium))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.3))
                Text("archive.no_results")
                    .zenFont(15, weight: .medium, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.55))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 32)
            .listRowBackground(Color.clear)
        }
    }

    /// Below the lifetime row, so the choice stays in reach on an empty list.
    private var emptyState: some View {
        Section {
            VStack(spacing: 8) {
                Image(systemName: "archivebox")
                    .font(.system(size: 30, weight: .medium))
                    .foregroundStyle(Palette.ink(scheme).opacity(0.3))
                Text("archive.empty_title")
                    .zenFont(15, weight: .semibold, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.75))
                Text("archive.empty_text")
                    .zenFont(13, design: .rounded)
                    .foregroundStyle(Palette.ink(scheme).opacity(0.5))
            }
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 32)
            .listRowBackground(Color.clear)
        }
    }
}
