package de.kjell.zencompanion.uitests

import java.net.URI
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Mozilla's side of the sync, small enough to run inside a UI test: the
 * account calls, the token server and the encrypted storage with its
 * timestamps and refused writes. The app reaches it through `UITestSupport`,
 * which keeps the address it meant to call in a header. A test plays the
 * computer by changing records here.
 *
 * It encrypts with its own code, after `shared/contract/SPEC.md`, and does not
 * notice when Mozilla changes something.
 */
class SyncServer : LocalServer() {
    enum class Trouble {
        NONE,

        /** Mozilla's servers answer, but only with errors. */
        DOWN,

        /** The account's session was ended elsewhere, by a new password for example. */
        SESSION_ENDED,
    }

    private class Keys(val encryption: ByteArray, val hmac: ByteArray)

    private val keys = Keys(ByteArray(32) { 0x33 }, ByteArray(32) { 0x44 })
    private val payloads = mutableMapOf<String, MutableMap<String, String>>()
    private val modified = mutableMapOf<String, Int>()
    private val calls = mutableListOf<String>()
    private var clock = 1_000
    private var trouble = Trouble.NONE
    private var beforeWrite: (() -> Unit)? = null

    init {
        // Matches `UITestSupport.testAccount`.
        val account = ByteArray(32) { 0x22 }
        val bundle = JSONArray(listOf(keys.encryption, keys.hmac).map(::base64))
        store(
            "crypto", "keys",
            encrypt(JSONObject(mapOf("default" to bundle, "collections" to JSONObject())), accountKeys(account)),
        )
        // Plain JSON, the one record Mozilla does not encrypt.
        store("meta", "global", """{"storageVersion":5,"engines":{"spaces":{"version":3},"bookmarks":{"version":2}}}""")
    }

    // What a test does and asks

    @Synchronized
    fun set(trouble: Trouble) {
        this.trouble = trouble
    }

    /** Runs once, after the app read and right before its next write arrives: the computer was faster. */
    @Synchronized
    fun beforeNextWrite(change: SyncServer.() -> Unit) {
        beforeWrite = { change() }
    }

    @Synchronized
    fun put(collection: String, id: String, vararg record: Pair<String, Any?>) {
        store(collection, id, encrypt(json(*record).put("id", id), keys))
    }

    fun putSpace(id: String, name: String, children: List<String>) = put(
        "spaces", id,
        "kind" to "space",
        // A field of a newer Zen: whoever writes the space must keep it.
        "fromTheFuture" to "kept",
        "data" to json("uuid" to id, "name" to name, "icon" to "🧭", "children" to JSONArray(children)),
    )

    fun putTab(
        id: String, title: String, url: String, space: String?, folder: String? = null, essential: Boolean = false,
    ) = put(
        "spaces", id,
        "kind" to "tab",
        "data" to json(
            "tabId" to id, "url" to url, "title" to title, "essential" to essential,
            "workspaceUuid" to space, "folderId" to folder,
        ),
    )

    @Synchronized
    fun record(collection: String, id: String): JSONObject? = payloads[collection]?.get(id)?.let(::decrypt)

    @Synchronized
    fun records(collection: String): List<JSONObject> = payloads[collection].orEmpty().values.map(::decrypt)

    /** "POST /v1/session/destroy" and the like, in the order they came. */
    val received: List<String> @Synchronized get() = calls.toList()

    private fun store(collection: String, id: String, payload: String) {
        clock += 1
        payloads.getOrPut(collection, ::mutableMapOf)[id] = payload
        modified["$collection/$id"] = clock
        modified[collection] = clock
    }

    // Answers

    @Synchronized
    override fun answer(request: Request): Answer {
        val url = URI(request.headers.getValue("x-meant-for"))
        val path = url.path
        calls += "${request.method} $path"
        if (trouble == Trouble.DOWN) return reply(json("error" to "down"), status = 503)
        return when (url.host) {
            "token.services.mozilla.com" -> reply(
                json(
                    "uid" to 1, "api_endpoint" to "https://sync.test/1.5/1", "id" to "hawk", "key" to "key",
                    "duration" to 3600,
                ),
            )
            // An ended session takes its storage keys with it.
            "sync.test" -> if (trouble == Trouble.SESSION_ENDED) reply(json(), status = 401) else storage(request, path)
            else -> when {
                trouble == Trouble.SESSION_ENDED ->
                    reply(json("errno" to 110, "message" to "Invalid authentication token"), status = 401)
                path.endsWith("/token") -> reply(json("access_token" to "access"))
                path.endsWith("/account/scoped-key-data") ->
                    reply(json("https://identity.mozilla.com/apps/oldsync" to json("keyRotationTimestamp" to 0)))
                path.endsWith("/account/devices") -> reply(JSONArray())
                path.endsWith("/account/device") -> reply(json("id" to "this-phone"))
                else -> reply(json())
            }
        }
    }

    private fun storage(request: Request, path: String): Answer {
        if (path.endsWith("/info/collections")) {
            return reply(JSONObject(modified.filterKeys { '/' !in it }.mapValues { it.value.toDouble() }))
        }
        val parts = path.substringAfter("/storage/", "").split('/').filter(String::isNotEmpty)
        val collection = parts.firstOrNull() ?: return reply(json(), status = 404)
        val id = parts.getOrNull(1)
        if (request.method != "GET") {
            beforeWrite?.also { beforeWrite = null }?.invoke()
        }
        val current = modified[parts.joinToString("/")] ?: 0
        val condition = request.headers["x-if-unmodified-since"]?.toDouble()
        if (condition != null && condition < current) return reply(json(), status = 412, at = current)
        fun sent() = JSONTokener(String(request.body)).nextValue()
        return when {
            request.method == "GET" && id != null -> payloads[collection]?.get(id)
                ?.let { reply(json("id" to id, "payload" to it), at = current) }
                ?: reply(json(), status = 404)
            request.method == "GET" -> reply(
                JSONArray(payloads[collection].orEmpty().toSortedMap().map { json("id" to it.key, "payload" to it.value) }),
                at = current,
            )
            request.method == "PUT" && id != null -> {
                store(collection, id, (sent() as JSONObject).getString("payload"))
                reply(clock, at = clock)
            }
            request.method == "POST" && id == null -> {
                val records = (sent() as JSONArray).let { list -> List(list.length(), list::getJSONObject) }
                records.forEach { store(collection, it.getString("id"), it.getString("payload")) }
                reply(json("success" to JSONArray(records.map { it.getString("id") }), "failed" to json()), at = clock)
            }
            else -> reply(json(), status = 405)
        }
    }

    private fun reply(json: Any, status: Int = 200, at: Int? = null) = Answer(
        json.toString().toByteArray(),
        status = status,
        type = "application/json",
        headers = if (at == null) emptyMap() else mapOf("X-Last-Modified" to "$at.00"),
    )

    // Encryption

    private fun accountKeys(kB: ByteArray): Keys {
        // HKDF-SHA256 without a salt, two blocks.
        val seed = hmac(ByteArray(32), kB)
        val info = "identity.mozilla.com/picl/v1/oldsync".toByteArray()
        val first = hmac(seed, info + 1)
        return Keys(first, hmac(seed, first + info + 2))
    }

    private fun encrypt(record: JSONObject, keys: Keys): String {
        val iv = Random.nextBytes(16)
        val text = base64(cipher(Cipher.ENCRYPT_MODE, keys, iv).doFinal(record.toString().toByteArray()))
        val seal = hmac(keys.hmac, text.toByteArray()).joinToString("") { "%02x".format(it) }
        return json("ciphertext" to text, "IV" to base64(iv), "hmac" to seal).toString()
    }

    private fun decrypt(payload: String): JSONObject {
        val sealed = JSONObject(payload)
        val iv = Base64.getDecoder().decode(sealed.getString("IV"))
        val text = Base64.getDecoder().decode(sealed.getString("ciphertext"))
        return JSONObject(String(cipher(Cipher.DECRYPT_MODE, keys, iv).doFinal(text)))
    }

    private fun cipher(mode: Int, keys: Keys, iv: ByteArray) = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(mode, SecretKeySpec(keys.encryption, "AES"), IvParameterSpec(iv))
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(data)
    }

    private fun base64(data: ByteArray) = Base64.getEncoder().encodeToString(data)

    companion object {
        /** Leaves out what is null. */
        fun json(vararg values: Pair<String, Any?>) = JSONObject().apply {
            values.forEach { (key, value) -> if (value != null) put(key, value) }
        }
    }
}
