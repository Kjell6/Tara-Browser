package de.kjell.zencompanion.sync.ardia

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Why a typed recovery phrase was not accepted. */
sealed class ArdiaPhraseException : Exception() {
    class WordCount(val count: Int) : ArdiaPhraseException()

    /** The first word that is not in the list, as typed, and its position (from 1). */
    class UnknownWord(val word: String, val position: Int) : ArdiaPhraseException()
    class Checksum : ArdiaPhraseException()
}

/**
 * The 24 words Ardia shows under "Connect Another Device": BIP-39, 32 bytes of
 * entropy plus one checksum byte. Port of `ArdiaPhrase` in `ArdiaKeys.swift`.
 */
object ArdiaPhrase {
    const val WORD_COUNT = 24

    private val exact: Map<String, Int> by lazy { ArdiaWordlist.words.withIndex().associate { it.value to it.index } }

    /** Every list word is told apart by its first four letters. */
    private val prefixes: Map<String, Int> by lazy {
        ArdiaWordlist.words.withIndex().filter { it.value.length >= 4 }.associate { it.value.take(4) to it.index }
    }

    fun typedWords(text: String): List<String> =
        text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }

    /**
     * The phrase's 32 bytes. Numbering, punctuation and case don't matter, and
     * the first four letters of a word are enough.
     */
    fun entropy(text: String): ByteArray {
        val typed = typedWords(text)
        if (typed.size != WORD_COUNT) throw ArdiaPhraseException.WordCount(typed.size)
        val bits = typed.flatMapIndexed { offset, word ->
            val index = exact[word] ?: prefixes[word]?.takeIf { word.length == 4 }
                ?: throw ArdiaPhraseException.UnknownWord(word, offset + 1)
            (10 downTo 0).map { index shr it and 1 }
        }
        val bytes = bits.chunked(8) { it.fold(0) { value, bit -> value shl 1 or bit }.toByte() }.toByteArray()
        val entropy = bytes.copyOf(32)
        if (MessageDigest.getInstance("SHA-256").digest(entropy)[0] != bytes[32]) throw ArdiaPhraseException.Checksum()
        return entropy
    }

    fun words(entropy: ByteArray): List<String> {
        val bytes = entropy + MessageDigest.getInstance("SHA-256").digest(entropy)[0]
        val bits = bytes.flatMap { byte -> (7 downTo 0).map { byte.toInt() shr it and 1 } }
        return bits.chunked(11) { ArdiaWordlist.words[it.fold(0) { value, bit -> value shl 1 or bit }] }
    }
}

sealed class ArdiaFileException : Exception() {
    class Format : ArdiaFileException()
    class Authentication : ArdiaFileException()
}

/**
 * The keys an Ardia sync derives from its phrase, and the sealed file format
 * (`shared/contract/ardia/SPEC.md` §2, §3).
 */
class ArdiaKeys(entropy: ByteArray) {
    private val fileKey: ByteArray
    private val nameKey: ByteArray

    /** The folder this sync's files live in. */
    val chainTag: String

    init {
        val secret = hmac(SALT, entropy)
        fun derive(info: String) = hmac(secret, info.toByteArray() + 1)
        fileKey = derive("file-key")
        nameKey = derive("name-key")
        chainTag = tag("chain")
    }

    fun scopeTag(scope: String): String = tag("scope/$scope")

    private fun tag(label: String): String = base32(hmac(nameKey, label.toByteArray()).copyOf(16))

    private fun cipher(mode: Int, nonce: ByteArray, scopeTag: String, fileId: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(fileKey, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            updateAAD(MAGIC + "$chainTag/$scopeTag/$fileId".toByteArray())
        }

    fun seal(payload: ByteArray, scopeTag: String, fileId: String): ByteArray {
        val size = 4 + payload.size
        val plain = ByteArray((size + PADDING - 1) / PADDING * PADDING)
        ByteBuffer.wrap(plain).putInt(payload.size).put(payload)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(nonce)
        out.write(cipher(Cipher.ENCRYPT_MODE, nonce, scopeTag, fileId).doFinal(plain))
        return out.toByteArray()
    }

    fun open(file: ByteArray, scopeTag: String, fileId: String): ByteArray {
        val head = MAGIC.size + NONCE_BYTES
        if (file.size < head + TAG_BYTES + 4 || !file.copyOf(MAGIC.size).contentEquals(MAGIC)) {
            throw ArdiaFileException.Format()
        }
        val nonce = file.copyOfRange(MAGIC.size, head)
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, nonce, scopeTag, fileId).doFinal(file, head, file.size - head)
        } catch (_: java.security.GeneralSecurityException) {
            throw ArdiaFileException.Authentication()
        }
        if (plain.size < 4) throw ArdiaFileException.Format()
        val length = ByteBuffer.wrap(plain).int
        if (length < 0 || length > plain.size - 4) throw ArdiaFileException.Format()
        return plain.copyOfRange(4, 4 + length)
    }

    companion object {
        private val MAGIC = "NNS1".toByteArray()
        private val SALT = "netnyahoo-sync/v1".toByteArray()
        private const val PADDING = 1024
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16
        private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"
        private val random = SecureRandom()

        private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

        /** A new random file or device id. */
        fun newId(): String = base32(ByteArray(16).also(random::nextBytes))

        /** Lowercase RFC 4648 base32 without padding. */
        fun base32(data: ByteArray): String = buildString {
            var buffer = 0
            var bits = 0
            for (byte in data) {
                buffer = buffer shl 8 or (byte.toInt() and 0xFF)
                bits += 8
                while (bits >= 5) {
                    bits -= 5
                    append(ALPHABET[buffer shr bits and 31])
                }
                buffer = buffer and ((1 shl bits) - 1)
            }
            if (bits > 0) append(ALPHABET[buffer shl (5 - bits) and 31])
        }
    }
}
