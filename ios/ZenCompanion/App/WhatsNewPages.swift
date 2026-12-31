import SwiftUI

/// How far the reader has swiped, in pages. Apart from the sheet's own state,
/// so a swipe redraws the dots and the background and nothing else.
@Observable
final class WhatsNewPager {
    var progress: CGFloat = 0
}

extension GeometryProxy {
    /// The width of the pages' scroll view, which is one page.
    var whatsNewViewport: CGFloat { bounds(of: .scrollView(axis: .horizontal))?.width ?? 0 }

    /// How many pages away from the front a view's page is, negative to the
    /// left. `inset` is the view's own distance from its page's leading edge.
    func whatsNewDistance(pageWidth: CGFloat, inset: CGFloat = 0) -> CGFloat {
        guard pageWidth > 0 else { return 0 }
        return (frame(in: .scrollView(axis: .horizontal)).minX - inset) / pageWidth
    }
}

/// One big change: the card, title and text below it. The scroll view moves
/// whole pages; the cards are drawn closer together, so the next one peeks in.
struct WhatsNewFeaturePage: View {
    let feature: WhatsNewFeature
    let index: Int
    /// All of the release: their texts share one height, so the cards share a size.
    let features: [WhatsNewFeature]
    /// Set where no last page follows that has the link.
    let changelogURL: URL?
    let isCurrent: Bool

    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let cardShape = RoundedRectangle(cornerRadius: 34, style: .continuous)
    private static let gap: CGFloat = 16
    private static let cardShare: CGFloat = 0.86

    var body: some View {
        let sideways = verticalSizeClass == .compact
        Group {
            if sideways {
                HStack(spacing: 28) {
                    card(sideways: true)
                    // The text scrolls when a large text size needs more room than the page has.
                    GeometryReader { proxy in
                        ScrollView(.vertical) {
                            text
                                .frame(width: proxy.size.width, alignment: .leading)
                                .frame(minHeight: proxy.size.height, alignment: .center)
                        }
                        .scrollBounceBehavior(.basedOnSize)
                    }
                    .containerRelativeFrame(.horizontal, alignment: .leading) { width, _ in width * 0.45 }
                }
            } else {
                VStack(spacing: 16) {
                    card(sideways: false)
                    text
                        .containerRelativeFrame(.horizontal, alignment: .leading) { width, _ in width * Self.cardShare }
                        .fixedSize(horizontal: false, vertical: true)
                        .layoutPriority(1)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: sideways ? .center : .top)
    }

    private func card(sideways: Bool) -> some View {
        // Beside its text a card has no room for a neighbor.
        let step: (CGFloat, CGFloat) -> CGFloat = { page, card in sideways ? page : card + Self.gap }
        let lastFeature = CGFloat(features.count - 1)
        let own = CGFloat(index)
        let shrinks = !reduceMotion
        return WhatsNewSceneView(scene: feature.scene, isPlaying: isCurrent)
            .background(Color(red: 0.95, green: 0.97, blue: 0.96))
            .clipShape(Self.cardShape)
            .shadow(color: .black.opacity(0.25), radius: 18, y: 10)
            .aspectRatio(
                WhatsNewSceneView.canvas.width / WhatsNewSceneView.canvas.height, contentMode: .fit
            )
            .containerRelativeFrame(.horizontal) { width, _ in sideways ? width * 0.39 : width * Self.cardShare }
            .accessibilityHidden(true)
            .visualEffect { content, proxy in
                let page = proxy.whatsNewViewport
                let distance = proxy.whatsNewDistance(pageWidth: page, inset: (page - proxy.size.width) / 2)
                let progress = own - distance
                // Whole pages again from the last card on: the list fills its page.
                let travelled = min(progress, lastFeature) * step(page, proxy.size.width)
                    + max(0, progress - lastFeature) * page
                let wanted = own * step(page, proxy.size.width) - travelled
                return content
                    .scaleEffect(shrinks ? 1 - 0.06 * min(1, abs(distance)) : 1)
                    .offset(x: sideways ? 0 : wanted - distance * page)
            }
    }

    private var text: some View {
        ZStack(alignment: .topLeading) {
            ForEach(features) { other in
                text(of: other).hidden()
            }
            text(of: feature)
        }
        .visualEffect { content, proxy in
            let page = proxy.whatsNewViewport
            let distance = proxy.whatsNewDistance(pageWidth: page, inset: (page - proxy.size.width) / 2)
            return content.opacity(1 - 2.2 * abs(distance))
        }
    }

    private func detail(_ feature: WhatsNewFeature) -> Text {
        let parts = feature.detail.components(separatedBy: "•••")
        guard parts.count == 2 else { return Text(verbatim: feature.detail) }
        return Text("\(parts[0])\(Image(systemName: "ellipsis"))\(parts[1])")
    }

    private func text(of feature: WhatsNewFeature) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(verbatim: feature.title)
                .zenFont(27, weight: .bold, design: .rounded)
                .accessibilityAddTraits(.isHeader)
            detail(feature)
                .zenFont(17, weight: .medium, design: .rounded)
                .foregroundStyle(.white.opacity(0.88))
            if let changelogURL {
                WhatsNewChangelogLink(url: changelogURL)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The small changes, one glass row each. Swiped in, the rows arrive one
/// after another.
struct WhatsNewListPage: View {
    let items: [WhatsNewItem]
    /// The release has nothing else: the page carries the sheet's title.
    let isAlone: Bool
    let changelogURL: URL

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let inset: CGFloat = 24

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text(verbatim: isAlone ? "What’s new in Tara" : "Also New")
                    .zenFont(30, weight: .bold, design: .rounded)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.bottom, 8)
                ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                    Group {
                        if let url = item.url {
                            Link(destination: url) { row(item) }.buttonStyle(.plain)
                        } else {
                            row(item)
                        }
                    }.modifier(arrival(index))
                }
                WhatsNewChangelogLink(url: changelogURL)
                    .frame(maxWidth: .infinity)
                    .modifier(arrival(items.count))
            }
            .padding(.horizontal, Self.inset)
            .padding(.vertical, 12)
        }
        .scrollBounceBehavior(.basedOnSize)
    }

    private func arrival(_ index: Int) -> Arrival {
        Arrival(delay: reduceMotion ? 0 : CGFloat(index + 1) * 18, inset: Self.inset)
    }

    private struct Arrival: ViewModifier {
        /// How far the row trails its page when that is still one page away.
        let delay: CGFloat
        let inset: CGFloat

        func body(content: Content) -> some View {
            let delay = delay
            let inset = inset
            return content.visualEffect { content, proxy in
                let distance = proxy.whatsNewDistance(pageWidth: proxy.whatsNewViewport, inset: inset)
                return content.offset(x: max(0, distance) * delay)
            }
        }
    }

    private func row(_ item: WhatsNewItem) -> some View {
        HStack(spacing: 16) {
            Image(systemName: item.symbol)
                .font(.system(size: 22, weight: .semibold))
                .frame(width: 34)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: item.title)
                    .zenFont(17, weight: .semibold, design: .rounded)
                Text(verbatim: item.detail)
                    .zenFont(15, design: .rounded)
                    .foregroundStyle(.white.opacity(0.85))
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 15)
        // Answers a touch like the glass buttons do, though it leads nowhere.
        .onboardingGlass(onboardingCardShape, interactive: true)
        .accessibilityElement(children: .combine)
    }
}

struct WhatsNewChangelogLink: View {
    let url: URL

    var body: some View {
        Link(destination: url) {
            HStack(spacing: 5) {
                Text("whats_new.changelog")
                Image(systemName: "arrow.up.right")
                    .font(.system(size: 11, weight: .bold))
                    .accessibilityHidden(true)
            }
            .zenFont(15, weight: .semibold, design: .rounded)
            .foregroundStyle(.white)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressedButtonStyle())
    }
}

/// The dot of the page in front is a pill; it grows and shrinks with the swipe.
struct WhatsNewDots: View {
    let count: Int
    let pager: WhatsNewPager

    var body: some View {
        HStack(spacing: 7) {
            ForEach(0..<count, id: \.self) { index in
                let near = max(0, 1 - abs(CGFloat(index) - pager.progress))
                Capsule()
                    .fill(.white.opacity(0.4 + 0.6 * near))
                    .frame(width: 7 + 15 * near, height: 7)
            }
        }
    }
}

/// Each page's color, blending into the next with the swipe.
struct WhatsNewBackground: View {
    let tints: [WhatsNewTint]
    let pager: WhatsNewPager

    var body: some View {
        GeometryReader { geo in
            ZStack {
                ForEach(Array(tints.enumerated()), id: \.offset) { index, tint in
                    tint.deep
                        .overlay {
                            RadialGradient(
                                colors: [tint.light, tint.light.opacity(0)],
                                center: UnitPoint(x: 0.3, y: 0.12),
                                startRadius: 0,
                                endRadius: 0.75 * hypot(geo.size.width * 0.7, geo.size.height * 0.88)
                            )
                        }
                        .opacity(index == 0 ? 1 : min(1, max(0, pager.progress - CGFloat(index) + 1)))
                }
            }
        }
        .allowsHitTesting(false)
    }
}
