import CryptoKit
import Foundation
import Security
import ZIPFoundation

/// AMO identifies a listing by slug. Only the signed GUID identifies the author’s
/// extension across updates. Refuse a reused slug or an unexpected signer.
enum MozillaPackage {
    struct Listing: Decodable {
        let slug: String
        let guid: String
        let type: String
        let currentVersion: Version
        struct Version: Decodable {
            let version: String
            let file: File
        }
        struct File: Decodable {
            let url: URL
            let hash: String
            let size: Int
        }
    }

    static let home = URL(string: "https://addons.mozilla.org/firefox/extensions/")!
    static func slug(_ id: String) -> String? {
        guard id.hasPrefix("amo-") else { return nil }
        let name = String(id.dropFirst(4))
        guard name.wholeMatch(of: /[a-z0-9][a-z0-9_-]{0,57}[a-z0-9_]/) != nil else { return nil }
        return name
    }

    static func listing(_ id: String, session: URLSession) async throws -> Listing {
        guard let name = slug(id),
              let url = URL(string: "https://addons.mozilla.org/api/v5/addons/addon/\(name)/") else {
            throw ExtensionInstallError.unsupported
        }
        let (data, response) = try await session.data(from: url)
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              response.url?.host == "addons.mozilla.org", response.url?.scheme == "https",
              data.count <= 4_000_000 else { throw ExtensionInstallError.download }
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        let listing = try decoder.decode(Listing.self, from: data)
        let file = listing.currentVersion.file
        guard listing.type == "extension", listing.slug == name, !listing.guid.isEmpty,
              listing.currentVersion.version.wholeMatch(of: /[0-9]{1,12}(\.[0-9]{1,12}){0,7}/) != nil,
              file.url.scheme == "https", file.url.host == "addons.mozilla.org",
              file.url.path.hasPrefix("/firefox/downloads/file/"),
              (1...100_000_000).contains(file.size) else { throw ExtensionInstallError.unsupported }
        return listing
    }

    /// Verify the detached COSE signature and all file digests. Give WebKit a
    /// fresh ZIP containing only verified payloads, avoiding different ZIP
    /// readers interpreting the downloaded archive differently.
    static func verify(_ source: URL, listing: Listing, to destination: URL) throws {
        let file = listing.currentVersion.file
        guard try source.resourceValues(forKeys: [.fileSizeKey]).fileSize == file.size else { throw ExtensionInstallError.damaged }
        let hash = SHA256.hash(data: try Data(contentsOf: source, options: .mappedIfSafe))
        guard file.hash == "sha256:" + hash.map({ String(format: "%02x", $0) }).joined() else {
            throw ExtensionInstallError.damaged
        }
        try rebuild(Archive(url: source, accessMode: .read), to: destination, signedBy: listing.guid)
    }

    /// The picker grants temporary access. Read a bounded snapshot and never
    /// pass the user's original URL to the installer's move/delete paths.
    static func importFile(_ file: URL, to destination: URL) throws -> Data {
        let scoped = file.startAccessingSecurityScopedResource()
        defer { if scoped { file.stopAccessingSecurityScopedResource() } }
        let format = file.pathExtension.lowercased()
        guard ["zip", "xpi", "crx"].contains(format), file.isFileURL,
              try file.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true else {
            throw ExtensionInstallError.invalidFile
        }
        let handle = try FileHandle(forReadingFrom: file)
        defer { try? handle.close() }
        let size = try handle.seekToEnd()
        guard size > 0, size <= 200_000_000 else { throw ExtensionInstallError.invalidFile }
        try handle.seek(toOffset: 0)
        guard let data = try handle.read(upToCount: Int(size) + 1), data.count == size else {
            throw ExtensionInstallError.invalidFile
        }
        let zip = format == "crx" ? try ExtensionPackage.archive(in: data, for: nil) : data
        try rebuild(Archive(data: zip, accessMode: .read), to: destination, signedBy: nil)
        return Data(SHA256.hash(data: zip))
    }

    /// Only AMO downloads carry a trusted listing. Local packages share the
    /// path, size and integrity checks but never acquire a store identity.
    private static func rebuild(_ input: Archive, to destination: URL, signedBy guid: String?) throws {
        var remaining = 200_000_000
        func read(_ entry: Entry, limit: Int) throws -> Data {
            var bytes = Data()
            guard entry.type == .file, entry.uncompressedSize <= limit else { throw ExtensionInstallError.damaged }
            let checksum = try input.extract(entry) { chunk in
                guard chunk.count <= remaining, bytes.count + chunk.count <= limit else { throw ExtensionInstallError.damaged }
                remaining -= chunk.count
                bytes.append(chunk)
            }
            guard checksum == entry.checksum, bytes.count == entry.uncompressedSize else { throw ExtensionInstallError.damaged }
            return bytes
        }
        var hashes = [String: Data]()
        if let guid {
            guard let manifest = input["META-INF/cose.manifest"], let signature = input["META-INF/cose.sig"] else {
                throw ExtensionInstallError.damaged
            }
            let data = try read(manifest, limit: 4_000_000)
            try verifySignature(try read(signature, limit: 64_000), manifest: data, guid: guid)
            hashes = try digests(data)
        }
        let output = try Archive(url: destination, accessMode: .create)
        var seen = Set<String>()
        var hasManifest = false
        for entry in input {
            try Task.checkCancellation()
            let path = entry.path
            guard seen.count < 20_000, seen.insert(path.lowercased()).inserted else { throw ExtensionInstallError.damaged }
            if guid == nil, entry.type == .directory { continue }
            if ["META-INF/cose.manifest", "META-INF/cose.sig", "META-INF/manifest.mf",
                "META-INF/mozilla.sf", "META-INF/mozilla.rsa"].contains(path) { continue }
            guard !path.contains("\\"), !path.contains("\0"),
                  path.split(separator: "/", omittingEmptySubsequences: false).allSatisfy({ !$0.isEmpty && $0 != "." && $0 != ".." }) else { throw ExtensionInstallError.damaged }
            let bytes = try read(entry, limit: 50_000_000)
            if guid != nil, Data(SHA256.hash(data: bytes)) != hashes.removeValue(forKey: path) {
                throw ExtensionInstallError.damaged
            }
            if path == "manifest.json" { hasManifest = true }
            if guid == nil, path == "manifest.json" {
                guard let manifest = try JSONSerialization.jsonObject(with: bytes) as? [String: Any],
                      let version = manifest["manifest_version"] as? Int, [2, 3].contains(version),
                      let name = manifest["name"] as? String, !name.isEmpty,
                      let release = manifest["version"] as? String, !release.isEmpty else {
                    throw ExtensionInstallError.invalidFile
                }
            }
            try output.addEntry(with: path, type: .file, uncompressedSize: Int64(bytes.count), compressionMethod: .deflate) {
                offset, count in bytes.subdata(in: Int(offset)..<(Int(offset) + count))
            }
        }
        guard hashes.isEmpty, hasManifest else { throw ExtensionInstallError.damaged }
    }

    static func digests(_ data: Data) throws -> [String: Data] {
        guard let text = String(data: data, encoding: .utf8) else { throw ExtensionInstallError.damaged }
        let sections = text.replacingOccurrences(of: "\n ", with: "").components(separatedBy: "\n\n")
        guard sections.first == "Manifest-Version: 1.0" else { throw ExtensionInstallError.damaged }
        var result = [String: Data]()
        for section in sections.dropFirst() where !section.isEmpty {
            let lines = section.components(separatedBy: "\n")
            guard let first = lines.first, first.hasPrefix("Name: "),
                  let line = lines.first(where: { $0.hasPrefix("SHA256-Digest: ") }),
                  let digest = Data(base64Encoded: String(line.dropFirst("SHA256-Digest: ".count))), digest.count == 32,
                  result.updateValue(digest, forKey: String(first.dropFirst(6))) == nil else { throw ExtensionInstallError.damaged }
        }
        return result
    }

    /// The single ES256 COSE_Sign profile emitted by Mozilla Autograph.
    /// Unknown algorithms, extra signatures and non-canonical headers fail closed.
    private struct Reader {
        var bytes: Data
        mutating func take(_ prefix: [UInt8]) throws {
            guard bytes.starts(with: prefix) else { throw ExtensionInstallError.damaged }
            bytes.removeFirst(prefix.count)
        }
        mutating func blob() throws -> Data {
            try take([0x59])
            guard bytes.count >= 2 else { throw ExtensionInstallError.damaged }
            let length = Int(bytes.removeFirst()) * 256 + Int(bytes.removeFirst())
            guard bytes.count >= length else { throw ExtensionInstallError.damaged }
            defer { bytes.removeFirst(length) }
            return Data(bytes.prefix(length))
        }
        mutating func certificate(_ prefix: [UInt8]) throws -> SecCertificate {
            try take(prefix)
            guard let cert = SecCertificateCreateWithData(nil, try blob() as CFData), bytes.isEmpty else {
                throw ExtensionInstallError.damaged
            }
            return cert
        }
    }

    static func verifySignature(_ signature: Data, manifest: Data, guid: String) throws {
        var input = Reader(bytes: signature)
        try input.take([0xd8, 0x62, 0x84])
        let body = try input.blob()
        try input.take([0xa0, 0xf6, 0x81, 0x83])
        let signer = try input.blob()
        try input.take([0xa0, 0x58, 0x40])
        var chain = Reader(bytes: body)
        let intermediate = try chain.certificate([0xa1, 0x04, 0x81])
        var headers = Reader(bytes: signer)
        let leaf = try headers.certificate([0xa2, 0x01, 0x26, 0x04])
        // Mozilla's production root from security/manager/ssl/addons-public.pem
        // in mozilla-firefox/firefox. Never trust a root supplied by a package.
        var trust: SecTrust?
        guard input.bytes.count == 64, SecCertificateCopySubjectSummary(leaf) as String? == guid,
              let url = Bundle.main.url(forResource: "addons-public", withExtension: "cer"),
              let root = SecCertificateCreateWithData(nil, try Data(contentsOf: url) as CFData),
              SecTrustCreateWithCertificates([leaf, intermediate] as CFArray, SecPolicyCreateBasicX509(), &trust) == errSecSuccess,
              let trust, SecTrustSetAnchorCertificates(trust, [root] as CFArray) == errSecSuccess,
              SecTrustSetAnchorCertificatesOnly(trust, true) == errSecSuccess,
              SecTrustSetNetworkFetchAllowed(trust, false) == errSecSuccess, SecTrustEvaluateWithError(trust, nil),
              let key = SecCertificateCopyKey(leaf), let raw = SecKeyCopyExternalRepresentation(key, nil) else {
            throw ExtensionInstallError.damaged
        }
        var message = Data([0x85, 0x69]) + Data("Signature".utf8)
        func appendBlob(_ bytes: Data) {
            if bytes.count <= 65535 {
                message.append(0x59)
                withUnsafeBytes(of: UInt16(bytes.count).bigEndian) { message.append(contentsOf: $0) }
            } else {
                message.append(0x5a)
                withUnsafeBytes(of: UInt32(bytes.count).bigEndian) { message.append(contentsOf: $0) }
            }
            message.append(bytes)
        }
        appendBlob(body)
        appendBlob(signer)
        // Autograph passes nil external AAD to go-cose, encoded as CBOR null.
        message.append(0xf6)
        appendBlob(manifest)
        let publicKey = try P256.Signing.PublicKey(x963Representation: raw as Data)
        let signed = try P256.Signing.ECDSASignature(rawRepresentation: Data(input.bytes))
        guard publicKey.isValidSignature(signed, for: message) else { throw ExtensionInstallError.damaged }
    }
}
