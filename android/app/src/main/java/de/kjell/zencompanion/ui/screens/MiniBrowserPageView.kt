package de.kjell.zencompanion.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import de.kjell.zencompanion.StoreScreenshots
import de.kjell.zencompanion.BuildConfig
import de.kjell.zencompanion.data.BlockCategory
import de.kjell.zencompanion.data.BrowserSettings
import de.kjell.zencompanion.data.ContentBlocking
import de.kjell.zencompanion.data.ContentBlockingSettings
import de.kjell.zencompanion.data.LinkCleaner
import de.kjell.zencompanion.data.LinkCleaning
import de.kjell.zencompanion.data.ForceDarkSchedule
import de.kjell.zencompanion.data.SitePermission
import de.kjell.zencompanion.data.SitePermissionChoice
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.SitePermissionStore
import de.kjell.zencompanion.data.certificateFingerprint
import de.kjell.zencompanion.data.documentLoadedUnderCertificateException
import de.kjell.zencompanion.engine.Engine
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.engine.PageClient
import de.kjell.zencompanion.engine.PageNavigation
import de.kjell.zencompanion.engine.PagePermissions
import de.kjell.zencompanion.engine.PagePrompts
import de.kjell.zencompanion.engine.PageSelection
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.engine.PendingWindow
import de.kjell.zencompanion.engine.PressedElement
import de.kjell.zencompanion.engine.RequestAnswer
import de.kjell.zencompanion.engine.StartScript
import de.kjell.zencompanion.ui.browser.LinkLift
import de.kjell.zencompanion.ui.browser.LinkSheetPull
import de.kjell.zencompanion.ui.browser.LocalLinkSheet
import de.kjell.zencompanion.ui.browser.LinkLifter
import de.kjell.zencompanion.ui.browser.AppLoadClock
import de.kjell.zencompanion.ui.browser.AppOffer
import de.kjell.zencompanion.ui.browser.BackgroundPlayback
import de.kjell.zencompanion.ui.browser.BrowserDownload
import de.kjell.zencompanion.ui.browser.BrowserPrompt
import de.kjell.zencompanion.ui.browser.ForceDarkScript
import de.kjell.zencompanion.ui.browser.COOKIE_BANNER_CLICK_LISTENER
import de.kjell.zencompanion.ui.browser.COSMETIC_SCRIPT
import de.kjell.zencompanion.ui.browser.CookieBannerClicks
import de.kjell.zencompanion.ui.browser.MEDIA_BACKGROUND_SCRIPT
import de.kjell.zencompanion.ui.browser.MEDIA_BRIDGE_NAME
import de.kjell.zencompanion.ui.browser.MediaBridge
import de.kjell.zencompanion.ui.browser.BrowserPageView
import de.kjell.zencompanion.ui.browser.POPUP_WINDOW_SCRIPT
import de.kjell.zencompanion.ui.browser.PageBlocker
import de.kjell.zencompanion.ui.browser.PAGE_FILE_BRIDGE
import de.kjell.zencompanion.ui.browser.PopupBlocking
import de.kjell.zencompanion.ui.browser.PopupWindowBridge
import de.kjell.zencompanion.ui.browser.PopupWindowDecision
import de.kjell.zencompanion.ui.browser.PrivateBrowsing
import de.kjell.zencompanion.ui.browser.downloadReferrer
import de.kjell.zencompanion.ui.browser.isWebDownload
import de.kjell.zencompanion.ui.browser.sitePermissionsFor
import de.kjell.zencompanion.ui.components.externalAppLabel
import de.kjell.zencompanion.ui.components.nonBrowserApp
import de.kjell.zencompanion.ui.components.nonBrowserAppLabel
import de.kjell.zencompanion.ui.components.openURLInApp
import de.kjell.zencompanion.ui.components.openURLExternally
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.PrivatePageDark
import de.kjell.zencompanion.util.PageTitle
import kotlin.math.abs
import java.util.concurrent.CompletableFuture
import android.view.VelocityTracker
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import java.util.concurrent.TimeUnit
import java.security.cert.X509Certificate
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

/**
 * A page's view with everything that belongs to it, so that it can move to
 * another place on screen without loading again: a link's preview becomes the
 * other half of a split this way. Main thread, except where noted.
 */
internal class MovablePageView {
    var page: BrowserPullRefresh? = null
    private var place: Any? = null
    private var moving = false

    /** The next place that shows the page takes the view over. */
    fun beginMove() {
        moving = page != null
    }

    fun isAt(place: Any): Boolean = !moving && this.place === place

    /**
     * This holder, if its view is on the way and can live in [context]. One
     * made for an Activity that has gone since (the screen turned) ends here:
     * the new place starts afresh, with a holder that owes nothing to it.
     */
    fun movingInto(context: Context): MovablePageView? {
        if (!moving) return null
        if (page?.context === context) return this
        release()
        return null
    }

    /** The view for [place], if one is on its way there. Null: build one. */
    fun moveTo(place: Any): BrowserPullRefresh? {
        this.place = place
        if (!moving) return null
        moving = false
        val moved = page ?: return null
        (moved.parent as? ViewGroup)?.removeView(moved)
        return moved
    }

    /** Stops audio, video and timers, and ends the view. */
    fun release() {
        val web = page?.pageView ?: return
        page = null
        moving = false
        BackgroundPlayback.released(web)
        web.stopLoading()
        web.destroy()
    }

    // What the page was given; it stays right in the new place.
    var consent: ConsentScriptSlot? = null
    val linkCleaner = LinkCleaner { SystemClock.uptimeMillis() }
    val forceDarkSlot = ForceDarkSlot()

    // The callbacks of the place the view is in.
    var isAddressFocused: Boolean = false
    lateinit var onTextInputChange: (TextFieldValue) -> Unit
    lateinit var onPageStarted: () -> Unit
    lateinit var onDocumentCommitted: (loadedUnderCertificateException: Boolean) -> Unit
    lateinit var onLoadFailed: (BrowserPageError, String, String?) -> Unit
    lateinit var onRendererGone: (String?) -> Unit
    lateinit var onLinkUnavailable: () -> Unit
    lateinit var onOpenPopup: (window: PendingWindow, appOffer: AppOffer?, allowAppRedirect: Boolean) -> Unit
    lateinit var onCloseWindow: () -> Unit
    lateinit var onBlockedPopup: (String) -> Unit
    lateinit var onBlockedRedirect: (String) -> Unit
    lateinit var onExternalAppRequested: (appLabel: String?, open: () -> Unit) -> Unit
    lateinit var onHitLongPress: (BrowserHitMenu, androidx.compose.ui.geometry.Offset?, LinkLift?) -> Unit
    var liftsLinks: Boolean = false
    lateinit var onPullRefresh: () -> Unit
    lateinit var onPageViewReleased: (PageView) -> Unit
    var onTouchDown: (() -> Unit)? = null
    lateinit var onDocumentLoaded: (String) -> Unit
    lateinit var onRouteChange: (String) -> Unit
    lateinit var onSiteThemeColorChange: (Color?) -> Unit
    lateinit var onLoadingChange: (Boolean) -> Unit
    lateinit var onCurrentUrlChange: (String) -> Unit
    lateinit var onCanGoBackChange: (Boolean) -> Unit
    lateinit var onCanGoForwardChange: (Boolean) -> Unit
    lateinit var onTitleChange: (String) -> Unit
    lateinit var onPageLoaded: () -> Unit
    lateinit var onPageDrawn: () -> Unit
    lateinit var onProgressChange: (Float) -> Unit
    lateinit var onScrollChange: (scrollY: Int, userDriven: Boolean) -> Unit
    lateinit var onFindResult: (active: Int, total: Int) -> Unit
    lateinit var requests: PageRequests
    var canOfferApps: Boolean = false
    var answerJavaScriptDialogsInline: Boolean = false
    var privateLockId: String? = null
}

@SuppressLint("ClickableViewAccessibility")
@Composable
internal fun MiniBrowserPageView(
    initialUrl: String?,
    /** A private page keeps its data in a jar of its own. */
    privateProfile: String? = null,
    /** What the private tab lock knows this page by: see `PageSession.privateLockId`. */
    privateLockId: String? = null,
    /**
     * The page's site answers, its certificate exceptions among them: a host
     * the reader chose to go past loads instead of stopping at the error.
     */
    certificateExceptions: SitePermissionStore,
    isAddressFocused: Boolean,
    desktopSite: Boolean,
    /** 1.0 = 100%. Page zoom for the page's document. */
    pageZoom: Float,
    /**
     * How much further down the page goes behind the open bar right now, and
     * how much at most. Null in a split, whose panes end above their bars.
     */
    barHidden: Dp? = null,
    barTravel: Dp = 0.dp,
    /** The page's own colour: the pull indicator has to sit on it and contrast. */
    pageThemeColor: Color?,
    /** A new page with nothing in it yet: the fog behind it shows through. */
    emptyPage: Boolean = false,
    /** The back and forward list to come back to, if the page has one. */
    savedHistory: () -> String?,
    /** The `window.open` this page answers, if it is a popup's page. */
    takePopup: () -> PendingWindow?,
    /**
     * A link chosen while the page slept, if one is waiting. It loads after the
     * page's own back/forward list is restored, so it lands on top of that list
     * and Back returns to the page the reader left.
     */
    takeWakeLoad: () -> String? = { null },
    /** The view exists and has not loaded anything yet. */
    onPageViewCreated: (PageView) -> Unit,
    /** The view is about to be destroyed. */
    onPageViewReleased: (PageView) -> Unit,
    /** A tapped new-window link: its window becomes a new page. */
    onOpenPopup: (window: PendingWindow, appOffer: AppOffer?, allowAppRedirect: Boolean) -> Unit,
    /** `window.close()`. */
    onCloseWindow: () -> Unit,
    /** A popup the page tried without a tap, at another site's address. */
    onBlockedPopup: (String) -> Unit,
    /** A cross-site redirect the page tried with no recent tap. */
    onBlockedRedirect: (String) -> Unit,
    /**
     * A tapped link that leaves for another app: the screen asks the reader
     * first. [appLabel] names the app that answers it, or is null when none does.
     */
    onExternalAppRequested: (appLabel: String?, open: () -> Unit) -> Unit,
    /** Long press on a link or an image. */
    /**
     * A long press found something. The second value is where the finger
     * came down, in window pixels, so a link's preview can grow out of it;
     * the third is the link itself, raised off the page (see [liftsLinks]).
     */
    onHitLongPress: (BrowserHitMenu, androidx.compose.ui.geometry.Offset?, LinkLift?) -> Unit,
    /**
     * A link rises off the page while a finger rests on it, for its preview
     * to grow out of. Whoever sets this releases the lift it is handed.
     */
    liftsLinks: Boolean = false,
    onLoadingChange: (Boolean) -> Unit,
    /** The document finished loading. */
    onPageLoaded: () -> Unit,
    /** The main frame finished loading, once per document (automatic translation). */
    onDocumentLoaded: (String) -> Unit = {},
    /** The address changed inside the same document, as a single-page app does. */
    onRouteChange: (String) -> Unit = {},
    /** The new page drew for the first time. */
    onPageDrawn: () -> Unit = {},
    /** The reader pulled the page down: reload it as the bar's button does. */
    onPullRefresh: () -> Unit,
    /** False while something over the page owns the gestures. */
    pullToRefreshEnabled: Boolean,
    onSiteThemeColorChange: (Color?) -> Unit,
    onCurrentUrlChange: (String) -> Unit,
    onCanGoBackChange: (Boolean) -> Unit,
    onCanGoForwardChange: (Boolean) -> Unit,
    onTextInputChange: (TextFieldValue) -> Unit,
    onTitleChange: (String) -> Unit,
    onProgressChange: (Float) -> Unit,
    /** A fresh document started: the chrome comes back and the error panel goes. */
    onPageStarted: () -> Unit,
    /**
     * The main frame has a document of its own now, at first paint or at the
     * end of a load that did not fail. A load that fails before this put
     * nothing in the view: the page before it is still what is on screen.
     */
    onDocumentCommitted: (loadedUnderCertificateException: Boolean) -> Unit = {},
    onLoadFailed: (BrowserPageError, String, String?) -> Unit,
    onRendererGone: (String?) -> Unit,
    /** A link nobody can take: no app handles it, or the page never loaded. */
    onLinkUnavailable: () -> Unit,
    /** What the page asks of the reader or the system. */
    requests: PageRequests,
    /** The page's scroll offset, and whether the reader's own scrolling moved it. */
    onScrollChange: (scrollY: Int, userDriven: Boolean) -> Unit,
    onFindResult: (active: Int, total: Int) -> Unit,
    /** Decides which requests get an empty answer, and counts them. */
    blocker: PageBlocker,
    /** The autoconsent bundle; the script around it follows the switches. */
    consentBundle: String?,
    /** Passed so a change recomposes; the current value is read from [ContentBlocking]. */
    blockingSettings: ContentBlockingSettings,
    /**
     * Bumped to reload after a blocking change. The reload waits until the
     * new switches and script are in place, so it can't load with the old ones.
     */
    blockingReload: Int,
    /** Dark Reader on every page, when [forceDarkSchedule] says. */
    forceDark: Boolean,
    /** Always, or only while the device itself is dark. */
    forceDarkSchedule: ForceDarkSchedule,
    /**
     * Answer a page's JavaScript dialogs with the fallback answer and show
     * none. A preview card does this: a native dialog would cover the card,
     * and the page it belongs to with it.
     */
    answerJavaScriptDialogsInline: Boolean = false,
    canOfferApps: Boolean = true,
    allowPopupAppRedirect: Boolean = false,
    /**
     * A finger came down on the page, observed without consuming: in a split
     * this makes that pane the active half on the very first touch.
     */
    onTouchDown: (() -> Unit)? = null,
    /** Keeps the view, for a page that moves elsewhere on screen as it is. */
    holder: MovablePageView = remember { MovablePageView() },
) {
    // The factory runs once; read the live callbacks instead of the first values.
    // The view may move to another place on screen, so its callbacks live with
    // it and always reach whoever shows it now.
    holder.canOfferApps = canOfferApps
    holder.isAddressFocused = isAddressFocused
    holder.onTextInputChange = onTextInputChange
    holder.onPageStarted = onPageStarted
    holder.onDocumentCommitted = onDocumentCommitted
    holder.onLoadFailed = onLoadFailed
    holder.onRendererGone = onRendererGone
    holder.onLinkUnavailable = onLinkUnavailable
    holder.onOpenPopup = onOpenPopup
    holder.onCloseWindow = onCloseWindow
    holder.onBlockedPopup = onBlockedPopup
    holder.onBlockedRedirect = onBlockedRedirect
    holder.onExternalAppRequested = onExternalAppRequested
    holder.onHitLongPress = onHitLongPress
    holder.liftsLinks = liftsLinks
    holder.onPullRefresh = onPullRefresh
    holder.onPageViewReleased = onPageViewReleased
    holder.onTouchDown = onTouchDown
    holder.onDocumentLoaded = onDocumentLoaded
    holder.onRouteChange = onRouteChange
    holder.onSiteThemeColorChange = onSiteThemeColorChange
    holder.onLoadingChange = onLoadingChange
    holder.onCurrentUrlChange = onCurrentUrlChange
    holder.onCanGoBackChange = onCanGoBackChange
    holder.onCanGoForwardChange = onCanGoForwardChange
    holder.onTitleChange = onTitleChange
    holder.onPageLoaded = onPageLoaded
    holder.onPageDrawn = onPageDrawn
    holder.onProgressChange = onProgressChange
    holder.onScrollChange = onScrollChange
    holder.onFindResult = onFindResult
    holder.requests = requests
    holder.answerJavaScriptDialogsInline = answerJavaScriptDialogsInline
    holder.privateLockId = privateLockId
    val addressFocused by holder::isAddressFocused
    val textInputChange by holder::onTextInputChange
    val onPageStart by holder::onPageStarted
    val documentCommitted by holder::onDocumentCommitted
    val loadFailed by holder::onLoadFailed
    val rendererGone by holder::onRendererGone
    val linkUnavailable by holder::onLinkUnavailable
    val openPopup by holder::onOpenPopup
    val closeWindow by holder::onCloseWindow
    val blockedPopup by holder::onBlockedPopup
    val blockedRedirect by holder::onBlockedRedirect
    val externalAppRequested by holder::onExternalAppRequested
    val hitLongPress by holder::onHitLongPress
    val raisesLinks by holder::liftsLinks
    val pullRefresh by holder::onPullRefresh
    val pageViewReleased by holder::onPageViewReleased
    val touchDown by holder::onTouchDown
    val documentLoaded by holder::onDocumentLoaded
    val routeChange by holder::onRouteChange
    val onSiteThemeColorChange by holder::onSiteThemeColorChange
    val onLoadingChange by holder::onLoadingChange
    val onCurrentUrlChange by holder::onCurrentUrlChange
    val onCanGoBackChange by holder::onCanGoBackChange
    val onCanGoForwardChange by holder::onCanGoForwardChange
    val onTitleChange by holder::onTitleChange
    val onPageLoaded by holder::onPageLoaded
    val onPageDrawn by holder::onPageDrawn
    val onProgressChange by holder::onProgressChange
    val onScrollChange by holder::onScrollChange
    val onFindResult by holder::onFindResult
    val requests by holder::requests
    val answerJavaScriptDialogsInline by holder::answerJavaScriptDialogsInline
    // In the link sheet a pull at the page's top takes the sheet down.
    val sheetPull = LocalLinkSheet.current?.pull
    val consent = remember { holder.consent ?: ConsentScriptSlot(handledReload = blockingReload).also { holder.consent = it } }
    // This place on screen: the view is let go only by the one that has it.
    val place = remember { Any() }
    val linkCleaner = holder.linkCleaner
    // Link cleaning follows tracker blocking: off in Settings, for the page
    // the reader is on, for a host the link leads to, or while the page shows
    // without blocking, the link loads as it is.
    fun cleaningAllowed(pageUrl: String?): (String?) -> Boolean {
        val settings = ContentBlocking.settings.value
        val pageHost = pageUrl?.let(LinkCleaning::host)
        val on = !blocker.showingOriginal && settings.isOn(BlockCategory.TRACKERS, pageHost)
        return { host -> on && settings.isOn(BlockCategory.TRACKERS, host) }
    }
    val forceDarkSlot = holder.forceDarkSlot
    // The app's own night mode, never a private page's forced dark look.
    val deviceIsDark = isSystemInDarkTheme()
    val forceDarkActive = forceDark &&
        (forceDarkSchedule == ForceDarkSchedule.ALWAYS || deviceIsDark || privateProfile != null)
    // What pages hear for `prefers-color-scheme`: dark for the system's dark
    // mode and for private pages (like the chrome), and while force dark mode
    // always applies, so a site with its own dark mode shows it on a light
    // phone. Only the site's own dark look, as on iOS.
    val wantsDarkPages = deviceIsDark || privateProfile != null ||
        (forceDark && forceDarkSchedule == ForceDarkSchedule.ALWAYS)
    val surface = MaterialTheme.colorScheme.surface
    val ground = (pageThemeColor ?: if (privateProfile != null) PrivatePageDark else surface).toArgb()
    // The indicator sits on the page, so it takes the app's own ink and paper.
    val zen = LocalZenColors.current

    // The page itself, inside the platform's pull-to-refresh indicator.
    val barRoom = with(LocalDensity.current) {
        barHidden?.let { PageView.BarRoom(hidden = it.roundToPx(), travel = barTravel.roundToPx()) }
    }
    AndroidView(
        factory = { ctx ->
            holder.moveTo(place)?.let { moved ->
                onPageViewCreated(moved.pageView)
                return@AndroidView moved
            }
            // The address loading right now with a certificate the reader accepted.
            var trustedOnce: String? = null

            // Counts the documents asked for, so an answer that comes late
            // knows whether the reader has gone elsewhere.
            var navigations = 0
            // What the popup and redirect rules need from this document: a
            // load under way, when the last one finished, and the reader's
            // last touch. `null`/zero until they happen.
            var navigationInFlight = false
            // The engine starts a document before it asks whether it may load:
            // the one just started, and how things stood before it.
            var startedUrl: String? = null
            var startedInFlight = false
            var startedOverFinished = false
            var pageFinishedAt = 0L
            var lastTouchAt = 0L
            // Where that touch came down, in window pixels.
            var lastTouchInWindow: androidx.compose.ui.geometry.Offset? = null
            val popupWindows = PopupWindowBridge()
            // The window this page was made to show, if any.
            val popup = takePopup()
            val history = savedHistory()
            // Read before the page loads: what it was showing comes first.
            val wakeLoad = takeWakeLoad()
            // Whether this document has finished: a same-document address change
            // only comes after that, so a load's own history update is no route.
            var documentFinished = false
            // Whether the main-frame load under way reported a failure. One that
            // did put no document in: what the reader sees is the page before it.
            var mainFrameFailed = false
            // The main-frame request that was no plain GET: its answer cannot
            // be asked for again.
            var lastPost: String? = null
            val page = BrowserPullRefresh(ctx)
            val isPrivate = privateProfile != null
            page.onPageTouch = { lastTouchAt = SystemClock.uptimeMillis() }
            privateProfile?.let { PrivateBrowsing.adopt(ctx, it) }
            val pageView = BrowserPageView(ctx, privateProfile)
            // A typed address, a link from another app or a bookmark.
            pageView.addressRewrite = { url -> linkCleaner.cleaned(url, cleaningAllowed(pageView.url)) }
            page.show(pageView)
            var colorReadPending = false
            // The colour at the page's top changes as a header scrolls away;
            // one read per pause in the scrolling is enough.
            val readColorAfterScroll = Runnable {
                colorReadPending = false
                pageView.evaluateJavascript(PAGE_COLOR_SCRIPT) { result ->
                    onSiteThemeColorChange(parseCssColor(result))
                }
            }
            // The page reports its scroll offset, and whether the reader's own
            // scrolling moved it: a back or a forward puts the previous page at
            // its old offset before any finger is on it, and a page's own
            // `scrollTo` is not the reader either. It also says whether this
            // touch may pull the page down.
            pageView.setBridge(SCROLL_BRIDGE_NAME) { method, args, _, _ ->
                if (method == "pull") {
                    page.pageAllowsPull = args.optBoolean(0)
                } else {
                    onScrollChange(args.optInt(0), method == "update")
                    if (!colorReadPending) {
                        colorReadPending = true
                        pageView.postDelayed(readColorAfterScroll, 250)
                    }
                }
            }
            pageView.setBridge(PAGE_FILE_BRIDGE) { method, args, _, _ ->
                holder.requests.pageFiles?.onPageCall(method, args)
            }
            // A popup's address and features, reported just before it opens.
            pageView.setBridge(POPUP_BRIDGE_NAME) { method, args, isTop, _ ->
                if (method == "opening") {
                    popupWindows.opening(args.optString(0), args.optString(1), mainFrame = isTop)
                } else {
                    popupWindows.tapped(args.optString(0), mainFrame = isTop)
                }
            }
            // The page keeps believing it is on screen, so its own player does
            // not pause when the reader leaves the app, and it says whether
            // it still has sound (see BackgroundPlayback).
            val media = MediaBridge(ctx.applicationContext, pageView, isPrivate) { holder.privateLockId }
            pageView.setBridge(MEDIA_BRIDGE_NAME) { _, args, _, _ -> media.onMediaState(args) }
            // What the banner script clicks, so that the page's question about it
            // is answered as well.
            val cookieBannerClicks = CookieBannerClicks { SystemClock.uptimeMillis() }
            pageView.setBridge(COOKIE_BANNER_CLICK_LISTENER) { _, args, _, origin ->
                cookieBannerClicks.reported(args.optString(0), origin)
            }
            pageView.setStartScript("popup", StartScript(POPUP_WINDOW_SCRIPT, listOf(POPUP_BRIDGE_NAME)))
            pageView.setStartScript("cosmetics", StartScript(COSMETIC_SCRIPT, listOf(COSMETIC_BRIDGE_NAME)))
            pageView.setStartScript("passkeys", Engine.passkeyScript(ctx))
            pageView.setStartScript("media", StartScript(MEDIA_BACKGROUND_SCRIPT, listOf(MEDIA_BRIDGE_NAME)))
            pageView.setStartScript(
                "scroll",
                StartScript(SCROLL_BINDING_SCRIPT, listOf(SCROLL_BRIDGE_NAME), topOnly = true),
            )
            // The element rules are asked per document, so a site's own
            // rules and the switches are current without swapping a script.
            pageView.cosmetics = { host, cached -> blocker.cosmeticCSS(host, cached) to blocker.cosmeticRuntime(host) }

            val appOffers = AppOfferWindow()
            fun visiblePage() = holder.canOfferApps && pageView.isShown && pageView.hasWindowFocus()
            fun canOffer(now: Long, loading: Boolean, actionAt: Long = 0L): Boolean =
                visiblePage() &&
                    appOffers.available(now, lastTouchAt, AppLoadClock.offerAt(pageView), loading, actionAt)

            // A link to another app, chosen by a tap. Mail, dialer and messages
            // go at once; every other scheme is named and confirmed first.
            fun openAppNow(uri: Uri) {
                val opened = openURLExternally(ctx, uri) { fallback ->
                    // The app is missing and the link names a page instead: that
                    // page belongs in this tab, not in another browser.
                    AppLoadClock.mark(pageView)
                    pageView.loadUrl(fallback)
                }
                if (!opened) linkUnavailable()
            }
            fun askForApp(uri: Uri) {
                appOffers.consume(SystemClock.uptimeMillis())
                externalAppRequested(externalAppLabel(ctx, uri)) { openAppNow(uri) }
            }
            // A tapped web link to another site whose app is installed (an
            // app link, such as YouTube's): the app takes it at once, or, when
            // the reader asks to be asked, the page loads here and the app is
            // offered in a notice. True when the app took it.
            fun appLinkAction(fromUrl: String?, uri: Uri, hasGesture: Boolean, confirm: Boolean = false): BrowserLinkAction =
                webLinkAction(
                    fromUrl = fromUrl,
                    toUrl = uri.toString(),
                    hasGesture = hasGesture,
                    isMainFrame = true,
                    askBeforeApps = confirm || BrowserSettings.askBeforeOpeningApps(ctx),
                    hasApp = { nonBrowserApp(ctx, uri) != null },
                )
            fun handOffToApp(fromUrl: String?, uri: Uri, tapped: Boolean, inferred: Boolean): Boolean =
                when (appLinkAction(fromUrl, uri, tapped || inferred, confirm = !tapped)) {
                    BrowserLinkAction.OPEN_NOW -> openURLInApp(ctx, uri).also { opened ->
                        if (opened) appOffers.consume(SystemClock.uptimeMillis())
                    }
                    BrowserLinkAction.ASK -> {
                        appOffers.consume(SystemClock.uptimeMillis())
                        externalAppRequested(nonBrowserAppLabel(ctx, uri)) {
                            if (!openURLInApp(ctx, uri)) linkUnavailable()
                        }
                        false
                    }
                    else -> false
                }

            // Tracking parameters, redirect links and AMP viewers come off
            // before the page loads. Decided once per address: first when the
            // page asks to go there, then again only as its request leaves.
            val rewrites = HashMap<String, String?>()
            fun rewriteFor(url: String): String? = linkCleaner.cleaned(url, cleaningAllowed(pageView.url))
            val main = Handler(Looper.getMainLooper())
            // Runs on a background thread for every request the page makes,
            // and on the main thread for one that is settled already.
            pageView.onRequest = onRequest@{ request ->
                val uri = Uri.parse(request.url)
                if (BuildConfig.DEBUG) StoreScreenshots.standIn(request.url)?.let { return@onRequest RequestAnswer.StandIn(it) }
                if (request.isMainFrame) {
                    blocker.shouldBlock(uri, isMainFrame = true, request.type)
                    if (request.isSettled) {
                        rewrites.clear()
                        lastPost = null
                        return@onRequest RequestAnswer.Load
                    }
                    val target = CompletableFuture<String?>()
                    main.post {
                        val prepared = rewrites.containsKey(request.url)
                        val rewrite = rewrites.remove(request.url)
                        rewrites.clear()
                        // A POST can't be replayed, and stays as it is.
                        lastPost = request.url.takeIf { request.method != "GET" }
                        target.complete(
                            when {
                                request.method != "GET" || pageView.isDestroyed -> null
                                prepared -> rewrite
                                else -> rewriteFor(request.url)
                            },
                        )
                    }
                    val rewrite = runCatching { target.get(2, TimeUnit.SECONDS) }.getOrNull()
                    return@onRequest if (rewrite == null) RequestAnswer.Load else RequestAnswer.Redirect(rewrite)
                }
                if (blocker.shouldBlock(uri, isMainFrame = false, request.type)) RequestAnswer.Block else RequestAnswer.Load
            }

            page.setOnRefreshListener {
                // A page that never reports back must not keep the spinner going.
                page.beginRefreshTimeout()
                pullRefresh()
            }
            val prompts = PagePrompts(
                view = pageView,
                answersInline = { answerJavaScriptDialogsInline },
                confirmsItself = {
                    cookieBannerClicks.answersConfirm(ContentBlocking.settings.value.cookieBannerMode, pageView.url)
                },
                httpLogin = { host, proceed, cancel ->
                    requests.httpLogin(BrowserPrompt.HttpLogin(host = host, proceed = proceed, cancel = cancel))
                },
                chooseFiles = { intent, done -> requests.chooseFiles(intent, done) },
            )
            pageView.page.promptDelegate = prompts
            // The system's print screen opens over an activity.
            pageView.activityContextDelegate = GeckoView.ActivityContextDelegate { ctx.activity() }
            pageView.page.permissionDelegate = PagePermissions(
                ctx,
                askPlace = { host, done -> requests.askPermission(listOf(SitePermission.LOCATION), host, done) },
                askNotifications = { host, done ->
                    // A private page leaves no trace, and Android's list of notifications is one.
                    if (isPrivate) {
                        done(null)
                    } else {
                        requests.askPermission(listOf(SitePermission.NOTIFICATIONS), host) { granted ->
                            val blocked = SitePermissions.choice(SitePermission.NOTIFICATIONS, host) == SitePermissionChoice.BLOCK
                            done(granted.takeIf { granted || blocked })
                        }
                    }
                },
                askMedia = { host, camera, microphone, done ->
                    requests.askPermission(sitePermissionsFor(camera, microphone), host, done)
                },
            )
            ctx.activity()?.let { pageView.page.selectionActionDelegate = PageSelection(it, pageView) }

            var linkLifter: LinkLifter? = null
            fun longPressed(link: String?, image: String?) {
                // A link under the finger opens the link menu: the peek card
                // when previews are on, the plain link actions when they are
                // off. An image link carries link and image together, whatever
                // the previews setting: the menu never changes, only which of
                // its actions can act.
                val menu = longPressMenu(link, image) ?: return
                hitLongPress(menu, lastTouchInWindow, linkLifter?.take(link ?: image))
            }
            linkLifter = LinkLifter(pageView) { url -> longPressed(url, null) }

            fun reportCanGo() {
                onCanGoBackChange(pageView.canGoBack())
                onCanGoForwardChange(pageView.canGoForward())
            }

            val fullscreenPage = object : FullscreenPage {
                override fun takeOut(): View = pageView.also {
                    page.lend()
                    it.fillsDisplay = true
                }

                override fun putBack() {
                    pageView.fillsDisplay = false
                    if (!pageView.isDestroyed) page.show(pageView)
                }

                override fun move(work: () -> Unit) = pageView.keepingFocus(work)

                override fun leave() = pageView.page.exitFullScreen()
            }

            pageView.apply {
                // Password managers fill the page through the system's autofill.
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
                setOnTouchListener { view, event ->
                    linkLifter?.onTouch(event, enabled = raisesLinks)
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        // The page is answering this touch for a few seconds after it.
                        lastTouchAt = SystemClock.uptimeMillis()
                        val origin = IntArray(2)
                        view.getLocationInWindow(origin)
                        lastTouchInWindow = androidx.compose.ui.geometry.Offset(
                            origin[0] + event.x,
                            origin[1] + event.y,
                        )
                        touchDown?.invoke()
                    }
                    false
                }
                // The press answers with one buzz of its own (the caller's).
                isHapticFeedbackEnabled = false
                client = object : PageClient {
                    override fun onPageStarted(url: String) {
                        // A press still resting was asked about the document before
                        // this one: its link no longer counts.
                        linkLifter?.cancel()
                        // Its server redirects are part of reaching this page.
                        startedInFlight = navigationInFlight
                        startedOverFinished = documentFinished
                        startedUrl = url
                        navigations++
                        navigationInFlight = true
                        // A new document has not finished, and cannot be a route.
                        documentFinished = false
                        mainFrameFailed = false
                        // A new document cannot still be reading the old one's file.
                        requests.closePageFiles()
                        // A click from the page before this document is gone.
                        cookieBannerClicks.forget()
                        // Back and forward can skip the main-frame request.
                        blocker.pageStarted(url, isReload = false)
                        // Leaving the page shown as the original: the next
                        // document gets the script that one skipped.
                        consent.sync(pageView, blocker, consentBundle)
                        // A failed load reports its error after this, so the
                        // new page always starts without the old panel.
                        onPageStart()
                        onLoadingChange(true)
                        onCurrentUrlChange(url)
                        reportCanGo()
                    }

                    override fun onDocumentCommitted(url: String) {
                        pageView.documentCommitted(url)
                        linkCleaner.pageCommitted(url)
                        trustedOnce = null
                        onCurrentUrlChange(url)
                        // The page's own certificate decides: a reload the engine
                        // lets through again raises no error to go by.
                        documentCommitted(documentUsesCertificateException(pageView, url, certificateExceptions))
                    }

                    override fun onFirstPaint() = onPageDrawn()

                    override fun onPageFinished(url: String) {
                        // A page just loaded may still finish its own redirect.
                        if (navigationInFlight) pageFinishedAt = SystemClock.uptimeMillis()
                        navigationInFlight = false
                        // However the load ended, the pull's indicator is done.
                        page.finishRefresh()
                        onLoadingChange(false)
                        if (url.isNotEmpty() && !mainFrameFailed) {
                            onCurrentUrlChange(url)
                            if (!addressFocused) textInputChange(TextFieldValue(text = addressDisplay(url)))
                        }
                        pageView.title?.let { onTitleChange(it) }
                        reportCanGo()
                        onPageLoaded()
                        // Automatic translation runs once per document. A load
                        // that failed has no document to translate.
                        if (url.isNotEmpty() && !mainFrameFailed && !documentFinished) {
                            documentFinished = true
                            documentLoaded(url)
                        }
                        // The previous page's color stays until this one has its
                        // own: resetting at the start would flash the default
                        // on every reload. A page without a color drops it here.
                        evaluateJavascript(PAGE_COLOR_SCRIPT) { result ->
                            onSiteThemeColorChange(parseCssColor(result))
                        }
                    }

                    override fun onLoadError(url: String, error: WebRequestError, certificate: X509Certificate?) {
                        // A failed load is no load to wait for, and it put no
                        // document in either: what the view still shows is the
                        // page before it, which then keeps its own state.
                        navigationInFlight = false
                        mainFrameFailed = true
                        page.finishRefresh()
                        val host = pageHost(url)
                        if (error.code == WebRequestError.ERROR_SECURITY_BAD_CERT && host != null && certificate != null) {
                            val fingerprint = certificateFingerprint(certificate.encoded)
                            // A host the reader chose to go past loads with their
                            // own answer, but only while it presents the
                            // certificate they accepted.
                            if (certificateExceptions.isCertificateTrusted(host, fingerprint) && trustedOnce != url) {
                                trustedOnce = url
                                val asked = navigations
                                Engine.trustCertificate(url, dataContext, certificate) {
                                    if (!isDestroyed && navigations == asked) loadUrl(url)
                                }
                                return
                            }
                            // The insecure page is about to show: keep the certificate
                            // it presented, so accepting it stores that one and not
                            // another the same host might serve later.
                            certificateExceptions.rememberPresentedCertificate(host, fingerprint)
                        }
                        trustedOnce = null
                        val kind = pageErrorFor(
                            errorCode = error.code,
                            isOnline = hasValidatedNetwork(ctx.getSystemService(ConnectivityManager::class.java)),
                        ) ?: return
                        loadFailed(kind, url, pageView.url)
                    }

                    // Without a new page the reader would sit before a dead one.
                    override fun onCrashed(url: String?) {
                        page.finishRefresh()
                        rendererGone(url)
                    }

                    // Single-page apps change the URL without a page load.
                    override fun onRouteChanged(url: String) {
                        onCurrentUrlChange(url)
                        if (!addressFocused) textInputChange(TextFieldValue(text = addressDisplay(url)))
                        // A new view inside the same document may show a different
                        // header: read the colour now and once more after it has
                        // drawn, as the iOS driver does on an address change.
                        // A page still loading has no colour yet: the stored one
                        // stays rather than flashing the default.
                        val readColor = {
                            evaluateJavascript(PAGE_COLOR_SCRIPT) { result ->
                                parseCssColor(result)?.let(onSiteThemeColorChange)
                            }
                        }
                        readColor()
                        postDelayed(readColor, 350)
                        reportCanGo()
                        // A new view inside the same document: the document
                        // already finished, so this is a route, not a load.
                        if (documentFinished) routeChange(url)
                    }

                    override fun onHistoryChanged() = reportCanGo()

                    override fun onNavigation(navigation: PageNavigation): Boolean {
                        val started = navigation.isMainFrame && navigation.url == startedUrl
                        val inFlight = if (started) startedInFlight else navigationInFlight
                        if (navigation.isMainFrame) startedUrl = null
                        val taken = takes(navigation, inFlight)
                        // It never loads: the page shown is still the one it was.
                        if (taken && started) {
                            navigationInFlight = inFlight
                            documentFinished = startedOverFinished
                        }
                        return taken
                    }

                    private fun takes(navigation: PageNavigation, inFlight: Boolean): Boolean {
                        val uri = Uri.parse(navigation.url)
                        val now = SystemClock.uptimeMillis()
                        val trustedTapAt = popupWindows.mainFrameTapAt(now) ?: 0L
                        val trustedLink = popupWindows.mainFrameTappedLink(now)
                        // Gecko also reports a gesture for script buttons. Only a
                        // matching trusted anchor click can skip the question for
                        // a custom scheme, including keyboard and assistive clicks.
                        val direct = navigation.isMainFrame && canOffer(now, loading = false, actionAt = trustedTapAt) &&
                            !navigation.isRedirect && trustedLink == navigation.url
                        val inferred = navigation.isMainFrame && canOffer(now, inFlight || navigation.isRedirect, actionAt = trustedTapAt)
                        val action = browserLinkAction(
                            scheme = uri.scheme,
                            hasGesture = direct,
                            inferred = inferred,
                            isMainFrame = navigation.isMainFrame,
                            askBeforeApps = BrowserSettings.askBeforeOpeningApps(ctx),
                        )
                        when (action) {
                            BrowserLinkAction.OPEN_NOW -> {
                                appOffers.consume(now)
                                openAppNow(uri)
                                return true
                            }
                            BrowserLinkAction.ASK -> {
                                askForApp(uri)
                                return true
                            }
                            BrowserLinkAction.BLOCK -> return true
                            BrowserLinkAction.LOAD_IN_PAGE -> Unit
                        }
                        if (!navigation.isMainFrame) return false
                        val from = pageView.url
                        // Keep the site available when a redirect offers its app.
                        val offerWebApp = inferred && (navigation.isRedirect || navigation.hasGesture ||
                            trustedTapAt > 0L || (lastTouchAt > 0 && now - lastTouchAt < TAP_CHAIN_MS))
                        if (handOffToApp(from, uri, direct, offerWebApp)) return true
                        if (uri.scheme != "http" && uri.scheme != "https") return false
                        // A page sending the tab to another site on its
                        // own, after it has settled and without a touch,
                        // is a redirect the reader didn't ask for.
                        fun blocks(target: String) = !navigation.isRedirect &&
                            !navigation.hasGesture &&
                            PopupBlocking.blocksRedirect(
                                fromUrl = from,
                                toUrl = target,
                                navigationInFlight = inFlight,
                                pageFinishedAt = pageFinishedAt,
                                lastTouchAt = lastTouchAt,
                                appLoadAt = AppLoadClock.at(pageView),
                                now = now,
                            )
                        if (blocks(navigation.url)) {
                            blockedRedirect(navigation.url)
                            return true
                        }
                        val rewrite = rewriteFor(navigation.url)
                        // A redirect link the page followed on its own is
                        // judged by where it leads, as if the page went there.
                        if (rewrite != null && blocks(rewrite)) {
                            linkCleaner.forget()
                            blockedRedirect(rewrite)
                            return true
                        }
                        rewrites.clear()
                        rewrites[navigation.url] = rewrite
                        return false
                    }

                    override fun onProgress(percent: Int) = onProgressChange(percent / 100f)

                    override fun onTitle(title: String) {
                        onTitleChange(title)
                        BackgroundPlayback.titleChanged(pageView)
                    }

                    override fun onNewWindow(window: PendingWindow): Boolean {
                        // The report decides both the address and whether the
                        // window is sized, read from the same `window.open`.
                        // The window's first decision consumes it.
                        val now = SystemClock.uptimeMillis()
                        val report = popupWindows.take(now)
                        val anchor = popupWindows.tappedLink(now)
                        val mainAnchor = popupWindows.mainFrameTappedLink(now)
                        val mainTapAt = popupWindows.mainFrameTapAt(now) ?: 0L
                        val userGesture = window.hasGesture || popupWindows.recentTapAt(now) != null
                        // A tapped link is a window the reader asked for, but
                        // only when the window is that very link: a script that
                        // rides a tap to another address is a popup. A typed
                        // `target=_blank` anchor makes no report, so it opens.
                        // A frame's own matching link still opens its web popup;
                        // app offers stay limited to the main frame.
                        val linkTapped = userGesture && anchor != null &&
                            PopupBlocking.tapOpens(report?.url, anchor)
                        // A sized window is a script's own, a sign-in say, even at the link's address.
                        window.isTappedLink = linkTapped && report?.sized != true
                        val appTapped = userGesture && mainAnchor != null && report?.mainFrame != false
                        val appLinkTapped = appTapped && PopupBlocking.tapOpens(report?.url, mainAnchor)
                        // A popup aimed at another app's scheme goes to that app,
                        // never into a window we cannot render. A mail, dialer or
                        // messages scheme goes at once; anything else is confirmed.
                        val address = window.url?.takeUnless { it == "about:blank" } ?: report?.url ?: mainAnchor.takeIf { appTapped }
                        if (address != null && !loadsInPage(address)) {
                            if (!canOffer(now, loading = false, actionAt = mainTapAt) || report?.mainFrame == false) return false
                            if (!appLinkTapped || address != mainAnchor) {
                                if (report?.mainFrame == true) askForApp(Uri.parse(address))
                                return false
                            }
                            appOffers.consume(now)
                            val uri = Uri.parse(address)
                            val ask = BrowserSettings.askBeforeOpeningApps(ctx)
                            when (browserLinkAction(uri.scheme, hasGesture = true, isMainFrame = true, askBeforeApps = ask)) {
                                BrowserLinkAction.OPEN_NOW -> openAppNow(uri)
                                BrowserLinkAction.ASK -> askForApp(uri)
                                else -> Unit
                            }
                            return false
                        }
                        // A page's own window is not refused for having no
                        // tap: the same-site, sized and blank rules keep it, and
                        // a cross-site popup gets the notice that opens it
                        // anyway instead of vanishing.
                        val target = report?.url
                        when (
                            PopupBlocking.windowDecision(
                                isUserGesture = userGesture,
                                linkTapped = linkTapped,
                                reported = report != null,
                                fromUrl = pageView.url,
                                toUrl = target,
                                sized = report?.sized == true,
                            )
                        ) {
                            PopupWindowDecision.BLOCK -> {
                                if (target != null) blockedPopup(target)
                                return false
                            }
                            PopupWindowDecision.DROP -> return false
                            PopupWindowDecision.OPEN -> Unit
                        }
                        // A tapped `target=_blank` link to an app's site goes to
                        // that app instead of a new window, as in the same tab.
                        // When the reader is asked first, the question goes on
                        // the window's own page: on this one it would sit behind
                        // the page that replaces it.
                        if (canOffer(now, loading = false, actionAt = mainTapAt) && appTapped && appLinkTapped &&
                            mainAnchor != null && sameTabUrl(mainAnchor) != null) {
                            val uri = Uri.parse(mainAnchor)
                            when (appLinkAction(pageView.url, uri, hasGesture = true)) {
                                BrowserLinkAction.ASK -> {
                                    appOffers.consume(now)
                                    openPopup(window, AppOffer(nonBrowserAppLabel(ctx, uri), uri), false)
                                    return true
                                }
                                BrowserLinkAction.OPEN_NOW -> {
                                    // The app has it: no window to open. When it
                                    // cannot take it, the link opens here as usual.
                                    if (openURLInApp(ctx, uri)) {
                                        appOffers.consume(now)
                                        return false
                                    }
                                }
                                else -> Unit
                            }
                        }
                        // A real window: the page keeps its `window.opener`, and a
                        // blank popup can still be given its address afterwards.
                        // Transfer the gesture once. A window that already
                        // received a notice above must not offer a second app.
                        val transfer = (appLinkTapped || report?.mainFrame == true) &&
                            canOffer(now, loading = false, actionAt = mainTapAt)
                        if (transfer) appOffers.consume(now)
                        openPopup(window, null, transfer)
                        return true
                    }

                    override fun onCloseWindow() = closeWindow()

                    override fun onLongPress(pressed: PressedElement) = longPressed(pressed.link, pressed.image)

                    override fun onFullScreen(fullScreen: Boolean) {
                        if (fullScreen) {
                            requests.showFullscreen(fullscreenPage)
                            BackgroundPlayback.fullscreenStarted(pageView)
                        } else {
                            BackgroundPlayback.fullscreenEnded(pageView)
                            requests.hideFullscreen()
                        }
                    }

                    // The page's own downloads ask the reader first; the page's
                    // question queue owns the answer, so it can wait behind the
                    // page's other questions.
                    override fun onDownload(response: WebResponse) {
                        val url = response.uri
                        // An answer to a form, or a file the page made, is only
                        // here once. Everything else is asked for again by the
                        // system's downloader, which outlives the app.
                        val keeps = !isWebDownload(url) || url == lastPost
                        if (!keeps) runCatching { response.body?.close() }
                        navigationInFlight = false
                        page.finishRefresh()
                        requests.askDownload(
                            pageView,
                            BrowserDownload(
                                url = url,
                                userAgent = pageView.userAgent,
                                contentDisposition = response.header("Content-Disposition"),
                                mimeType = response.header("Content-Type")?.substringBefore(';')?.trim(),
                                referer = downloadReferrer(pageView.url, url),
                                dataContext = dataContext,
                                pageUrl = pageView.url,
                                isPrivate = isPrivate,
                                body = response.body.takeIf { keeps },
                            ),
                        )
                    }

                    override fun onFindResult(active: Int, total: Int) = holder.onFindResult(active, total)
                }

                // Before the first load, which happens ahead of `update`: the
                // first document already has the zoom, the dark look and, in
                // desktop mode, the desktop site, so it never loads twice.
                consent.sync(this, blocker, consentBundle)
                forceDarkSlot.sync(this, forceDark, forceDarkActive)
                setPageZoom(pageZoom)
                this.barRoom = barRoom
                setDark(wantsDarkPages)
                setGround(ground)
                setDesktopSite(desktopSite)
                onPageViewCreated(this)
                val loadTarget = formatBrowserInput(initialUrl ?: "")
                if (popup != null) {
                    if (allowPopupAppRedirect) AppLoadClock.markOffer(this)
                    open(popup)
                } else {
                    val restored = history != null && restoreState(history)
                    if (!restored && wakeLoad == null && loadTarget.isNotEmpty()) {
                        if (isWebScheme(Uri.parse(loadTarget).scheme)) {
                            AppLoadClock.mark(this)
                            loadUrl(loadTarget)
                        } else if (!openURLExternally(ctx, Uri.parse(loadTarget))) {
                            // A saved or shared address that names another app's scheme.
                            post { linkUnavailable() }
                        }
                    }
                    // A link chosen while the page slept comes after what it was
                    // showing: one more entry, as an awake loadUrl would leave.
                    wakeLoad?.let(::loadUrl)
                    open()
                }
            }
            holder.page = page
            page
        },
        update = { page ->
            val view = page.pageView
            view.barRoom = barRoom
            // With a sheet or a panel over the page, a pull belongs to that.
            page.isEnabled = pullToRefreshEnabled
            page.sheetPull = sheetPull
            // The indicator sits on the page: its tint follows the page's own
            // colour instead of the app's, so it stays visible on white.
            page.setRefreshColors(
                circle = (pageThemeColor ?: zen.background).toArgb(),
                arrow = pullRefreshTint(pageThemeColor).toArgb(),
            )
            view.setPageZoom(pageZoom)
            view.setDark(wantsDarkPages)
            view.setGround(ground)
            consent.sync(view, blocker, consentBundle)
            forceDarkSlot.sync(view, forceDark, forceDarkActive)
            // Before the reload below, so the page starts with it.
            val desktopChanged = view.setDesktopSite(desktopSite)
            if (blockingReload != consent.handledReload) {
                consent.handledReload = blockingReload
                // A page that came from a cleaned link, now without tracker
                // blocking: the link loads as it was instead.
                val original = linkCleaner.original(view.url, blocker.showingOriginal, cleaningAllowed(view.url))
                if (original != null) {
                    if (blocker.showingOriginal) blocker.restoreOriginal(original)
                    view.loadUrl(original)
                } else {
                    view.reload()
                }
            } else if (desktopChanged) {
                view.reload()
            }
        },
        // An empty new page's view paints nothing: hiding it lets the Nebelwald
        // backdrop behind the browser show edge to edge, not only in the
        // status bar's strip. The moment it loads, the page covers it again.
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = if (emptyPage) 0f else 1f },
        // Stop audio, video and timers when the browser closes.
        onRelease = { page ->
            // A view on its way elsewhere, or there already, is not this
            // place's to end.
            if (holder.isAt(place)) {
                val web = page.pageView
                pageViewReleased(web)
                holder.release()
            }
        },
    )
}

/**
 * The page inside the platform's pull-to-refresh indicator.
 *
 * A page scrolls its content itself and never says whether it can scroll
 * up. The page answers that over the scroll bridge, but only after the touch
 * has started: the layout first asks while it hands the touch down to itself,
 * and the page answers once it has handled the first move, which it may keep
 * for itself. So the down is let through at the top of the document, which is
 * where the layout records the pointer and the offset the pull is measured
 * from; every move after it waits for the page's answer. A move that arrives
 * before the answer is ignored, and the next one after it starts the pull. A
 * pull therefore only refreshes at the document's very top and never inside a
 * map, a chat list or any other element that scrolls on its own.
 */
internal class BrowserPullRefresh(context: Context) : SwipeRefreshLayout(context) {
    lateinit var pageView: PageView
        private set

    /**
     * What the layout pulls. It stays while the page itself is away on the
     * whole display, so the layout never measures it there.
     */
    private val frame = FrameLayout(context).also {
        addView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun show(view: PageView) {
        pageView = view
        (view.parent as? ViewGroup)?.removeView(view)
        frame.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    /** The page leaves for another place on screen, until [show] brings it back. */
    fun lend() = frame.removeView(pageView)

    /** Whether the page allowed the touch under way to pull. It is reset at every touch down. */
    var pageAllowsPull = false

    /** The page's own touch, for the popup and redirect rules. */
    var onPageTouch: (() -> Unit)? = null

    /**
     * Whether the event being intercepted right now is the one that starts a
     * touch. Set only around the call that hands that event to the layout.
     */
    private var interceptingDown = false

    private val endRefresh = Runnable { isRefreshing = false }
    private var circleColor: Int? = null
    private var arrowColor: Int? = null

    init {
        setOnChildScrollUpCallback { _, _ ->
            childCanScrollUp(
                isDownEvent = interceptingDown,
                scrollY = pageView.pageScrollY,
                pageAllowsPull = pageAllowsPull,
            )
        }
    }

    /** A pull started a load: the indicator goes when it ends, or after ten seconds. */
    fun beginRefreshTimeout() {
        removeCallbacks(endRefresh)
        postDelayed(endRefresh, REFRESH_TIMEOUT_MS)
    }

    /** The page finished or failed: nothing is left to wait for. */
    fun finishRefresh() {
        removeCallbacks(endRefresh)
        if (isRefreshing) isRefreshing = false
    }

    fun setRefreshColors(circle: Int, arrow: Int) {
        if (circle == circleColor && arrow == arrowColor) return
        circleColor = circle
        arrowColor = arrow
        setProgressBackgroundColorSchemeColor(circle)
        setColorSchemeColors(arrow)
    }

    /**
     * Set inside the link sheet: there the pull moves the sheet with the finger
     * instead of reloading the page. Measured on the screen, since this view
     * moves along with the sheet.
     */
    var sheetPull: LinkSheetPull? = null
    private var pullsSheet = false
    private var pullStart = Offset.Zero
    private var pulledTo = 0f
    private var pullVelocity: VelocityTracker? = null
    private val pullSlop = ViewConfiguration.get(context).scaledTouchSlop

    private fun trackPull(ev: MotionEvent) {
        val tracker = pullVelocity ?: return
        val onScreen = MotionEvent.obtain(ev)
        onScreen.setLocation(ev.rawX, ev.rawY)
        tracker.addMovement(onScreen)
        onScreen.recycle()
    }

    private fun interceptsForSheet(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pageAllowsPull = false
                onPageTouch?.invoke()
                pullsSheet = false
                pullStart = Offset(ev.rawX, ev.rawY)
                // The sheet around it takes any pull down for its own, also one
                // that scrolls the page back up. Here it asks the page first.
                parent?.requestDisallowInterceptTouchEvent(true)
                pullVelocity?.recycle()
                pullVelocity = VelocityTracker.obtain()
                trackPull(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                trackPull(ev)
                val dy = ev.rawY - pullStart.y
                if (isEnabled && ev.pointerCount == 1 && pageAllowsPull && pageView.pageScrollY == 0 &&
                    dy > pullSlop && dy > abs(ev.rawX - pullStart.x)
                ) {
                    pullsSheet = true
                    pulledTo = ev.rawY
                }
            }
        }
        return pullsSheet
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val sheet = sheetPull
        if (sheet == null || !pullsSheet) return if (sheet == null) super.onTouchEvent(ev) else false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                trackPull(ev)
                sheet.by(ev.rawY - pulledTo)
                pulledTo = ev.rawY
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trackPull(ev)
                pullsSheet = false
                pullVelocity?.computeCurrentVelocity(1000)
                sheet.end(if (ev.actionMasked == MotionEvent.ACTION_UP) pullVelocity?.yVelocity ?: 0f else 0f)
            }
        }
        return true
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (sheetPull != null) return interceptsForSheet(ev)
        // The page has to allow this very touch: a page that allowed the last
        // one says nothing about this one. The reset lands before the layout
        // handles the down, so the answer can only be about the moves.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            pageAllowsPull = false
            interceptingDown = true
            onPageTouch?.invoke()
        }
        return try {
            super.onInterceptTouchEvent(ev)
        } finally {
            // Any other event, a second finger included, waits for the answer.
            interceptingDown = false
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(endRefresh)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val REFRESH_TIMEOUT_MS = 10_000L
    }
}

/**
 * Whether the page inside the pull layout can still scroll up.
 *
 * The layout asks this before it looks at the event itself, and an answer of
 * true drops the touch before the pointer is recorded. [isDownEvent] is the
 * event that starts a touch: the page has not answered yet, so only the document's own position may keep the layout from recording
 * the touch. Every event after it follows the page's permission: a pull starts
 * only at the document's top ([scrollY] is 0) and only when the page allowed
 * the touch.
 */
internal fun childCanScrollUp(
    isDownEvent: Boolean,
    scrollY: Int,
    pageAllowsPull: Boolean,
): Boolean = if (isDownEvent) {
    scrollY > 0
} else {
    !(pageAllowsPull && scrollY == 0)
}

/**
 * The colour at the page's top edge, the way Safari picks its tint:
 * `theme-color` is ignored, since a site's brand colour often has nothing to
 * do with what the page shows. Three points along the top edge are sampled,
 * each walking up to the first element with a solid background; when two
 * agree, that is the colour. Otherwise the body's or the document's own
 * background, else the page's canvas colour, which follows its own
 * `color-scheme`. Every CSS colour form is read through a one-pixel canvas.
 * Null while the page is still loading.
 *
 * iOS port: `MiniBrowserWebDriver.pageColorScript` in `Browser/MiniBrowserWebDriver.swift`.
 */
internal val PAGE_COLOR_SCRIPT = """
    (function() {
        var pixel = document.createElement('canvas');
        pixel.width = 1;
        pixel.height = 1;
        var ctx = pixel.getContext('2d', { willReadFrequently: true });
        function solid(c) {
            if (!c || !ctx) return null;
            ctx.clearRect(0, 0, 1, 1);
            ctx.fillStyle = 'rgba(0, 0, 0, 0)';
            ctx.fillStyle = c;
            ctx.fillRect(0, 0, 1, 1);
            var d = ctx.getImageData(0, 0, 1, 1).data;
            if (d[3] < 230) return null;
            return 'rgb(' + d[0] + ', ' + d[1] + ', ' + d[2] + ')';
        }
        function backgroundOf(el) {
            for (; el && el.nodeType === 1; el = el.parentElement) {
                var c = solid(window.getComputedStyle(el).backgroundColor);
                if (c) return c;
            }
            return null;
        }
        if (!document.body) return null;
        // The engine's own page around a picture: its ground is a pattern without a colour.
        if (document.contentType.indexOf('image/') === 0) return 'rgb(34, 34, 34)';
        var w = window.innerWidth;
        var xs = [w * 0.1, w * 0.5, w * 0.9];
        var seen = {};
        for (var i = 0; i < xs.length; i++) {
            var c = backgroundOf(document.elementFromPoint(xs[i], 1));
            if (c) {
                seen[c] = (seen[c] || 0) + 1;
                if (seen[c] >= 2) return c;
            }
        }
        var page = solid(window.getComputedStyle(document.body).backgroundColor)
            || solid(window.getComputedStyle(document.documentElement).backgroundColor);
        if (page) return page;
        if (document.readyState === 'loading') return null;
        var probe = document.createElement('zc-canvas-probe');
        probe.style.cssText = 'position:absolute!important;width:0!important;height:0!important;'
            + 'background:none!important;background-color:Canvas!important';
        document.documentElement.appendChild(probe);
        var canvas = solid(window.getComputedStyle(probe).backgroundColor);
        probe.remove();
        return canvas;
    })()
""".trimIndent()

/** What one scroll event does to the browser bar. */
internal enum class BarScrollDecision { KEEP, SHOW, HIDE }

/** A bar decision, with the downward travel to carry into the next event. */
internal data class BarScrollStep(val decision: BarScrollDecision, val downRun: Int)

/**
 * The bar's hide-on-scroll rule.
 *
 * Only the reader's own scrolling may tuck the bar away: a back or a forward
 * puts the previous page back at its old offset without a finger, and that
 * move must leave the bar alone. A move without a finger only becomes the new
 * baseline.
 *
 * iOS port: `MiniBrowserBarScroll.decision` in `Browser/MiniBrowserModel.swift`.
 */
internal fun barScrollStep(
    delta: Int,
    scrollY: Int,
    downRun: Int,
    userDriven: Boolean,
): BarScrollStep {
    if (!userDriven) return BarScrollStep(BarScrollDecision.KEEP, 0)
    // A short page, or the top of a long one, always keeps the bar.
    if (scrollY <= 40) return BarScrollStep(BarScrollDecision.SHOW, 0)
    if (delta > 0) {
        val run = downRun + delta
        return if (run > 24 && scrollY > 80) {
            BarScrollStep(BarScrollDecision.HIDE, run)
        } else {
            BarScrollStep(BarScrollDecision.KEEP, run)
        }
    }
    if (delta < -2) return BarScrollStep(BarScrollDecision.SHOW, 0)
    return BarScrollStep(BarScrollDecision.KEEP, downRun)
}

/**
 * The pull-to-refresh spinner's tint over a page of [pageColor]: dark on a
 * light page, light on a dark one, and a mid grey when the page's own colour
 * is not known, so it stays visible on white and on black.
 *
 * iOS port: `MiniBrowserRefresh.spinnerTint(pageIsDark:)` in
 * `Browser/MiniBrowserModel.swift`.
 */
internal fun pullRefreshTint(pageColor: Color?): Color = when {
    pageColor == null -> Color(0.55f, 0.55f, 0.55f)
    pageColor.luminance() < 0.5f -> Color(0.92f, 0.92f, 0.92f)
    else -> Color(0.22f, 0.22f, 0.22f)
}

private const val SCROLL_BRIDGE_NAME = "ZenScroll"
private const val POPUP_BRIDGE_NAME = "ZenPopup"
private const val COSMETIC_BRIDGE_NAME = "ZenCosmetic"

/**
 * Binds the page's scroll offset and its pull permission to the bridge once
 * per document. A pull is allowed only at the document's own top, with no
 * scroller under the finger that scrolls or keeps its overscroll, and no
 * overscroll claimed by the page. A page that takes the finger for itself, a
 * game or a drawing canvas, never pulls either: Chrome and Safari leave it the
 * gesture when its `touch-action` rules out vertical panning or it cancels
 * the touch, so the answer waits until the page has handled the first move.
 */
private const val SCROLL_BINDING_SCRIPT = """
    (function() {
      if (window.__zenScrollBound) return;
      window.__zenScrollBound = true;
      // Only the reader's own gesture may hide the bar. A back or a forward
      // puts the previous page back at its old offset without a finger, and so
      // does a page's own `scrollTo`: those offsets are the baseline instead.
      var active = false;
      var idle = 0;
      // Momentum keeps the page scrolling after the finger lifts. That is still
      // the reader, until the page has been quiet for a moment.
      function keepActive() {
        active = true;
        clearTimeout(idle);
        idle = setTimeout(function() { active = false; }, 150);
      }
      window.addEventListener('scroll', function() {
        var y = Math.round(window.scrollY);
        if (active) {
          keepActive();
          try { ZenScroll.update(y); } catch (e) {}
        } else {
          try { ZenScroll.sync(y); } catch (e) {}
        }
      }, { passive: true });

      function overscrollAllows(style) {
        var value = style.overscrollBehaviorY || style.getPropertyValue('overscroll-behavior-y');
        return value !== 'contain' && value !== 'none';
      }

      // `touch-action` that still lets the finger move down, which scrolls the
      // page up: `pan-up` names the scroll, not the finger. It doesn't apply to
      // inline text, whatever its computed value says.
      var replaced = /^(CANVAS|IMG|VIDEO|IFRAME|OBJECT|EMBED|INPUT|AUDIO)$/;
      function panAllows(node, style) {
        if (style.display === 'inline' && node instanceof HTMLElement &&
          !replaced.test(node.tagName)) return true;
        var value = style.touchAction || style.getPropertyValue('touch-action') || 'auto';
        return value === 'auto' || value === 'manipulation' ||
          /\bpan-(y|up)\b/.test(value);
      }

      function mayPull(target) {
        if (window.scrollY > 0) return false;
        // A map, a chat list or a web app scrolls inside an element of its own;
        // pulling there belongs to that element, not to the page.
        for (var node = target; node && node !== document.documentElement; node = node.parentNode) {
          if (node.nodeType !== 1) continue;
          var style = getComputedStyle(node);
          // A game or a canvas that keeps the finger to itself.
          if (!panAllows(node, style)) return false;
          var scrollable = (style.overflowY === 'auto' || style.overflowY === 'scroll') &&
            node.scrollHeight > node.clientHeight;
          if (!scrollable) continue;
          // A panel that keeps its overscroll to itself never hands the pull
          // to the page, even while it sits at its own top.
          if (!overscrollAllows(style)) return false;
          if (node.scrollTop > 0) return false;
        }
        var rootStyle = getComputedStyle(document.documentElement);
        if (!overscrollAllows(rootStyle) || !panAllows(document.documentElement, rootStyle)) return false;
        if (document.body && !overscrollAllows(getComputedStyle(document.body))) return false;
        return true;
      }

      // The touch under way, until the page has had its first move. Only then
      // may it pull: a swipe game often cancels nothing but the moves, and the
      // layout takes a fast swipe over before a later refusal could reach it.
      var pending = null;
      function allowPull(allowed) {
        try { ZenScroll.pull(allowed); } catch (e) {}
      }

      document.addEventListener('touchstart', function(event) {
        try {
          keepActive();
          ZenScroll.sync(Math.round(window.scrollY));
          allowPull(false);
          pending = mayPull(event.target) ? event : null;
        } catch (e) {}
      }, { passive: true, capture: true });

      document.addEventListener('touchmove', function(event) {
        try { keepActive(); } catch (e) {}
        var start = pending;
        if (!start) return;
        // Once every listener of the page is through, even one that stops the
        // event on its way: a page that cancels the touch keeps it.
        setTimeout(function() {
          if (pending !== start) return;
          pending = null;
          if (!start.defaultPrevented && !event.defaultPrevented) allowPull(true);
        }, 0);
      }, { passive: true, capture: true });

      document.addEventListener('touchend', function() {
        pending = null;
        // The lift itself may start a momentum scroll: it stays the reader's
        // until that goes quiet.
        if (active) keepActive();
      }, { passive: true, capture: true });

      document.addEventListener('touchcancel', function() {
        pending = null;
        if (active) keepActive();
      }, { passive: true, capture: true });
    })()
"""

internal fun addressDisplay(url: String): String {
    // An extension's own page has no host anyone could read.
    if (Extensions.isExtensionPage(url)) return Extensions.nameAt(url) ?: EXTENSION_PAGE
    val host = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()
    return if (!host.isNullOrEmpty()) host else url
}

/** What the bar shows for an extension's page while its name is not known. */
private const val EXTENSION_PAGE = "Extension"

/**
 * The cookie banner script added to every document. Swapped whenever the
 * switches change, so a site turned off stops getting it.
 */
internal class ConsentScriptSlot(var handledReload: Int) {
    private var key: Pair<ContentBlockingSettings, String?>? = null

    /**
     * Hands the current switches to [blocker] and swaps the script when they
     * changed. Read from [ContentBlocking] rather than Compose state, which can
     * lag a frame behind a switch the user just changed.
     */
    fun sync(view: PageView, blocker: PageBlocker, bundle: String?) {
        val settings = ContentBlocking.settings.value
        blocker.settings = settings
        val wanted = settings to blocker.originalHost
        if (wanted == key) return
        key = wanted
        view.setStartScript("consent", blocker.consentScript(bundle, settings)?.let { StartScript(it, listOf(COOKIE_BANNER_CLICK_LISTENER)) })
    }
}

/** How long the hops after a tapped link still count as that tap. */
private const val TAP_CHAIN_MS = 3_000L

/**
 * The Dark Reader script on every document while force dark mode is on. A
 * change to the mode, the schedule or the device's own mode reaches the page
 * that is already up without a reload: the library switches in place.
 */
internal class ForceDarkSlot {
    private var applied: Pair<Boolean, Boolean>? = null

    /** Follows (force dark, active for this page). */
    fun sync(view: PageView, forceDark: Boolean, active: Boolean) {
        val wanted = forceDark to active
        val previous = applied
        if (previous == wanted) return
        applied = wanted
        view.setStartScript(
            "dark",
            if (forceDark) StartScript(ForceDarkScript.source(view.context, active), topOnly = true) else null,
        )
        // The first state only prepares the next document; after that the
        // page on screen follows at once.
        if (previous != null) toggleNow(view, active)
    }

    /** The page that is up: switch what it has, or install it now. */
    private fun toggleNow(view: PageView, active: Boolean) {
        view.evaluateJavascript(ForceDarkScript.toggle(active)) { result ->
            // A page that loaded before the script was in place has no wrapper.
            if (active && result == "false") view.evaluateJavascript(ForceDarkScript.source(view.context, true))
        }
    }
}

/**
 * Whether the document in [view] came in under the reader's certificate
 * exception: the certificate its own connection used is the one the reader
 * accepted for its host. Read from the committed page itself, so a later page
 * the engine lets through without asking again is judged the same as the first
 * load.
 */
private fun documentUsesCertificateException(
    view: PageView,
    url: String?,
    certificateExceptions: SitePermissionStore,
): Boolean = documentLoadedUnderCertificateException(
    host = (url ?: view.url)?.let(::pageHost),
    fingerprint = view.certificate?.encoded?.let(::certificateFingerprint),
    certificateExceptions = certificateExceptions,
)

/** One header of a file's answer, whatever its case. */
private fun WebResponse.header(name: String): String? =
    headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
