package de.kjell.zencompanion.ui.browser

import android.os.SystemClock
import de.kjell.zencompanion.engine.PageView
import java.net.URI
import java.util.WeakHashMap

/**
 * Popups and redirects a page makes on its own, without a tap: a page may
 * still open windows and send you elsewhere when you ask it to. Both are
 * stopped here, each with a notice that can open the address anyway.
 *
 * iOS port: `PopupBlocking.swift` in `Browser/PopupBlocking.swift`.
 */
internal object PopupBlocking {
    /** A touch this recent is what the page is answering. Generous: a sign-in
     *  button may wait on the network before it redirects. */
    const val TOUCH_WINDOW = 5_000L

    /** A page just loaded may still be finishing its own redirect (a link
     *  shortener, a sign-in hand-off). */
    const val SETTLE_TIME = 3_000L

    /** How long a reported `window.open` counts for the window it opens. */
    const val POPUP_OPEN_WINDOW = 1_000L

    /** The notice's button, for a navigation the reader can still allow. */
    const val OPEN_ANYWAY = "Open anyway"

    /**
     * A new window from a script, to another site, that isn't sized like a
     * sign-in or payment window. A tapped link, a window on the page's own
     * site, a sized window and a blank window all open.
     */
    fun blocksPopup(linkTapped: Boolean, fromUrl: String?, toUrl: String?, sized: Boolean): Boolean {
        if (linkTapped || sized) return false
        val target = hostOf(toUrl) ?: return false
        val page = hostOf(fromUrl) ?: return false
        return !isSameSite(page, target)
    }

    /**
     * What becomes of a window the page asked for: keep it,
     * block it with the notice that opens it anyway, or drop it without one.
     *
     * A window the page reported through `window.open` follows the same rule
     * as everywhere else, tap or no tap: a tapped link, a sized window and a
     * same-site or blank window open, and a cross-site script popup is
     * blocked. A window with no report at all is one the reader's own tap
     * opened (a typed `target=_blank` anchor makes no report), so it opens; an
     * unreported window the page opened on its own has no address to name, so
     * it is dropped as before.
     */
    fun windowDecision(
        isUserGesture: Boolean,
        linkTapped: Boolean,
        reported: Boolean,
        fromUrl: String?,
        toUrl: String?,
        sized: Boolean,
    ): PopupWindowDecision {
        if (!reported) return if (isUserGesture) PopupWindowDecision.OPEN else PopupWindowDecision.DROP
        return if (blocksPopup(
                linkTapped = isUserGesture && linkTapped,
                fromUrl = fromUrl,
                toUrl = toUrl,
                sized = sized,
            )
        ) {
            PopupWindowDecision.BLOCK
        } else {
            PopupWindowDecision.OPEN
        }
    }

    /**
     * A page that, once loaded and with no touch, sends the tab to another
     * site. Loading, the app's own loads, a recent touch and the same site all
     * go through.
     */
    fun blocksRedirect(
        fromUrl: String?,
        toUrl: String?,
        navigationInFlight: Boolean,
        pageFinishedAt: Long,
        lastTouchAt: Long,
        appLoadAt: Long,
        now: Long,
    ): Boolean {
        if (navigationInFlight) return false
        if (pageFinishedAt <= 0L || now - pageFinishedAt <= SETTLE_TIME) return false
        if (lastTouchAt > 0L && now - lastTouchAt <= TOUCH_WINDOW) return false
        if (appLoadAt > 0L && now - appLoadAt <= TOUCH_WINDOW) return false
        val target = hostOf(toUrl) ?: return false
        val page = hostOf(fromUrl) ?: return false
        return !isSameSite(page, target)
    }

    /** The notice for a blocked popup, named by the site it would open. */
    fun popupBlockedMessage(url: String): String = "Popup blocked · ${siteName(url)}"

    /** The notice for a blocked redirect, named by the site it would open. */
    fun redirectBlockedMessage(url: String): String = "Redirect blocked · ${siteName(url)}"

    /** The address's host, or null for a blank address or one without a host. */
    fun hostOf(url: String?): String? {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // A real parser, so a blank window (`about:blank`) has no host and so
        // can never be a cross-site target.
        val host = runCatching { URI(raw).host }.getOrNull() ?: return null
        return host.lowercase().takeIf { it.isNotEmpty() }
    }

    /** The site as a notice names it: its host without the "www." prefix. */
    fun siteName(url: String): String = hostOf(url)?.removePrefix("www.") ?: url

    /**
     * Whether a tapped link opened the window `window.open` reported: a popup
     * a page rides on a tap. With no report at all the tap opened its own
     * window, and that window opens. A report without an address is a window
     * of unknown origin: a tap can never be shown to be that one. The
     * fragment is ignored, since a tap on `#section` opens the same page.
     */
    fun tapOpens(target: String?, tapped: String?): Boolean {
        if (target == null) return true
        if (tapped.isNullOrBlank()) return false
        return withoutFragment(target) == withoutFragment(tapped)
    }

    /**
     * Whether two hosts belong to the same site, for the popup and redirect
     * rules. Same shortcut as the blocking list's own rule: the last two
     * labels, or three under a two-letter country domain with a generic
     * second-level label such as `co` in `co.uk`. An address has no site
     * labels to share: the whole address is compared.
     */
    fun isSameSite(a: String, b: String): Boolean = siteOf(a) == siteOf(b)

    private val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    private val genericSecondLevelLabels = setOf(
        "co", "com", "org", "net", "ac", "gov", "edu", "or", "ne", "go", "mil", "gob", "nom", "sch",
    )

    private val countrySecondLevelSuffixes = setOf("id.au", "asn.au")

    private fun siteOf(host: String): String {
        // A trailing dot is the DNS root: `www.example.com.` is `www.example.com`.
        val name = host.trimEnd('.')
        // An address has no labels to share with another: `192.168.0.1` and
        // `10.0.0.1` stay apart, as do two IPv6 addresses (whose host keeps
        // its colons, with or without brackets).
        if (name.isEmpty() || ':' in name || ipv4.matches(name)) return name
        val labels = name.split('.')
        if (labels.size <= 2) return name
        val countryDomain = labels.last().length == 2
        val genericSecondLevel = labels[labels.size - 2] in genericSecondLevelLabels
        val completeSuffix = labels.takeLast(2).joinToString(".") in countrySecondLevelSuffixes
        val keep = if ((countryDomain && genericSecondLevel) || completeSuffix) 3 else 2
        return labels.takeLast(keep).joinToString(".")
    }

    /** The address without its fragment, in one shape for comparing. */
    private fun withoutFragment(url: String): String {
        val uri = runCatching { URI(url.trim()) }.getOrNull()
        if (uri == null || !uri.isAbsolute || uri.host == null) return url.trim().substringBefore('#')
        return buildString {
            append(uri.scheme.lowercase()).append("://")
            uri.rawUserInfo?.let { append(it).append('@') }
            append(uri.host.lowercase())
            if (uri.port != -1) append(':').append(uri.port)
            append(uri.rawPath.orEmpty())
            uri.rawQuery?.let { append('?').append(it) }
        }
    }

    /**
     * Whether `window.open`'s features ask for a window of its own size: an
     * OAuth or payment popup a button opens, which always opens.
     */
    fun sizedFeatures(features: String?): Boolean = features
        // Browsers separate features with commas or spaces alike, and may pad
        // the `=`: `toolbar=no width=600 height=400` asks for a size too.
        ?.replace(Regex("""\s*=\s*"""), "=")
        ?.split(',', ' ', '\t', '\n', '\r', ';')
        ?.any { part ->
            val name = part.substringBefore('=').trim().lowercase()
            name in sizeFeatures
        } == true

    /** `innerWidth` and `innerHeight` are the older spellings of a size. */
    private val sizeFeatures = setOf("width", "height", "innerwidth", "innerheight")
}

/** What a window a page asked for becomes: a page, a blocked notice, or nothing. */
internal enum class PopupWindowDecision { OPEN, BLOCK, DROP }

/**
 * One `window.open` call: its address, whether it asked for a size, and when
 * it was made. Immutable, so the caller reads a consistent set of values.
 */
internal class PopupWindowReport(
    val url: String?,
    val sized: Boolean,
    val openedAt: Long,
    val mainFrame: Boolean,
)

/**
 * The page's last `window.open`, as [POPUP_WINDOW_SCRIPT] reports it just
 * before the window is created, and the link the reader tapped before it. Both
 * arrive ahead of the window itself, so what is from the last second is this
 * window's. Main thread only.
 */
internal class PopupWindowBridge {
    private var report: PopupWindowReport? = null
    private var link: String? = null
    private var tappedAt = 0L
    private var mainFrameTap = true

    fun opening(url: String?, features: String?, now: Long = SystemClock.uptimeMillis(), mainFrame: Boolean = true) {
        report = PopupWindowReport(
            url = url?.trim()?.takeIf { it.isNotEmpty() },
            sized = PopupBlocking.sizedFeatures(features),
            openedAt = now,
            mainFrame = mainFrame,
        )
    }

    /**
     * A trusted click in the page: the address of the link under it, or empty
     * beside one. A link in a frame still counts for a web popup's own
     * decision; app offers use only the main frame (see [mainFrameTappedLink]).
     */
    fun tapped(url: String?, now: Long = SystemClock.uptimeMillis(), mainFrame: Boolean = true) {
        link = url?.trim()?.takeIf { it.isNotEmpty() }
        tappedAt = now
        mainFrameTap = mainFrame
    }

    /** The link whose tap the page is answering right now, or null. */
    fun tappedLink(now: Long): String? = link?.takeIf { now - tappedAt in 0..PopupBlocking.POPUP_OPEN_WINDOW }

    /** The link tapped in the main frame right now, or null. */
    fun mainFrameTappedLink(now: Long): String? =
        tappedLink(now)?.takeIf { mainFrameTap }

    /** When the reader last made a trusted click in the page, if recent. */
    fun recentTapAt(now: Long): Long? =
        tappedAt.takeIf { it > 0L && now - it in 0..PopupBlocking.POPUP_OPEN_WINDOW }

    /** When the reader last made a trusted click in the main page, if recent. */
    fun mainFrameTapAt(now: Long): Long? = recentTapAt(now)?.takeIf { mainFrameTap }

    /**
     * The report for the window opening now, and clears it: the window's
     * first decision consumes it, so a later window can't inherit an old
     * report. Null when there is none, or when it is not fresh.
     */
    fun take(now: Long): PopupWindowReport? {
        val fresh = report ?: return null
        report = null
        return fresh.takeIf { now - it.openedAt in 0..PopupBlocking.POPUP_OPEN_WINDOW }
    }
}

/**
 * Wraps `window.open` once per document, so a popup's address and features
 * reach the code that decides whether to keep it, and says which link a tap
 * was on. Runs at document start.
 */
internal val POPUP_WINDOW_SCRIPT = """
    (function () {
      if (window.__zenPopupGuarded) return;
      window.__zenPopupGuarded = true;
      window.addEventListener('click', function (event) {
        if (!event.isTrusted) return;
        var link = '';
        try {
          var path = event.composedPath();
          for (var i = 0; i < path.length; i++) {
            if (path[i].matches && path[i].matches('a[href], area[href]')) {
              var href = path[i].href;
              // A link inside an SVG picture keeps its address one level deeper.
              link = typeof href === 'string' ? href : new URL(href.baseVal, document.baseURI).href;
              break;
            }
          }
        } catch (e) {}
        try { ZenPopup.tapped(link); } catch (e) {}
      }, true);
      var open = window.open;
      if (typeof open !== 'function') return;
      window.open = function (url, name, features) {
        try {
          var target = '';
          if (url !== undefined && url !== null && String(url) !== '') {
            try { target = new URL(String(url), document.baseURI).href; }
            catch (e) { target = String(url); }
          }
          ZenPopup.opening(
            target,
            features === undefined || features === null ? '' : String(features)
          );
        } catch (e) {}
        return open.apply(window, arguments);
      };
    })()
""".trimIndent()

/**
 * When the app itself last sent a page somewhere (the address bar, a synced
 * tab, an allowed redirect): a redirect right after it is never the page's own.
 * Keyed weakly, so a page that ended takes its entry with it.
 */
internal object AppLoadClock {
    private val loads = WeakHashMap<PageView, Long>()
    private val offers = WeakHashMap<PageView, Long>()

    fun mark(view: PageView) {
        loads[view] = SystemClock.uptimeMillis()
    }

    /** A reader-opened page may offer its app once, without exempting it from redirect blocking. */
    fun markOffer(view: PageView) {
        // An in-place popup loads in this same view right after the tap's offer
        // was consumed at the current millisecond; stay just ahead of it.
        offers[view] = SystemClock.uptimeMillis() + 1L
    }

    /** The app's own load: never a redirect to block. */
    fun at(view: PageView): Long = loads[view] ?: 0L

    /** A recent touch or app load, or the reader opening this page in a new window. */
    fun offerAt(view: PageView): Long = maxOf(at(view), offers[view] ?: 0L)
}
