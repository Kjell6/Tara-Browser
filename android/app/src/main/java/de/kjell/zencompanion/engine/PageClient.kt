package de.kjell.zencompanion.engine

import android.os.Handler
import android.os.Looper
import java.security.cert.X509Certificate
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

/** A script every document of a page starts with, before the page's own. */
data class StartScript(
    val code: String,
    /** The bridges the script is called with, by name (see `TaraPageChild.sys.mjs`). */
    val bridges: List<String> = emptyList(),
    /** Only in the page's own document, not in the frames inside it. */
    val topOnly: Boolean = false,
)

/** What [PageView.onRequest] says about a request. */
sealed interface RequestAnswer {
    data object Load : RequestAnswer
    data object Block : RequestAnswer
    data class Redirect(val url: String) : RequestAnswer

    /** Another address answers in its place, and the page never knows. */
    data class StandIn(val url: String) : RequestAnswer
}

/**
 * One request a page is about to make. [type] is the engine's name for its kind.
 * [isSettled]: the app itself loaded the address and had decided on it, so the
 * request did not wait for an answer; it is only told, on the main thread.
 */
class PageRequest(val url: String, val type: String, val method: String, val isSettled: Boolean = false) {
    val isMainFrame: Boolean get() = type == "main_frame"
}

/** An address a page, not the app, wants to go to. */
class PageNavigation(
    val url: String,
    val hasGesture: Boolean,
    val isRedirect: Boolean,
    val isMainFrame: Boolean,
)

/** What a long press found under the finger. */
class PressedElement(val link: String?, val image: String?)

/**
 * What happens in a page. All of it on the main thread; every method may be
 * left out.
 */
interface PageClient {
    /** A new document is on its way; the page still shows the one before it. */
    fun onPageStarted(url: String) = Unit

    /** The new document took the page. Its certificate is known ([PageView.certificate]). */
    fun onDocumentCommitted(url: String) = Unit

    /** The new document drew something for the first time. */
    fun onFirstPaint() = Unit

    /** The load ended, one way or another. */
    fun onPageFinished(url: String) = Unit

    /** The address changed inside the document, as a single-page app does. */
    fun onRouteChanged(url: String) = Unit

    /**
     * The document could not be had; the page keeps showing the one before it.
     * [certificate] is the one the site was turned away for, if that was why.
     */
    fun onLoadError(url: String, error: WebRequestError, certificate: X509Certificate?) = Unit

    /** True: the app took care of it and the page stays where it is. */
    fun onNavigation(navigation: PageNavigation): Boolean = false

    /** What [PageView.canGoBack] and [PageView.canGoForward] say changed. */
    fun onHistoryChanged() = Unit

    /** The document moved to [y], in CSS pixels. [byReader]: a finger or its
     *  momentum scrolled it, not the page itself or a zoom. */
    fun onScroll(y: Int, byReader: Boolean) = Unit

    fun onProgress(percent: Int) = Unit
    fun onTitle(title: String) = Unit

    /** A window the page asked for. Whoever keeps it opens a page with it; false drops it. */
    fun onNewWindow(window: PendingWindow): Boolean = false

    /** `window.close()`. */
    fun onCloseWindow() = Unit

    fun onLongPress(pressed: PressedElement) = Unit
    fun onFullScreen(fullScreen: Boolean) = Unit

    /** The page's process is gone, and the page with it. */
    fun onCrashed(url: String?) = Unit

    /** A file instead of a document. Whoever takes it closes its body. */
    fun onDownload(response: WebResponse) {
        response.body?.close()
    }

    /** [active] counts from 1. */
    fun onFindResult(active: Int, total: Int) = Unit
}

/**
 * A window a page opened, waiting for the page that shows it: `window.open`
 * holds until it has one, and keeps its `window.opener` that way.
 */
class PendingWindow internal constructor(
    val url: String?,
    /** The reader's tap opened it, not the page on its own. */
    val hasGesture: Boolean,
    private val dataContext: String?,
    /** Both sides of a window are private or neither is: the engine insists. */
    internal val inPrivateMode: Boolean,
    private val answer: GeckoResult<GeckoSession>,
) {
    private var answered = false

    /** The window's page: its session goes to the engine, which opens and loads it. */
    internal fun openIn(session: GeckoSession) {
        if (answered) return
        answered = true
        answer.complete(session)
    }

    fun drop() {
        if (answered) return
        answered = true
        answer.complete(null)
    }

    /**
     * For a page that cannot have a second one: only the window's address is
     * wanted. A window opened blank is given one a moment later.
     */
    fun address(found: (String) -> Unit) {
        if (!url.isNullOrEmpty() && url != BLANK) {
            drop()
            found(url)
            return
        }
        val exposed = dataContext != null && !inPrivateMode
        if (exposed && Extensions.keepsPrivateApart(GeckoAppShell.getApplicationContext())) {
            // Its opener was of the kind extensions could reach, and is gone by now.
            drop()
            return
        }
        val shim = PageView.newSession(dataContext, inPrivateMode)
        if (exposed) Extensions.watchExposed(shim)
        val main = Handler(Looper.getMainLooper())
        val close = Runnable {
            if (shim.isOpen) shim.close()
            Extensions.windowClosed(shim)
        }
        shim.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny>? {
                if (request.uri == BLANK) return null
                found(request.uri)
                main.post(close)
                return GeckoResult.deny()
            }
        }
        openIn(shim)
        main.postDelayed(close, ADDRESS_TIMEOUT_MS)
    }

    private companion object {
        const val BLANK = "about:blank"
        const val ADDRESS_TIMEOUT_MS = 10_000L
    }
}
