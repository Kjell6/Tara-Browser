import CryptoKit
import Foundation

/// Why a typed recovery phrase was not accepted.
enum ArdiaPhraseError: Error, Equatable {
    case wordCount(Int)
    /// The first word that is not in the list, as typed, and its position (from 1).
    case unknownWord(String, position: Int)
    case checksum
}

/// The 24 words Ardia shows under "Connect Another Device": BIP-39, 32 bytes
/// of entropy plus one checksum byte.
enum ArdiaPhrase {
    static let wordCount = 24

    /// The phrase's 32 bytes. Numbering, punctuation and case don't matter,
    /// and the first four letters of a word are enough.
    static func entropy(from text: String) throws -> Data {
        let typed = typedWords(text)
        guard typed.count == wordCount else { throw ArdiaPhraseError.wordCount(typed.count) }
        var bits: [Bool] = []
        bits.reserveCapacity(wordCount * 11)
        for (offset, word) in typed.enumerated() {
            guard let index = index(of: word) else {
                throw ArdiaPhraseError.unknownWord(word, position: offset + 1)
            }
            for bit in (0..<11).reversed() { bits.append(index >> bit & 1 == 1) }
        }
        let bytes = stride(from: 0, to: bits.count, by: 8).map { start in
            bits[start..<start + 8].reduce(UInt8(0)) { $0 << 1 | ($1 ? 1 : 0) }
        }
        let entropy = Data(bytes[..<32])
        guard Data(SHA256.hash(data: entropy)).first == bytes[32] else { throw ArdiaPhraseError.checksum }
        return entropy
    }

    static func typedWords(_ text: String) -> [String] {
        text.lowercased().split { !("a"..."z").contains($0) }.map(String.init)
    }

    static func words(for entropy: Data) -> [String] {
        let bytes = Array(entropy) + [Data(SHA256.hash(data: entropy)).first ?? 0]
        let bits = bytes.flatMap { byte in (0..<8).reversed().map { Int(byte >> $0 & 1) } }
        return stride(from: 0, to: bits.count, by: 11).map { start in
            ArdiaWordlist.words[bits[start..<start + 11].reduce(0) { $0 << 1 | $1 }]
        }
    }

    private static let exact = Dictionary(uniqueKeysWithValues: ArdiaWordlist.words.enumerated().map { ($1, $0) })
    /// Every list word is told apart by its first four letters.
    private static let prefixes = Dictionary(
        ArdiaWordlist.words.enumerated().filter { $1.count >= 4 }.map { (String($1.prefix(4)), $0) },
        uniquingKeysWith: { first, _ in first }
    )

    private static func index(of word: String) -> Int? {
        if let index = exact[word] { return index }
        guard word.count == 4 else { return nil }
        return prefixes[word]
    }
}

enum ArdiaFileError: Error, Equatable {
    case format
    case authentication
}

/// The keys an Ardia sync derives from its phrase, and the sealed file format
/// (`shared/contract/ardia/SPEC.md` §2, §3).
struct ArdiaKeys {
    static let magic = Data("NNS1".utf8)
    private static let salt = Data("netnyahoo-sync/v1".utf8)
    private static let padding = 1024
    private static let nonceBytes = 12
    private static let tagBytes = 16

    private let fileKey: SymmetricKey
    private let nameKey: SymmetricKey
    /// The folder this sync's files live in.
    let chainTag: String

    init(entropy: Data) {
        func derive(_ info: String) -> SymmetricKey {
            HKDF<SHA256>.deriveKey(
                inputKeyMaterial: SymmetricKey(data: entropy),
                salt: Self.salt,
                info: Data(info.utf8),
                outputByteCount: 32
            )
        }
        fileKey = derive("file-key")
        nameKey = derive("name-key")
        chainTag = Self.tag("chain", key: nameKey)
    }

    func scopeTag(_ scope: String) -> String {
        Self.tag("scope/\(scope)", key: nameKey)
    }

    private static func tag(_ label: String, key: SymmetricKey) -> String {
        base32(Data(HMAC<SHA256>.authenticationCode(for: Data(label.utf8), using: key)).prefix(16))
    }

    private func associatedData(scopeTag: String, fileID: String) -> Data {
        Self.magic + Data("\(chainTag)/\(scopeTag)/\(fileID)".utf8)
    }

    func seal(_ payload: Data, scopeTag: String, fileID: String) throws -> Data {
        var plain = Data()
        withUnsafeBytes(of: UInt32(payload.count).bigEndian) { plain.append(contentsOf: $0) }
        plain.append(payload)
        let rest = plain.count % Self.padding
        if rest > 0 { plain.append(Data(count: Self.padding - rest)) }
        let box = try AES.GCM.seal(
            plain,
            using: fileKey,
            authenticating: associatedData(scopeTag: scopeTag, fileID: fileID)
        )
        guard let combined = box.combined else { throw ArdiaFileError.format }
        return Self.magic + combined
    }

    func open(_ file: Data, scopeTag: String, fileID: String) throws -> Data {
        guard file.count >= Self.magic.count + Self.nonceBytes + Self.tagBytes + 4,
              file.prefix(Self.magic.count) == Self.magic
        else { throw ArdiaFileError.format }
        guard let box = try? AES.GCM.SealedBox(combined: file.dropFirst(Self.magic.count)),
              let plain = try? AES.GCM.open(
                  box,
                  using: fileKey,
                  authenticating: associatedData(scopeTag: scopeTag, fileID: fileID)
              )
        else { throw ArdiaFileError.authentication }
        let bytes = Data(plain)
        guard bytes.count >= 4 else { throw ArdiaFileError.format }
        let length = bytes.prefix(4).reduce(0) { $0 << 8 | Int($1) }
        guard length <= bytes.count - 4 else { throw ArdiaFileError.format }
        return bytes.subdata(in: 4..<4 + length)
    }

    /// A new random file or device id.
    static func newID() -> String {
        base32(Data((0..<16).map { _ in UInt8.random(in: .min ... .max) }))
    }

    /// Lowercase RFC 4648 base32 without padding.
    static func base32(_ data: Data) -> String {
        let alphabet = Array("abcdefghijklmnopqrstuvwxyz234567")
        var out = ""
        var buffer = 0
        var bits = 0
        for byte in data {
            buffer = buffer << 8 | Int(byte)
            bits += 8
            while bits >= 5 {
                bits -= 5
                out.append(alphabet[buffer >> bits & 31])
            }
            buffer &= (1 << bits) - 1
        }
        if bits > 0 { out.append(alphabet[buffer << (5 - bits) & 31]) }
        return out
    }
}
