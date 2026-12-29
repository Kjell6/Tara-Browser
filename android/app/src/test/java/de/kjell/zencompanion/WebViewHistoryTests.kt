package de.kjell.zencompanion

import de.kjell.zencompanion.engine.WebViewHistory
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The back list of a tab an app with Android's WebView saved, read for the engine. */
class WebViewHistoryTests {
    private val pages = listOf(
        "https://one.example/" to "One",
        "https://two.example/a?b=c" to "Zwei — ü",
        "https://three.example/" to "",
    )

    @Test
    fun `a list kept newest first comes back in reading order`() {
        val state = pickle(20250213) {
            pages.indices.reversed().forEach { i ->
                int(if (i == 1) 1 else 0)
                entry(pages[i], 20250213)
            }
        }
        assertHistory(WebViewHistory.convert(file(state)), pages, index = 2)
    }

    @Test
    fun `entries with headers line up`() {
        val state = pickle(20260226) {
            pages.indices.reversed().forEach { i ->
                int(if (i == 2) 1 else 0)
                entry(pages[i], 20260226)
            }
        }
        assertHistory(WebViewHistory.convert(file(state)), pages, index = 3)
    }

    @Test
    fun `the older format counts its entries first`() {
        for (version in listOf(20130814, 20151204)) {
            val state = pickle(version) {
                int(pages.size)
                int(0)
                pages.forEach { entry(it, version) }
            }
            assertHistory(WebViewHistory.convert(file(state)), pages, index = 1)
        }
    }

    @Test
    fun `a page that cannot be loaded again is left out`() {
        val list = listOf("about:blank" to "", "https://one.example/" to "One")
        val state = pickle(20151204) {
            int(2)
            int(1)
            list.forEach { entry(it, 20151204) }
        }
        assertHistory(WebViewHistory.convert(file(state)), list.drop(1), index = 1)
    }

    @Test
    fun `anything else is not a list`() {
        val good = file(pickle(20151204) { int(1); int(0); entry(pages[0], 20151204) })
        assertNull(WebViewHistory.convert(ByteArray(0)))
        assertNull(WebViewHistory.convert("""{"history":{"entries":[]}}""".toByteArray()))
        assertNull(WebViewHistory.convert(good.copyOf(good.size - 20)))
        assertNull(WebViewHistory.convert(file(pickle(1) { })))
        assertNull(WebViewHistory.convert(file(pickle(20250213) { int(0); entry(pages[0], 20250213) })))
    }

    private fun assertHistory(json: String?, expected: List<Pair<String, String>>, index: Int) {
        val history = JSONObject(json!!).getJSONObject("history")
        val entries = history.getJSONArray("entries")
        val read = List(entries.length()) { entries.getJSONObject(it).let { e -> e.getString("url") to e.getString("title") } }
        assertEquals(expected, read)
        // The engine counts from one.
        assertEquals(index, history.getInt("index"))
    }

    /** As the app wrote it: a Bundle's byte arrays by name. */
    private fun file(state: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        DataOutputStream(out).run {
            writeInt(1)
            writeUTF("WEBVIEW_CHROMIUM_STATE")
            writeInt(state.size)
            write(state)
        }
    }.toByteArray()

    private fun pickle(version: Int, fill: Pickle.() -> Unit): ByteArray {
        val payload = Pickle().apply { int(version); fill() }.out.toByteArray()
        return Pickle().apply { int(payload.size) }.out.toByteArray() + payload
    }

    private class Pickle {
        val out = ByteArrayOutputStream()

        fun int(value: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
        fun long(value: Long) = out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array())

        fun text(value: String) {
            val bytes = value.toByteArray()
            padded(bytes, bytes.size)
        }

        private fun padded(bytes: ByteArray, count: Int) {
            int(count)
            out.write(bytes)
            repeat((4 - bytes.size % 4) % 4) { out.write(0) }
        }

        fun entry(page: Pair<String, String>, version: Int) {
            text(page.first)
            text(page.first)
            text("https://referrer.example/")
            int(2)
            padded(page.second.toByteArray(Charsets.UTF_16LE), page.second.length)
            text("page state of odd length")
            int(0)
            text(page.first)
            text("")
            if (version >= 20151204) text("")
            int(0)
            long(13_300_000_000_000_000)
            int(200)
            if (version >= 20260226) text("X: y")
        }
    }
}
