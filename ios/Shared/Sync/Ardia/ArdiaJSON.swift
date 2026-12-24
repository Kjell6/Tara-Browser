import Foundation

/// A JSON value of an Ardia record. Records keep every field as read, so an
/// edit never drops one this app doesn't know.
enum ArdiaJSON: Equatable {
    case null
    case bool(Bool)
    case number(Double)
    case string(String)
    case array([ArdiaJSON])
    case object([String: ArdiaJSON])

    init(_ raw: Any) {
        switch raw {
        case let string as String:
            self = .string(string)
        case let number as NSNumber:
            // Foundation bridges booleans and numbers to one class.
            self = CFGetTypeID(number) == CFBooleanGetTypeID() ? .bool(number.boolValue) : .number(number.doubleValue)
        case let array as [Any]:
            self = .array(array.map(ArdiaJSON.init))
        case let object as [String: Any]:
            self = .object(object.mapValues(ArdiaJSON.init))
        default:
            self = .null
        }
    }

    /// The value as `JSONSerialization` takes it.
    var raw: Any {
        switch self {
        case .null: return NSNull()
        case .bool(let value): return value
        case .number(let value):
            if let whole = Int64(exactly: value) { return whole }
            return value.isFinite ? value : 0
        case .string(let value): return value
        case .array(let values): return values.map(\.raw)
        case .object(let values): return values.mapValues(\.raw)
        }
    }

    var isNull: Bool { self == .null }

    subscript(key: String) -> ArdiaJSON? {
        guard case .object(let fields) = self else { return nil }
        return fields[key]
    }

    var string: String? {
        guard case .string(let value) = self else { return nil }
        return value
    }

    /// The string when it holds anything.
    var text: String? {
        guard let value = string, !value.isEmpty else { return nil }
        return value
    }

    var number: Double? {
        guard case .number(let value) = self, value.isFinite else { return nil }
        return value
    }

    var bool: Bool? {
        guard case .bool(let value) = self else { return nil }
        return value
    }

    var array: [ArdiaJSON]? {
        guard case .array(let values) = self else { return nil }
        return values
    }

    var isObject: Bool {
        guard case .object = self else { return false }
        return true
    }

    /// The object with `key` set to `value`, every other field kept.
    func setting(_ key: String, _ value: ArdiaJSON) -> ArdiaJSON {
        guard case .object(var fields) = self else { return .object([key: value]) }
        fields[key] = value
        return .object(fields)
    }
}

/// Ardia's desktop orders strings by UTF-16 code units, which Swift's `<` on
/// strings does not.
enum ArdiaOrder {
    static func less(_ a: String, _ b: String) -> Bool {
        a.utf16.lexicographicallyPrecedes(b.utf16)
    }

    private static let digits = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".utf8)
    private static let values = Dictionary(uniqueKeysWithValues: digits.enumerated().map { ($1, $0) })

    /// Fractional positions for a list: valid ones that are already in order
    /// stay, everything else (nil, damaged, out of order) gets a new one
    /// between its neighbours.
    static func assignPositions(_ existing: [String?]) -> [String] {
        let known = existing.map { position -> [UInt8]? in
            guard let bytes = position.map({ Array($0.utf8) }), let last = bytes.last, last != digits[0],
                  bytes.allSatisfy({ values[$0] != nil })
            else { return nil }
            return bytes
        }
        var tails: [Int] = []
        var previous = [Int](repeating: -1, count: known.count)
        for (index, position) in known.enumerated() {
            guard let position else { continue }
            var low = 0
            var high = tails.count
            while low < high {
                let middle = (low + high) / 2
                if known[tails[middle]]!.lexicographicallyPrecedes(position) { low = middle + 1 } else { high = middle }
            }
            if low > 0 { previous[index] = tails[low - 1] }
            if low == tails.count { tails.append(index) } else { tails[low] = index }
        }
        var kept = Set<Int>()
        var at = tails.last ?? -1
        while at >= 0 {
            kept.insert(at)
            at = previous[at]
        }
        var following = [[UInt8]?](repeating: nil, count: known.count)
        var next: [UInt8]?
        for index in known.indices.reversed() {
            following[index] = next
            if kept.contains(index) { next = known[index] }
        }
        var before: [UInt8] = []
        return known.indices.map { index in
            before = kept.contains(index) ? known[index]! : between(before, following[index])
            return String(decoding: before, as: UTF8.self)
        }
    }

    private static func between(_ low: [UInt8], _ high: [UInt8]?) -> [UInt8] {
        var head: [UInt8] = []
        var a = low[...]
        var b = high.map { $0[...] }
        while true {
            if let upper = b {
                var shared = 0
                while shared < upper.count,
                      (shared < a.count ? a[a.startIndex + shared] : digits[0]) == upper[upper.startIndex + shared] {
                    shared += 1
                }
                if shared > 0 {
                    head += upper.prefix(shared)
                    a = a.dropFirst(shared)
                    b = upper.dropFirst(shared)
                    continue
                }
            }
            let from = a.first.flatMap { values[$0] } ?? 0
            let to = b?.first.flatMap { values[$0] } ?? digits.count
            if to - from > 1 { return head + [digits[(from + to + 1) / 2]] }
            if let upper = b, upper.count > 1 { return head + upper.prefix(1) }
            head.append(digits[from])
            a = a.dropFirst()
            b = nil
        }
    }
}
