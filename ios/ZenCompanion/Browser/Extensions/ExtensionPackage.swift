import CryptoKit
import Foundation
import Security

/// Extension store addresses: which extension a page is about, where
/// its package is and which version is current.
enum ExtensionStore {
    static let home = URL(string: "https://chromewebstore.google.com/category/extensions")!

    static func isStore(_ page: URL) -> Bool {
        page.host?.lowercased() == "chromewebstore.google.com"
    }

    /// The extension a store page shows, or nil on any other page.
    static func extensionID(on page: URL?) -> String? {
        guard let page, page.scheme?.lowercased() == "https", let host = page.host?.lowercased() else { return nil }
        guard page.user == nil, page.password == nil, page.port == nil || page.port == 443 else { return nil }
        let path = page.path(percentEncoded: true)
        guard !path.contains("//"), !path.lowercased().contains("%2f") else { return nil }
        let parts = page.pathComponents.filter { $0 != "/" }
        if host == "addons.mozilla.org" {
            let tail = parts.suffix(3)
            guard (parts.count == 3 || parts.count == 4 && parts[0].wholeMatch(of: /[a-zA-Z-]{2,16}/) != nil),
                  tail.starts(with: ["firefox", "addon"]), let name = tail.last,
                  MozillaPackage.slug("amo-" + name) != nil else { return nil }
            return "amo-" + name
        }
        let isDetail = switch host {
        case "chromewebstore.google.com": parts.first == "detail"
        case "chrome.google.com": parts.starts(with: ["webstore", "detail"])
        default: false
        }
        guard isDetail else { return nil }
        var detail = parts.dropFirst(host == "chrome.google.com" ? 2 : 1)
        if detail.last == "reviews" { detail = detail.dropLast() }
        guard (1...2).contains(detail.count), let id = detail.last, isExtensionID(id) else { return nil }
        return id
    }

    /// 32 letters from a to p: the store's own way to write 16 bytes.
    static func isExtensionID(_ text: String) -> Bool {
        text.utf8.count == 32 && text.utf8.allSatisfy { (UInt8(ascii: "a")...UInt8(ascii: "p")).contains($0) }
    }

    static func isLocal(_ id: String) -> Bool {
        id.hasPrefix("local-") && UUID(uuidString: String(id.dropFirst(6))) != nil
    }

    static func name(for id: String) -> String {
        if isLocal(id) { return "Local file" }
        return MozillaPackage.slug(id) == nil ? "Chrome Web Store" : "Firefox Add-ons"
    }

    static func page(of id: String) -> URL {
        if let name = MozillaPackage.slug(id) {
            return URL(string: "https://addons.mozilla.org/firefox/addon/\(name)/")!
        }
        return URL(string: "https://chromewebstore.google.com/detail/\(id)")!
    }

    static func packageURL(of id: String) -> URL {
        serviceURL(of: id, response: "redirect")
    }

    static func updateCheckURL(of id: String) -> URL {
        serviceURL(of: id, response: "updatecheck")
    }

    /// The version the store answers an update check with.
    static func currentVersion(in answer: String) -> String? {
        guard let entry = answer.firstMatch(of: /<updatecheck\b[^>]*>/)?.output,
              let version = entry.firstMatch(of: /\bversion="([0-9.]+)"/)?.output.1 else { return nil }
        return String(version)
    }

    /// Chrome versions are up to four numbers, compared one by one.
    static func isNewer(_ version: String, than installed: String) -> Bool {
        let new = version.split(separator: ".").map { Int($0) ?? 0 }
        let old = installed.split(separator: ".").map { Int($0) ?? 0 }
        for index in 0..<max(new.count, old.count) {
            let left = index < new.count ? new[index] : 0
            let right = index < old.count ? old[index] : 0
            if left != right { return left > right }
        }
        return false
    }

    /// The store only answers a browser version it knows, with a package that
    /// runs on it.
    private static func serviceURL(of id: String, response: String) -> URL {
        URL(string: "https://clients2.google.com/service/update2/crx?response=\(response)"
            + "&prodversion=143.0.0.0&acceptformat=crx3&x=id%3D\(id)%26uc")!
    }
}

enum ExtensionPackageError: Error {
    case notAPackage
    /// The package is not signed by the extension it was asked for.
    case untrusted
}

/// A `.crx` file: the store's signatures in front of an ordinary ZIP archive.
enum ExtensionPackage {
    /// The archive inside [package], byte for byte as its developer signed it.
    /// An extension's id is the hash of the key that signs it, so a package
    /// that passes is the one the store page showed.
    static func archive(in package: Data, for id: String?) throws -> Data {
        let package = Data(package)
        guard package.count > 12, package.prefix(4) == Data("Cr24".utf8), littleEndian(package, at: 4) == 3 else {
            throw ExtensionPackageError.notAPackage
        }
        let headerEnd = 12 + littleEndian(package, at: 8)
        guard headerEnd < package.count else { throw ExtensionPackageError.notAPackage }
        let header = try fields(of: package.subdata(in: 12..<headerEnd))
        let archive = package.subdata(in: headerEnd..<package.count)
        guard archive.prefix(4) == Data([0x50, 0x4B, 0x03, 0x04]) else { throw ExtensionPackageError.notAPackage }

        guard let signedHeader = header.first(where: { $0.number == 10000 })?.bytes else {
            throw ExtensionPackageError.untrusted
        }
        let signedID = try fields(of: signedHeader).first { $0.number == 1 }?.bytes
        var size = UInt32(signedHeader.count).littleEndian
        var message = Data("CRX3 SignedData\0".utf8)
        message.append(Data(bytes: &size, count: 4))
        message.append(signedHeader)
        message.append(archive)

        for proof in header where proof.number == 2 {
            let parts = try fields(of: proof.bytes)
            guard let key = parts.first(where: { $0.number == 1 })?.bytes,
                  let signature = parts.first(where: { $0.number == 2 })?.bytes,
                  Data(SHA256.hash(data: key).prefix(16)) == signedID,
                  id == nil || extensionID(ofKey: key) == id else { continue }
            guard isSigned(message, signature: signature, key: key) else { break }
            return archive
        }
        throw ExtensionPackageError.untrusted
    }

    static func extensionID(ofKey key: Data) -> String {
        let letters = SHA256.hash(data: key).prefix(16).flatMap { [$0 >> 4, $0 & 0x0F] }
        return String(decoding: letters.map { UInt8(ascii: "a") + $0 }, as: UTF8.self)
    }

    private static func isSigned(_ message: Data, signature: Data, key: Data) -> Bool {
        let attributes: [CFString: Any] = [
            kSecAttrKeyType: kSecAttrKeyTypeRSA,
            kSecAttrKeyClass: kSecAttrKeyClassPublic,
        ]
        guard let rsa = rsaKey(in: key),
              let publicKey = SecKeyCreateWithData(rsa as CFData, attributes as CFDictionary, nil) else { return false }
        return SecKeyVerifySignature(
            publicKey, .rsaSignatureMessagePKCS1v15SHA256, message as CFData, signature as CFData, nil
        )
    }

    /// The bare RSA key inside its SubjectPublicKeyInfo wrapping, which is
    /// the form the Security framework takes.
    private static func rsaKey(in info: Data) -> Data? {
        var outer = DERReader(info)
        guard var body = outer.read(tag: 0x30).map(DERReader.init),
              body.read(tag: 0x30) != nil,
              let bits = body.read(tag: 0x03), bits.first == 0 else { return nil }
        return Data(bits.dropFirst())
    }

    private struct DERReader {
        private let data: Data
        private var position = 0

        init(_ data: Data) { self.data = Data(data) }

        mutating func read(tag: UInt8) -> Data? {
            guard position + 1 < data.count, data[position] == tag else { return nil }
            var length = Int(data[position + 1])
            position += 2
            if length & 0x80 != 0 {
                let count = length & 0x7F
                guard count <= 4, position + count <= data.count else { return nil }
                length = data[position..<position + count].reduce(0) { $0 << 8 | Int($1) }
                position += count
            }
            guard length <= data.count - position else { return nil }
            defer { position += length }
            return data.subdata(in: position..<position + length)
        }
    }

    // MARK: - Protocol buffers

    private struct Field {
        let number: Int
        let bytes: Data
    }

    /// The header's length-delimited fields; it has no other kind that matters.
    private static func fields(of message: Data) throws -> [Field] {
        let message = Data(message)
        var position = 0
        func varint() throws -> Int {
            var value: UInt64 = 0
            var shift: UInt64 = 0
            while position < message.count, shift < 63 {
                let byte = message[position]
                position += 1
                value |= UInt64(byte & 0x7F) << shift
                if byte & 0x80 == 0 { return Int(truncatingIfNeeded: value) }
                shift += 7
            }
            throw ExtensionPackageError.notAPackage
        }
        func skip(_ count: Int) throws {
            guard count >= 0, count <= message.count - position else { throw ExtensionPackageError.notAPackage }
            position += count
        }
        var result: [Field] = []
        while position < message.count {
            let key = try varint()
            switch key & 7 {
            case 0: _ = try varint()
            case 1: try skip(8)
            case 5: try skip(4)
            case 2:
                let length = try varint()
                let start = position
                try skip(length)
                result.append(Field(number: key >> 3, bytes: message.subdata(in: start..<position)))
            default: throw ExtensionPackageError.notAPackage
            }
        }
        return result
    }

    private static func littleEndian(_ data: Data, at offset: Int) -> Int {
        (0..<4).reduce(0) { $0 | Int(data[offset + $1]) << (8 * $1) }
    }
}
