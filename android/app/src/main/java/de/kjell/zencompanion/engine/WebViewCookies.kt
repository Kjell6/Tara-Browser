package de.kjell.zencompanion.engine

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import kotlin.concurrent.thread
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.GeckoBundle

/**
 * The app browsed with the system's WebView before it had an engine of its
 * own. The first start after that update hands the engine the WebView's
 * cookies, so everyone stays logged in, and removes the WebView's files.
 */
internal object WebViewCookies {
    private const val TAG = "WebViewCookies"

    private const val MAX_TRIES = 3L

    /** Chromium counts microseconds from 1601. */
    private const val EPOCH_MS = 11_644_473_600_000L

    /** Runs [done] on the main thread once the cookies are over, at once when there are none. */
    fun move(context: Context, done: () -> Unit) {
        val store = File(context.dataDir, "app_webview")
        if (!store.isDirectory) return done()
        val main = Handler(Looper.getMainLooper())
        thread(name = "webview-cookies") {
            val file = listOf("Default/Cookies", "Cookies").map { File(store, it) }.firstOrNull { it.isFile }
            val read = runCatching { file?.let(::read).orEmpty() }.onFailure { Log.w(TAG, "Unreadable", it) }
            // The next start tries again, but not for ever.
            val tries = File(store, "tries")
            if (read.isFailure && runCatching { tries.appendText("x"); tries.length() }.getOrDefault(MAX_TRIES) < MAX_TRIES) {
                main.post(done)
                return@thread
            }
            val cookies = read.getOrDefault(emptyList())
            main.post {
                val message = GeckoBundle().apply { putBundleArray("cookies", cookies) }
                EventDispatcher.getInstance().queryVoid("Tara:AddCookies", message).accept(
                    {
                        thread(name = "webview-files") {
                            store.deleteRecursively()
                            File(context.cacheDir, "WebView").deleteRecursively()
                        }
                        done()
                    },
                    {
                        Log.w(TAG, "Not taken over", it)
                        done()
                    },
                )
            }
        }
    }

    /** The reader cleared everything: cookies still waiting to be moved are part of it. */
    fun forget(context: Context) {
        val store = File(context.dataDir, "app_webview")
        if (store.isDirectory) thread(name = "webview-files") { store.deleteRecursively() }
    }

    private fun read(file: File): List<GeckoBundle> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { database ->
            database.rawQuery("SELECT * FROM cookies", null).use { row ->
                buildList {
                    while (row.moveToNext()) cookie(row)?.let(::add)
                }
            }
        }

    /** One cookie, or null for one that is over or belongs to a frame inside a certain site. */
    private fun cookie(row: Cursor): GeckoBundle? {
        val lasts = row.number("is_persistent") != 0L
        val expiry = row.number("expires_utc") / 1000 - EPOCH_MS
        if (lasts && expiry <= System.currentTimeMillis()) return null
        if (row.text("top_frame_site_key").isNotEmpty()) return null
        return GeckoBundle().apply {
            putString("host", row.text("host_key"))
            putString("path", row.text("path"))
            putString("name", row.text("name"))
            putString("value", row.text("value"))
            putBoolean("isSecure", row.number("is_secure") != 0L)
            putBoolean("isHttpOnly", row.number("is_httponly") != 0L)
            putInt("sameSite", row.number("samesite", missing = -1).toInt())
            putDouble("expiry", if (lasts) expiry.toDouble() else 0.0)
        }
    }

    private fun Cursor.text(column: String): String =
        getColumnIndex(column).takeIf { it >= 0 }?.let(::getString).orEmpty()

    private fun Cursor.number(column: String, missing: Long = 0): Long =
        getColumnIndex(column).takeIf { it >= 0 }?.let(::getLong) ?: missing
}
