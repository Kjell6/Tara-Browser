package de.kjell.zencompanion.engine

import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tabs kept by an app version that still ran on Android's WebView: their back
 * and forward list, turned into the one the engine reads (see
 * [PageView.restoreState]). Where on the page the reader was does not come along.
 *
 * The file holds a Bundle's byte arrays by name; the one that counts is a
 * Chromium pickle (`android_webview/browser/state_serializer.cc`).
 */
internal object WebViewHistory {
    private const val STATE = "WEBVIEW_CHROMIUM_STATE"

    private const val WITH_DATA_URL = 20151204
    private const val NEWEST_FIRST = 20250213
    private const val WITH_HEADERS = 20260226
    private const val OLDEST = 20130814

    /** More than any WebView keeps; a larger number means the file is not what it seems. */
    private const val MAX_ENTRIES = 500

    /**
     * Who opened the page, in the engine's words: the browser itself. Without
     * it the page counts as opened by a stranger and misses the sign-in
     * cookies sites keep to themselves.
     */
    private const val OPENED_BY_READER = """{"3":{}}"""

    private class Entry(val url: String, val title: String)

    /** The list in [file] for the engine, or null when it is not one of the WebView's. */
    fun convert(file: ByteArray): String? = runCatching {
        val state = DataInputStream(file.inputStream()).use { data ->
            val count = data.readInt()
            require(count in 1..16)
            (0 until count).firstNotNullOf {
                val name = data.readUTF()
                val size = data.readInt()
                require(size in 0..file.size)
                val value = ByteArray(size).also(data::readFully)
                value.takeIf { name == STATE }
            }
        }
        read(state)
    }.getOrNull()

    private fun read(state: ByteArray): String? {
        val pickle = Pickle(state)
        val version = pickle.int()
        if (version < OLDEST) return null
        val entries = ArrayList<Entry>()
        var current = -1
        if (version >= NEWEST_FIRST) {
            while (pickle.hasMore && entries.size < MAX_ENTRIES) {
                if (pickle.int() != 0) current = entries.size
                entries += entry(pickle, version)
            }
            entries.reverse()
            current = entries.size - 1 - current.also { if (it < 0) return null }
        } else {
            val count = pickle.int()
            current = pickle.int()
            if (count !in 1..MAX_ENTRIES) return null
            repeat(count) { entries += entry(pickle, version) }
        }
        val shown = entries.getOrNull(current) ?: return null
        // A page the app made itself, or an empty one, cannot be loaded again.
        val kept = entries.filter { it.url.startsWith("https://") || it.url.startsWith("http://") }
        val index = kept.indexOf(shown)
        if (index < 0) return null
        return JSONObject()
            .put(
                "history",
                JSONObject()
                    .put("index", index + 1)
                    .put("fromIdx", -1)
                    .put("requestedIndex", 0)
                    .put(
                        "entries",
                        JSONArray(
                            kept.map {
                                JSONObject()
                                    .put("url", it.url)
                                    .put("title", it.title)
                                    .put("persist", true)
                                    .put("triggeringPrincipal_base64", OPENED_BY_READER)
                            },
                        ),
                    ),
            )
            .toString()
    }

    private fun entry(pickle: Pickle, version: Int): Entry {
        val url = pickle.text()
        pickle.text() // the address shown for it
        pickle.text() // referrer
        pickle.int() // and its policy
        val title = pickle.wideText()
        pickle.skip() // scroll position and forms, in Chromium's own terms
        pickle.int() // was a form sent
        pickle.text() // the address first asked for
        pickle.text() // base of a data: page
        if (version >= WITH_DATA_URL) pickle.skip()
        pickle.int() // desktop site
        pickle.long() // when
        pickle.int() // HTTP status
        if (version >= WITH_HEADERS) pickle.skip()
        return Entry(url, title)
    }

    /** Chromium's `base::Pickle`: a length, then fields that each start on a multiple of four. */
    private class Pickle(bytes: ByteArray) {
        private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            limit(minOf(limit(), Int.SIZE_BYTES + getInt()))
        }

        val hasMore: Boolean get() = data.remaining() >= Int.SIZE_BYTES

        fun int(): Int = data.getInt()

        fun long(): Long = data.getLong()

        fun text(): String = String(bytes(data.getInt()), Charsets.UTF_8)

        fun wideText(): String = String(bytes(data.getInt() * Char.SIZE_BYTES), Charsets.UTF_16LE)

        fun skip() {
            bytes(data.getInt())
        }

        private fun bytes(size: Int): ByteArray {
            require(size in 0..data.remaining())
            val value = ByteArray(size).also(data::get)
            data.position(minOf(data.limit(), data.position() + (4 - size % 4) % 4))
            return value
        }
    }
}
