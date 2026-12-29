package de.kjell.zencompanion.uitests

import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** A web server on this device, just large enough for the tests. */
abstract class LocalServer {
    class Request(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

    class Answer(
        val body: ByteArray,
        val status: Int = 200,
        val type: String = "text/html; charset=utf-8",
        val headers: Map<String, String> = emptyMap(),
    )

    @Volatile
    private var socket = listen(0)
    val port: Int = socket.localPort

    protected abstract fun answer(request: Request): Answer

    fun stop() = socket.close()

    /** After [stop]: the same addresses answer again. */
    fun startAgain() {
        socket = listen(port)
    }

    private fun listen(port: Int): ServerSocket {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
        thread(name = "test-server", isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { client.use { serve(it, server) } } }
            }
        }
        return server
    }

    private fun serve(client: Socket, server: ServerSocket) {
        client.soTimeout = 10_000
        val input = client.getInputStream().buffered()
        val (method, path) = (input.readHeadLine() ?: return).split(' ')
        val headers = generateSequence { input.readHeadLine()?.takeIf(String::isNotEmpty) }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val length = headers["content-length"]?.toInt() ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(body, read, length - read)
            if (count < 0) return
            read += count
        }
        // The browser connects ahead of its next request, which must not get through after `stop`.
        if (server.isClosed) return
        val answer = answer(Request(method, path, headers, body))
        val head = buildString {
            append("HTTP/1.1 ${answer.status} Answer\r\nContent-Type: ${answer.type}\r\n")
            append("Content-Length: ${answer.body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n")
            answer.headers.forEach { (name, value) -> append("$name: $value\r\n") }
            append("\r\n")
        }
        client.getOutputStream().apply {
            write(head.toByteArray() + answer.body)
            flush()
        }
    }

    private fun InputStream.readHeadLine(): String? {
        val line = StringBuilder()
        while (true) {
            val next = read()
            if (next < 0) return null
            if (next == '\n'.code) return line.toString().trimEnd('\r')
            line.append(next.toChar())
        }
    }
}

/** The pages the tests open: the same as in the iOS UI tests. */
class LocalPages : LocalServer() {
    /** Two fields and links. */
    val a = "http://127.0.0.1:$port/a"

    /** Says whether it was asked as a phone or as a computer. */
    val b = "http://127.0.0.1:$port/b"
    val c = "http://127.0.0.1:$port/c"

    /** Asks a question and offers a file. */
    val d = "http://127.0.0.1:$port/d"

    /** An article with a menu of its own, for the reader. */
    val e = "http://127.0.0.1:$port/e"

    override fun answer(request: Request): Answer = when (request.path.substringBefore('?')) {
        "/a" -> page(
            "Page A",
            """<p>Top page local content</p><input placeholder="Top input">
            <p><a href="/c">Link to C</a></p><p><a href="/c" target="_blank">New tab to C</a></p>
            <div style="height:1400px"></div>""",
        )
        "/b" -> page(
            "Page B",
            """<p>Bottom page local content</p><p id="site"></p>
            <script>site.textContent=/Mobile/.test(navigator.userAgent)?'mobile site':'desktop site'</script>
            <input placeholder="Bottom input"><div style="height:1400px"></div>""",
        )
        "/c" -> page(
            // With what follows the address, to tell two of them apart.
            "Page C",
            """<p>Searched page</p><p id="from"></p>
            <script>document.getElementById('from').textContent=location.search</script>""",
        )
        "/d" -> page(
            "Page D",
            """<p><button onclick="out.textContent='answer '+confirm('Really?')">Ask</button></p>
            <p id="out">nothing yet</p><p><a href="/notes.bin">Get the file</a></p>""",
        )
        "/e" -> page(
            "Page E",
            (1..8).joinToString("", "<nav><p>Page navigation</p></nav><article>", "</article>") {
                "<p>Paragraph $it tells a story about a lighthouse, the boats that pass it at night, and the keeper " +
                    "who counts them, one after the other, until the morning comes and the lamp goes out again.</p>"
            },
        )
        "/notes.bin" -> Answer(
            "notes".toByteArray(),
            type = "application/octet-stream",
            headers = mapOf("Content-Disposition" to "attachment; filename=notes.bin"),
        )
        else -> Answer(ByteArray(0), status = 404)
    }

    private fun page(title: String, body: String) = Answer(
        """<!doctype html><html lang="en"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1"><title>$title</title>
        <style>body{margin:0;padding:18px}input,button,a{font-size:18px;padding:10px}</style></head>
        <body><h1>$title</h1>$body</body></html>""".toByteArray(),
    )

    companion object {
        /** By its path: a text only the page itself has, not the app around it. */
        val TEXTS = mapOf(
            "a" to "Top page local content",
            "b" to "Bottom page local content",
            "c" to "Searched page",
            "d" to "Get the file",
            "e" to "Page navigation",
        )
    }
}
