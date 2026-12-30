import Foundation
import Network

/// Mozilla's side of the sync, small enough to run inside a UI test: the
/// account calls, the token server and the encrypted storage with its
/// timestamps and refused writes. The app reaches it through
/// `UITestSupport.LoopbackTransport`, which keeps the address it meant to call
/// in a header. A test plays the computer by changing records here.
///
/// It answers as the app's contract (`shared/contract/SPEC.md`) expects it; it
/// does not notice when Mozilla changes something.
final class SyncServer: @unchecked Sendable {
    enum Trouble {
        case none
        /// Mozilla's servers answer, but only with errors.
        case down
        /// The account's session was ended elsewhere, a new password for example.
        case sessionEnded
    }

    private(set) var port: UInt16 = 0
    private let listener: NWListener
    private let queue = DispatchQueue(label: "SyncServer")
    /// Matches `UITestSupport.testAccount`.
    private let accountKeys = SyncCrypto.syncKeyBundle(fromKB: Data(repeating: 0x22, count: 32))
    private let keys = SyncCrypto.KeyBundle(
        encryptionKey: Data(repeating: 0x33, count: 32),
        hmacKey: Data(repeating: 0x44, count: 32)
    )

    // Everything below is only touched on `queue`.
    private var connections: [ObjectIdentifier: NWConnection] = [:]
    private var payloads: [String: [String: String]] = [:]
    private var modified: [String: Int] = [:]
    private var clock = 1_000
    private var trouble = Trouble.none
    private var calls: [String] = []
    private var beforeWrite: (() -> Void)?

    init() throws {
        listener = try NWListener(using: .tcp, on: .any)
        queue.setSpecific(key: Self.queueKey, value: true)
        let ready = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { state in
            if case .ready = state { ready.signal() }
        }
        listener.newConnectionHandler = { [weak self] in self?.accept($0) }
        listener.start(queue: queue)
        guard ready.wait(timeout: .now() + 5) == .success, let port = listener.port?.rawValue else {
            throw NSError(domain: "SyncServer", code: 1)
        }
        self.port = port
        try queue.sync {
            let bundle = [keys.encryptionKey.base64EncodedString(), keys.hmacKey.base64EncodedString()]
            let object: [String: Any] = ["default": bundle, "collections": [String: Any]()]
            store("crypto", "keys", try SyncCrypto.encryptBSO(
                plaintext: JSONSerialization.data(withJSONObject: object), keys: accountKeys
            ))
            // Plain JSON, the one record Mozilla does not encrypt.
            store("meta", "global", #"{"storageVersion":5,"engines":{"spaces":{"version":3},"bookmarks":{"version":2}}}"#)
        }
    }

    func stop() {
        listener.cancel()
    }

    // MARK: - What a test does and asks

    func set(_ trouble: Trouble) {
        queue.sync { self.trouble = trouble }
    }

    /// Runs once, after the app read and right before its next write arrives:
    /// the computer was faster.
    func beforeNextWrite(_ change: @escaping (SyncServer) -> Void) {
        queue.sync {
            beforeWrite = { [unowned self] in change(self) }
        }
    }

    func put(_ collection: String, _ id: String, _ record: [String: Any]) {
        onQueue {
            var record = record
            record["id"] = id
            guard let data = try? JSONSerialization.data(withJSONObject: record),
                  let payload = try? SyncCrypto.encryptBSO(plaintext: data, keys: keys)
            else { return assertionFailure("record \(id)") }
            store(collection, id, payload)
        }
    }

    func put(space id: String, _ name: String, children: [String]) {
        put("spaces", id, [
            "kind": "space",
            // A field of a newer Zen: whoever writes the space must keep it.
            "fromTheFuture": "kept",
            "data": ["uuid": id, "name": name, "icon": "🧭", "children": children] as [String: Any],
        ])
    }

    func put(tab id: String, _ title: String, _ url: String, space: String?, folder: String? = nil, essential: Bool = false) {
        var data: [String: Any] = ["tabId": id, "url": url, "title": title, "essential": essential]
        data["workspaceUuid"] = space
        data["folderId"] = folder
        put("spaces", id, ["kind": "tab", "data": data])
    }

    func record(_ collection: String, _ id: String) -> [String: Any]? {
        onQueue { payloads[collection]?[id].flatMap(open) }
    }

    func records(_ collection: String) -> [[String: Any]] {
        onQueue { (payloads[collection] ?? [:]).values.compactMap(open) }
    }

    /// "POST /v1/session/destroy" and the like, in the order they came.
    var received: [String] {
        onQueue { calls }
    }

    private func onQueue<T>(_ work: () -> T) -> T {
        // `beforeNextWrite` calls back in on the queue.
        DispatchQueue.getSpecific(key: Self.queueKey) == true ? work() : queue.sync(execute: work)
    }

    private static let queueKey = DispatchSpecificKey<Bool>()

    private func open(_ payload: String) -> [String: Any]? {
        guard let data = try? SyncCrypto.decryptBSO(payloadJSON: payload, keys: keys) else { return nil }
        return try? JSONSerialization.jsonObject(with: data) as? [String: Any]
    }

    private func store(_ collection: String, _ id: String, _ payload: String) {
        clock += 1
        payloads[collection, default: [:]][id] = payload
        modified["\(collection)/\(id)"] = clock
        modified[collection] = clock
    }

    // MARK: - Answers

    private struct Request {
        let method: String
        let url: URL
        let headers: [String: String]
        let body: Data
    }

    private struct Answer {
        var status = 200
        var json: Any = [String: Any]()
        var modified: Int?
    }

    private func answer(_ request: Request) -> Answer {
        let path = request.url.path
        calls.append("\(request.method) \(path)")
        if trouble == .down { return Answer(status: 503, json: ["error": "down"]) }
        switch request.url.host ?? "" {
        case "token.services.mozilla.com":
            return Answer(json: [
                "uid": 1, "api_endpoint": "https://sync.test/1.5/1", "id": "hawk", "key": "key", "duration": 3600,
            ])
        case "sync.test":
            // An ended session takes its storage keys with it.
            if trouble == .sessionEnded { return Answer(status: 401) }
            return storage(request)
        default:
            if trouble == .sessionEnded {
                return Answer(status: 401, json: ["errno": 110, "message": "Invalid authentication token"])
            }
            if path.hasSuffix("/token") { return Answer(json: ["access_token": "access"]) }
            if path.hasSuffix("/account/scoped-key-data") {
                return Answer(json: ["https://identity.mozilla.com/apps/oldsync": ["keyRotationTimestamp": 0]])
            }
            if path.hasSuffix("/account/devices") { return Answer(json: [Any]()) }
            if path.hasSuffix("/account/device") { return Answer(json: ["id": "this-phone"]) }
            return Answer()
        }
    }

    private func storage(_ request: Request) -> Answer {
        let parts = request.url.path.split(separator: "/").map(String.init)
        if parts.suffix(2) == ["info", "collections"] {
            return Answer(json: modified.filter { !$0.key.contains("/") }.mapValues(Double.init))
        }
        guard let start = parts.firstIndex(of: "storage"), parts.count > start + 1 else { return Answer(status: 404) }
        let collection = parts[start + 1]
        let id = parts.count > start + 2 ? parts[start + 2] : nil
        if request.method != "GET", let change = beforeWrite {
            beforeWrite = nil
            change()
        }
        let target = id.map { "\(collection)/\($0)" } ?? collection
        let current = modified[target] ?? 0
        if let condition = request.headers["x-if-unmodified-since"].flatMap(Double.init), condition < Double(current) {
            return Answer(status: 412, modified: current)
        }
        let json = try? JSONSerialization.jsonObject(with: request.body)
        switch (request.method, id) {
        case ("GET", let id?):
            guard let payload = payloads[collection]?[id] else { return Answer(status: 404) }
            return Answer(json: ["id": id, "payload": payload], modified: current)
        case ("GET", nil):
            let list = (payloads[collection] ?? [:]).sorted { $0.key < $1.key }
            return Answer(json: list.map { ["id": $0.key, "payload": $0.value] }, modified: current)
        case ("PUT", let id?):
            guard let payload = (json as? [String: Any])?["payload"] as? String else { return Answer(status: 400) }
            store(collection, id, payload)
            return Answer(json: clock, modified: clock)
        case ("POST", nil):
            guard let records = json as? [[String: Any]] else { return Answer(status: 400) }
            var saved: [String] = []
            for record in records {
                guard let id = record["id"] as? String, let payload = record["payload"] as? String else { continue }
                store(collection, id, payload)
                saved.append(id)
            }
            return Answer(json: ["success": saved, "failed": [String: Any]()] as [String: Any], modified: clock)
        default:
            return Answer(status: 405)
        }
    }

    // MARK: - HTTP

    private func accept(_ connection: NWConnection) {
        let id = ObjectIdentifier(connection)
        connections[id] = connection
        connection.stateUpdateHandler = { [weak self, weak connection] state in
            switch state {
            case .ready: if let connection { self?.receive(connection, Data()) }
            case .failed: connection?.cancel()
            case .cancelled: self?.connections[id] = nil
            default: break
            }
        }
        connection.start(queue: queue)
    }

    private func receive(_ connection: NWConnection, _ soFar: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 256 * 1024) { [weak self, weak connection] data, _, done, _ in
            guard let self, let connection else { return }
            let buffer = soFar + (data ?? Data())
            if let request = Self.parse(buffer) {
                self.send(self.answer(request), on: connection)
            } else if done {
                connection.cancel()
            } else {
                self.receive(connection, buffer)
            }
        }
    }

    /// Nil until the whole body is there.
    private static func parse(_ data: Data) -> Request? {
        guard let end = data.range(of: Data("\r\n\r\n".utf8)) else { return nil }
        var lines = String(decoding: data[..<end.lowerBound], as: UTF8.self).components(separatedBy: "\r\n")
        let method = lines.removeFirst().components(separatedBy: " ")[0]
        var headers: [String: String] = [:]
        for line in lines {
            guard let colon = line.firstIndex(of: ":") else { continue }
            headers[line[..<colon].lowercased()] = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
        }
        let body = data[end.upperBound...]
        guard body.count >= Int(headers["content-length"] ?? "0") ?? 0,
              let url = headers["x-meant-for"].flatMap(URL.init(string:))
        else { return nil }
        return Request(method: method, url: url, headers: headers, body: Data(body))
    }

    private func send(_ answer: Answer, on connection: NWConnection) {
        let body = (try? JSONSerialization.data(withJSONObject: answer.json, options: .fragmentsAllowed)) ?? Data()
        var head = "HTTP/1.1 \(answer.status) Answer\r\nContent-Type: application/json\r\nContent-Length: \(body.count)\r\n"
        if let modified = answer.modified { head += "X-Last-Modified: \(modified).00\r\n" }
        head += "Connection: close\r\n\r\n"
        connection.send(content: Data(head.utf8) + body, completion: .contentProcessed { _ in connection.cancel() })
    }
}
