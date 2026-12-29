import SwiftUI

/// The What's New sheet: a card to swipe for every big change of the release,
/// then a page with the small ones. What it shows is `WhatsNewRelease.latest`;
/// the pages are in `WhatsNewPages.swift`, the pictures in `WhatsNewScenes.swift`.
struct WhatsNewSheet: View {
    private let features: [WhatsNewFeature]
    private let items: [WhatsNewItem]
    private let changelogURL: URL

    @State private var pager = WhatsNewPager()
    /// The page in front, from halfway through a swipe on.
    @State private var current = 0
    /// Where Next sends the pages.
    @State private var position: Int? = 0
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    init(release: WhatsNewRelease = .latest) {
        features = release.features.filter(\.isAvailable)
        items = release.items.filter(\.isAvailable)
        changelogURL = release.changelogURL
    }

    private var pageCount: Int { features.count + (items.isEmpty ? 0 : 1) }
    private var isLast: Bool { current >= pageCount - 1 }

    var body: some View {
        VStack(spacing: 0) {
            // Alone, the last page has this as its own large title.
            if !features.isEmpty {
                Text(verbatim: "What’s new in Tara")
                    .zenFont(16, weight: .semibold, design: .rounded)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.bottom, 12)
            }
            pages
            if pageCount > 1 {
                WhatsNewDots(count: pageCount, pager: pager)
                    .padding(.top, 14)
                    .accessibilityElement()
                    .accessibilityLabel(Text("whats_new.page \(current + 1) \(pageCount)"))
            }
            PrimaryCapsuleButton(
                titleKey: isLast ? "common.done" : "whats_new.next",
                scheme: .dark, fill: .white, foreground: .black, action: advance
            )
            .padding(.horizontal, 24)
            .padding(.top, 16)
            .padding(.bottom, 12)
        }
        .padding(.top, 30)
        .frame(maxWidth: verticalSizeClass == .compact ? .infinity : SpacesLayout.maxWidth)
        .frame(maxWidth: .infinity)
        .foregroundStyle(.white)
        .background {
            WhatsNewBackground(tints: features.map(\.tint) + (items.isEmpty ? [] : [.forest]), pager: pager)
                .ignoresSafeArea()
        }
        // White on deep colors, whatever the system shows; the glass follows.
        .environment(\.colorScheme, .dark)
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
        .sensoryFeedback(.impact(weight: .light), trigger: current)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    private var pages: some View {
        ScrollView(.horizontal) {
            // Not lazy: the neighbors peek in from their places off screen.
            HStack(spacing: 0) {
                ForEach(Array(features.enumerated()), id: \.offset) { index, feature in
                    WhatsNewFeaturePage(
                        feature: feature,
                        index: index,
                        features: features,
                        changelogURL: items.isEmpty ? changelogURL : nil,
                        isCurrent: index == current
                    )
                    .containerRelativeFrame(.horizontal)
                    .accessibilityHidden(index != current)
                    .id(index)
                }
                if !items.isEmpty {
                    WhatsNewListPage(items: items, isAlone: features.isEmpty, changelogURL: changelogURL)
                        .containerRelativeFrame(.horizontal)
                        .accessibilityHidden(!isLast)
                        .id(features.count)
                }
            }
            .scrollTargetLayout()
            .onGeometryChange(for: CGFloat.self) { proxy in
                proxy.whatsNewDistance(pageWidth: proxy.whatsNewViewport)
            } action: { distance in
                pager.progress = -distance
                let front = min(max(0, Int((-distance).rounded())), pageCount - 1)
                if front != current { current = front }
            }
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition(id: $position)
        .scrollIndicators(.hidden)
        .scrollDisabled(pageCount < 2)
        .scrollClipDisabled()
    }

    private func advance() {
        guard !isLast else { return dismiss() }
        withAnimation(reduceMotion ? nil : .spring(response: 0.5, dampingFraction: 0.95)) {
            position = current + 1
        }
    }
}
