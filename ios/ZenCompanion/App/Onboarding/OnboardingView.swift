import SwiftUI

/// The first-run onboarding: a welcome, the browser's few big choices
/// (search engine, blocking, tidying up tabs, where the app starts), the desktop
/// question with its sign-in, the default browser, and a tour of what else
/// there is.
///
/// Design rules for these pages: choices are plain Liquid Glass elements, one
/// per option or one per group with hairline dividers. Content hangs at the
/// bottom of the page: free space stays on top. The pictures are drawn from
/// the app's own parts, so they look like the app.
///
/// The choices start from what is saved and come back in `onFinish`; the
/// caller writes them (see `OnboardingChoices.save`).
struct OnboardingView: View {
    /// The first page: a welcome, or what changed for an earlier reader.
    let opening: OnboardingOpening
    /// The reader's own search engine when it is the saved choice: the search
    /// page offers it beside the built-in ones.
    let ownEngine: SearchEngine?
    /// Signed in to a desktop browser (the app's session).
    let isSignedIn: Bool
    /// Previews simulate a connection without storing an account.
    let saveAccount: ((AccountSnapshot) -> String?)?
    let onSyncDismiss: () -> Void
    /// Opens the app's sign-in help.
    let onSignInHelp: () -> Void
    let onFinish: (OnboardingChoices) -> Void

    init(
        opening: OnboardingOpening = .welcome,
        choices: OnboardingChoices,
        customEngines: [SearchEngine] = [],
        isSignedIn: Bool,
        saveAccount: ((AccountSnapshot) -> String?)? = nil,
        onSyncDismiss: @escaping () -> Void = {},
        onSignInHelp: @escaping () -> Void = {},
        onFinish: @escaping (OnboardingChoices) -> Void
    ) {
        self.opening = opening
        self.ownEngine = customEngines.first { $0.id == choices.searchEngineID }
        _choices = State(initialValue: choices)
        self.isSignedIn = isSignedIn
        self.saveAccount = saveAccount
        self.onSyncDismiss = onSyncDismiss
        self.onSignInHelp = onSignInHelp
        self.onFinish = onFinish
        // The essentials' icons come from the bundle, ready before the first
        // frame: nothing on the welcome page waits for the network.
        SearchLayerMock.seedIcons()
    }

    @Environment(\.colorScheme) private var scheme
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    enum Page: Hashable {
        case welcome, search, privacy, archive, fork, spaces, defaultBrowser, start, more

        // Connection replaces the question in place, keeping the same progress dot.
        static func path(isConnected: Bool, offersDefaultBrowser: Bool, current: Page? = nil) -> [Page] {
            [.welcome, .search, .privacy, .archive, (isConnected || current == .spaces) ? .spaces : .fork]
                + (offersDefaultBrowser ? [.defaultBrowser] : [])
                + [.start, .more]
        }

        func skipTarget(in path: [Page]) -> Page {
            path.drop(while: { $0 != self }).dropFirst().first { $0 == .fork || $0 == .spaces } ?? .more
        }

        // A successful sign-in changes the visible page immediately. If the
        // session expires on Spaces, let the reader finish that page.
        func resolved(isConnected: Bool) -> Page {
            self == .fork && isConnected ? .spaces : self
        }
    }

    @State private var choices: OnboardingChoices
    @State private var selection: Page = .welcome
    private var page: Page { selection.resolved(isConnected: hasSpaces) }
    @State private var forward = true
    /// The welcome intro has played: the button and dots may show.
    @State private var welcomeReady = false
    /// Played along in a preview, where there is no account to sign in to.
    @State private var playedSignIn = false
    @State private var connectingBrowser: DesktopBrowser?
    /// Sign-in was opened once: the help link shows from then on.
    @State private var signInTried = false
    @State private var feature: OnboardingFeature = .peek
    /// Not the default browser yet, as far as the app knows: its page is in
    /// the path.
    @State private var offersDefaultBrowser = !DefaultBrowser().isKnownDefault()
    /// The reader went to the system's Default Apps page from here.
    @State private var choosingDefaultBrowser = false
    /// They came back and the app could not see a yes.
    @State private var returnedFromSettings = false

    private var path: [Page] {
        // The spaces page stays until it is left, also when the session ends on it.
        Page.path(isConnected: hasSpaces, offersDefaultBrowser: offersDefaultBrowser, current: page)
    }

    /// Spaces need Desktop Sync.
    private var hasSpaces: Bool { isSignedIn || playedSignIn }

    private var index: Int { path.firstIndex(of: page) ?? 0 }
    private var compact: Bool { verticalSizeClass == .compact }

    var body: some View {
        ZStack {
            OnboardingBackdrop().ignoresSafeArea()
            // Always there, only faded: its own calm fade, slower than the
            // page change, so the deep mesh melts into the lighter fog of
            // the next pages instead of cutting to it.
            WelcomeGradient(flowing: page == .welcome)
                .ignoresSafeArea()
                .opacity(page == .welcome ? 1 : 0)
                .animation(welcomeFade, value: page == .welcome)
            VStack(spacing: 0) {
                topBar
                ZStack {
                    pageView(page)
                        .environment(\.onboardingDisclaimer, page == .spaces)
                        // Whatever had the keyboard under the onboarding lets it go.
                        .onAppear {
                            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                        }
                        .id(page)
                        .transition(.asymmetric(
                            insertion: .move(edge: forward ? .trailing : .leading).combined(with: .opacity),
                            removal: .move(edge: forward ? .leading : .trailing).combined(with: .opacity)
                        ))
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                Group {
                    if compact { compactBottom } else { bottom }
                }
                // The light button and dots turn into the usual dark ones
                // with the background, not in one frame.
                .animation(welcomeFade, value: page == .welcome)
                .opacity(page != .welcome || welcomeReady ? 1 : 0)
                .offset(y: page != .welcome || welcomeReady ? 0 : 16)
                .animation(welcomeSettle, value: welcomeReady)
            }
            .frame(maxWidth: compact ? .infinity : SpacesLayout.maxWidth)
            .padding(.horizontal, compact ? 12 : 0)
        }
        // Beyond this the choices no longer stand side by side with their names.
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
        .sheet(item: $connectingBrowser, onDismiss: onSyncDismiss) { browser in
            if let saveAccount {
                DesktopSyncSheet(browser: browser, onSkip: {
                    connectingBrowser = nil
                    next()
                }, onSuccess: saveAccount)
                .presentationBackground(Palette.sheet(scheme))
            }
        }
        // Remember the replacement even if the session later expires.
        .onChange(of: page) { _, current in
            if current == .spaces { selection = .spaces }
        }
        .onAppear {
            OrientationLock.portrait(true)
            offersDefaultBrowser = !DefaultBrowser().current()
        }
        // Back from the Settings app: on to the next page if the choice was
        // made there, otherwise still on this one.
        .onReturnFromDefaultBrowserSettings(away: $choosingDefaultBrowser) { isDefault in
            returnedFromSettings = true
            guard isDefault else { return }
            if page == .defaultBrowser { next() }
            offersDefaultBrowser = false
        }
        .onDisappear { OrientationLock.portrait(false) }
        // A tap on Continue, Back or Skip, and every choice, is felt.
        .sensoryFeedback(.impact(weight: .light), trigger: page)
        .sensoryFeedback(.selection, trigger: choices.searchEngineID)
        .sensoryFeedback(.selection, trigger: choices.cookieBannerMode)
        .sensoryFeedback(.selection, trigger: choices.keptPageLifetime)
        .sensoryFeedback(.selection, trigger: choices.launchDestination)
        .sensoryFeedback(.selection, trigger: feature)
    }

    // MARK: Navigation

    private func go(_ target: Page) {
        forward = (path.firstIndex(of: target) ?? 0) >= index
        withAnimation(.spring(response: 0.45, dampingFraction: 0.9)) { selection = target }
    }

    private func next() {
        if index + 1 < path.count { go(path[index + 1]) } else { onFinish(choices) }
    }

    private func back() {
        if index > 0 { go(path[index - 1]) }
    }

    private func skip() {
        go(page.skipTarget(in: path))
    }

    // MARK: Chrome around the pages

    private var topBar: some View {
        HStack {
            if index > 0 {
                // Plain, like Skip: only the chevron.
                Button(action: back) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(ink.opacity(0.6))
                        .frame(width: 44, height: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(PressedButtonStyle())
                .accessibilityLabel(Text("onboarding.back"))
            }
            Spacer(minLength: 8)
            if ![Page.welcome, .fork, .spaces, .defaultBrowser, .more].contains(page) {
                // Just two chevrons: "skip ahead" without the word.
                Button(action: skip) {
                    Image(systemName: "chevron.forward.2")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(ink.opacity(0.6))
                        .frame(width: 44, height: 44, alignment: .trailing)
                        .contentShape(Rectangle())
                }
                .buttonStyle(PressedButtonStyle())
                .accessibilityLabel(Text("onboarding.skip"))
            }
        }
        .padding(.horizontal, 20)
        .frame(height: 52)
        // How far along, at the height of the buttons beside it.
        .overlay {
            dots
                .opacity(page != .welcome || welcomeReady ? 1 : 0)
                .animation(welcomeFade, value: page == .welcome)
                .animation(welcomeSettle, value: welcomeReady)
                .allowsHitTesting(false)
        }
    }

    private var primaryTitle: LocalizedStringKey {
        switch page {
        case .welcome: opening == .update ? "onboarding.update.start" : "onboarding.welcome.start"
        case .more: "onboarding.more.finish"
        case .defaultBrowser: "onboarding.default.set"
        default: "onboarding.continue"
        }
    }

    private var secondaryTitle: LocalizedStringKey? {
        switch page {
        case .fork: "onboarding.skip"
        // Before iOS 18.2, or asked too often, the system does not tell
        // whether the choice was made: after the trip it simply goes on.
        case .defaultBrowser: returnedFromSettings ? "onboarding.continue" : "onboarding.default.not_now"
        default: nil
        }
    }

    private func primaryAction() {
        if page == .defaultBrowser {
            guard let url = ExternalBrowser.defaultBrowserSettingsURL else { return next() }
            DefaultBrowser().willChoose()
            choosingDefaultBrowser = true
            UIApplication.shared.open(url)
        } else {
            next()
        }
    }

    private func connect(_ browser: DesktopBrowser) {
        if saveAccount != nil {
            signInTried = true
            connectingBrowser = browser
        } else {
            // No app around it (previews): play along.
            playedSignIn = true
        }
    }

    @ViewBuilder
    private var primaryButton: some View {
        if page == .fork {
            ConnectBrowserButton(size: .full, scheme: scheme, onConnect: connect)
        } else {
            PrimaryCapsuleButton(
                titleKey: primaryTitle,
                scheme: scheme,
                fill: page == .welcome ? welcomeInk(scheme) : nil,
                foreground: page == .welcome ? Color(white: 0.16) : nil,
                action: primaryAction
            )
        }
    }

    private var bottom: some View {
        VStack(spacing: 0) {
            Color.clear.frame(height: 24)
            primaryButton
                .padding(.horizontal, 24)
                .padding(.bottom, secondaryTitle == nil ? 12 : 0)
            if let secondaryTitle {
                OnboardingSecondaryButton(title: secondaryTitle, action: next)
                    .padding(.horizontal, 24)
                    .padding(.top, 6)
            }
            if offersSignInHelp { signInHelp }
        }
        .animation(.easeInOut(duration: 0.25), value: signInTried)
    }

    /// Only once the sign-in sheet has been open: a way out if it did not work.
    private var offersSignInHelp: Bool { page == .fork && signInTried }

    private var signInHelp: some View {
        Button(action: onSignInHelp) {
            Text("onboarding.zen.sign_in_help")
                .zenFont(15, design: .rounded)
                .foregroundStyle(ink.opacity(0.5))
                .frame(minHeight: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(PressedButtonStyle())
        .transition(.opacity)
    }

    /// Sideways the screen is short: the second choice and the main button
    /// share one row.
    private var compactBottom: some View {
        HStack(spacing: 12) {
            Spacer(minLength: 8)
            if offersSignInHelp { signInHelp }
            if let secondaryTitle {
                Button(action: next) {
                    Text(secondaryTitle)
                        .zenFont(17, weight: .semibold, design: .rounded)
                        .foregroundStyle(ink.opacity(0.65))
                        .padding(.horizontal, 12)
                        .frame(minHeight: 48)
                }
                .buttonStyle(PressedButtonStyle())
            }
            primaryButton
                .frame(width: page == .fork ? 320 : 260)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 8)
    }

    private var dots: some View {
        HStack(spacing: 6) {
            ForEach(Array(path.enumerated()), id: \.offset) { offset, _ in
                Capsule()
                    .fill(dotInk.opacity(offset == index ? 1 : 0.22))
                    .frame(width: offset == index ? 18 : 6, height: 6)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("onboarding.progress \(index + 1) \(path.count)"))
        .animation(.easeInOut(duration: 0.25), value: index)
    }

    private var ink: Color { Palette.ink(scheme) }
    private var dotInk: Color { page == .welcome ? welcomeInk(scheme) : ink }

    // MARK: Pages

    @ViewBuilder
    private func pageView(_ page: Page) -> some View {
        switch page {
        case .welcome:
            WelcomeIntro(opening: opening, animated: forward) {
                welcomeReady = true
            }
        case .search:
            OnboardingPage(
                choicesTitle: "onboarding.search.title",
                subtitle: "onboarding.search.subtitle"
            ) {
                SearchEngineCards(selection: $choices.searchEngineID, own: ownEngine)
            }
        case .privacy:
            OnboardingPage(
                title: "onboarding.privacy.title",
                subtitle: "onboarding.privacy.subtitle"
            ) {
                AdBlockDemo(blocking: choices.blocksAdsAndTrackers, cookieBanners: choices.cookieBannerMode != .off)
            } controls: {
                PrivacyControls(blockAds: $choices.blocksAdsAndTrackers, cookies: $choices.cookieBannerMode)
            }
        case .archive:
            OnboardingPage(
                title: "onboarding.archive.title",
                subtitle: "onboarding.archive.subtitle"
            ) {
                ArchiveDemo(after: choices.keptPageLifetime)
            } controls: {
                ArchiveChoices(selection: $choices.keptPageLifetime)
            }
        case .fork:
            OnboardingPage(title: "onboarding.zen.title", subtitle: "onboarding.zen.subtitle") {
                ZenDevicesIllustration()
            }
        case .spaces:
            OnboardingPage(title: "onboarding.sync.title", subtitle: "onboarding.sync.subtitle") {
                ZenSyncPreview()
            }
        case .defaultBrowser:
            OnboardingPage(title: "onboarding.default.title", subtitle: "onboarding.default.subtitle") {
                DefaultBrowserDemo()
            }
        case .start:
            OnboardingPage(title: "onboarding.start.title", subtitle: "onboarding.start.subtitle") {
                StartPreview(selection: choices.shownLaunchDestination(signedIn: hasSpaces))
            } controls: {
                StartCards(
                    selection: Binding(
                        get: { choices.shownLaunchDestination(signedIn: hasSpaces) },
                        set: { choices.launchDestination = $0 }
                    ),
                    showsSpaces: hasSpaces
                )
            }
        case .more:
            OnboardingPage(title: "onboarding.more.title", subtitle: nil) {
                MorePreview(feature: feature)
            } controls: {
                MoreList(selection: $feature)
            }
        }
    }
}

#Preview {
    OnboardingView(
        choices: OnboardingChoices(
            searchEngineID: SearchEngine.duckDuckGo.id,
            blocksAdsAndTrackers: true,
            cookieBannerMode: .decline,
            keptPageLifetime: .month,
            launchDestination: .tabs
        ),
        isSignedIn: false,
        onFinish: { _ in }
    )
}
