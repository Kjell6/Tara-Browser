package de.kjell.zencompanion.engine

import de.kjell.zencompanion.data.CosmeticSheet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewStructure
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.security.cert.X509Certificate
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.gecko.util.BundleEventListener
import org.mozilla.gecko.util.EventCallback
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.ScreenLength
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import org.mozilla.geckoview.keyboardCovers
import org.mozilla.geckoview.pageDispatcher
import org.mozilla.geckoview.showFocusedField
import org.mozilla.geckoview.setRunning
import org.mozilla.geckoview.startWithCapital
import kotlin.math.abs

/**
 * One web page: a view with an engine session of its own.
 *
 * The engine answers most questions later rather than at once, so the page
 * keeps what it was last told ([url], [title], [progress], [pageScrollY]) for
 * whoever has to know now. Main thread only.
 */
@SuppressLint("ViewConstructor")
open class PageView(
    context: Context,
    /** The jar of its own a private page keeps its data in; null for the shared one. */
    val dataContext: String? = null,
) : GeckoView(context) {

    /** The engine's own private mode, on top of the jar (see [Extensions.keepsPrivateApart]). */
    val inPrivateMode: Boolean = dataContext != null && Extensions.keepsPrivateApart(context)

    val page: GeckoSession = newSession(dataContext, inPrivateMode)

    var client: PageClient = NoClient

    /** The address of the document in the page; null before the first one. */
    var url: String? = null
        private set
    var title: String? = null
        private set

    /** 0..100 */
    var progress: Int = 0
        private set

    /** The certificate the document came with; null without one. */
    var certificate: X509Certificate? = null
        private set

    /** Where the document is scrolled to, in the view's own pixels. */
    var pageScrollY: Int = 0
        private set

    /** The back and forward list as it last was, for [restoreState]. An open history menu follows it. */
    var state: String? by mutableStateOf(null)
        private set

    /** Where the page was as [state] came in: it has moved on when [url] is another. */
    private var stateUrl: String? = null

    /** Told each time [state] is renewed, also once more after [destroy]. */
    var onStateChanged: ((String) -> Unit)? = null

    var isDestroyed = false
        private set

    /** Runs on a background thread for every request the page makes. Set before [open]. */
    @Volatile
    var onRequest: ((PageRequest) -> RequestAnswer)? = null

    /** The element rules for a frame of this host, on a background thread: (css, runtime). */
    @Volatile
    internal var cosmetics: ((host: String, cached: Int) -> Pair<CosmeticSheet, String>)? = null

    /** The page goes on although its window is away, as while it plays. */
    var keepsRunning: () -> Boolean = { false }

    private val bridges = HashMap<String, (method: String, args: JSONArray, isTop: Boolean, origin: String) -> Unit>()
    private val startScripts = LinkedHashMap<String, StartScript>()
    private var userScripts: List<RunningUserScript> = emptyList()
    private val beforeOpen = ArrayDeque<Waiting>()
    private var opened = false
    private var backwards = false
    private var forwards = false

    /** A document is on its way and has not taken the page yet. */
    private var awaitingDocument = false
    private var loading = false

    /** Something of the document has been drawn. */
    private var painted = false
    private val oncePainted = ArrayList<Runnable>()

    /** The document took the page; its certificate comes a moment later. */
    private var committedUrl: String? = null

    /** False on the empty document every session starts on, which nobody asked for. */
    private var sawDocument = false

    /** Whether the reader's tap asked for the window that opens next. */
    private var askedGesture = false
    private var resting = false
    private var zoom = 1f
    private var scheme = "none"
    private var ground = 0
    private var findQuery = ""
    private var moving = false

    /** The size the page itself has, which follows the view's once that rests (see [onLayout]). */
    private var pageWidth = 0
    private var pageHeight = 0

    /** The tallest this view was at its width: where it goes back to as the keyboard closes. */
    private var fullHeight = 0
    private val settle = Runnable {
        pageHeight = height + (room?.hidden ?: 0)
        requestLayout()
    }

    /** The keyboard's height in the window, and how much of the page's foot is taken off for it. */
    private var keyboard = 0
    private var covered = 0
    private val cover = Runnable { cover(coveredNow()) }

    private val listener = BundleEventListener { event, message, callback -> onEngineEvent(event, message, callback) }
    private var window: View? = null

    private val place = IntArray(2)
    private val lastPlace = IntArray(2)

    /**
     * The engine places what stands on the page by where the view is on screen:
     * the bar over selected text, the boxes TalkBack reads out, the display's
     * cutout. It looks that up itself only for a surface behind the window, so
     * it is told here, once the view rests.
     */
    private val tellPlace = Runnable { if (isAttachedToWindow) gatherTransparentRegion(null) }
    private val followPlace = ViewTreeObserver.OnPreDrawListener {
        getLocationOnScreen(place)
        if (!place.contentEquals(lastPlace)) {
            place.copyInto(lastPlace)
            main.removeCallbacks(tellPlace)
            main.postDelayed(tellPlace, PLACE_MS)
            if (keyboard > 0) keyboardMoved()
        }
        true
    }

    init {
        // With a keyboard in use Android tints the focused view: the whole page.
        defaultFocusHighlightEnabled = false
        // A texture moves, scales and fades with the app's own layout; the
        // default surface sits behind the window and does none of it.
        setViewBackend(BACKEND_TEXTURE_VIEW)
        if (dataContext != null && !inPrivateMode) Extensions.watchExposed(this)
        texture(this)?.let {
            it.isOpaque = false
            it.surfaceTextureListener = it.surfaceTextureListener?.let(::SurfaceNews)
        }
        background = null
        page.pageDispatcher.registerUiThreadListener(listener, *EVENTS)
        page.navigationDelegate = Navigation()
        page.progressDelegate = Progress()
        page.contentDelegate = Content()
        page.historyDelegate = Visits()
        page.compositorScrollDelegate = object : GeckoSession.CompositorScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, update: GeckoSession.ScrollPositionUpdate) {
                pageScrollY = (update.scrollY * update.zoom).toInt()
            }
        }
    }

    // Opening

    /** Opens the page, at once or as soon as the engine is up. */
    fun open() {
        if (isDestroyed || opened || page.isOpen || isTooOpen()) return
        // Opened at once, so the engine starts its processes while its part of
        // the app is still loading. Only the first address waits for that part.
        page.open(Engine.runtime(context))
        Engine.whenReady(context) {
            UserScripts.whenLoaded(this) {
                if (isDestroyed || opened) return@whenLoaded
                opened = true
                sendScripts()
                sendLook()
                shown()
            }
        }
    }

    /** Made before private pages had to be apart: the one that takes its place opens instead. */
    private fun isTooOpen() = dataContext != null && !inPrivateMode && Extensions.keepsPrivateApart(context)

    /** Shows the window a page asked for: the engine opens and loads it itself. */
    fun open(pending: PendingWindow) {
        if (isDestroyed || opened || isTooOpen()) return
        if (pending.inPrivateMode != inPrivateMode) {
            // Its opener was of the other kind and is gone by now.
            pending.drop()
            pending.url?.let(::loadUrl)
            open()
            return
        }
        opened = true
        // Said before the engine opens the session, so it knows them by then.
        sendScripts()
        sendLook()
        pending.openIn(page)
        awaitOpen(tries = 100)
    }

    private fun awaitOpen(tries: Int) {
        if (isDestroyed) return
        if (page.isOpen) shown() else if (tries > 0) main.postDelayed({ awaitOpen(tries - 1) }, 20)
    }

    private fun shown() {
        setSession(page)
        Extensions.attach(this)
        while (beforeOpen.isNotEmpty()) beforeOpen.removeFirst().run()
        updateActive()
    }

    private class Waiting(val dropped: () -> Unit, val run: () -> Unit)

    /** Runs [block] once the page is open: at once when it already is. [dropped] when it ends before that. */
    fun onceOpen(dropped: () -> Unit = {}, block: () -> Unit) {
        when {
            isDestroyed -> dropped()
            opened && page.isOpen -> block()
            else -> beforeOpen += Waiting(dropped, block)
        }
    }

    // Going places

    /** [settled]: the app has decided on the address, so its request leaves without asking (see [PageRequest]). */
    protected fun load(url: String, settled: Boolean) = onceOpen {
        if (settled) page.pageDispatcher.dispatch("Tara:Settled", GeckoBundle().apply { putString("url", url) })
        page.load(GeckoSession.Loader().uri(url))
    }

    open fun loadUrl(url: String) = load(url, settled = false)

    fun reload() = onceOpen { page.reload() }

    /** Everything from the network again, nothing from the cache. */
    fun reloadFresh() = onceOpen { page.reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE) }

    fun stopLoading() = onceOpen { page.stop() }
    fun goBack() = onceOpen { page.goBack() }
    fun goForward() = onceOpen { page.goForward() }
    fun canGoBack(): Boolean = backwards

    /** The addresses behind the page, the nearest first. */
    fun addressesBehind(): List<String> {
        val list = state?.let(::readState) ?: return emptyList()
        return (list.currentIndex - 1 downTo 0).map { list[it].uri }
    }

    /** Back over [steps] documents at once. */
    fun goBack(steps: Int) = onceOpen {
        val list = state?.let(::readState) ?: return@onceOpen
        page.gotoHistoryIndex((list.currentIndex - steps).coerceAtLeast(0))
    }

    fun canGoForward(): Boolean = forwards

    class Place(val url: String, val title: String)

    /** The tab's whole list, the oldest first, and where in it the page is. */
    class Places(val all: List<Place>, val current: Int)

    /**
     * The back and forward list as [state] has it; [renewState] brings it up to
     * date. Null while the page has moved on since: the engine's own list may
     * then have another page at the same place.
     */
    fun places(): Places? {
        val list = state?.let(::readState) ?: return null
        if (url != stateUrl && url != list[list.currentIndex].uri) return null
        return Places(list.map { Place(it.uri, it.title) }, list.currentIndex)
    }

    /** To the document at [index] of [places]. */
    fun goTo(index: Int) = onceOpen { if (places() != null) page.gotoHistoryIndex(index) }

    /** Posts a finished form, as if its own site had: [body] is what the browser would send. */
    fun post(url: String, contentType: String, body: ByteArray) = onceOpen {
        page.pageDispatcher.dispatch(
            "Tara:Post",
            GeckoBundle().apply {
                putString("url", url)
                putString("type", contentType)
                putString("body", Base64.encodeToString(body, Base64.NO_WRAP))
            },
        )
    }

    /** Comes back to a list saved from [state]; false when there is nothing in it. */
    fun restoreState(saved: String): Boolean {
        val list = readState(saved) ?: return false
        state = saved
        val current = list.getOrNull(list.currentIndex)
        url = current?.uri
        stateUrl = url
        title = current?.title
        backwards = list.currentIndex > 0
        forwards = list.currentIndex < list.size - 1
        onceOpen { page.restoreState(list) }
        return true
    }

    /** Asks for a fresh [state]; it comes a moment later. */
    fun renewState() {
        if (opened && page.isOpen) page.flushSessionState()
    }

    fun scrollPageTo(y: Int) = onceOpen {
        page.panZoomController.scrollTo(
            ScreenLength.zero(),
            ScreenLength.fromPixels(y.toDouble()),
            PanZoomController.SCROLL_BEHAVIOR_AUTO,
        )
    }

    // Look

    /** Grows the page the way a browser's zoom does: text wraps, pictures scale. 1 = 100 %. */
    fun setPageZoom(zoom: Float) {
        if (this.zoom == zoom) return
        this.zoom = zoom
        if (opened) sendLook()
    }

    /** What the page's place shows while its picture is not there yet; black otherwise. */
    fun setGround(color: Int) {
        if (ground == color) return
        ground = color
        coverUntilFirstPaint(color)
    }

    /** What the page hears for `prefers-color-scheme`. */
    fun setDark(dark: Boolean) {
        val wanted = if (dark) "dark" else "light"
        if (scheme == wanted) return
        scheme = wanted
        if (opened) sendLook()
    }

    /** Whether pages are told to show their dark side. */
    val isDark: Boolean get() = scheme == "dark"

    private fun sendLook() = page.pageDispatcher.dispatch(
        "Tara:Look",
        GeckoBundle().apply {
            putDouble("zoom", zoom.toDouble())
            putString("scheme", scheme)
        },
    )

    /** The desktop site: a desktop browser's name and width. True when that changed something. */
    fun setDesktopSite(desktop: Boolean): Boolean {
        if (isDesktopSite == desktop) return false
        page.settings.userAgentMode =
            if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        page.settings.viewportMode =
            if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        return true
    }

    /** What the page tells servers it is. */
    val userAgent: String
        get() {
            val mobile = GeckoSession.getDefaultUserAgent()
            page.settings.userAgentOverride?.let { return it }
            if (!isDesktopSite) return mobile
            val version = mobile.substringAfterLast('/')
            return "Mozilla/5.0 (X11; Linux x86_64; rv:$version) Gecko/20100101 Firefox/$version"
        }

    val isDesktopSite: Boolean
        get() = page.settings.userAgentMode == GeckoSessionSettings.USER_AGENT_MODE_DESKTOP

    /** On the home screen as an app of its own: what `(display-mode: …)` answers. */
    fun setAppDisplay(fullscreen: Boolean) {
        page.settings.displayMode = if (fullscreen) {
            GeckoSessionSettings.DISPLAY_MODE_FULLSCREEN
        } else {
            GeckoSessionSettings.DISPLAY_MODE_STANDALONE
        }
    }

    // Finding

    fun findAll(query: String) {
        if (query.isEmpty()) {
            clearMatches()
            return
        }
        findQuery = query
        onceOpen {
            page.finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL
            find(GeckoSession.FINDER_FIND_FORWARD)
        }
    }

    fun findNext(forward: Boolean) = onceOpen {
        find(if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS)
    }

    fun clearMatches() {
        if (findQuery.isEmpty()) return
        findQuery = ""
        onceOpen {
            page.finder.clear()
            // The engine leaves a link it stopped at framed, as if chosen.
            evaluateJavascript("document.activeElement?.localName === 'a' && document.activeElement.blur()")
        }
    }

    private fun find(flags: Int) {
        val query = findQuery.ifEmpty { return }
        page.finder.find(query, flags).accept({ result ->
            if (query == findQuery && result != null) {
                client.onFindResult(result.current.coerceAtLeast(0), result.total.coerceAtLeast(0))
            }
        }, { })
    }

    // Scripts

    /** Puts [script] under [slot], in place of the one before it; null takes it out. */
    fun setStartScript(slot: String, script: StartScript?) {
        if (startScripts[slot] == script) return
        if (script == null) startScripts.remove(slot) else startScripts[slot] = script
        if (opened) sendScripts()
    }

    /** The reader's own scripts, from the next document on. A private page never gets any. */
    internal fun setUserScripts(scripts: List<RunningUserScript>) {
        if (dataContext != null || userScripts == scripts) return
        userScripts = scripts
        if (opened) sendScripts()
    }

    fun setBridge(name: String, handler: (method: String, args: JSONArray, isTop: Boolean, origin: String) -> Unit) {
        bridges[name] = handler
    }

    private fun sendScripts() {
        val list = startScripts.values.map { script ->
            GeckoBundle().apply {
                putString("key", Engine.keyOf(script.code))
                putStringArray("bridges", script.bridges)
                putBoolean("top", script.topOnly)
                putBoolean("cosmetics", "ZenCosmetic" in script.bridges)
            }
        } + userScripts.map { script ->
            GeckoBundle().apply {
                Engine.publishCode(script.key, script.source)
                putString("key", script.key)
                putBoolean("top", true)
                putBundle(
                    "user",
                    GeckoBundle().apply {
                        putString("id", script.id)
                        putString("at", script.runAt.wire)
                        putStringArray("matches", script.matches)
                        putStringArray("exclusions", script.exclusions)
                    },
                )
            }
        }
        page.pageDispatcher.dispatch(
            "Tara:Scripts",
            GeckoBundle().apply {
                putBundleArray("scripts", list)
                putBoolean("filters", onRequest != null)
            },
        )
    }

    /**
     * Runs [code] in the page's own document and answers with its value as
     * JSON, "null" for none. A page that goes away meanwhile answers "null" too.
     */
    fun evaluateJavascript(code: String, bridges: List<String> = emptyList(), result: ((String) -> Unit)? = null) {
        onceOpen(dropped = { result?.invoke("null") }) {
            page.pageDispatcher.queryString(
                "Tara:Evaluate",
                GeckoBundle().apply {
                    putString("code", code)
                    putStringArray("bridges", bridges)
                },
            ).accept(
                { answer -> result?.invoke(answer ?: "null") },
                { result?.invoke("null") },
            )
        }
    }

    /** Asks the page's window in the engine; null when it has no answer, or the page is gone. */
    suspend fun ask(event: String, message: GeckoBundle): String? = suspendCancellableCoroutine { waiting ->
        fun answer(value: String?) {
            if (waiting.isActive) waiting.resume(value)
        }
        onceOpen(dropped = { answer(null) }) { page.pageDispatcher.queryString(event, message).accept({ answer(it) }, { answer(null) }) }
    }

    private fun onEngineEvent(event: String, message: GeckoBundle, callback: EventCallback?) {
        when (event) {
            "Tara:Bridge" -> bridges[message.getString("name")]?.invoke(
                message.getString("method").orEmpty(),
                runCatching { JSONArray(message.getString("args", "[]")) }.getOrDefault(JSONArray()),
                message.getBoolean("top"),
                message.getString("origin").orEmpty(),
            )
            "Tara:Request" -> answerRequest(message, callback)
            "Tara:Cosmetics" -> answerCosmetics(message, callback)
            "Tara:WindowAsked" -> askedGesture = message.getBoolean("gesture")
        }
    }

    private fun answerRequest(message: GeckoBundle, callback: EventCallback?) {
        val handler = onRequest
        if (handler == null) {
            callback?.sendSuccess(null)
            return
        }
        val request = PageRequest(
            url = message.getString("url").orEmpty(),
            type = message.getString("type").orEmpty(),
            method = message.getString("method").orEmpty(),
            isSettled = message.getBoolean("settled"),
        )
        if (request.isSettled) {
            // On its way already: only the page's own books follow, before
            // anything the document asks for.
            handler(request)
            return
        }
        PageWork.run {
            val answer = runCatching { handler(request) }.getOrDefault(RequestAnswer.Load)
            callback?.sendSuccess(
                when (answer) {
                    RequestAnswer.Load -> null
                    RequestAnswer.Block -> "block"
                    is RequestAnswer.Redirect -> answer.url
                    is RequestAnswer.StandIn -> "stand-in " + answer.url
                },
            )
        }
    }

    private fun answerCosmetics(message: GeckoBundle, callback: EventCallback?) {
        val rules = cosmetics
        PageWork.run {
            val (sheet, runtime) = runCatching { rules?.invoke(message.getString("host").orEmpty(), message.getInt("cached")) }
                .getOrNull() ?: (CosmeticSheet("[]") to "")
            callback?.sendSuccess(
                GeckoBundle().apply {
                    putString("css", sheet.css)
                    putInt("version", sheet.version)
                    sheet.generic?.let { putString("generic", it) }
                    putString("runtime", runtime)
                },
            )
        }
    }

    // What the engine reports

    private fun counts(address: String?): Boolean {
        if (sawDocument) return true
        if (address.isNullOrEmpty() || address == BLANK) return false
        sawDocument = true
        return true
    }

    /** The document is in the page and its certificate is known. */
    private fun commit() {
        val address = committedUrl ?: return
        committedUrl = null
        client.onDocumentCommitted(address)
    }

    private inner class Navigation : GeckoSession.NavigationDelegate {
        override fun onLocationChange(
            session: GeckoSession,
            url: String?,
            perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
            hasUserGesture: Boolean,
        ) {
            if (!counts(url) || url == null) return
            this@PageView.url = url
            if (awaitingDocument) {
                awaitingDocument = false
                certificate = null
                pageScrollY = 0
                committedUrl = url
                // Its certificate follows at once; a document that has none to
                // report still counts.
                main.postDelayed(::commit, COMMIT_WAIT_MS)
            } else {
                commit()
                client.onRouteChanged(url)
                renewState()
            }
        }

        override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
            backwards = canGoBack
            if (sawDocument) client.onHistoryChanged()
        }

        override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
            forwards = canGoForward
            if (sawDocument) client.onHistoryChanged()
        }

        override fun onLoadRequest(
            session: GeckoSession,
            request: GeckoSession.NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny>? {
            // The app's own loads pass, and so does a new window's address:
            // `onNewSession` is asked about that one.
            if (request.isDirectNavigation ||
                request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW ||
                request.uri == BLANK
            ) {
                return null
            }
            return answer(request, isMainFrame = true)
        }

        override fun onSubframeLoadRequest(
            session: GeckoSession,
            request: GeckoSession.NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny>? = answer(request, isMainFrame = false)

        private fun answer(
            request: GeckoSession.NavigationDelegate.LoadRequest,
            isMainFrame: Boolean,
        ): GeckoResult<AllowOrDeny>? {
            val taken = client.onNavigation(
                PageNavigation(request.uri, request.hasUserGesture, request.isRedirect, isMainFrame),
            )
            return if (taken) GeckoResult.deny() else null
        }

        override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
            val answer = GeckoResult<GeckoSession>()
            val pending = PendingWindow(uri.takeIf { it.isNotEmpty() }, askedGesture, dataContext, inPrivateMode, answer)
            askedGesture = false
            if (!client.onNewWindow(pending)) pending.drop()
            return answer
        }

        override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
            awaitingDocument = false
            val failed = uri ?: url.orEmpty()
            if (error.code == WebRequestError.ERROR_SECURITY_BAD_CERT) {
                // The error itself comes without the certificate it is about. Until
                // that is here the load has not ended, or it would pass for a good one.
                loading = false
                Engine.refusedCertificate(failed) {
                    if (isDestroyed || loading) return@refusedCertificate
                    client.onLoadError(failed, error, it)
                    if (!loading) client.onPageFinished(failed)
                }
            } else {
                client.onLoadError(failed, error, null)
            }
            return null
        }
    }

    private inner class Progress : GeckoSession.ProgressDelegate {
        override fun onPageStart(session: GeckoSession, url: String) {
            if (!counts(url)) return
            commit()
            painted = false
            awaitingDocument = true
            loading = true
            client.onPageStarted(url)
        }

        override fun onPageStop(session: GeckoSession, success: Boolean) {
            if (!loading) return
            commit()
            loading = false
            awaitingDocument = false
            client.onPageFinished(url.orEmpty())
            renewState()
        }

        override fun onProgressChange(session: GeckoSession, progress: Int) {
            if (!sawDocument) return
            this@PageView.progress = progress
            client.onProgress(progress)
        }

        override fun onSecurityChange(
            session: GeckoSession,
            securityInfo: GeckoSession.ProgressDelegate.SecurityInformation,
        ) {
            certificate = securityInfo.certificate
            commit()
        }

        override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
            // The empty document a page starts on is no place to come back to.
            if (isBlank(sessionState)) return
            val saved = sessionState.toString() ?: return
            stateUrl = url
            state = saved
            onStateChanged?.invoke(saved)
        }
    }

    private inner class Content : GeckoSession.ContentDelegate {
        override fun onTitleChange(session: GeckoSession, title: String?) {
            if (!sawDocument || title == null) return
            // A picture's own page adds how far it is shrunk.
            val plain = title.replace(SCALED, "")
            this@PageView.title = plain
            client.onTitle(plain)
        }

        override fun onFirstContentfulPaint(session: GeckoSession) {
            if (!sawDocument) return
            commit()
            painted = true
            oncePainted.forEach(main::post)
            oncePainted.clear()
            client.onFirstPaint()
        }

        override fun onContextMenu(
            session: GeckoSession,
            screenX: Int,
            screenY: Int,
            element: GeckoSession.ContentDelegate.ContextElement,
        ) = client.onLongPress(
            PressedElement(
                link = element.linkUri,
                image = element.srcUri.takeIf { element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE },
            ),
        )

        override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) = client.onFullScreen(fullScreen)
        override fun onCloseRequest(session: GeckoSession) = client.onCloseWindow()
        override fun onExternalResponse(session: GeckoSession, response: WebResponse) = client.onDownload(response)
        override fun onCrash(session: GeckoSession) = client.onCrashed(url)
        override fun onKill(session: GeckoSession) = client.onCrashed(url)
    }

    /** Colors the links the reader has followed. Known until the app ends; a private page knows its own alone. */
    private inner class Visits : GeckoSession.HistoryDelegate {
        private val visited = if (dataContext == null) visitedLinks else HashSet()

        override fun onVisited(session: GeckoSession, url: String, lastVisitedURL: String?, flags: Int): GeckoResult<Boolean> {
            val failed = flags and GeckoSession.HistoryDelegate.VISIT_UNRECOVERABLE_ERROR != 0
            val top = flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL != 0
            if (top && !failed) visited += url
            return GeckoResult.fromValue(top && !failed)
        }

        override fun getVisited(session: GeckoSession, urls: Array<String>): GeckoResult<BooleanArray> =
            GeckoResult.fromValue(BooleanArray(urls.size) { urls[it] in visited })
    }

    // On and off screen

    /** The page rests until [wake]: its timers and its drawing stop. */
    fun rest() {
        resting = true
        updateActive()
    }

    fun wake() {
        resting = false
        updateActive()
    }

    /** The page runs while its window shows, or while it has to (see [keepsRunning]). */
    fun updateActive() {
        if (!opened || !page.isOpen) return
        page.setRunning(!resting && (windowVisibility == VISIBLE || keepsRunning()))
    }

    /**
     * Android asks every page in the window for its fields, those of the tabs
     * behind as well. Only the page being typed in names them.
     */
    override fun onProvideAutofillVirtualStructure(structure: ViewStructure, flags: Int) {
        if (hasFocus()) super.onProvideAutofillVirtualStructure(structure, flags)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs)?.also {
            page.startWithCapital(outAttrs)
            outAttrs.initialCapsMode = it.getCursorCapsMode(outAttrs.inputType)
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rootView.let { root ->
            window = root
            pagesIn.getOrPut(root) { LinkedHashSet() } += this
            listenForKeyboard(root)
        }
        // Brought to a window whose keyboard is up already.
        ViewCompat.getRootWindowInsets(this)?.let { keyboardChanged(keyboardHeight(it)) }
        viewTreeObserver.addOnPreDrawListener(followPlace)
        // A new surface wakes a page by itself, a resting one too.
        if (resting) main.postDelayed({ if (resting) updateActive() }, SURFACE_MS)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(followPlace)
        super.onDetachedFromWindow()
        keyboard = 0
        main.removeCallbacks(cover)
        cover(0)
        val root = window ?: return
        window = null
        val left = pagesIn[root] ?: return
        left -= this
        if (left.isEmpty()) pagesIn.remove(root) else listenForKeyboard(root)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateActive()
    }

    private fun keyboardChanged(height: Int) {
        keyboard = height
        keyboardMoved()
    }

    /**
     * The page gets shorter once the keys stand over its foot, or the strip it
     * gives up would show while they rise. It is whole again as they set off.
     */
    private fun keyboardMoved() {
        main.removeCallbacks(cover)
        val next = coveredNow()
        if (next < covered) cover(next) else if (next > covered) main.postDelayed(cover, KEYBOARD_MS)
    }

    /** Only the page the reader types in makes room: the address bar's keyboard covers it instead. */
    private fun coveredNow(): Int {
        val root = window ?: return 0
        if (!hasFocus()) return 0
        getLocationInWindow(place)
        return coveredByKeyboard(
            top = place[1],
            height = height + (room?.hidden ?: 0),
            window = root.height,
            keyboard = keyboard,
            least = (LEAST_PAGE_DP * resources.displayMetrics.density).toInt(),
        )
    }

    /**
     * Takes [height] off the page's foot. The engine does not make room by
     * itself: it has to be told how much of the change is the keyboard, so
     * that the site keeps its layout and only what is seen of it shrinks.
     */
    private fun cover(height: Int) {
        if (height == covered) return
        val more = height > covered
        covered = height
        tellBarRoom()
        if (page.isOpen) {
            page.keyboardCovers(height)
            // Its own look for the field ends before slow keys have come up.
            if (more) page.showFocusedField()
        }
        requestLayout()
    }

    /**
     * Moves the view to another place in the window with [work]. The page keeps
     * its focus meanwhile: one that loses it is not allowed the whole display.
     */
    fun keepingFocus(work: () -> Unit) {
        val focused = isFocused
        moving = true
        work()
        if (focused) requestFocus()
        moving = false
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        if (moving) return
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        // From one page to the other in a split the keyboard stays, and says nothing.
        if (keyboard > 0) main.post { keyboardMoved() }
    }

    // Size

    /**
     * The engine draws anew for every size it is given and holds the app up
     * until it has. A keyboard sliding in would ask that of every frame, so
     * the page changes once: it stays as tall as it was until the view has
     * come to rest, cut off below, and grows to its full height at once.
     */
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val width = right - left
        // What the page is laid out for: the view and what the bar hides of it.
        // Dp round differently on the way here, so a pixel or two is no change.
        val tall = bottom - top + (room?.hidden ?: 0)
        val height = if (room != null && abs(tall - pageHeight) <= 2) pageHeight else tall
        if (width != pageWidth || pageHeight == 0) {
            pageWidth = width
            pageHeight = height
            fullHeight = height
        }
        fullHeight = maxOf(fullHeight, height)
        if (height > pageHeight) pageHeight = fullHeight
        main.removeCallbacks(settle)
        if (height != pageHeight) main.postDelayed(settle, SETTLE_MS)
        if (changed && keyboard > 0) main.post { keyboardMoved() }
        val shown = (pageHeight - covered).coerceAtLeast(1)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(shown, MeasureSpec.EXACTLY),
            )
            child.layout(0, 0, width, shown)
        }
    }

    /**
     * How much of the page the bar hides at its foot right now, in pixels, and
     * how much it can. Null: the page ends where the view does.
     *
     * The page is as tall as with the bar folded all along, and its foot lies
     * behind an open bar. A page that changed its height with the bar would be
     * laid out anew each time: its last picture stretched to the new size until
     * the next one, and what stands in the middle of the screen moved, and the
     * page with it. The engine knows bars like this one and keeps what a site
     * pins to the bottom above it.
     */
    data class BarRoom(val hidden: Int, val travel: Int) {
        /** The engine's own measure: 0 with the bar open, minus its travel once it is folded. */
        val clipping: Int get() = hidden.coerceIn(0, travel) - travel
    }

    var barRoom: BarRoom? = null
        set(value) {
            if (field == value) return
            field = value
            tellBarRoom()
            requestLayout()
        }

    /**
     * The page has the whole display, for a video: no bar is over it. It takes
     * its new size at once, and does not remember the display's height after.
     */
    var fillsDisplay = false
        set(value) {
            if (field == value) return
            field = value
            pageHeight = 0
            tellBarRoom()
            requestLayout()
        }

    private val room: BarRoom? get() = barRoom?.takeIf { !fillsDisplay }

    private var toldTravel = 0
    private var toldClipping = 0

    private fun tellBarRoom() {
        // The keyboard stands over the bar: nothing of the page is behind it then.
        val room = room?.takeIf { covered == 0 }
        val travel = room?.travel ?: 0
        if (travel != toldTravel) {
            toldTravel = travel
            setDynamicToolbarMaxHeight(travel)
        }
        val clipping = room?.clipping ?: 0
        if (clipping != toldClipping) {
            toldClipping = clipping
            setVerticalClipping(clipping)
        }
    }

    // Picture

    /** The page as it is on screen right now, or null while it has drawn nothing. */
    fun picture(width: Int = this.width, height: Int = this.height): Bitmap? {
        val texture = texture(this) ?: return null
        if (!texture.isAvailable || width <= 0 || height <= 0) return null
        // Between two sizes the page reaches further down than the view.
        val whole = height * texture.height / this.height.coerceAtLeast(1)
        return runCatching {
            if (covered > 0 && whole in 1 until height) {
                // Shorter for the keyboard: it keeps its shape, with its ground below.
                val seen = texture.getBitmap(width, whole) ?: return null
                return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(ground)
                    Canvas(it).drawBitmap(seen, 0f, 0f, null)
                }
            }
            val picture = texture.getBitmap(width, maxOf(whole, height)) ?: return null
            if (whole > height) Bitmap.createBitmap(picture, 0, 0, width, height) else picture
        }.getOrNull()
    }

    /**
     * GeckoView takes every picture that reaches the texture for a new surface
     * and connects the page to it anew, while the main thread waits. Here it
     * hears only of surfaces that did change, and a texture no page draws to
     * any more gives its memory back at once.
     */
    private class SurfaceNews(private val engine: TextureView.SurfaceTextureListener) :
        TextureView.SurfaceTextureListener by engine {
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            engine.onSurfaceTextureDestroyed(surface)
            return true
        }
    }

    private fun texture(group: ViewGroup): TextureView? {
        for (i in 0 until group.childCount) {
            val child: View = group.getChildAt(i)
            if (child is TextureView) return child
            if (child is ViewGroup) texture(child)?.let { return it }
        }
        return null
    }

    /** Runs [done] once the page has drawn at the size and in the state it has now. */
    fun onceDrawn(done: () -> Unit) {
        // The engine answers a script only after what came before it.
        evaluateJavascript("1") {
            if (painted) {
                framesLater(done)
            } else {
                // A document can be loaded before any of it is drawn, and an
                // empty one never says that it is.
                var waiting = true
                val go = Runnable {
                    if (waiting) framesLater(done)
                    waiting = false
                }
                oncePainted += go
                main.postDelayed(go, PAINT_MS)
            }
        }
    }

    /** Two frames after the engine is done, its picture is on the texture. */
    private fun framesLater(done: () -> Unit) {
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            private var frames = 0
            override fun onPreDraw(): Boolean {
                if (++frames >= 3) {
                    viewTreeObserver.removeOnPreDrawListener(this)
                    done()
                } else {
                    postInvalidateOnAnimation()
                }
                return true
            }
        }
        viewTreeObserver.addOnPreDrawListener(listener)
        postInvalidateOnAnimation()
    }

    /** Ends the page: its sound, its timers and its session. */
    open fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        while (beforeOpen.isNotEmpty()) beforeOpen.removeFirst().dropped()
        oncePainted.clear()
        page.pageDispatcher.unregisterUiThreadListener(listener, *EVENTS)
        page.navigationDelegate = null
        page.contentDelegate = null
        page.historyDelegate = null
        page.promptDelegate = null
        page.permissionDelegate = null
        client = NoClient
        Extensions.detach(this)
        releaseSession()
        if (!page.isOpen) return
        // Going to rest, it says where it was one last time; then it may go.
        page.stop()
        page.setRunning(false)
        main.postDelayed({
            page.progressDelegate = null
            onStateChanged = null
            if (page.isOpen) page.close()
        }, LAST_STATE_MS)
    }

    internal companion object {
        private val main = Handler(Looper.getMainLooper())
        private val EVENTS = arrayOf("Tara:Bridge", "Tara:Request", "Tara:Cosmetics", "Tara:WindowAsked")
        private const val BLANK = "about:blank"

        /** Every followed link's address, private pages apart. */
        val visitedLinks = HashSet<String>()
        private const val COMMIT_WAIT_MS = 150L
        private const val SURFACE_MS = 300L
        private const val PLACE_MS = 100L
        private const val PAINT_MS = 2_000L
        private val SCALED = Regex(""" — Scaled \(\d+%\)$""")

        /** Longer than two frames lie apart, shorter than anyone waits. */
        private const val SETTLE_MS = 120L
        private const val LAST_STATE_MS = 600L

        /** As long as the system's keyboard takes to come up. */
        private const val KEYBOARD_MS = 300L
        private const val LEAST_PAGE_DP = 48

        private object NoClient : PageClient

        private val pagesIn = WeakHashMap<View, LinkedHashSet<PageView>>()

        /**
         * GeckoView listens for the keyboard on the window itself, one page at
         * a time: the last to arrive would be the only one to hear of it, and
         * none once that one leaves. Every page in the window hears it here.
         */
        private fun listenForKeyboard(root: View) = root.setOnApplyWindowInsetsListener { target, insets ->
            val keyboard = keyboardHeight(WindowInsetsCompat.toWindowInsetsCompat(insets, target))
            pagesIn[root]?.toList()?.forEach { it.keyboardChanged(keyboard) }
            target.onApplyWindowInsets(insets)
        }

        private fun keyboardHeight(insets: WindowInsetsCompat) = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom

        fun newSession(dataContext: String?, inPrivateMode: Boolean): GeckoSession = GeckoSession(
            GeckoSessionSettings.Builder()
                .contextId(dataContext)
                .usePrivateMode(inPrivateMode)
                .suspendMediaWhenInactive(false)
                .allowJavascript(true)
                .build(),
        )

        /** A list the app saved, or null for anything else, a file of an older version too. */
        fun readState(saved: String): GeckoSession.SessionState? = runCatching { usableState(saved) }.getOrNull()

        private fun usableState(saved: String): GeckoSession.SessionState? {
            val json = JSONObject(saved)
            val state = GeckoSession.SessionState.fromString(saved)?.takeUnless(::isBlank) ?: return null
            // What was typed on an earlier page can linger here. The engine then
            // takes the scroll position for that page's too and drops both.
            val typedOn = json.optJSONObject("formdata")?.optString("url").orEmpty()
            if (typedOn.isEmpty() || typedOn == state[state.currentIndex].uri) return state
            json.remove("formdata")
            return GeckoSession.SessionState.fromString(json.toString())
        }

        /** The address a saved list is at. */
        fun addressIn(saved: String): String? = readState(saved)?.let { it[it.currentIndex].uri }

        private fun isBlank(list: GeckoSession.SessionState): Boolean =
            list.getOrNull(list.currentIndex)?.uri.let { it.isNullOrEmpty() || it == BLANK }
    }
}

/** The few threads the blocker and the element rules run on. */
internal object PageWork {
    private val threads = Executors.newFixedThreadPool(3) { work ->
        Thread(work, "page-work").apply { isDaemon = true }
    }

    fun run(work: () -> Unit) = threads.execute(work)
}

/**
 * How much of a page's foot lies behind the keyboard, all in the window's
 * pixels. [least] of the page always stays: a split's lower page can lie
 * behind the keys as a whole, and the engine draws nothing without a height.
 */
internal fun coveredByKeyboard(top: Int, height: Int, window: Int, keyboard: Int, least: Int): Int {
    if (keyboard <= 0) return 0
    return (top + height - (window - keyboard)).coerceIn(0, (height - least).coerceAtLeast(0))
}
