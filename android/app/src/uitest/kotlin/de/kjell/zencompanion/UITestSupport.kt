package de.kjell.zencompanion

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.sync.SyncHttpRequest
import de.kjell.zencompanion.sync.SyncHttpResponse
import de.kjell.zencompanion.sync.SyncHttpTransport
import de.kjell.zencompanion.sync.UrlConnectionTransport
import java.net.URL

/**
 * What the UI tests in `:uitests` need from inside the app. It exists only in
 * the `uitest` build. The tests clear the app's data, set the stored settings
 * through [call] and then start the app like anyone else.
 */
class UITestSupport : ContentProvider() {
    /** Runs before the app's own start, so nothing has asked Mozilla yet. */
    override fun onCreate(): Boolean {
        val port = own().getInt(KEY_SYNC_PORT, 0)
        if (port != 0) useServer(port)
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = requireNotNull(context)
        when (method) {
            // `arg` is the preferences file, `extras` what it is to hold.
            "preferences" -> context.getSharedPreferences(arg, Context.MODE_PRIVATE).edit().apply {
                extras?.keySet()?.forEach { key ->
                    @Suppress("DEPRECATION")
                    when (val value = extras.get(key)) {
                        is Boolean -> putBoolean(key, value)
                        is String -> putString(key, value)
                        else -> error("$key: $value")
                    }
                }
            }.commit()
            // Signs in a made-up account whose Mozilla servers are the test's own.
            "sync" -> {
                val port = requireNotNull(arg).toInt()
                own().edit().putInt(KEY_SYNC_PORT, port).commit()
                useServer(port)
                AccountStore.save(context, testAccount)
            }
            else -> error(method)
        }
        return Bundle.EMPTY
    }

    private fun own() = requireNotNull(context).getSharedPreferences("ui_test", Context.MODE_PRIVATE)

    private fun useServer(port: Int) {
        val transport = LoopbackTransport(port)
        AccountStore.authTransport = transport
        AccountStore.syncTransport = transport
    }

    /**
     * Sends what is meant for Mozilla to the test's server on this device, with
     * the address it was meant for in a header.
     */
    private class LoopbackTransport(port: Int) : SyncHttpTransport {
        private val server = URL("http://127.0.0.1:$port/")
        private val transport = UrlConnectionTransport()

        override fun execute(request: SyncHttpRequest): SyncHttpResponse = transport.execute(
            request.copy(url = server, headers = request.headers + ("X-Meant-For" to request.url.toString())),
        )
    }

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0

    private companion object {
        const val KEY_SYNC_PORT = "sync_port"

        /** The keys match `SyncServer` in `:uitests`. */
        val testAccount = AccountStore.AccountSnapshot(
            email = "reader@example.com",
            uid = "ui-test",
            sessionTokenHex = "11".repeat(32),
            kBHex = "22".repeat(32),
        )
    }
}
