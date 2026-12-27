package de.kjell.zencompanion.ui.screens

import de.kjell.zencompanion.engine.Engine
import java.net.URI

/**
 * HTTPS-only mode: the engine loads a page on `http://` over `https://`
 * instead. Where the site has no HTTPS the reader is asked before it is opened
 * as it was typed (see [BrowserPageError.HTTPS_UNAVAILABLE]). Which addresses
 * are left alone is in `TaraEngine.sys.mjs`.
 */
internal object HttpsOnly {
    /** The same address over HTTP: where "Continue over HTTP" goes. */
    fun downgrade(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if ("http".equals(uri.scheme, ignoreCase = true)) return url
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        val authority = uri.rawAuthority ?: return null
        return buildString {
            append("http://").append(authority)
            uri.rawPath?.let(::append)
            uri.rawQuery?.let { append('?').append(it) }
            uri.rawFragment?.let { append('#').append(it) }
        }
    }

    /** The reader chose the plain connection to [host]: it stands until the app closes, and the next launch asks again. */
    fun allow(host: String) = Engine.allowHttp(host)
}
