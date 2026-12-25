import SwiftUI

/// How far back the history's bin goes.
///
/// Android port: `ClearPeriod` in `ui/sheets/ClearDataButton.kt`.
enum ClearPeriod: CaseIterable, Identifiable {
    case hour, today, yesterday, week, all

    var id: Self { self }

    var title: LocalizedStringKey {
        switch self {
        case .hour: "clear_data.hour"
        case .today: "clear_data.today"
        case .yesterday: "clear_data.yesterday"
        case .week: "clear_data.7_days"
        case .all: "clear_data.all"
        }
    }

    /// Where the period starts; nil for `all`. Days start at the reader's midnight.
    func since(_ now: Date = Date(), calendar: Calendar = .current) -> Date? {
        let today = calendar.startOfDay(for: now)
        switch self {
        case .hour: return now.addingTimeInterval(-60 * 60)
        case .today: return today
        case .yesterday: return calendar.date(byAdding: .day, value: -1, to: today) ?? today
        case .week: return calendar.date(byAdding: .day, value: -7, to: now) ?? now
        case .all: return nil
        }
    }
}

/// What browsing leaves behind on this phone. Open pages and the Zen data stay.
@MainActor
enum BrowserWebsiteData {
    /// The whole history, all closed tabs and everything websites stored or
    /// were allowed.
    static func clearAll() {
        // The backup goes with the store's data, so no signed-in cookie is
        // left behind for the next launch.
        Task { await BrowserSessionCookies.shared.clear() }
        SitePermissionStore.shared.removeAll()
        BrowserHistoryStore.shared.removeAll()
        ClosedPagesStore.shared.removeAll()
    }

    /// What came in since a moment. A cookie from before stays, and with it
    /// the sign-in.
    static func clear(since: Date) {
        // Asked before the history goes: it tells which sites are new.
        let firstVisits = BrowserHistoryStore.shared.firstVisits()
        Task { await BrowserSessionCookies.shared.clear(since: since, firstVisits: firstVisits) }
        BrowserHistoryStore.shared.removeSince(since)
        ClosedPagesStore.shared.removeSince(since)
    }
}

/// The history's bin, in the warning colour. The system dialog it opens is both
/// the question and the choice: a tap on a period clears it.
struct ClearDataButton: View {
    @State private var asks = false

    var body: some View {
        Button { asks = true } label: {
            Image(systemName: "trash")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(.red)
        }
        .accessibilityLabel(Text("clear_data.title"))
        .confirmationDialog("clear_data.question", isPresented: $asks, titleVisibility: .visible) {
            ForEach(ClearPeriod.allCases) { period in
                Button(period.title, role: .destructive) {
                    if let since = period.since() {
                        BrowserWebsiteData.clear(since: since)
                    } else {
                        BrowserWebsiteData.clearAll()
                    }
                }
            }
        } message: {
            Text("clear_data.message")
        }
    }
}
