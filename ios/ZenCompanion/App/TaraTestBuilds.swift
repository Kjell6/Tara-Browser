#if TARA_TEST
import CryptoKit
import SwiftUI

/// The finished builds of all branches on the Mac, and the switch to another.
/// The other side is `scripts/tara-test`.
@MainActor
@Observable
final class TaraTestBuilds {
    static let shared = TaraTestBuilds()

    struct Build: Decodable, Identifiable {
        let id: String
        let label: String
        let builtAt: Double
        let installed: Bool
    }

    private struct Answer: Decodable {
        let builds: [Build]
        let installing: String?
        let problem: String?
    }

    /// Written into this app by the Mac when it installs a build.
    private struct Mac: Decodable {
        let url: URL
        let key: String
    }

    private(set) var builds: [Build] = []
    /// Nil until the Mac was asked once.
    private(set) var isReachable: Bool?
    /// The build on its way. The app ends when it arrives.
    private(set) var installing: Build?
    var problem: String?

    private static let unreachable = "Your Mac can\u{2019}t be reached. Make sure it is on and on the same Wi-Fi. "
        + "This build keeps working."

    func refresh() async {
        guard let answer = await ask("GET", "/builds") else { return }
        builds = answer.builds
    }

    func install(_ build: Build) async {
        guard installing == nil else { return }
        installing = build
        // A locked iPhone would break off the installation.
        UIApplication.shared.isIdleTimerDisabled = true
        defer {
            installing = nil
            UIApplication.shared.isIdleTimerDisabled = false
        }
        let name = build.id.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        guard await ask("POST", "/install/\(name)") != nil else {
            problem = Self.unreachable
            return
        }
        for _ in 0..<120 {
            try? await Task.sleep(for: .seconds(1))
            guard let answer = await ask("GET", "/builds"), answer.installing == nil else { continue }
            builds = answer.builds
            problem = answer.problem
            return
        }
        problem = Self.unreachable
    }

    private func ask(_ method: String, _ path: String) async -> Answer? {
        guard let data = try? Data(contentsOf: URL.libraryDirectory.appending(path: "tara-test-mac.json")),
              let mac = try? JSONDecoder().decode(Mac.self, from: data),
              let url = URL(string: mac.url.absoluteString + path) else {
            isReachable = false
            return nil
        }
        let time = String(Int(Date().timeIntervalSince1970))
        let nonce = UUID().uuidString
        let signature = HMAC<SHA256>.authenticationCode(
            for: Data("\(method)\n\(path)\n\(time)\n\(nonce)".utf8), using: SymmetricKey(data: Data(mac.key.utf8))
        )
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 6)
        request.httpMethod = method
        request.setValue(time, forHTTPHeaderField: "X-Tara-Time")
        request.setValue(nonce, forHTTPHeaderField: "X-Tara-Nonce")
        request.setValue(signature.map { String(format: "%02x", $0) }.joined(), forHTTPHeaderField: "X-Tara-Signature")
        guard let (body, response) = try? await URLSession.shared.data(for: request),
              let status = (response as? HTTPURLResponse)?.statusCode, (200..<300).contains(status) else {
            isReachable = false
            return nil
        }
        isReachable = true
        // An accepted installation has nothing to tell yet.
        return (try? JSONDecoder().decode(Answer.self, from: body)) ?? Answer(builds: builds, installing: nil, problem: nil)
    }
}

/// The test label in the tab switcher, as the menu of all branches' builds.
struct TaraTestBuildMenu: View {
    let label: String
    @State private var model = TaraTestBuilds.shared
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        Menu {
            if model.isReachable == false {
                Section("Your Mac can\u{2019}t be reached. Make sure it is on and on the same Wi-Fi.") {
                    Button("Try Again", systemImage: "arrow.clockwise") { Task { await model.refresh() } }
                }
            } else if model.builds.isEmpty {
                Text(model.isReachable == nil ? "Asking your Mac\u{2026}" : "No builds on your Mac")
            } else {
                ForEach(model.builds) { build in
                    Button {
                        guard !build.installed else { return }
                        Task { await model.install(build) }
                    } label: {
                        if build.installed { Image(systemName: "checkmark") }
                        Text(verbatim: build.label)
                        Text("Built \(Date(timeIntervalSince1970: build.builtAt).formatted(.relative(presentation: .named)))")
                    }
                }
            }
        } label: {
            HStack(spacing: 7) {
                if let installing = model.installing {
                    ProgressView().controlSize(.small)
                    Text("Installing \(installing.label)\u{2026}")
                } else {
                    Text(verbatim: label)
                    Image(systemName: "chevron.down").font(.system(size: 11, weight: .bold))
                }
            }
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(Palette.ink(scheme))
            .lineLimit(1)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .floatingGlassCapsule()
        }
        .menuOrder(.fixed)
        .disabled(model.installing != nil)
        .task {
            // Up to date whenever it is opened.
            while !Task.isCancelled {
                if model.installing == nil { await model.refresh() }
                try? await Task.sleep(for: .seconds(10))
            }
        }
        .alert("Could not switch", isPresented: Binding(
            get: { model.problem != nil }, set: { if !$0 { model.problem = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(verbatim: model.problem ?? "")
        }
    }
}
#endif
