import Foundation
import Observation

/// What connecting to Ardia needs from the engine, replaceable in tests.
protocol ArdiaJoining: Sendable {
    func join(_ account: ArdiaAccount, folder: URL) async throws -> ArdiaEngine.Outcome
    func sync(_ account: ArdiaAccount) async throws -> ArdiaEngine.Outcome
    /// Undoes a join that did not become a sign-in.
    func abandon(_ account: ArdiaAccount) async
}

struct LiveArdiaJoining: ArdiaJoining {
    func join(_ account: ArdiaAccount, folder: URL) async throws -> ArdiaEngine.Outcome {
        try await ArdiaEngine.shared.join(account, folder: folder, deviceName: ArdiaSyncProvider.deviceName)
    }

    func sync(_ account: ArdiaAccount) async throws -> ArdiaEngine.Outcome {
        // Not listed on the desktop before the sign-in is finished.
        try await ArdiaEngine.shared.sync(account, deviceName: ArdiaSyncProvider.deviceName, announces: false)
    }

    func abandon(_ account: ArdiaAccount) async { await ArdiaEngine.shared.abandon(account) }
}

/// Connects this phone to an Ardia sync: the folder from the system's picker
/// and the 24 words. Nothing is kept until both belong together and the first
/// profile has arrived.
@MainActor
@Observable
final class ArdiaSetupModel {
    var phrase = "" { didSet { if phrase != oldValue { phraseError = nil } } }
    private(set) var folder: URL?
    private(set) var isConnecting = false
    /// About the words, shown under them.
    private(set) var phraseError: String?
    /// About the folder or the sync itself.
    private(set) var error: String?

    private let joining: ArdiaJoining
    private let pause: @Sendable () async throws -> Void
    /// How often an empty first read is tried again while files arrive.
    private let mostTries: Int

    init(
        joining: ArdiaJoining = LiveArdiaJoining(),
        mostTries: Int = 20,
        pause: @escaping @Sendable () async throws -> Void = { try await Task.sleep(for: .seconds(2)) }
    ) {
        self.joining = joining
        self.mostTries = mostTries
        self.pause = pause
    }

    var wordCount: Int { ArdiaPhrase.typedWords(phrase).count }
    var folderName: String? { folder.map { FileManager.default.displayName(atPath: $0.path) } }
    var canConnect: Bool { folder != nil && wordCount > 0 && !isConnecting }

    func picked(_ result: Result<URL, Error>) {
        error = nil
        switch result {
        case .success(let url): folder = url
        case .failure: error = ArdiaSyncError.folderUnavailable.localizedDescription
        }
    }

    /// The connected account, or nil with the reason on screen.
    func connect() async -> AccountSnapshot? {
        guard let folder, !isConnecting else { return nil }
        error = nil
        phraseError = nil
        let entropy: Data
        do {
            entropy = try ArdiaPhrase.entropy(from: phrase)
        } catch {
            phraseError = Self.message(for: error)
            return nil
        }
        isConnecting = true
        defer { isConnecting = false }
        let account = ArdiaAccount(uid: UUID().uuidString.lowercased(), entropy: entropy)
        do {
            var outcome = try await joining.join(account, folder: folder)
            var tries = 0
            // iCloud hands the files over one by one.
            while ArdiaView(replica: outcome.replica).profiles.isEmpty {
                tries += 1
                guard tries <= mostTries else { throw ArdiaSyncError.stillDownloading }
                try await pause()
                outcome = try await joining.sync(account)
            }
            try Task.checkCancellation()
        } catch {
            await joining.abandon(account)
            if !(error is CancellationError) { self.error = error.zenUserMessage }
            return nil
        }
        return AccountSnapshot(
            email: "",
            uid: account.uid,
            sessionTokenHex: "",
            kBHex: "",
            browser: .ardia,
            ardiaEntropyHex: FxACrypto.hex(entropy)
        )
    }

    /// The account could not be stored: nothing of the join stays behind.
    func saveFailed(_ account: AccountSnapshot, _ message: String) async {
        error = message
        if let ardia = account.ardia { await joining.abandon(ardia) }
    }

    private static func message(for error: Error) -> String {
        switch error as? ArdiaPhraseError {
        case .wordCount(let count):
            String(localized: "ardia.setup.phrase.count \(count) \(ArdiaPhrase.wordCount)")
        case .unknownWord(let word, let position):
            String(localized: "ardia.setup.phrase.unknown_word \(word) \(position)")
        case .checksum, nil:
            String(localized: "ardia.setup.phrase.checksum")
        }
    }
}
