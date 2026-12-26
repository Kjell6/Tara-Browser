import Foundation

/// Ardia's hybrid logical clock: `wall.counter.device`, compared as a string.
struct ArdiaClock: Equatable {
    /// A stamp further ahead than this is not taken in yet.
    static let mostLead: Double = 30 * 86_400_000
    private static let wallDigits = 9
    private static let counterDigits = 4
    private static let wallMax = 101_559_956_668_415.0 // 36^9 - 1
    private static let counterMax = 1_679_615.0 // 36^4 - 1

    var wall: Double = 0
    var counter: Double = 0

    mutating func tick(now: Double, device: String) -> String {
        let time = min(max(0, now.rounded(.down)), Self.wallMax)
        if time > wall {
            wall = time
            counter = 0
        } else if counter >= Self.counterMax {
            if wall < Self.wallMax {
                wall += 1
                counter = 0
            }
        } else {
            counter += 1
        }
        return Self.format(wall, digits: Self.wallDigits) + "." + Self.format(counter, digits: Self.counterDigits) + "." + device
    }

    mutating func observe(_ stamp: String, now: Double) {
        guard var (seenWall, seenCounter) = Self.parse(stamp), seenWall <= max(0, now) + Self.mostLead else { return }
        if seenCounter > Self.counterMax {
            (seenWall, seenCounter) = seenWall >= Self.wallMax ? (Self.wallMax, Self.counterMax) : (seenWall + 1, 0)
        }
        if seenWall > wall || (seenWall == wall && seenCounter > counter) {
            wall = seenWall
            counter = seenCounter
        }
    }

    /// True for a stamp that is malformed or too far ahead to take in now.
    static func mustWait(_ stamp: String, now: Double) -> Bool {
        guard let (wall, _) = parse(stamp) else { return true }
        return wall - mostLead > max(0, now)
    }

    static func wall(of stamp: String) -> Double { parse(stamp)?.0 ?? 0 }

    private static func parse(_ stamp: String) -> (Double, Double)? {
        let parts = stamp.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count >= 3, parts[0].utf8.count == wallDigits, (counterDigits...12).contains(parts[1].utf8.count),
              let wall = number(parts[0]), let counter = number(parts[1])
        else { return nil }
        return (wall, counter)
    }

    private static func number(_ text: Substring) -> Double? {
        guard text.utf8.allSatisfy({ (48...57).contains($0) || (97...122).contains($0) }),
              let value = Int64(text, radix: 36)
        else { return nil }
        return Double(value)
    }

    private static func format(_ value: Double, digits: Int) -> String {
        let text = String(Int64(value), radix: 36)
        return String(repeating: "0", count: max(0, digits - text.count)) + text
    }
}

struct ArdiaRecord: Equatable {
    var stamp: String
    /// `.null` marks a deleted record.
    var value: ArdiaJSON
    var device: String
    var seq: Int

    /// Whether this record wins over `other` for the same key.
    func supersedes(_ other: ArdiaRecord) -> Bool {
        if stamp != other.stamp { return ArdiaOrder.less(other.stamp, stamp) }
        if value.isNull != other.value.isNull { return value.isNull }
        if device != other.device { return ArdiaOrder.less(other.device, device) }
        return seq > other.seq
    }
}

struct ArdiaOp: Equatable {
    var key: String
    var stamp: String
    var value: ArdiaJSON
}

/// One change file of this device. Its id and number are settled before the
/// first write, so a repeated write is the same file again.
struct ArdiaBatch: Equatable {
    var fileID: String
    var seq: Int
    var at: Double
    var ops: [ArdiaOp]

    func payload(device: String) throws -> Data {
        try JSONSerialization.data(withJSONObject: [
            "v": 1,
            "kind": "log",
            "device": device,
            "seq": seq,
            "at": ArdiaJSON.number(at).raw,
            "ops": ops.map { ["k": $0.key, "h": $0.stamp, "v": $0.value.raw] }
        ] as [String: Any])
    }
}

/// A decoded sync file (`shared/contract/ardia/SPEC.md` §4).
enum ArdiaFile {
    struct Log {
        var device: String
        var seq: Int
        var at: Double
        var ops: [ArdiaOp]
    }

    struct Snapshot {
        var device: String
        var at: Double
        var covered: [String: Int]
        var seen: [String: Double]
        var records: [String: ArdiaRecord]
    }

    case log(Log)
    case snapshot(Snapshot)

    init?(payload: Data) {
        guard let file = (try? JSONSerialization.jsonObject(with: payload)) as? [String: Any],
              Self.number(file["v"]) == 1,
              let device = file["device"] as? String,
              let at = Self.number(file["at"])
        else { return nil }
        switch file["kind"] as? String {
        case "log":
            guard let seq = Self.count(file["seq"]), let list = file["ops"] as? [Any] else { return nil }
            var ops: [ArdiaOp] = []
            for entry in list {
                guard let op = entry as? [String: Any], let key = op["k"] as? String,
                      let stamp = op["h"] as? String, let value = op["v"]
                else { return nil }
                if ArdiaScope.keeps(key) {
                    ops.append(ArdiaOp(key: key, stamp: stamp, value: ArdiaScope.reduced(key, ArdiaJSON(value))))
                }
            }
            self = .log(Log(device: device, seq: seq, at: at, ops: ops))
        case "snapshot":
            guard let vv = file["vv"] as? [String: Any], let seen = file["seen"] as? [String: Any],
                  let list = file["records"] as? [String: Any]
            else { return nil }
            var snapshot = Snapshot(device: device, at: at, covered: [:], seen: [:], records: [:])
            for (id, raw) in vv {
                guard let seq = Self.count(raw) else { return nil }
                snapshot.covered[id] = seq
            }
            for (id, raw) in seen {
                guard let time = Self.number(raw) else { return nil }
                snapshot.seen[id] = time
            }
            for (key, entry) in list {
                guard let record = entry as? [String: Any], let stamp = record["h"] as? String,
                      let value = record["v"], let origin = record["o"] as? [Any], origin.count == 2,
                      let device = origin[0] as? String, let seq = Self.count(origin[1])
                else { return nil }
                if ArdiaScope.keeps(key) {
                    snapshot.records[key] = ArdiaRecord(
                        stamp: stamp,
                        value: ArdiaScope.reduced(key, ArdiaJSON(value)),
                        device: device,
                        seq: seq
                    )
                }
            }
            self = .snapshot(snapshot)
        default:
            return nil
        }
    }

    private static func number(_ raw: Any?) -> Double? {
        raw.flatMap { ArdiaJSON($0).number }
    }

    private static func count(_ raw: Any?) -> Int? {
        number(raw).flatMap { Int(exactly: $0) }.flatMap { $0 >= 0 && $0 < 1 << 53 ? $0 : nil }
    }

    /// Snapshots first, the ones that cover more last; then logs.
    static func inOrder(_ files: [(id: String, file: ArdiaFile)]) -> [(id: String, file: ArdiaFile)] {
        func rank(_ file: ArdiaFile) -> (Double, Double, String)? {
            guard case .snapshot(let snapshot) = file else { return nil }
            return (snapshot.covered.values.reduce(0) { $0 + Double($1) }, snapshot.at, snapshot.device)
        }
        return files.sorted { a, b in
            switch (rank(a.file), rank(b.file)) {
            case (.some, .none): return true
            case (.none, _): return false
            case (.some(let x), .some(let y)):
                if x.0 != y.0 { return x.0 < y.0 }
                if x.1 != y.1 { return x.1 < y.1 }
                if x.2 != y.2 { return ArdiaOrder.less(x.2, y.2) }
                return ArdiaOrder.less(a.id, b.id)
            }
        }
    }
}

/// One scope of the sync (`app`, or `p:<profile>`), merged from its files the
/// way Ardia merges them, plus this device's changes that are not written yet.
struct ArdiaScope: Equatable {
    var records: [String: ArdiaRecord] = [:]
    /// Per device, the change number up to which everything is merged.
    var covered: [String: Int] = [:]
    /// Changes merged ahead of a gap.
    var extra: [String: Set<Int>] = [:]
    /// Files already merged.
    var files: Set<String> = []
    /// When each device last wrote here.
    var seen: [String: Double] = [:]
    var seq = 0
    var outbox: [ArdiaOp] = []
    var pending: ArdiaBatch?

    /// Passwords, extensions and settings stay out of this phone's copy.
    static func keeps(_ key: String) -> Bool {
        !["pws:", "ext:", "set:"].contains { key.hasPrefix($0) }
    }

    /// History can be tens of thousands of pages: only what the list shows of
    /// a page is kept.
    static func reduced(_ key: String, _ value: ArdiaJSON) -> ArdiaJSON {
        guard key.hasPrefix("h:"), let visits = value["vt"]?.array else { return value }
        return .object([
            "t": .string(value["t"]?.string ?? ""),
            "at": .number(visits.compactMap(\.number).max() ?? 0)
        ])
    }

    static let mostHistory = 3_000

    func value(_ key: String) -> ArdiaJSON? {
        guard let record = records[key], !record.value.isNull else { return nil }
        return record.value
    }

    /// Live records under `prefix`, keyed by what follows it.
    func live(_ prefix: String) -> [String: ArdiaJSON] {
        var out: [String: ArdiaJSON] = [:]
        for (key, record) in records where key.hasPrefix(prefix) && !record.value.isNull {
            out[String(key.dropFirst(prefix.count))] = record.value
        }
        return out
    }

    // MARK: Merging

    /// Merges one file. False when part of it must wait, because a clock that
    /// wrote it runs far ahead; the file is then read again later.
    mutating func merge(_ file: ArdiaFile, clock: inout ArdiaClock, now: Double) -> Bool {
        switch file {
        case .log(let log): return merge(log, clock: &clock, now: now)
        case .snapshot(let snapshot): return merge(snapshot, clock: &clock, now: now)
        }
    }

    private mutating func merge(_ log: ArdiaFile.Log, clock: inout ArdiaClock, now: Double) -> Bool {
        see(log.device, at: log.at)
        guard !isMerged(log.device, log.seq) else { return true }
        var complete = true
        for op in log.ops {
            guard !ArdiaClock.mustWait(op.stamp, now: now) else {
                complete = false
                continue
            }
            let record = ArdiaRecord(stamp: op.stamp, value: op.value, device: log.device, seq: log.seq)
            merge(record, for: op.key, clock: &clock, now: now)
        }
        if complete { markMerged(log.device, log.seq) }
        return complete
    }

    private mutating func merge(_ snapshot: ArdiaFile.Snapshot, clock: inout ArdiaClock, now: Double) -> Bool {
        for (device, at) in snapshot.seen { see(device, at: at) }
        see(snapshot.device, at: snapshot.at)
        var caps: [String: Int] = [:]
        for (key, record) in snapshot.records where !isMerged(record.device, record.seq) {
            guard !ArdiaClock.mustWait(record.stamp, now: now) else {
                caps[record.device] = min(caps[record.device] ?? .max, record.seq - 1)
                continue
            }
            merge(record, for: key, clock: &clock, now: now)
        }
        // A record the snapshot covers but no longer lists was cleaned away.
        let unsent = Dictionary(
            ((pending?.ops ?? []) + outbox).map { ($0.key, $0.stamp) },
            uniquingKeysWith: { _, last in last }
        )
        for (key, record) in records
        where snapshot.records[key] == nil && unsent[key] != record.stamp
            && (snapshot.covered[record.device] ?? 0) >= record.seq {
            records[key] = nil
        }
        for (device, seq) in snapshot.covered { raiseMerged(device, to: min(seq, caps[device] ?? .max)) }
        return caps.isEmpty
    }

    private mutating func merge(_ record: ArdiaRecord, for key: String, clock: inout ArdiaClock, now: Double) {
        clock.observe(record.stamp, now: now)
        if let current = records[key], !record.supersedes(current) { return }
        records[key] = record
    }

    private mutating func see(_ device: String, at time: Double) {
        if time > seen[device] ?? -.infinity { seen[device] = time }
    }

    private func isMerged(_ device: String, _ seq: Int) -> Bool {
        (covered[device] ?? 0) >= seq || extra[device]?.contains(seq) == true
    }

    private mutating func markMerged(_ device: String, _ seq: Int) {
        guard (covered[device] ?? 0) < seq else { return }
        extra[device, default: []].insert(seq)
        closeGap(device)
    }

    private mutating func raiseMerged(_ device: String, to seq: Int) {
        guard seq > covered[device] ?? 0 else { return }
        covered[device] = seq
        closeGap(device)
    }

    private mutating func closeGap(_ device: String) {
        var top = covered[device] ?? 0
        var ahead = (extra[device] ?? []).filter { $0 > top }
        while ahead.remove(top + 1) != nil { top += 1 }
        covered[device] = top
        extra[device] = ahead.isEmpty ? nil : ahead
    }

    /// Drops the oldest history beyond what the list ever shows.
    mutating func trimHistory() {
        let pages = records.filter { $0.key.hasPrefix("h:") && !$0.value.value.isNull }
        guard pages.count > Self.mostHistory else { return }
        let oldest = pages.sorted { ($0.value.value["at"]?.number ?? 0) < ($1.value.value["at"]?.number ?? 0) }
        for (key, _) in oldest.prefix(pages.count - Self.mostHistory) { records[key] = nil }
    }

    // MARK: Writing

    /// Settles the next change file of this device, or repeats the one whose
    /// write did not finish.
    mutating func nextBatch(now: Double) -> ArdiaBatch? {
        if let pending { return pending }
        guard !outbox.isEmpty else { return nil }
        seq += 1
        pending = ArdiaBatch(fileID: ArdiaKeys.newID(), seq: seq, at: now, ops: outbox)
        outbox = []
        return pending
    }

    mutating func finish(_ batch: ArdiaBatch, device: String) {
        guard pending?.seq == batch.seq else { return }
        pending = nil
        files.insert(batch.fileID)
        markMerged(device, batch.seq)
        see(device, at: batch.at)
    }
}

/// This device's whole copy of an Ardia sync.
struct ArdiaReplica: Equatable {
    static let app = "app"

    var device: String
    var clock = ArdiaClock()
    var scopes: [String: ArdiaScope] = [:]

    init(device: String = ArdiaKeys.newID()) {
        self.device = device
    }

    static func scope(ofProfile id: String) -> String { "p:\(id)" }

    /// Changes one record here and queues it for the folder.
    mutating func put(_ value: ArdiaJSON, for key: String, in scope: String, now: Double) {
        var state = scopes[scope] ?? ArdiaScope()
        let op = ArdiaOp(key: key, stamp: clock.tick(now: now, device: device), value: value)
        state.records[key] = ArdiaRecord(stamp: op.stamp, value: value, device: device, seq: state.seq + 1)
        state.outbox.removeAll { $0.key == key }
        state.outbox.append(op)
        scopes[scope] = state
    }

    /// Deletes a record; one that is not there needs no deletion.
    mutating func remove(_ key: String, in scope: String, now: Double) {
        guard scopes[scope]?.value(key) != nil else { return }
        put(.null, for: key, in: scope, now: now)
    }

    /// Merges files read from a scope's folder.
    mutating func merge(_ files: [(id: String, file: ArdiaFile)], into scope: String, now: Double) {
        guard !files.isEmpty else { return }
        var state = scopes[scope] ?? ArdiaScope()
        for (id, file) in ArdiaFile.inOrder(files) where state.merge(file, clock: &clock, now: now) {
            state.files.insert(id)
        }
        state.trimHistory()
        scopes[scope] = state
    }
}

// MARK: - Storage on this device

extension ArdiaReplica {
    private static let version = 1

    func encoded() throws -> Data {
        func op(_ op: ArdiaOp) -> [Any] { [op.key, op.stamp, op.value.raw] }
        let scopes = scopes.mapValues { scope -> [String: Any] in
            var out: [String: Any] = [
                "records": scope.records.mapValues { [$0.stamp, $0.value.raw, $0.device, $0.seq] as [Any] },
                "covered": scope.covered,
                "extra": scope.extra.mapValues { $0.sorted() },
                "files": scope.files.sorted(),
                "seen": scope.seen,
                "seq": scope.seq,
                "outbox": scope.outbox.map(op)
            ]
            if let pending = scope.pending {
                out["pending"] = [
                    "id": pending.fileID, "seq": pending.seq, "at": pending.at, "ops": pending.ops.map(op)
                ] as [String: Any]
            }
            return out
        }
        return try JSONSerialization.data(withJSONObject: [
            "version": Self.version,
            "device": device,
            "clock": [clock.wall, clock.counter],
            "scopes": scopes
        ] as [String: Any])
    }

    init?(encoded data: Data) {
        guard let file = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              file["version"] as? Int == Self.version,
              let device = file["device"] as? String, !device.isEmpty,
              let clock = file["clock"] as? [Double], clock.count == 2,
              let scopes = file["scopes"] as? [String: [String: Any]]
        else { return nil }
        self.init(device: device)
        self.clock = ArdiaClock(wall: clock[0], counter: clock[1])
        func ops(_ raw: Any?) -> [ArdiaOp]? {
            (raw as? [[Any]])?.compactMap { entry in
                guard entry.count == 3, let key = entry[0] as? String, let stamp = entry[1] as? String else { return nil }
                return ArdiaOp(key: key, stamp: stamp, value: ArdiaJSON(entry[2]))
            }
        }
        for (name, raw) in scopes {
            guard let records = raw["records"] as? [String: [Any]],
                  let covered = raw["covered"] as? [String: Int],
                  let extra = raw["extra"] as? [String: [Int]],
                  let files = raw["files"] as? [String],
                  let seen = raw["seen"] as? [String: Double],
                  let seq = raw["seq"] as? Int,
                  let outbox = ops(raw["outbox"])
            else { return nil }
            var scope = ArdiaScope()
            for (key, entry) in records {
                guard entry.count == 4, let stamp = entry[0] as? String,
                      let device = entry[2] as? String, let seq = entry[3] as? Int
                else { return nil }
                scope.records[key] = ArdiaRecord(stamp: stamp, value: ArdiaJSON(entry[1]), device: device, seq: seq)
            }
            scope.covered = covered
            scope.extra = extra.mapValues(Set.init)
            scope.files = Set(files)
            scope.seen = seen
            scope.seq = seq
            scope.outbox = outbox
            if let pending = raw["pending"] as? [String: Any] {
                guard let id = pending["id"] as? String, let seq = pending["seq"] as? Int,
                      let at = pending["at"] as? Double, let list = ops(pending["ops"])
                else { return nil }
                scope.pending = ArdiaBatch(fileID: id, seq: seq, at: at, ops: list)
            }
            self.scopes[name] = scope
        }
    }
}
